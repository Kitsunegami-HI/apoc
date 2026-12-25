"""What stood by the road between two towns: a drivers' diner with a tin roof, a bus stop with its shelter, a kiosk and the last bus.
Out in the country they stand by a road that is no longer there (SCATTERED); at the edge of a town, by one that is."""
from kits.outskirts import SOIL, TURF, flip, green, holes, lean, litter, patch, tree, yard
from lib.canvas import E, N, S, W, Canvas, Place
from lib.signs import Tenant

TOWNS = {"edge": 3}
SCATTERED = {"outskirts_wayside_1": 3, "outskirts_wayside_2": 3, "outskirts_wayside_3": 3}


def road(c, z0, z1):
    """A strip of asphalt from side to side, breaking up at its edges."""
    yard(c, 0, z0, 15, z1, "asphalt_road", grass=0, dirt=.02, cracks=.35)
    for x in range(16):
        if c.rng.random() < .35: c.put(x, 0, z0, c.rng.choice(("road_gravel_shoulder", TURF)))


def diner(c, i):
    yard(c, 0, 0, 15, 15, grass=.42, dirt=.12); road(c, 10, 14)
    wall = ("town_plaster_white", "town_wood_siding")[i]
    # one long room, the kitchen behind its counter, a store and the lavatory at the east end
    c.fill(1, 0, 1, 13, 0, 8, "mall_terrazzo_tile"); c.ring(1, 1, 13, 8, 1, 4, wall); c.fill(10, 1, 2, 10, 4, 7, wall); c.fill(10, 0, 2, 13, 0, 7, "weathered_concrete")
    c.fill(1, 5, 1, 13, 5, 8, "town_roof_felt"); c.gable_roof(1, 0, 13, 9, 5, "x", "roof_tin_red", end=wall); c.note("closed", 1, 5, 0, 13, 11, 9)
    for x in range(2, 10):
        for y in (2, 3): c.put(x, y, 8, f"shopfront_glass[facing=south,condition={c.rng.choice(('whole', 'broken', 'whole', 'boarded'))}]") if x not in (5, 6) else None
    c.doors(5, 1, 8, S, "shop_door_glass", True); c.fill(5, 3, 8, 6, 3, 8, wall)
    c.big(2, 4, 9, ("shop_sign_ramen", "shop_sign_cafe")[i], S); c.put(4, 1, 9, "standing_board[facing=south,text=0]"); c.big(11, 1, 9, "drink_machine_red", S); c.big(12, 1, 9, "drink_machine_white", S); c.put(10, 1, 9, "mall_trash_bin[facing=south]")
    # counter, stools, tables; the kitchen
    for x in range(2, 9): c.put(x, 1, 4, "izakaya_counter[facing=south]"); c.put(x, 1, 5, "bar_stool") if x not in (4, 7) else None
    c.back(2, 1, 2, N, "kitchen_stove"); c.back(3, 1, 2, N, "kitchen_counter"); c.back(4, 1, 2, N, "kitchen_sink"); c.back(5, 1, 2, N, "kitchen_counter"); c.big(6, 1, 2, "home_fridge", S); c.back(7, 1, 2, N, "crate_stack")
    c.put(2, 1, 7, "food_court_table"); c.put(8, 1, 7, "food_court_table"); c.put(3, 1, 7, "folding_chair[facing=west]"); c.put(9, 1, 6, "magazine_rack[facing=west]")
    c.door(9, 1, 1, N, "apartment_door", "left", True); c.back(6, 1, 0, S, "ac_outdoor_unit")
    c.door(10, 1, 3, W, "sliding_door_wood", "left", True); c.back(13 - 1, 1, 2, N, "chest_freezer"); c.back(11, 1, 2, N, "crate_stack"); c.back(12, 1, 4, E, "hardware_shelf[condition=stocked]"); c.back(12, 1, 6, E, "toilet_home"); c.back(12, 1, 7, E, "wood_debris"); c.window(13, 2, 5, E, 1, 1, "window_frosted", "broken")
    # who still stood here
    c.big((1, 9)[i], 1, 11, "kei_truck", (E, W)[i]); c.big((9, 2)[i], 1, 13, "sedan_wreck", W); c.put((7, 8)[i], 1, 12, "traffic_cone"); c.put(15, 1, 8, "oil_drum"); c.put(15, 1, 7, "crate_stack"); c.put(0, 1, 6, "trash_cage[facing=west]")
    c.put(14, 1, 10, "utility_pole_base"); c.fill(14, 2, 10, 14, 5, 10, "utility_pole"); c.put(14, 6, 10, "street_lamp_head[facing=south]")
    return (4, 1, 6)


def bus_stop(c, i):
    yard(c, 0, 0, 15, 15, grass=.45, dirt=.14); road(c, 9, 13)
    # the shelter: tin on posts, boards behind, a bench along them
    c.fill(2, 0, 5, 8, 0, 8, "weathered_concrete"); c.fill(2, 1, 5, 8, 3, 5, "town_wood_siding"); c.fill(2, 1, 6, 2, 3, 6, "town_wood_siding"); c.fill(8, 1, 6, 8, 3, 6, "town_wood_siding"); c.put(5, 2, 5, None)
    c.fill(1, 4, 4, 9, 4, 8, "roof_tin_red_slab[type=bottom]")
    for x in (2, 8): c.fill(x, 1, 8, x, 3, 8, "timber_post[axis=y]")
    for x in range(3, 7): c.put(x, 1, 6, "bus_shelter_seat[facing=south]")
    c.put(7, 1, 6, "cardboard_boxes[facing=south]"); c.put(9, 1, 8, "bus_stop_sign[facing=south]"); c.put(1, 1, 8, "post_box[facing=south]")
    # a kiosk for tickets and tobacco
    c.fill(11, 0, 3, 14, 0, 7, "weathered_concrete"); c.ring(11, 3, 14, 7, 1, 3, "town_plaster_ochre"); c.fill(11, 4, 2, 14, 4, 8, "roof_tile_grey_slab[type=bottom]"); c.door(11, 1, 5, W, "apartment_door", "left", True)
    c.fill(12, 2, 7, 13, 2, 7, None); c.back(12, 1, 6, S, "cash_register_counter"); c.back(13, 1, 4, N, "tansu"); c.back(13, 1, 6, S, "magazine_rack"); c.put(12, 1, 4, "floor_cushion[facing=south]"); c.big(10, 1, 8, "drink_machine_blue", S)
    # the last one, and the wait for it
    c.big(3, 1, 10, "bus_wreck", (E, W)[i]); c.put(13, 1, 10, "traffic_cone"); c.put(12, 1, 12, "crate_stack"); c.big(0, 1, 3, "bicycle", S); c.put(9, 1, 5, "trash_bags[facing=west]"); c.put(4, 1, 7, "leaf_litter[facing=south]")
    tree(c, 5, 2, 6, 2, "town_leaves_withered" if i else "town_leaves", .1); c.put(13, 1, 14, "road_sign[kind=speed,facing=south]")
    return None


def places():
    for n, (make, i, turn) in enumerate(((diner, 0, False), (bus_stop, 0, False), (diner, 1, True), (bus_stop, 1, True))):
        c = Canvas(16, 16, f"wayside {n}")
        mark = make(c, i)
        if turn: c = flip(c)
        p = Place(f"outskirts_wayside_{n + 1}", seed=n, about=("a drivers' diner", "a bus stop, a kiosk and the last bus")[make is bus_stop], fronts=False)
        p.paste(c, 0, 0, 0); p.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
        if make is diner: holes(p, 0, 0, 15, 15, 5, 12, n=2, size=4); p.trades = [Tenant(("ramen", "cafe")[i], 0, 15)]
        if mark: p.marker(15 - mark[0] if turn else mark[0], *mark[1:], chance=.15)
        litter(p, 0, 0, 15, 14, much=.05); green(p, 0, 0, 15, 14, much=.55)
        yield p
