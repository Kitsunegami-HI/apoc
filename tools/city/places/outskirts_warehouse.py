"""A warehouse of two gables on a loading dock: racks in rows, an office on stilts in a corner of the hall, another of two storeys beside it."""
from kits.outskirts import flip, gate, green, hall, holes, litter, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 1, "shops": 1, "edge": 5}
LOOKS = [
    dict(wall="town_corrugated_rust", office="town_plaster_grey", gates=("half", "shut", "open")),
    dict(wall="town_corrugated_blue", office="town_plaster_white", gates=("bent", "open", "low"), flip=True, ruin=True),
]


def warehouse(look, i):
    c = Canvas(32, 16, f"warehouse {i}")
    r, wall = c.rng, look["wall"]
    yard(c, 0, 0, 31, 0); yard(c, 0, 1, 0, 14); yard(c, 1, 11, 31, 14, "asphalt_road", grass=0, dirt=0, cracks=.35); c.fill(0, 0, 15, 31, 0, 15, "sidewalk_paver"); yard(c, 31, 1, 31, 10)
    # the hall stands a block over the street, its dock before it
    for x in (1, 12): hall(c, x, 1, x + 10, 10, 8, wall, "quay_concrete", "gable", floor="quay_concrete")
    c.clear(11, 2, 2, 12, 7, 9); c.fill(1, 1, 1, 22, 1, 11, "quay_concrete"); c.fill(11, 8, 2, 12, 8, 9, "gantry_steel_truss")
    for z in (4, 7): c.fill(11, 2, z, 11, 7, z, "gantry_steel_truss")
    c.put(0, 1, 11, "quay_concrete_stairs[facing=east]"); c.put(23, 1, 11, "quay_concrete_stairs[facing=west]")
    for x, how in zip((3, 9, 16), look["gates"]):
        gate(c, x, 2, 10, S, 5, 4, how)
        for k in (x - 1, x + 5): c.fill(k, 2, 10, k, 5, 10, "weathered_concrete")
    c.fill(1, 6, 10, 22, 6, 10, "town_fascia_stripes"); c.fill(1, 6, 11, 22, 6, 11, "roof_tin_red_slab[type=bottom]")
    for x in (3, 14): c.window(x, 8, 10, S, 7, 2, "window_ribbon", ["whole", "broken", "whole", "boarded", "broken", "broken", "whole"])
    for x in (2, 8, 15, 21): c.back(x, 1, 12, N, "dock_rubber_fender")
    for z in (3, 7): c.window(1, 5, z, W, 2, 2, "window_ribbon", ["broken", "whole"])
    # racks in rows, three high, one of them down
    for x, z0, z1 in ((4, 2, 7), (8, 3, 7), (14, 5, 7), (18, 4, 7)):
        for z in range(z0, z1 + 1):
            for y in range(2, 5):
                if x == 8 and z > 5 or x == 18 and y == 4: continue
                c.put(x, y, z, f"pallet_rack[condition={'loaded' if r.random() < .45 else 'empty'},facing=east]")
    c.put(8, 2, 6, "industrial_shelf[condition=collapsed,facing=east]"); c.put(9, 2, 7, "wood_debris[facing=south]"); c.put(7, 2, 7, "paper_box_stack[facing=west]"); c.put(8, 2, 8, "paper_box_stack[facing=south]")
    c.put(2, 2, 2, "pallet_cargo[facing=south]"); c.put(21, 2, 8, "shipping_crate[facing=west]"); c.put(21, 3, 8, "crate_stack"); c.put(21, 2, 7, "crate_stack"); c.put(6, 2, 2, "crate_stack"); c.put(9, 2, 3, "pallet_cargo[facing=east]")
    c.big(12, 2, 7, "forklift_wreck", N) if i == 0 else c.put(12, 2, 8, "pallet_jack[facing=south]"); c.put(2, 2, 9, "oil_drum"); c.put(14, 2, 9, "cable_reel[facing=west]")
    # an office on stilts over the back corner, up a flight along the back wall
    c.fill(16, 7, 2, 21, 7, 5, "metal_catwalk[facing=north]"); c.fill(17, 7, 2, 21, 7, 5, "pier_timber_planks")
    c.stairs(10, 2, 2, E, 6, block="steel_stairs")
    c.fill(17, 8, 2, 17, 10, 5, "town_plaster_grey"); c.fill(18, 8, 5, 21, 10, 5, "town_plaster_grey"); c.window(18, 9, 5, S, 3, 1, "window_ribbon", ["broken", "whole", "broken"])
    c.door(17, 8, 3, W, "apartment_door", "left", True); c.back(16, 8, 5, S, "catwalk_railing"); c.note("closed", 17, 11, 2, 21, 14, 5)
    c.put(19, 8, 4, "office_desk[facing=north]"); c.put(19, 8, 3, "swivel_chair[facing=south]"); c.back(21, 8, 3, E, "customs_file_cabinet"); c.back(18, 8, 2, N, "commercial_safe") if i == 0 else c.back(18, 8, 2, N, "steel_bookshelf[condition=stocked]")
    for x in (16, 19):
        c.fill(x, 2, 5, x, 6, 5, "gantry_steel_truss", over=False)
    # the office beside it, two storeys: lockers and a stair below, desks above
    o = look["office"]
    c.fill(23, 0, 2, 30, 0, 10, "weathered_concrete"); c.ring(22, 2, 30, 10, 1, 11, o); c.fill(22, 1, 2, 22, 8, 10, wall); c.fill(22, 9, 2, 22, 14, 10, None)
    c.gable_roof(12, 1, 22, 10, 9, "z", "roof_tin_red", end=None); c.fill(23, 6, 3, 29, 6, 9, "pier_timber_planks"); c.fill(22, 9, 3, 22, 11, 9, o); c.fill(23, 12, 2, 30, 12, 10, "town_roof_felt")
    for x in range(23, 31): c.put(x, 13, 10, "parapet_cap[facing=south]"); c.put(x, 13, 2, "parapet_cap[facing=north]")
    for z in range(3, 10): c.put(30, 13, z, "parapet_cap[facing=east]")
    c.door(25, 1, 10, S, "shop_door_glass", "left", True); c.window(27, 2, 10, S, 3, 2, "window_sliding", ["whole", "broken", "broken"]); c.window(24, 8, 10, S, 5, 2, "window_ribbon", ["whole", "broken", "whole", "whole", "broken"])
    c.put(25, 3, 11, "concrete_canopy[facing=south]"); c.window(26, 8, 2, N, 2, 1, "window_frosted", ["whole", "broken"]); c.window(30, 8, 5, E, 2, 2, "window_sliding", ["broken", "whole"])
    c.big(24, 6, 11, "name_board[of=freight]", S)
    c.back(31, 1, 7, W, "ac_outdoor_unit"); c.back(31, 1, 9, W, "ac_outdoor_unit"); c.back(29, 5, 11, N, "electric_meter")
    c.door(22, 2, 5, E, "apartment_door", "right", True); c.put(23, 1, 5, "weathered_concrete_stairs[facing=west]"); c.clear(21, 2, 5, 21, 4, 5)
    c.stairs(29, 1, 9, N, 6, block="steel_stairs")
    for z in range(4, 10): c.back(28, 7, z, E, "catwalk_railing")
    c.back(25, 1, 3, N, "crew_locker"); c.back(26, 1, 3, N, "crew_locker"); c.back(27, 1, 3, N, "tall_locker_bottom"); c.back(27, 2, 3, N, "tall_locker_top"); c.put(26, 1, 6, "waiting_bench[facing=north]"); c.put(27, 1, 6, "waiting_bench[facing=north]"); c.back(23, 1, 8, W, "water_dispenser_military"); c.put(24, 1, 3, "planter[facing=south]")
    for x in (24, 26): c.put(x, 7, 7, "office_desk[facing=south]"); c.put(x, 7, 8, "swivel_chair[facing=north]")
    c.back(23, 7, 4, W, "customs_file_cabinet"); c.back(23, 7, 5, W, "steel_bookshelf[condition=stocked]"); c.back(23, 7, 9, W, "photocopier"); c.back(25, 7, 3, N, "steel_bookshelf[condition=empty]"); c.put(26, 7, 4, "paper_box_stack[facing=north]")
    # before it
    c.big(9 if i == 0 else 3, 1, 12, "box_truck_wreck", W); c.put(16, 1, 13, "wood_debris[facing=south]"); c.put(20, 1, 12, "pallet_rack[condition=empty,facing=south]");
    c.big(28, 1, 11, "drink_machine_red", S); c.put(23, 1, 14, "traffic_cone"); c.put(29, 1, 14, "jersey_barrier[facing=south]"); c.put(30, 1, 14, "jersey_barrier[facing=south]"); c.big(26, 1, 13, "bicycle", S)
    for y in range(1, 13): c.back(29, y, 1, S, "caged_ladder")
    for x in (4, 19): c.back(x, 6, 0, S, "exhaust_fan[state=broken]")
    c.door(8, 2, 1, N, "apartment_door", "left"); c.put(8, 1, 0, "quay_concrete_stairs[facing=east]"); c.put(9, 1, 0, "quay_concrete"); c.put(8, 1, 0, "quay_concrete"); c.put(7, 1, 0, "quay_concrete_stairs[facing=east]")
    c.big(26, 13, 6, "rooftop_ac_unit", S)
    return c


def places():
    for i, look in enumerate(LOOKS):
        c = warehouse(look, i)
        if look.get("flip"): c = flip(c)
        p = Place(f"outskirts_warehouse_{i + 1}", lots=(2, 1), seed=i, about="racks in a hall of two gables on a dock, offices", fronts=False)
        p.paste(c, 0, 0, 0)
        if look.get("ruin"): p.crumble(27, 14, 5, 6.5); p.rubble(23, 2, 30, 9, y=2, much=.45, big=.2)
        else: holes(p, 1, 1, 22, 10, 9, 15, n=4, size=7)
        p.marker(*((19, 2, 3) if look.get("flip") else (13, 2, 4)), chance=.2)
        litter(p, 0, 1, 31, 12); litter(p, 1, 2, 22, 9, y=2); green(p, 0, 0, 31, 14, much=.35)
        yield p
