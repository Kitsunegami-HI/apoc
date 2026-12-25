"""A yokocho: a lane six wide through a block of two by two lots, drinking houses and cleaners' shut up on both sides.

The engine's own streets are sixteen from wall to wall and never less. A place of several lots brings its own lane: this is the way to
a narrow street, and the pattern for all places of more than one lot. The houses are those of shop_pair without their yards."""
from lib import signs
from lib.canvas import E, N, S, W, Place
from places.shop_pair import cleaner, izakaya
from streets.kit import weed

TOWNS = {"shops": 3, "centre": 2}
WALLS = ("town_plaster_grey", "town_plaster_ochre", "town_plaster_white", "town_tile_white")
AWNINGS, ROOFS = ("green", "red", "blue"), ("roof_tile_grey", "roof_tin_red")
FRONTS = ("shut", "broken", "half", "boarded")
LEFT, RIGHT = 14, 17           # the lane, between the pavements of the houses


def rows(p, n, west, east):
    """Both sides of the lane from north to south: `c` a cleaner's, `i` an izakaya, `.` a gap one wide, a way out to the back."""
    for x, turn, plan in ((0, 3, west), (RIGHT + 1, 1, east)):
        z = 0
        for k in plan:
            if k == ".":
                p.fill(x, 0, z, x + 13, 0, z, "road_gravel_shoulder"); p.put(x + 6, 1, z, "weeds[variant=1]"); z += 1; continue
            look = dict(wall=WALLS[(n + (turn == 1)) % 4], awning=AWNINGS[n % 3], roof=ROOFS[n // 3 % 2], front=FRONTS[n % 4], west="cleaner" if (turn == 3) == (k == "c") else "izakaya")
            c = (cleaner if k == "c" else izakaya)(look, n)
            p.paste(c.cut(0, 2, c.w - 1, 15), x, 0, z, turn)        # turned by quarters, clockwise: 1 looks west, 3 looks east
            p.trades += signs.tenants(c, x, x + 13, z, z + c.w)           # with a block over the end, for the last one's front to the big street
            z += c.w; n += 1


def flank(p, x, awning, state):
    """What the corner house shows the big street: a second front of its shop, shut for good, and windows over it. `x` is where it begins, eight long."""
    p.clear(x + 1, 1, 30, x + 4, 3, 30); p.shutter(x + 1, 1, 30, S, 4, 3, down=3, state=state)
    for i in range(6): p.back(x + i, 4, 31, N, awning)
    p.big(x + 1, 5, 31, signs.front(next(t.trade for t in p.trades if t.has(x, 31))), S); p.big(x + 6, 1, 31, "drink_machine_red" if state == "bent" else "drink_machine_white", S)
    p.window(x + 1, 8, 30, S, 2, 2, "window_sliding", ["whole", "broken"]); p.window(x + 5, 8, 30, S, 2, 2, "window_sliding", ["boarded", "whole"])
    p.back(x + 3, 9, 31, N, "window_box_ac"); p.back(x + 4, 9, 31, N, "wall_vent")
    for y in range(1, 13): p.back(x + 7, y, 31, N, "downpipe") if y > 2 or not p.get(x + 7, y, 31) else None


def lane(p):
    r = p.rng
    for z in range(31): p.put(15, 0, z, "gutter_grate[facing=west]"); p.put(16, 0, z, "road_patched")
    # the gate to the street, and lanterns on wires along the lane
    for x in (LEFT, RIGHT): p.fill(x, 1, 30, x, 5, 30, "utility_pole[facing=east]")
    p.fill(LEFT, 6, 30, RIGHT, 6, 30, "roof_tile_grey_slab"); p.fill(LEFT, 5, 30, RIGHT, 5, 30, "pier_timber_slab[type=top]")
    for x in (15, 16): p.put(x, 4, 30, "lantern_red[facing=south,text=0]")
    # cover, and what was left lying: never more than half the lane at once
    for z, side in ((3, W), (9, E), (15, W), (21, E), (26, W)):
        x = LEFT if side == W else RIGHT
        p.back(x, 1, z, side, "vending_machine") if z == 26 else p.put(x, 1, z, r.choice(("crate_stack", "oil_drum")))
    p.rubble(LEFT, 11, RIGHT, 13, much=.4, big=.3)
    for _ in range(12):
        x, z = r.randrange(LEFT, RIGHT + 1), r.randrange(31)
        if (x, 1, z) not in p.cells: p.put(x, 1, z, weed(r))
    p.marker(15, 1, 17, chance=.25)


def places():
    for i, (west, east) in enumerate((("i.cic", "ci.ci"), ("ci.ci", "ci.ic"))):
        p = Place(f"yokocho_{i + 1}", lots=(2, 2), seed=i, about="a lane six wide between two rows of shut shops, a gate of lanterns over it")
        p.trades = [signs.Tenant("izakaya", LEFT, RIGHT, 0)]            # what one comes to the lane for: its gate says so. Under the storeys: it has no door, and no name
        rows(p, 5 * i, west, east)
        flank(p, 3, "awning_green", "bent"); flank(p, 20, "awning_red", "closed")
        lane(p)
        yield p
