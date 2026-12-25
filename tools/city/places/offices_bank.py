"""A branch of the bank. The old one is of dressed stone with tall windows between pilasters, the newer one of brown tile; both have a hall two
storeys high with a counter across it, a gallery round its back, the strong room behind, and offices over all of it.

The machines in the corner were opened long ago. The strong room stands open: what is in it is seen from the hall."""
from kits import offices as O
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 2, "shops": 1.5}

LOOKS = [
    dict(wall="clinical_tile", trim="quay_concrete", tall="window_ribbon", old=True, top="islands"),
    dict(wall="town_tile_brown", trim="weathered_concrete", tall="shopfront_glass", old=False, top="canteen", ruin=True),
    dict(wall="town_plaster_grey", trim="weathered_concrete", tall="window_ribbon", old=True, top="stripped"),
]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_bank_{i + 1}", seed=i, about="a bank: a hall with a gallery, a strong room, offices above", fronts=False)
        r, wall, trim = p.rng, look["wall"], look["trim"]
        O.shell(p, 0, 2, 15, 14, 3, wall)
        p.fill(0, 0, 0, 15, 0, 1, "road_gravel_shoulder")
        if "plaster" in wall: p.wear(0, 2, 2, 15, 18, 14, wall, wall + "_worn", spots=20, size=6)
        p.ring(0, 2, 15, 14, 1, 1, trim)
        # the hall goes up through two storeys
        p.clear(1, 5, 8, 14, 10, 13); p.clear(1, 1, 8, 14, 4, 13)
        front(p, look, i)
        inside(p, look, i)
        # the third storey: offices to the street, the head's room and the washrooms behind
        y = 13
        O.inner(p, 1, 8, 14, 8, y, "town_plaster_white", gaps=((3, O.DOOR + ":open"), (8, "open"), (12, O.DOOR + ":open")), dado="bunker_dado_concrete"); O.inner(p, 3, 3, 3, 7, y, wall, gaps=((7, "open"),)); O.inner(p, 9, 3, 9, 7, y)
        O.lay(p, getattr(O, look["top"]), 1, 9, 14, 13, y, N); O.lay(p, O.head, 10, 3, 14, 7, y, S, find=1); O.lay(p, O.toilets, 4, 3, 8, 7, y, S)
        O.stairwell(p, 1, 6, 0, 3, N, E)
        O.unblock(p)
        # roof
        O.parapet(p, 0, 2, 15, 14, 19, trim if look["old"] else wall)
        O.roof_house(p, 0, 2, 4, 8, 18, wall, (4, 7, E)); p.clear(1, 19, 3, 3, 21, 7); p.stairs_u(1, 13, 6, N, E, "weathered_concrete_stairs", "weathered_concrete")
        p.big(8, 19, 4, "rooftop_ac_unit", S); p.big(11, 19, 4, "rooftop_ac_unit", S); p.put(6, 19, 10, "roof_vent"); p.put(12, 19, 10, "satellite_dish[facing=south]"); p.put(2, 23, 4, "tv_antenna[facing=south]")
        O.flanks(p, 0, 2, 15, 14, 3, wall)
        if look.get("ruin"):
            O.ruin(p, 15, 17, 14, 6); p.rubble(9, 9, 14, 13, y=1, much=.3, big=.12); p.rubble(9, 15, 15, 15, much=.7, big=.4)
        p.big(6 if look["old"] else 8, 12 if look["old"] else 5, 15, "name_board[of=bank]", S)
        p.marker(8, 1, 7, chance=.25)
        O.trim(p, 7)
        yield p


def front(p, look, i):
    r, wall, trim = p.rng, look["wall"], look["trim"]
    if look["old"]:
        for x in (1, 5, 10, 14):
            for y in range(1, 11): p.back(x, y, 15, N, "concrete_pilaster")
        p.fill(0, 11, 14, 15, 11, 14, trim); p.fill(0, 18, 14, 15, 18, 14, trim)
        for x in range(16): p.back(x, 11, 15, N, "cornice"); p.back(x, 18, 15, N, "cornice")
        for x in (2, 11): O.panes(p, x, 3, 14, S, 3, 7, O.fates(r, 3, O.BAD, 2), look["tall"])
        O.panes(p, 6, 5, 14, S, 4, 5, O.fates(r, 4, O.GOOD, 2), look["tall"]); p.clear(7, 1, 14, 8, 4, 14); p.doors(7, 1, 14, S, "shop_door_glass", open=True); p.window(7, 3, 14, S, 2, 2, "shopfront_glass", ["broken", "whole"])
        for x in range(6, 10): p.put(x, 4, 15, "concrete_canopy[facing=south]")
        for x in (2, 6, 11): O.panes(p, x, 14, 14, S, 3 if x != 6 else 4, 2, O.fates(r, 4, O.GOOD, 2), "window_sliding")
    else:
        O.panes(p, 5, 1, 14, S, 10, 3, O.fates(r, 10, O.BAD, 3), look["tall"]); O.panes(p, 5, 6, 14, S, 10, 4, O.fates(r, 10, O.BAD, 3), look["tall"]); O.panes(p, 1, 14, 14, S, 14, 3, O.fates(r, 14, O.GOOD, 3), "window_ribbon")
        p.fill(1, 4, 14, 14, 5, 14, "mall_cladding_green"); p.clear(8, 1, 14, 9, 2, 14); p.doors(8, 1, 14, S, "shop_door_glass", open=True)
        for x in range(5, 15): p.put(x, 4, 15, "concrete_canopy[facing=south]")
    # the machines have a door of their own at the corner
    p.clear(2, 1, 14, 3, 2, 14)
    if look["old"]: p.clear(2, 3, 14, 4, 3, 14); p.fill(2, 3, 14, 4, 3, 14, trim)
    p.doors(2, 1, 14, S, "shop_door_glass", open=True); p.fill(4, 1, 14, 4, 2, 14, wall) if look["old"] else None
    # flanks and back
    for y in (8, 14):
        O.panes(p, 0, y, 10, W, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding"); O.panes(p, 15, y, 10, E, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding"); O.panes(p, 11, y, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding"); p.window(5, y + 1, 2, N, 2, 1, "window_frosted", ["whole", "broken"])
    p.back(12, 1, 1, S, "ac_outdoor_unit"); p.back(13, 1, 1, S, "ac_outdoor_unit"); p.back(3, 1, 1, S, "electric_meter"); p.put(9, 1, 1, "trash_cage[facing=north]")
    p.put(5, 1, 15, "planter[facing=south]"); p.put(10, 1, 15, "planter[facing=south]"); p.put(14, 1, 15, "traffic_barrier[facing=south]"); p.back(1 if not look["old"] else 4, 3 if look["old"] else 2, 15, N, "security_camera[state=broken]")


def inside(p, look, i):
    r, wall = p.rng, look["wall"]
    # the corner of the machines, behind glass
    p.fill(5, 1, 11, 5, 3, 13, "mall_storefront_glass"); p.fill(1, 1, 10, 5, 3, 10, "town_plaster_white"); p.clear(5, 1, 12, 5, 3, 12)
    for x in (1, 3, 4): p.back(x, 1, 11, N, f"atm_kiosk[state={'broken' if x != 3 else 'off'}]")
    p.back(2, 1, 11, N, "atm_kiosk[state=broken]"); p.put(3, 1, 12, "scattered_papers[facing=west]"); p.fill(1, 4, 10, 5, 4, 13, O.CEILING); p.note("closed", 1, 5, 10, 5, 6, 13)
    # the counter from wall to wall, two ways through it
    for x in range(6, 15):
        if x in (6, 12): continue
        p.put(x, 1, 9, "reception_counter[facing=south]")
        if r.random() < .55: p.put(x, 2, 9, "mall_storefront_glass")
        elif r.random() < .4: p.put(x, 2, 9, "crt_monitor[facing=north]")
    for x in (7, 10, 13): p.put(x, 1, 8, f"swivel_chair[facing={r.choice((S, E, W))}]")
    for x, z in ((8, 12), (9, 12), (11, 12), (12, 12)): p.put(x, 1, z, "waiting_bench[facing=north]")
    for x in (7, 9, 11): p.put(x, 1, 10, "retractable_belt_post[facing=east]") if r.random() < .8 else None
    p.put(14, 1, 13, "planter[facing=west]"); p.put(13, 1, 11, "folding_table[facing=west]"); p.put(6, 1, 13, "mall_trash_bin")
    for x, z in ((7, 13), (10, 11), (12, 10), (8, 11), (13, 8)): p.put(x, 1, z, f"{r.choice(('scattered_papers', 'scattered_papers', 'broken_glass_debris'))}[facing={r.choice((N, E, S, W))}]")
    # behind: stairs west, the strong room east with its door open, desks and files between
    O.inner(p, 3, 3, 3, 7, 1, wall, gaps=((7, "open"),))
    p.fill(9, 1, 3, 14, 4, 7, "weathered_concrete"); p.clear(10, 1, 3, 14, 3, 6); p.clear(11, 1, 7, 11, 2, 7); p.door(11, 1, 7, S, "vault_steel_door", open=True)
    p.back(14, 1, 3, E, "commercial_safe"); p.back(14, 1, 5, E, "commercial_safe"); p.back(12, 1, 3, N, "steel_bookshelf[condition=empty]"); p.back(12, 2, 3, N, "steel_bookshelf[condition=empty]"); p.back(13, 1, 3, N, "transit_case")
    p.put(10, 1, 4, "folding_table[facing=east]"); p.put(12, 1, 5, "scattered_papers[facing=north]"); p.put(12, 3, 5, f"{O.LAMP}[state=broken]")
    O.lay(p, O.archive if i % 2 else O.lockers, 4, 3, 8, 6, 1, S, find=1); p.door(6, 1, 2, N, "apartment_door", open=True); O.free(p, 6, 3, 6, 4, 1)
    # the gallery: over the rooms behind, open to the hall
    p.fill(1, 6, 3, 14, 6, 7, O.FLOOR); p.fill(1, 5, 3, 14, 5, 7, O.CEILING); p.fill(4, 6, 8, 14, 6, 8, "weathered_concrete"); p.fill(1, 6, 8, 3, 6, 8, "weathered_concrete")
    for x in range(1, 15): p.back(x, 7, 8, S, "mall_glass_railing" if not look["old"] else "balcony_railing") if x not in (9, 10) else None
    O.inner(p, 3, 3, 3, 7, 7, wall, gaps=((7, "open"),)); O.inner(p, 4, 6, 14, 6, 7, "town_plaster_white", gaps=((5, "open"), (11, "apartment_door:open"))); O.inner(p, 9, 3, 9, 5, 7)
    O.lay(p, O.archive, 4, 3, 8, 5, 7, S, find=1); O.lay(p, O.meeting, 10, 3, 14, 5, 7, S, find=1)
    p.put(13, 7, 7, "waiting_bench[facing=south]"); p.put(7, 7, 7, "paper_box_stack[facing=south]"); p.back(4, 9, 7, N, "bunker_wall_clock[state=off]")
