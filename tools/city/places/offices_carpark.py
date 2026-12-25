"""A car park on two lots: open decks four apart behind bands of concrete, ramps one over the other at the back, a tower of stairs at the east
end. The cars still stand where they were left, some of them burnt, on the top with weeds round their wheels.

The second one lost its west end: the decks lie on each other there, and one climbs from the street over them."""
from kits import offices as O
from lib import blocks as B
from lib.canvas import E, N, S, W, Place
from lib.signs import Tenant

TOWNS = {"centre": 2.5, "shops": .7}
HIGH = 4

LOOKS = [
    dict(n=4, wall="weathered_concrete", tower="town_plaster_grey", band="mall_cladding_green"),
    dict(n=4, wall="quay_concrete", tower="town_corrugated_blue", band="mall_cladding_ivory", ruin=True),
    dict(n=3, wall="weathered_concrete", tower="town_tile_brown", band="mall_cladding_yellow"),
]
CARS = ("sedan_wreck", "sedan_wreck", "sedan_wreck", "kei_car", "sedan_wreck", "kei_van", "sedan_wreck", "kei_truck")


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_carpark_{i + 1}", (2, 1), seed=i, about="a car park: decks, ramps, a tower of stairs", fronts=False)
        r, n, wall = p.rng, look["n"], look["wall"]
        p.fill(0, 0, 0, 31, 0, 14, "asphalt_road")
        for k in range(1, n + 1):
            y = HIGH * k
            p.fill(0, y, 0, 26, y, 14, wall)
            if k < n: p.fill(1, y, 5, 25, y, 13, "asphalt_road"); p.fill(1, y, 1, 25, y, 4, "asphalt_road")
            else: p.fill(1, y, 1, 25, y, 13, "asphalt_road")
        for k in range(n + 1):
            y = HIGH * k
            if k:           # the bands: a beam's depth of concrete under and over the edge of each deck
                p.ring(0, 0, 26, 14, y + 1, y + 1, wall)
                for x in range(27): p.put(x, y + 2, 14, "parapet_cap[facing=south]") if k == n else None
            else:
                p.fill(0, 1, 0, 26, 1, 0, wall); p.fill(0, 1, 0, 0, 1, 14, wall)
            if k < n:
                for x in (0, 8, 17, 26):
                    for z in (0, 14): p.fill(x, y + 1, z, x, y + HIGH, z, wall)
                for x in (8, 17): p.fill(x, y + 1, 8, x, y + 3, 8, wall); p.put(x, y + 1, 8, "parking_bumper_column")
                for z in (4, 9): p.fill(0, y + 1, z, 0, y + HIGH, z, wall)
            for x in (3, 6, 9, 12, 15, 18, 21, 24): p.fill(x - 1 if x > 9 else x, y, 9, x - 1 if x > 9 else x, y, 13, "road_line_white[facing=north]") if k < n + 1 else None
        for k in range(n): ramp(p, HIGH * k, wall)
        tower(p, look, i)
        cars(p, n, i)
        front(p, look, i)
        p.trades = [Tenant("parking", 27, 31)]            # its blade hangs on the tower: elsewhere there is no wall
        if look.get("ruin"):
            O.ruin(p, 0, 16, 14, 8.4, rag=.5); p.rubble(1, 5, 9, 13, y=1, much=.5, big=.25); p.rubble(0, 15, 9, 15, much=.7, big=.5)
            for x, y, z in ((2, 1, 11), (4, 1, 7)): p.big(x, y, z, "broken_slab", S)
        p.marker(20, HIGH * 2 + 1, 7, chance=.25)
        O.trim(p, 12)
        yield p


def ramp(p, y, wall):
    """Eight cells of half steps, three wide, from x 10 up to x 17, along the back wall."""
    p.clear(10, y + 1, 1, 17, y + HIGH, 3)
    for i in range(8):
        h = y + 1 + i // 2
        for z in (1, 2, 3):
            p.put(10 + i, h, z, f"{wall}_slab[type=bottom]" if i % 2 == 0 else wall)
            if i > 1 and i % 2 == 0: p.put(10 + i, h - 1, z, f"{wall}_slab[type=top]")
        p.put(10 + i, h, 4, wall); p.put(10 + i, h + 1, 4, wall) if i % 2 else p.put(10 + i, h + 1, 4, f"{wall}_slab[type=bottom]")
        for b in range(y + 1, h): p.put(10 + i, b, 4, wall)
    p.note("closed", 10, y + 1, 4, 17, y + HIGH + 3, 4)
    if y == 0: p.note("closed", 11, 1, 1, 17, 3, 3)


def tower(p, look, i):
    """Four up, turning: two steps, a landing, two steps back."""
    n, wall = look["n"], look["tower"]
    top = HIGH * n
    p.fill(27, 0, 3, 31, 0, 14, "mall_terrazzo_tile"); p.ring(27, 3, 31, 14, 1, top + HIGH + 1, wall)
    p.fill(28, top + HIGH + 1, 4, 30, top + HIGH + 1, 13, "town_roof_felt"); p.fill(27, 0, 0, 31, 0, 2, "road_gravel_shoulder")
    for k in range(1, n + 1): p.fill(28, HIGH * k, 4, 30, HIGH * k, 13, "weathered_concrete")
    for k in range(n):
        y = HIGH * k + 1
        p.clear(28, y, 4, 29, y + 5, 7)
        for x, h, z, f in ((28, y, 7, N), (28, y + 1, 6, N), (29, y + 2, 6, S), (29, y + 3, 7, S)): p.put(x, h, z, f"weathered_concrete_stairs[facing={f}]")
        p.fill(28, y + 1, 4, 29, y + 1, 5, "weathered_concrete")
        p.fill(30, y, 4, 30, y + 3, 7, wall)
        if k == 0: p.put(28, y, 6, "weathered_concrete"); p.fill(28, y, 4, 29, y, 5, "weathered_concrete"); p.put(29, y, 6, "weathered_concrete"); p.put(29, y + 1, 6, "weathered_concrete"); p.fill(29, y, 7, 29, y + 2, 7, "weathered_concrete")
    for k in range(n + 1):
        y = HIGH * k + 1
        p.clear(27, y, 9, 27, y + 1, 10)
        if k: p.clear(26, y, 9, 26, y + 1, 10)
        p.put(29, y + 2 if k < n else y + 3, 10, f"{O.LAMP}[state={'broken' if k == 1 else 'off'}]")
        if k < n: O.panes(p, 28, y + 1, 14, S, 3, 2, O.fates(p.rng, 3, O.GOOD, 2), "window_ribbon") if k else None
        else: O.panes(p, 28, y + 1, 14, S, 3, 2, "broken", "window_ribbon")
        p.window(31, y + 1, 11, E, 1, 2, "window_frosted", "broken")
        if k and k < n: p.put(30, y, 12, ("trash_bags[facing=west]", "traffic_cone", "cardboard_boxes[facing=north]")[k % 3])
    p.fill(27, HIGH * n + 1, 14, 31, HIGH * n + 1, 14, look["band"]); p.ring(27, 3, 31, 14, top + HIGH + 2, top + HIGH + 2, wall); p.put(29, top + HIGH + 2, 6, "tv_antenna[facing=south]")
    # foot of the tower: the machine one paid at, a drink machine, the door to the street
    p.clear(28, 1, 14, 30, 3, 14); p.window(28, 1, 14, S, 3, 3, "shopfront_glass", ["broken", "whole", "whole"]); p.clear(28, 1, 14, 29, 2, 14); p.doors(28, 1, 14, S, "shop_door_glass", open=True)
    p.back(30, 1, 10, E, "atm_kiosk[state=broken]"); p.back(30, 1, 11, E, "vending_machine[state=broken]"); p.put(30, 1, 13, "mall_trash_bin")


def cars(p, n, i):
    r = p.rng
    count = 0
    for k in range(n + 1):
        y = HIGH * k + 1
        spots = [(1, 10), (4, 10), (9, 10), (12, 10), (15, 10), (18, 10), (21, 10), (24, 10)]
        back = [(1, 1), (4, 1), (19, 1), (22, 1)]
        for x, z in spots + back:
            if k == 0 and z == 10: continue               # the ways in are here: see front()
            if k == 0 and x < 6: continue
            if x == 24: continue
            roll = r.random()
            if roll < (.42 if k < n else .3):
                name = CARS[count % len(CARS)]; count += 1
                p.big(x, y, z - (1 if z == 10 and r.random() < .3 else 0), name, r.choice((N, S)))
            elif roll < .52: p.put(x, y, z + 2, r.choice(("shopping_cart[facing=west]", "traffic_cone", "oil_drum", "leaf_litter[facing=south]", "wood_debris[facing=east]")))
        for x, z in ((8, 4), (24, 6), (6, 7), (20, 8), (14, 6)):
            if (x, y, z) in p.cells: continue
            if k == n: p.put(x, y, z, f"weeds[variant={r.randint(0, 3)}]")
            elif r.random() < .6: p.put(x, y, z, r.choice(("scattered_papers[facing=west]", "leaf_litter[facing=south]", "broken_glass_debris[facing=west]", "traffic_cone")))
        if k < n:
            for x in (4, 13, 21): p.put(x, y + 2, 7, f"{O.LAMP}[state={'broken' if (x + k) % 9 == 5 else 'off'}]")
    # lamps on the top deck, one of them down
    y = HIGH * n + 1
    for x in (8, 17): p.fill(x, y, 8, x, y + 3, 8, "utility_pole[facing=south]"); p.put(x, y + 4, 8, "street_lamp_head[facing=south]")
    p.put(13, y, 7, "sandbag[facing=south,layers=3]"); p.put(14, y, 7, "sandbag[facing=south,layers=3]")


def front(p, look, i):
    """In west, out in the middle, the booth between them; the rest of the ground is bays behind a low wall."""
    r, wall = p.rng, look["wall"]
    p.fill(17, 1, 14, 26, 1, 14, wall)
    for x in (9, 12): p.fill(x, 0, 9, x, 0, 13, "asphalt_road")
    p.big(7, 1, 11, "guard_booth", S)
    p.put(9, 1, 13, "barrier_gate[facing=south,open=true]"); p.put(6, 1, 13, "traffic_barrier[facing=south]"); p.put(1, 1, 13, "traffic_barrier[facing=south]")
    p.put(12, 1, 12, "traffic_cone"); p.put(3, 1, 14, "traffic_cone"); p.put(15, 1, 13, "jersey_barrier[facing=south]"); p.put(16, 1, 13, "jersey_barrier[facing=south]")
    for x, name in ((18, "sedan_wreck"), (22, "kei_truck")): p.big(x, 1, 9, name, N if x == 18 else S)
    p.big(2, 1, 5, "sedan_wreck", S); p.put(9, 1, 2, "traffic_barrier[facing=west]"); p.put(20, 1, 6, "oil_drum"); p.put(21, 1, 6, "traffic_cone")
    p.back(1, 2, 8, W, "fire_extinguisher"); p.put(25, 1, 13, "trash_cage[facing=north]"); p.put(24, 1, 5, "crate_stack")
    p.put(26, 1, 15, "standing_board[facing=south,text=1]"); p.put(19, 1, 15, "planter[facing=south]"); p.put(23, 1, 15, "planter[facing=south]")
    for x in range(1, 26):
        if x not in (8, 17) and r.random() < .3: O.ivy(p, x, x, HIGH - 1, 14, 2, 1)
