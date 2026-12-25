"""The small supermarket: two lots of it under one sheet roof with a long band of colour, tills by the glass, aisles, a cold wall, and behind them the
store with its ramp and the office over it."""
from kits.offices import billboard, ivy
from kits.shops import House
from lib.canvas import E, N, S, W, Place

TOWNS = {"shops": 1, "homes": 2, "edge": 1}


def market(seed, band="mall_cladding_green", wall="town_plaster_white"):
    """0: queues, panic, empty shelves, a barricade of carts at the doors. 1: the roof is down over the aisles in the east."""
    h = House("market", 32, wall, (0, 7), back=1, front=11, seed=seed, sides="town_plaster_grey", slab="town_roof_felt", ground="mall_terrazzo_tile")
    r = h.rng
    h.inside_door = "hospital_swing_door"
    h.flat("town_roof_felt"); h.patina(24, 7)
    h.fill(0, 5, 11, 31, 7, 11, band); h.fill(0, 5, 9, 0, 7, 10, band); h.fill(31, 5, 9, 31, 7, 10, band)
    h.face(S, ("""
 GGgGGgGGGGGGGGgGGGGGGGGgGG
 GGgGGgGGDDGGDDgGGGGGGGGgGG  D
 GG    GGDDGGDDgGG  GGGG     D""", """
 GGXGGXGGGGGGGGXGGG-GGG====
 GGXGGXGGDDGGDDXGGG GG.====  D
 XX    XXDDGGDDXXX  GG.====  D""")[seed], open=True)
    h.fill(6, 4, 12, 18, 4, 13, "concrete_canopy[facing=south]")
    for x in (7, 17): h.fill(x, 1, 13, x, 3, 13, "weathered_concrete_wall")
    h.later(11, 5, 12, "name_board[of=market]")
    # the store behind, in the west, two storeys; a wall between it and the shop
    h.fill(1, 1, 5, 24, 6, 5, h.sides)
    h.clear(4, 1, 5, 5, 2, 5); h.clear(20, 1, 5, 20, 2, 5)
    h.fill(1, 4, 2, 13, 4, 4, "weathered_concrete"); h.fill(14, 1, 2, 14, 6, 4, h.sides); h.clear(14, 1, 3, 14, 2, 3)
    for x in (9, 10, 11): h.put(x, 3, 1, "roller_shutter[facing=north,state=open]"); h.clear(x, 1, 1, x, 2, 1)
    h.door(18, 1, 1, N, "apartment_door", "left", True)
    # behind: stairs up to the office at the west end
    h.stairs(8, 1, 4, W, 4, 1, "weathered_concrete_stairs", "weathered_concrete")
    h.fill(5, 7, 4, 8, 7, 4, "town_roof_felt")
    h.window(2, 5, 5, S, 2, 1, "window_sliding", "whole"); h.window(9, 5, 5, S, 3, 1, "window_sliding", "broken")
    put = h.put
    put(1, 5, 2, "office_desk[facing=east]"); put(2, 5, 2, "swivel_chair[facing=west]"); put(3, 5, 2, "commercial_safe[facing=south]"); put(5, 5, 2, "steel_bookshelf[condition=stocked,facing=south]"); put(1, 5, 4, "cctv_console[facing=east]")
    put(11, 5, 2, "tall_locker_bottom[facing=south]"); put(11, 6, 2, "tall_locker_top[facing=south]"); put(12, 5, 4, "mess_bench[facing=north]")
    # the store
    for x, z, n in ((2, 2, "pallet_rack[condition=empty,facing=south]"), (3, 2, "pallet_rack[condition=loaded,facing=south]"), (1, 4, "paper_box_stack"), (5, 2, "pallet_cargo[facing=south]"), (13, 2, "pallet_jack[facing=west]"), (12, 4, "crate_stack"),
                    (16, 2, "canteen_counter[facing=south]"), (17, 4, "paper_box_stack"), (22, 2, "kitchen_sink[facing=south]"), (23, 2, "kitchen_counter[facing=south]"), (24, 2, "canteen_counter[facing=south]")): put(x, 1, z, n)
    # the shop: the cold wall along the back, aisles east to west, tills at the glass
    for x in list(range(7, 19)): put(x, 1, 6, r.choices(("display_cooler[state=off,facing=south]", "supermarket_shelf[condition=empty,facing=south]", "canteen_counter[facing=south]"), (1, 9, 5))[0])
    put(8, 1, 6, "display_cooler[state=broken,facing=south]")
    for z in (8, 9):
        for x in [*range(13, 18), *range(20, 24)]: put(x, 1, z, f"supermarket_shelf[condition={'collapsed' if r.random() < .25 else 'empty'},facing={N if z == 8 else S}]")
    put(15, 1, 8, "supermarket_shelf[condition=stocked,facing=north]"); put(21, 1, 9, "supermarket_shelf[condition=stocked,facing=south]")
    for x in (2, 5): put(x, 1, 8, "cash_register_counter[facing=west]"); put(x, 1, 9, "canteen_counter[facing=west]"); put(x, 1, 7, "reception_counter[facing=west]")
    for x in (26, 27, 28): put(x, 1, 7, "display_showcase[facing=south]") if x < 28 else put(x, 1, 7, "chest_freezer[facing=south]")
    for x in (26, 28): put(x, 1, 3, "crate_stack"); put(x, 1, 2, "crate_stack") if x == 26 else None
    put(30, 1, 2, "crate_stack"); put(30, 1, 4, "magazine_rack[facing=west]"); put(1, 1, 10, "planter[facing=north]")
    for x, z in ((4, 7), (10, 8), (16, 7), (22, 7), (28, 9), (27, 4)): put(x, 6, z, f"mall_ceiling_light[state={r.choice(('off', 'broken', 'broken'))}]")
    for x in range(26, 31, 2): h.window(x, 4, 1, N, 1, 1, "window_frosted")
    h.litter(0, 26, ("scattered_papers", "scattered_papers", "broken_glass_debris", "leaf_litter"))
    if seed == 0:
        for x, z in ((8, 9), (9, 9), (11, 9), (12, 10), (8, 10)): put(x, 1, z, f"shopping_cart[facing={r.choice((N, E, S, W))}]")
    else: put(9, 1, 9, "shopping_cart[facing=east]")
    # the roof
    h.big(4, 8, 3, "rooftop_ac_unit", S); h.big(8, 8, 3, "rooftop_ac_unit", S); h.big(18, 8, 3, "rooftop_water_tank", S) if seed == 0 else None
    h.put(14, 8, 6, "roof_vent"); h.put(12, 8, 8, "crate_stack"); h.put(13, 8, 8, "crate_stack")
    h.ladder(29, 1, 0, 7, S); h.clear(29, 8, 1, 29, 9, 1)
    billboard(h, 7, 17, 8, 11, 4, band, gone=(9,) if seed else (15, 16)); h.note("closed", 7, 8, 10, 17, 13, 10)
    for x in range(9, 16):
        if h.get(x, 10, 11): h.put(x, 10, 11, "mall_cladding_ivory"); h.put(x, 11, 11, "mall_cladding_ivory") if h.get(x, 11, 11) else None
    if seed == 1:
        h.crumble(25, 8, 9, 5.5, keep=("supermarket_shelf", "display_showcase", "chest_freezer"), rag=.4)
        h.rubble(20, 6, 30, 10, much=.45, big=.18)
        for x, z in ((22, 7), (27, 8), (29, 10)): h.put(x, 1, z, "town_roof_felt")
        for x in (24, 25): h.put(x, 1, 10, "highway_soffit")
    return h


def places():
    for i in range(2):
        p = Place(f"shops_market_{i + 1}", lots=(2, 1), seed=i, about="a small supermarket", ground="sidewalk_paver", fronts=False)
        p.paste(market(i, ("mall_cladding_green", "mall_cladding_blue")[i], ("town_plaster_white", "town_plaster_ochre")[i]), 0, 0, 0)
        p.fill(0, 0, 0, 31, 0, 0, "road_gravel_shoulder"); p.fill(0, 0, 12, 31, 0, 13, "sidewalk_paver"); p.fill(20, 0, 12, 31, 0, 14, "asphalt_road")
        for x in (20, 23, 26, 29): p.fill(x, 0, 12, x, 0, 14, "road_line_white[facing=east]")
        for x in (1, 2, 3, 4): p.put(x, 1, 13, "shopping_cart[facing=east]")
        p.big(0, 1, 12, "drink_machine_red", S); p.put(19, 1, 13, "planter[facing=south]"); p.put(19, 1, 14, "planter[facing=south]")
        for x in (8, 12): p.big(x, 1, 14, "bicycle", S)
        p.put(16, 1, 13, "cardboard_boxes[facing=south]") if i else p.put(16, 1, 13, "crate_stack")
        p.big(24, 1, 12, "kei_truck" if i == 0 else "sedan_wreck", E); p.fill(30, 1, 12, 31, 1, 12, "mall_trash_bin[facing=south]")
        ivy(p, 0, 31, 4, 12, 3, .1)
        p.marker(18, 1, 7, chance=.25)
        yield p
