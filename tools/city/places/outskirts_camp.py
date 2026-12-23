"""A park where people waited to be taken away: tents in rows round the old tree, a mess under tarpaulin, a water tower, the coach that
brought the last of them. Every tent has been lived in by somebody else."""
from kits.outskirts import DYING, LEAF, PINE, SOIL, fence, flip, green, litter, patch, tent, tree, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 2, "shops": 1, "centre": 2, "edge": 2}


def cabins(c, x, z, n):
    """Lavatories one was glad of: boxes of blue sheet, one by one."""
    for i in range(n):
        a = x + 2 * i
        c.fill(a, 0, z, a + 2, 0, z + 2, "weathered_concrete"); c.ring(a, z, a + 2, z + 2, 1, 2, "mall_cladding_blue"); c.fill(a, 3, z, a + 2, 3, z + 2, "mall_terrazzo_slab[type=bottom]")
        c.door(a + 1, 1, z + 2, S, "apartment_door", "left", i % 2 == 0); c.put(a + 1, 1, z + 1, "barracks_toilet[facing=south]")


def bed(c, x, z, f=S):
    c.put(x, 1, z, f"sleeping_bag[facing={f}]")


def camp(i):
    c = Canvas(32, 32, f"camp {i}")
    r = c.rng
    yard(c, 0, 0, 31, 30, grass=.55, dirt=.2); c.fill(0, 0, 31, 31, 0, 31, "sidewalk_paver")
    # the park it was: paved walks from the street to the tree, a low wall round it with wire put on it later
    c.fill(14, 0, 18, 17, 0, 30, "sidewalk_paver"); c.fill(11, 0, 11, 20, 0, 20, "sidewalk_paver"); c.fill(0, 0, 15, 31, 0, 16, "sidewalk_paver")
    for x, z in ((15, 24), (12, 13), (19, 18), (5, 15), (26, 16)): patch(c, x, z, 7, "road_gravel_shoulder", ("sidewalk_paver",), (0, 0, 31, 30))
    for a in ((0, 0, 31, 0), (0, 1, 0, 14), (0, 17, 0, 30), (31, 1, 31, 14), (31, 17, 31, 30), (1, 30, 12, 30), (19, 30, 30, 30)):
        fence(c, *a, 1, "town_block_wall")
        for x in range(a[0], a[2] + 1):
            for z in range(a[1], a[3] + 1): c.fill(x, 2, z, x, 3, z, "wire_mesh_fence") if z > 14 or (x + z * 3) % 13 not in (4, 5) else None
    for x in (13, 18): c.fill(x, 1, 30, x, 3, 30, "weathered_concrete")
    # the old tree in its ring, what people pinned up under it
    c.ring(13, 13, 18, 18, 1, 1, "town_block_wall"); c.fill(14, 0, 14, 17, 0, 17, SOIL); c.clear(15, 1, 13, 16, 1, 13); c.clear(15, 1, 18, 16, 1, 18)
    for x, z in ((15, 15), (16, 15), (15, 16), (16, 16)): c.fill(x, 1, z, x, 7, z, "town_trunk[axis=y]")
    tree(c, 15, 15, 8, 5, LEAF, .15)
    for x, z in ((3, 1), (28, 2), (29, 21), (2, 28), (21, 1)): tree(c, x, z, r.randint(4, 6), 2, r.choice((LEAF, LEAF, LEAF, PINE, DYING)), .1)
    c.put(14, 1, 19, "quarantine_notice_board[facing=south]"); c.put(17, 1, 19, "military_bulletin_board[facing=south]"); c.put(12, 1, 19, "street_bench[facing=south]"); c.put(19, 1, 19, "street_bench[facing=south]")
    # three tents a side, yellow and green, every one with another household's things
    army, civil = ("military_tent_wall", "military_tent_roof"), ("quarantine_tarp", "quarantine_tarp_roof")
    for n, (x0, z0, kind) in enumerate(((2, 4, civil), (2, 10, army), (2, 18, civil), (23, 4, army), (23, 10, civil), (22, 18, army))):
        side, d = (E, x0 + 6) if x0 < 16 else (W, x0)
        tent(c, x0, z0, x0 + 6, z0 + 4, *kind, door=[(side, z0 + 2), (side, z0 + 3)] if n % 3 == 0 else [(side, z0 + 2)], torn=(0, 2, 1, 4, 0, 2)[n])
        far = x0 + 1 if x0 < 16 else x0 + 5
        k = 1 if x0 < 16 else -1
        if n in (0, 4): bed(c, far, z0 + 1); bed(c, far + 2 * k, z0 + 1); bed(c, far, z0 + 3); c.put(far + 3 * k, 1, z0 + 1, "cardboard_boxes[facing=south]"); c.put(far + k, 1, z0 + 1, "paper_box_stack[facing=south]"); c.put(far + 2 * k, 1, z0 + 3, "folding_chair[facing=north]")
        elif n in (1, 5):
            for z in (z0 + 1, z0 + 2): c.put(far, 1, z, "bunk_bed_frame[facing=south]"); c.put(far + 2 * k, 1, z, "bunk_bed_frame[facing=south]")
            c.put(far + k, 1, z0 + 1, "steel_footlocker[facing=south]"); c.put(far + 3 * k, 1, z0 + 1, "field_stove[facing=south,state=off]"); c.put(far, 1, z0 + 3, "clothing_rack[facing=north]")
        elif n == 2: c.put(far, 1, z0 + 1, "low_table[facing=south]"); c.put(far + k, 1, z0 + 1, "tv_old[facing=south]"); bed(c, far, z0 + 3); bed(c, far + k, z0 + 3); c.put(far + 3 * k, 1, z0 + 1, "shoe_rack[facing=south]"); c.put(far + 3 * k, 1, z0 + 3, "crate_stack")
        else:
            for z in (z0 + 1, z0 + 2): c.put(far, 1, z, "field_stretcher[facing=south]"); c.put(far - 2, 1, z, "field_stretcher[facing=south]")
            c.put(far - 1, 1, z0 + 1, "iv_stand[facing=south]"); c.put(far - 3, 1, z0 + 1, "transit_case[facing=south]"); c.put(far - 1, 1, z0 + 3, "medical_screen[facing=north]"); c.put(far, 1, z0 + 3, "biohazard_bin[facing=west]")
    # the mess: tarpaulin on posts, tables, a counter with nothing on it
    for x in (11, 15, 20):
        for z in (2, 9): c.fill(x, 1, z, x, 2, z, "timber_post[axis=y]")
    c.fill(11, 3, 2, 20, 3, 9, "quarantine_tarp_roof[facing=south]"); c.fill(12, 0, 3, 19, 0, 8, "pier_timber_planks")
    for x, z in ((17, 6), (18, 6), (12, 9), (13, 3)): c.put(x, 3, z, None)
    for x in (13, 14, 15): c.put(x, 1, 3, "canteen_counter[facing=south]")
    c.put(17, 1, 3, "field_stove[facing=south,state=broken]"); c.put(18, 1, 3, "ration_box[facing=south]"); c.put(12, 1, 3, "water_dispenser_military[facing=south]")
    for z in (6, 8):
        for x in (13, 14, 17): c.put(x, 1, z, "mess_table[facing=south]")
        c.put(13, 1, z - 1, "mess_bench[facing=north]"); c.put(17, 1, z - 1, "mess_bench[facing=north]")
    c.put(15, 1, 8, "folding_chair[facing=west]"); c.put(18, 1, 8, "folding_chair[facing=south]")
    # water on a tower, lavatories, the light and its machine, washing, rubbish nobody came for
    for x in (22, 25):
        for z in (25, 28): c.fill(x, 1, z, x, 5, z, "gantry_steel_truss")
    c.fill(22, 6, 25, 25, 6, 28, "metal_catwalk[facing=north]"); c.big(23, 7, 26, "rooftop_water_tank", S)
    for y in range(1, 7): c.back(25, y, 24, S, "caged_ladder")
    cabins(c, 26, 25, 2); c.put(20, 1, 25, "field_generator[facing=south,state=broken]"); c.put(20, 1, 27, "floodlight[facing=north,state=broken]"); c.put(10, 1, 16, "floodlight[facing=east,state=off]")
    for x, z in ((11, 22), (12, 22), (9, 5), (21, 12)): c.put(x, 1, z, "laundry_rack[facing=south]")
    for x, z in ((20, 29), (21, 29), (30, 24)): c.put(x, 1, z, "trash_bags[facing=north]" if x == 20 else "crate_stack")
    c.big(3, 1, 25, "bus_wreck", E); c.put(12, 1, 27, "cardboard_boxes[facing=east]"); c.put(12, 1, 26, "wheelchair[facing=east]"); c.put(10, 1, 10, "water_jerrycan[facing=south]"); c.put(21, 1, 6, "water_jerrycan[facing=south]"); c.put(10, 1, 11, "crate_stack")
    # the gate: a table where one gave one's name
    c.put(13, 1, 28, "folding_table[facing=south]"); c.put(13, 1, 27, "folding_chair[facing=south]"); c.put(18, 1, 28, "traffic_barrier[facing=west]"); c.put(16, 1, 29, "jersey_barrier[facing=south]"); c.put(18, 1, 27, "sandbag[damaged=false,facing=west,layers=2]"); c.put(18, 1, 26, "sandbag[damaged=true,facing=west,layers=3]")
    # and where those went who did not wait long enough
    for x in (24, 26, 28): c.put(x, 1, 2, "body_bag[facing=south]")
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = camp(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_camp_{i + 1}", lots=(2, 2), seed=i, about="tents of people who waited in a park", fronts=False)
        p.paste(c, 0, 0, 0)
        p.marker(*((19, 1, 12) if turn else (12, 1, 12)), chance=.25)
        litter(p, 0, 0, 31, 30, much=.05); green(p, 0, 0, 31, 30, much=.3, tall=.15)
        yield p
