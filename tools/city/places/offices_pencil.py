"""Two buildings that had no room to be wide: a brown one of nine blocks and a pale one of seven, every floor let to someone else, signs up the
front. The first is offices with a shop below, the second a tower of bars, a dentist, a cram school, whoever could pay for one room."""
from kits import offices as O
from lib import signs
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"centre": 6, "shops": 5}

LOOKS = [
    dict(broad=5, slim=6, wall="town_tile_brown", thin="town_tile_white", first="broad", floors=("islands", "archive", "meeting", "flat"), rooms=("dentist", "seminar", "snack", "store", "stripped"),
         shop="books", awning="green"),
    dict(broad=4, slim=5, wall="town_plaster_ochre", thin="town_plaster_grey", first="slim", floors=("booths", "store", "islands"), rooms=("snack", "snack", "flat", "stripped"),
         shop="shelves", awning="red", ruin="broad"),
    dict(broad=5, slim=4, wall="town_tile_white", thin="town_tile_brown", first="slim", floors=("seminar", "islands", "stripped", "squat"), rooms=("dentist", "flat", "stripped"),
         shop="cafe", awning="blue"),
    dict(broad=3, slim=6, wall="town_plaster_white", thin="weathered_concrete", first="broad", floors=("islands", "meeting"), rooms=("seminar", "snack", "booths", "store", "squat"),
         shop="shelves", awning="green", ruin="slim"),
]


def broad(look, i):
    """Nine wide: pairs of windows between pilasters, a cornice, a shop with an awning."""
    n = look["broad"]
    c = Canvas(9, 16, f"broad {i}")
    r, wall = c.rng, look["wall"]
    c.fill(0, 0, 0, 8, 0, 15, "sidewalk_paver"); c.fill(0, 0, 0, 8, 0, 1, "road_gravel_shoulder")
    O.shell(c, 0, 2, 8, 14, n, wall, floor=(O.FLOOR, "pier_timber_planks")[i % 2])
    if "plaster" in wall: c.wear(0, 1, 2, 8, 6 * n + 1, 14, wall, wall + "_worn", spots=12, size=6)
    # shop and way in
    c.clear(3, 1, 14, 7, 3, 14); c.window(3, 1, 14, S, 5, 3, "shopfront_glass", O.fates(r, 5, (("broken", 4), ("boarded", 2), ("whole", 2)), 2))
    c.clear(4, 1, 14, 5, 2, 14); c.doors(4, 1, 14, S, "shop_door_glass", open=i % 2 == 0)
    if i == 3: c.shutter(6, 1, 14, S, 2, 3, down=3, state="bent")
    c.door(1, 1, 14, S, "shop_door_glass", open=True); c.window(1, 3, 14, S, 1, 1, "window_frosted", "broken")
    for x in range(3, 9): c.back(x, 4, 15, N, f"awning_{look['awning']}")
    trade = {"books": "books", "shelves": "liquor" if i == 1 else "conbini", "cafe": "cafe"}[look["shop"]]
    c.big(4, 5, 15, signs.front(trade), S); c.trades = [signs.Tenant(trade, 0, 8, 1, 6), *signs.upstairs(look["floors"], 0, 8)]
    # upper storeys
    for k in range(1, n):
        y = 6 * k + 1
        for x, wide in ((1, 2), (4, 2), (7, 1)): O.panes(c, x, y + 1, 14, S, wide, 3 if i % 2 == 0 else 2, O.fates(r, wide, O.GOOD if wide == 2 else O.BAD, 2), "window_sliding")
        for x in (0, 3, 6): c.back(x, y - 1, 15, N, "concrete_pilaster"); [c.back(x, y + j, 15, N, "concrete_pilaster") for j in range(5)]
        if r.random() < .7 and k < n - 1: c.back(r.choice((1, 4, 7)), y, 15, N, "window_box_ac")
        for z in (5, 10): c.window(0, y + 2, z, W, 1, 1, "window_frosted", r.choice(("whole", "broken"))); c.window(8, y + 2, z, E, 1, 1, "window_frosted", "whole")
        O.panes(c, 5, y + 1, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding")
    for x in range(9): c.back(x, 6 * n, 15, N, "cornice")
    # inside: stairs behind the hall, a small room beside them, the large one to the street
    O.stairwell(c, 1, 6, 0, n, N, E)
    for k in range(n):
        y = 6 * k + 1
        O.inner(c, 3, 3, 3, 7, y, "town_plaster_white", gaps=((7, "open"),))
        if k == 0: O.inner(c, 2, 8, 2, 13, y, "town_plaster_white"); O.inner(c, 3, 8, 7, 8, y, "town_plaster_white", gaps=((5, "open"),)); continue
        O.inner(c, 1, 8, 7, 8, y, "town_plaster_white", gaps=((1 + k % 2, O.DOOR + ":open"), (6, "open" if k % 2 else "hole")), dado="bunker_dado_concrete" if k % 2 else None)
        what = look["floors"][k - 1]
        if what == "flat": c.fill(1, y - 1, 10, 7, y - 1, 13, "tatami[facing=south]")
        O.lay(c, getattr(O, what), 1, 9, 7, 13, y, N, on=1 if k == 1 else 0)
        O.lay(c, (O.pantry, O.toilets, O.lockers)[k % 3], 4, 3, 7, 7, y, S, **({} if k % 3 == 1 else {"find": 1}))
    O.lay(c, getattr(O, look["shop"]), 3, 9, 7, 13, 1, S, find=1); c.back(7, 1, 12, E, "cash_register_counter")
    O.lay(c, O.store, 4, 3, 7, 7, 1, S, find=1); c.door(5, 1, 2, N, "apartment_door", open=True); c.clear(5, 1, 3, 5, 2, 4)
    c.back(2, 2, 15, N, "mailbox_bank"); c.put(1, 1, 9, "scattered_papers[facing=north]")
    # roof
    y = 6 * n
    O.parapet(c, 0, 2, 8, 14, y + 1, wall)
    O.roof_house(c, 0, 2, 4, 8, y, wall, (4, 7, E)); c.clear(1, y + 1, 3, 3, y + 3, 7); c.stairs_u(1, y - 5, 6, N, E, "weathered_concrete_stairs", "weathered_concrete")
    c.big(5, y + 1, 4, "rooftop_ac_unit", S); c.put(6, y + 1, 9, "roof_vent"); c.put(1, y + 5, 4, "tv_antenna[facing=south]"); c.put(2, y + 1, 12, "laundry_rack[facing=north]")
    c.back(1, 1, 1, S, "ac_outdoor_unit"); c.back(2, 1, 1, S, "gas_meter"); c.put(7, 1, 1, "trash_bags[facing=north]")
    O.mend(c); O.unblock(c)
    O.flanks(c, 0, 2, 8, 14, n, wall, (W if look["first"] == "broad" else E, N), band=(None, "weathered_concrete", None, "quay_concrete")[i], advert=((W, "mall_cladding_blue") if i == 0 else None))
    return c


def slim(look, i):
    """Seven wide, a strip of window to each floor, blade signs one over the other, pipes and units on the wall."""
    n = look["slim"]
    c = Canvas(7, 16, f"slim {i}")
    r, wall = c.rng, look["thin"]
    c.fill(0, 0, 0, 6, 0, 15, "sidewalk_paver"); c.fill(0, 0, 0, 6, 0, 1, "road_gravel_shoulder")
    O.shell(c, 0, 2, 6, 13, n, wall, floor=("pier_timber_planks", O.FLOOR)[i % 2])
    c.fill(0, 0, 14, 6, 0, 14, "sidewalk_paver")
    if "plaster" in wall: c.wear(0, 1, 2, 6, 6 * n + 1, 13, wall, wall + "_worn", spots=12, size=6)
    c.door(1, 1, 13, S, "shop_door_glass", open=True); c.window(1, 3, 13, S, 1, 1, "window_frosted", "whole")
    c.clear(3, 1, 13, 5, 3, 13); c.shutter(3, 1, 13, S, 3, 3, down=(3, 2)[i % 2], state=("closed", "half")[i % 2])
    if i % 2 == 0: c.door(3, 1, 13, S, "apartment_door"); c.put(3, 3, 13, wall)
    for x in range(7): c.put(x, 4, 14, "concrete_canopy[facing=south]")
    # who has the room of a storey, on a blade beside it; a second bar has another name than the first
    bar, seen = "snack" in look["rooms"], set()
    c.trades = [signs.Tenant("snack", 0, 6, 1, 6)] if bar else []              # one more behind the shutter below
    for k, room in enumerate(look["rooms"], 1):
        trade = signs.OF_ROOM.get(room)
        if trade == "snack" and trade in seen: trade = "bar"
        seen.add(trade)
        if not trade: continue
        c.trades.append(signs.Tenant(trade, 0, 6, 6 * k + 1, 6 * k + 6))
        if 6 * k + 3 < 6 * min(n, look["broad"]) - 7: c.big(0, 6 * k + (k == 1), 14, signs.blade(trade), S)
    for k in range(1, n):
        y = 6 * k + 1
        name = ("window_ribbon", "window_sliding")[(i + k) % 2]
        O.panes(c, 2, y + 1, 13, S, 3, 3, O.fates(r, 3, O.BAD if k > 2 else O.GOOD, 2), name)
        if k == n - 1: pass
        elif (i + k) % 3 != 1: c.back(3 if k % 2 else 2, y, 14, N, "window_box_ac")
        else:
            for x in (2, 3, 4): c.back(x, y + 1, 14, N, "balcony_railing")
        for z in (7, 11): c.window(6, y + 2, z, E, 1, 1, "window_frosted", "whole"); c.window(0, y + 2, z, W, 1, 1, "window_frosted", r.choice(("whole", "broken")))
        c.window(4, y + 2, 2, N, 1, 1, "window_frosted", "broken")
    O.pipe(c, 6, 14, 1, 6 * n, N)
    # inside: stairs at the back, one room to a floor
    O.stairwell(c, 1, 6, 0, n, N, E)
    for k in range(n):
        y = 6 * k + 1
        if k: O.inner(c, 1, 8, 5, 8, y, "town_wood_siding" if k % 2 else "town_plaster_white", gaps=((3, ("open", "apartment_door:open", O.DOOR + ":open")[k % 3]),)); c.fill(3, y, 3, 3, y + 3, 6, wall)
        if k == 0: continue
        what = look["rooms"][k - 1]
        if what == "flat": c.fill(1, y - 1, 9, 5, y - 1, 12, "tatami[facing=south]")
        O.lay(c, getattr(O, what), 1, 9, 5, 12, y, N)
        c.back(5, y, 3, N, "steel_bookshelf[condition=empty]") if k % 2 else c.put(4, y, 3, "crate_stack"); c.put(5, y, 6, "paper_box_stack[facing=west]") if k % 3 == 0 else None
    O.inner(c, 2, 8, 2, 12, 1, wall, gaps=((10, "open"),)); c.fill(3, 1, 3, 3, 4, 6, wall)
    for x in (3, 4): c.put(x, 1, 10, "izakaya_counter[facing=south]"); c.put(x, 1, 11, "bar_stool")
    c.back(5, 1, 9, N, "steel_bookshelf[condition=empty]"); c.back(3, 1, 9, N, "kitchen_sink"); c.back(2, 2, 14, N, "electric_meter"); c.put(5, 1, 12, "cardboard_boxes[facing=west]")
    c.fill(3, 1, 8, 5, 4, 8, wall); c.clear(4, 1, 8, 4, 2, 8); c.door(5, 1, 2, N, "apartment_door")
    # roof: a tank on legs, the stairs' house, a wash line
    y = 6 * n
    O.parapet(c, 0, 2, 6, 13, y + 1, wall, rail="balcony_railing")
    O.roof_house(c, 0, 2, 4, 8, y, wall, (4, 7, E), high=3); c.clear(1, y + 1, 3, 3, y + 2, 7); c.stairs_u(1, y - 5, 6, N, E, "weathered_concrete_stairs", "weathered_concrete")
    c.fill(1, y + 3, 3, 2, y + 3, 6, None); c.fill(1, y + 3, 3, 3, y + 3, 7, "town_roof_felt"); c.big(1, y + 4, 4, "rooftop_water_tank", S)
    c.put(5, y + 1, 10, "satellite_dish[facing=south]"); c.put(2, y + 1, 11, "laundry_rack[facing=north]"); c.back(5, y + 1, 3, N, "ac_outdoor_unit")
    c.back(1, 1, 1, S, "ac_outdoor_unit"); c.back(3, 1, 1, S, "electric_meter")
    O.mend(c); O.unblock(c)
    O.flanks(c, 0, 2, 6, 13, n, wall, (E if look["first"] == "broad" else W, N), band=("weathered_concrete", None, None, None)[i])
    return c


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_pencil_{i + 1}", seed=i, about="two narrow buildings, offices and whatever could pay for a floor", fronts=False)
        a, b = broad(look, i), slim(look, i)
        xa, xb = (0, 9) if look["first"] == "broad" else (7, 0)
        p.paste(a, xa, 0, 0); p.paste(b, xb, 0, 0)
        p.trades = [t._replace(x0=t.x0 + x, x1=t.x1 + x) for c, x in ((a, xa), (b, xb)) for t in c.trades]
        if look.get("ruin") == "broad":
            top = 6 * look["broad"]
            O.ruin(p, xa + (0 if xa == 0 else 8), top - 2, 14, 6.3); p.rubble(xa + 1, 9, xa + 7, 13, y=top - 11, much=.45, big=.15); p.rubble(xa, 15, xa + 8, 15, much=.7, big=.4)
        if look.get("ruin") == "slim":
            top = 6 * look["slim"]
            O.ruin(p, xb + 6, top - 4, 14, 5.7); p.rubble(xb + 1, 11, xb + 5, 12, y=top - 17, much=.4, big=.1); p.rubble(xb, 14, xb + 6, 15, much=.6, big=.4)
        p.marker(xa + 5, 13, 11, chance=.2)
        O.trim(p, 7)
        yield p
