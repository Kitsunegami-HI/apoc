"""What stands in the rooms of the bunker: build_bunker.py makes the shell, its doors and its vaults, and calls furnish().

Coordinates are the bunker's own: X and Z 0..63, walk levels Y=1 (headhouse), -8 (B1), -15 (B2), -22 (B3), -30 (B4), -40 (B5).
The searched containers are here with the props, each with its loot marks; how many there are is pinned by the GameTests (53 open,
6 behind the storeroom's lock, 5 behind the armoury's, 5 behind the red one, 4 behind the purple one).
"""
from __future__ import annotations

from nbt_writer import loot_marks
from room_kit import Rooms

SHELF = "steel_bookshelf {} condition=empty"
RACK, EMPTY = "pallet_rack {} condition=loaded", "pallet_rack {} condition=empty"
BARE, FALLEN = "industrial_shelf {} condition=empty", "industrial_shelf {} condition=collapsed"
STOCKED = "industrial_shelf {} condition=stocked"


def loot(base: int, lock: str | None = None) -> dict:
    return loot_marks(base=base, lock=f"apoc_facility:{lock}" if lock else None)


def furnish(b, markers) -> None:
    r = Rooms(b, markers)
    headhouse(r)
    level_1(r)
    level_2(r)
    level_3(r)
    level_4(r)
    level_5(r)
    r.done()


def headhouse(r: Rooms) -> None:
    # The guards' booth: whoever came was written down here, until nobody did.
    r.plan(8, 1, 8, """
        r t c f
        . h . .
        . . . .
        . . . .
        F . . a
        b . R .
    """, {"r": "radio_station south state=on", "t": "rugged_terminal south state=on", "c": "cctv_console south", "f": SHELF.format("south"),
          "h": "folding_chair north", "F": ("steel_footlocker east", loot(10)), "R": ("ration_box north", loot(10)),
          "a": "armor_stand_military west", "b": "sleeping_bag north"})
    r.put("scattered_papers east", 10, 1, 9)
    r.lamps(3, [(10, 11)], broken=[(10, 11)])

    r.set("fire_extinguisher", 13, 1, 12, "east")
    r.put("sandbag west layers=2 damaged=false", 18, 1, 8)
    for x in (15, 16):
        r.stencil("stripes", x, 1, 12)
    r.lamps(4, [(14, 14)])

    # The switchboard.
    r.plan(20, 1, 8, """
        s s . #
        . p . .
        . . . .
        . . . .
        . . T w
    """, {"s": "switchgear_cabinet south", "p": "scattered_papers south", "T": ("transit_case north", loot(12)), "w": "cable_reel west"})
    r.stencil("live", 21, 3, 8, "south", "wall")
    r.lamps(3, [(21, 10)])


def level_1(r: Rooms) -> None:
    y = -8
    # The foyer: papers out, wait, papers back.
    r.plan(13, y, 24, """
        . . . . . . .
        . . . . . . .
        . . . . . . .
        w . . . . v c
        w . . . . . B
        g . . . . . x
    """, {"w": "waiting_bench east", "c": "cctv_console west", "v": "swivel_chair east", "B": "paper_box_stack west", "g": "mall_trash_bin east",
          "x": "crate_stack west"})
    r.put("scattered_papers west", 17, y, 28)
    r.set("military_bulletin_board", 13, y + 1, 28, "east")
    r.stencil("1", 19, y + 2, 27, "west", "wall")
    for x in (15, 16):
        r.stencil("stripes", x, y, 29)

    # The corridor through the level: its far end has come down.
    for what, x, z in (
            ("oil_drum south", 6, 31), ("supply_pallet west + water_jerrycan west", 6, 33), ("sandbag east layers=2 damaged=true", 8, 33),
            ("folding_table north", 17, 33), ("paper_box_stack north", 18, 33), ("crate_stack north", 21, 33), ("oil_drum west", 22, 33),
            ("sandbag west layers=2 damaged=false", 23, 31), ("fire_extinguisher north", 28, 33),
            ("supply_pallet north", 32, 33), ("oil_drum north", 33, 33), ("wheeled_gurney east", 37, 31), ("cable_reel north", 39, 33),
            ("sandbag west layers=2 damaged=false", 47, 33), ("sandbag west layers=2 damaged=true", 47, 32), ("crate_stack south", 50, 31),
            ("concrete_rubble north size=medium", 52, 32), ("concrete_rubble east size=small", 51, 33), ("broken_slab west", 53, 33)):
        r.put(what, x, y, z)
    for x, z in ((35, 32), (36, 32), (38, 31), (48, 33)):
        r.set("blood_decal", x, y, z, None)
    r.put("rebar_burst west", 52, y + 1, 31)
    r.stencil("ahead", 20, y, 32, "east")
    r.stencil("ahead", 34, y, 32, "west")
    tray(r, y + 2, 32, 6, 52)
    for x in (8, 12, 18, 22, 28, 34, 38, 48):
        r.set("bunker_wall_pipes", x, y + 1, 31, "south")
    r.lamps(y + 2, [(x, 33) for x in (9, 17, 25, 35, 45, 51)], broken=[(35, 33), (51, 33)])

    # The pass office: who came down here was looked up behind the counter.
    r.plan(6, y, 15, """
        W S b S P R
        . . . . . .
        d . . . . k
        . . . . . t
        d . . . . .
        . . . . . .
        . v . v . .
        c c c c . .
        . . . . . .
        . . . . . .
        . . . . . .
        w . . . . .
        w . . . . .
        g . . . . B
    """, {"W": ("steel_wardrobe south", loot(16)), "R": ("ration_box south", loot(14)), "S": SHELF.format("south") + " x2", "b": "paper_box_stack south",
          "P": "photocopier south", "d": "desk east", "k": "server_rack west state=on x2", "t": "rugged_terminal west state=on", "v": "swivel_chair south",
          "c": "reception_counter south", "w": "waiting_bench east", "g": "mall_trash_bin north", "B": "paper_box_stack north"})
    for what, x, z in (("scattered_papers south", 8, 19), ("scattered_papers east", 9, 24), ("scattered_papers west", 9, 17)):
        r.put(what, x, y, z)
    r.set("soviet_gauge_panel", 6, y + 1, 21, "east", state="on")
    r.set("bunker_wall_clock", 6, y + 1, 24, "east", state="broken")
    r.set("military_bulletin_board", 8, y + 1, 28, "north")
    r.lamps(y + 2, [(9, 18), (9, 25)], broken=[(9, 25)])

    # The washroom one came in through: strip by the drums, under the showers, into clean things on the far side.
    r.floor(21, y - 1, 15, 30, 28, "clinical_tile")
    r.walls(21, y, 15, 30, 28, 3, "clinical_tile")
    for x in (21, 22, 23, 28, 29, 30):
        r.b.fill(x, y, 21, x, y + 2, 21, "apoc_facility:clinical_tile")
    r.b.fill(24, y + 2, 21, 27, y + 2, 21, "apoc_facility:clinical_tile")
    r.plan(21, y, 15, """
        h h . . . . . . K F
        . . . . . . . . . .
        s . . m m m . . . L
        s . . . . . . . . .
        s . . D . D . . . .
        . . . . . . . . . .
        # # # q q q q # # #
        . . . . . . . . . z
        . . . . . . . . . z
        . . . . . . . . . .
        . . . . . . . . . .
        o . . . . . . . . T
        o . . . . . . . . .
        o u . . . . . a z .
    """, {"h": "hazmat_rack south", "K": SHELF.format("south"), "F": ("first_aid_kit south", loot(16)), "L": ("locker west", loot(16)),
          "s": "barracks_washbasin east", "m": "mess_bench north", "D": "decon_shower_frame north", "q": "quarantine_strip_curtain north x2",
          "z": "biohazard_bin west", "o": "oil_drum east", "u": "body_bag north", "a": "caution_a_frame north",
          "T": ("transit_case west", loot(16))})
    r.set("quarantine_notice_board", 23, y + 1, 22, "south")
    for x, z in ((26, 26), (26, 27), (25, 28)):
        r.set("blood_decal", x, y, z, None)
    r.lamps(y + 2, [(23, 18), (28, 18), (23, 25), (28, 25)], broken=[(28, 18)], off=[(23, 25)])

    # The way to the wards, where those stand who were not let in.
    for what, x, z in (("wheeled_gurney south", 42, 12), ("body_bag south", 44, 11), ("body_bag south", 42, 14), ("iv_stand west", 44, 14),
                       ("waiting_bench west", 44, 24), ("waiting_bench west", 44, 25), ("waiting_bench west", 44, 26), ("oil_drum east", 42, 28)):
        r.put(what, x, y, z)
    for z in (13, 15, 16):
        r.set("blood_decal", 43, y, z, None)
    r.put("scattered_papers north", 43, y, 25)
    tray(r, y + 2, 43, 10, 30, along="z")
    r.lamps(y + 2, [(44, 13), (44, 22), (44, 29)], broken=[(44, 13)])

    # Triage: two beds, the rest on stretchers, and those there was nothing more to do for by the door.
    r.floor(34, y - 1, 10, 40, 24, "clinical_tile")
    r.plan(34, y, 10, """
        g G . s . c x
        . . . . . . .
        . # . e # . .
        v # i . # i .
        . . . . . . .
        t . . . . . .
        i . . . . . .
        t . . . . . .
        . . . . . . .
        t . . . . . .
        . . . . . . .
        . . . . . n d
        M . . . . . .
        . . . . . . .
        A . . . o b b
    """, {
        "g": "pharmacy_glass_cabinet south condition=empty", "G": "pharmacy_glass_cabinet south condition=collapsed", "s": "scrub_sink south",
        "c": "autoclave_sterilizer south", "x": "biohazard_bin south", "e": "medical_screen east", "v": "vital_monitor east state=on",
        "i": "iv_stand north", "t": "stretcher west", "M": ("medicine_cabinet east", loot(18)), "A": ("first_aid_kit east", loot(16)),
        "d": "office_desk west", "n": "swivel_chair east", "o": "biohazard_bin north", "b": "body_bag north"})
    r.set("surgical_lamp", 36, y + 2, 13, "north", state="on")
    for x, z in ((36, 14), (37, 15), (37, 16), (36, 17), (38, 20)):
        r.set("blood_decal", x, y, z, None)
    r.put("scattered_papers west", 38, y, 21)
    r.set("quarantine_notice_board", 34, y + 1, 21, "east")
    r.lamps(y + 2, [(38, 17), (37, 22)], broken=[(37, 22)])

    # The cold store: what is left is what nobody could carry.
    r.plan(47, y, 10, """
        o . . . . . R . . .
        o . . . . . . . . .
        . . e . . l e . . S
        . . e . . l l . . f
        . . l . . e l . . C
        . . e . . e e . . f
        . . . . . . . . . f
        . . . . . . . . . .
        . . . . . . . . . r
        . . . . . . . . . f
        . . l . . e l . . f
        . . l . . e e . . n
        . . e . . l e . . f
        . . e . . l l . . f
        . . . . . . . . . .
        x . . . j . . . . p
        x x . . . . . . p p
    """, {"o": "oil_drum south", "R": "reefer_unit south", "e": EMPTY.format("east") + " x2", "l": RACK.format("east") + " x2", "f": BARE.format("west") + " x2",
          "n": FALLEN.format("west"), "S": (STOCKED.format("west"), loot(16)), "C": ("equipment_crate west", loot(16)), "r": ("ration_box west", loot(14)),
          "x": "crate_stack west", "j": "pallet_jack south", "p": "supply_pallet south"})
    r.put("crate_stack west", 47, y + 1, 26)
    r.put("fuel_jerrycan west", 55, y + 1, 26)
    r.lamps(y + 2, [(51, 13), (55, 13), (51, 18), (51, 23), (55, 23)], broken=[(55, 23)], off=[(55, 13)])

    # The substation: the board, the transformers in their cage, and the set that took over when the lines went dead.
    r.row("wire_mesh_fence x3", 49, y, 36, 49, 39)
    r.row("wire_mesh_fence x3", 49, y, 41, 54, 41)
    r.plan(38, y, 36, """
        . . . . . . . . . . . # . . . . .
        . . D . . . . . . . . # . . . . .
        . . . . . . . . . . . # . . T . T
        . . . . . . . . . . . # . . . . .
        . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . # # # # # #
        . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . k
        s . . . . . . . . . . . . . . . k
        s . . . . . . . . . . . . . . . .
        s . . g h . . . . . . r x . . . .
        s . . g h . . . . . . . r . . F .
        s . . g h . . . . . . . . . . . .
        . . . g h . . . . . . . . . . F .
        . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . o
        w . . t . . . c . . x . r . . o o
    """, {"D": "desk south", "T": "transformer_unit south", "k": "server_rack west state=on x2", "s": "switchgear_cabinet east", "g": "switchgear_cabinet west",
          "h": "switchgear_cabinet east", "F": "field_generator west state=on", "o": "oil_drum west", "w": "workbench_vise north",
          "t": ("transit_case north", loot(18)), "c": ("equipment_crate north", loot(18)), "x": "crate_stack north", "r": "cable_reel north"})
    r.set("electric_breaker", 38, y + 1, 38, "east", state="on")
    r.set("soviet_gauge_panel", 38, y + 1, 40, "east", state="on")
    r.set("soviet_gauge_panel", 38, y + 1, 42, "east", state="broken")
    for what, x, z in (("ash_scorch_decal north", 53, 39), ("ash_scorch_decal north", 52, 39), ("scattered_papers east", 41, 39), ("fuel_jerrycan east", 52, 49)):
        r.put(what, x, y, z)
    for x in (44, 45):
        r.stencil("stripes", x, y, 36)
    r.lamps(y + 3, [(x, z) for x in (41, 46, 52) for z in (38, 44, 50)], broken=[(52, 38), (41, 50)], off=[(46, 50)])

    # The storeroom, and the guard before it.
    r.put("office_desk south", 13, y, 41)
    r.put("swivel_chair south", 13, y, 42)
    r.put("rugged_terminal south state=broken", 13, y + 1, 41)
    r.put("sandbag north layers=2 damaged=false", 15, y, 38)
    r.put("oil_drum north", 13, y, 36)
    for x in (13, 14, 15):
        r.stencil("stripes", x, y, 45)
    tray(r, y + 2, 14, 34, 45, along="z")
    r.lamps(y + 2, [(15, 37), (15, 43)])
    key = "military_storage"
    r.plan(8, y, 48, """
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        f . . . . . . . . . . . L
        f . . l e . . . l l . . f
        f . . l l . . . e l . . f
        S . . l e . . . l l . . T
        f . . e l . . . l e . . f
        f . . . . . . . . . . . f
        S . . . . . . . . . . . C
        f . . . . . . . . . . . p
        x x . p p . R b . x x . p
    """, {"f": BARE.format("east") + " x2", "l": RACK.format("east") + " x2", "e": EMPTY.format("east") + " x2", "p": "supply_pallet north", "x": "crate_stack north",
          "b": "paper_box_stack north", "S": (STOCKED.format("east"), loot(20, key)), "L": ("locker west", loot(20, key)), "T": ("transit_case west", loot(22, key)),
          "C": ("equipment_crate west", loot(22, key)), "R": ("ration_box north", loot(18, key))})
    r.put("crate_stack north", 8, y + 1, 58)
    r.lamps(y + 2, [(10, 50), (18, 50), (10, 56), (18, 56)], broken=[(10, 56)])


def level_2(r: Rooms) -> None:
    y = -15
    # The corridors. Someone made a stand at the east end of the long one.
    for what, x, z in (
            ("crate_stack north", 6, 45), ("supply_pallet north + fuel_jerrycan north", 6, 47), ("oil_drum north", 9, 47), ("folding_table north", 17, 47),
            ("water_dispenser_military south", 17, 45), ("sandbag west layers=2 damaged=false", 23, 47), ("oil_drum east", 31, 45), ("paper_box_stack north", 33, 47),
            ("crate_stack north", 34, 47), ("folding_table south", 38, 45), ("folding_chair north", 38, 46), ("stretcher west", 47, 47),
            ("sandbag west layers=2 damaged=true", 51, 45), ("sandbag west layers=2 damaged=false", 51, 46), ("office_desk west", 53, 47), ("sleeping_bag south", 54, 45),
            ("body_bag south", 55, 46), ("fuel_jerrycan west", 53, 45)):
        r.put(what, x, y, z)
    for x, z in ((49, 47), (50, 46), (54, 46), (52, 46)):
        r.set("blood_decal", x, y, z, None)
    tray(r, y + 2, 46, 6, 55)
    for x in (10, 24, 36, 41, 48):
        r.set("bunker_wall_pipes", x, y + 1, 45, "south")
    r.lamps(y + 2, [(x, 47) for x in (9, 16, 24, 34, 43, 52)], broken=[(24, 47), (52, 47)])
    for what, x, z in (
            ("oil_drum south", 28, 8), ("oil_drum south", 28, 9), ("crate_stack south", 30, 8), ("ballistic_shield_wall north", 30, 19), ("crate_stack east", 28, 21),
            ("supply_pallet east", 28, 30), ("sandbag north layers=2 damaged=false", 30, 33), ("wheeled_gurney south", 28, 38), ("fire_extinguisher west", 30, 42)):
        r.put(what, x, y, z)
    for z in (39, 40, 41):
        r.set("blood_decal", 29, y, z, None)
    for z in (17, 26, 36, 40):
        r.set("bunker_wall_pipes", 30, y + 1, z, "west")
    tray(r, y + 2, 28, 8, 44, along="z")
    r.lamps(y + 2, [(29, z) for z in (10, 19, 28, 37, 43)], broken=[(29, 28)])
    for what, x, z in (("paper_box_stack north", 37, 16), ("oil_drum north", 40, 16), ("crate_stack north", 48, 16), ("cable_reel south", 51, 14), ("supply_pallet west", 55, 14),
                       ("supply_pallet west + crate_stack west", 55, 16), ("oil_drum west", 54, 16)):
        r.put(what, x, y, z)
    tray(r, y + 2, 15, 31, 55)
    r.lamps(y + 2, [(x, 16) for x in (33, 39, 46, 52)], broken=[(52, 16)])
    for what, x, z in (("sandbag west layers=2 damaged=false", 19, 13), ("oil_drum west", 24, 11), ("oil_drum west", 25, 11)):
        r.put(what, x, y, z)
    r.lamps(y + 2, [(22, 12)])
    r.stencil("2", 25, y + 1, 45, "east", "wall")

    # The conscripts' barracks: bunks along both walls, a table by the lockers.
    r.plan(6, y, 34, """
        . B . B . B . . B . . B . . . L
        . . . . . . . . . . . . . . . .
        . F . . . F . . . . . w . . . L
        . . . . . . . . . . . . . . . .
        a . . . . . . . . . . . . . . f
        . . . . . . . . . . . . t b . .
        . . . . . . . . . . . b t b . .
        . . . . . . . . . . . b t . . s
        . . . . . . . . . . . . . . . s
        . C . C . c . . . . r x . . g p
    """, {"B": "bunk north x2", "C": "bunk south x2", "F": ("steel_footlocker south", loot(22)), "L": ("locker west", loot(22)), "f": SHELF.format("west"),
          "w": "wood_debris north", "a": "armor_stand_military east", "t": "mess_table east", "b": "mess_bench east", "c": "clothing_rack north", "r": "clothing_rack north",
          "x": "paper_box_stack north", "s": "barracks_washbasin west", "g": "mall_trash_bin north", "p": "water_jerrycan north"})
    r.put("sleeping_bag east", 9, y, 39)
    for what, x, z in (("scattered_papers north", 10, 41), ("scattered_papers west", 17, 38)):
        r.put(what, x, y, z)
    for x, z in ((14, 41), (13, 42)):
        r.set("blood_decal", x, y, z, None)
    r.set("military_bulletin_board", 17, y + 1, 43, "north")
    r.set("bunker_wall_clock", 6, y + 1, 40, "east", state="off")
    r.lamps(y + 2, [(9, 38), (14, 41), (14, 36), (18, 38)], broken=[(14, 36)])

    # The canteen: the range and the hatch, and two long tables they left in the middle of a meal.
    r.floor(35, y - 1, 33, 43, 36, "clinical_tile")
    r.walls(35, y, 33, 43, 35, 3, "clinical_tile")
    r.plan(35, y, 33, """
        k s s c R R S . . . . . . . . . . . . . o o
        . . . . . . . . . . . b b b . b b . . . . .
        . . . . . . . . . . . t t t t t t . . . . .
        c c c c c c c . . . . b . b b b b . . . . .
        . . . . . . . . . . . . . . . . . . . . . w
        . . . . . . . . . . . . . . . . . . . . . w
        . b b . b b . . . . . . . . . . . . . . . .
        . t t t t t . . . . . . . . . b b b . b . .
        . b b b . b . . . . . . . . . t t t t t . .
        . . . . . . . . . . . . . . . b . b b b . .
        g . . . . . . . . . . . . . . . . . . . x g
    """, {"k": "kitchen_sink south", "s": "field_stove south state=off", "c": "canteen_counter south", "R": ("ration_box south", loot(22)), "S": (STOCKED.format("south"), loot(24)),
          "b": "mess_bench north", "t": "mess_table north", "o": "oil_drum south", "w": "water_dispenser_military west", "g": "mall_trash_bin north", "x": "crate_stack north"})
    for what, x, z in (("folding_chair west", 42, 41), ("scattered_papers north", 47, 42), ("folding_chair south", 53, 39)):
        r.put(what, x, y, z)
    for x, z in ((45, 41), (46, 42), (48, 41), (49, 41)):
        r.set("blood_decal", x, y, z, None)
    r.set("military_bulletin_board", 50, y + 1, 33, "south")
    r.lamps(y + 3, [(x, z) for x in (38, 45, 52) for z in (34, 40)], broken=[(52, 34)], off=[(38, 40)])

    # The archive, and the desk of the officer who kept it: it looks at the door.
    r.set("tactical_map_table", 43, y, 23, "north")
    r.plan(35, y, 19, """
        p f f f f f p f T . . . s A f . . . . . . W
        . . . . . . . . . . . . s . . . . . . . . .
        . . . . . . . . . . . . s . . . . . . . . s
        . . . . . . . . . . . . . . . . d . . . . .
        . . . . . . . . # . . . . . . c d v . . . .
        . . . . . . . . . . . . . . . . d . . . . .
        . . f f e f f . . . . . s . . . . . . . . .
        . . . . . . . . . . . . s . . . . . . . . L
        . . . . . . . . . . . . s . . . . . . . . .
        p g g . g g g g x . . . s R . . . u . B . .
    """, {"p": "paper_box_stack south", "f": SHELF.format("south") + " x2", "e": SHELF.format("south"), "g": SHELF.format("north") + " x2", "x": "crate_stack north",
          "T": ("transit_case south", loot(25)), "A": "water_dispenser_military south", "W": ("steel_wardrobe west", loot(25)), "s": SHELF.format("west") + " x2",
          "d": "office_desk east", "c": "folding_chair east", "v": "swivel_chair west", "L": ("locker west", loot(24)), "R": "radio_station north state=off",
          "u": "tv_old north", "B": "bunk west"})
    r.set("crt_monitor", 51, y + 1, 24, "east")
    r.set("briefing_board", 56, y + 1, 23, "west")
    for what, x, z in (("scattered_papers west", 41, 24), ("scattered_papers north", 38, 26), ("scattered_papers east", 40, 21), ("scattered_papers south", 53, 25), ("scattered_papers south", 37, 23)):
        r.put(what, x, y, z)
    r.set("blood_decal", 52, y, 22, None)
    r.lamps(y + 3, [(x, z) for x in (38, 44, 52) for z in (21, 26)], broken=[(44, 21), (38, 26)])

    # The sump: five pumps on one main, and a bench to mend them at.
    r.plan(36, y, 6, """
        . . . P . . P . . P . . P . . P . . .
        . . . . . . . . . . . . . . . . . . E
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        c . . . . . . . . . . . . . . . . . A
        w v . f f . . . . . . . o o x . . . o
    """, {"P": "sump_pump south + pipe_large axis=y x2", "E": ("equipment_crate west", loot(25)), "A": ("ammo_crate west", loot(25)), "w": "workbench_vise north", "v": "workbench_vise north",
          "f": FALLEN.format("north"), "c": "cable_reel east", "o": "oil_drum north", "x": "crate_stack north"})
    for x in range(37, 55):
        r.put("pipe_valve south" if x in (41, 47, 53) else "pipe_large axis=x", x, y + 2, 7)
    r.set("soviet_gauge_panel", 37, y + 1, 6, "south", state="on")
    r.put("sandbag south layers=2 damaged=false", 50, y, 10)
    r.lamps(y + 2, [(39, 10), (45, 10), (51, 10)], broken=[(51, 10)])

    # The guards at the head of the stair.
    r.plan(7, y, 7, """
        F . . . A . r
        . . . . . . .
        . . . . . . .
        c v . . . . .
        . . . . . . .
        t h . . . . .
        b . b . . . x
    """, {"F": ("steel_footlocker south", loot(22)), "A": ("ammo_crate south", loot(24)), "r": "radio_station south state=broken", "c": "cctv_console east", "v": "swivel_chair west",
          "t": "folding_table east", "h": "folding_chair west", "b": "sleeping_bag north", "x": "armor_stand_military north"})
    r.set("weapon_rack", 9, y + 1, 7, "south", display="empty")
    r.set("weapon_rack", 10, y + 1, 7, "south", display="shotgun")
    r.put("scattered_papers west", 10, y, 11)
    r.lamps(y + 2, [(10, 9)])
    r.lamps(y + 2, [(16, 12)])


def level_3(r: Rooms) -> None:
    y = -22
    # The corridors.
    for what, x, z in (
            ("oil_drum east", 7, 25), ("oil_drum east", 7, 26), ("supply_pallet east", 7, 27), ("sandbag east layers=2 damaged=false", 10, 25), ("sandbag east layers=2 damaged=true", 10, 26),
            ("crate_stack north", 20, 27), ("oil_drum north", 21, 27), ("ballistic_shield_wall west", 27, 27), ("wheeled_gurney east", 32, 25), ("paper_box_stack north", 40, 27),
            ("crate_stack south", 49, 25), ("supply_pallet south", 50, 25), ("cable_reel west", 53, 27), ("oil_drum west", 55, 25), ("oil_drum west", 55, 26), ("crate_stack west", 55, 27),
            ("sandbag north layers=2 damaged=false", 13, 33), ("oil_drum west", 15, 37), ("sandbag north layers=2 damaged=false", 15, 41), ("sandbag north layers=2 damaged=true", 13, 41),
            ("body_bag south", 45, 10), ("oil_drum south", 46, 10), ("crate_stack west", 46, 14), ("wheeled_gurney north", 44, 21), ("sandbag north layers=2 damaged=false", 46, 31),
            ("supply_pallet east", 44, 36), ("oil_drum east", 44, 37), ("crate_stack west", 46, 47), ("oil_drum west", 46, 48), ("supply_pallet north", 44, 52), ("supply_pallet north + crate_stack north", 46, 52),
            ("oil_drum east", 35, 33)):
        r.put(what, x, y, z)
    for x, z in ((33, 26), (34, 26), (45, 12), (45, 22), (14, 42), (14, 43)):
        r.set("blood_decal", x, y, z, None)
    for x in (9, 19, 27, 33, 41, 51):
        r.set("bunker_wall_pipes", x, y + 1, 25, "south")
    tray(r, y + 2, 26, 7, 55)
    tray(r, y + 2, 14, 28, 45, along="z")
    tray(r, y + 2, 45, 10, 24, along="z")
    tray(r, y + 2, 45, 28, 52, along="z")
    r.lamps(y + 2, [(x, 27) for x in (9, 19, 26, 34, 43, 51)], broken=[(19, 27), (43, 27)])
    r.lamps(y + 2, [(15, 32), (15, 39), (15, 44)], broken=[(15, 39)])
    r.lamps(y + 2, [(46, z) for z in (12, 21, 32, 39, 46, 51)], broken=[(46, 12), (46, 39)])
    r.lamps(y + 2, [(36, 33)])
    r.stencil("3", 17, y + 1, 23, "west", "wall")
    for x in (13, 14, 15):
        r.stencil("stripes", x, y, 45)

    # Listening and code: sets along the wall, racks humming, three desks and a table of what was heard last.
    r.plan(20, y, 10, """
        R R . K K K k . g
        h h . . . . . . .
        . . . . . . . . .
        R i . . . . . . .
        t i . . . . . v d
        . . . . . . . . .
        . . . . . . . v d
        T . . . . . . . .
        . . . . . . . v d
        . . . . . . . . .
        P . . . . . . . L
        . . . . . . . . .
        t i . . . . . f f
        b b . . . . . p x
    """, {"R": "radio_station south state=on", "h": "folding_chair north", "i": "folding_chair west", "K": "server_rack south state=on x2", "k": "server_rack south state=broken", "g": "field_generator south state=on",
          "d": "office_desk west + crt_monitor west", "v": "swivel_chair east", "t": "folding_table east", "T": ("transit_case east", loot(28)), "P": "photocopier east",
          "L": ("locker west", loot(28)), "b": "paper_box_stack north", "f": "paper_box_stack west", "p": SHELF.format("north") + " x2", "x": SHELF.format("north") + " x2"})
    for what, x, z in (("scattered_papers west", 22, 19), ("scattered_papers south", 25, 14), ("scattered_papers north", 26, 21), ("scattered_papers east", 22, 13)):
        r.put(what, x, y, z)
    tray(r, y + 3, 11, 20, 28)
    r.set("soviet_gauge_panel", 28, y + 1, 12, "west", state="on")
    r.set("bunker_wall_clock", 28, y + 2, 17, "west", state="broken")
    r.set("briefing_board", 20, y + 1, 18, "east")
    r.lamps(y + 3, [(22, 14), (26, 14), (22, 20), (26, 20)], broken=[(22, 20)])

    # Those who came back sick were kept here; the wall of drawers was full before the end.
    r.floor(34, y - 1, 10, 42, 22, "clinical_tile")
    r.plan(34, y, 10, """
        m m m m m m . F .
        . . . . . . . . .
        B . . . . . . . b
        . . . . i . . . b
        . . V O . . . . W
        . . . . . . . . .
        s . . . . . . . .
        . . . . . . . . .
        . . . . . . . . g
        A . . . . . . . .
        . . . . . . . . .
        M . . . c . c . .
        x . i H c H c . G
    """, {"m": "morgue_locker south x2", "B": "biosafety_cabinet east state=broken", "W": "biohazard_bin west", "i": "iv_stand south", "V": "vital_monitor east state=broken",
          "O": "field_operating_table south", "g": "hepa_air_scrubber west state=off", "s": "scrub_sink east", "A": "autoclave_sterilizer east",
          "M": ("medicine_cabinet east", loot(28)), "F": ("first_aid_kit south", loot(26)), "G": ("first_aid_kit north", loot(26)), "x": "biohazard_bin north", "b": "body_bag west",
          "H": "bed south", "c": "ward_curtain east x2"})
    r.set("surgical_lamp", 37, y + 3, 14, "north", state="on")
    for x, z in ((37, 15), (38, 15), (38, 14), (36, 19), (40, 20), (36, 12)):
        r.set("blood_decal", x, y, z, None)
    r.set("quarantine_notice_board", 34, y + 1, 18, "east")
    r.lamps(y + 3, [(40, 12), (40, 19), (35, 19)], broken=[(40, 19)])

    # The quartermaster: the counter, the armourer's corner behind it, the stores.
    r.plan(48, y, 34, """
        x . . T a . f f p
        . . . . . . . . .
        . . . . . . . . g
        . . . . . . . . .
        c c c c . . . . .
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . A
        . . . . . . . . f
        . . . . . . . . f
        P . . . . . . . f
        P . . . . . . . .
        . . e l e l . . C
        . . . . . . . . .
        . . . . . . . . f
        o . l l e e . . E
        o . . . . . . . f
        . . . . . . . . .
        x x p . j . . x x
    """, {"x": "crate_stack south", "T": ("transit_case south", loot(28)), "a": "armor_stand_military south", "f": BARE.format("west") + " x2", "p": "supply_pallet south", "g": "gun_workbench west",
          "c": "reception_counter south", "A": ("ammo_shelf west", loot(30)), "C": ("ammo_crate west", loot(30)), "E": ("equipment_crate west", loot(28)), "e": EMPTY.format("north") + " x2",
          "l": RACK.format("north") + " x2", "o": "oil_drum east", "j": "pallet_jack north", "P": "supply_pallet east + crate_stack east"})
    r.set("weapon_rack", 56, y + 1, 37, "west", display="empty")
    r.set("weapon_rack", 56, y, 39, "west", display="rifle")
    r.set("weapon_rack", 56, y + 1, 39, "west", display="empty")
    r.put("swivel_chair south", 50, y, 37)
    r.put("crate_stack south", 48, y + 1, 52)
    for what, x, z in (("scattered_papers south", 50, 40), ("scattered_papers west", 52, 36)):
        r.put(what, x, y, z)
    r.lamps(y + 3, [(50, 36), (54, 36), (52, 42), (50, 48), (54, 50)], broken=[(54, 50)])

    # The armoury: racks on both walls, the cases down the middle.
    key = "military_armory"
    r.plan(8, y, 48, """
        . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . .
        R . . . . . . . . . . . . . Q
        R . . . . . . . . . . . . . Q
        R . . . . . . . . . . . . . Q
        R . . . w . . g . . w . . . Q
        R . . . . . . . . . . . . . Q
        . . . . . . . . . . . . . . .
        S . . . . . . . . . . . . . A
        s . . . . . . . . . . . . . s
        x x . O O a . E . a O O . p x
    """, {"R": "weapon_rack east display=rifle", "Q": "weapon_rack west display=smg", "w": ("case north", loot(32, key)), "g": "gun_workbench north", "S": ("ammo_shelf east", loot(32, key)),
          "s": BARE.format("east") + " x2", "A": ("ammo_crate west", loot(34, key)), "x": "crate_stack north", "O": "ordnance_rack north", "a": "armor_stand_military north",
          "E": ("equipment_crate north", loot(34, key)), "p": "supply_pallet north"})
    for z in range(50, 55):
        r.set("weapon_rack", 8, y + 1, z, "east", display="shotgun" if z % 2 else "empty")
        r.set("weapon_rack", 22, y + 1, z, "west", display="empty" if z % 2 else "rifle")
    r.lamps(y + 2, [(11, 50), (19, 50), (11, 56), (19, 56), (15, 53)], broken=[(19, 56)])


def level_4(r: Rooms) -> None:
    y = -30
    # The corridors: the way to the red door has its own light.
    for what, x, z in (
            ("supply_pallet west", 52, 46), ("oil_drum west", 52, 47), ("crate_stack west", 52, 48), ("crate_stack north", 31, 48), ("oil_drum north", 32, 48), ("sandbag west layers=2 damaged=false", 40, 48),
            ("sandbag west layers=2 damaged=true", 40, 47), ("cable_reel south", 43, 46), ("oil_drum east", 26, 17), ("crate_stack west", 28, 22), ("sandbag north layers=2 damaged=false", 26, 32),
            ("supply_pallet west", 28, 37), ("fuel_jerrycan west", 28, 38), ("oil_drum north", 18, 13), ("supply_pallet north", 19, 13), ("sandbag east layers=2 damaged=false", 24, 11),
            ("ballistic_shield_wall west", 32, 13), ("body_bag east", 34, 15)):
        r.put(what, x, y, z)
    for x, z in ((33, 12), (34, 13), (25, 12), (41, 47), (42, 47)):
        r.set("blood_decal", x, y, z, None)
    for z in (16, 24, 34, 42):
        r.set("bunker_wall_pipes", 26, y + 1, z, "east")
    tray(r, y + 2, 27, 14, 45, along="z")
    tray(r, y + 2, 47, 26, 52)
    tray(r, y + 2, 12, 14, 29)
    r.lamps(y + 2, [(30, 48), (38, 48), (46, 48), (51, 48)], broken=[(38, 48)])
    r.lamps(y + 2, [(28, 18), (28, 26), (28, 33), (28, 41)], broken=[(28, 26)])
    r.lamps(y + 2, [(15, 13), (22, 13)], broken=[(22, 13)])
    for x in (31, 33):
        r.set("emergency_beacon", x, y + 2, 13, "north", state="on")
    r.stencil("4", 37, y + 1, 44, "west", "wall")

    # The power hall: two diesels under their hoists, the board under the gallery, the day tank in the corner.
    r.plan(6, y, 34, """
        . . . . . . . . . . s s s s s s . .
        . . . . . . . . . . . . . . . . . .
        . t . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . M . . . . . . . . . .
        . . . . . . . . . . . . . c c c . .
        . . . . . . . . . . . . . v . . . .
        . . . . . . . . . . . . . . . . . .
        g . . . . . . . . . . . . . . . . .
        g . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . M . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . r . . . . .
        . . . . . . . . . . . . . . k k k p
        . . . . . . . . . . . . . . k k k .
        . . . . . . . . . . . . . . k k k .
        w w . A . o o . T . . E x . . . . .
    """, {"s": "switchgear_cabinet south", "t": "trailer_generator east state=on", "M": "marine_engine east", "c": "engine_control_panel south", "v": "swivel_chair north", "g": "safehouse_generator east",
          "r": "cable_reel west", "k": "tank_shell x3", "p": "oil_drum east", "w": "workbench_vise north", "A": ("ammo_crate north", loot(34)),
          "T": ("transit_case north", loot(34)), "E": ("equipment_crate north", loot(34)), "x": "crate_stack north", "o": "oil_drum north"})
    for z in (41, 48):
        r.put("pipe_large axis=y x2", 8, y + 3, z + 1)  # over the exhaust
        r.set("chain_hoist", 12, y + 4, z, "north")
    for x in (11, 13):
        r.set("soviet_gauge_panel", x, y + 1, 34, "south", state="on")
    for what, x, z in (("ash_scorch_decal north", 14, 48), ("ash_scorch_decal north", 14, 47), ("scattered_papers west", 20, 43), ("fuel_jerrycan north", 16, 51), ("oil_drum south", 14, 35), ("oil_drum south", 13, 35),
                       ("supply_pallet west", 23, 37), ("crate_stack west", 23, 38), ("sandbag east layers=2 damaged=false", 20, 45), ("sandbag east layers=2 damaged=true", 20, 44)):
        r.put(what, x, y, z)
    r.lamps(y + 4, [(x, z) for x in (7, 15, 21) for z in (35, 44, 51)], broken=[(21, 44), (7, 51)], off=[(15, 35)], name="high_bay_lamp")

    # The control room: the board along the wall, the pumps on the drain, the shift leader's desk.
    r.plan(40, y, 34, """
        . . . . e e e C C t . k k k k R
        . . . . . v . . . . . . . . . .
        P . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        P . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . d . .
        . . . s . . . . . . . . . d . .
        P . . s . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        . . b b . . . . . . . f . F . Q
    """, {"e": "engine_control_panel south", "v": "swivel_chair north", "C": "cctv_console south", "t": "rugged_terminal south state=on", "k": "server_rack south state=on x2", "R": ("ration_box south", loot(32)),
          "P": "sump_pump east + pipe_large axis=y x3", "s": "sandbag east layers=2 damaged=false", "d": "desk west", "b": "paper_box_stack north", "f": SHELF.format("north") + " x2", "F": ("steel_footlocker north", loot(34)),
          "Q": ("equipment_crate west", loot(34))})
    for z in range(34, 45):
        r.put("pipe_valve east" if z in (38, 41) else "pipe_large axis=z", 41, y + 2, z)
    r.set("soviet_gauge_panel", 55, y + 1, 38, "west", state="on")
    r.set("bunker_wall_clock", 55, y + 1, 41, "west", state="off")
    r.set("briefing_board", 44, y + 1, 44, "north")
    for what, x, z in (("scattered_papers west", 51, 38), ("scattered_papers north", 46, 37), ("scattered_papers north", 51, 42)):
        r.put(what, x, y, z)
    r.lamps(y + 3, [(44, 36), (50, 36), (44, 42), (50, 42), (54, 39)], broken=[(50, 42)])

    # Behind the red door, the last headquarters: the map in the middle, the consoles round it.
    key = "bunker_core"
    r.plan(38, y, 7, """
        . . L . . . . c c c S . . k k k k k .
        . . . . . . . . v . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . R
        . . . . . . . . . . . . . . . . . w R
        . . . . . . . . u . . . . . . . . . .
        . . . . . . . m m m . . . . . . . . .
        . . . . . . . m m m x . . . . . . . .
        . . . . . . . . n . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . D G . . . . . . . . . . . .
        . . . . . D G . . . . . . . . . . . Z
        . . . . . . . . . . . y . . . . . . .
        f W f p . P . . . E . d . T f . . . .
    """, {"L": ("locker south", loot(38, key)), "c": "cctv_console south", "v": "swivel_chair north", "S": SHELF.format("south") + " x2", "k": "server_rack south state=on x2", "R": "radio_station west state=on",
          "w": "swivel_chair east", "u": "folding_chair south", "n": "folding_chair north", "y": "swivel_chair south", "D": "desk west", "G": "desk east", "x": "folding_chair west", "m": "tactical_map_table north",
          "Z": ("case west", loot(40, key)), "f": SHELF.format("north") + " x2", "W": ("steel_wardrobe north", loot(38, key)), "p": "paper_box_stack north", "P": "photocopier north",
          "E": ("equipment_crate north", loot(38, key)), "d": "office_desk north + crt_monitor north", "T": ("transit_case north", loot(40, key))})
    r.set("soviet_gauge_panel", 42, y + 1, 7, "south", state="on")
    r.set("bunker_wall_clock", 44, y + 1, 7, "south", state="on")
    r.set("briefing_board", 56, y + 1, 13, "west")
    r.set("briefing_board", 56, y + 1, 14, "west")
    for what, x, z in (("scattered_papers west", 48, 15), ("scattered_papers north", 44, 14), ("scattered_papers south", 52, 11), ("scattered_papers south", 43, 9)):
        r.put(what, x, y, z)
    for x, z in ((53, 16), (54, 16)):
        r.set("blood_decal", x, y, z, None)
    r.lamps(y + 3, [(x, z) for x in (41, 46, 52) for z in (10, 16)], broken=[(41, 16)])


def level_5(r: Rooms) -> None:
    y = -40
    # The corridors: down here every other lamp is dead, and the red ones show where not to go.
    for what, x, z in (
            ("crate_stack east", 11, 31), ("oil_drum west", 13, 40), ("oil_drum west", 13, 41), ("sandbag south layers=2 damaged=false", 11, 41), ("supply_pallet north", 17, 46),
            ("wheeled_gurney east", 31, 44), ("oil_drum south", 28, 15), ("oil_drum south", 29, 15), ("crate_stack west", 29, 22), ("sandbag north layers=2 damaged=true", 27, 28),
            ("ballistic_shield_wall north", 29, 34), ("supply_pallet west", 29, 36), ("sandbag west layers=2 damaged=false", 34, 49), ("body_bag north", 36, 49)):
        r.put(what, x, y, z)
    for x, z in ((32, 45), (33, 45), (28, 29), (28, 30), (35, 48)):
        r.set("blood_decal", x, y, z, None)
    for x in (16, 20, 34):
        r.set("bunker_wall_pipes", x, y + 1, 44, "south")
    tray(r, y + 2, 45, 14, 36)
    tray(r, y + 2, 12, 29, 43, along="z")
    tray(r, y + 2, 28, 15, 43, along="z")
    for x, state in ((16, "broken"), (31, "on"), (33, "on")):
        r.set("emergency_beacon", x, y + 2, 46, "north", state=state)
    r.lamps(y + 2, [(11, 33), (11, 43), (20, 46), (29, 18), (29, 25), (29, 32), (29, 40), (35, 48)], broken=[(11, 43), (29, 25), (29, 40)])
    r.lamps(y + 2, [(11, 25)])

    # The cryo laboratory.
    r.floor(18, y - 1, 34, 25, 42, "cleanroom_floor_tile")
    r.plan(18, y, 34, """
        D D D . T q q M
        . . . . . . . .
        S . . . . . . F
        . . . . . . . .
        V . . . . . . .
        . . . . . . . .
        c . . . . . . B
        . . . . . . . z
        h . . . . . . z
    """, {"D": "cryo_dewar south", "T": ("transit_case south", loot(42)), "q": "biosafety_cabinet south state=on", "M": ("medicine_cabinet west", loot(42)),
          "S": "autoclave_sterilizer east", "F": ("first_aid_kit west", loot(40)), "V": "vital_monitor east state=on", "B": "scrub_sink west",
          "c": "lab_centrifuge east", "z": "biohazard_bin west", "h": "hepa_air_scrubber east state=on"})
    r.set("soviet_gauge_panel", 21, y + 1, 34, "south", state="on")
    for x, z in ((23, 41), (24, 40)):
        r.set("blood_decal", x, y, z, None)
    r.put("broken_glass_debris east", 20, y, 37)
    r.lamps(y + 3, [(20, 37), (24, 37), (22, 41)], broken=[(24, 37)])

    # The hazmat store: suits by the door, drums on their pallets, and a cage for what nobody was to touch.
    r.row("wire_mesh_fence x3", 47, y, 20, 47, 26, but=(23,))
    r.row("wire_mesh_fence x3", 48, y, 20, 54, 20)
    r.plan(34, y, 10, """
        . . h h h h . . . . . . . . . . . . . f f
        . . . . . . . . . . . . o o . o o . . . .
        . . . . . . . . . . . . o . . o o . . . .
        . . . . . . . . . . . . . . . . . . . . g
        . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . o o . x o . . . .
        . . . . . . . . . . . . o o . o . . . . .
        . . . . . . . . . . . . . . . . . . . . H
        . . . . . . . . . . . . . . . . . . . . .
        z . . . . . . . . . . . . . . . . . . . .
        z . . . . . . . . . . . . # # # # # # # #
        . . . l e l e e . . . . . # . . . . . . .
        . . . . . . . . . . . . . # . . . . . . E
        . . . . . . . . . . . . . . . . . . . . .
        . . . e e l e l . . . . . # . . . . . . A
        . . . . . . . . . . . . . # . . . . . . .
        x x . . . b b . . S . . . # c . o o . . x
    """, {"h": "hazmat_rack south", "f": BARE.format("south") + " x2", "o": "oil_drum south", "g": "safehouse_generator west", "x": "crate_stack south", "H": "hepa_air_scrubber west state=broken",
          "z": "biohazard_bin east", "l": RACK.format("north") + " x2", "e": EMPTY.format("north") + " x2", "E": ("equipment_crate west", loot(42)), "A": ("ammo_crate west", loot(42)),
          "b": "body_bag north", "S": (STOCKED.format("north"), loot(40)), "c": "cryo_dewar north"})
    r.set("quarantine_notice_board", 34, y + 1, 14, "east")
    r.put("caution_a_frame north", 46, y, 23)
    r.row("decon_shower_frame east", 36, y, 16, 36, 17)
    for x, z in ((41, 14), (43, 15), (44, 15)):
        r.put("ash_scorch_decal north", x, y, z)
    r.lamps(y + 3, [(x, z) for x in (37, 44, 51) for z in (13, 18, 23)], broken=[(44, 13), (37, 23), (51, 23)], off=[(51, 18)])

    # The last watch: every camera of the place on one wall.
    r.plan(5, y, 49, """
        k k k . . . . . . . . . f f f . . p
        . . . . . . . . . . . . . . . . . .
        C v . . . . . . . . . . . . . . . .
        C . . . . . . . . . . . . . . . . B
        C v . . . . . . . . . m . . . . . .
        C . . . . . . . . . . h . . . . . .
        . . . . . s s . . . . . . . . . . .
        t v . . . . . . . . . . . . . . . L
        . . . . . . . . . . . . . . . . . .
        g . b . F . . . . . T . x x . r . p
    """, {"k": "server_rack south state=on x2", "f": SHELF.format("south") + " x2", "p": "paper_box_stack south", "C": "cctv_console east", "v": "swivel_chair west", "m": "tactical_map_table north",
          "h": "folding_chair north", "s": "sandbag north layers=2 damaged=false", "t": "rugged_terminal east state=on", "L": ("locker west", loot(42)), "B": "gun_workbench west", "g": "field_generator north state=off",
          "b": "sleeping_bag north", "F": ("steel_footlocker north", loot(40)), "T": ("transit_case north", loot(42)), "x": "crate_stack north", "r": "radio_station north state=broken"})
    r.set("bunker_wall_clock", 22, y + 1, 54, "west", state="broken")
    for what, x, z in (("scattered_papers west", 9, 52), ("scattered_papers north", 18, 55), ("scattered_papers north", 8, 56)):
        r.put(what, x, y, z)
    for x, z in ((10, 54), (11, 56), (10, 56)):
        r.set("blood_decal", x, y, z, None)
    r.lamps(y + 3, [(x, z) for x in (8, 13, 19) for z in (51, 56)], broken=[(19, 51), (8, 56)])

    # Behind the purple door: what they had caught, still in its field.
    key = "magitech_containment"
    r.plan(39, y, 40, """
        N . . . . . . . . . . . . . N
        . . . . . . . . . . . . . . .
        V . . . . . . . . . . . . . W
        . . . . . . . . . . . . . . .
        . . . . # . . . . . # . . . .
        . . . . . . . . . . . . . . .
        . . . . . . # # # . . . . . T
        . . . . . . # # # . . . . . .
        . . . . . . # # # . . . . . .
        . . . . . . . . . . . . . . .
        . . . . # . . . . . # . . . Q
        q . . . . . . . . . . . . . .
        S . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . L
        N D D . c c c . k k . H . . N
    """, {"N": "tank south state=on", "V": "vital_monitor east state=on", "W": ("case west", loot(50, key)), "T": ("transit_case west", loot(48, key)),
          "Q": ("equipment_crate west", loot(48, key)), "q": "scrub_sink east", "S": "autoclave_sterilizer east", "D": "cryo_dewar north", "c": "cctv_console north", "k": "server_rack north state=on x2",
          "H": "hepa_air_scrubber north state=on", "L": ("locker west", loot(46, key))})
    for x, z in ((44, 46), (44, 47), (44, 48), (48, 46), (48, 47), (48, 48), (45, 45), (46, 45), (47, 45), (45, 49), (46, 49), (47, 49)):
        r.stencil("stripes", x, y, z)
    r.lamps(y + 5, [(x, z) for x in (40, 46, 52) for z in (40, 47, 53) if (x, z) != (46, 47)])  # that one is the core's own


def tray(r: Rooms, y: int, across: int, start: int, end: int, along: str = "x", but=()) -> None:
    """A cable tray under the ceiling the length of a corridor, wherever nothing is in its way."""
    for k in range(start, end + 1):
        x, z = (k, across) if along == "x" else (across, k)
        if k not in but and r.b.get(x, y, z)[0] == "minecraft:air":
            r.set("bunker_cable_tray", x, y, z, "east" if along == "x" else "north")
