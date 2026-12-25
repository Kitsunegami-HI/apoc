"""A post office of two storeys with a red band, and beside it the drive where the vans loaded, under a roof of tin.

Counter hall to the street, the sorting room behind it, the loading door on the drive; lockers, a mat room and an office above."""
from kits import offices as O
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 1.5, "shops": 1.5, "homes": 1}

LOOKS = [dict(wall="town_tile_white", band="town_fascia_red"), dict(wall="town_plaster_white", band="mall_cladding_red", ruin=True), dict(wall="town_plaster_grey", band="town_fascia_red")]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_post_{i + 1}", seed=i, about="a post office and its loading yard", fronts=False)
        r, wall = p.rng, look["wall"]
        O.shell(p, 0, 3, 10, 14, 2, wall)
        if "plaster" in wall: p.wear(0, 1, 3, 10, 12, 14, wall, wall + "_worn", spots=14, size=6)
        p.fill(0, 0, 0, 10, 0, 2, "road_gravel_shoulder"); p.fill(11, 0, 0, 15, 0, 15, "asphalt_road")
        # front: a wide window of the hall, the band, a strip of windows
        O.panes(p, 5, 1, 14, S, 5, 3, O.fates(r, 5, (("broken", 4), ("whole", 2), ("boarded", 2)), 2), "shopfront_glass"); p.doors(2, 1, 14, S, "shop_door_glass", open=True); p.window(2, 3, 14, S, 2, 1, "shopfront_glass", ["whole", "broken"])
        p.fill(0, 5, 14, 10, 5, 14, look["band"]); p.fill(10, 5, 3, 10, 5, 13, look["band"])
        for x in range(1, 10): p.put(x, 4, 15, "concrete_canopy[facing=south]")
        O.panes(p, 1, 8, 14, S, 9, 3, O.fates(r, 9, O.GOOD, 3), "window_ribbon"); O.panes(p, 10, 8, 5, E, 7, 3, O.fates(r, 7, O.GOOD, 3), "window_ribbon")
        for z in (6, 11): p.window(0, 9, z, W, 2, 1, "window_frosted", ["whole", "broken"]); p.window(0, 3, z, W, 1, 1, "window_frosted", "whole")
        O.panes(p, 6, 8, 3, N, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding")
        for y, x in ((1, 0), (1, 10)): O.pipe(p, x, 15, 1, 12, N) if x else None
        p.put(1, 1, 15, "post_box[facing=south]"); p.put(4, 1, 15, "standing_board[facing=south,text=1]") if i != 1 else p.put(4, 1, 15, "traffic_barrier[facing=south]")
        p.later(4, 5, 15, "name_board[of=post]")
        # the hall and its counter
        for x in range(3, 10):
            if x != 8: p.put(x, 1, 10, "reception_counter[facing=south]"); p.put(x, 2, 10, "mall_storefront_glass") if x in (3, 4, 6) else None
        p.put(1, 1, 10, "folding_table[facing=east]"); p.put(9, 1, 13, "waiting_bench[facing=west]"); p.put(9, 1, 12, "waiting_bench[facing=west]"); p.back(1, 1, 12, W, "folding_table"); p.back(5, 1, 13, S, "planter"); p.put(6, 1, 12, "scattered_papers[facing=east]"); p.put(4, 1, 11, "scattered_papers[facing=south]")
        p.put(5, 1, 9, "swivel_chair[facing=east]"); p.put(3, 1, 9, "swivel_chair[facing=south]"); p.put(7, 2, 10, "crt_monitor[facing=north]"); p.put(3, 4, 12, f"{O.LAMP}[state=off]"); p.put(7, 4, 12, f"{O.LAMP}[state=broken]"); p.back(1, 1, 13, W, "atm_kiosk[state=broken]")
        # the sorting room: pigeonholes, a belt, sacks; the loading door
        O.inner(p, 3, 8, 9, 8, 1, "town_plaster_white", gaps=((4, "open"), (8, "open")))
        for x in range(4, 10):
            for y in (1, 2): p.back(x, y, 4, N, f"steel_bookshelf[condition={'stocked' if x == 5 and y == 1 else 'empty'}]")
        for x in range(4, 8): p.put(x, 1, 6, "conveyor_belt[facing=south]")
        p.put(6, 2, 6, "scattered_papers[facing=north]"); p.back(9, 1, 6, E, "cardboard_boxes"); p.put(8, 1, 5, "scattered_papers[facing=west]"); p.put(5, 1, 7, "paper_box_stack[facing=south]")
        p.clear(10, 1, 6, 10, 3, 8); p.shutter(10, 1, 6, E, 3, 3, down=(1, 2, 3)[i], state=("half", "half", "bent")[i]); p.clear(10, 1, 7, 10, 2, 7) if i == 2 else None
        # stairs in the north-west corner, the back door
        O.stairwell(p, 1, 7, 0, 2, N, E); O.inner(p, 3, 4, 3, 7, 1, wall, gaps=()); p.fill(1, 5, 4, 1, 5, 4, None)
        p.door(9, 1, 3, N, "apartment_door"); p.clear(9, 1, 4, 9, 2, 4)
        # above
        y = 7
        O.inner(p, 3, 4, 3, 7, y, wall); O.inner(p, 1, 9, 9, 9, y, "town_plaster_white", gaps=((2, "open"), (7, O.DOOR + ":open")), dado="bunker_dado_concrete"); O.inner(p, 5, 10, 5, 13, y, "town_plaster_white", gaps=((11, "open"),)); O.inner(p, 4, 7, 9, 7, y, "town_plaster_white", gaps=((6, "open"),))
        p.fill(6, 6, 10, 9, 6, 13, "tatami[facing=south]"); O.lay(p, O.flat, 6, 10, 9, 13, y, N, find=1); O.lay(p, O.booths, 1, 10, 4, 13, y, N); O.lay(p, O.lockers, 4, 4, 9, 6, y, S, find=1)
        O.unblock(p)
        # roof
        O.parapet(p, 0, 3, 10, 14, 13, wall); O.roof_house(p, 0, 3, 4, 9, 12, wall, (4, 8, E)); p.clear(1, 13, 4, 3, 15, 8); p.stairs_u(1, 7, 7, N, E, "weathered_concrete_stairs", "weathered_concrete")
        p.big(6, 13, 5, "rooftop_ac_unit", S); p.put(8, 13, 11, "roof_vent"); p.put(2, 17, 5, "tv_antenna[facing=south]")
        # the drive under its tin roof, the van that never left
        for z in (4, 11): p.fill(15, 1, z, 15, 4, z, "utility_pole[facing=west]")
        for z in range(3, 13):
            for x in range(11, 16):
                if not (x > 13 and z in (6, 7)) : p.put(x, 5, z, "roof_tin_red_slab[type=bottom]")
        p.big(12, 1, 7, "kei_van", S if i % 2 else N); p.put(15, 1, 2, "crate_stack"); p.put(14, 1, 2, "paper_box_stack[facing=south]"); p.back(11, 1, 4, W, "trash_cage"); p.big(14, 1, 13, "bicycle", S)
        p.fill(11, 1, 0, 15, 2, 0, "town_block_wall"); p.clear(12, 1, 0, 12, 2, 0); p.put(15, 1, 14, "weeds[variant=2]"); p.back(3, 1, 2, S, "ac_outdoor_unit"); p.back(5, 1, 2, S, "gas_meter")
        O.flanks(p, 0, 3, 10, 14, 2, wall, (W, N))
        if look.get("ruin"):
            O.ruin(p, 10, 12, 14, 5.4); p.rubble(6, 11, 9, 13, y=7, much=.3, big=.1); p.rubble(7, 15, 11, 15, much=.6, big=.4)
        p.marker(6, 1, 5, chance=.2)
        O.trim(p, 7)
        yield p
