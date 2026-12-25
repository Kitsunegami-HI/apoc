"""A school on four lots: three storeys of class rooms with their windows to the south and the corridor along the north side, a gym beside
the yard, a wall with a gate.

The yard was the last place people were told to come to. In the gym their mats still lie between boards of cardboard; on the roof somebody
kept watch. The second school burnt in its east wing."""
from kits import offices as O
from kits.outskirts import DYING, LEAF, SOIL, green, tree, yard as ground_of
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 1.2, "shops": .5, "homes": 1}

LOOKS = [
    dict(wall="town_plaster_white", roof="roof_tin_red", yard="camp", rooms={1: ("schoolroom", "schoolroom", "books"), 2: ("laboratory", "schoolroom", "store")}),
    dict(wall="weathered_concrete", roof="roof_tin_red", yard="dig", ruin=True, rooms={1: ("schoolroom", "laboratory", "archive"), 2: ("squat", "schoolroom", "stripped")}),
]
X0, X1, Z0, Z1, STOREYS = 3, 30, 2, 12, 3
BOARD = "mall_cladding_green"


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_school_{i + 1}", (2, 2), seed=i, about="a school, its gym and its yard", fronts=False)
        r, wall, n = p.rng, look["wall"], STOREYS
        O.shell(p, X0, Z0, X1, Z1, n, wall, floor="pier_timber_planks", ground="pier_timber_planks", ceiling=O.CEILING)
        if "plaster" in wall: p.wear(X0, 1, Z0, X1, 6 * n, Z1, wall, wall + "_worn", spots=40, size=7)
        p.fill(0, 0, 0, 31, 0, 1, "road_gravel_shoulder"); p.fill(0, 0, 2, 2, 0, 13, "road_gravel_shoulder"); p.fill(31, 0, 2, 31, 0, 13, "road_gravel_shoulder")
        ground_of(p, 0, 13, 31, 30, grass=.1, dirt=.14)
        for k in range(n):
            y = 6 * k + 1
            storey(p, look, k, y)
        fire_stairs(p, n)
        O.mend(p)
        ground(p, look)
        O.unblock(p)
        top(p, look, n)
        gym(p, look)
        yard(p, look)
        if look.get("ruin"):
            y = 6 * n
            O.ruin(p, X1, y, Z1, 8.6, rag=.5, bars=.5)
            p.rubble(24, 7, 29, 11, y=7, much=.5, big=.2); p.rubble(23, 13, 31, 14, much=.8, big=.6)
        p.marker(14, 7, 7, chance=.25)
        O.trim(p, 20)
        yield p


def storey(p, look, k, y):
    """Class, stairs, class, and a smaller room at the east end; the corridor behind all of them."""
    r, wall = p.rng, look["wall"]
    kind = O.GOOD if k < 2 else O.BAD
    if k:
        for x0, x1 in ((4, 10), (17, 23), (25, 29)): O.panes(p, x0, y + 1, Z1, S, x1 - x0 + 1, 3, O.fates(r, 7, kind, 2), "window_sliding")
        O.panes(p, 13, y + 2, Z1, S, 2, 2, O.fates(r, 2, kind), "window_sliding")
        p.fill(X0, y - 1, Z1 + 1, X1, y - 1, Z1 + 1, "weathered_concrete"); p.note("closed", X0, y, Z1 + 1, X1, y + 2, Z1 + 1)
    for x in range(5, 29, 4): O.panes(p, x, y + 1, Z0, N, 3, 2, O.fates(r, 3, kind, 2), "window_sliding")
    # walls: the corridor three wide, dado along it; the boards hang on the east walls of the class rooms
    O.inner(p, 4, 6, 29, 6, y, "town_plaster_white", gaps=((5, "sliding_door_wood:open"), (9, "sliding_door_wood" if k == 1 else "open"), (18, "open"), (22, "sliding_door_wood"), (26, "open")), dado="bunker_dado_concrete")
    p.clear(12, y, 6, 15, y + 3, 6)
    for x in (11, 16, 24): p.fill(x, y, 7, x, y + 3, 11, "town_plaster_white")
    O.stairwell(p, 12, 8, k, k + 1, S, E, wide=2) if k < STOREYS - 1 else None
    for z in (8, 9, 10):
        for h in (1, 2): p.put(11, y + h, z, BOARD) if k else None; p.put(24, y + h, z, BOARD) if k else None
    if k:
        a, b, c_ = look["rooms"][k]
        for what, x0, x1 in ((a, 4, 10), (b, 17, 23), (c_, 25, 29)): O.lay(p, getattr(O, what), x0, 7, x1, 11, y, N, find=1 if what != "stripped" else 0)
        for x in (12, 13): p.back(x, y + 1, 7, W, "military_bulletin_board") if x == 12 else None
    # the corridor: lockers under the windows, taps, a thing in the way here and there for cover
    for x in (5, 6, 9, 13, 14, 21, 22, 25): p.back(x, y, 3, N, "crew_locker" if x == 9 and k == 1 else "steel_bookshelf[condition=empty]") if x not in (13, 14) else p.back(x, y, 3, N, "scrub_sink")
    p.put(17, y, 3, "folding_table[facing=north]"); p.put(18, y, 4, "folding_chair[facing=west]"); p.put(27, y, 3, "crate_stack" if k else "planter[facing=north]"); p.back(29, y, 3, E, "fire_extinguisher")
    for x in (6, 14, 20, 27): p.put(x, y + 3, 4, f"{O.LAMP}[state={'broken' if x == 20 and k == 1 else 'off'}]")
    for x in (7, 11, 16, 20, 24):
        if r.random() < .8: p.put(x, y, 4, f"{r.choice(('scattered_papers', 'leaf_litter', 'broken_glass_debris'))}[facing={r.choice((N, E, S, W))}]")


def fire_stairs(p, n):
    """Steel stairs at the west end, a door from each corridor to them, up to the roof."""
    for k in range(n): p.stairs_u(1, 6 * k + 1, 6, S, W, "steel_stairs", "metal_catwalk")
    for k in range(1, n + 1):
        y = 6 * k
        p.fill(0, y, 4, 2, y, 5, "metal_catwalk")
        for x in (0, 1, 2): p.back(x, y + 1, 4, N, "catwalk_railing")
        for z in (4, 5): p.back(0, y + 1, z, W, "catwalk_railing") if z == 5 else None
        p.back(2, y + 1, 5, S, "catwalk_railing")
    for k in range(n):
        y = 6 * k + 1
        p.clear(X0, y, 4, X0, y + 1, 5); p.door(X0, y, 5, W, "apartment_door", open=k != 1); p.put(X0, y, 4, p.get(X0, y + 2, 4)); p.put(X0, y + 1, 4, p.get(X0, y + 2, 4))
    for y in range(1, 6 * n + 3):
        for z in (6, 7, 8, 9): p.put(2, y, z, "wire_mesh_fence") if y > 2 else None
        for x in (0, 1): p.put(x, y, 10, "wire_mesh_fence")
    p.note("float", 0, 6, 4, 2, 6 * n + 3, 10)


def ground(p, look):
    """The way in at the stairs, shoe shelves on both sides; the staff room west, the nurse and the kitchen east."""
    r, wall = p.rng, look["wall"]
    p.clear(12, 1, Z1, 15, 3, Z1); p.window(12, 1, Z1, S, 4, 3, "shopfront_glass", ["broken", "whole", "whole", "broken"]); p.clear(13, 1, Z1, 14, 2, Z1)
    # under the stairs one cannot pass: the entrance is east of them, in the first bay of the class room there
    p.fill(12, 1, Z1, 15, 3, Z1, wall); O.panes(p, 13, 3, Z1, S, 2, 1, "whole", "window_sliding")
    O.panes(p, 4, 2, Z1, S, 7, 3, O.fates(r, 7, O.GOOD, 2), "window_sliding"); O.panes(p, 25, 2, Z1, S, 5, 3, O.fates(r, 5, O.BAD, 2), "window_sliding")
    p.clear(17, 1, Z1, 23, 4, Z1); O.panes(p, 17, 1, Z1, S, 7, 4, O.fates(r, 7, (("broken", 4), ("whole", 3)), 2), "shopfront_glass"); p.clear(19, 1, Z1, 20, 2, Z1); p.doors(19, 1, Z1, S, "shop_door_glass", open=True); p.clear(22, 1, Z1, 22, 2, Z1)
    for x in range(17, 24): p.put(x, 5, Z1 + 1, "concrete_canopy[facing=south]")
    p.fill(17, 0, 7, 23, 0, 11, "mall_terrazzo_tile"); p.clear(18, 1, 6, 22, 3, 6)
    for x in (17, 21, 23):
        for z in (8, 9, 10): p.put(x, 1, z, f"shoe_rack[facing={W if x == 23 else E}]" if z == 9 and x != 21 else f"steel_bookshelf[condition=empty,facing={W if x == 23 else E}]"); p.put(x, 2, z, f"steel_bookshelf[condition=empty,facing={W if x == 23 else E}]")
    p.put(19, 1, 9, "scattered_papers[facing=south]"); p.put(20, 1, 7, "leaf_litter[facing=south]"); p.put(19, 4, 9, f"{O.LAMP}[state=broken]")
    O.lay(p, O.islands, 4, 7, 10, 11, 1, N, find=1); O.lay(p, O.canteen, 25, 7, 29, 11, 1, N, find=1)


def top(p, look, n):
    wall, y = look["wall"], 6 * n
    O.parapet(p, X0, Z0, X1, Z1, y + 1, wall, rail=None)
    p.clear(X0, y + 1, 4, X0, y + 2, 5)
    for x in range(X0, X1 + 1):         # the fence that kept the children in
        for z in (Z0, Z1): p.put(x, y + 2, z, "wire_mesh_fence"); p.put(x, y + 3, z, "wire_mesh_fence")
    for z in range(Z0 + 1, Z1): p.put(X1, y + 2, z, "wire_mesh_fence"); p.put(X1, y + 3, z, "wire_mesh_fence")
    p.big(20, y + 1, 4, "rooftop_water_tank", S); p.big(23, y + 1, 4, "rooftop_water_tank", S); p.put(12, y + 1, 5, "roof_vent"); p.put(27, y + 1, 9, "roof_vent"); p.put(16, y + 1, 4, "broadcast_speaker[facing=south]")
    p.put(8, y + 1, 10, "sandbag[facing=south,layers=3]"); p.put(9, y + 1, 10, "sandbag[facing=south,layers=3]"); p.put(10, y + 1, 10, "sandbag[facing=south,layers=3]"); p.put(9, y + 1, 9, "folding_chair[facing=south]"); p.put(7, y + 1, 9, "water_jerrycan")
    # a sheet of tin over the lookout, the clock under it on the front
    p.fill(12, y + 1, Z1, 15, y + 5, Z1, wall)
    p.fill(13, y + 2, Z1, 14, y + 3, Z1, "mall_cladding_ivory"); p.back(13, y + 3, Z1 + 1, N, "downpipe"); p.back(14, y + 2, Z1 + 1, N, "guard_pipe"); p.note("float", 13, y + 2, Z1 + 1, 14, y + 3, Z1 + 1)


def gym(p, look):
    """One room as high as two storeys under a tin roof, a stage at its north end, the mats of those who slept there."""
    r = p.rng
    x0, x1, z0, z1 = 19, 30, 15, 29
    p.fill(x0, 0, z0, x1, 0, z1, "pier_timber_planks"); p.ring(x0, z0, x1, z1, 1, 7, "weathered_concrete"); p.ring(x0, z0, x1, z1, 4, 7, "town_corrugated_rust" if look.get("ruin") else "mall_cladding_ivory")
    skin = "mall_cladding_ivory" if not look.get("ruin") else "town_corrugated_rust"
    for x in range(x0 - 1, x1 + 2):          # a low roof: half a step up for every one across
        d = min(x - x0 + 1, x1 + 1 - x)
        for z in range(z0 - 1, z1 + 2):
            p.put(x, 8 + d // 2, z, f"{look['roof']}_slab[type={'top' if d % 2 else 'bottom'}]")
            if d > 1 and d % 2 == 0: p.put(x, 7 + d // 2, z, f"{look['roof']}_slab[type=top]") if z0 < z < z1 else None
        if x0 <= x <= x1 and d > 1:
            for z in (z0, z1): p.fill(x, 8, z, x, 7 + d // 2, z, skin)
    for z in range(z0 + 3, z1, 4): p.fill(x0 + 1, 7, z, x1 - 1, 7, z, "gantry_steel_truss")
    p.note("closed", x0, 7, z0, x1, 12, z1); p.ring(x0, z0, x0, z1, 1, 1, "weathered_concrete")
    for x in (x0, x1): p.note("closed", x, 2, z0, x, 7, z1)
    for z in (z0, z1): p.note("closed", x0, 3, z, x1, 7, z)
    for z in (17, 21, 25): O.panes(p, x0, 5, z, W, 3, 2, O.fates(r, 3, O.BAD), "window_sliding"); O.panes(p, x1, 5, z, E, 3, 2, O.fates(r, 3, O.BAD), "window_sliding")
    O.panes(p, 23, 5, z1, S, 4, 2, O.fates(r, 4, O.BAD), "window_sliding")
    p.clear(x0, 1, 21, x0, 2, 22)
    p.clear(24, 1, z0, 25, 2, z0); p.clear(24, 1, z1, 25, 2, z1); p.doors(24, 1, z1, S, "shop_door_glass", open=True)
    p.fill(24, 0, 13, 25, 0, 14, "weathered_concrete"); p.fill(23, 4, 13, 26, 4, 14, "roof_tin_red_slab[type=bottom]"); p.note("closed", 23, 5, 13, 26, 6, 14)
    for z in (13, 14):
        for x in (23, 26): p.fill(x, 1, z, x, 3, z, "steel_post[axis=y]") if z == 14 else None
    # the mats, each on its square between boards of cardboard; a way down the middle
    for n, z in enumerate((17, 20, 23, 26)):
        for x, f in ((20, E), (28, W)):
            roll = r.random()
            if roll < .4: p.big(x if f == E else x, 1, z, "futon", N)
            elif roll < .8: p.put(x + (f == W), 1, z, f"sleeping_bag[facing={f}]")
            p.put(x + 1, 1, z + 2, "cubicle_partition[facing=north]"); p.put(x, 1, z + 2, "cubicle_partition[facing=north]") if r.random() < .7 else None
            if r.random() < .5: p.put(x + 2 if f == E else x - 1, 1, z + 1, r.choice(("paper_box_stack[facing=east]", "folding_chair[facing=east]", "water_jerrycan", "floor_cushion")))
    p.put(22, 1, 18, "cardboard_boxes[facing=south]"); p.put(29, 1, 24, "transit_case[facing=west]"); p.back(20, 1, 28, W, "crew_locker"); p.put(27, 1, 28, "folding_table[facing=north]"); p.put(28, 1, 28, "folding_table[facing=north]"); p.put(28, 2, 28, "crt_monitor[facing=north]"); p.put(24, 1, 20, "field_stove[facing=south,state=off]"); p.put(25, 1, 24, "scattered_papers[facing=east]"); p.put(23, 1, 25, "leaf_litter[facing=south]"); p.put(26, 1, 17, "trash_bags[facing=south]"); p.put(24, 1, 27, "crate_stack"); p.put(26, 1, 22, "crate_stack")


def yard(p, look):
    """Wall and gate to the road, the track, a frame for climbing, trees gone wild; tents or the holes that were dug at the end."""
    r = p.rng
    for x in range(0, 32):
        if 6 <= x <= 10: continue
        p.fill(x, 1, 30, x, 2, 30, "town_block_wall")
    for x in (5, 11): p.fill(x, 1, 30, x, 3, 30, "weathered_concrete"); p.put(x, 4, 30, "parapet_cap[facing=south]")
    p.note("closed", 12, 3, 30, 31, 7, 30); p.back(11, 2, 31, N, "military_bulletin_board"); p.big(13, 2, 31, "name_board[of=school]", S); p.put(6, 1, 30, "traffic_barrier[facing=south]")
    p.fill(6, 0, 30, 10, 0, 30, "sidewalk_paver"); p.note("closed", 0, 3, 13, 0, 5, 30); p.fill(0, 1, 13, 0, 2, 29, "town_block_wall"); p.clear(0, 1, 20, 0, 2, 21)
    for x, z, h, bare in ((2, 27, 5, .1), (16, 17, 6, .1), (2, 15, 5, .1)): tree(p, x, z, h, 2, LEAF if z > 15 else DYING, bare)
    if look["yard"] == "camp":
        for x0, z0 in ((3, 18), (3, 23)):
            p.fill(x0, 1, z0, x0 + 4, 3, z0, "military_tent_wall"); p.fill(x0, 1, z0 + 3, x0 + 4, 3, z0 + 3, "military_tent_wall"); p.fill(x0, 1, z0, x0, 3, z0 + 3, "military_tent_wall"); p.fill(x0, 4, z0, x0 + 4, 4, z0 + 3, "military_tent_roof"); p.clear(x0 + 2, 1, z0 + 3, x0 + 2, 2, z0 + 3); p.note("closed", x0, 5, z0, x0 + 4, 6, z0 + 3)
        p.put(4, 1, 19, "field_stretcher[facing=east]"); p.put(6, 1, 19, "ration_box"); p.put(4, 1, 25, "steel_footlocker[facing=east]"); p.put(4, 1, 24, "sleeping_bag[facing=east]"); p.put(6, 1, 24, "sleeping_bag[facing=east]")
        p.big(12, 1, 18, "kei_truck", S); p.put(10, 1, 22, "folding_table[facing=north]"); p.put(11, 1, 22, "folding_table[facing=north]"); p.put(12, 1, 22, "folding_table[facing=north]"); p.put(11, 1, 23, "field_stove[facing=south,state=off]"); p.put(13, 1, 23, "water_jerrycan"); p.put(14, 1, 24, "supply_pallet"); p.put(10, 1, 26, "sandbag[facing=south,layers=3]"); p.put(11, 1, 26, "sandbag[facing=south,layers=3]"); p.put(12, 1, 26, "sandbag[facing=south,layers=2]"); p.put(8, 1, 28, "caution_a_frame[facing=south]"); p.put(15, 1, 14, "field_generator[facing=south,state=broken]")
    else:
        # a row of mounds, the truck that brought the earth, lamps for the work at night
        for z in (18, 21, 24):
            for x in range(4, 10):
                p.put(x, 1, z, SOIL if 4 < x < 9 or r.random() < .5 else None)
        p.fill(4, 0, 26, 9, 0, 27, SOIL); p.big(12, 1, 20, "kei_truck", N); p.put(11, 1, 18, "floodlight[facing=west,state=off]"); p.put(11, 1, 26, "floodlight[facing=west,state=off]"); p.put(13, 1, 26, "body_bag[facing=north]"); p.put(14, 1, 26, "body_bag[facing=north]"); p.put(16, 1, 25, "body_bag[facing=north]"); p.put(12, 1, 17, "field_generator[facing=south,state=broken]"); p.put(8, 1, 28, "traffic_barrier[facing=south]"); p.put(3, 1, 16, "crate_stack"); p.put(15, 1, 14, "trash_bags[facing=south]")
    green(p, 1, 14, 18, 29, much=.16)
