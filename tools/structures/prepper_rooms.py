"""The rooms of the prepper bunker: build_prepper_bunker.py makes its blocks, its vaults, its rails and what is searched, and calls this.

One man dug it for a dozen people who never came. All of it still runs: the lamps are lit, the stores are full and in order, five
of the six bunks have never been slept in, and what he did to those who found the hatch is on the floor of the arena.

Old Greg goes along the ceiling rails: under them, and a block to either side, nothing stands that one walks into.
"""
from __future__ import annotations

from room_kit import BARE, RACK, SHELF, Rooms

Y = -10
HARD = "hardware_shelf {} condition=empty"
FOOD = "supermarket_shelf {} condition=empty"


def furnish(w, markers) -> None:
    rails = {(x, z) for (x, _, z), (name, _, _) in w.cells.items() if name == "apoc_facility:ceiling_rail"}
    under = {(x + dx, Y, z + dz) for x, z in rails for dx in (-1, 0, 1) for dz in (-1, 0, 1)}
    r = Rooms(w, markers, keep=under)
    mudroom(r)
    radio(r)
    power(r)
    food(r)
    arena(r)
    munitions(r)
    living(r)
    garden(r)
    medical(r)
    vaults(r)
    cabin(r)
    corridors(r)
    r.done()


def mudroom(r: Rooms) -> None:
    # Who comes down the stairs walks into sandbags; he changes and washes here.
    r.things(Y, ("crate_stack south", 29, 7), ("hazmat_rack south", 31, 7), ("hazmat_rack south", 32, 7), ("scrub_sink south", 34, 7), ("mall_trash_bin south", 35, 7),
             ("mess_bench west", 31, 9), ("mess_bench west", 31, 10), ("water_jerrycan west", 37, 9), ("crate_stack west", 37, 10), ("fuel_jerrycan east", 29, 12))
    r.row("sandbag south layers=2 damaged=false", 33, Y, 9, 35, 9)
    r.stencil("stripes", 30, Y, 15)


def radio(r: Rooms) -> None:
    # He listened to the short wave every night, and wrote down who answered.
    for x in (18, 19, 20):
        r.put("office_desk south", x, Y, 6)
    r.put("radio_station south state=on", 18, Y + 1, 6)
    r.put("scattered_papers south", 19, Y + 1, 6)
    r.put("rugged_terminal south state=on", 20, Y + 1, 6)
    r.things(Y, ("swivel_chair north", 18, 7), ("swivel_chair north", 20, 7), (SHELF.format("south"), 17, 6), ("server_rack south state=on", 25, 6),
             ("cctv_console west", 27, 7), ("cctv_console west", 27, 8), ("swivel_chair east", 26, 8), ("crate_stack west", 27, 11), ("paper_box_stack west", 27, 14),
             (SHELF.format("east"), 17, 14), (SHELF.format("east"), 17, 15), ("paper_box_stack east", 17, 10), ("tactical_map_table north", 19, 10), ("folding_chair south", 19, 9),
             ("bunk east", 27, 16), ("crate_stack north", 24, 16), ("paper_box_stack north", 18, 16))
    r.set("military_bulletin_board", 19, Y + 1, 16, "north")
    for x, z in ((19, 8), (18, 12), (24, 8)):
        r.put("scattered_papers west", x, Y, z)


def power(r: Rooms) -> None:
    # The big diesel is his pride; the two field sets carry the bunker while it is in pieces.
    r.put("marine_engine east", 49, Y, 9)
    r.things(Y, ("engine_control_panel south", 51, 10), ("switchgear_cabinet south", 48, 6), ("switchgear_cabinet south", 49, 6), ("switchgear_cabinet south", 51, 6),
             ("pipe_large axis=y x4", 39, 6), ("sump_pump east", 39, 7), ("oil_drum east", 39, 8), ("oil_drum east", 39, 9), ("rooftop_water_tank south", 57, 7),
             ("sump_pump west", 57, 10), ("cable_reel north", 52, 16), ("workbench_vise north", 53, 16), ("workbench_vise north", 54, 16), ("oil_drum north", 56, 16),
             ("crate_stack north", 43, 16), (BARE.format("north") + " x2", 45, 16), (BARE.format("north") + " x2", 47, 16), ("crate_stack north", 48, 16))
    for x in (48, 49, 51):
        r.stencil("live", x, Y, 7)
    r.put("scattered_papers north", 53, Y, 15)


def food(r: Rooms) -> None:
    # Ten years for twelve people, less what one man eats.
    r.row(FOOD.format("east"), 6, Y, 20, 6, 33, but=(21, 22, 23, 26, 27, 28, 31, 32))
    r.things(Y, (RACK.format("south") + " x3", 6, 19), (RACK.format("south") + " x3", 7, 19), ("crate_stack south", 8, 19), (RACK.format("south") + " x3", 14, 19), (RACK.format("south") + " x3", 15, 19),
             ("crate_stack south", 16, 19), ("desk west", 17, 22))
    # One walks through the island in its middle.
    for z, west, east in ((27, "crate_stack west", RACK.format("east") + " x2"), (31, RACK.format("west") + " x2", "crate_stack east")):
        r.put(west, 11, Y, z)
        r.put(east, 12, Y, z)
    r.things(Y, (RACK.format("west") + " x3", 17, 26), (RACK.format("west") + " x3", 17, 27), (RACK.format("west") + " x3", 17, 29), ("water_jerrycan west", 17, 32), ("water_jerrycan west", 17, 33),
             ("supply_pallet west", 17, 37), ("pallet_jack north", 16, 32), ("water_jerrycan north", 12, 39), ("crate_stack north", 13, 39), (RACK.format("north") + " x3", 15, 39), (RACK.format("north") + " x3", 16, 39))
    r.put("scattered_papers west", 16, Y, 21)


def arena(r: Rooms) -> None:
    # Where he welds, and where he waits: the floor stays clear, its edges are his workshop.
    r.things(Y, ("workbench_vise south", 24, 22), (BARE.format("south") + " x2", 26, 22), ("crate_stack south", 28, 22), ("oil_drum south", 34, 22), ("crate_stack south", 36, 22), ("workbench_vise south", 37, 22),
             ("oil_drum north", 24, 38), ("cable_reel north", 26, 38), (RACK.format("north") + " x3", 27, 38), (RACK.format("north") + " x3", 28, 38), ("crate_stack north", 34, 38), (BARE.format("north") + " x2", 36, 38),
             (RACK.format("east") + " x3", 23, 27), ("crate_stack east", 23, 28), ("fuel_jerrycan east", 23, 33), ("oil_drum east", 23, 34), (RACK.format("west") + " x3", 38, 26), (RACK.format("west") + " x3", 38, 27))
    for x, z in ((29, 29), (30, 28), (30, 32), (33, 28), (33, 31), (28, 34), (31, 24)):
        r.set("blood_decal", x, Y, z, None)
    for x, z in ((30, 20), (31, 20), (32, 20), (30, 40), (31, 40), (32, 40)):
        r.stencil("stripes", x, Y, z)
    for x, z in ((21, 29), (21, 30), (21, 31), (40, 29), (40, 30), (40, 31)):
        r.stencil("stripes", x, Y, z, "east")


def munitions(r: Rooms) -> None:
    # He loads his own; the sandbags look at the door from the corridor.
    r.plan(52, Y, 19, """
        . . . . . c
        . . . . . r
        . . . . . #
        . w k . . #
        . # k . . r
        . g k . . #
        . # . . . #
        . . . . . b
        . . . . . #
        . . . . . a
        . # q . . #
        . c q . . a
        . # . . . #
        . p q . . #
        . p q . . r
        . # . . . #
        . . . . . #
    """, {"c": "crate_stack west", "r": RACK.format("west") + " x3", "w": "workbench_vise west", "g": "gun_workbench west", "k": SHELF.format("east"), "b": BARE.format("west") + " x2",
          "a": "armor_stand_military west", "p": RACK.format("west") + " x2", "q": RACK.format("east") + " x2"})
    r.row("sandbag west layers=2 damaged=false", 48, Y, 28, 48, 32)
    r.things(Y, ("crate_stack east", 44, 19), (SHELF.format("east"), 44, 21), ("weapon_rack east display=rifle", 44, 27), (SHELF.format("east"), 44, 29), ("weapon_rack east display=shotgun", 44, 31), ("crate_stack east", 44, 33),
             (RACK.format("south") + " x3", 46, 19), (RACK.format("south") + " x3", 47, 19), (RACK.format("north") + " x3", 44, 40), (RACK.format("north") + " x3", 45, 40), ("crate_stack north", 48, 40),
             (RACK.format("north") + " x3", 53, 40), (RACK.format("north") + " x3", 54, 40), ("crate_stack north", 55, 40), ("oil_drum north", 57, 40), ("swivel_chair east", 52, 24))
    r.put("scattered_papers west", 52, Y, 23)


def living(r: Rooms) -> None:
    # Six bunks, and one of them slept in. A kitchen along the wall, a television with nothing on it.
    r.things(Y, ("mall_trash_bin west", 25, 44), ("kitchen_counter west", 25, 48), ("kitchen_sink west", 25, 50), ("kitchen_counter west", 25, 52), ("crate_stack west", 25, 54),
             ("bunk west x2", 15, 53), ("bunk west x2", 15, 55), ("bunk west x2", 15, 57), ("crate_stack north", 19, 57), ("laundry_rack north", 23, 57), ("folding_table west", 19, 54), ("folding_chair west", 20, 54),
             (SHELF.format("south"), 15, 44), (SHELF.format("south"), 16, 44), ("tv_old east", 15, 46), ("waiting_bench west", 18, 45), ("waiting_bench west", 18, 46), ("planter south", 18, 44),
             (SHELF.format("east"), 15, 48))
    for x, z in ((17, 47), (19, 55), (22, 48)):
        r.put("scattered_papers north", x, Y, z)


def garden(r: Rooms) -> None:
    r.things(Y, ("sump_pump east", 6, 49), ("oil_drum west", 13, 44), ("oil_drum west", 13, 45), ("workbench_vise west", 13, 47), (BARE.format("west") + " x2", 13, 53), (BARE.format("west") + " x2", 13, 54),
             ("water_jerrycan west", 13, 55), ("planter north", 7, 57), ("planter north", 8, 57), ("planter north", 10, 57), ("planter north", 11, 57), ("planter south", 7, 44), ("planter south", 8, 44),
             ("planter south", 10, 44), ("planter south", 11, 44))


def medical(r: Rooms) -> None:
    # A surgeon was to come too: his table has never been used but by the one who built it, on himself.
    r.set("surgical_lamp", 36, Y + 2, 54, "north", state="on")
    r.things(Y, ("vital_monitor west state=on", 38, 53), ("cryo_dewar west", 38, 55), ("biohazard_bin west", 38, 56), ("autoclave_sterilizer west", 38, 51), ("desk west", 36, 45), (SHELF.format("south"), 37, 44), (SHELF.format("south"), 38, 44),
             (SHELF.format("south"), 27, 44), (SHELF.format("south"), 28, 44), ("waiting_bench south", 29, 44), ("medical_screen east", 29, 47), ("wheeled_gurney north", 29, 49), ("iv_stand east", 29, 51),
             ("bed south", 34, 57), ("bed south", 36, 57), ("medical_screen east", 35, 57), ("crate_stack east", 27, 57), (SHELF.format("east"), 27, 51), (SHELF.format("east"), 27, 47))
    for x, z in ((35, 54), (36, 55)):
        r.set("blood_decal", x, Y, z, None)
    r.put("scattered_papers west", 34, Y, 46)


def vaults(r: Rooms) -> None:
    # What is to last: food and medicine.
    r.plan(7, Y, 7, """
        r r r r r . c
        . . . . . . .
        r . . . . . r
        r . . . . . r
        . . . . . . .
        w . . . . . c
        w . . . . . w
        . . . . . . .
        c . . . . . .
    """, {"r": RACK.format("south") + " x3", "c": "crate_stack south", "w": "water_jerrycan south"})
    # The arms he trades nobody.
    r.plan(45, Y, 44, """
        . a . . . s s . . b r .
        . . . . . . . . . . . .
        . . . . . . . . . . . c
        . . . . . . . . . . . .
        . n n . g . . n v o n n
    """, {"a": "weapon_rack south display=rifle", "b": "weapon_rack south display=shotgun", "r": "weapon_rack south display=smg", "s": SHELF.format("south"), "c": "crate_stack west",
          "n": RACK.format("north") + " x3", "g": "gun_workbench north", "v": "armor_stand_military north", "o": "ordnance_rack north"})
    # And if all of that falls: a bunk, a radio, and the door shut from within.
    r.plan(45, Y, 53, """
        . . . . . s s . . p p .
        . . . . . . . . . . . .
        . . . . . . . . . . . .
        B . c . . D . . . q w .
    """, {"s": SHELF.format("south"), "p": RACK.format("south") + " x3", "q": RACK.format("north") + " x3", "B": "bunk west x2", "c": "crate_stack north", "D": "desk north", "w": "water_jerrycan north"})


def corridors(r: Rooms) -> None:
    # Old Greg's rails run all round, so nothing stands here; he painted on the walls which way leads where.
    for x, z, facing in ((19, 28, "east"), (19, 32, "east"), (21, 25, "west"), (21, 36, "west"), (26, 18, "south"), (36, 18, "south"), (25, 42, "north"), (37, 42, "north"),
                         (40, 26, "east"), (40, 34, "east"), (42, 31, "west"), (42, 27, "west")):
        r.set("bunker_wall_pipes", x, Y + 1, z, facing)
    for kind, x, z, facing in (("1", 19, 22, "east"), ("2", 21, 28, "west"), ("2", 23, 20, "north"), ("3", 29, 42, "north"), ("4", 42, 33, "west"),
                               ("right", 24, 18, "south"), ("right", 34, 42, "north"), ("live", 38, 18, "south"), ("right", 19, 30, "east"), ("ahead", 40, 24, "east")):
        r.stencil(kind, x, Y + 1, z, facing, "wall")
    r.set("bunker_wall_clock", 28, Y + 1, 40, "south", state="on")
    for x, z, facing in ((28, 18, "south"), (21, 33, "west"), (24, 40, "south"), (42, 21, "west")):
        r.set("rust_stain_decal", x, Y + 1, z, facing, face="wall")


def cabin(r: Rooms) -> None:
    # A house to look like any other, for whoever comes by.
    r.things(1, ("tv_old south", 27, 27), (SHELF.format("south"), 28, 27), ("planter north", 24, 32), ("folding_chair west", 27, 28), ("clothing_rack west", 29, 31),
             ("kitchen_counter south", 33, 27), ("kitchen_sink south", 34, 27), ("kitchen_stove south", 35, 27), ("kitchen_counter south", 37, 27), ("kitchen_counter west", 37, 29), ("kitchen_counter west", 37, 30),
             ("folding_chair west", 34, 30), ("mall_trash_bin north", 37, 32), ("planter north", 34, 32),
             ("office_desk south", 27, 20), ("folding_chair north", 27, 21), (SHELF.format("south"), 25, 20), ("clothing_rack west", 29, 22), ("clothing_rack west", 29, 23),
             (BARE.format("south") + " x2", 32, 20), (BARE.format("south") + " x2", 33, 20), (BARE.format("south") + " x2", 35, 20), ("crate_stack south", 31, 20), (HARD.format("west"), 37, 23), (HARD.format("west"), 37, 22),
             ("crate_stack west", 37, 20), ("wood_debris west", 31, 23))
    for x, z in ((26, 30), (25, 22), (32, 31)):
        r.put("scattered_papers west", x, 1, z)
