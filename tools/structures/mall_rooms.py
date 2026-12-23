"""What stands in the rooms of the mega mall: build_mega_mall.py makes its halls, shops, vaults and their shelving, and calls furnish().

Coordinates are the mall's own: X 0..159, Z 0..127 from north to south, walk levels Y=-5 (the garage), 1 and 9. Those searched containers
that a room's plan arranges are here with their loot marks; how many there are in the mall is pinned by the GameTests (324: 304 open).
"""
from __future__ import annotations

from nbt_writer import FULL_CUBE_BLOCKS, loot_marks
from room_kit import BARE, EMPTY, FALLEN, RACK, SHELF, Rooms

B1, F1, F2 = -5, 1, 9
GOODS, SPILT = "supermarket_shelf {} condition=empty", "supermarket_shelf {} condition=collapsed"
TOOLS, FELL = "hardware_shelf {} condition=empty", "hardware_shelf {} condition=collapsed"
LAMPS = {"mall_ceiling_light", "industrial_lamp", "cleanroom_light_panel"}


def loot(base: int) -> dict:
    return loot_marks(base=base)


def furnish(w, markers, in_reach) -> None:
    # Room for the nests to sit and for the boss to come: more than a marker's own few blocks.
    wide = [(x, y, z) for x0, x1, y, z0, z1 in ((28, 34, F1, 61, 67), (113, 119, F1, 8, 13), (146, 151, F2, 80, 84), (67, 73, B1, 8, 13),
             (77, 83, F1, 51, 57))
            for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)]
    r = Rooms(w, markers, keep=[*wide, *in_reach])
    garage(r)
    garage_rooms(r)
    grocery(r)
    warehouse(r)
    idea(r)
    oli(r)
    shops_below(r)
    promenade(r)
    shops_above(r)
    food(r)
    administration(r)
    upstairs_west(r)
    upstairs_east(r)
    forecourt(r)
    lights(r)
    r.done()


def table(r: Rooms, x: int, y: int, z: int, seats: str = "ns", what: str = "food_court_table north") -> None:
    """A table and its chairs, on the sides ``seats`` names."""
    r.put(what, x, y, z)
    for side in seats:
        dx, dz, looks = {"n": (0, -1, "south"), "s": (0, 1, "north"), "w": (-1, 0, "east"), "e": (1, 0, "west")}[side]
        r.put(f"folding_chair {looks}", x + dx, y, z + dz)


# ------------------------------------------------------------------------------------------------------------------- the garage

PARKED = {"s": "sedan_wreck", "k": "kei_car", "v": "kei_van", "t": "kei_truck"}


def parking(r: Rooms, x0: int, z: int, north: str, south: str) -> None:
    """Two rows of bays with a strip between them (its middle at ``z``), lines from ``x0`` on every three blocks. A letter is what stands
    in a bay: a car nose in, in capitals backed in; ``c`` trolleys, ``x`` crates, ``.`` nothing."""
    for bays, way, front in ((north, -1, "south"), (south, 1, "north")):
        if not bays:
            continue
        rows = [z + way * k for k in range(2, 6)]
        for i in range(len(bays) + 1):
            for at in rows:
                if r.b.get(x0 + 3 * i, B1 - 1, at)[0] == "apoc_facility:asphalt_road":
                    r.b.set(x0 + 3 * i, B1 - 1, at, "apoc_facility:road_line_white", {"facing": "north"})
        for i, c in enumerate(bays):
            x = x0 + 3 * i + 1
            if c.lower() in PARKED:
                looks = front if c.islower() else "north" if front == "south" else "south"
                at = rows[0] if c.islower() else rows[-1]
                r.put(f"{PARKED[c.lower()]} {looks}", x + (looks == "south"), B1, at, loot(16) if c.lower() != "s" else None)
            elif c == "c":
                r.things(B1, (f"shopping_cart {front}", x, rows[1]), (f"shopping_cart {front}", x, rows[2]), ("shopping_cart west", x + 1, rows[3]))
            elif c == "x":
                r.things(B1, ("crate_stack north x2", x, rows[1]), ("crate_stack north", x + 1, rows[1]), ("supply_pallet north", x, rows[2]))


def garage(r: Rooms) -> None:
    y = B1
    # Those who drove here and never drove off: rows of cars one fights between, the ways out barred by what was at hand.
    parking(r, 9, 35, "Ss.s.ks.xSs..", "s.S.cs.sS.s..")
    parking(r, 9, 68, "s.Ss.xs.s.Sc.", ".s..s.v.ss.S.")
    parking(r, 52, 35, "s.Ss..sSx.s.tS.s.csS.s", ".sSx.s.......ss.S.x.s.")
    parking(r, 52, 66, ".Sc.s.sSs...s.Ks.xs.s.", ".s..x.sS.cs.sS..s..Ss.")
    parking(r, 121, 35, "s.xsS..v.s", ".Ss..cs.S.")
    parking(r, 121, 68, ".sS.xs.Ss.", "s.c..Ss.s.")
    parking(r, 30, 97, "s.Ss.c", "")
    parking(r, 53, 97, "s..Ss...s.Ss.s.c.s.S.", "")
    parking(r, 121, 97, "s.S.", "")
    parking(r, 137, 97, "x.s.", "")
    for what, x, z in (("kei_car south", 13, 11), ("kei_van west", 46, 66), ("kei_van north", 98, 99), ("kei_car north", 146, 99)):
        r.put(what, x, y, z, loot(16))
    for what, x, z in (("sedan_wreck south", 21, 11), ("sedan_wreck south", 29, 11), ("sedan_wreck south", 41, 11), ("sedan_wreck north", 32, 99),
            ("sedan_wreck north", 40, 99), ("sedan_wreck west", 46, 80), ("sedan_wreck south", 86, 11),
                       ("sedan_wreck south", 94, 11), ("sedan_wreck south", 106, 11), ("sedan_wreck north", 82, 99), ("sedan_wreck north", 106, 99),
                       ("sedan_wreck east", 55, 76), ("sedan_wreck south", 128, 11), ("sedan_wreck west", 148, 82),
                       ("box_truck_wreck west", 88, 88), ("sedan_wreck west", 95, 77), ("sedan_wreck east", 126, 82), ("sedan_wreck west", 34, 22),
                       ("sedan_wreck east", 100, 22)):
        r.put(what, x, y, z)
    # The bays along the walls
    for x0, x1, z0 in ((10, 48, 8), (30, 48, 99), (84, 118, 8), (78, 118, 99), (122, 136, 8), (138, 150, 99)):
        for x in range(x0, x1 + 1, 4):
            for z in range(z0, z0 + 4):
                if r.b.get(x, y - 1, z)[0] == "apoc_facility:asphalt_road":
                    r.b.set(x, y - 1, z, "apoc_facility:road_line_white", {"facing": "north"})
    # The portals between the sectors
    r.things(y, ("jersey_barrier west", 49, 54), ("jersey_barrier west", 49, 55), ("sandbag west layers=2 damaged=false", 49, 58),
             ("sandbag west layers=2 damaged=true", 49, 59),
             ("jersey_barrier west", 49, 25), ("jersey_barrier west", 49, 28), ("traffic_barrier west", 51, 87), ("traffic_cone west", 51, 85),
             ("czech_hedgehog west", 119, 57),
             ("jersey_barrier east", 121, 54), ("jersey_barrier east", 121, 55), ("sandbag east layers=2 damaged=false", 121, 58),
             ("sandbag east layers=2 damaged=false", 121, 59),
             ("traffic_cone west", 121, 25), ("traffic_barrier west", 119, 28), ("traffic_barrier west", 119, 86), ("jersey_barrier west", 119, 89))
    # Trolleys by the stairs, and what was let fall
    r.things(y, ("shopping_cart south", 23, 100), ("shopping_cart west", 29, 96), ("shopping_cart east", 68, 82), ("shopping_cart north", 72, 81),
             ("shopping_cart south", 73, 24),
             ("shopping_cart west", 78, 25), ("shopping_cart north", 131, 100), ("shopping_cart east", 137, 97), ("shopping_cart west", 39, 58),
             ("shopping_cart south", 99, 60),
             ("crate_stack west", 34, 45), ("crate_stack north", 35, 45), ("supply_pallet north", 33, 46), ("oil_drum north", 65, 25),
             ("oil_drum west", 66, 25), ("fuel_jerrycan north", 66, 26),
             ("sandbag south layers=2 damaged=false", 78, 56), ("sandbag south layers=2 damaged=true", 82, 56), ("sleeping_bag north", 57, 94),
             ("sleeping_bag east", 56, 97), ("traffic_cone north", 90, 57),
             ("concrete_rubble north size=large", 108, 58), ("concrete_rubble east size=medium", 109, 60),
             ("concrete_rubble west size=small", 107, 60), ("broken_slab north", 110, 55),
             ("oil_drum north", 144, 44), ("oil_drum north", 145, 44), ("traffic_barrier north", 134, 86),
             ("traffic_barrier north", 26, 56), ("jersey_barrier north", 30, 86), ("jersey_barrier north", 31, 86),
             ("traffic_barrier west", 92, 24), ("jersey_barrier west", 92, 74), ("jersey_barrier west", 92, 75),
             ("mall_trash_bin east", 72, 87), ("mall_trash_bin west", 28, 98), ("body_bag south", 60, 60), ("body_bag east", 100, 84),
             ("caution_a_frame south", 69, 80),
             ("fallen_door north", 47, 69), ("jersey_barrier west", 104, 88), ("traffic_cone north", 102, 86),
             ("ballistic_shield_wall north", 80, 57))
    for x, z in ((60, 62), (61, 61), (79, 58), (81, 59), (99, 84), (98, 85), (30, 89), (31, 90), (56, 95), (108, 56)):
        r.set("blood_decal", x, y, z, None)
    for x, z in ((33, 97), (99, 97), (47, 62), (88, 20)):
        r.set("broken_glass_debris", x, y, z, "north")
    for x, z, way in ((24, 57, "east"), (58, 57, "west"), (106, 57, "east"), (140, 57, "west"), (37, 78, "south"), (93, 24, "north"),
            (66, 87, "east")):
        r.stencil("ahead", x, y, z, way)
    for x, z in ((50, 57), (50, 27), (50, 86), (120, 56), (120, 26), (120, 87)):
        r.stencil("stripes", x, y, z)


def garage_rooms(r: Rooms) -> None:
    y = B1
    # The guards' booth: the last shift slept under its own screens.
    r.plan(59, y, 83, """
        f x . p .
        . . . . #
        # . . . b
        . . . . b
        . v v . .
        . # . # c
        . . . . w
    """, {"f": SHELF.format("south"), "x": "paper_box_stack south", "p": "water_dispenser_military south", "b": "sleeping_bag west", "v": "swivel_chair south",
          "c": "cctv_console west", "w": "mall_trash_bin west"})
    r.set("briefing_board", 59, y + 1, 87, "east")
    r.put("scattered_papers north", 61, y, 85)
    r.lamps(y + 3, [(61, 86)])

    # The pump room: pumps along the wall under their main, the drain, spares on the shelf.
    r.plan(11, y, 85, """
        . . . . . . . . . . s
        . . . . . . . . . . s
        . . . . . . . . . . .
        . # . . . . . . . . .
        . # . . . . . . . . .
        . # . . P . P . P . .
        . # . . . . . . . . .
        . # . . . . . . . . .
        . # . . . . . . . . .
        . . . . . . . . . . .
        . . . . t t . . . . w
        . # . # t t . o o . .
        . . . . . . . . . . k
    """, {"s": "switchgear_cabinet west", "P": "sump_pump south + pipe_large axis=y x2", "t": "tank_shell x2", "w": "workbench_vise west", "o": "oil_drum north", "k": "cable_reel west"})
    for x in range(11, 22):
        r.put("pipe_valve south" if x in (15, 19) else "pipe_large axis=x", x, y + 2, 91)
    r.put("caution_a_frame south", 18, y, 88)
    r.lamps(y + 3, [(13, 87), (19, 94)], broken=[(13, 87)])

    # The freight cage.
    r.plan(11, y, 47, """
        r e . . e r e . x x .
        . # . . . . . . . . .
        . . . . . . . . . . .
        . . . # . . . . . . .
        . . . . . . . . . . .
        . # . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . p p . . .
        . . . . . . . . . . .
        . . # # # # # # # . o
        . . . . . . . . . . o
    """, {"r": RACK.format("south") + " x2", "e": EMPTY.format("south") + " x2", "x": "crate_stack south", "p": "supply_pallet south", "o": "oil_drum west"})
    r.lamps(y + 3, [(16, 52)])

    # Cold chain staging: what was due upstairs, still on its pallets, thawed long ago.
    r.plan(57, y, 11, """
        . . . . . . . x x . .
        . # . # . . . . # . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        d . . . . . . . . . .
        d . . . . . . . # . x
        . . . . . . . . . . .
        . . . . . . . . . . .
        c c . . . . . . j . s
    """, {"x": "crate_stack south x2", "d": "cryo_dewar east", "c": "clothing_rack north", "j": "pallet_jack north", "s": "scrub_sink north"})
    r.lamps(y + 3, [(60, 15), (65, 15)], broken=[(60, 15)])

    # The switchgear room: the boards that fed the mall, and the one that burnt.
    r.plan(139, y, 47, """
        . . . . . . s s s s .
        . . . # . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . t . t . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        k . . . . . . . . # .
        k . . . . . . . . k .
        w f . g . o . . . . .
    """, {"s": "switchgear_cabinet south", "t": "transformer_unit west", "k": "server_rack east state=off", "w": "workbench_vise north", "f": SHELF.format("north"),
          "g": "trailer_generator north state=off", "o": "cable_reel north"})
    r.stencil("live", 144, y + 1, 47, "south", "wall")
    for x, z in ((147, 48), (148, 49), (146, 49)):
        r.put("ash_scorch_decal north", x, y, z)
    r.put("scattered_papers east", 141, y, 55)
    r.put("fire_extinguisher east", 139, y, 51)
    r.lamps(y + 3, [(142, 50), (147, 55)], broken=[(147, 55)])

    # The workshop behind the wire.
    r.plan(139, y, 15, """
        t t . . . d d . o o .
        . . . . . . . . . . .
        . . . . . . . . . # .
        . . . . . . . . . v .
        . . . . . . . . . . .
        . . . g . . j . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . # .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . # # # # # # . . r
        . . . . . . . . . . r
    """, {"t": TOOLS.format("south"), "d": "oil_drum south", "o": "crate_stack south", "v": "workbench_vise west", "g": "field_generator south state=broken", "j": "pallet_jack east", "r": "cable_reel west"})
    r.lamps(y + 3, [(144, 21)])


# ------------------------------------------------------------------------------------------------------------------ the groceries

def grocery(r: Rooms) -> None:
    y = F1
    # The walk-in freezer: when the hospital's was full, they brought them here.
    r.floor(9, 0, 9, 23, 20, "cleanroom_floor_tile")
    r.plan(9, y, 9, """
        x . . . . . . . . . . . . . .
        . # . # # # # # # # # # . # .
        . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . .
        . # . . . . . . . . . . . . .
        . . . . e r . . . . . . . . .
        . . . . n m . . . g . . . . .
        . # . . . . . . . . . . . . .
        . . . . . . . . . . b . b . b
        . . . . . . . . . . . . . . .
        . . . . . . . . . . b . b . b
        x x . . . . . . h . . . . . .
    """, {"x": "crate_stack east", "e": EMPTY.format("south") + " x2", "r": RACK.format("south") + " x2", "n": RACK.format("north") + " x2", "m": EMPTY.format("north") + " x2",
          "g": "wheeled_gurney east", "b": "body_bag north", "h": "hepa_air_scrubber north state=broken"})
    r.lamps(y + 4, [(12, 14), (20, 13)], broken=[(12, 14)])

    # The butcher's and the deli counter.
    r.plan(25, y, 9, """
        k k . . . . . . . n n n t c c k s s .
        . . . # . . . # . . . . . . . . . # .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . # d # d # d # d . . m m m m . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . a .
        g . . . . . . . . . . . . . . . . . p
    """, {"k": "kitchen_counter south", "n": GOODS.format("south") + " x2", "t": "kitchen_sink south", "c": "kitchen_counter south", "s": SPILT.format("south") + " x2", "d": "canteen_counter south",
          "m": "display_showcase south", "g": "mall_trash_bin east", "p": "paper_box_stack north", "a": "retractable_belt_post north"})
    for x, z in ((30, 13), (31, 12), (36, 17)):
        r.set("blood_decal", x, y, z, None)
    r.put("broken_glass_debris north", 38, y, 16)
    r.put("caution_a_frame north", 33, y, 17)

    # Bread and fruit: islands of crates between the shelves.
    for x in (19, 29):
        r.things(y, ("supply_pallet north", x, 26), ("crate_stack north x2", x, 27), ("crate_stack north", x + 1, 27),
                 ("supply_pallet north", x + 1, 31), ("crate_stack west", x, 31), ("paper_box_stack north", x, 32))
    r.things(y, ("crate_stack south", 9, 24), ("crate_stack south x2", 8, 24), ("planter east", 8, 28), ("crate_stack east", 8, 32),
             ("shopping_cart east", 11, 30), ("shopping_cart south", 30, 37), ("shopping_cart west", 12, 38),
             ("display_showcase south", 38, 24), ("display_showcase south", 39, 24), ("display_showcase south", 40, 24), ("planter west", 43, 28),
             ("crate_stack west", 43, 25), ("supply_pallet west", 42, 38),
             ("standing_board south", 32, 23), ("canteen_counter south", 11, 23), ("canteen_counter south", 12, 23),
             ("canteen_counter south", 13, 23), ("retractable_belt_post north", 16, 38), ("retractable_belt_post north", 36, 38),
             ("mall_trash_bin south", 21, 38), ("mall_trash_bin south", 41, 39), ("shopping_cart north", 26, 40), ("shopping_cart north", 25, 39),
             ("wood_debris east", 22, 34), ("standing_board south", 9, 36))
    r.put("scattered_papers east", 18, y, 35)
    r.put("scattered_papers north", 40, y, 33)

    # Along the back wall, milk and drinks; the way past it is broken up by what fell and what was dropped.
    for what, x, z in (("supply_pallet south", 53, 11), ("crate_stack south", 53, 12), ("crate_stack south", 54, 12),
            ("shopping_cart west", 60, 10), ("supply_pallet south", 80, 12), ("crate_stack south", 81, 12),
                       ("roof_debris south", 88, 11), ("roof_debris south", 89, 12), ("wood_debris south", 88, 12), ("shopping_cart south", 95, 12),
                       ("crate_stack south", 102, 10), ("crate_stack south", 102, 11),
                       ("caution_a_frame south", 99, 12), ("mall_trash_bin south", 47, 9), ("pallet_jack south", 108, 12),
                       ("supply_pallet south", 107, 12), ("shopping_cart west", 48, 13), ("body_bag east", 64, 12)):
        r.put(what, x, y, z)
    for x, z in ((51, 10), (57, 11), (85, 10), (91, 11), (105, 10)):
        r.set("broken_glass_debris", x, y, z, "north")
    # Between the shelves
    for what, x, z in (("shopping_cart north", 55, 17), ("shopping_cart south", 62, 16), ("crate_stack south", 69, 19),
            ("crate_stack south", 69, 20), ("supply_pallet south", 81, 18), ("shopping_cart east", 88, 15), ("crate_stack west", 102, 18),
                       ("shopping_cart south", 109, 17), ("supply_pallet north", 55, 27), ("crate_stack north", 55, 28),
                       ("shopping_cart west", 62, 29), ("roof_debris north", 81, 28), ("shopping_cart north", 88, 30), ("crate_stack north", 102, 26),
                       ("crate_stack north", 95, 29), ("supply_pallet north", 95, 28), ("shopping_cart east", 48, 29),
                       ("standing_board south", 58, 21), ("standing_board north", 98, 24), ("crate_stack south x2", 72, 24),
                       ("crate_stack south", 73, 24), ("supply_pallet west", 80, 23),
                       ("crate_stack west", 81, 23), ("crate_stack west", 81, 22), ("shopping_cart east", 106, 22), ("planter east", 48, 23),
                       ("wood_debris north", 78, 27), ("shopping_cart south", 69, 27), ("shopping_cart west", 112, 27), ("crate_stack west", 112, 11),
                       ("mall_trash_bin south", 113, 23), ("sandbag north layers=2 damaged=true", 77, 25),
                       ("sandbag north layers=2 damaged=false", 78, 25)):
        r.put(what, x, y, z)
    for x, z in ((56, 22), (70, 22), (90, 22), (100, 23), (79, 30), (61, 26)):
        r.set("scattered_papers", x, y, z, "east" if x % 2 else "north")
    for x, z in ((65, 12), (66, 11), (79, 24), (78, 24)):
        r.set("blood_decal", x, y, z, None)
    # The tills: trolleys in their rows by the way in, belts between the lanes
    for z in (37, 38, 39):
        r.put("shopping_cart west", 47, y, z)
        if z != 38:
            r.put("shopping_cart west", 112, y, z)
    for x in (54, 61, 68, 89, 95, 102):
        r.put("retractable_belt_post north", x, y, 37)
    r.things(y, ("mall_trash_bin south", 57, 40), ("mall_trash_bin south", 98, 40), ("planter north", 64, 34), ("waiting_bench north", 63, 34),
             ("planter north", 97, 34), ("waiting_bench north", 98, 34), ("shopping_cart south", 70, 36),
             ("shopping_cart east", 90, 35), ("standing_board north", 86, 38), ("crate_stack north", 86, 33), ("crate_stack north", 73, 33),
             ("scattered_papers north", 60, 37), ("scattered_papers east", 96, 38),
             ("sandbag south layers=2 damaged=false", 78, 40), ("sandbag south layers=2 damaged=false", 79, 40), ("fallen_door north", 105, 40),
             ("scattered_papers north", 79, 36))
    r.lamps(y + 2, [(80, 35)])


def warehouse(r: Rooms) -> None:
    y = F1
    # The bulk store east of the groceries.
    for what, x, z in (("supply_pallet south", 121, 10), ("crate_stack south x2", 122, 10), ("crate_stack south", 122, 11),
            ("crate_stack south x2", 129, 9), ("crate_stack south", 130, 9), ("supply_pallet south", 129, 11), ("oil_drum south", 137, 9),
            ("oil_drum south", 136, 9),
                       ("forklift_wreck west", 121, 37), ("crate_stack north", 126, 38), ("crate_stack north x2", 127, 39),
                       ("supply_pallet north", 132, 38), ("crate_stack north", 133, 38), ("paper_box_stack west", 137, 28),
                       ("paper_box_stack west", 137, 29),
                       ("crate_stack west", 137, 36), ("shopping_cart south", 116, 37), ("supply_pallet west", 116, 26),
                       ("crate_stack west", 116, 27), ("oil_drum east", 115, 23), ("oil_drum east", 115, 24), ("pallet_jack west", 134, 23),
                       ("wood_debris north", 122, 17),
                       ("roof_debris north", 129, 30), ("crate_stack north", 122, 29), ("mall_trash_bin west", 137, 13),
                       ("fire_extinguisher west", 137, 19), ("cable_reel north", 118, 40), ("crate_stack south", 136, 17)):
        r.put(what, x, y, z)
    for x, z in ((123, 15), (130, 27), (121, 32)):
        r.set("scattered_papers", x, y, z, "north")
    r.set("blood_decal", 122, y, 24, None)
    r.set("blood_decal", 124, y, 24, None)

    # The staff's break room.
    r.plan(139, y, 8, """
        k k s t . w . . f f . . V
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . e m e . . . . . .
        . . . . e m e . . . . . .
        . . . . . . . . . c . . .
        . . . . . . . . i T j . .
        . . . . . . . . . n . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . L
        . . . . . . . . . . . . L
        . . . . b . . . . . . . a
        . . . . . . . . . . . . .
        q . . . . . . . . . . . x
        B B . v . P . . . g . u x
    """, {"k": "kitchen_counter south", "s": "kitchen_sink south", "t": "kitchen_stove south", "w": "water_dispenser_military south", "f": SHELF.format("south") + " x2", "V": ("vending_machine west", loot(15)),
          "m": "mess_table east", "e": "mess_bench east", "T": "food_court_table north", "c": "folding_chair south", "n": "folding_chair north",
                   "i": "folding_chair east", "j": "folding_chair west", "L": ("locker west", loot(16)), "a": "clothing_rack west",
                   "b": "low_table north",
          "q": "waiting_bench east", "B": "waiting_bench north", "v": "tv_old north", "P": "planter north", "g": "mall_trash_bin north",
                   "u": "paper_box_stack north", "x": "crate_stack north"})
    r.set("military_bulletin_board", 139, y + 1, 19, "east")
    r.set("bunker_wall_clock", 145, y + 2, 8, "south", state="off")
    r.put("sleeping_bag north", 145, y, 22)
    r.put("scattered_papers north", 143, y, 18)
    r.lamps(y + 5, [(142, 12), (148, 12), (142, 20), (148, 20)], broken=[(148, 12)], off=[(142, 20)], name="mall_ceiling_light")

    # The supervisor's office.
    r.plan(139, y, 26, """
        f f f . . . F . f f . . S
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . D G . . D G . . p
        . . . . D G . . . . . . p
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . n . . . . .
        x . . . . . . m . . . . c
        x . . . . . . h . . . . c
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        b b . P . g . . . f f . r
    """, {"f": SHELF.format("south") + " x2", "F": ("medical_file_cabinet south", loot(18)), "S": ("commercial_safe west", loot(24)), "D": "desk west", "G": "desk east", "p": "paper_box_stack west",
          "m": "folding_table north", "n": "folding_chair south", "h": "folding_chair north", "x": "crate_stack east", "c": "cctv_console west",
                   "b": "paper_box_stack north", "P": "photocopier north", "g": "mall_trash_bin north", "r": "rugged_terminal north state=on"})
    r.set("briefing_board", 151, y + 1, 32, "west")
    r.put("swivel_chair east", 150, y, 36)
    for x, z in ((145, 32), (142, 36), (149, 28)):
        r.set("scattered_papers", x, y, z, "north")
    r.lamps(y + 5, [(142, 29), (148, 29), (145, 36)], broken=[(148, 29)], name="mall_ceiling_light")


# -------------------------------------------------------------------------------------------------------------- the furniture house

def idea(r: Rooms) -> None:
    y = F1
    b = r.b
    # The tills.
    for z in (100, 101):
        for x in (13, 17, 33):
            r.put("shopping_cart east", x + z % 2, y, z)
    for x in (15, 22, 32, 39):
        r.put("retractable_belt_post north", x, y, 94)
        r.put("retractable_belt_post south", x, y, 95)
    r.things(y, ("crate_stack south", 9, 93), ("crate_stack south x2", 8, 93), ("planter east", 8, 97), ("planter west", 48, 97),
             ("waiting_bench east", 8, 99), ("waiting_bench east", 8, 100), ("reception_counter south", 32, 99), ("swivel_chair south", 31, 98),
             ("standing_board south", 24, 100), ("mall_trash_bin south", 40, 100), ("shopping_cart south", 38, 94),
             ("shopping_cart north", 47, 101), ("shopping_cart north", 46, 101), ("crate_stack south", 30, 93), ("crate_stack south", 31, 93),
             ("supply_pallet west", 48, 93), ("crate_stack west", 47, 93), ("scattered_papers north", 20, 98), ("scattered_papers east", 37, 98),
             ("caution_a_frame south", 28, 101))

    # The dock, and its office.
    r.plan(8, y, 77, """
        f f . F . x
        . . . . . .
        . . . . . .
        . . . . . .
        r . . D . .
        c . . . . w
    """, {"f": SHELF.format("south"), "F": ("medical_file_cabinet south", loot(18)), "x": "paper_box_stack south", "D": "desk west", "r": "rugged_terminal east state=on", "c": "paper_box_stack north", "w": "water_dispenser_military north"})
    r.lamps(y + 5, [(11, 80)], name="mall_ceiling_light")
    r.things(y, ("crate_stack south", 18, 77), ("crate_stack south x2", 19, 77), ("supply_pallet west", 19, 78), ("crate_stack east", 8, 84),
             ("crate_stack west", 19, 86), ("crate_stack west", 19, 87), ("supply_pallet north", 13, 90),
             ("crate_stack north", 12, 90), ("oil_drum north", 18, 90), ("oil_drum north", 19, 90), ("scattered_papers north", 17, 80),
             ("wood_debris north", 13, 86), ("fire_extinguisher south", 16, 77))
    r.lamps(y + 5, [(17, 81), (12, 87)], broken=[(12, 87)])

    # The show rooms, each a home nobody lived in; then some did. Living rooms:
    b.fill(27, 1, 86, 27, 4, 90, "apoc_facility:mall_cladding_ivory")
    r.plan(21, y, 76, """
        P . . . . . . . . . . . P
        . . . . . . . . . . . # .
        . . . . . . . . . . . # .
        . . . . # . . . . . . # .
        . . . . # . . . . . . # .
        . . . . . . . . . . . # .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        P . . . . . . . . . . . P
        . . . c . . # . . . . . .
        t . # . l . # b . l . v .
        . . . c . . # b . . . . .
        . . . . . . # . . . . . .
        f f . s . . # f s s . g g
    """, {"P": "planter south", "t": "tv_old east", "c": "floor_cushion east", "l": "low_table north", "b": "waiting_bench east", "v": "tv_old west", "f": SHELF.format("north") + " x2",
          "s": "waiting_bench north", "g": "paper_box_stack north"})
    r.things(y, ("sleeping_bag east", 29, 89), ("standing_board north", 28, 77), ("crate_stack south", 22, 76))
    # Kitchens:
    r.plan(35, y, 76, """
        P . . . . . . . . . . . . f
        . . . . . . . . . . . . . f
        . . . . . . . . . . . # . .
        . . . . . . . . . . . . . .
        . . . # # . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . n . . . . . .
        . . . . . . e # w . . . . .
        . . . . . . . h . . . . . .
        . . . . . . . . . . . . . P
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . k k s t k . k k .
    """, {"P": "planter south", "f": SHELF.format("west") + " x2", "n": "folding_chair south", "h": "folding_chair north", "e": "folding_chair east", "w": "folding_chair west", "k": "kitchen_counter north", "s": "kitchen_sink north", "t": "kitchen_stove north"})
    r.things(y, ("bar_stool north", 38, 79), ("bar_stool north", 39, 81), ("broken_glass_debris north", 41, 87), ("standing_board north", 37, 77),
             ("body_bag east", 43, 88))
    r.set("blood_decal", 44, y, 87, None)
    # Bedrooms, in the west wing and east of it:
    b.fill(14, 1, 62, 14, 4, 65, "apoc_facility:mall_cladding_ivory")
    b.fill(20, 1, 69, 20, 4, 75, "apoc_facility:mall_cladding_ivory")
    r.plan(8, y, 62, """
        f f . . . . # W . . . f
        . . . . . . # . . . . .
        . . . . . . # . . . . .
        . . # # . . # W . . . .
        . . . . . . . . . . . .
        . . . . . . . . . . . P
        P . . . . . . . . . . .
        . . . . . . . . . . . .
        F . . . . . . . . . . .
        . . . . . . . . . . . .
        . . . # . . . . . . . .
        F . . . . . . . . . . .
        . . . . . . . . . . . .
        x x . . . . . . . . . b
    """, {"f": SHELF.format("south") + " x2", "W": "bunk west x2", "P": "planter east", "F": "futon west", "x": "crate_stack east", "b": "paper_box_stack north"})
    r.things(y, ("low_table north", 12, 64), ("standing_board north", 17, 74), ("floor_cushion north", 17, 64), ("scattered_papers east", 16, 68))
    r.plan(21, y, 66, """
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        F . . . . . . . . . . . .
        . . . . . . . . . . . . .
        F . . # # # # # # # . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        P . c . . c . . . . . . x
    """, {"F": "futon west", "P": "planter north", "c": "clothing_rack north", "x": "crate_stack north"})
    r.things(y, ("clothing_rack south", 22, 62), ("wood_debris north", 23, 68))
    # The study:
    r.plan(35, y, 62, """
        f f . . . . . . . . f f f f
        . . . . . . . . . . . . . .
        . . . . . . . . . . . # . .
        . . . . . # . . . . . # . .
        . . . . . # . . . . . # . .
        . . . . . . . . . . . # . .
        . . . . . . . . . . . # . .
        . . . . . . . . . . . # . .
        . . . . . . . . . . . # . .
        . . D G . . . . . . . # . .
        . . . . . . . . . . . . . .
        . . D G . . . . . . . . . P
        P . . . . . . . . . . . . x
    """, {"f": SHELF.format("south") + " x2", "D": "desk west", "G": "desk east", "P": "planter north", "x": "paper_box_stack north"})
    r.things(y, ("scattered_papers north", 40, 69), ("scattered_papers east", 37, 65), ("cubicle_partition north", 37, 72),
             ("cubicle_partition north", 38, 72), ("standing_board north", 45, 74))

    # Rooms on show inside the show rooms: a mat and a tea table, sleeping places between short walls, a second kitchen
    for x, z in ((13, 68), (31, 83), (31, 72)):
        b.fill(x - 1, 0, z - 1, x + 1, 0, z + 1, "apoc_facility:tatami", {"facing": "north"})
        r.things(y, ("low_table north", x, z), ("floor_cushion east", x - 1, z), ("floor_cushion west", x + 1, z), ("floor_cushion north", x, z + 1))
    b.fill(42, 1, 76, 42, 3, 79, "apoc_facility:mall_cladding_ivory")
    r.things(y, ("kitchen_counter east", 43, 76), ("kitchen_stove east", 43, 77), ("kitchen_sink east", 43, 78), ("kitchen_counter east", 43, 79),
             ("food_court_table north", 46, 80), ("folding_chair west", 47, 80), ("planter west", 41, 76))
    b.fill(24, 1, 62, 24, 3, 65, "apoc_facility:mall_cladding_ivory")
    r.things(y, ("futon west", 25, 63), ("low_table north", 25, 65), ("clothing_rack south", 26, 62))
    r.things(y, ("waiting_bench south", 39, 64), ("waiting_bench south", 38, 64), ("low_table north", 38, 66), ("planter south", 37, 64),
             ("desk west", 43, 67), ("desk west", 43, 68), ("cubicle_partition north", 43, 66), ("standing_board north", 41, 73))

    # The self-service store: pallets at the ends of the racks.
    for what, x, z in (("supply_pallet south", 34, 43), ("crate_stack south", 35, 43), ("crate_stack south x2", 40, 43),
            ("supply_pallet south", 22, 43), ("crate_stack south", 23, 43), ("crate_stack north", 29, 49), ("supply_pallet north", 29, 50),
                       ("crate_stack north", 34, 56), ("wood_debris north", 28, 54), ("shopping_cart south", 40, 47), ("crate_stack west", 47, 48),
                       ("crate_stack west x2", 48, 48), ("supply_pallet west", 47, 54), ("crate_stack west", 48, 55), ("oil_drum west", 48, 43),
                       ("crate_stack north", 26, 59), ("crate_stack north", 31, 59), ("supply_pallet north", 32, 59),
                       ("shopping_cart east", 36, 59), ("mall_trash_bin north", 45, 60), ("shopping_cart west", 46, 59),
                       ("crate_stack north x2", 9, 60), ("crate_stack north", 10, 60),
                       ("supply_pallet north", 11, 60), ("pallet_jack east", 14, 58), ("crate_stack south", 12, 43),
                       ("crate_stack south x2", 11, 43), ("supply_pallet south", 14, 44), ("crate_stack east", 8, 48), ("crate_stack east", 8, 52),
                       ("paper_box_stack east", 8, 50),
                       ("standing_board south", 19, 58), ("shopping_cart north", 18, 44), ("crate_stack south", 16, 43)):
        r.put(what, x, y, z)
    for x, z in ((33, 48), (39, 55), (46, 51), (22, 57), (15, 57)):
        r.set("scattered_papers", x, y, z, "north")
    r.lamps(y + 5, [(10, 57), (16, 57), (10, 44), (18, 44)], broken=[(16, 57)], name="mall_ceiling_light")


# ------------------------------------------------------------------------------------------------------------------ the hardware hall

def oli(r: Rooms) -> None:
    y = F1
    # Tools for hire.
    r.plan(111, y, 89, """
        . . . . . . g . t
        . . . . . . . . t
        . # . . . . . . .
        . . . c . . . . .
        . . . # . . . . .
        f . . c . . . . .
        f . . . . . . . .
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . .
        . # # # # # # # .
        . . . . . . . . .
        r r . j . . x x .
    """, {"g": "field_generator south state=off", "t": "cable_reel west", "c": "canteen_counter east", "f": TOOLS.format("east") + " x2", "r": "workbench_vise north", "j": "paper_box_stack north", "x": "crate_stack north"})
    r.things(y, ("trailer_generator north state=broken", 117, 97), ("swivel_chair east", 113, 93), ("scattered_papers north", 116, 92))
    r.lamps(y + 5, [(114, 92), (117, 97)], broken=[(117, 97)], name="mall_ceiling_light")

    # The tills, and the garden things before them.
    for x in (127, 133, 137, 143):
        r.put("retractable_belt_post north", x, y, 94 if x < 130 or x > 140 else 93 if x == 137 else 101)
    r.things(y, ("shopping_cart south", 127, 101), ("shopping_cart south", 128, 101), ("shopping_cart south", 129, 101),
             ("shopping_cart west", 143, 100), ("planter south", 122, 89), ("planter south", 128, 89),
             ("planter south", 129, 89), ("supply_pallet south", 130, 89), ("crate_stack south", 131, 89), ("crate_stack south x2", 132, 89),
             ("wood_debris north", 128, 92), ("crate_stack west", 151, 93), ("crate_stack west x2", 151, 94), ("supply_pallet west", 150, 93),
             ("pallet_jack south", 147, 91), ("planter west", 151, 99), ("planter west", 151, 100), ("waiting_bench east", 121, 99),
             ("waiting_bench east", 121, 100), ("mall_trash_bin east", 121, 101), ("standing_board south", 126, 99),
             ("supply_pallet south", 144, 89), ("crate_stack south", 145, 89),
             ("shopping_cart south", 138, 99), ("caution_a_frame north", 131, 97), ("scattered_papers north", 142, 97), ("body_bag north", 148, 98))
    r.set("blood_decal", 146, y, 99, None)

    # Bathrooms on show, along the west wall; seedlings and garden furniture before the racks.
    b = r.b
    for z in (64, 68, 72):
        b.fill(111, 1, z, 113, 3, z, "apoc_facility:town_tile_white")
    b.fill(111, 1, 63, 111, 3, 75, "apoc_facility:town_tile_white")
    r.things(y, ("bathtub_home east", 112, 65), ("toilet_home east", 112, 67), ("kitchen_sink east", 112, 66), ("bathtub_home east", 112, 69),
             ("toilet_home east", 112, 71), ("bathtub_home east", 112, 74), ("toilet_home east", 112, 73), ("broken_glass_debris east", 114, 70),
             ("planter west", 116, 63), ("planter west", 116, 64), ("planter west", 116, 69), ("planter west", 116, 70),
             ("supply_pallet west", 116, 76), ("crate_stack west", 116, 77), ("crate_stack west", 116, 78), ("crate_stack south x2", 111, 77),
             ("crate_stack south", 112, 77),
             ("supply_pallet south", 113, 78), ("shopping_cart north", 114, 81), ("pallet_jack south", 121, 57), ("crate_stack south", 119, 56),
             ("crate_stack south x2", 120, 56), ("shopping_cart south", 128, 58), ("supply_pallet south", 130, 60), ("crate_stack south", 131, 60),
             ("crate_stack south", 131, 61),
             ("crate_stack south x2", 134, 58), ("supply_pallet south", 134, 59), ("wood_debris north", 129, 64), ("crate_stack west", 134, 65),
             ("supply_pallet west", 133, 65), ("shopping_cart west", 121, 70), ("crate_stack north", 121, 76), ("supply_pallet north", 122, 76),
             ("crate_stack north", 128, 78), ("crate_stack north x2", 129, 78), ("supply_pallet north", 130, 78), ("shopping_cart north", 133, 81),
             ("wood_debris north", 134, 83), ("crate_stack north", 131, 85), ("supply_pallet north", 130, 85), ("planter north", 127, 86),
             ("caution_a_frame south", 137, 76), ("pallet_jack west", 141, 60), ("crate_stack west x2", 150, 57), ("crate_stack west", 150, 58),
             ("supply_pallet west", 148, 57), ("oil_drum west", 151, 60), ("oil_drum west", 151, 61), ("cable_reel west", 144, 60),
             ("cable_reel west", 145, 60),
             ("fire_extinguisher south", 128, 56), ("standing_board south", 121, 67), ("mall_trash_bin south", 117, 56))
    for z in (76, 77, 78, 79, 81, 82, 83):
        r.put((RACK if z % 3 else EMPTY).format("west") + " x2", 151, y, z)
    r.put("forklift_wreck west", 144, y, 80)
    r.things(y, ("crate_stack west", 147, 84), ("supply_pallet west", 147, 83), ("crate_stack south", 144, 76), ("wood_debris west", 142, 83))
    for x, z in ((122, 63), (126, 62), (135, 72), (141, 72), (126, 80)):
        r.set("scattered_papers", x, y, z, "east")
    # The office island in the middle
    r.things(y, ("swivel_chair north", 128, 71), ("swivel_chair north", 132, 71), ("folding_chair south", 128, 73),
             ("paper_box_stack north", 130, 74), (SHELF.format("south"), 130, 70), ("scattered_papers north", 130, 72))
    # The cage: what burns, and what makes current
    r.things(y, ("oil_drum west", 150, 63), ("oil_drum west", 150, 64), ("oil_drum west", 150, 65), ("fuel_jerrycan west", 150, 70),
             ("trailer_generator south state=broken", 145, 64), ("field_generator north state=off", 145, 72), ("crate_stack north", 144, 73),
             ("cable_reel west", 150, 73),
             ("supply_pallet south", 147, 72))

    # The offices behind: orders, accounts, the manager.
    r.plan(119, y, 43, """
        . . f f f . . f f . p
        . . . . . . . . . . p
        . . . . . D G . . . .
        . . . . . D G . . . .
        . . . . . . . . . . .
        . . . . . . . . . . w
        . . . . . . . . . . .
        b b . . . . P . . r .
    """, {"f": SHELF.format("south") + " x2", "p": "paper_box_stack west", "D": "desk west", "G": "desk east", "w": "water_dispenser_military west", "b": "paper_box_stack north", "P": "photocopier north", "r": "rugged_terminal north state=on"})
    r.plan(131, y, 43, """
        f f . F . . f f . p
        . . . . . . . . . .
        . D G . . . . . . .
        . D G . . . . D . .
        . . . . . . . . . .
        . . . . . . . . . a
        . . . . . . . . . .
        b . . . . n . . x .
    """, {"f": SHELF.format("south") + " x2", "F": ("medical_file_cabinet south", loot(18)), "p": "planter west", "D": "desk west", "G": "desk east", "a": "waiting_bench west", "b": "paper_box_stack north", "n": "mall_trash_bin north", "x": "crate_stack north"})
    r.plan(142, y, 43, """
        S . . f f . . . P
        . . . . . . . . .
        . . . D d . . . .
        . . . . . . . . .
        . . . . . . . . L
        . . . . . . . . .
        w . . . . . . . .
        w t . . . . . . p
    """, {"S": ("commercial_safe south", loot(24)), "f": SHELF.format("south") + " x2", "P": "planter west", "D": "desk north", "d": "office_desk north", "L": ("locker west", loot(18)), "w": "waiting_bench east", "t": "low_table north", "p": "paper_box_stack north"})
    for x, z in ((122, 47), (133, 48), (146, 47), (128, 53)):
        r.set("scattered_papers", x, y, z, "north")
    r.lamps(y + 5, [(122, 47), (127, 47), (133, 47), (138, 47), (146, 47)], broken=[(127, 47), (138, 47)], name="mall_ceiling_light")
    r.things(y, ("waiting_bench north", 128, 54), ("waiting_bench north", 129, 54), ("planter north", 130, 54), ("paper_box_stack south", 137, 52),
             ("paper_box_stack south", 138, 52), ("photocopier north", 141, 54), ("mall_trash_bin north", 142, 54),
             ("planter west", 150, 53), (SHELF.format("south"), 131, 52), (SHELF.format("south"), 132, 52), ("fallen_door north", 143, 53),
             ("planter south", 119, 52))
    # The stairs up to the food court, and what hangs in the corridor behind them.
    r.things(y, ("waiting_bench east", 111, 48), ("mall_trash_bin east", 111, 50), ("paper_box_stack west", 117, 43), ("crate_stack west", 117, 49), ("wood_debris west", 116, 52))
    r.set("mall_wayfinding_sign", 111, y + 3, 52, "east", symbol="food")
    r.set("military_bulletin_board", 117, y + 1, 51, "west")
    r.set("broken_glass_debris", 112, y, 45, "north")
    for name, x, up, props in (("military_bulletin_board", 125, 1, {}), ("electric_breaker", 129, 1, {"state": "off"}), ("mall_wayfinding_sign", 140, 3, {"symbol": "anchor_green"}),
                               ("fire_extinguisher", 142, 1, {}), ("military_bulletin_board", 148, 1, {}), ("bunker_wall_clock", 137, 3, {"state": "off"})):
        r.set(name, x, y + up, 52, "south", **props)
    r.lamps(y + 5, [(122, 53), (130, 53), (138, 53), (147, 53)], broken=[(138, 53)], off=[(130, 53)], name="mall_ceiling_light")


# --------------------------------------------------------------------------------------------------------- the shops round the galleria

RADIO, BROKEN_RADIO = "electronics_shelf {} condition=empty", "electronics_shelf {} condition=collapsed"


def glass(r: Rooms, x: int, y: int, z0: int, z1: int, gap: int) -> None:
    """A wall with windows across a room, from north to south, with a way through it two blocks wide at ``gap``."""
    r.b.fill(x, y, z0, x, y + 5, z1, "apoc_facility:mall_cladding_ivory")
    r.b.fill(x, y + 1, z0 + 1, x, y + 2, z1 - 1, "apoc_facility:mall_storefront_glass")
    r.b.clear_air(x, y, gap, x, y + 2, gap + 1)


def litter(r: Rooms, y: int, name: str, *places: tuple[int, int]) -> None:
    for x, z in places:
        r.set(name, x, y, z, None if name == "blood_decal" else ("north", "east", "south", "west")[(x + 2 * z) % 4])


def shops_below(r: Rooms) -> None:
    y = F1
    # Streetwear: rails and a till; behind it the staff's lockers and the boxes that never were unpacked.
    r.plan(55, y, 90, """
        . C . C . S P
        . . # . # . .
        . . . . . . .
        . . . r . r .
        . . . . . . #
        . # . . . . .
        . . . . . . #
        . . . r . r .
        . . # . # . .
        # . . . . . .
        . x b . m . P
    """, {"C": "clothing_rack south", "S": "display_showcase south", "P": "planter south", "r": "clothing_rack east", "x": "crate_stack north", "b": "paper_box_stack north", "m": "standing_board north"})
    r.things(y, ("paper_box_stack west", 53, 91), ("paper_box_stack west", 53, 92), ("clothing_rack east", 51, 97), ("crate_stack west", 53, 98),
             ("crate_stack west x2", 53, 100), ("mall_trash_bin west", 53, 97))
    litter(r, y, "scattered_papers", (52, 93), (57, 94))
    litter(r, y, "broken_glass_debris", (60, 98), (59, 92))
    r.lamps(y + 5, [(58, 95), (52, 93), (52, 98)], broken=[(52, 93)], off=[(52, 98)], name="mall_ceiling_light")

    # Outdoor and sports: the tent corner was lived in.
    r.plan(55, y, 74, """
        T T . . . . P
        . . . # . # .
        T . . . . . .
        . . . . . . #
        . . . . . . .
        . . . . . . #
        T . . . l . .
        . # . . . . .
        T . . # . # .
        T . B . w . x
    """, {"T": TOOLS.format("east") + " x2", "P": "planter south", "l": "low_table north", "B": "paper_box_stack north", "w": "water_jerrycan north", "x": "crate_stack north"})
    r.things(y, ("floor_cushion east", 58, 80), ("floor_cushion west", 60, 80), ("sleeping_bag east", 57, 77),
             ("crate_stack west", 53, 74), ("crate_stack west x2", 53, 75), ("sleeping_bag north", 52, 83), ("crate_stack north", 53, 83),
             ("paper_box_stack west", 53, 81), ("wood_debris north", 52, 81))
    litter(r, y, "scattered_papers", (52, 76), (59, 78))
    r.lamps(y + 5, [(58, 79), (52, 80)], broken=[(58, 79)], name="mall_ceiling_light")

    # Watches and jewellery: every case smashed, the safe behind.
    r.plan(55, y, 63, """
        . s s . s s P
        . # . # . . .
        . . . # . . .
        . . . . . . #
        . . . . . . .
        . . . . . . #
        . . . # . . .
        . . . # . . .
        . n n . n . P
    """, {"s": "display_showcase south", "n": "display_showcase north", "P": "planter north"})
    r.things(y, ("swivel_chair east", 55, 64), ("desk west", 53, 65), ("paper_box_stack east", 51, 66), ("paper_box_stack west", 53, 71),
             (SHELF.format("north") + " x2", 52, 71), ("cctv_console south", 53, 63), ("caution_a_frame north", 60, 69))
    litter(r, y, "broken_glass_debris", (59, 64), (59, 70), (57, 69), (60, 65), (57, 65), (56, 70))
    litter(r, y, "scattered_papers", (52, 69), (52, 68))
    litter(r, y, "blood_decal", (60, 67), (59, 68))
    r.lamps(y + 5, [(58, 67), (52, 67)], broken=[(58, 67)], name="mall_ceiling_light")

    # Books, and coffee to read them with.
    r.plan(51, y, 44, """
        P . . . . . . . . . P
        . # # # # # # . # . .
        . . . . . . . . # . .
        . . . . . . . . . . n
        . . . . . . . . . . .
        . # # # # # # . . . #
        . b b b . . . . . . .
        . . . . . . . . . . #
        . e l w . . . t . . .
        . . . . . . . . . . n
        . # # # # # # . . . .
        # . b b b b b . # . .
        . . . . . . . . . . P
    """, {"P": "planter south", "b": SHELF.format("south") + " x2", "n": "waiting_bench west", "l": "low_table north", "e": "waiting_bench east", "w": "waiting_bench west", "t": "food_court_table north"})
    r.things(y, ("folding_chair south", 58, 51), ("folding_chair west", 59, 52), ("swivel_chair west", 60, 55), ("standing_board west", 61, 46),
             ("mall_trash_bin north", 60, 56))
    litter(r, y, "scattered_papers", (54, 46), (56, 47), (53, 51), (57, 53), (59, 48))
    r.lamps(y + 5, [(54, 47), (58, 52), (54, 56)], broken=[(54, 47)], off=[(54, 56)], name="mall_ceiling_light")

    # The corner shop: what was in reach of the door went first.
    for z in (91, 92, 93, 94, 96, 97, 98):
        r.put((SPILT if z == 93 else GOODS).format("east") + " x2", 104, y, z)
    r.plan(98, y, 90, """
        . # g g . . g g g . .
        w . # . . # # . . . #
        w . . . . # # . . . .
        . . . c . # # . . . #
        # . . . . # # . . . .
        . . . . . # . . k . #
        # . . . . # # . . . .
        . . . . . # # . . . #
        . . . . . # # . . . .
        b . # . . . . . . . #
        b . . . d n n n . x .
    """,
           {"g": GOODS.format("south") + " x2", "w": GOODS.format("east"), "c": "shopping_cart south", "k": "shopping_cart east",
                    "b": "paper_box_stack east", "d": SPILT.format("north") + " x2", "n": GOODS.format("north") + " x2", "x": "crate_stack north"})
    r.things(y, ("swivel_chair west", 101, 99))
    litter(r, y, "broken_glass_debris", (107, 92), (107, 96), (99, 94), (106, 98))
    litter(r, y, "scattered_papers", (101, 96), (105, 93))
    r.lamps(y + 5, [(100, 95), (106, 95)], broken=[(106, 95)], name="mall_ceiling_light")

    # Telephones; their repairs behind.
    for z in (75, 76, 80, 81, 82):
        r.put((BROKEN_RADIO if z == 76 else RADIO).format("east") + " x2", 102, y, z)
    r.plan(98, y, 74, """
        P . m . . . . . . b b
        . # . # # . . . . . #
        . . . # # . . . . . .
        . . . # . . . . D . .
        . . . # . . . . . . .
        # . . # . . . . . . #
        . s . # # . . . . . v
        . s . # # . . . . . v
        . s . # # # . . . . #
        P . . . . . . . f f .
    """, {"P": "planter south", "m": "standing_board south", "b": "paper_box_stack south", "s": "display_showcase west", "D": "office_desk west + crt_monitor west", "v": "server_rack west state=off", "f": SHELF.format("north") + " x2"})
    r.put("swivel_chair west", 104, y, 82)
    litter(r, y, "scattered_papers", (107, 76), (107, 81), (100, 82))
    litter(r, y, "broken_glass_debris", (100, 76), (99, 79))
    r.lamps(y + 5, [(99, 78), (107, 77)], name="mall_ceiling_light")

    # The bank: a queue, three tills behind glass, the strongroom's safe.
    r.plan(98, y, 63, """
        P # . # . P
        . . . . . c
        . . . b . #
        . . . . . c
        . . . b . c
        . . . . . .
        . . . . . .
        . n # n . .
        P . . . . .
    """, {"P": "planter south", "b": "retractable_belt_post west", "c": "reception_counter west", "n": "waiting_bench north"})
    r.things(y, ("desk east", 105, 66), ("desk south", 106, 63), (SHELF.format("north") + " x2", 106, 71), (SHELF.format("north") + " x2", 107, 71),
             ("paper_box_stack west", 108, 66), ("paper_box_stack west", 108, 68), ("mall_trash_bin south", 105, 63))
    litter(r, y, "scattered_papers", (107, 65), (106, 68), (101, 68), (102, 71), (107, 69), (100, 65))
    litter(r, y, "blood_decal", (107, 68), (106, 69))
    r.lamps(y + 5, [(100, 67), (106, 67)], broken=[(106, 67)], name="mall_ceiling_light")

    # The clinic.
    r.b.fill(98, 0, 44, 103, 0, 56, "apoc_facility:clinical_tile")
    r.b.fill(105, 0, 44, 108, 0, 56, "apoc_facility:clinical_tile")
    r.plan(98, y, 44, """
        P . . . . P
        . w # w . .
        . . . . . .
        . . . . . .
        . . . . . w
        # . . . . .
        . . . . . .
        # . . . . .
        . . . . h .
        . . . . . .
        c # . . . m
        . v . . . .
        t . . f f .
    """, {"P": "planter south", "w": "waiting_bench south", "h": "wheelchair west", "c": "reception_counter north", "m": "medical_screen north", "v": "swivel_chair north", "t": "biohazard_bin north", "f": SHELF.format("north") + " x2"})
    r.things(y, ("wheeled_gurney south", 101, 47), ("iv_stand west", 106, 44), ("medical_screen north", 107, 47), ("body_bag north", 105, 45),
             ("biohazard_bin north", 105, 56), ("swivel_chair west", 107, 54))
    litter(r, y, "blood_decal", (101, 50), (102, 49), (106, 48), (103, 51))
    litter(r, y, "scattered_papers", (99, 52), (102, 53))
    r.lamps(y + 5, [(101, 49), (107, 49), (107, 54)], broken=[(101, 49)], name="mall_ceiling_light")

    # The locked rooms: what else was put by there.
    b1 = B1
    r.things(b1, ("paper_box_stack south", 77, 42), ("crate_stack south", 79, 42), ("crate_stack south", 81, 42), ("paper_box_stack south", 83, 42),
             ("supply_pallet south", 80, 42), ("folding_table south", 78, 45), ("folding_chair north", 78, 46), ("paper_box_stack north", 84, 48))
    r.row(RACK.format("south") + " x2", 107, b1, 74, 111, 74)
    r.row(EMPTY.format("north") + " x2", 107, b1, 80, 111, 80, but=(109,))
    r.put("cable_reel north", 109, b1, 80)
    r.things(y, ("display_showcase south", 78, 71), ("display_showcase south", 82, 71), ("desk east", 12, 50), (SHELF.format("south")
             + " x2", 14, 48), (SHELF.format("north") + " x2", 14, 52), (SHELF.format("north") + " x2", 15, 52), ("paper_box_stack north", 17, 52))
    r.things(F2, ("biosafety_cabinet north", 42, 78), ("scrub_sink north", 44, 78), ("medical_screen north", 43, 76), ("iv_stand north", 43, 71),
             ("cryo_dewar south", 48, 70), ("wheelchair west", 47, 77), (SHELF.format("south") + " x2", 41, 70), (SHELF.format("south")
             + " x2", 42, 70))


def promenade(r: Rooms) -> None:
    y = F1
    # Islands of plants and seats down both arms, so that nobody sees or shoots from one end to the other.
    for x, looks in ((65, "west"), (94, "east")):
        for z in (47, 70, 92):
            r.things(y, (f"planter {looks}", x, z), (f"waiting_bench {looks}", x, z + 1), (f"planter {looks}", x, z + 2))
        r.things(y, (f"display_showcase {looks}", x, 57), (f"display_showcase {looks}", x, 58), ("mall_trash_bin north", x, 80),
                 (f"canteen_counter {looks}", x, 83), (f"canteen_counter {looks}", x, 84))
    # People sheltered here: beds along the arms shop's wall, their things about them; those who did not wake on the other side.
    r.things(y, ("sleeping_bag south", 75, 64), ("sleeping_bag south", 77, 64), ("sleeping_bag south", 79, 64), ("sleeping_bag south", 82, 64),
             ("paper_box_stack south", 76, 65), ("crate_stack south", 80, 65), ("folding_table south", 84, 64), ("water_jerrycan south", 84, 65),
             ("wood_debris north", 78, 62),
             ("sleeping_bag east", 71, 68), ("sleeping_bag east", 71, 70), ("shopping_cart north", 71, 73), ("shopping_cart west", 88, 67),
             ("sleeping_bag west", 88, 70), ("crate_stack west", 88, 72),
             ("body_bag north", 84, 79), ("body_bag north", 82, 79), ("body_bag east", 83, 82), ("iv_stand south", 81, 80),
             ("wheeled_gurney west", 87, 76))
    # Under the south skylight, what came down of it, and a line held against the doors.
    r.things(y, ("roof_debris north", 77, 85), ("roof_debris east", 82, 88), ("roof_debris south", 78, 86), ("wood_debris north", 81, 87),
             ("shopping_cart west", 75, 90), ("shopping_cart west", 76, 90), ("shopping_cart west", 77, 90), ("shopping_cart east", 83, 90),
             ("shopping_cart east", 84, 90),
             ("sandbag south layers=2 damaged=false", 78, 91), ("sandbag south layers=2 damaged=true", 82, 91), ("crate_stack south", 74, 87),
             ("supply_pallet south", 75, 87), ("crate_stack south", 86, 86), ("standing_board south", 84, 99),
             ("planter north", 63, 101), ("planter north", 96, 101), ("waiting_bench north", 70, 101), ("waiting_bench north", 71, 101),
             ("waiting_bench north", 89, 101), ("waiting_bench north", 88, 101), ("planter north", 87, 101), ("planter north", 72, 101))
    litter(r, y, "broken_glass_debris", (76, 84), (79, 86), (83, 86), (80, 89), (81, 84), (77, 61), (76, 60))
    litter(r, y, "scattered_papers", (69, 75), (90, 74), (66, 88), (93, 63), (79, 78), (70, 62), (89, 95))
    litter(r, y, "blood_decal", (84, 80), (83, 81), (81, 78), (87, 75))
    # The north end, about the coffee stand; the boss has the open floor before it.
    r.things(y, ("planter south", 74, 45), ("planter south", 85, 45), ("waiting_bench east", 74, 47), ("waiting_bench west", 85, 47),
             ("shopping_cart south", 71, 45), ("shopping_cart south", 89, 46), ("mall_trash_bin south", 75, 45), ("crate_stack south", 90, 45),
             ("standing_board south", 84, 44))
    # The passages to the wings
    r.things(y, ("planter north", 53, 58), ("planter north", 58, 61), ("shopping_cart west", 55, 60), ("planter south", 102, 58),
             ("mall_trash_bin north", 107, 61), ("shopping_cart east", 105, 59), ("crate_stack north", 57, 88), ("planter south", 53, 85),
             ("shopping_cart north", 104, 88), ("planter south", 107, 85),
             ("wood_debris north", 101, 86), ("caution_a_frame north", 60, 86))
    r.lamps(y + 4, [(53, 86), (59, 87), (53, 59), (59, 60), (100, 87), (106, 86), (100, 60), (106, 59)], broken=[(59, 87),
             (106, 59)], off=[(53, 59), (100, 87)], name="mall_ceiling_light")


def rails(r: Rooms, x0: int, x1: int, z0: int, z1: int, end: str) -> None:
    """Glass round a stairwell of the upper floor; ``end``: the side it is closed on (the other is where one comes up)."""
    for z in range(z0, z1 + 1):
        r.set("mall_glass_railing", x0 - 1, F2, z, "east")
        r.set("mall_glass_railing", x1 + 1, F2, z, "west")
    for x in range(x0, x1 + 1):
        r.set("mall_glass_railing", x, F2, z0 - 1 if end == "north" else z1 + 1, "south" if end == "north" else "north")


def shops_above(r: Rooms) -> None:
    y = F2
    # Coffee and cakes.
    r.plan(51, y, 90, """
        k . . . . . . . . . P
        k . # . . . a # d . .
        t . # . . . . . . . .
        s . c . . . . . . . .
        . . c . . . . . . . #
        . . # . . . . . . . .
        . . c . . . . T . . #
        . . . . . . . e . . .
        . . . . . . . . . . .
        . # . . . . a # d . .
        x . . g . . . . . . P
    """, {"k": "kitchen_counter east", "t": "kitchen_stove east", "s": "kitchen_sink east", "c": "canteen_counter east", "P": "planter south", "a": "folding_chair east", "d": "folding_chair west", "T": "food_court_table north", "e": "folding_chair north",
          "x": "crate_stack north", "g": "mall_trash_bin north"})
    litter(r, y, "broken_glass_debris", (54, 98), (57, 93))
    litter(r, y, "scattered_papers", (59, 97), (55, 92))
    r.lamps(y + 5, [(57, 95), (52, 94)], broken=[(52, 94)], name="mall_ceiling_light")

    # The boutique.
    r.plan(51, y, 82, """
        m . . . . r . r . S P
        r . # . . . . # . . .
        r . . . . . . . . . #
        r . . . . . . . . . .
        . . # . # . . . . . #
        b . . . . r . r . . P
    """, {"m": "standing_board south", "r": "clothing_rack south", "S": "display_showcase south", "P": "planter south", "b": "paper_box_stack north"})
    r.put("clothing_rack east", 58, y, 86)
    litter(r, y, "scattered_papers", (54, 84), (59, 85))

    # The chemist's: the queue, the counters, the way to the strongroom.
    r.b.fill(51, 8, 68, 61, 8, 79, "apoc_facility:clinical_tile")
    r.plan(51, y, 68, """
        . . . . . . . . . . P
        . . # g c # g . # . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . d d . . . .
        . . . . . d d . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . # . # n n n . .
        b . . . . . . . . . P
    """, {"P": "planter south", "g": "pharmacy_glass_cabinet south condition=empty", "c": "pharmacy_glass_cabinet south condition=collapsed", "d": "display_showcase south", "n": "waiting_bench north", "b": "biohazard_bin north"})
    r.things(y, ("swivel_chair west", 60, 69), ("medical_screen north", 59, 76), ("wheelchair south", 54, 71), ("body_bag east", 58, 77))
    litter(r, y, "scattered_papers", (54, 70), (59, 72), (55, 76))
    litter(r, y, "broken_glass_debris", (55, 70), (58, 73))
    litter(r, y, "blood_decal", (58, 76), (53, 74), (57, 77))
    r.lamps(y + 5, [(56, 71), (56, 77)], broken=[(56, 77)], name="mall_ceiling_light")

    # The gaming cafe: rows of screens back to back, some still lit.
    for z0 in (48, 58):
        for dz in range(5):
            z = z0 + dz
            for x, looks, away in ((53, "west", -1), (54, "east", 1), (59, "west", -1)):
                k = (3 * x + 5 * z) % 7
                r.set("office_desk", x, y, z, looks)
                if k not in (0, 4):
                    r.set("crt_monitor", x, y + 1, z, looks)
                if k not in (2, 5):
                    r.set("swivel_chair", x + away, y, z, "east" if looks == "west" else "west")
    r.things(y, ("cubicle_partition north", 53, 47), ("cubicle_partition north", 54, 47), ("cubicle_partition north", 53, 53),
             ("cubicle_partition north", 54, 53), ("cubicle_partition north", 53, 57), ("cubicle_partition north", 54, 57),
             ("paper_box_stack south", 51, 46), ("crate_stack south", 52, 46), ("planter south", 61, 46), ("mall_trash_bin south", 57, 46),
             ("swivel_chair west", 60, 64), ("server_rack east state=off", 53, 65), ("planter north", 61, 65), ("sleeping_bag east", 51, 55),
             ("sleeping_bag north", 51, 65), ("standing_board west", 61, 58))
    litter(r, y, "scattered_papers", (56, 50), (57, 60), (52, 56), (58, 53))
    litter(r, y, "blood_decal", (57, 58), (56, 57))
    r.lamps(y + 5, [(56, 49), (56, 56), (56, 63)], broken=[(56, 63)], name="mall_ceiling_light")

    # Screens and hi-fi.
    for z in range(91, 100):
        if z not in (95,):
            r.put((BROKEN_RADIO if z in (93, 98) else RADIO).format("east") + " x2", 104, y, z)
    r.plan(98, y, 90, """
        P t t t t . b x x . .
    """, {"P": "planter south", "t": "office_desk south + crt_monitor south", "b": "paper_box_stack south", "x": "crate_stack south"})
    r.things(y, ("display_showcase west", 101, 97), ("display_showcase west", 101, 93), ("swivel_chair west", 101, 99), ("planter north", 98, 100),
             ("crate_stack north x2", 108, 100), ("paper_box_stack north", 107, 100), ("wood_debris north", 106, 96))
    litter(r, y, "broken_glass_debris", (100, 97), (102, 92), (99, 98))
    litter(r, y, "scattered_papers", (105, 94), (99, 95))
    r.lamps(y + 5, [(100, 95), (105, 95)], broken=[(105, 95)], name="mall_ceiling_light")

    # Kitchens and washing machines on show.
    for z in range(79, 87):
        r.put((BROKEN_RADIO if z == 84 else RADIO).format("east") + " x2", 107, y, z)
    r.plan(98, y, 76, """
        P k t t k s . . . . .
        . . . # . . . . # . .
        . . . . . . . . # . .
        . . . . v v . . # # .
        . . . . . . . . # # .
        # . . . . . . . # # .
        . . . . . . . . # # .
        # . . . . . . . # # .
        . . . . v v . . # # .
        . . . . . . . . # # .
        . . . # . . . . # # .
        P c c w h . x x . . .
    """, {"P": "planter south", "k": "kitchen_counter south", "t": "kitchen_stove south", "s": "kitchen_sink south", "v": "crate_stack west + tv_old west", "x": "crate_stack north", "c": "kitchen_counter north", "w": "kitchen_sink north", "h": "kitchen_stove north"})
    r.put("swivel_chair west", 102, y, 86)
    litter(r, y, "scattered_papers", (100, 80), (104, 83))
    litter(r, y, "broken_glass_debris", (101, 79), (101, 84))
    r.lamps(y + 5, [(101, 82), (104, 77)], broken=[(104, 77)], name="mall_ceiling_light")

    # Tools for the trade; the bench is where they were tried.
    for z in range(62, 73):
        if z != 67:
            r.put((FELL if z in (65, 70) else TOOLS).format("east") + " x2", 104, y, z)
    r.plan(98, y, 61, """
        P c . b . . . . w . .
        . . . . . # # . . . .
        . . . . . # # . . # .
        . . . . . # # . . . .
        . . . . . # # . . . T
        # . . . . # # . . . T
        . . . . . # . . . . T
        # . . . . # # . . . T
        . . s . . # # . . . T
        . . . . . # # . . . .
        . . . . . # # . . # .
        . . # . . # # . . . .
        P . . . x . . . . o o
    """, {"P": "planter south", "c": "cable_reel south", "b": "paper_box_stack south", "w": "workbench_vise south", "s": "display_showcase west", "T": TOOLS.format("west") + " x2", "x": "crate_stack north", "o": "oil_drum north"})
    r.put("swivel_chair west", 101, y, 72)
    litter(r, y, "scattered_papers", (101, 70), (106, 68))
    r.lamps(y + 5, [(101, 67), (106, 67)], broken=[(101, 67)], name="mall_ceiling_light")

    # Cameras, locks and radios.
    r.plan(98, y, 46, """
        P r r r s s .
        . . . # . . .
        . . . . . . .
        . . d . d . .
        . . d . d . .
        # . . . . . .
        . . . . . . .
        # . . . . . .
        . . . . . . .
        . . d . d . .
        . . . # . . .
        . . . . v . .
        P . n n n n .
    """, {"P": "planter south", "r": RADIO.format("south") + " x2", "s": "cctv_console south", "d": "display_showcase west", "n": RADIO.format("north") + " x2", "v": "swivel_chair north"})
    r.things(y, ("paper_box_stack south", 106, 46), ("crate_stack south", 107, 46), ("server_rack west state=on", 108, 50),
             ("server_rack west state=off", 108, 51), ("desk east", 106, 54), ("paper_box_stack north", 106, 58), (SHELF.format("north")
             + " x2", 107, 58), (SHELF.format("north") + " x2", 108, 58))
    litter(r, y, "broken_glass_debris", (99, 50), (101, 54), (103, 48))
    litter(r, y, "scattered_papers", (107, 53), (101, 52))
    r.lamps(y + 5, [(101, 52), (107, 52)], broken=[(107, 52)], name="mall_ceiling_light")

    # Round the wells: seats that look down, plants; the glass goes round the escalators too.
    for x0 in (67, 91):
        rails(r, x0, x0 + 1, 51, 57, "north")
        rails(r, x0, x0 + 1, 84, 90, "south")
    for z in (53, 85):
        r.things(y, ("planter east", 71, z), ("waiting_bench east", 71, z + 1), ("planter east", 71, z + 2), ("planter west", 88, z),
                 ("waiting_bench west", 88, z + 1), ("planter west", 88, z + 2))
    r.things(y, ("bar_stool south", 79, 68), ("bar_stool south", 80, 68), ("canteen_counter north", 79, 69), ("canteen_counter north", 80, 69),
             ("folding_chair east", 77, 72), ("folding_chair west", 79, 72), ("planter north", 76, 74), ("planter north", 83, 67),
             ("planter west", 65, 70), ("waiting_bench west", 65, 71), ("planter west", 65, 72), ("planter east", 94, 70),
             ("waiting_bench east", 94, 71), ("planter east", 94, 72), ("shopping_cart west", 70, 66), ("sleeping_bag south", 72, 78),
             ("sleeping_bag south", 74, 78), ("crate_stack north", 73, 79), ("paper_box_stack north", 75, 79),
             ("sandbag west layers=2 damaged=false", 86, 77), ("sandbag west layers=2 damaged=false", 86, 78),
             ("sandbag west layers=2 damaged=true", 86, 79), ("crate_stack north", 87, 64), ("supply_pallet north", 88, 64),
             ("mall_trash_bin north", 70, 47), ("mall_trash_bin north", 89, 47), ("planter south", 74, 47), ("waiting_bench south", 75, 47),
             ("planter south", 85, 47), ("waiting_bench south", 84, 47),
             ("shopping_cart north", 93, 79), ("body_bag north", 90, 74), ("body_bag east", 69, 63), ("wood_debris north", 80, 63),
             ("roof_debris north", 78, 62), ("standing_board north", 80, 80), ("shopping_cart east", 79, 45), ("mall_trash_bin south", 65, 62),
             ("mall_trash_bin south", 94, 78))
    litter(r, y, "scattered_papers", (68, 75), (92, 66), (81, 77), (72, 48), (86, 62), (66, 80))
    litter(r, y, "broken_glass_debris", (77, 62), (82, 61), (76, 80), (84, 46))
    litter(r, y, "blood_decal", (89, 75), (91, 73), (70, 64))


# ---------------------------------------------------------------------------------------------------------------- food, and the gallery

def food(r: Rooms) -> None:
    y = F2
    # Three kitchens behind their counters.
    for x0 in (64, 75, 86):
        r.plan(x0 + 1, y, 99, """
            . . # . . . . f
            . . . . . . . .
            k t t s # k k x
        """, {"f": "paper_box_stack west", "k": "kitchen_counter north", "t": "kitchen_stove north", "s": "kitchen_sink north", "x": "crate_stack north"})
        litter(r, y, "broken_glass_debris", (x0 + 6, 100))
        r.lamps(y + 4, [(x0 + 4, 100)], broken=[(79, 100)], name="mall_ceiling_light")
    # The tables: what was a meal, then a camp.
    for x, seats in ((67, "nw"), (74, "ws"), (82, "ns"), (90, "nw")):
        for side in seats:
            dx, dz, looks = {"n": (0, -1, "south"), "s": (0, 1, "north"), "w": (-1, 0, "east")}[side]
            r.put(f"folding_chair {looks}", x + dx, y, 94 + dz)
    table(r, 71, y, 92, "e")
    table(r, 79, y, 92, "we")
    table(r, 87, y, 96, "ew")
    table(r, 94, y, 92, "ns")
    table(r, 71, y, 96, "w")
    r.things(y, ("planter north", 64, 92), ("planter north", 64, 93), ("planter north", 95, 96), ("planter east", 74, 99),
             ("crate_stack north", 74, 100), ("planter east", 85, 99), ("mall_trash_bin north", 85, 100), ("shopping_cart west", 86, 92),
             ("standing_board north", 80, 97), ("caution_a_frame north", 69, 97))
    litter(r, y, "scattered_papers", (69, 95), (84, 93), (92, 96), (66, 92))
    litter(r, y, "blood_decal", (88, 94), (89, 95))
    # Two bigger kitchens over the grocery's south end.
    for x0 in (50, 94):
        r.plan(x0, y, 37, """
            . . . . . . . . . . . . . . . .
            . . . # . . . . . . . . . . . r
            . . . . . . . k k k k . . . . r
            f . . . . . . . . . . . # . . .
            f . k k t t s k . . . . . x x g
        """,
               {"r": SHELF.format("west") + " x2", "k": "kitchen_counter north", "f": "paper_box_stack east", "t": "kitchen_stove north",
                        "s": "kitchen_sink north", "x": "crate_stack north", "g": "mall_trash_bin north"})
        litter(r, y, "broken_glass_debris", (x0 + 6, 38), (x0 + 9, 40))
        litter(r, y, "blood_decal", (x0 + 11, 38))
        r.lamps(y + 4, [(x0 + 5, 39), (x0 + 12, 39)], broken=[(x0 + 5, 39)], name="mall_ceiling_light")
    # The gallery over the grocery hall: tables by the stair to the roof, a barricade in either arm.
    for x, seats in ((76, "we"), (82, "ns"), (88, "w")):
        for side in seats:
            dx, dz, looks = {"n": (0, -1, "south"), "s": (0, 1, "north"), "w": (-1, 0, "east"), "e": (1, 0, "west")}[side]
            r.put(f"folding_chair {looks}", x + dx, y, 37 + dz)
    table(r, 78, y, 40, "ns")
    table(r, 87, y, 41, "e")
    r.things(y, ("planter east", 73, 41), ("planter east", 73, 40), ("mall_trash_bin east", 73, 38), ("planter west", 92, 37),
             ("planter west", 92, 41), ("waiting_bench north", 82, 33), ("waiting_bench north", 83, 33), ("planter north", 84, 33),
             ("planter north", 81, 33),
             ("jersey_barrier west", 90, 33), ("sandbag west layers=2 damaged=false", 90, 34), ("sandbag west layers=2 damaged=true", 66, 33),
             ("sandbag west layers=2 damaged=false", 66, 34), ("crate_stack west", 65, 33), ("shopping_cart north", 58, 33),
             ("planter north", 53, 33), ("waiting_bench north", 52, 33), ("mall_trash_bin north", 51, 33),
             ("shopping_cart west", 99, 34), ("planter north", 103, 33), ("waiting_bench north", 104, 33), ("crate_stack north", 108, 33),
             ("body_bag west", 96, 33), ("standing_board north", 67, 40), ("sleeping_bag west", 68, 38), ("sleeping_bag west", 68, 41),
             ("wood_debris east", 76, 34))
    litter(r, y, "scattered_papers", (60, 34), (86, 35), (101, 34), (74, 36))
    # The narrow gallery along the north wall, from the director's door to the stores.
    for k, x in enumerate(range(53, 109, 7)):
        north = k % 2 == 0
        z = 8 if north else 10
        looks = "south" if north else "north"
        what = ("planter", "waiting_bench", "crate_stack", "mall_trash_bin", "paper_box_stack", "planter", "supply_pallet", "crate_stack")[k]
        r.put(f"{what} {looks}", x, y, z)
        r.put(("crate_stack", "planter", "crate_stack", "waiting_bench", "shopping_cart", "waiting_bench", "crate_stack", "wood_debris")[k] + f" {looks}", x + 1, y, z)
    litter(r, y, "scattered_papers", (57, 9), (72, 9), (93, 9))
    r.set("blood_decal", 82, y, 9, None)


# --------------------------------------------------------------------------------------------------------------- those who ran the mall

def administration(r: Rooms) -> None:
    y = F2
    # The guards' room: screens, their machines, somewhere to sleep between watches.
    r.plan(8, y, 8, """
        w . c c c c c . . s s s . . f f
        . . . v . v . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        r . . . . D G . . . D G . . . x
        t . . . . D G . . . d G . . . x
        . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . .
        b . . . . . . . . . . . . . . .
        . . . T . . . . . . . . . . . k
        b . . . . . . . . . . . . . . k
        P . . . g . . . . . j j . . . .
    """, {"w": "water_dispenser_military south", "c": "cctv_console south", "v": "swivel_chair north", "s": "server_rack south state=on", "f": SHELF.format("south") + " x2", "r": "radio_station east state=on", "t": "rugged_terminal east state=on", "D": "desk west", "d": "desk west bare",
          "G": "desk east", "x": "crate_stack west", "b": "sleeping_bag east", "T": ("transit_case east", loot(24)), "k": "paper_box_stack west",
                   "P": "planter north", "g": "mall_trash_bin north", "j": "crate_stack north"})
    r.set("bunker_wall_clock", 15, y + 2, 8, "south", state="off")
    r.set("briefing_board", 8, y + 1, 15, "east")
    litter(r, y, "scattered_papers", (12, 10), (19, 14), (15, 18))
    litter(r, y, "blood_decal", (13, 16), (14, 17))
    r.lamps(y + 5, [(12, 12), (19, 12), (12, 18), (19, 18)], broken=[(19, 18)], off=[(12, 18)], name="mall_ceiling_light")

    # The director's: a table for eight, and the desk with the hall at its back.
    glass(r, 33, y, 8, 20, 14)
    r.plan(25, y, 8, """
        P f f F f . . . # P . . . f f f . . S . . P
        . . . . . . . . # . . . . . . . . . . . . .
        . . . . . . . . # . . . . . . . . . . . . .
        . . . c . c c . # . . . . . . . . . . . . .
        . . m m m m m . # . . . . . . . . . . . . .
        . . . n n . n . # . . . . . . a . E . . . .
        . . . . . . . . . . . . . . . . . e . . . .
        . . . . . . . . . . . . . . . a . . . . . .
        . . . . . . . . # . . . . . . . . . . . . .
        L . . . . . . . # . . . . . . . . . . . . .
        . . . . . . . . # . . . . . l . . . . . . t
        . . . . . . . . # . . . . . . . . . . . . .
        P . . b b . . P # . . . P . s s . u u u . P
    """, {"P": "planter south", "f": SHELF.format("south") + " x2", "F": ("medical_file_cabinet south", loot(18)), "S": ("commercial_safe south", loot(26)), "m": "folding_table north", "c": "folding_chair south", "n": "folding_chair north", "E": "desk east", "e": "desk east bare",
          "a": "swivel_chair east", "L": ("locker east", loot(18)), "l": "low_table north", "s": "waiting_bench north",
                   "b": "paper_box_stack north", "t": "tv_old west", "u": SHELF.format("north") + " x2"})
    litter(r, y, "scattered_papers", (29, 14), (41, 10), (39, 15), (32, 17), (44, 9))
    litter(r, y, "blood_decal", (44, 15), (45, 14))
    r.put("body_bag north", 44, y, 16)
    r.lamps(y + 5, [(29, 12), (37, 11), (43, 13), (29, 18), (39, 18)], broken=[(37, 11)], off=[(29, 18)], name="mall_ceiling_light")

    # The passage between.
    r.things(y, ("waiting_bench south", 11, 22), ("waiting_bench south", 12, 22), ("planter south", 10, 22), ("paper_box_stack north", 28, 25),
             ("paper_box_stack north", 29, 25), ("photocopier south", 27, 22), ("crate_stack west", 46, 22), ("crate_stack west x2", 46, 23),
             ("wheeled_gurney east", 30, 23), ("planter north", 44, 25), ("shopping_cart east", 41, 23), ("fallen_door north", 37, 24),
             ("mall_trash_bin north", 13, 25))
    litter(r, y, "scattered_papers", (32, 24), (25, 23), (15, 24))
    litter(r, y, "blood_decal", (31, 24), (33, 23), (39, 24))
    r.lamps(y + 5, [(11, 23), (28, 24), (40, 23)], broken=[(28, 24)], name="mall_ceiling_light")

    # First aid, and what had been lost.
    r.b.fill(8, 8, 27, 27, 8, 40, "apoc_facility:clinical_tile")
    r.b.fill(20, y, 27, 20, y + 5, 36, "apoc_facility:clinical_tile")
    r.b.clear_air(20, y, 30, 20, y + 2, 32)  # a hatch
    r.plan(8, y, 27, """
        s . . . . . f f . . . . # f f f f . . P
        . . . . . . . . . . . . # . . . . . . B
        . i . . . . . . . . . . # . . . A . . B
        . . W . . . . . . . . . c . . . . . . B
        . m . . . . . . . . . . c . . . . . . b
        . i . . . . . . . . . . c v . . . . . .
        . . W . . . . . . . . . # . . . . . . .
        . m . . . . . . . . . w # . . . Q . . r
        . i . . . . . . . . . w # . . . . . . r
        . . W . . . . . . . . w # . . . . . . .
        . m . . . . . . . . . . . . . . . . . k
        h . . e . . . . . . . . . . . o . . . k
        . . . . . . . . . . . . . . . . . . . .
        x x . . . . . . . n n q . . j j . j j j
    """, {"s": "scrub_sink south", "i": "iv_stand north", "m": "medical_screen north", "W": "ward east", "e": "wheelchair east", "w": "waiting_bench west", "v": "swivel_chair west", "h": "biohazard_bin east", "f": SHELF.format("south") + " x2", "P": "planter south", "B": BARE.format("west") + " x2", "b": FALLEN.format("west") + " x2",
          "A": ("first_aid_kit west", loot(18)), "Q": ("equipment_crate west", loot(20)), "c": "reception_counter west", "r": "clothing_rack west",
                   "k": "paper_box_stack west", "o": "shopping_cart south", "x": "crate_stack north", "n": "waiting_bench north",
                   "q": "mall_trash_bin north", "j": "paper_box_stack north"})
    litter(r, y, "blood_decal", (12, 31), (13, 33), (12, 34))
    litter(r, y, "scattered_papers", (16, 34), (24, 31), (17, 37))
    r.lamps(y + 5, [(12, 31), (22, 31), (15, 37), (24, 38)], broken=[(12, 31)], off=[(24, 38)], name="mall_ceiling_light")

    # The lavatories, two sides of one wall.
    b = r.b
    b.fill(29, 8, 27, 46, 8, 40, "apoc_facility:clinical_tile")
    b.fill(37, y, 30, 37, y + 5, 40, "apoc_facility:clinical_tile")
    for x in (31, 33, 35, 40, 42, 44):
        b.fill(x, y, 39, x, y + 1, 40, "apoc_facility:town_tile_white")
    for z in (29, 30, 31, 33, 34):
        r.put("barracks_washbasin east", 29, y, z)
    for x in (42, 43, 44, 45):
        r.put("barracks_washbasin south", x, y, 27)
    for x in (30, 32, 34, 36, 39, 41, 43, 45):
        r.put("barracks_toilet north", x, y, 40)
    r.things(y, ("mall_trash_bin east", 29, 36), ("mall_trash_bin south", 46, 27), ("fallen_door north", 34, 37), ("caution_a_frame north", 33, 32),
             ("caution_a_frame west", 43, 33), ("body_bag north", 40, 36), ("water_jerrycan south", 30, 27), ("water_jerrycan south", 31, 27),
             ("paper_box_stack south", 32, 27), ("shopping_cart west", 45, 31), ("sleeping_bag east", 38, 34))
    litter(r, y, "broken_glass_debris", (30, 33), (42, 28))
    litter(r, y, "blood_decal", (40, 37), (41, 38), (31, 34), (30, 35))
    r.lamps(y + 5, [(33, 33), (42, 33)], broken=[(33, 33)], name="mall_ceiling_light")


def upstairs_west(r: Rooms) -> None:
    y = F2
    # The gallery over the store: rooms on show, and one that was moved into.
    r.plan(8, y, 43, """
        P . . . . . . . . . . . . P
        . . . . . . . . . . . . . .
        s . t . . . . . . f . . . .
        s . . . . . . . . . . . . .
        . . . . . . . . . f . . . x
        P . . . . . . . . . . . . x
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . P . .
        B B . . . . . . . . . n . .
        . . . . . . . . . . . n . .
        . . # . . . . . . . . P . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        P . . . . . . . . . . . . .
        s . t v . . . . . . . . . P
        s . . . . . . . . . . . . c
        . . . . . . . . . . . . . c
        . . . . . . . . . . . . . .
        P . . . . . . . . . . . . .
        . . . . . . . . . . j . . .
        b b . . . . . . . . j . . .
        P . . . . . . . . . . . . .
    """, {"P": "planter south", "s": "waiting_bench east", "t": "low_table north", "f": "futon west", "x": "crate_stack west", "B": "paper_box_stack south", "n": "waiting_bench west", "v": "floor_cushion west", "c": "clothing_rack west", "b": "crate_stack south", "j": "crate_stack west"})
    r.things(y, ("standing_board south", 11, 44), ("shopping_cart south", 13, 49), ("supply_pallet north", 14, 57), ("crate_stack north", 15, 57),
             ("sleeping_bag east", 9, 57), ("wood_debris north", 17, 60), ("body_bag north", 13, 62), ("planter south", 26, 62),
             ("waiting_bench south", 27, 62), ("waiting_bench south", 28, 62), ("planter south", 29, 62),
             ("shopping_cart west", 33, 64), ("crate_stack north", 38, 66), ("supply_pallet north", 37, 66), ("planter south", 42, 62),
             ("mall_trash_bin north", 30, 66), ("paper_box_stack north", 24, 66), ("paper_box_stack north", 25, 66), ("sleeping_bag north", 33, 66),
             ("planter west", 48, 47), ("waiting_bench west", 48, 48), ("waiting_bench west", 48, 49), ("planter west", 48, 50),
             ("crate_stack west", 48, 57), ("mall_trash_bin west", 48, 61), ("shopping_cart north", 48, 54))
    litter(r, y, "scattered_papers", (12, 47), (16, 52), (11, 60), (19, 65), (35, 62), (47, 52))
    litter(r, y, "blood_decal", (14, 63), (13, 60))
    # The restaurant.
    for x, z, seats in ((13, 72, "wn"), (21, 72, "ws"), (29, 72, "n"), (13, 79, "ns"), (21, 79, "w"), (29, 79, "wn")):
        for side in seats:
            dx, dz, looks = {"n": (0, -1, "south"), "s": (0, 1, "north"), "w": (-1, 0, "east")}[side]
            r.put(f"folding_chair {looks}", x + dx, y, z + dz)
    for x, z, seats in ((9, 75, "e"), (17, 76, "we"), (33, 76, "w"), (17, 83, "ns"), (9, 83, "ne"), (32, 84, "w"), (26, 83, "w")):
        table(r, x, y, z, seats)
    r.things(y, ("planter south", 8, 68), ("planter south", 34, 68), ("planter south", 25, 68), ("planter north", 8, 87), ("planter north", 34, 87),
             ("standing_board north", 18, 69), ("canteen_counter north", 10, 87), ("canteen_counter north", 11, 87),
             ("canteen_counter north", 12, 87), ("canteen_counter north", 13, 87), ("mall_trash_bin north", 15, 87),
             ("retractable_belt_post north", 20, 86), ("retractable_belt_post north", 28, 86),
             ("wood_debris north", 25, 80), ("roof_debris north", 26, 79), ("planter west", 34, 80), ("sleeping_bag south", 31, 69),
             ("sleeping_bag south", 33, 70), ("crate_stack south", 28, 68), ("planter east", 8, 78), ("shopping_cart east", 11, 77))
    litter(r, y, "scattered_papers", (15, 75), (24, 73), (30, 81), (11, 81))
    litter(r, y, "broken_glass_debris", (22, 82), (27, 74), (12, 84))
    litter(r, y, "blood_decal", (19, 80), (20, 81), (19, 78))
    r.lamps(y + 5, [(12, 72), (20, 75), (28, 72), (12, 81), (20, 84), (30, 82)], broken=[(20, 75),
             (30, 82)], off=[(12, 81)], name="mall_ceiling_light")
    # Its kitchen.
    r.b.fill(8, 8, 89, 34, 8, 102, "apoc_facility:clinical_tile")
    r.plan(8, y, 89, """
        f f f . . . . . . . . . . . . . . . . . . . f f f . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        . . . c # c c c # c c c # . . . # c c c # . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        x . . . . . . . . . . . . . . . . . . . . . . . . . .
        x . . . k k s k . . k k t t k . . k k k s . . . . . .
        p . . . n n . n . . n n . . n . . n n . . . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . . . . . . . . . r
        . . . . . . . . . . . . . . . . . . . . . . . . . . r
        . j j Z . . . . C . g s s k k t t t F k . . a . e e .
    """, {"f": SHELF.format("south") + " x2", "c": "canteen_counter north", "x": "crate_stack east", "p": "supply_pallet east", "k": "kitchen_counter north", "s": "kitchen_sink north", "t": "kitchen_stove north", "n": "kitchen_counter south", "j": "crate_stack north", "Z": ("chest_freezer north", loot(18)),
          "C": ("display_cooler north", loot(18)), "g": "mall_trash_bin north", "F": "field_stove north state=on", "a": "fire_extinguisher north",
                   "e": "paper_box_stack north", "r": EMPTY.format("west") + " x2"})
    r.things(y, ("body_bag east", 23, 99), ("wood_debris north", 12, 95), ("caution_a_frame north", 19, 94))
    litter(r, y, "broken_glass_debris", (15, 100), (26, 95), (31, 98))
    litter(r, y, "blood_decal", (22, 99), (24, 100), (25, 99))
    r.lamps(y + 5, [(12, 91), (24, 91), (13, 99), (22, 95), (31, 99)], broken=[(22, 95)], off=[(12, 91)], name="mall_ceiling_light")
    # The head of the stairs.
    rails(r, 43, 45, 93, 99, "south")
    r.things(y, ("planter east", 36, 83), ("waiting_bench east", 36, 84), ("planter east", 36, 85), ("planter east", 36, 91),
             ("waiting_bench east", 36, 92), ("planter east", 36, 93), ("standing_board north", 41, 83), ("shopping_cart south", 39, 88),
             ("shopping_cart west", 47, 88), ("planter west", 49, 84), ("planter west", 49, 92), ("crate_stack west", 49, 98),
             ("crate_stack west x2", 49, 99), ("supply_pallet west", 48, 99),
             ("mall_trash_bin north", 37, 101), ("sandbag north layers=2 damaged=false", 42, 88), ("sandbag north layers=2 damaged=false", 43, 88),
             ("sandbag north layers=2 damaged=true", 44, 88), ("sleeping_bag north", 38, 99), ("sleeping_bag north", 40, 100),
             ("paper_box_stack north", 39, 101))
    litter(r, y, "scattered_papers", (40, 85), (47, 95), (38, 95))
    litter(r, y, "blood_decal", (43, 86), (45, 86))
    r.lamps(y + 5, [(40, 85), (40, 94), (47, 96)], broken=[(47, 96)], name="mall_ceiling_light")


def upstairs_east(r: Rooms) -> None:
    y = F2
    b = r.b
    # The stores over the bulk hall.
    for z in (*range(14, 23), *range(26, 29)):
        r.put((FALLEN if z in (17, 21) else BARE).format("east") + " x2", 125, y, z)
    for z in range(14, 29):
        r.put((FALLEN if z in (16, 24) else BARE).format("east") + " x2", 133, y, z)
    r.row(RACK.format("south") + " x2", 113, y, 8, 119, 8, but=(116,))
    r.row(EMPTY.format("south") + " x2", 126, y, 8, 137, 8, but=(129, 133))
    r.row(RACK.format("north") + " x2", 119, y, 42, 126, 42, but=(122,))
    r.row(BARE.format("west") + " x2", 139, y, 27, 139, 38, but=(31, 35))
    r.things(y, ("crate_stack south", 116, 8), ("crate_stack south", 129, 8), ("cable_reel south", 133, 8), ("crate_stack north", 122, 42),
             ("supply_pallet north", 115, 14), ("crate_stack north", 116, 14), ("crate_stack north x2", 116, 15), ("supply_pallet north", 119, 21),
             ("crate_stack north", 119, 22), ("pallet_jack south", 120, 12), ("crate_stack north", 115, 27), ("crate_stack north x2", 116, 27),
             ("supply_pallet north", 116, 28),
             ("supply_pallet north", 129, 17), ("crate_stack north", 129, 25), ("crate_stack north", 128, 25), ("wood_debris north", 129, 21),
             ("supply_pallet north", 137, 15), ("crate_stack west", 137, 19), ("crate_stack west", 138, 19), ("crate_stack north", 121, 32),
             ("crate_stack north x2", 122, 32), ("supply_pallet north", 123, 33), ("crate_stack north", 129, 34), ("supply_pallet north", 130, 34),
             ("crate_stack north", 130, 35),
             ("pallet_jack east", 126, 37), ("supply_pallet north", 135, 32), ("crate_stack north", 135, 33), ("oil_drum west", 139, 10),
             ("oil_drum west", 139, 11), ("fire_extinguisher west", 139, 17), ("office_desk west", 135, 40), ("swivel_chair east", 134, 40),
             ("paper_box_stack north", 136, 42), ("paper_box_stack north", 137, 42), ("mall_trash_bin north", 133, 42),
             ("sleeping_bag north", 138, 41), ("crate_stack east", 112, 30), ("supply_pallet east", 112, 24), ("shopping_cart north", 117, 38)
             )
    litter(r, y, "scattered_papers", (121, 17), (128, 29), (133, 39), (118, 33), (136, 24))
    litter(r, y, "blood_decal", (126, 31), (127, 32), (125, 33))
    r.lamps(y + 5, [(115, 12), (121, 18), (129, 12), (129, 22), (136, 18), (115, 24), (121, 30), (129, 30), (136, 28), (117, 37), (126, 39),
             (135, 38)],
            broken=[(129, 22), (117, 37)], off=[(115, 12), (121, 30), (136, 28)], name="industrial_lamp")

    # The offices beside them, and the archive behind.
    r.plan(141, y, 8, """
        f f f . F . f f . . P
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . D G . . . D G . .
        . . D G . . . D g . .
        . . . . . . . . . . .
        . . D G . . . d G . c
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . Q .
        . . . . . . . . . . .
        b . . . . . . . . . w
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        P . . . . . . . . . .
        x x . . . . . . . . h
    """, {"f": SHELF.format("south") + " x2", "F": ("medical_file_cabinet south", loot(19)), "P": "planter south", "D": "desk west", "G": "desk east", "d": "desk west bare", "g": "desk east bare", "c": "photocopier west", "Q": ("equipment_crate west", loot(20)), "b": "mall_trash_bin east", "w": "water_dispenser_military west", "x": "paper_box_stack north", "h": "crate_stack north"})
    r.set("briefing_board", 151, y + 1, 17, "west")
    litter(r, y, "scattered_papers", (147, 13), (143, 17), (149, 21), (145, 9))
    r.lamps(y + 5, [(144, 12), (149, 12), (146, 20)], broken=[(149, 12)], name="mall_ceiling_light")
    for z in (30, 34, 38):
        for x in range(142, 151):
            if x != 146:
                r.put(SHELF.format("south") + " x2", x, y, z)
    r.things(y, ("paper_box_stack south", 142, 27), ("paper_box_stack south", 143, 27), ("folding_table south", 149, 28),
             ("folding_chair west", 150, 28), ("paper_box_stack north", 141, 42), ("paper_box_stack north", 142, 42),
             ("paper_box_stack north", 144, 42), ("crate_stack north", 151, 42), ("crate_stack north", 150, 42), ("sleeping_bag west", 151, 40),
             ("wood_debris north", 146, 36))
    litter(r, y, "scattered_papers", (145, 32), (147, 33), (144, 36), (148, 40), (146, 29), (149, 32))
    r.lamps(y + 5, [(146, 28), (146, 32), (146, 40)], broken=[(146, 32)], off=[(146, 40)], name="mall_ceiling_light")

    # Kitchens on show at the head of the hardware hall: four bays; in the third people held out.
    for x in (120, 128, 136, 144):
        b.fill(x, y, 44, x, y + 3, 48, "apoc_facility:mall_cladding_ivory")
    r.plan(117, y, 44, """
        . P . # k k s t k f . # k t k k s . f # . x x . . . . # k k k s t k .
        . . . # . . . . . . . # . . . . . . . # . . . . . . . # . . . . . . .
        . . . # . . i i . . . # . . . . . . . # b . . . b . b # . e m w . . .
        . . . # . . . . . . P # P . i i . . . # . . . . . . . # . . . . . . .
        . . . # . . . . . . . # . . . . . . . # . . . l . . . # . . . . . . .
    """, {"P": "planter south", "k": "kitchen_counter south", "s": "kitchen_sink south", "t": "kitchen_stove south", "f": SHELF.format("south") + " x2", "i": "kitchen_counter north", "x": "crate_stack south", "b": "sleeping_bag south", "l": "low_table north", "e": "folding_chair east", "m": "food_court_table north", "w": "folding_chair west"})
    r.things(y, ("reception_counter south", 131, 52), ("reception_counter south", 132, 52), ("swivel_chair south", 131, 51),
             ("standing_board south", 123, 51), ("planter north", 121, 55), ("waiting_bench north", 122, 55), ("waiting_bench north", 123, 55),
             ("planter north", 124, 55), ("shopping_cart east", 127, 53), ("sandbag south layers=2 damaged=false", 138, 51),
             ("sandbag south layers=2 damaged=false", 139, 51), ("sandbag south layers=2 damaged=true", 142, 51), ("crate_stack south", 143, 51),
             ("planter north", 137, 55), ("waiting_bench north", 138, 55), ("mall_trash_bin north", 139, 55), ("crate_stack west", 151, 50),
             ("crate_stack west x2", 151, 51), ("supply_pallet west", 151, 52), ("body_bag east", 147, 53), ("wood_debris north", 135, 50),
             ("planter west", 151, 44), ("mall_trash_bin south", 118, 48))
    litter(r, y, "scattered_papers", (125, 50), (133, 54), (141, 49), (146, 50))
    litter(r, y, "blood_decal", (146, 54), (145, 52), (140, 53))
    r.lamps(y + 5, [(124, 47), (132, 47), (140, 47), (148, 47), (127, 53), (141, 53), (118, 53)], broken=[(132, 47),
             (141, 53)], off=[(124, 47)], name="mall_ceiling_light")
    # Down either side of the well.
    r.things(y, ("planter west", 115, 60), ("waiting_bench west", 115, 61), ("waiting_bench west", 115, 62), ("planter west", 115, 63),
             ("crate_stack west", 113, 69), ("supply_pallet west", 113, 70), ("crate_stack west", 114, 69), ("shopping_cart south", 112, 65),
             ("planter west", 115, 74), ("waiting_bench west", 115, 75), ("planter west", 115, 76), ("mall_trash_bin west", 112, 80),
             ("sleeping_bag north", 114, 82), ("sleeping_bag north", 115, 80),
             ("planter west", 151, 60), ("planter west", 151, 61), ("waiting_bench west", 151, 62), ("crate_stack west", 148, 67),
             ("crate_stack west x2", 149, 67), ("supply_pallet west", 149, 68), ("shopping_cart south", 147, 73), ("planter west", 151, 75),
             ("crate_stack west", 151, 76), ("mall_trash_bin west", 151, 70))
    litter(r, y, "scattered_papers", (113, 63), (114, 78), (148, 63), (150, 72))
    rails(r, 113, 115, 47, 53, "south")

    # Their computers: desks before, the machines behind glass.
    r.plan(111, y, 86, """
        . . . . . P . . . . . . . f f f . . p
        . . . . . . . . . . . . . . . . . . p
        . . . . . . . . . . . . . . . . . . .
        . . . . . D G . . D G . . D G . . . .
        . . . . . D g . . D G . . d G . . . .
        w . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . . .
        b . . . . . . . . . . . . . . . . . x
    """, {"P": "planter south", "f": SHELF.format("south") + " x2", "p": "paper_box_stack west", "D": "desk west", "G": "desk east", "d": "desk west bare", "g": "desk east bare", "w": "water_dispenser_military east", "b": "mall_trash_bin east", "x": "crate_stack west"})
    for z in (97, 99):
        for x in range(113, 128):
            if x not in (117, 121, 125):
                r.put(f"server_rack {'north' if z == 97 else 'south'} state={'on' if (x * 7 + z) % 3 else 'off'}", x, y, z)
    r.things(y, ("transformer_unit north", 122, 102), ("switchgear_cabinet north", 125, 102), ("switchgear_cabinet north", 126, 102),
             ("cable_reel north", 112, 102), ("server_rack north state=off", 115, 102), ("server_rack north state=off", 116, 102),
             ("server_rack north state=off", 118, 102), ("rugged_terminal west state=on", 129, 98), ("fire_extinguisher west", 129, 100))
    litter(r, y, "scattered_papers", (119, 92), (125, 92), (114, 89))
    r.lamps(y + 5, [(114, 89), (120, 91), (127, 91), (116, 98), (124, 98)], broken=[(127, 91)], off=[(116, 98)], name="mall_ceiling_light")

    # The company's own office: the table, the desk, the safe.
    glass(r, 139, y, 86, 102, 92)
    r.plan(131, y, 86, """
        P . f f f . . P # P . . . . f f S f f . P
        . . . . . . . . # . . . . . . . . . . . .
        . . . . . . . . # . . . . . . . . . . . .
        . . . . R v . . # . . . . . . . . . . . .
        . . . . R . . . # . . . . . . a . E . . .
        . . . . . . . . # . . . . . . . . e . . .
        . . . . . . . . . . . . . . . a . . . . .
        . . . . . . . . . . . . . . . . . . . . .
        . . . . . . . . # . . . . . . . . . . . .
        . . . c c . c . # . . . . . . . . . . . .
        . . m m m m m . # . . . . . . . . . . . F
        . . . n . n n . # . . . . . . . . . . . x
        . . . . . . . . # . . . . . . . . . . . x
        . . . . . . . . # . . . s . l . t . . . .
        . . . . . . . . # . . . s . . . . . . . .
        . . . . . . . . # . . . . . . . . . . . .
        P b b . . . . P # . k k h . P . . . . . P
    """, {"P": "planter south", "f": SHELF.format("south") + " x2", "S": ("commercial_safe south", loot(24)), "a": "swivel_chair east", "E": "desk east", "e": "desk east bare", "c": "folding_chair south", "m": "folding_table north", "n": "folding_chair north", "F": ("medical_file_cabinet west", loot(18)), "x": "paper_box_stack west",
          "s": "waiting_bench east", "l": "low_table north", "t": "tv_old west", "b": "paper_box_stack north", "k": "kitchen_counter north",
                   "h": "kitchen_sink north", "R": "reception_counter west", "v": "swivel_chair west"})
    litter(r, y, "scattered_papers", (147, 88), (144, 93), (135, 99), (149, 95))
    litter(r, y, "blood_decal", (150, 91), (149, 92))
    r.lamps(y + 5, [(135, 90), (143, 90), (148, 92), (135, 98), (145, 98)], broken=[(143, 90)], off=[(145, 98)], name="mall_ceiling_light")


# ---------------------------------------------------------------------------------------------------------------------- outside, lamps

def forecourt(r: Rooms) -> None:
    y = F1
    # The last bus stands where it always stopped.
    r.put("bus_wreck east", 72, y, 117, loot(16))
    for x, z in ((60, 108), (96, 109), (91, 107), (68, 110), (103, 111), (54, 110)):
        r.put(("shopping_cart west", "shopping_cart south", "shopping_cart east")[(x + z) % 3], x, y, z)
    r.things(y, ("jersey_barrier south", 73, 107), ("jersey_barrier south", 74, 107), ("sandbag south layers=2 damaged=false", 75, 107),
             ("sandbag south layers=2 damaged=true", 76, 107), ("sandbag south layers=2 damaged=false", 84, 107),
             ("sandbag south layers=2 damaged=false", 85, 107), ("jersey_barrier south", 86, 107), ("jersey_barrier south", 87, 107),
             ("planter south", 70, 106), ("planter south", 89, 106), ("street_bench south", 68, 106), ("street_bench south", 91, 106),
             ("planter south", 66, 106), ("planter south", 93, 106), ("traffic_cone south", 79, 113), ("traffic_cone south", 82, 114),
             ("body_bag south", 89, 110), ("body_bag south", 91, 111), ("traffic_barrier south", 96, 113), ("traffic_barrier south", 98, 113))
    litter(r, y, "blood_decal", (90, 112), (88, 111))
    for z0 in (108, 118):
        for x in (*range(14, 46, 4), *range(112, 136, 4)):
            for z in range(z0, z0 + 4):
                if r.b.get(x, 0, z)[0] == "apoc_facility:asphalt_road":
                    r.b.set(x, 0, z, "apoc_facility:road_line_white", {"facing": "north"})
    for what, x, z in (("sedan_wreck south", 20, 111), ("sedan_wreck south", 32, 111), ("sedan_wreck north", 35, 108),
            ("sedan_wreck north", 27, 118), ("sedan_wreck south", 40, 121), ("sedan_wreck south", 118, 111), ("sedan_wreck north", 125, 108),
            ("sedan_wreck south", 122, 121), ("sedan_wreck east", 56, 116)):
        r.put(what, x, y, z)


def lights(r: Rooms) -> None:
    """The halls' lamps, about every seven blocks between those that hang there already: some still burn, some flicker, some are dead."""
    b = r.b
    hung = [at for at, (name, *_) in b.cells.items() if name.split(":")[1] in LAMPS]
    for y, step, x0, z0 in ((B1 + 3, 8, 12, 12), (F1 + 5, 7, 10, 10), (F2 + 5, 7, 10, 10)):
        for x in range(x0, 151, step):
            for z in range(z0, 103, step):
                if b.get(x, y, z)[0] != "minecraft:air" or b.get(x, y - 1, z)[0] != "minecraft:air" or b.get(x, y + 1, z)[0] not in FULL_CUBE_BLOCKS:
                    continue
                if any(hy in (y, y + 1) and abs(hx - x) < 5 and abs(hz - z) < 5 for hx, hy, hz in hung):
                    continue
                k = (3 * x + 5 * z) % 10
                b.set(x, y, z, "apoc_facility:mall_ceiling_light", {"facing": "south", "state": "on" if k < 4 else "broken" if k < 6 else "off"})
    # Over the grocery hall, from its trusses
    for x in (58, 72, 86, 100):
        for z in (15, 22, 28):
            r.set("high_bay_lamp", x, 12, z, "north", state="broken" if (x + z) % 5 == 0 else "off" if (x + z) % 3 == 0 else "on")
