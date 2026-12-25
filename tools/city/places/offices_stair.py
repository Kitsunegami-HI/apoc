"""Eleven wide, with a tower of steel stairs in a cage of wire on its flank: the only stairs it has. A yard beside it for a car and the bins.

Inside, the ladder of the fire escape goes from floor to floor through hatches in a corner, for who does not want to be seen from the street."""
from kits import offices as O
from lib import signs
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 3, "shops": 4, "homes": 1}

LOOKS = [
    dict(n=4, wall="town_tile_white", awning="green", sign="liquor", floors=("islands", "seminar", "stripped"), glass="window_sliding"),
    dict(n=5, wall="town_plaster_grey", awning="red", sign="liquor", floors=("booths", "store", "archive", "squat"), glass="window_ribbon", ruin=True),
    dict(n=4, wall="town_plaster_ochre", awning="blue", sign="books", floors=("dentist", "islands", "flat"), glass="window_sliding"),
    dict(n=3, wall="town_corrugated_blue", awning="green", sign="liquor", floors=("islands", "store"), glass="window_sliding"),
]
BACK = {"islands": "pantry", "seminar": "toilets", "stripped": "toilets", "booths": "head", "store": "lockers", "archive": "archive", "squat": "store", "dentist": "lockers", "flat": "pantry"}


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_stair_{i + 1}", seed=i, about="small offices with their stairs outside, in a cage of wire")
        r, n, wall = p.rng, look["n"], look["wall"]
        O.shell(p, 0, 2, 10, 14, n, wall, floor="pier_timber_planks" if i == 2 else O.FLOOR)
        if "plaster" in wall: p.wear(0, 1, 2, 10, 6 * n, 14, wall, wall + "_worn", spots=20, size=6)
        p.fill(0, 0, 0, 10, 0, 1, "road_gravel_shoulder"); p.fill(11, 0, 0, 15, 0, 14, "road_gravel_shoulder"); p.fill(11, 0, 6, 13, 0, 13, "weathered_concrete")
        for k in range(1, n):
            y = 6 * k + 1
            for x, wide in ((1, 3), (5, 2), (8, 2)):
                O.panes(p, x, y + 1, 14, S, wide, 3 if i % 2 == 0 else 2, O.fates(r, wide, O.BAD if k == n - 1 else O.GOOD, 2), look["glass"])
                if r.random() < .6 and k < n - 1: p.back(x, y, 15, N, "window_box_ac")
            for z in (5, 9, 12): p.window(0, y + 2, z, W, 1, 1, "window_frosted", r.choice(("whole", "broken")))
            O.panes(p, 5, y + 1, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding"); O.panes(p, 10, y + 1, 5, E, 1, 2, "broken", "window_sliding")
            p.door(10, y, 11, E, "apartment_door", open=k % 2 == 1)
            O.inner(p, 1, 7, 9, 7, y, "town_plaster_white", gaps=((8, "open" if k % 2 else O.DOOR + ":open"), (4, "hole") if k == 2 else (8, "open")), dado="bunker_dado_concrete" if k % 2 == 0 else None)
            what = look["floors"][k - 1]
            if what == "flat": p.fill(1, y - 1, 9, 6, y - 1, 13, "tatami[facing=south]")
            O.lay(p, getattr(O, what), 1, 8, 9, 13, y, E, on=1 if k == 1 else 0); O.lay(p, getattr(O, BACK[what]), 2, 3, 9, 6, y, S)
        p.trades = [signs.Tenant(look["sign"], 0, 10, 1, 6), *signs.upstairs(look["floors"], 0, 10)]
        O.mend(p); O.unblock(p)
        tower(p, n)
        ground(p, look, i)
        # the ladder through the hatches, in the north-west corner of the back rooms
        for k in range(n):
            O.free(p, 1, 3, 1, 4, 6 * k + 1); p.clear(1, 6 * k + 1, 3, 1, 6 * k + 5, 3)
            if k: p.clear(1, 6 * k - 1, 3, 1, 6 * k, 3)
        p.ladder(1, 1, 3, 6 * n - 6, W)
        y = 6 * n
        O.parapet(p, 0, 2, 10, 14, y + 1, wall, rail="catwalk_railing" if i % 2 else None); p.clear(10, y + 1, 11, 10, y + 2, 11)
        p.big(2, y + 1, 4, "rooftop_water_tank", S); p.big(6, y + 1, 4, "rooftop_ac_unit", S); p.put(4, y + 1, 9, "roof_vent"); p.put(2, y + 1, 11, "tv_antenna[facing=south]"); p.put(7, y + 1, 12, "satellite_dish[facing=south]")
        O.flanks(p, 0, 2, 10, 14, n, wall, (W, N), band=("weathered_concrete", None, None, None)[i], advert=(None, (W, "mall_cladding_blue"), None, None)[i])
        if look.get("ruin"):
            O.ruin(p, 0, y - 4, 14, 5.8); p.rubble(1, 9, 5, 13, y=y - 11, much=.4, big=.12); p.rubble(0, 15, 6, 15, much=.7, big=.4)
        O.unblock(p)
        p.marker(7, 7, 10, chance=.2)
        O.trim(p, 7)
        yield p


def tower(p, n):
    """The stairs in their cage: two flights a storey, a landing of grating before each door."""
    for k in range(n):
        y = 6 * k + 1
        p.stairs_u(11, y, 10, N, E, "steel_stairs", "metal_catwalk")
    for k in range(1, n + 1):
        y = 6 * k
        p.fill(11, y, 11, 12, y, 12, "metal_catwalk")
        for x in (11, 12): p.back(x, y + 1, 12, S, "catwalk_railing")
    # four posts, and mesh as high as a rail at each landing: closed all the way up it hides the stairs, and the street from them
    for y in range(1, 6 * n + 3):
        for x, z in ((13, 6), (13, 9), (13, 12), (11, 6)): p.put(x, y, z, "steel_post") if y > 2 or z < 10 else None
        if y % 3 != 1 or y == 1: continue
        for z in (7, 8, 10, 11): p.put(13, y, z, "wire_mesh_fence")
        p.put(12, y, 6, "wire_mesh_fence")
    p.note("float", 11, 6, 6, 13, 6 * n + 3, 13)


def ground(p, look, i):
    r, wall = p.rng, look["wall"]
    p.clear(1, 1, 14, 9, 3, 14)
    p.shutter(1, 1, 14, S, 4, 3, down=(2, 3, 3, 1)[i], state=("half", "bent", "closed", "half")[i]); p.window(5, 1, 14, S, 5, 3, "shopfront_glass", O.fates(r, 5, (("broken", 4), ("boarded", 2), ("whole", 2)), 2))
    p.clear(6, 1, 14, 7, 2, 14); p.doors(6, 1, 14, S, "shop_door_glass", open=True)
    for x in range(0, 11): p.back(x, 4, 15, N, f"awning_{look['awning']}")
    p.big(4, 5, 15, signs.front(look["sign"]), S); p.put(10, 1, 15, "standing_board[facing=south,text=2]")
    O.inner(p, 1, 7, 9, 7, 1, wall, gaps=((4, "open"),))
    O.lay(p, (O.store, O.shelves, O.books, O.store)[i], 1, 8, 9, 13, 1, S, find=2); O.free(p, 6, 12, 7, 13, 1); p.back(9, 1, 11, E, "cash_register_counter"); p.put(8, 1, 11, "reception_counter[facing=west]")
    O.lay(p, (O.lockers, O.store, O.toilets, O.lockers)[i], 2, 3, 9, 6, 1, S, **({} if i == 2 else {"find": 1})); p.door(6, 1, 2, N, "apartment_door", open=True); O.free(p, 6, 3, 6, 4, 1)
    # the yard: bins, a car that was too long for it, weeds
    p.big(14, 1, 2 + i % 3, ("kei_car", "kei_truck", "kei_van", "kei_car")[i], S if i % 2 else N); p.back(11, 1, 4, W, "trash_cage"); p.back(11, 1, 3, W, "electric_meter"); p.put(14, 1, 9, "oil_drum"); p.put(14, 1, 10, "crate_stack")
    p.back(11, 2, 13, W, "mailbox_bank"); p.big(14, 1, 12, "bicycle", S); p.put(15, 1, 8, "shrub"); p.put(12, 1, 1, "weeds[variant=2]"); p.put(15, 1, 14, "weeds[variant=1]"); p.back(4, 1, 1, S, "ac_outdoor_unit"); p.back(3, 1, 1, S, "ac_outdoor_unit")
