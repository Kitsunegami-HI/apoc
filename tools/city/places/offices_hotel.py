"""A business hotel: three small rooms to the street on every floor, one window each, a corridor behind them, stairs, a lift shaft and the
linen room at the back. Desk and breakfast room below.

Each floor went its own way: one is as the last guests left it, one was lived in with the walls between the rooms broken through, one was
being done up when it all ended and is bare to the doors."""
from kits import offices as O
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 3, "shops": 1}

LOOKS = [
    dict(n=6, wall="town_tile_white", rib="weathered_concrete", awning="blue", floors=("left", "held", "bare", "left", "baths")),
    dict(n=7, wall="town_tile_brown", rib="town_tile_brown", awning="red", floors=("left", "bare", "left", "held", "baths", "left"), ruin=True),
    dict(n=5, wall="town_plaster_ochre", rib="town_plaster_ochre", awning="green", floors=("held", "left", "left", "bare")),
]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_hotel_{i + 1}", seed=i, about="a business hotel, small rooms on a corridor", fronts=False)
        r, n, wall = p.rng, look["n"], look["wall"]
        O.shell(p, 0, 2, 15, 14, n, wall, floor="reinforced_architectural_floor")
        p.fill(0, 0, 0, 15, 0, 1, "road_gravel_shoulder")
        if "plaster" in wall: p.wear(0, 7, 2, 15, 6 * n, 14, wall, wall + "_worn", spots=24, size=6)
        for k in range(1, n):
            y = 6 * k + 1
            if i == 0: p.fill(0, y - 1, 14, 15, y - 1, 14, "weathered_concrete")
            for j, x0 in enumerate((1, 6, 11)):
                O.panes(p, x0 + 1, y + 1, 14, S, 2, 2 if i != 1 else 3, O.fates(r, 2, O.GOOD if k < n - 1 else O.BAD, 2), "window_sliding")
                if k < n - 1 and i != 1 and r.random() < .7: p.back(x0 + r.randint(0, 1) + 1, y, 15, N, "window_box_ac")
            for x in (0, 5, 10, 15):
                for h in range(6 if k < n - 1 else 8): p.back(x, y - 1 + h, 15, N, "concrete_pilaster") if i != 2 else None
            p.window(0, y + 2, 7, W, 1, 1, "window_frosted", r.choice(("whole", "broken"))); O.panes(p, 15, y + 1, 6, E, 2, 2, O.fates(r, 2, O.GOOD, 2), "window_sliding")
            p.window(3, y + 2, 2, N, 1, 1, "window_frosted", "broken"); O.panes(p, 10, y + 1, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding")
        if i != 2:
            for x in (0, 5, 10, 15): p.note("float", x, 6, 15, x, 6 * n + 1, 15)
        O.mend(p)
        # the back: stairs along the wall, the shaft, the linen room
        O.stairwell(p, 2, 4, 0, n, E, N)
        for k in range(n):
            y = 6 * k + 1
            p.fill(1, y, 5, 14, y + 3, 5, wall if i != 1 else "town_plaster_white"); p.fill(6, y, 3, 6, y + 3, 4, wall if i != 1 else "town_plaster_white"); p.clear(1, y, 5, 1, y + 1, 5)
            p.back(2, y + 1, 6, N, "exit_sign[state=broken]") if k % 2 else None
        O.lift(p, 7, 3, 8, 4, n, wall="weathered_concrete", shut=(1,))
        for k in range(1, n):
            y = 6 * k + 1
            storey(p, y, look["floors"][k - 1], k)
        ground(p, look, i)
        O.unblock(p)
        # roof
        y = 6 * n
        O.parapet(p, 0, 2, 15, 14, y + 1, wall, rail=("catwalk_railing", None, None)[i])
        O.roof_house(p, 0, 2, 6, 6, y, wall, (6, 5, E)); p.clear(1, y + 1, 3, 5, y + 3, 5); p.stairs_u(2, y - 5, 4, E, N, "weathered_concrete_stairs", "weathered_concrete")
        p.big(8, y + 1, 4, "rooftop_water_tank", S); p.big(11, y + 1, 4, "rooftop_ac_unit", S); p.big(11, y + 1, 7, "rooftop_ac_unit", S); p.put(3, y + 5, 4, "tv_antenna[facing=south]"); p.put(6, y + 1, 9, "roof_vent"); p.put(9, y + 1, 9, "roof_vent")
        if i != 1: O.billboard(p, 2, 13, y + 1, 12, 4, ("mall_cladding_ivory", "", "town_corrugated_rust")[i], gone=(5, 6, 10) if i == 0 else (3, 8, 9)); p.note("float", 1, y + 1, 11, 14, y + 6, 12)
        p.big(15 if i != 1 else 0, 8, 15, "blade_sign_trade[of=business_hotel]", S)
        O.flanks(p, 0, 2, 15, 14, n, wall, band=("weathered_concrete", None, None)[i], advert=(None, (W, "mall_cladding_ivory"), (E, "mall_cladding_green"))[i])
        if look.get("ruin"):
            O.ruin(p, 15, y - 3, 14, 6.4); p.rubble(11, 9, 14, 13, y=y - 11, much=.5, big=.15); p.rubble(8, 15, 15, 15, much=.7, big=.4)
        p.marker(9, 13, 7, chance=.25)
        O.trim(p, 7)
        yield p


def storey(p, y, how, k):
    r = p.rng
    paper = ("town_plaster_white", "town_plaster_ochre", "mall_cladding_ivory")[k % 3]
    O.inner(p, 1, 8, 14, 8, y, paper, dado="hospital_dado_tile" if k % 3 == 0 else None)
    for x in (5, 10): p.fill(x, y, 9, x, y + 3, 13, paper)
    p.fill(9, y, 3, 9, y + 3, 5, "weathered_concrete")
    for j, x0 in enumerate((1, 6, 11)):
        room(p, x0, y, how, j, k)
        if how == "bare": p.clear(x0 + 3, y, 8, x0 + 3, y + 1, 8)
        else: p.door(x0 + 3, y, 8, N, "apartment_door", "left", open=how == "held" or (j + k) % 3 != 1)
    if how == "held": p.clear(5, y, 11, 5, y + 1, 11); p.clear(10, y, 12, 10, y + 2, 12); p.clear(10, y, 11, 10, y + 1, 11)
    # the linen room, or the bath of the floor, at the end of the corridor
    p.clear(12, y, 5, 12, y + 1, 5)
    if how == "baths":
        for x in (10, 11): p.back(x, y, 3, N, "washing_machine") if x == 10 else p.back(x, y, 3, N, "laundry_rack")
        p.put(14, y, 3, "bathtub_home[facing=south]"); p.fill(13, y, 3, 13, y + 1, 3, "cleanroom_wall_panel")
    else:
        p.back(10, y, 3, N, "steel_bookshelf[condition=empty]"); p.back(10, y + 1, 3, N, "steel_bookshelf[condition=empty]"); p.back(14, y, 3, N, "laundry_rack"); p.back(13, y, 3, N, "steel_wardrobe" if how == "left" and k == 1 else "paper_box_stack"); p.put(10, y, 4, "scattered_papers[facing=south]")
    # the corridor
    for x in (3, 7, 12):
        if r.random() < .8: p.put(x, y + 3, 7, f"{O.LAMP}[state={'broken' if x == 7 and k % 3 == 1 else 'off'}]")
    if how == "bare":
        for z, x in ((7, 5), (6, 14)): p.put(x, y, z, "crate_stack")
        p.put(6, y, 7, "wood_debris[facing=east]"); p.put(10, y, 7, "roof_debris[facing=east]"); p.put(13, y, 7, "roof_debris[facing=south]")
    elif how == "held":
        p.put(13, y, 7, "sandbag[facing=west,layers=3]"); p.put(13, y, 6, "folding_table[facing=west]"); p.put(3, y, 7, "trash_bags[facing=east]")
    else:
        p.put(9, y, 6, "clothing_rack[facing=north]") if k % 2 else p.put(10, y, 6, "mall_trash_bin"); p.put(5, y, 7, "scattered_papers[facing=west]"); p.put(11, y, 7, "scattered_papers[facing=north]")
    if how == "left" and k % 2: p.big(14, y, 6, "drink_machine_blue", W)


def room(p, x, y, how, j, k):
    """Four by five: the bath in its box beside the door, the bed under the window, a desk with a television."""
    r = p.rng
    if how == "bare":
        for _ in range(4):
            a, b = x + r.randint(0, 3), 9 + r.randint(1, 4)
            if (a, y, b) not in p.cells: p.put(a, y, b, f"{r.choice(('roof_debris', 'wood_debris', 'scattered_papers'))}[facing={r.choice((N, E, S, W))}]")
        if j == 1: p.put(x, y, 13, "bunk_bed_frame[facing=south]"); p.put(x, y, 12, "bunk_bed_frame[facing=south]"); p.put(x + 1, y, 13, "crate_stack")
        return
    p.fill(x + 1, y, 9, x + 1, y + 3, 11, "cleanroom_wall_panel"); p.fill(x, y, 11, x, y + 3, 11, "cleanroom_wall_panel"); p.clear(x + 1, y, 10, x + 1, y + 1, 10)
    p.put(x, y, 9, "toilet_home[facing=south]")
    for z in (12, 13): p.put(x + 3, y, z, "bunk_bed_frame[facing=north]") if not (how == "held" and j == 1 and z == 12) else None
    p.back(x, y, 13, W, "office_desk"); p.put(x + 1, y, 13, f"swivel_chair[facing={r.choice((E, N, W))}]") if r.random() < .6 else None
    if r.random() < .6: p.put(x, y + 1, 13, "crt_monitor[facing=east]")
    if j == k % 3: p.put(x + 2, y, 11, "transit_case[facing=north]")
    elif r.random() < .5: p.back(x, y, 12, W, "tv_old")
    if how == "held" and j == 2: p.put(x + 1, y, 13, "sandbag[facing=south,layers=3]"); p.put(x + 2, y, 13, "sandbag[facing=south,layers=2]"); p.put(x, y, 12, "field_stove[facing=east,state=off]")
    if r.random() < .5: p.put(x + 2, y, 11, f"{r.choice(('scattered_papers', 'broken_glass_debris'))}[facing={r.choice((N, E))}]") if (x + 2, y, 11) not in p.cells else None


def ground(p, look, i):
    """The lobby west, the breakfast room east, the desk with the keys behind it before the lift."""
    r, wall = p.rng, look["wall"]
    p.clear(1, 1, 14, 14, 3, 14); p.fill(7, 1, 14, 8, 4, 14, look["rib"]); p.fill(1, 4, 14, 14, 4, 14, "weathered_concrete")
    p.window(1, 1, 14, S, 6, 3, "shopfront_glass", O.fates(r, 6, (("broken", 4), ("whole", 3)), 2)); p.clear(3, 1, 14, 4, 2, 14); p.doors(3, 1, 14, S, "shop_door_glass", open=True)
    O.panes(p, 9, 1, 14, S, 6, 3, O.fates(r, 6, (("broken", 3), ("whole", 2), ("boarded", 2), ("gone", 1)), 2), "shopfront_glass")
    for x in range(1, 7): p.put(x, 4, 15, "concrete_canopy[facing=south]")
    for x in range(9, 15): p.back(x, 4, 15, N, f"awning_{look['awning']}")
    O.inner(p, 8, 6, 8, 13, 1, "town_plaster_white", gaps=((10, "open"),), dado="hospital_dado_tile")
    # the desk, keys, the safe; the bench, a dead palm
    for x in range(1, 5): p.put(x, 1, 8, "reception_counter[facing=south]")
    p.put(2, 2, 8, "crt_monitor[facing=north]"); p.put(3, 1, 7, "swivel_chair[facing=south]"); p.back(4, 2, 6, N, "military_bulletin_board"); p.back(3, 1, 6, N, "commercial_safe")
    p.put(1, 1, 11, "waiting_bench[facing=east]"); p.put(1, 1, 12, "waiting_bench[facing=east]"); p.put(1, 1, 13, "planter[facing=south]"); p.put(3, 1, 11, "food_court_table[facing=north]"); p.back(7, 1, 12, E, "atm_kiosk[state=broken]")
    p.back(7, 2, 8, E, "bunker_wall_clock[state=off]"); p.put(5, 1, 10, "scattered_papers[facing=east]"); p.put(4, 1, 12, "broken_glass_debris[facing=east]"); p.put(6, 1, 9, "transit_case[facing=west]"); p.put(3, 4, 11, f"{O.LAMP}[state=broken]"); p.put(6, 4, 8, f"{O.LAMP}[state=off]")
    # breakfast: tables, the hot plates, the kitchen behind
    for x, z in ((10, 12), (13, 12), (10, 9), (13, 9)):
        p.put(x, 1, z, "food_court_table[facing=north]")
        for dx, f in ((-1, E), (1, W)): p.put(x + dx, 1, z, f"folding_chair[facing={f}]") if r.random() < .8 and x + dx != 9 else None
    for x in (12, 13, 14): p.back(x, 1, 6, N, "canteen_counter")
    p.big(14, 1, 7, "drink_machine_white", W); p.fill(9, 1, 3, 9, 4, 5, "weathered_concrete"); p.clear(11, 1, 5, 11, 2, 5)
    p.back(14, 1, 3, N, "kitchen_stove"); p.back(13, 1, 3, N, "kitchen_sink"); p.big(10, 1, 3, "home_fridge", S); p.door(12, 1, 2, N, "apartment_door", open=True)
    p.back(6, 1, 1, S, "ac_outdoor_unit"); p.back(7, 1, 1, S, "ac_outdoor_unit"); p.put(10, 1, 1, "trash_cage[facing=north]"); p.back(1, 1, 1, S, "electric_meter"); p.put(14, 1, 1, "laundry_rack[facing=west]")
    p.put(8, 1, 15, "planter[facing=south]"); p.big(13, 1, 15, "bicycle", S); p.put(6, 1, 15, "standing_board[facing=south,text=1]")
