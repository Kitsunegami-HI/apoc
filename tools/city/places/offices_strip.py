"""The office of the seventies: bands of grey concrete and bands of windows by turns, round all four sides, shops on the ground.

A stairwell in the north-west corner, open office space to the street and small rooms to the lane behind it; every storey was let to
someone else. The variants differ in height, in the band, in what the floors were, and in what has come down."""
from kits import offices as O
from lib import signs
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 7, "shops": 2}

LOOKS = [
    dict(n=5, wall="weathered_concrete", fascia="town_fascia_red", floors=("islands", "archive", "booths", "canteen"), ruin="ne", sign="cafe"),
    dict(n=4, wall="quay_concrete", fascia=None, floors=("seminar", "islands", "stripped"), ruin=None, sign="books", brows=True),
    dict(n=6, wall="town_plaster_white", fascia="mall_cladding_green", floors=("booths", "meeting", "islands", "squat", "stripped"), ruin="nw", sign="conbini"),
    dict(n=5, wall="town_tile_brown", fascia=None, floors=("islands", "canteen", "archive", "stripped"), ruin=None, sign="liquor", fins=True),
]
BACK = {"islands": ("meeting", "pantry"), "archive": ("archive", "store"), "booths": ("head", "toilets"), "canteen": ("pantry", "store"), "seminar": ("lockers", "toilets"),
        "stripped": ("stripped", "toilets"), "meeting": ("head", "pantry"), "squat": ("store", "toilets")}
X0, X1, Z0, Z1 = 1, 14, 1, 14


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_strip_{i + 1}", seed=i, about="strip-window offices over shops", fronts=False)
        r, n, wall = p.rng, look["n"], look["wall"]
        O.shell(p, X0, Z0, X1, Z1, n, wall)
        p.fill(0, 0, 0, 15, 0, 0, "road_gravel_shoulder"); p.fill(0, 0, 1, 0, 0, 14, "road_gravel_shoulder"); p.fill(15, 0, 1, 15, 0, 14, "road_gravel_shoulder")
        # the bands: windows three high from corner post to corner post
        for k in range(1, n):
            y, kind = 6 * k + 2, O.BAD if i != 1 or k > 2 else O.GOOD
            O.panes(p, X0 + 1, y, Z1, S, 12, 3, O.fates(r, 12, kind))
            O.panes(p, X0, y, 9, W, 5, 3, O.fates(r, 5, kind)); O.panes(p, X1, y, 3, E, 11, 3, O.fates(r, 11, kind))
            O.panes(p, 6, y + 1, Z0, N, 3, 2, O.fates(r, 3, O.GOOD)); O.panes(p, 11, y + 1, Z0, N, 2, 2, O.fates(r, 2, O.GOOD))
            for z in (3, 5): p.window(X0, y + 1 + (z == 3), z, W, 1, 1, "window_frosted", "whole")
            if look.get("brows") and k < n - 1:
                for x in range(X0, X1 + 1): p.put(x, y + 3, 15, "concrete_canopy[facing=south]")
            if look.get("fins"):
                for x in (1, 5, 10, 14):
                    for j in range(-1, 5): p.back(x, y + j, 15, N, "concrete_pilaster")
            elif k < n - 1: p.back(r.choice((3, 7, 12)), y - 1, 15, N, "window_box_ac")
        if "plaster" in wall: p.wear(X0, 6, Z0, X1, 6 * n, Z1, wall, wall + "_worn", spots=26, size=7)
        O.pipe(p, X0, 15, 1, 6 * n + 1, N)
        # inside: stairwell, hall, floors
        p.fill(2, 0, 2, 13, 0, 13, O.FLOOR)
        O.stairwell(p, 2, 5, 0, n, N, E)
        for k in range(n):
            y = 6 * k + 1
            O.inner(p, 4, 2, 4, 7, y, gaps=((6, "open" if k % 2 else O.DOOR + ":open"),))
            if k == 0: continue
            O.inner(p, 2, 7, 13, 7, y, gaps=((r.choice((3, 5)), "open"), (6 if k % 2 else 7, O.DOOR + ":open"), (12, "open" if k % 3 else "hole")))
            O.inner(p, 9, 2, 9, 6, y)
            what = look["floors"][k - 1]
            O.lay(p, getattr(O, what), 2, 8, 13, 13, y, N, on=2 if k == 2 else 0)
            a, b = BACK[what]
            O.lay(p, getattr(O, a), 5, 2, 8, 6, y, S); O.lay(p, getattr(O, b), 10, 2, 13, 6, y, S)
        O.mend(p)
        ground(p, look, i)
        p.trades = [signs.Tenant(look["sign"], 5, X1, 1, 6), *signs.upstairs(look["floors"], X0, X1)]
        roof(p, look, n, i)
        O.flanks(p, X0, Z0, X1, Z1, n, wall, (W, N))
        if look["ruin"] == "ne":
            O.ruin(p, 14, 6 * n - 1, 12, 6.2); p.rubble(8, 8, 13, 13, y=6 * n - 11, much=.45, big=.15); p.rubble(9, 15, 15, 15, much=.6, big=.4)
        if look["ruin"] == "nw":
            O.ruin(p, 15, 6 * n - 5, 1, 5.2); p.rubble(10, 2, 13, 5, y=6 * n - 11, much=.45, big=.15); p.rubble(8, 0, 15, 0, much=.5, big=.2)
        p.marker(8, 13, 8, chance=.25)
        O.unblock(p); O.trim(p, 7)
        yield p


def ground(p, look, i):
    """Two shops and between them the way in to the offices."""
    r = p.rng
    O.inner(p, 4, 8, 4, 13, 1); O.inner(p, 4, 7, 13, 7, 1, gaps=((10, "apartment_door:open"),))
    # the hall: letter boxes, the name board, the back door
    p.clear(2, 1, Z1, 3, 3, Z1); p.doors(2, 1, Z1, S, "shop_door_glass", open=True); p.window(2, 3, Z1, S, 2, 1, "shopfront_glass", "broken")
    p.back(2, 1, 10, W, "mailbox_bank"); p.back(2, 1, 11, W, "mailbox_bank") if i == 1 else None; p.back(2, 1, 12, W, "planter"); p.back(3, 2, 10, E, "briefing_board")
    p.put(2, 1, 9, "scattered_papers[facing=east]"); p.put(3, 1, 13, "broken_glass_debris[facing=east]")
    # shops: one front of glass, one of shutters
    p.clear(6, 1, Z1, 13, 3, Z1)
    if i == 0: p.shutter(6, 1, Z1, S, 4, 3, down=3, state="bent"); p.window(10, 1, Z1, S, 4, 3, "shopfront_glass", ["broken", "boarded", "broken", "whole"])
    elif i == 1: p.window(6, 1, Z1, S, 5, 3, "shopfront_glass", ["whole", "broken", "broken", "whole", "broken"]); p.shutter(11, 1, Z1, S, 3, 3, down=2, state="half")
    else: p.shutter(6, 1, Z1, S, 3, 3, down=3, state="closed"); p.window(9, 1, Z1, S, 5, 3, "shopfront_glass", ["boarded", "broken", "broken", "whole", "boarded"])
    door = {0: 10, 1: 7, 2: 10, 3: 10}[i]
    p.clear(door, 1, Z1, door + 1, 2, Z1); p.doors(door, 1, Z1, S, "shop_door_glass", open=True)
    O.lay(p, (O.cafe, O.books, O.shelves, O.shelves)[i], 5, 8, 13, 13, 1, S, find=2 if i else 1)
    p.back(5, 1, 13, W, "cash_register_counter")
    # behind: the store with a door to the lane
    O.inner(p, 9, 2, 9, 6, 1, gaps=((4, "open"),))
    O.lay(p, O.store, 5, 2, 8, 6, 1, S, find=1); O.lay(p, O.lockers, 10, 3, 13, 6, 1, S, find=1)
    p.door(12, 1, Z0, N, "apartment_door", open=True); p.clear(12, 1, 2, 12, 2, 3); p.door(6, 1, Z0, N, "apartment_door"); p.clear(6, 1, 2, 6, 2, 3)
    # over the shops
    if look["fascia"]: p.fill(5, 5, Z1, X1, 5, Z1, look["fascia"])
    for x in range(5, 15): p.put(x, 4, 15, "concrete_canopy[facing=south]")
    p.big(8, 5, 15, signs.front(look["sign"]), S)
    for x, y in ((3, 1), (9, 1)): p.back(x, y, 0, S, "ac_outdoor_unit")
    p.put(14, 1, 0, "trash_bags[facing=north]")


def roof(p, look, n, i):
    y = 6 * n
    O.parapet(p, X0, Z0, X1, Z1, y + 1, look["wall"], rail=None if i % 2 else "catwalk_railing")
    O.roof_house(p, 1, 1, 5, 8, y, look["wall"], (5, 6, E))
    p.clear(2, y + 1, 6, 4, y + 3, 7); p.stairs_u(2, y - 5, 5, N, E, "weathered_concrete_stairs", "weathered_concrete")
    p.big(2, y + 5, 3, "rooftop_water_tank", S); p.put(3, y + 5, 7, "tv_antenna[facing=south]")
    p.big(9, y + 1, 4, "rooftop_ac_unit", S); p.big(12, y + 1, 4, "rooftop_ac_unit", S); p.put(8, y + 1, 10, "roof_vent"); p.put(12, y + 1, 11, "satellite_dish[facing=south]")
