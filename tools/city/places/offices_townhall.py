"""The town hall on four lots: four storeys of concrete fins and bands under one flat eave, a porch for cars, a clock on the house over the
stairs, and a square before it.

It was the last office that was open. On the one square stand the tents and tables of the aid post, on the other the cars of those who came
to ask; the second hall was shelled later and has lost its east wing."""
from kits import offices as O
from lib import blocks as B
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 1.6}

LOOKS = [
    dict(wall="quay_concrete", fin="weathered_concrete", square="aid", rooms={1: ("islands", "meeting", "servers", "archive"), 2: ("booths", "archive", "head", "toilets"), 3: ("assembly", None, "canteen", "pantry")}),
    dict(wall="weathered_concrete", fin="town_tile_brown", square="cars", ruin=True, rooms={1: ("booths", "islands", "archive", "toilets"), 2: ("islands", "stripped", "store", "head"), 3: ("canteen", "assembly", "pantry", "archive")}),
]
X0, X1, Z0, Z1, STOREYS = 1, 30, 3, 18, 4


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_townhall_{i + 1}", (2, 2), seed=i, about="the town hall and its square", fronts=False)
        r, wall = p.rng, look["wall"]
        n = STOREYS
        O.shell(p, X0, Z0, X1, Z1, n, wall)
        p.fill(0, 0, 0, 31, 0, 2, "road_gravel_shoulder"); p.fill(0, 0, 3, 0, 0, 18, "road_gravel_shoulder"); p.fill(31, 0, 3, 31, 0, 18, "road_gravel_shoulder"); p.fill(0, 0, 19, 31, 0, 30, "sidewalk_paver")
        skin(p, look)
        # stairs in the middle, wide enough for two, and a second flight at the west end
        O.stairwell(p, 14, 7, 0, n, N, E, wide=2); O.stairwell(p, 2, 7, 0, n - 1, N, E)
        for k in range(n):
            y = 6 * k + 1
            for x in (4, 13, 18): p.fill(x, y, 4, x, y + 3, 7, wall)
            O.inner(p, 5, 8, 12, 8, y, "town_plaster_white", gaps=((9, "hospital_swing_door:open"),), dado="hospital_dado_tile" if k % 2 else None)
            O.inner(p, 19, 8, 29, 8, y, "town_plaster_white", gaps=((21, "hospital_swing_door:open" if k % 2 else "open"), (27, "open")), dado="hospital_dado_tile" if k % 2 else None)
            if k == 0: continue
            O.inner(p, 2, 11, 29, 11, y, "town_plaster_white", gaps=((5, O.DOOR + ":open"), (14, "wide"), (17, "open"), (24, O.DOOR + (":open" if k != 2 else ""))), dado="hospital_dado_tile" if k % 2 else None)
            a, b, c_, d = look["rooms"][k]
            if b is None or a is None or "assembly" in (a, b):
                x0, x1 = (2, 19) if a == "assembly" else (12, 29)
                p.clear(11, y, 12, 11, y + 3, 17); O.lay(p, O.assembly, x0, 12, x1, 17, y, N)
                O.inner(p, x1 + 1 if a == "assembly" else x0 - 1, 12, x1 + 1 if a == "assembly" else x0 - 1, 17, y, "town_plaster_white")
                if a != "assembly" and a: O.lay(p, getattr(O, a), 2, 12, 10, 17, y, N)
                if a == "assembly": O.lay(p, O.stripped, 21, 12, 29, 17, y, N)
            else:
                O.inner(p, 11, 12, 11, 17, y, "town_plaster_white"); O.inner(p, 20, 12, 20, 17, y, "town_plaster_white", gaps=((14, "open"),))
                O.lay(p, getattr(O, a), 2, 12, 10, 17, y, N); O.lay(p, getattr(O, b), 21, 12, 29, 17, y, N)
                hall(p, y, k)
            O.lay(p, getattr(O, c_), 5, 4, 12, 7, y, S); O.lay(p, getattr(O, d), 19, 4, 29, 7, y, S)
            for x in (6, 11, 20, 25): p.put(x, y + 3, 9, f"{O.LAMP}[state={'broken' if x == 11 and k == 1 else 'off'}]")
            for x, z in ((3, 10), (12, 9), (19, 10), (23, 9), (28, 10)):
                if r.random() < .8: p.put(x, y, z, f"{r.choice(('scattered_papers', 'roof_debris', 'leaf_litter'))}[facing={r.choice((N, E, S, W))}]")
            p.back(8, y, 10, S, "waiting_bench"); p.back(22, y, 10, S, "waiting_bench"); p.back(29, y, 10, E, "planter"); p.back(28, y + 1, 9, N, "fire_extinguisher") if (28, y + 1, 8) in p.cells else None
        O.mend(p)
        ground(p, look, i)
        O.unblock(p)
        top(p, look)
        (aid if look["square"] == "aid" else cars)(p)
        if look.get("ruin"):
            y = 6 * n
            O.ruin(p, 30, y - 2, 17, 10.5, rag=.5, bars=.5); O.ruin(p, 24, y + 1, 19, 6.5, rag=.5, bars=.4)
            p.rubble(22, 12, 29, 17, y=1, much=.35, big=.15); p.rubble(19, 19, 31, 24, much=.55, big=.45); p.rubble(31, 8, 31, 18, much=.8, big=.6); p.big(25, 1, 20, "broken_slab", S); p.big(28, 1, 23, "broken_slab", E)
        p.marker(16, 13, 13, chance=.25)
        O.trim(p, 22)
        yield p


def skin(p, look):
    """Bands between fins, a deep eave, and the back with its rows of plain windows."""
    r, wall, fin = p.rng, look["wall"], look["fin"]
    for k in range(1, STOREYS):
        y = 6 * k + 1
        kind = O.GOOD if k < 3 else O.BAD
        for x in range(2, 30, 4): O.panes(p, x, y + 1, Z1, S, 3 if x < 29 else 1, 3, O.fates(r, 3, kind, 3), "window_ribbon")
        O.panes(p, X0, y + 1, 12, W, 5, 3, O.fates(r, 5, kind, 3), "window_ribbon"); O.panes(p, X1, y + 1, 12, E, 5, 3, O.fates(r, 5, kind, 3), "window_ribbon")
        for x in (6, 10, 20, 25): O.panes(p, x, y + 1, Z0, N, 2, 2, O.fates(r, 2, kind), "window_sliding")
        p.window(15, y + 2, Z0, N, 2, 2, "window_frosted", ["whole", "broken"]); O.panes(p, X1, y + 1, 9, E, 2, 2, O.fates(r, 2, kind), "window_sliding"); p.window(X0, y + 1, 9, W, 2, 2, "window_sliding", "broken")
    for x in [1] + list(range(5, 29, 4)) + [30]: p.fill(x, 7, Z1 + 1, x, 6 * STOREYS, Z1 + 1, fin); p.note("closed", x, 7, Z1 + 1, x, 6 * STOREYS + 3, Z1 + 1)
    y = 6 * STOREYS
    p.fill(0, y, Z0 - 1, 31, y, Z0 - 1, wall); p.fill(0, y, Z1 + 1, 31, y, Z1 + 1, wall); p.fill(0, y, Z0, 0, y, Z1, wall); p.fill(31, y, Z0, 31, y, Z1, wall)
    p.fill(1, 6, Z1 + 1, 30, 6, Z1 + 1, wall); p.note("closed", 1, 7, Z1 + 1, 9, 10, Z1 + 1); p.note("closed", 22, 7, Z1 + 1, 30, 10, Z1 + 1)


def hall(p, y, k):
    """The middle of each floor: a landing with benches before the great window."""
    for x in (13, 14, 17, 18): p.put(x, y, 16, "waiting_bench[facing=south]")
    p.put(12, y, 17, "planter[facing=south]"); p.put(19, y, 17, "planter[facing=south]"); p.back(12, y + 1, 13, W, "military_bulletin_board"); p.back(12, y + 1, 14, W, "military_bulletin_board"); p.back(19, y + 1, 13, E, "mall_wayfinding_sign")
    p.put(15, y, 14, "scattered_papers[facing=east]"); p.put(17, y, 13, "scattered_papers[facing=south]"); p.put(15, y + 3, 14, f"{O.LAMP}[state={'broken' if k == 2 else 'off'}]")
    if k == 1: p.back(12, y, 15, W, "vending_machine[state=broken]"); p.big(12, y, 16, "drink_machine_white", E)
    if k == 2: p.put(14, y, 13, "display_showcase[facing=north]"); p.put(16, y, 13, "display_showcase[facing=north]")


def ground(p, look, i):
    """One goes in under the porch between the fins; counters to the left, the hall of the last days to the right."""
    r, wall = p.rng, look["wall"]
    for x0, x1 in ((2, 4), (6, 8), (10, 12), (19, 21), (23, 25), (27, 29)): O.panes(p, x0, 2, Z1, S, 3, 3, O.fates(r, 3, O.BAD, 3), "window_ribbon")
    p.clear(14, 1, Z1, 17, 4, Z1); p.window(14, 3, Z1, S, 4, 2, "shopfront_glass", ["whole", "broken"]); p.window(14, 1, Z1, S, 4, 2, "shopfront_glass", "broken"); p.clear(15, 1, Z1, 16, 2, Z1); p.doors(15, 1, Z1, S, "shop_door_glass", open=True); p.clear(14, 1, Z1, 14, 2, Z1)
    O.inner(p, 12, 9, 12, 17, 1, "town_plaster_white", gaps=((10, "wide"), (15, "open"))); O.inner(p, 19, 9, 19, 17, 1, "town_plaster_white", gaps=((12, "wide"),))
    # the hall: a desk in the middle, boards, a bust nobody took
    for x in (15, 16): p.put(x, 1, 12, "reception_counter[facing=south]")
    p.put(16, 2, 12, "crt_monitor[facing=north]"); p.put(15, 1, 11, "swivel_chair[facing=east]"); p.back(13, 2, 12, W, "military_bulletin_board"); p.back(13, 2, 13, W, "military_bulletin_board"); p.back(18, 2, 15, E, "mall_wayfinding_sign"); p.put(13, 1, 17, "planter[facing=south]"); p.put(18, 1, 17, "planter[facing=south]"); p.back(18, 1, 16, E, "vending_machine[state=broken]"); p.back(13, 1, 14, W, "waiting_bench")
    for x, z in ((14, 14), (17, 15), (16, 10)): p.put(x, 1, z, "scattered_papers[facing=west]")
    p.put(15, 4, 14, f"{O.LAMP}[state=broken]"); p.put(16, 4, 10, f"{O.LAMP}[state=off]")
    O.lay(p, O.counters, 2, 9, 11, 17, 1, N)
    # east: the ward and store of the aid post, or the tax office
    if look["square"] == "aid":
        for x in (21, 23, 25, 27):
            for z in (13, 16): p.put(x, 1, z, "field_stretcher[facing=north]") if (x + z) % 5 else p.put(x, 1, z, "sleeping_bag[facing=south]")
        for x in (22, 26): p.put(x, 1, 15, "medical_screen[facing=east]"); p.put(x, 1, 16, "medical_screen[facing=east]")
        p.back(29, 1, 10, E, "medicine_cabinet"); p.back(29, 1, 11, E, "first_aid_kit"); p.put(29, 1, 13, "folding_table[facing=west]"); p.put(29, 2, 13, "scattered_papers[facing=west]"); p.put(24, 1, 13, "iv_stand"); p.put(20, 1, 17, "crate_stack"); p.put(21, 1, 17, "water_jerrycan"); p.put(29, 1, 17, "trash_bags[facing=west]")
        for x in (22, 27): p.put(x, 4, 14, f"{O.LAMP}[state=off]")
    else: O.lay(p, O.counters, 20, 9, 29, 17, 1, N)
    O.lay(p, O.archive, 5, 4, 12, 7, 1, S, find=1); O.lay(p, O.lockers if i else O.store, 19, 4, 29, 7, 1, S, find=2)
    # back doors, west and east
    p.door(10, 1, Z0, N, "apartment_door", open=True); p.door(27, 1, Z0, N, "apartment_door", open=True); O.free(p, 10, 4, 10, 6, 1); O.free(p, 27, 4, 27, 6, 1);
    p.clear(X0, 1, 10, X0, 2, 10); p.door(X0, 1, 10, W, "apartment_door")
    # the porch: four columns, its roof a terrace one reaches from the first floor
    for x in (11, 20):
        for z in (22,): p.fill(x, 1, z, x, 5, z, look["fin"])
    p.fill(10, 6, Z1 + 1, 21, 6, 23, wall)
    for x in range(10, 22): p.put(x, 7, 23, "parapet_cap[facing=south]")
    for z in range(Z1 + 2, 23): p.put(10, 7, z, "parapet_cap[facing=west]"); p.put(21, 7, z, "parapet_cap[facing=east]")
    p.clear(15, 7, Z1, 16, 8, Z1); p.doors(15, 7, Z1, S, "shop_door_glass", open=True)
    p.put(12, 7, 21, "sandbag[facing=south,layers=3]"); p.put(13, 7, 21, "sandbag[facing=south,layers=3]"); p.put(18, 7, 21, "sandbag[facing=south,layers=3]"); p.put(19, 7, 21, "searchlight[facing=south,state=off]"); p.put(12, 7, 20, "folding_chair[facing=south]")
    p.back(4, 1, 2, S, "ac_outdoor_unit"); p.back(6, 1, 2, S, "ac_outdoor_unit"); p.back(8, 1, 2, S, "gas_meter"); p.put(22, 1, 1, "trash_cage[facing=north]"); p.put(24, 1, 1, "trash_cage[facing=north]"); p.big(13, 1, 1, "transformer_unit", N); p.put(17, 1, 1, "crate_stack"); p.put(29, 1, 1, "weeds[variant=2]")


def top(p, look):
    wall, y = look["wall"], 6 * STOREYS
    O.parapet(p, 0, Z0 - 1, 31, Z1 + 1, y + 1, wall)
    # the house over the stairs stands higher than it needs to, for the clock
    x0, x1, z0, z1 = 12, 19, 3, 11
    p.fill(x0, y + 1, z0, x1, y + 9, z1, look["fin"]); p.clear(x0 + 1, y + 1, z0 + 1, x1 - 1, y + 4, z1 - 1); p.note("closed", x0 + 1, y + 6, z0 + 1, x1 - 1, y + 8, z1 - 1)
    p.stairs_u(14, y - 5, 7, N, E, "weathered_concrete_stairs", "weathered_concrete", wide=2)
    p.clear(15, y + 1, z1, 16, y + 2, z1); p.doors(15, y + 1, z1, S, "shop_door_glass", open=True)
    p.fill(x0, y + 10, z0, x1, y + 10, z1, "town_roof_felt"); p.fill(14, y + 5, z1, 17, y + 8, z1, "mall_cladding_ivory")
    for h in (7, 8): p.back(15, y + h, z1 + 1, N, "downpipe")
    p.back(16, y + 6, z1 + 1, N, "guard_pipe"); p.note("float", 14, y + 5, z1 + 1, 17, y + 8, z1 + 1)
    p.put(14, y + 11, 6, "comms_antenna"); p.put(17, y + 11, 6, "tv_antenna[facing=south]"); p.put(18, y + 11, 9, "broadcast_speaker[facing=south]")
    for x in (3, 6, 23, 26): p.big(x, y + 1, 6, "rooftop_ac_unit", S)
    p.big(3, y + 1, 11, "rooftop_water_tank", S); p.big(6, y + 1, 11, "rooftop_water_tank", S); p.put(9, y + 1, 9, "roof_vent"); p.put(22, y + 1, 10, "roof_vent"); p.put(27, y + 1, 12, "satellite_dish[facing=south]"); p.put(10, y + 1, 15, "roof_debris[facing=east]")
    for x in (13, 14, 17, 18): p.put(x, y + 1, 18, "sandbag[facing=south,layers=3]")


def edge(p):
    """Beds along the pavement with a wide gap in the middle, a lamp on each side of it."""
    for x in list(range(1, 11)) + list(range(21, 31)):
        p.put(x, 1, 29, "planter[facing=south]") if x % 3 == 1 else p.put(x, 1, 29, "shrub") if x % 3 == 2 else None
    for x in (12, 19): p.fill(x, 1, 29, x, 4, 29, "utility_pole[facing=south]"); p.put(x, 5, 29, "street_lamp_head[facing=north]")


def aid(p):
    """Two tents, tables for the list of names, barriers for the queue, sacks before the door."""
    edge(p)
    for x0, z0, what in ((2, 21, "military_tent"), (24, 20, "desert_tent")):
        x1, z1 = x0 + 5, z0 + 4
        p.fill(x0, 1, z0, x0, 3, z1, what + "_wall"); p.fill(x1, 1, z0, x1, 3, z1, what + "_wall"); p.fill(x0 + 1, 1, z0, x1 - 1, 3, z0, what + "_wall"); p.fill(x0, 4, z0, x1, 4, z1, what + "_roof"); p.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1, what + "_roof")
        p.clear(x0 + 2, 1, z0, x0 + 2, 2, z0)
        p.note("closed", x0, 5, z0, x1, 6, z1)
    p.put(3, 1, 22, "ration_box"); p.put(3, 1, 23, "crate_stack"); p.put(3, 2, 23, "crate_stack"); p.put(3, 1, 24, "supply_pallet"); p.put(5, 1, 23, "folding_table[facing=north]"); p.put(6, 1, 23, "folding_table[facing=north]"); p.put(6, 1, 22, "cardboard_boxes[facing=west]"); p.put(5, 1, 25, "water_jerrycan")
    p.put(25, 1, 21, "field_stretcher[facing=south]"); p.put(27, 1, 21, "field_stretcher[facing=south]"); p.put(28, 1, 23, "transit_case[facing=west]"); p.put(28, 1, 24, "medical_screen[facing=east]")
    for x in (9, 11): p.put(x, 1, 25, "folding_table[facing=south]"); p.put(x, 1, 24, "folding_chair[facing=south]")
    p.put(9, 2, 25, "scattered_papers[facing=south]"); p.put(10, 1, 26, "traffic_barrier[facing=south]")
    for z in (24, 25, 26, 27): p.put(14, 1, z, "retractable_belt_post[facing=south]"); p.put(17, 1, z, "retractable_belt_post[facing=south]")
    for x in (12, 13, 18, 19): p.put(x, 1, 20, "sandbag[facing=south,layers=3]")
    p.put(12, 2, 20, "sandbag[facing=south,layers=2]"); p.put(19, 2, 20, "sandbag[facing=south,layers=2]")
    p.put(21, 1, 27, "jersey_barrier[facing=south]"); p.put(20, 1, 27, "jersey_barrier[facing=south]"); p.put(11, 1, 28, "jersey_barrier[facing=south]"); p.put(16, 1, 28, "caution_a_frame[facing=south]"); p.put(18, 1, 22, "trash_bags[facing=south]"); p.put(22, 1, 23, "field_generator[facing=west,state=broken]"); p.put(21, 1, 21, "floodlight[facing=south,state=off]"); p.back(13, 2, 19, N, "quarantine_notice_board"); p.back(18, 2, 19, N, "quarantine_notice_board"); p.put(8, 1, 28, "body_bag[facing=east]")


def cars(p):
    """The cars of those who came to ask, a bus that was to take them, bicycles."""
    edge(p)
    p.fill(1, 0, 20, 9, 0, 28, "asphalt_road")
    for x in (1, 4, 7): p.fill(x, 0, 20, x, 0, 24, "road_line_white[facing=north]")
    p.big(2, 1, 20, "sedan_wreck", N); p.big(5, 1, 20, "kei_car", S); p.big(8, 1, 21, "kei_van", N); p.big(2, 1, 26, "sedan_wreck", E)
    p.big(12, 1, 25, "bus_wreck", E)
    for x in (10, 11): p.put(x, 1, 21, "traffic_barrier[facing=south]")
    p.big(12, 1, 20, "bicycle", S); p.put(18, 1, 20, "planter[facing=south]"); p.put(13, 1, 20, "planter[facing=south]") if (13, 1, 20) not in p.cells else None
    p.put(16, 1, 23, "caution_a_frame[facing=south]"); p.put(9, 1, 27, "trash_bags[facing=south]"); p.put(22, 1, 25, "street_bench[facing=north]"); p.put(10, 1, 28, "weeds[variant=1]")
