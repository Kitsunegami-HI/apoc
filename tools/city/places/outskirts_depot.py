"""A coach company's depot: a tin roof over three bays, buses that never left, its house of two storeys from where one steps out on
that roof; one bus stands across the yard as if somebody had tried to block the gate."""
from kits.outskirts import fence, flip, green, litter, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 1, "shops": 1, "centre": 1, "edge": 4}


def bays(c):
    """Three bays under a flat roof of tin on trusses, open to the yard."""
    t = "gantry_steel_truss"
    c.fill(0, 0, 2, 19, 0, 13, "weathered_concrete")
    for z in (2, 13): c.fill(0, 5, z, 19, 5, z, t)
    for x in (0, 6, 12, 18):
        c.fill(x, 1, 2, x, 4, 2, t); c.fill(x, 1, 13, x, 4, 13, t); c.fill(x, 5, 2, x, 5, 13, t)
    c.fill(0, 6, 1, 19, 6, 14, "roof_tin_red_slab[type=bottom]"); c.fill(0, 5, 14, 19, 5, 14, "town_fascia_stripes")
    c.fill(0, 1, 1, 19, 4, 1, "town_corrugated_blue"); c.fill(0, 5, 1, 19, 5, 1, "town_corrugated_blue")
    for x in (2, 8, 14): c.big(x, 1, 3, "bus_wreck", S)
    for x in (5, 17): c.back(x, 1, 2, N, "workbench_vise")
    c.back(11, 1, 2, N, "industrial_toolbox"); c.back(1, 1, 5, W, "oil_drum"); c.back(1, 1, 6, W, "oil_drum"); c.put(12, 1, 6, "mechanical_parts_crate[facing=west]"); c.put(6, 1, 8, "crate_stack"); c.put(13, 1, 11, "fuel_jerrycan[facing=south]")
    c.clear(5, 1, 1, 5, 2, 1); c.put(5, 1, 2, "wood_debris[facing=south]")


def house(c, wall):
    """Ten by fourteen, two storeys: a waiting room with a counter and the drivers' room below, beds and the man at the radio above."""
    x0, z0, x1, z1 = 21, 3, 30, 16
    c.fill(x0, 0, z0, x1, 0, z1, "weathered_concrete"); c.ring(x0, z0, x1, z1, 1, 11, wall); c.fill(x0 + 1, 6, z0 + 1, x1 - 1, 6, z1 - 1, "pier_timber_planks"); c.fill(x0, 6, z1, x1, 6, z1, "town_fascia_stripes"); c.fill(x0, 6, z0, x0, 6, z1, "town_fascia_stripes")
    c.flat_roof(x0, z0, x1, z1, 12, rim=wall)
    c.big(24, 6, 17, "name_board[of=bus]", S)
    # the waiting room
    c.doors(24, 1, 16, S, "shop_door_glass", True); c.window(26, 2, 16, S, 3, 2, "window_sliding", ["whole", "broken", "whole"]); c.put(24, 3, 17, "concrete_canopy[facing=south]"); c.put(25, 3, 17, "concrete_canopy[facing=south]")
    c.door(21, 1, 11, W, "apartment_door", "left", True); c.window(21, 2, 13, W, 2, 2, "window_sliding", ["broken", "whole"])
    c.fill(22, 1, 9, 29, 5, 9, wall); c.door(23, 1, 9, S, "apartment_door", "right", True)
    c.fill(25, 1, 11, 27, 1, 11, "reception_counter[facing=south]"); c.put(26, 1, 10, "swivel_chair[facing=south]"); c.back(27, 1, 10, N, "steel_bookshelf[condition=stocked]"); c.put(25, 1, 11, "cash_register_counter[facing=south]")
    for x in (23, 24): c.put(x, 1, 13, "waiting_bench[facing=north]")
    c.back(22, 1, 15, W, "magazine_rack"); c.back(22, 1, 14, W, "planter") ; c.put(27, 1, 14, "trash_bags[facing=west]")
    c.stairs(29, 1, 15, N, 6, block="steel_stairs"); c.window(30, 8, 12, E, 2, 2, "window_sliding", ["whole", "broken"])
    # the drivers' room, its door to the back
    c.door(26, 1, 3, N, "apartment_door", "left"); c.window(23, 2, 3, N, 2, 1, "window_frosted", ["whole", "broken"])
    for x in (28, 29): c.back(x, 1, 4, N, "tall_locker_bottom"); c.back(x, 2, 4, N, "tall_locker_top")
    c.back(29, 1, 5, E, "crew_locker"); c.back(29, 1, 6, E, "crew_locker"); c.put(26, 1, 7, "mess_table[facing=south]"); c.put(27, 1, 7, "mess_table[facing=south]"); c.put(26, 1, 8, "mess_bench[facing=south]"); c.put(27, 1, 6, "folding_chair[facing=south]")
    c.back(22, 1, 5, W, "kitchen_sink"); c.back(22, 1, 6, W, "kitchen_counter"); c.back(22, 1, 7, W, "home_fridge")
    # above: beds behind, the radio room before, a door to the roof of the bays
    c.fill(22, 7, 8, 28, 11, 8, wall); c.door(24, 7, 8, S, "apartment_door", "left", True); c.fill(29, 7, 8, 29, 11, 8, wall)
    for x in (22, 28): c.put(x, 7, 5, "bunk_bed_frame[facing=south]"); c.put(x, 7, 6, "bunk_bed_frame[facing=south]")
    c.back(26, 7, 4, N, "steel_wardrobe"); c.back(22, 7, 7, W, "steel_footlocker"); c.window(24, 8, 3, N, 2, 2, "window_sliding", ["broken", "whole"]); c.window(30, 8, 5, E, 2, 2, "window_sliding", ["whole", "whole"]); c.put(25, 7, 6, "folding_chair[facing=east]")
    c.window(23, 8, 16, S, 5, 2, "window_sliding", ["whole", "broken", "broken", "whole", "broken"]); c.put(24, 7, 15, "radio_station[facing=north]"); c.put(26, 7, 15, "office_desk[facing=south]"); c.put(26, 7, 14, "swivel_chair[facing=south]"); c.put(24, 7, 14, "folding_chair[facing=south]")
    c.back(26, 7, 9, N, "customs_file_cabinet"); c.back(27, 7, 9, N, "steel_bookshelf[condition=stocked]"); c.back(22, 7, 13, W, "briefing_board"); c.back(22, 7, 14, W, "tv_old"); c.door(21, 7, 10, W, "apartment_door", "right", True); c.put(20, 6, 10, "metal_catwalk[facing=north]"); c.put(20, 6, 11, "metal_catwalk[facing=north]")
    for z in range(10, 16): c.back(28, 7, z, E, "catwalk_railing")
    c.big(27, 13, 7, "rooftop_ac_unit", S); c.put(23, 13, 13, "tv_antenna[facing=south]"); c.put(29, 13, 14, "comms_antenna[facing=south]")
    for y in range(1, 14): c.back(28, y, 2, S, "caged_ladder")


def depot(i):
    c = Canvas(32, 32, f"depot {i}")
    yard(c, 0, 0, 31, 30, "asphalt_road", grass=.0, dirt=0, cracks=.45); c.fill(0, 0, 31, 31, 0, 31, "sidewalk_paver"); yard(c, 0, 0, 31, 0)
    for x, z in ((3, 28), (28, 20), (10, 17), (20, 24)): patch(c, x, z, 16, "road_gravel_shoulder", ("asphalt_road", "road_cracked"))
    bays(c); house(c, ("town_plaster_ochre", "town_plaster_grey")[i])
    # the yard: one bus across it, one that burnt by the fence, fuel, the washer's drums
    c.big(9, 1, 24, "bus_wreck", E); c.big(2, 1, 17, "bus_wreck", N)
    for z in range(16, 27):
        for x in range(0, 6):
            if c.name(x, 0, z) in ("asphalt_road",) and c.rng.random() < .5: c.put(x, 0, z, "road_patched")
    c.fill(23, 0, 21, 27, 0, 22, "weathered_concrete"); c.big(24, 1, 21, "fuel_pump", S); c.big(26, 1, 21, "fuel_pump", S); c.put(23, 1, 22, "warning_post[facing=south]"); c.put(27, 1, 22, "warning_post[facing=south]")
    c.big(28, 1, 24, "kei_van", N); c.big(20, 1, 19, "sedan_wreck", S); c.put(7, 1, 20, "traffic_cone"); c.put(17, 1, 17, "traffic_cone"); c.put(8, 1, 26, "jersey_barrier[facing=west]"); c.put(8, 1, 27, "jersey_barrier[facing=west]"); c.put(18, 1, 25, "jersey_barrier[facing=east]")
    for x, z in ((30, 19), (30, 20), (29, 19)): c.put(x, 1, z, "oil_drum")
    c.put(12, 1, 28, "cardboard_boxes[facing=south]"); c.put(15, 1, 23, "wood_debris[facing=west]"); c.put(14, 1, 20, "crate_stack"); c.put(14, 1, 19, "cable_reel[facing=west]"); c.put(5, 1, 22, "roof_debris[facing=south]")
    # the fence, its two gates; the stop of the line on the pavement before it
    fence(c, 0, 30, 4, 30, 2, "wire_mesh_fence"); fence(c, 12, 30, 19, 30, 2, "wire_mesh_fence"); fence(c, 27, 30, 31, 30, 2, "wire_mesh_fence")
    for x in (4, 12, 19, 27): c.fill(x, 1, 30, x, 3, 30, "weathered_concrete")
    c.put(6, 1, 30, "barrier_gate[facing=south,open=true]"); c.put(21, 1, 29, "traffic_barrier[facing=south]"); c.put(22, 1, 29, "traffic_barrier[facing=south]")
    fence(c, 0, 14, 0, 29, 2, "town_block_wall", gaps=1); fence(c, 31, 1, 31, 29, 2, "town_block_wall", gaps=2)
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = depot(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_depot_{i + 1}", lots=(2, 2), seed=i, about="buses in three bays, a yard, the company's house of two storeys", fronts=False)
        p.paste(c, 0, 0, 0)
        if turn: p.crumble(17, 7, 12, 4.5); p.rubble(12, 9, 21, 15, much=.35, big=.3)
        else: p.crumble(1, 7, 13, 4)
        p.marker(*((5, 7, 11) if turn else (25, 7, 11)), chance=.2)
        litter(p, 0, 0, 31, 30, much=.04); litter(p, 1, 1, 30, 15, y=7, much=.05); green(p, 0, 0, 31, 30, much=.4)
        yield p
