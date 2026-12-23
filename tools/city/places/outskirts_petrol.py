"""Petrol stations: a flat roof on two posts over the pumps with one corner down, a glazed shop, a bay for repairs beside it. The small
one belongs on a road out of town as well (see SCATTERED)."""
from kits.outskirts import flip, gate, green, lean, litter, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 1, "shops": 1, "centre": 1, "edge": 4}
SCATTERED = {"outskirts_petrol_2": 4}


def roof(c, x0, z0, x1, z1, y, posts, stripe):
    """The roof over the pumps: a slab with a coloured band, felt on it."""
    c.fill(x0, y, z0, x1, y, z1, "town_roof_felt"); c.ring(x0, z0, x1, z1, y, y, stripe); c.ring(x0, z0, x1, z1, y + 1, y + 1, "town_plaster_white")
    c.fill(x0 + 1, y + 1, z0 + 1, x1 - 1, y + 1, z1 - 1, "town_roof_felt")
    for x, z in posts: c.fill(x, 1, z, x, y - 1, z, "town_tile_white"); c.fill(x, 1, z, x, 1, z, "warning_block")


def island(c, x, z, n):
    """Pumps on a raised strip, a post at each end."""
    c.fill(x, 0, z, x + 2 * n, 0, z, "weathered_concrete")
    for i in range(n): c.big(x + 1 + 2 * i, 1, z, "fuel_pump", S)
    c.put(x, 1, z, "warning_post[facing=south]"); c.put(x + 2 * n, 1, z, "trash_bags[facing=south]" if n > 1 else "oil_drum")


def shop(c, x0, z0, x1, z1, wall, sign=True):
    """Glass from corner to corner, two shelves, a till, a cooler; the way out behind."""
    c.fill(x0, 0, z0, x1, 0, z1, "mall_terrazzo_tile"); c.ring(x0, z0, x1, z1, 1, 5, wall); c.fill(x0, 5, z1, x1, 5, z1, "town_fascia_red")
    c.fill(x0, 6, z0, x1, 6, z1, "town_roof_felt")
    for x in range(x0, x1 + 1): c.put(x, 7, z1, "parapet_cap[facing=south]"); c.put(x, 7, z0, "parapet_cap[facing=north]")
    for x in range(x0 + 1, x1):
        for y in (1, 2, 3): c.put(x, y, z1, f"shopfront_glass[facing=south,condition={c.rng.choice(('whole', 'broken', 'whole', 'boarded'))}]")
    c.fill(x0 + 1, 4, z1, x1 - 1, 4, z1, "town_fascia_red")
    c.fill(x0 + 2, 1, z1, x0 + 3, 3, z1, None); c.doors(x0 + 2, 1, z1, S, "shop_door_glass", True); c.fill(x0 + 2, 3, z1, x0 + 3, 3, z1, wall)
    if sign: c.big(x0 + 3, 5, z1 + 1, "shop_sign_gas", S)
    c.back(x1 - 1, 1, z1 - 2, E, "cash_register_counter"); c.back(x1 - 1, 1, z0 + 1, N, "display_cooler"); c.put(x0 + 3, 1, z0 + 3, "supermarket_shelf[condition=stocked,facing=south]"); c.put(x0 + 4, 1, z0 + 3, "supermarket_shelf[condition=empty,facing=south]")
    c.back(x0 + 1, 1, z0 + 2, W, "magazine_rack"); c.back(x0 + 1, 1, z1 - 1, W, "atm_kiosk"); c.door(x0 + 2, 1, z0, N, "apartment_door", "left")


def forecourt(c, z1=14):
    yard(c, 0, 0, c.w - 1, z1, "weathered_concrete", grass=0, dirt=.02, cracks=.3); c.fill(0, 0, 15, c.w - 1, 0, 15, "sidewalk_paver"); yard(c, 0, 0, c.w - 1, 0)


def large(i):
    c = Canvas(32, 16, f"petrol {i}")
    forecourt(c)
    roof(c, 1, 4, 16, 12, 6, ((5, 8), (12, 8)), ("town_fascia_red", "town_fascia_stripes")[i])
    island(c, 6, 8, 2); c.put(4, 1, 8, "warning_post[facing=south]"); c.put(13, 1, 8, "oil_drum")
    c.big(7, 1, 5, "kei_car" if i == 0 else "kei_van", E); c.big(6, 1, 10, "sedan_wreck", W); c.big(12, 1, 10, "box_truck_wreck", W) if i else c.big(13, 1, 10, "bicycle", S)
    # the corner that came down: a post gone, its slab hanging to the ground
    c.crumble(16, 7, 13, 4.2); c.big(13, 1, 11, "broken_slab", S); c.put(12, 1, 13, "roof_debris[facing=south]"); c.put(16, 1, 11, "roof_debris[facing=west]")
    # the shop, the bay for repairs
    shop(c, 18, 2, 25, 9, "town_tile_white")
    c.fill(26, 0, 2, 31, 0, 9, "weathered_concrete"); c.ring(25, 2, 31, 9, 1, 6, "town_plaster_white"); c.fill(25, 1, 3, 25, 5, 8, "town_tile_white"); gate(c, 26, 1, 9, S, 5, 4, ("half", "bent")[i]); c.fill(25, 5, 9, 31, 5, 9, "town_fascia_red"); c.fill(25, 7, 2, 31, 7, 9, "town_roof_felt")
    for x in range(25, 32): c.put(x, 8, 9, "parapet_cap[facing=south]")
    c.door(25, 1, 5, E, "apartment_door", "left", True); c.big(27, 1, 4, "kei_truck" if i == 0 else "sedan_wreck", S); c.back(30, 1, 3, E, "hardware_shelf[condition=stocked]"); c.back(30, 1, 4, E, "workbench_vise"); c.back(30, 1, 5, E, "industrial_toolbox"); c.back(26, 1, 3, N, "oil_drum"); c.back(30, 1, 7, E, "industrial_shelf[condition=empty]"); c.window(31, 3, 5, E, 2, 1, "window_frosted", ["broken", "whole"])
    for y in range(1, 8): c.back(27, y, 1, S, "caged_ladder")
    c.big(22, 7, 4, "rooftop_ac_unit", S); c.put(28, 8, 4, "tv_antenna[facing=south]")
    # by the street: the price, water and air, cones, a drinks machine
    c.big(2, 1, 13, "price_sign", S); c.back(17, 1, 8, E, "ac_outdoor_unit"); c.big(24, 1, 10, "drink_machine_red", S); c.put(20, 1, 13, "planter[facing=south]"); c.put(21, 1, 13, "planter[facing=south]"); c.put(29, 1, 12, "traffic_cone"); c.put(26, 1, 12, "traffic_cone")
    c.put(30, 1, 11, "oil_drum"); c.put(31, 1, 11, "oil_drum"); c.put(31, 1, 12, "crate_stack"); c.big(28, 1, 13, "phone_booth", S) if i == 0 else None
    for x in range(26, 32): c.put(x, 1, 0, "guard_pipe[facing=north]")
    return c


def small(i):
    c = Canvas(16, 16, f"petrol small {i}")
    forecourt(c)
    shop(c, 0, 1, 7, 6, "town_plaster_white", sign=False); c.big(2, 5, 7, "shop_sign_gas", S)
    roof(c, 2, 8, 13, 13, 6, ((4, 10), (11, 10)), "town_fascia_red"); island(c, 5, 10, 2)
    c.crumble(1, 7, 14, 3); c.put(2, 1, 12, "roof_debris[facing=south]"); c.put(1, 1, 13, "wood_debris[facing=west]")
    c.big(6, 1, 12, "kei_car", E); c.big(14, 1, 13, "price_sign", S)
    # a shed of tin for tyres and oil
    c.ring(9, 1, 14, 5, 1, 4, "town_corrugated_rust"); c.fill(9, 0, 1, 14, 0, 5, "weathered_concrete"); c.clear(10, 1, 5, 12, 3, 5); c.fill(9, 5, 1, 14, 5, 6, "roof_tin_red_slab[type=bottom]"); c.shutter(10, 1, 5, S, 3, 3, 1, "closed")
    c.back(13, 1, 2, E, "hardware_shelf[condition=stocked]"); c.back(13, 1, 3, E, "industrial_toolbox"); c.put(10, 1, 2, "oil_drum"); c.put(11, 1, 2, "oil_drum"); c.put(13, 1, 4, "crate_stack"); c.back(8, 1, 3, W, "ac_outdoor_unit")
    c.big(8, 1, 7, "drink_machine_white", S); c.put(15, 1, 9, "oil_drum"); c.put(15, 1, 8, "crate_stack")
    for y in range(1, 7): c.back(8, y, 1, W, "caged_ladder")
    return c


def places():
    for n, (make, i, turn) in enumerate(((large, 0, False), (small, 0, False), (large, 1, True))):
        c = make(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_petrol_{n + 1}", lots=(c.w // 16, 1), seed=n, about="pumps under a flat roof with a corner down, a glazed shop, a bay for repairs", fronts=False)
        p.paste(c, 0, 0, 0)
        if make is large: p.marker(*((9, 1, 5) if turn else (22, 1, 5)), chance=.15)
        litter(p, 0, 0, p.w - 1, 14, much=.05); green(p, 0, 0, p.w - 1, 14, much=.5)
        yield p
