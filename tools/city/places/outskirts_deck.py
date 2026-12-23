"""A car park of two decks: ramps one walks up, cars nobody fetched, a view over the houses from the top."""
from kits.outskirts import flip, green, lean, litter, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"shops": 2, "centre": 3, "edge": 1}


def deck(i):
    c = Canvas(32, 16, f"deck {i}")
    frame, r = "weathered_concrete", c.rng
    yard(c, 0, 0, 31, 14, "asphalt_road", grass=0, dirt=0, cracks=.4); c.fill(0, 0, 15, 31, 0, 15, "sidewalk_paver")
    for y in (4, 8):
        c.fill(1, y, 1, 30, y, 13, frame); c.fill(1, y, 13, 30, y, 13, "town_fascia_stripes" if y == 4 else frame)
        for x in range(1, 31): c.put(x, y + 1, 13, "guardrail[facing=south]"); c.put(x, y + 1, 1, "guardrail[facing=north]")
        for z in range(2, 13): c.put(1, y + 1, z, "guardrail[facing=west]"); c.put(30, y + 1, z, "guardrail[facing=east]")
    for x in (1, 8, 15, 23, 30):
        for z in (1, 7, 13): c.fill(x, 1, z, x, 7, z, frame)
    # the ways up for cars: from the street end to the first deck, back again to the top
    c.fill(22, 4, 2, 28, 4, 5, None); lean(c, 21, 2, 28, 5, 1, W, frame, thick=True); c.fill(21, 5, 2, 21, 5, 5, None)
    c.fill(11, 8, 8, 17, 8, 11, None); lean(c, 10, 8, 17, 11, 5, W, frame, thick=True)
    for x in range(22, 29): c.put(x, 5, 6, "guardrail[facing=north]")
    for x in range(11, 18): c.put(x, 9, 7, "guardrail[facing=south]"); c.put(x, 9, 12, "guardrail[facing=north]")
    # lines for the cars, and the cars
    for y in (0, 4, 8):
        for x in range(3, 30, 3):
            for z in (10, 11, 12):
                if c.name(x, y, z) in ("weathered_concrete", "asphalt_road") and (x, y + 1, z) not in c.cells and y == 0: c.put(x, y, z, "road_line_white[facing=north]")
    for x, z, n, f in ((4, 9, "kei_car", N), (10, 9, "sedan_wreck", S), (19, 9, "kei_van", N), (25, 9, "sedan_wreck", N), (4, 2, "sedan_wreck", S)): c.big(x, 1, z, n, f)
    for x, z, n, f in ((4, 9, "sedan_wreck", N), (20, 9, "kei_car", S), (26, 9, "kei_truck", N), (10, 2, "sedan_wreck", S), (16, 2, "sedan_wreck", E)): c.big(x, 5, z, n, f)
    for x, z, n, f in ((5, 3, "sedan_wreck", E), (24, 9, "sedan_wreck", S)): c.big(x, 9, z, n, f)
    # the man at the entrance, the machine that took the money, drinks; a corner of the top deck gone
    c.ring(12, 2, 15, 5, 1, 3, "mall_cladding_ivory"); c.clear(14, 1, 5, 14, 2, 5); c.window(12, 2, 3, W, 2, 1, "window_sliding", ["broken", "whole"]); c.window(13, 2, 5, S, 1, 1, "window_sliding", "whole")
    c.back(13, 1, 3, N, "office_desk"); c.back(14, 1, 3, E, "crew_locker"); c.put(13, 1, 4, "swivel_chair[facing=north]"); c.back(9, 1, 2, N, "cable_reel"); c.put(17, 1, 12, "atm_kiosk[facing=south]")
    c.big(16, 1, 2, "drink_machine_blue", S); c.put(23, 1, 12, "barrier_gate[facing=south,open=true]"); c.put(29, 1, 12, "traffic_cone")
    c.put(12, 5, 5, "traffic_cone"); c.put(22, 5, 11, "crate_stack"); c.put(3, 5, 5, "cardboard_boxes[facing=south]"); c.put(28, 9, 3, "crate_stack"); c.put(12, 9, 3, "jersey_barrier[facing=west]"); c.put(12, 9, 4, "jersey_barrier[facing=west]"); c.put(22, 9, 4, "planter[facing=south]")
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = deck(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_deck_{i + 1}", lots=(2, 1), seed=i, about="a car park of two decks with ramps and cars", fronts=False)
        p.paste(c, 0, 0, 0)
        if turn: p.crumble(3, 9, 13, 4.5); p.rubble(0, 9, 6, 14, much=.4, big=.3)
        else: p.crumble(30, 9, 12, 3.6); p.rubble(27, 9, 31, 14, much=.4, big=.3)
        for y in (1, 5, 9): litter(p, 0, 1, 31, 13, y=y, much=.03)
        green(p, 0, 0, 31, 14, much=.5)
        yield p
