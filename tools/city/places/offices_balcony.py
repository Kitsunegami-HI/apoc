"""Bare concrete, five windows wide, a balcony along every floor with the coolers of twenty tenants on it; some lived here, some had an office.

One can walk the balconies from end to end where the boards between them are broken: a second way along every storey. The stairs are at
the back in the middle, with a passage to both sides."""
from kits import offices as O
from lib import blocks as B, signs
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 4, "shops": 2, "homes": 1}

LOOKS = [
    dict(n=5, wall="weathered_concrete", rail="balcony_panel", paint="town_plaster_ochre", floors=(("flat", "islands"), ("store", "flat"), ("seminar", "stripped"), ("squat", "flat")), sign="ramen"),
    dict(n=4, wall="quay_concrete", paint="town_plaster_white", rail="balcony_railing", floors=(("islands", "head"), ("flat", "flat"), ("stripped", "store")), sign="izakaya", ruin=True),
    dict(n=6, wall="weathered_concrete", paint="town_tile_white", rail="balcony_railing", floors=(("dentist", "flat"), ("flat", "archive"), ("flat", "stripped"), ("islands", "flat"), ("flat", "squat")), sign="ramen"),
]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_balcony_{i + 1}", seed=i, about="flats and offices behind balconies, shops below", fronts=False)
        r, n, wall = p.rng, look["n"], look["wall"]
        O.shell(p, 0, 2, 15, 12, n, wall, floor="pier_timber_planks")
        p.fill(0, 0, 0, 15, 0, 1, "road_gravel_shoulder")
        p.fill(1, 7, 12, 14, 6 * n - 1, 12, look["paint"])
        for x in (0, 15): p.fill(x, 1, 13, x, 6 * n, 14, wall)
        p.fill(8, 7, 13, 8, 6 * n, 14, wall)
        p.fill(0, 6 * n, 13, 15, 6 * n, 14, "town_roof_felt")
        for k in range(1, n):
            y = 6 * k + 1
            p.fill(1, y - 1, 13, 14, y - 1, 14, wall)
            for x in range(1, 15):
                if x != 8 and not (r.random() < .06): p.back(x, y, 14, S, look["rail"])
            for a, b in ((1, 7), (9, 14)):
                # a glass door out to the balcony, windows beside it, the cooler under them
                O.panes(p, a + 2, y + 1, 12, S, b - a - 2, 2, O.fates(r, b - a - 2, O.GOOD, 2), "window_sliding"); O.panes(p, a, y + 2, 12, S, 2, 1, O.fates(r, 2, O.GOOD), "window_ribbon")
                p.clear(a, y, 12, a + 1, y + 1, 12); p.doors(a, y, 12, S, "shop_door_glass", open=r.random() < .6)
                p.back(b - r.randint(0, 1), y, 13, N, "ac_outdoor_unit")
                if r.random() < .5: p.put(b - 2, y, 13, r.choice(("laundry_rack[facing=north]", "cardboard_boxes[facing=south]" if r.random() < .3 else "planter[facing=south]", "planter[facing=south]", "wood_debris[facing=east]")))
            if k % 2: p.clear(8, y, 13, 8, y + 1, 14)          # the board between the tenants is down
            for z in (5, 9): p.window(0, y + 2, z, W, 1, 1, "window_frosted", r.choice(("whole", "broken"))); p.window(15, y + 2, z, E, 1, 1, "window_frosted", r.choice(("whole", "broken")))
            for x in (3, 12): O.panes(p, x, y + 1, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding")
        # the stairwell in the middle of the back, a passage across each storey before the flats
        O.stairwell(p, 7, 6, 0, n, N, E)
        for k in range(n):
            y = 6 * k + 1
            for x in (6, 9): p.fill(x, y, 3, x, y + 3, 6, wall)
            if k == 0: continue
            O.inner(p, 1, 8, 14, 8, y, "town_plaster_white", gaps=((4 - k % 2, "apartment_door:open"), (11 + k % 2, "apartment_door" if k % 2 else "open")))
            O.inner(p, 8, 9, 8, 11, y, "town_plaster_white", gaps=() if k % 3 else ((9, "open"),))
            a, b = look["floors"][k - 1]
            for what, x0, x1 in ((a, 1, 7), (b, 9, 14)):
                if what == "flat": p.fill(x0, y - 1, 10, x1, y - 1, 11, "tatami[facing=south]")
                O.lay(p, getattr(O, what), x0, 9, x1, 11, y, N, find=1); O.free(p, x0, 10, x0 + 1, 11, y)
            O.lay(p, O.pantry if k % 2 else O.toilets, 1, 3, 5, 6, y, S, **({"find": 1} if k % 2 else {})); O.lay(p, O.toilets if k % 2 else O.store, 10, 3, 14, 6, y, S, **({} if k % 2 else {"find": 1}))
            p.put(8, y, 7, f"scattered_papers[facing={r.choice((N, E))}]"); p.put(7, y + 3, 7, f"{O.LAMP}[state={'broken' if k == 1 else 'off'}]")
        O.mend(p)
        ground(p, look, i)
        west, east = zip(*look["floors"])           # of the shops below the eastern one stands empty in the first of them
        p.trades = [signs.Tenant(look["sign"], 0, 7, 1, 6), signs.Tenant("liquor" if i else "to_let", 8, 15, 1, 6), *signs.upstairs(west, 0, 7), *signs.upstairs(east, 8, 15)]
        # roof: everyone's washing, tanks, aerials
        y = 6 * n
        O.parapet(p, 0, 2, 15, 14, y + 1, wall, rail="catwalk_railing" if i % 2 == 0 else None)
        O.roof_house(p, 6, 2, 10, 8, y, wall, (8, 8, S)); p.clear(7, y + 1, 3, 9, y + 3, 7); p.stairs_u(7, y - 5, 6, N, E, "weathered_concrete_stairs", "weathered_concrete")
        for x, z in ((2, 5), (12, 4)): p.big(x, y + 1, z, "rooftop_water_tank", S)
        for x in (3, 5, 11, 13): p.put(x, y + 1, 11, "laundry_rack[facing=north]")
        p.put(2, y + 1, 9, "tv_antenna[facing=south]"); p.put(13, y + 1, 8, "satellite_dish[facing=south]"); p.put(8, y + 5, 5, "tv_antenna[facing=east]"); p.put(4, y + 1, 4, "roof_vent")
        O.flanks(p, 0, 2, 15, 12, n, wall, advert=((E, "mall_cladding_yellow"), None, (W, "mall_cladding_red"))[i])
        if look.get("ruin"):
            O.ruin(p, 15, y - 3, 14, 5.6); p.rubble(10, 9, 14, 11, y=y - 11, much=.4, big=.1); p.rubble(9, 15, 15, 15, much=.7, big=.4)
        p.marker(4, 13, 7, chance=.2)
        O.unblock(p); O.trim(p, 7)
        yield p


def ground(p, look, i):
    """Two shops under the balconies, set back, the way to the flats between them."""
    r, wall = p.rng, look["wall"]
    p.fill(0, 0, 13, 15, 0, 14, "sidewalk_paver")
    for x in (0, 7, 15): p.fill(x, 1, 14, x, 5, 14, wall)
    p.fill(1, 6, 13, 14, 6, 14, wall)
    O.inner(p, 6, 7, 6, 11, 1, wall, gaps=((9, "apartment_door"),)); O.inner(p, 9, 7, 9, 11, 1, wall, gaps=((8, "open"),))
    p.clear(7, 1, 12, 8, 3, 12); p.back(7, 2, 9, W, "mailbox_bank"); p.put(8, 1, 11, "scattered_papers[facing=east]"); p.back(8, 1, 7, E, "electric_meter") if (9, 1, 7) in p.cells else None
    p.clear(1, 1, 12, 5, 3, 12); p.shutter(1, 1, 12, S, 3, 3, down=(3, 2, 3)[i], state=("bent", "half", "closed")[i]); p.window(4, 1, 12, S, 2, 3, "shopfront_glass", ["broken", "whole"]); p.clear(5, 1, 12, 5, 2, 12); p.door(5, 1, 12, S, "shop_door_glass", open=True)
    p.clear(10, 1, 12, 14, 3, 12); p.window(10, 1, 12, S, 5, 3, "shopfront_glass", O.fates(r, 5, (("broken", 4), ("boarded", 3), ("whole", 2)), 2)); p.clear(11, 1, 12, 12, 2, 12); p.doors(11, 1, 12, S, "shop_door_glass", open=True)
    for x in range(1, 7): p.back(x, 4, 13, N, "awning_blue" if i % 2 else "awning_red")
    p.big(2, 5, 13, signs.front(look["sign"]), S)
    if i: p.later(10, 5, 13, signs.front("liquor"))
    # a noodle bar west, a cleared shop east, stores behind them with doors to the lane
    for x in range(1, 5): p.put(x, 1, 8, "izakaya_counter[facing=south]"); p.put(x, 1, 9, "bar_stool") if x != 3 else None
    p.back(1, 1, 5, W, "kitchen_sink"); p.back(1, 1, 6, W, "kitchen_stove"); p.big(1, 1, 3, "home_fridge", S); p.put(4, 1, 4, "crate_stack"); p.put(3, 4, 9, B.facing(signs.lantern(look["sign"]), S))
    p.door(3, 1, 2, N, "apartment_door", open=True)
    O.lay(p, O.stripped if i == 0 else O.shelves, 10, 7, 14, 11, 1, S, **({} if i == 0 else {"find": 1})); O.free(p, 11, 10, 12, 11, 1); p.back(14, 1, 11, E, "cash_register_counter"); O.lay(p, O.lockers, 10, 3, 14, 6, 1, S, find=1)
    p.back(12, 1, 1, S, "ac_outdoor_unit"); p.back(5, 1, 1, S, "gas_meter"); p.put(6, 1, 1, "trash_cage[facing=north]"); p.back(1, 1, 1, S, "ac_outdoor_unit")
    p.big(8, 1, 14, "bicycle", S); p.put(10, 1, 14, f"standing_board[facing=south,text={2 if i else 1}]") if i != 1 else None
