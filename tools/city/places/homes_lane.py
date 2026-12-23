"""A lane between homes: four wide from garden wall to garden wall, on two by two lots, for the engine's own streets are never that narrow.

The houses are those of homes_house, turned to look at the lane. The two at its mouth show their sides to the big street, with windows in them."""
from kits.homes import Home, weed
from lib import blocks as B
from lib.canvas import E, N, S, W, Place
from places import homes_house as H
from streets.kit import LOW_WIRES

TOWNS = {"homes": 7, "shops": 2}
LEFT, RIGHT = 14, 17        # the lane


def side(p, x, z, turn, home):
    """A house with its garden, without the strip behind it, turned to the lane: 3 looks east, 1 looks west."""
    p.paste(home.cut(0, 1, 15, 15), x, 0, z, turn)


def mouth(p, x0, x1):
    """The side of a corner house along the big street: the pavement kept free, a wall where the garden was open, windows in the house."""
    for x in range(x0, x1 + 1):
        p.clear(x, 1, 31, x, 3, 31); p.put(x, 0, 31, "sidewalk_paver")
        if not any((x, y, 30) in p.cells and B.is_full(p.get(x, y, 30)) for y in (1, 2)): p.put(x, 0, 30, "weathered_concrete"); p.clear(x, 1, 30, x, 2, 30); p.put(x, 1, 30, "town_block_wall"); p.note("closed", x, 2, 30, x, 4, 30)
    last = {}
    for y in (0, 1, 4):
        for x in range(x0 + 1, x1):
            wall = [(x + k, y + h, 30) for k in (-1, 0, 1) for h in (1, 2, 3)]
            if x - last.get(y // 4, -9) < 4 or not all(c in p.cells and B.is_full(p.get(*c)) for c in wall) or (x, y + 2, 29) in p.cells or not (x, y, 29) in p.cells: continue
            if y == 1 and p.name(x, 1, 29) is None: continue
            p.put(x, y + 2, 30, f"window_sliding[facing=south,condition={p.rng.choice(('whole', 'broken', 'broken', 'boarded'))}]"); last[y // 4] = x


def lane(p, n):
    r = p.rng
    for z in range(32):
        p.put(LEFT, 0, z, "gutter_grate[facing=west]" if z % 4 else "sidewalk_paver")
        for x in (15, 16): p.put(x, 0, z, "road_patched" if (z // 5 + n) % 3 else "road_cracked")
        p.put(RIGHT, 0, z, "sidewalk_paver")
    # poles where the wires are made to hang from: where the world's count is a round sixteen
    for z in (0, 16):
        p.put(LEFT, 1, z, "utility_pole_base"); p.fill(LEFT, 2, z, LEFT, LOW_WIRES + 1, z, "utility_pole[facing=south]"); p.put(LEFT, LOW_WIRES + 2, z, "utility_pole_arms[facing=south]")
        if z: p.put(LEFT, LOW_WIRES, z, "utility_pole_transformer[facing=south]"); p.put(LEFT + 1, 6, z, "street_lamp_head[facing=east]")
    for y in (LOW_WIRES, LOW_WIRES + 2):
        for z in range(1, 32):
            if (LEFT, y, z) not in p.cells: p.put(LEFT, y, z, "overhead_wires[facing=south]")
        p.note("float", LEFT, y, 0, LEFT, y, 31)
    # its end: a wall one can squeeze past
    for x in (15, 17): p.fill(x, 1, 0, x, 2, 0, "town_block_wall"); p.note("closed", x, 3, 0, x, 5, 0)
    p.put(17, 1, 1, "trash_cage[facing=west]"); p.put(15, 1, 1, "cable_reel[facing=south]")
    for (x, z), what in zip(((17, 5), (14, 11), (17, 20), (14, 25)), (("trash_bags[facing=west]", "planter[facing=east]", "oil_drum", "traffic_cone"), ("planter[facing=west]", "crate_stack", "planter[facing=west]", "oil_drum"))[n % 2]):
        if (x, 1, z) not in p.cells: p.put(x, 1, z, what)
    p.big(17, 1, 23, "bicycle", S)
    p.big(LEFT, 1, 29, ("drink_machine_white", "drink_machine_red")[n % 2], E)
    for _ in range(22):
        x, z = r.randrange(LEFT, RIGHT + 1), r.randrange(32)
        if (x, 1, z) not in p.cells: p.put(x, 1, z, weed(r))


def places():
    streets = [
        ((H.nineties, dict(tile=H.TILE)), (H.pair, dict(west="shack", tile=H.TILE)), (H.verandah, dict(wall="town_wood_siding")), (H.lodger, dict())),
        ((H.lodger, dict(tile=H.TILE, wall="town_plaster_white", left="packed")), (H.gabled, dict(wall="town_wood_siding", burnt=True)), (H.gabled, dict(car=None, left="packed")), (H.pair, dict(wall="town_tile_brown", left="packed", other="lived"))),
    ]
    for i, (sw, nw, se, ne) in enumerate(streets):
        p = Place(f"homes_lane_{i + 1}", (2, 2), seed=i, about="a lane four wide between garden walls, five houses on it", fronts=False)
        for k, ((house, look), (x, z, turn)) in enumerate(zip((nw, sw, ne, se), ((0, 0, 3), (0, 16, 3), (17, 0, 1), (17, 16, 1)))): side(p, x, z, turn, house(i + 2 if house is H.pair or look.get("burnt") else f"lane {i} {k}", **look))
        mouth(p, 0, 13); mouth(p, 18, 31); lane(p, i)
        p.marker(16, 1, 9, chance=.25)
        yield p
