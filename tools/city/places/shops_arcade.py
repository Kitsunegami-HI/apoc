"""The covered street of the quarter: two by two lots with a lane six wide through them from street to street, shops on both sides, their awnings joined, a roof of
tin on steel ribs over it all, half fallen in. One may walk along the lane, through the houses, over the yards behind them, and along the roof, up the ladder at the gate."""
from kits.offices import ivy
from lib import signs
from lib.canvas import E, N, S, W, Place
from places import shops_broken, shops_cafe, shops_chemist, shops_inn, shops_iron, shops_mansion, shops_noodles

TOWNS = {"shops": 5, "centre": 3}
A, Z = 13, 18                  # the lane, wall to wall
TOP = 10                       # its ribs


def lane(p, west, east, corner_w, corner_e, band, seed):
    """`west` and `east` are the houses of the lane's northern half, from the north; the corner pairs look at the street, from west to east."""
    r, p.trades = p.rng, []
    for houses, turn, x in ((west, 3, 0), (east, 1, Z)):
        z, list_ = 0, []
        for h in houses: list_.append((h, z)); z += h.w - 1
        if z != 15: raise SystemExit(f"arcade: the houses of a side come to {z + 1}, not 16")
        list_[0][0].flank(E if turn == 3 else W)
        p.trades += [t for h, z in list_ for t in signs.tenants(h, x, x + 13, z, z + h.w - 1)]
        for h, z in sorted(list_, key=lambda q: q[0].height): p.paste(h.cut(0, 2, h.w - 1, 15), x, 0, z, turn)
    for houses, x in ((corner_w, 0), (corner_e, Z + 1)):
        list_ = []
        for h in houses: list_.append((h, x)); x += h.w - 1
        if x not in (A - 1, 31): raise SystemExit(f"arcade: a corner pair ends at {x}")
        p.trades += [t for h, x in list_ for t in signs.tenants(h, x, x + h.w - 1, 16, 31)]
        for h, x in sorted(list_, key=lambda q: q[0].height): p.paste(h, x, 0, 16)
        p.clear(list_[0][1], 1, 16, x, 1, 16)
        near, x, wall = (houses[1], A, W) if x < A else (houses[0], Z, E)
        for z in range(22, 29): p.back(x, 4, z, wall, f"awning_{near.awning}")           # over the second front of the corner shop
    # the ground
    for z in range(32):
        for x in range(A, Z + 1): p.put(x, 0, z, "gutter_grate[facing=west]" if x == A + 1 and z % 3 else "mall_terrazzo_tile" if x in (15, 16) or z % 4 == 0 else "sidewalk_paver")
    # ribs, beams along them, and what is left of the tin
    for z in range(1, 32, 4): p.fill(A, TOP, z, Z, TOP, z, "gantry_steel_truss", over=False)
    for x in (A, Z): p.fill(x, TOP, 0, x, TOP, 31, "gantry_steel_truss", over=False)
    holes = [(r.uniform(A, Z), r.uniform(2, 28), r.uniform(1.6, 3.2)) for _ in range(5)]
    for x in range(A, Z + 1):
        for z in range(32):
            if x in (15, 16) and z % 8 in (3, 4, 5): continue                    # the skylights, long without their glass
            if any((x - a) ** 2 + (z - b) ** 2 < c * c + r.uniform(-1, 1) for a, b, c in holes): continue
            p.put(x, TOP + 1, z, "roof_tin_red_slab[type=bottom]", over=False)
    for z in range(1, 32, 4):
        for x in range(A + 1, Z):
            if r.random() < .3 and (x, TOP - 1, z) not in p.cells:
                for k in range(r.randint(1, 3)): p.put(x, TOP - 1 - k, z, "ivy_hanging[facing=south]")
    for z in range(5, 30, 8): p.put(15, TOP - 1, z, f"industrial_lamp[facing={E},state=off]") if (15, TOP - 1, z) not in p.cells else None
    # the gate to the street, and the ladder up its post
    for x in (A, Z): p.fill(x, 1, 30, x, TOP, 30, "weathered_concrete")
    p.fill(A, 7, 31, Z, 9, 31, band); p.fill(A + 1, 8, 31, Z - 1, 8, 31, "mall_cladding_ivory"); p.fill(A, 6, 31, Z, 6, 31, "gantry_steel_truss")
    for x in (A, Z): p.fill(x, 1, 31, x, 6, 31, "weathered_concrete")
    for x in (15, 16): p.put(x, 5, 31, "lantern_red[facing=south,text=1]")
    p.clear(Z, 1, 28, Z, TOP + 1, 29)
    p.ladder(Z, 1, 29, TOP + 1, S)
    # along the lane: cover, and what is left of a market day
    things = ("crate_stack", "planter[facing=west]", "street_bench[facing=east]", "standing_board[facing=south,text=1]", "shopping_cart[facing=east]", "clothing_rack[facing=south]", "display_showcase[facing=south]", "crate_stack")
    order = r.sample(range(len(things)), len(things))
    for i, z in enumerate((3, 6, 10, 13, 17, 20, 23, 26)):
        x = 14 + (i % 2) * 3 if i % 3 else 15
        t = things[order[i]]
        if (x, 1, z) not in p.cells: p.put(x, 1, z, t)
        if t == "crate_stack" and (x, 2, z) not in p.cells and i % 2: p.put(x, 2, z, t)
    p.big(17, 1, 18, "bicycle", W); p.big(13, 1, 17, "drink_machine_red", E); p.big(13, 1, 18, "drink_machine_blue", E); p.put(18, 1, 17, "trash_cage[facing=west]")
    for a, b, c in holes[:2]: p.rubble(int(max(14, a - c)), int(max(1, b - c)), int(min(17, a + c)), int(min(29, b + c)), much=.35, big=.1)
    for x, z in {(int(a), int(b)) for a, b, c in holes}:
        if A < x < Z and (x, 1, z) not in p.cells: p.put(x, 1, z, "roof_debris[facing=south]")
    ivy(p, A, Z, 5, 31, 2, .4)


def places():
    for i in range(2):
        p = Place(f"shops_arcade_{i + 1}", lots=(2, 2), seed=i, about="a covered shopping street between two rows of shops", fronts=False)
        if i == 0:
            cw, ce = (shops_noodles.ramen(4), shops_broken.sweets(4)), (shops_inn.butcher(4), shops_mansion.barber(4))
            west, east = (shops_iron.electrician(4), shops_iron.ironmonger(4)), (shops_chemist.greengrocer(4), shops_chemist.chemist(4))
        else:
            cw, ce = (shops_cafe.cafe(5), shops_chemist.greengrocer(5)), (shops_cafe.tobacco(5), shops_iron.electrician(5))
            west, east = (shops_chemist.chemist(5), shops_iron.ironmonger(5)), (shops_broken.sweets(5), shops_iron.electrician(6))
        for h, at, art in ((cw[1], E, ("  ===GG%=", "  ===GG%=", "  ===XG%=")), (ce[0], W, ("  GGG===", "  GGG%==", "  XXG%=="))):
            h.face(at, "\n".join(art), y=1)
            if len(h.floors) > 2: h.face(at, "   ss ss\n   ss ss", y=h.floors[1] + 2)
        lane(p, west, east, cw, ce, ("mall_cladding_green", "mall_cladding_red")[i], i)
        yield p
