"""What stands where between the footbridge and the safehouse: the second stretch of the street. x 101-118 are the flats and the way round behind them, 119-183 the shops, the clinic and the
police box over the road from it, 184-206 the dike, 207-216 the river, 217-266 the fields and the safehouse.

The rows across the street are those of layout.py. The clinic and the safehouse are the scripts' of tools/structures, block for block but for what is said here."""
from __future__ import annotations

import math
import random

import bank
import houses
from scene import B, E, FIRST, N, S, SOFT, VOID, W, WIDE, weed
from streets import frontage

SOUTH = 49
CLINIC = (135, 20)                       # its cell (0, 0); its front is in line with the houses, and its porch and its drive are the pavement and the near lane of the street
GUARD = 136                             # the lot of the police box
POUND = (152, 53, 171, 63)               # the yard behind it, where the three come in


def street(b):
    """The ground of it: pavements, lines, gutters."""
    r = b.rng
    for x in range(FIRST, 186):
        for z in (*range(37, 41), 48, 49):
            b.put(x, 0, z, "sidewalk_paver" if r.random() < .84 else r.choice(("weathered_concrete", "road_gravel_shoulder")))
    for x in range(FIRST, bank.END + 1):
        for z, f in ((42, S), (46, N)):
            if r.random() < .82:
                b.put(x, 0, z, f"road_line_edge[facing={f}]")
    for x in range(120, bank.END - 2, 7):
        b.put(x, 0, 40, "gutter_grate[facing=north]"); b.put(x + 3, 0, 48, "gutter_grate[facing=south]")
    b.road |= {(x, z) for x in range(FIRST, bank.END + 1) for z in range(41, 48)}


def lots(b):
    for p, x in houses.north_east():
        b.place(p, x, 22)
    for p, x in houses.south_east():
        b.place(p, x, SOUTH, turn=2)


# ---------------------------------------------------------------- behind the flats

def lane(b):
    """Out by the back door of the sealed flat, along the foot of the hill and round the east end of the house. Over the way there the tenants had put a roof for their bicycles: from the
    window over it one gets down on to that as well."""
    r = b.rng
    for x in range(101, 119):
        for z in range(22, 26):
            b.put(x, 0, z, "gutter_grate[facing=south]" if z == 22 else "weathered_concrete" if r.random() < .55 else "road_gravel_shoulder" if r.random() < .7 else "town_turf")
    for x in range(116, 119):
        for z in range(26, 37):
            b.put(x, 0, z, "sidewalk_paver" if x == 117 and r.random() < .8 else "road_gravel_shoulder" if r.random() < .7 else "town_turf")
    b.put(110, 4, 25, "concrete_canopy[facing=north]"); b.put(110, 3, 25, "industrial_lamp[facing=east,state=on]")
    for x, y, z, what in ((109, 1, 25, "trash_bags[facing=north]"), (112, 1, 25, "ac_outdoor_unit[facing=north]"), (113, 1, 25, "gas_meter[facing=north]"), (114, 1, 25, "oil_drum"), (107, 1, 25, "washing_machine[facing=north]"),
                          (106, 1, 25, "crate_stack"), (105, 1, 25, "wood_debris[facing=north]"), (103, 1, 25, "planter[facing=north]"), (102, 1, 23, "shrub"), (104, 1, 22, "shrub"), (108, 2, 25, "electric_meter[facing=north]"),
                          (111, 1, 22, "crate_stack"), (112, 1, 22, "wood_debris[facing=south]"), (115, 1, 22, "trash_cage[facing=south]"), (117, 1, 22, "oil_drum"), (118, 1, 23, "shrub"), (118, 1, 25, "paper_box_stack[facing=west]"),
                          (109, 1, 23, "fallen_door[facing=east]"), (113, 1, 23, "scattered_papers[facing=north]")):
        b.put(x, y, z, what, over=False)
    for x in (104, 115):
        for y in range(1, 12):
            b.put(x, y, 25, "downpipe[facing=north]", over=False)
    for x, y in ((106, 7), (113, 6), (110, 10)):
        b.put(x, y, 25, "window_box_ac[facing=north]", over=False)
    for z in range(22, 26):                                             # nobody goes on behind the shops
        for y in (1, 2, 3):
            b.put(119, y, z, "town_corrugated_rust" if z % 3 else "town_corrugated_blue")
    # the roof over the bicycles, under the window of the flat; crates at its end
    for x in range(116, 119):
        for z in range(28, 33):
            if (x, z) != (118, 31):
                b.put(x, 3, z, "roof_tin_red_slab[type=top]")
    for z in (28, 32):
        for y in (1, 2):
            b.put(118, y, z, "steel_post")
    b.big(118, 1, 29, "bicycle", E); b.put(118, 1, 31, "trash_bags[facing=west]")
    b.put(118, 1, 33, "crate_stack"); b.put(118, 2, 33, "crate_stack"); b.put(118, 1, 34, "crate_stack")
    for y in range(1, 12):                                              # and what hangs on the end wall of the flats
        b.put(116, y, 27, "downpipe[facing=east]", over=False)
    for y, z, what in ((2, 33, "gas_meter"), (2, 32, "gas_meter"), (7, 32, "window_box_ac"), (9, 28, "wall_vent"), (10, 31, "window_box_ac"), (5, 33, "electric_meter")):
        b.put(116, y, z, f"{what}[facing=east]", over=False)
    for z, long in ((28, 2), (29, 4), (30, 3), (31, 1), (33, 5)):
        for y in range(12, 12 - long, -1):
            b.put(116, y, z, "ivy[west=true]", over=False)


def bridge_foot(b):
    """The stair of the footbridge on this side stands; somebody has shut it with the same tin as the road."""
    for x, z in ((110, 35), (110, 36), (109, 37), (108, 37), (107, 37), (110, 37)):
        for y in (1, 2, 3):
            if b.name(x, y, z) in (None, *SOFT):
                b.put(x, y, z, "town_corrugated_rust" if x % 2 else "town_corrugated_blue")
    b.put(111, 1, 38, "traffic_barrier[facing=east]"); b.put(112, 1, 41, "traffic_cone")
    for x in range(111, 116):                                           # the flats' garden to the street
        b.put(x, 0, 36, "weathered_concrete"); b.put(x, 1, 36, "town_block_wall"); b.put(x, 2, 36, "garden_hedge" if x != 113 else "town_block_wall")
        for z in (34, 35):
            b.put(x, 0, z, "town_turf")


# ---------------------------------------------------------------- the clinic

def clinic(b):
    """As it stands in the open country, its yard given up for the street: what is under its front is the pavement, the ambulance stands in the near lane."""
    import build_clinic
    built = build_clinic.build_variant("woodland")
    x0, z0 = CLINIC
    b.fill(x0 + 1, 1, z0 - 4, x0 + 31, 12, z0 + 16, VOID)
    b.put_down(built, x0, 0, z0, only=lambda x, y, z, name: y > 0 or z <= 16 and 2 <= x <= 31 and name.startswith("apoc_facility:"))
    at = lambda x, y, z: (x0 + x, y, z0 + z)
    from layout import box
    b.put(*at(4, 2, 9), "paper_box_stack[facing=south]")                # a corner behind the counter one would not get out of
    b.mark(*at(20, 1, 19), "clinic", "west")
    b.set(*at(16, 2, 12), VOID)
    b.mark(*at(16, 2, 12), "lobby", "north")
    b.mark(*at(18, 3, 14), "window", "south")
    box(b, *at(16, 2, 10), "south", "supply", "dressings")
    box(b, *at(19, 3, 10), "south", "first_aid", "burn_dressings")
    b.mark(*at(16, 2, 17), "porch", "south")
    b.set(*at(24, 2, 12), "apoc_medical:surgery_bed", {"facing": "west", "part": "head"})
    b.set(*at(25, 2, 12), "apoc_medical:surgery_bed", {"facing": "west", "part": "foot"})
    box(b, *at(26, 2, 12), "north", "supply", "surgery_kit")


# ---------------------------------------------------------------- the police box

def guard(b):
    """The police box over the road from the clinic, which the guards of the quarantine had for their duty room. Behind it, beside the street, a yard with a fence across it."""
    x0, z0, x1, z1 = POUND
    at = lambda x, y, z: (GUARD + 15 - x, y, SOUTH + 15 - z)            # by the lot's own count: it is turned round
    b.fill(*at(1, 1, 10), *at(7, 5, 10), VOID)                          # one room, not two
    for y in (1, 2):
        b.put(*at(0, y, 9), None)
    for c in ((1, 1, 9), (3, 1, 9), (4, 1, 9), (4, 3, 11), (2, 2, 11)):
        b.put(*at(*c), None)
    b.put(144, 2, 54, "briefing_board[facing=east]"); b.put(150, 3, 53, "bunker_wall_clock[state=off,facing=west]")
    b.put(x0, 1, 56, "fallen_door[facing=east]")
    for x, z, what in ((149, 54, "blood_decal[amount=2]"), (150, 55, "blood_decal[amount=1]"), (150, 56, "sleeping_bag[facing=west]"), (150, 54, "ration_box[facing=west]"), (145, 55, "folding_table[facing=north]"), (145, 54, "folding_chair[facing=south]"),
                       (146, 56, "crate_stack"), (147, 53, "scattered_papers[facing=north]")):
        b.put(x, 1, z, what, over=False)
    b.put(145, 2, 55, "radio_station[facing=north,state=off]", over=False)
    b.mark(*at(3, 1, 9), "guard", "west")
    b.mark(165, 1, 55, "yard", "west")


def yard(b):
    """Cars that were taken off the street and never fetched. The hill has come down on its far corner, over the wall: that is where the three come in."""
    x0, z0, x1, z1 = POUND
    r = b.rng
    for x in range(x0, x1 + 1):
        for z in range(50, z1 + 2):
            b.put(x, 0, z, "road_gravel_shoulder")
        for y in (1, 2):
            b.put(x, y, z1 + 1, "town_block_wall")
        b.put(x, 3, z1 + 1, "wire_mesh_fence")
        for y in (1, 2, 3):
            b.put(x, y, 50, "town_corrugated_rust" if x % 7 else "town_corrugated_blue")
    for _ in range(16):
        x, z = r.randint(x0, x1), r.randint(51, z1)
        b.blot(x, z, r.randint(4, 11), r.choice(("town_turf", "town_turf", "town_soil", "weathered_concrete")), ("road_gravel_shoulder",), y=0)
    for z in range(50, z1 + 2):
        for y in (1, 2, 3):
            b.put(x1 + 1, y, z, "town_block_wall" if y < 3 else "wire_mesh_fence")
    for z in range(51, z1 + 1):                                         # the fence across it, torn open
        if z not in (54, 55, 56, 57):
            for y in (1, 2):
                b.put(160, y, z, "wire_mesh_fence")
    b.put(160, 1, 53, "rebar_burst[facing=south]"); b.put(161, 1, 57, "wood_debris[facing=west]")
    b.big(155, 1, 61, "kei_car", W); b.big(153, 1, 58, "kei_truck", S); b.big(162, 1, 60, "sedan_wreck", E); b.big(156, 1, 51, "kei_van", E)
    for x, y, z, what in ((152, 1, 51, "crate_stack"), (152, 1, 53, "trash_bags[facing=east]"), (153, 1, 51, "oil_drum"), (161, 1, 52, "oil_drum"), (162, 1, 51, "crate_stack"), (163, 1, 51, "crate_stack"), (162, 2, 51, "paper_box_stack[facing=south]"),
                          (152, 2, 57, "electric_meter[facing=east]"), (160, 1, 58, "traffic_cone"), (159, 1, 60, "traffic_barrier[facing=north]"), (164, 1, 52, "wood_debris[facing=south]"), (169, 1, 52, "cable_reel[facing=south]"),
                          (157, 1, 58, "scattered_papers[facing=north]"), (161, 1, 62, "washing_machine[facing=east]")):
        b.put(x, y, z, what, over=False)
    # the slip: earth and the wall it pushed in
    for x in range(165, 174):
        for z in range(57, 67):
            h = round(4.4 - .62 * math.hypot(x - 171.5, (z - 64) * .9) + 1.2 * (bank.waves(181, x, z, 3) - .5))
            for y in range(1, h + 1):
                if b.name(x, y, z) in (None, *SOFT, "town_block_wall", "wire_mesh_fence"):
                    b.put(x, y, z, "slip_earth" if y == h or r.random() < .8 else "rough_rock")
            if h > 0 and b.name(x, h + 1, z) in (None, "wire_mesh_fence", "town_block_wall"):
                b.put(x, h + 1, z, None)
                if r.random() < .5:
                    b.put(x, h + 1, z, f"stone_rubble[facing={r.choice(B.SIDES)}]" if r.random() < .45 else weed(r))
    for x, z, what in ((167, 59, "concrete_rubble[size=large,facing=west]"), (166, 60, "concrete_rubble[size=medium,facing=north]"), (168, 58, "concrete_rubble[size=medium,facing=west]"), (165, 58, "concrete_rubble[size=small,facing=south]")):
        y = next(y for y in range(1, 6) if b.name(x, y, z) in (None, *SOFT, "stone_rubble"))
        b.put(x, y, z, what)
    # to the street a hoarding stands over the tin, and a tree nobody cut
    for x in (155, 160):
        for y in range(1, 9):
            if b.name(x, y, 52) in (None, *SOFT):
                b.put(x, y, 52, "steel_post")
    for x in range(156, 160):
        for y in range(4, 9):
            b.put(x, y, 51, "town_corrugated_rust")
    b.big(156, 4, 50, "wall_advert_soy", N)
    b.tree(168, 1, 54, "broadleaf", 6, 8, leaf="town_leaves") or b.tree(169, 1, 55, "broadleaf", 6, 8, leaf="town_leaves")
    for x in range(x0, x1 + 1):
        for z in range(51, z1 + 1):
            if b.name(x, 1, z) is None and b.name(x, 0, z) and r.random() < (.2 if 53 < z < 58 else .45):
                b.put(x, 1, z, weed(r))


# ---------------------------------------------------------------- what stands about in the street

def strip(b, side, x0, draw, seed):
    from layout import strip as lay
    lay(b, side, x0, draw, seed)


def furnish(b):
    """From the footbridge to the clinic: the last bus stopped at the post there, and what people had carried to it stands along it in a row."""
    from layout import lamp
    for i, x in enumerate((128, 144, 160, 176)):
        b.pole(x, 40, E, 1, transformer=i == 1, sheet=(3, 0, 2, 0)[i])
    b.wires(FIRST, 176, 40, 10)
    lamp(b, 121, 48, N); lamp(b, 138, 48, N); lamp(b, 170, 40, S)
    # before the inn and the barber's
    strip(b, "s", 104, lambda s: (frontage.machines(s, 8, 11, 2), frontage.show(s, 13, 15)), "stay")
    b.put(113, 1, 48, "standing_board[facing=north,text=1]", over=False); b.put(116, 1, 48, "planter[facing=north]", over=False); b.put(117, 1, 48, "planter[facing=north]", over=False); b.big(108, 1, 40, "bicycle", S, over=False)
    # before the pachinko hall: its flags, where the bicycles of those within stood
    strip(b, "s", 120, lambda s: frontage.bikes(s, 0, 3), "balls")
    for x in (125, 130):
        b.big(x, 1, 48, "nobori[text=0]", N, over=False)
    b.put(127, 1, 49, "street_bench[facing=north]", over=False); b.put(128, 1, 49, "street_bench[facing=north]", over=False); b.put(132, 1, 49, "trash_bags[facing=north]", over=False)
    # the house that burnt, shut off; the chemist's
    for x in (119, 120, 121, 122, 123):
        b.put(x, 1, 39 if x < 123 else 38, "traffic_barrier[facing=south]", over=False)
    b.put(124, 1, 38, "traffic_cone", over=False); b.put(122, 1, 37, "wood_debris[facing=south]", over=False); b.put(125, 1, 37, "roof_debris[facing=south]", over=False)
    strip(b, "n", 119, lambda s: frontage.show(s, 0, 3), "cures")
    b.put(130, 1, 37, "standing_board[facing=south,text=2]", over=False); b.put(133, 1, 37, "post_box[facing=south]", over=False); b.big(127, 1, 38, "bicycle", S, over=False)
    # the bus and the post of the quarantine
    b.big(124, 1, 45, "bus_wreck", E)
    things = ("travel_bag", "rucksack", "travel_bag", "bedding", "satchel", "travel_bag", "rucksack", "bedding")
    for i, what in enumerate(things):
        b.put(125 + i, 1, 44, f"left_behind[thing={what},facing={N if i % 3 else W}]")
    b.put(130, 1, 43, "left_behind[thing=doll,facing=north]")
    for z in (41, 45):
        for y in range(1, 6):
            b.put(134, y, z, "gantry_steel_truss")
    for z in range(41, 46):
        b.put(134, 6, z, "gantry_steel_truss")
    b.big(134, 5, 42, "checkpoint_sign", W)
    b.put(134, 1, 43, "barrier_gate[facing=west,open=true]"); b.put(134, 1, 42, "barrier_gate_pole[facing=west,open=true]")
    for x, z in ((134, 46), (134, 47), (133, 48), (135, 40)):
        b.put(x, 1, z, "jersey_barrier[facing=west]", over=False)
    for x, z, f, n in ((135, 46, W, 3), (135, 47, W, 3), (136, 47, S, 2), (135, 45, W, 1)):
        b.put(x, 1, z, f"sandbag[facing={f},layers={n}]", over=False)
    b.put(136, 1, 41, "floodlight[facing=west,state=broken]"); b.put(133, 1, 43, "scattered_papers[facing=east]")
    # past the clinic
    b.big(168, 1, 46, "kei_car", W); b.big(159, 1, 46, "sedan_wreck", E); b.put(165, 1, 47, "traffic_cone"); b.put(157, 1, 47, "traffic_cone")
    b.heap(141, 47, 1, .3); b.heap(173, 47, 1, .2)


def queue(b):
    """Before the clinic they waited on chairs, out to the corner. Nine are left of it, and what was under them."""
    for i, x in enumerate((138, 139, 140, 141, 142, 143, 145, 146, 147)):
        b.put(x, 1, 37, f"folding_chair[facing={S if i not in (3, 7) else W}]", over=False)
    for x, what in ((139, "left_behind[thing=blanket,facing=south]"), (142, "left_behind[thing=flask,facing=south]"), (146, "left_behind[thing=small_trainers,facing=south]")):
        b.put(x, 1, 38, what, over=False)
    for x, z, what in ((156, 37, "planter[facing=south]"), (157, 37, "planter[facing=south]"), (162, 37, "biohazard_bin[facing=south]"), (163, 37, "trash_bags[facing=south]"), (148, 41, "traffic_cone")):
        b.put(x, 1, z, what, over=False)
    # the gaps beside it: to its yard on the one hand, on the other shut
    for z in range(27, 37):
        for y in (1, 2):
            b.put(167, y, z, "town_block_wall")
    for x in range(135, 137):
        for z in range(22, 37):
            b.put(x, 0, z, "road_gravel_shoulder" if b.rng.random() < .6 else "town_turf")
    for z in range(22, 26):
        for y in (1, 2, 3):
            b.put(134, y, z, "town_corrugated_rust" if z % 3 else "town_corrugated_blue"); b.put(168, y, z, "town_corrugated_rust" if (z + 1) % 3 else "town_corrugated_blue")
    b.put(135, 1, 33, "crate_stack"); b.put(135, 1, 31, "shrub"); b.put(136, 1, 24, "shrub"); b.big(135, 1, 27, "bicycle", E)


def garden(b):
    """Behind the clinic: where the sheets were hung out to dry. Five lines of them, and the seat of whoever had the night."""
    r = b.rng
    x0, z0, x1, z1 = bank.YARD
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            b.put(x, 0, z, "town_turf" if r.random() < .75 else r.choice(("road_gravel_shoulder", "town_soil")))
    for x in range(142, 160):
        b.put(x, 0, 21, "sidewalk_paver" if r.random() < .8 else "town_turf")
    for x in (148, 151, 154):
        for z in (17, 19):
            if (x, z) != (151, 19):
                b.put(x, 1, z, "laundry_rack[facing=south]"); b.put(x + 1, 1, z, "laundry_rack[facing=south]")
    b.put(144, 1, 20, "street_bench[facing=north]"); b.put(145, 1, 20, "mall_trash_bin[facing=north]"); b.put(143, 1, 20, "left_behind[thing=lantern,facing=north]")
    b.put(160, 1, 20, "trailer_generator[facing=south,state=off]"); b.put(161, 1, 20, "fuel_jerrycan[facing=south]"); b.put(162, 1, 21, "fuel_jerrycan[facing=west]"); b.put(164, 1, 18, "oil_drum"); b.put(165, 1, 18, "crate_stack"); b.put(165, 1, 17, "supply_pallet[facing=west]")
    b.put(150, 1, 21, "clothes_basket[facing=south]"); b.put(138, 1, 16, "wood_debris[facing=south]"); b.put(137, 1, 20, "biohazard_bin[facing=east]"); b.put(137, 1, 19, "trash_cage[facing=east]")
    b.tree(141, 1, 17, "broadleaf", 6, 8, leaf="town_leaves") or b.tree(142, 1, 17, "broadleaf", 6, 8, leaf="town_leaves")
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if b.name(x, 1, z) is None and r.random() < (.1 if z > 19 else .42):
                b.big(x, 1, z, "silver_grass", r.choice(B.SIDES)) if r.random() < .08 and z < 18 else b.put(x, 1, z, weed(r))


def grove(b):
    """Where the street ends, at the foot of the dike: an old cedar with a rope round it, a god's house under it, a seat. Here one gets one's breath."""
    r = b.rng
    for x in range(173, 186):
        for z in range(50, 65):
            far = math.hypot(x - 180, z - 56)
            b.put(x, 0, z, "moss_ground" if far < 5 + 2 * bank.waves(183, x, z, 4) else "town_turf" if r.random() < .8 else "town_soil")
    b.great(179, 1, 55, bodies=2, roped=0, crown=8, bare=11, own=3, facing="west", long=5.5)
    b.big(174, 1, 58, "hokora", N); b.big(177, 1, 51, "stone_lantern", N); b.big(173, 1, 56, "jizo[figure=cap]", E); b.big(173, 1, 55, "jizo[figure=moss]", E); b.put(174, 1, 55, "offering_set[kind=tangerines,facing=east]")
    b.put(174, 1, 51, "street_bench[facing=north]"); b.put(173, 1, 51, "street_bench[facing=north]"); b.put(174, 1, 52, "left_behind[thing=flask,facing=north]")
    for z in range(50, 58):                                             # the way to it
        for x in (175, 176):
            b.put(x, 0, z, "flagstone_path")
    for x in range(178, 186):                                           # an old hedge keeps it from the road, as far as the steps
        b.put(x, 1, 50, "garden_hedge"); b.put(x, 2, 50, "garden_hedge") if x % 4 else None
    for x in range(173, 186):
        for z in range(51, 65):
            if b.name(x, 1, z) is None and r.random() < .5:
                b.put(x, 1, z, f"leaf_litter[facing={r.choice(B.SIDES)}]" if r.random() < .3 else f"fern[facing={r.choice(B.SIDES)}]" if r.random() < .35 else weed(r))
    # over the road: the hedge and the tree of the last house have grown across the pavement
    for x in range(178, 186):
        for z in (37, 38, 39, 40):
            b.put(x, 0, z, "town_turf" if r.random() < .7 else "sidewalk_paver")
        b.put(x, 1, 39 if x < 183 else 40, "garden_hedge"); b.put(x, 2, 39 if x < 183 else 40, "garden_hedge") if x % 5 else None
    b.tree(181, 1, 37, "broadleaf", 7, 9, leaf="town_leaves")
    for x in range(180, 184):                                           # the last of the asphalt is under leaves and moss
        for z in range(41, 48):
            k = r.random()
            b.put(x, 0, z, "road_cracked" if k < .5 else "road_gravel_shoulder" if k < .75 else "moss_ground" if z in (41, 47) else "asphalt_road")
            if b.name(x, 1, z) is None and r.random() < .5:
                b.put(x, 1, z, f"{'leaf_litter' if r.random() < .6 else 'moss_carpet_patch'}[facing={r.choice(B.SIDES)}]")
    for z in (41, 47):
        b.put(181, 1, z, "warning_post")


# ---------------------------------------------------------------- up the dike, over the river

def steps(b):
    """Seven steps between walls of stone, trees over them; down again on the other side to a bridge without much of a rail."""
    zs = list(bank.STEPS)
    for z in (zs[0] - 1, *zs, zs[-1] + 1):
        side = z in (zs[0] - 1, zs[-1] + 1)
        for k, x in enumerate((184, 185, 186, 187, 188, 189, 190, 191, 192)):
            h = (1, 2, 3, 4, 4, 4, 5, 6, 7)[k]
            for y in range(1, 9):
                b.put(x, y, z, None)
            for y in range(0, h):
                b.put(x, y, z, "dry_stone_wall" if side else "shrine_stone")
            if side:
                b.put(x, h, z, "dry_stone_wall")
            else:
                b.put(x, h, z, "shrine_stone" if k in (4, 5) else "shrine_stone_stairs[facing=east]")
    for z in range(42, 48):
        side = z in (42, 47)
        for k, x in enumerate(range(bank.DOWN[0], bank.DOWN[1] + 1)):
            h = bank.CREST - k
            for y in range(h, 9):
                b.put(x, y, z, None)
            for y in range(1, h):
                b.put(x, y, z, "weathered_concrete")
            b.put(x, h, z, "weathered_concrete" if side else "weathered_concrete_stairs[facing=west]")
    b.mark(196, 8, 44, "dike", "east")


def crest(b):
    """On the dike: a seat that looks over the river, a rail along the edge, the track shut to both sides with wire; and on its slope to the town the trees that hang over the steps."""
    for z in range(33, 58):
        if z not in range(41, 49):
            b.put(197, 8, z, "guard_pipe[facing=west]")
    for z in (33, 57):
        for x in range(192, 198):
            for y in (8, 9):
                b.put(x, y, z, "wire_mesh_fence")
    b.put(196, 8, 39, "street_bench[facing=east]"); b.put(196, 8, 38, "street_bench[facing=east]"); b.big(193, 8, 51, "bicycle", E)
    b.put(194, 8, 34, "traffic_barrier[facing=south]"); b.put(195, 8, 56, "traffic_barrier[facing=north]")
    for x, z, kind, least, most in ((188, 39, "broadleaf", 7, 8), (189, 49, "broadleaf", 7, 8), (187, 34, "cedar", 13, 16), (190, 30, "broadleaf", 6, 8), (188, 53, "cedar", 13, 16), (190, 57, "broadleaf", 6, 8), (187, 62, "cedar", 13, 17), (188, 25, "cedar", 13, 17), (190, 20, "broadleaf", 6, 9), (189, 68, "broadleaf", 6, 9), (194, 31, "broadleaf", 6, 7)):
        y = bank.heights()[0][x, z] + 1
        b.tree(x, y, z, kind, least, most, leaf="town_leaves_pine" if kind == "cedar" else "town_leaves")
    for x in range(183, 199):                                           # nothing of it where one walks
        for z in range(42, 46):
            feet = next((y for y in range(8, 0, -1) if b.name(x, y - 1, z) and not b.name(x, y - 1, z).endswith(("leaves", "branch"))), 1)
            for y in range(feet, feet + 4):
                if (b.name(x, y, z) or "").endswith(("leaves", "leaves_pine", "branch")):
                    b.put(x, y, z, None)


def crossing(b):
    """The bridge to the fields: a slab on two piers, pipes for rails."""
    for x in range(bank.DOWN[1] + 1, bank.LEVEE[1] + 1):
        for z in range(42, 48):
            b.put(x, bank.BERM, z, "weathered_concrete")
            if bank.RIVER[0] <= x <= bank.RIVER[1]:
                b.put(x, bank.BERM - 1, z, "highway_girder" if z in (42, 47) else "highway_soffit")
        for z, f in ((42, S), (47, N)):
            b.put(x, bank.BERM + 1, z, f"guard_pipe[facing={f}]")
    for x in (210, 213):
        for z in (43, 44, 45, 46):
            for y in range(bank.BED, bank.BERM - 1):
                b.put(x, y, z, "weathered_concrete")
    for z in bank.ROAD:
        b.put(219, 1, z, "weathered_concrete_stairs[facing=west]")


# ---------------------------------------------------------------- the fields, the safehouse

def stack(b, x, z):
    """Straw stacked round a pole under a cap of bark, as it was done before there were machines. The straw has sunk; moss has the cap."""
    r, y = b.rng, bank.heights()[0][x, z] + 1
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            if math.hypot(dx, dz) < 3.3 and bank.margin().get((x + dx, z + dz), 0) > 2:
                h = bank.heights()[0][x + dx, z + dz] + 1
                b.put(x + dx, h, z + dz, f"loose_hay[facing={r.choice(B.SIDES)}]" if r.random() < .45 else None); b.put(x + dx, h + 1, z + dz, None)
                b.kept.add((x + dx, z + dz))
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            if dx or dz:
                b.put(x + dx, y, z + dz, "tall_dry_grass")
                b.put(x + dx, y + 2, z + dz, f"bark_roof_stairs[facing={(W if dx > 0 else E) if dx and not dz or dx and dx == dz else N if dz > 0 else S}]")
    for k, what in enumerate(("heavy_timber[axis=y]", "heavy_timber[axis=y]", "heavy_timber[axis=y]", "bark_roof_slab[type=bottom]", "timber_post[axis=y]")):
        b.put(x, y + k, z, what)


def farm(b):
    """What one passes on the lane, and what stands further off: the field god at the bridge, a little truck with its load still on it, the shed where the rice was threshed, a barn by the wood,
    one field that somebody set a scarecrow in when all the others had gone. Poles carry the line to the safehouse."""
    from lib.canvas import Canvas
    from places.outskirts_fields import barn, greenhouse, shed
    r, tops = b.rng, bank.heights()[0]
    b.big(220, 1, 42, "jizo[figure=field_god]", S); b.put(221, 1, 42, "offering_set[kind=flowers,facing=south]"); b.put(222, 1, 42, "stone_rubble[size=small,facing=south]")
    b.big(231, 1, 42, "kei_truck", E)
    for x, y, z, what in ((230, 1, 43, "crate_stack"), (229, 1, 42, "rice_sack[layers=1,facing=east]"), (235, 1, 42, "clothes_basket[facing=north]"), (236, 1, 43, "scattered_papers[facing=east]")):
        b.put(x, y, z, what)
    hut = Canvas(7, 6, "the shed on the lane")
    shed(hut, 1, 0, 5, 4, "town_corrugated_rust", 3)
    for x, z, what in ((2, 1, "rice_sack[layers=3,facing=south]"), (3, 1, "rice_sack[layers=2,facing=south]"), (4, 1, "crate_stack"), (2, 2, "industrial_toolbox[facing=east]"), (4, 2, "oil_drum"), (3, 2, "loose_hay[facing=east]"), (3, 3, "loose_hay[facing=north]")):
        hut.put(x, 1, z, what)
    hut.put(4, 2, 1, "paper_box_stack[facing=south]")
    for x in range(235, 242):                                           # it stands on ground heaped up to the lane's height
        for z in range(50, 56):
            b.put(x, 0, z, "town_soil"); b.put(x, 1, z, None); b.put(x, 2, z, None)
    b.lay(hut, 235, 0, 50, 2)
    for x in (238, 239):
        b.put(x, 0, bank.DITCH, "pier_timber_planks")
    house = Canvas(16, 16, "the barn by the wood")
    house.fill(0, 0, 0, 15, 0, 15, "town_soil")
    barn(house, 1, 1)
    x0, z0 = 237, 14
    for x in range(x0, x0 + 9):
        for z in range(z0, z0 + 11):
            for y in range(2, 12):
                b.put(x, y, z, None)
            b.put(x, 1, z, "town_turf" if r.random() < .6 else "town_soil")
    b.lay(house.cut(0, 0, 8, 9), x0, 1, z0)
    glass = Canvas(5, 11, "the greenhouse")
    greenhouse(glass, 0, 0, 10, gone=(3, 4, 8))
    for x in range(252, 257):
        for z in range(63, 74):
            h = tops[x, z]
            for y in range(h + 1, h + 4):
                b.put(x, y, z, None)
            if h < 0:
                b.put(x, 0, z, "town_soil")
    b.lay(glass, 252, 0, 63)
    for x, z in ((227, 38), (233, 62), (248, 61)):
        stack(b, x, z)
    for k, what in enumerate(("timber_post[axis=y]", "timber_post[axis=x]", "left_behind[thing=sun_hat,facing=south]")):
        b.put(236, k, 30, what)
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1)):  # round it the field is bare: it is the one that was dug last
        b.put(236 + dx, 0, 30 + dz, None)
    for x in (224, 240, 256):
        h = tops[x, 57]
        b.pole(x, 57, E, h + 1, high=10 - h, transformer=x == 256)
    b.wires(221, 256, 57, 10)


def safehouse(b):
    """With its gate to the west, where the road comes from. All its machines as they are: the generator off, and whole, so that to start it is enough to lay hands on it."""
    import build_safehouse
    built = build_safehouse.build_variant("woodland")
    for (x, y, z), (name, props) in {(7, 6, 11): ("apoc_raid:pickup_beacon", {"safehouse": "true"}), (7, 1, 15): ("apoc_ark:warehouse_cabinet", {"facing": "north"}), (8, 1, 15): ("apoc_ark:delivery_machine", {"facing": "north"}),
                                     (10, 1, 10): ("apoc_medical:folding_surgery_bed", {"facing": "north", "part": "foot"}), (10, 1, 9): ("apoc_medical:folding_surgery_bed", {"facing": "north", "part": "head"})}.items():
        built.cells[x, y, z] = (name, props, None)                      # what its pool puts there of other mods (worldgen/processor_list/safehouse.json)
    x0, y0, z0 = bank.SAFE
    b.fill(x0, 1, z0, x0 + 20, 26, z0 + 22, VOID)
    b.put_down(built, x0, y0, z0, turn=3, only=lambda x, y, z, name: y > 0 or z > 1)
    for x in range(246, 267):                                           # the lane goes on to the gate and round the house: the game's own gravel and dirt are for the open country
        for z in range(30, 53):
            if x < 248 or b.get(x, 0, z)[0] in ("minecraft:dirt_path", "minecraft:coarse_dirt", "minecraft:gravel"):
                b.put(x, 0, z, "road_gravel_shoulder" if b.rng.random() < (.85 if z in (44, 45) and x < 252 else .6) else b.rng.choice(("town_soil", "town_turf")))
    b.mark(249, 1, 44, "shelter", "east")
    b.mark(251, 1, 46, "camp", "west")                                  # under the porch, beside the door
    b.mark(257, 1, 45, "generator", "north")
    b.mark(260, 7, 45, "pad", "west")
    b.mark(228, 1, 44, "gateway", "east")
    b.mark(177, 1, 44, "far_road", "west")


def inside(x, z):
    """Where one may be from the footbridge on."""
    x0, z0, x1, z1 = POUND
    return (26 <= z <= 60 and x <= 192 or 22 <= z < 26 and x <= 118 or 15 <= z < 26 and 135 <= x <= 167 or 49 <= z <= z1 and x0 <= x <= x1
            or 34 <= z <= 56 and 192 < x <= bank.TOP[1] or 43 <= z <= 46 and bank.TOP[1] < x <= 218 or x > 218 and bank.margin().get((x, z), 0) >= 2)


def shut(x, z):
    """From which height on a column is walled up though it lies inside, None for the others: nobody gets over the footbridge, over the roof of the flats or from the open lot to the lane behind them."""
    if x == 102 and 34 <= z <= 60:
        return 1
    if x == 102 and 26 <= z < 34:
        return 13
    return 3 if x == 100 and 22 <= z < 26 else None


def wear(b):
    """As in layout.age."""
    from layout import cracks, green, verges
    cells, floor = sorted(c for c in b.road if c[0] >= FIRST), lambda x, z: 0
    cracks(b, cells, floor)
    for x, z in ((119, 43), (139, 45), (164, 43)):
        b.put(x, 0, z, "road_manhole")
    green(b, cells, floor)
    verges(b, FIRST, 178)


def out_of_reach(b):
    """One climbs by ivy: none of it hangs as low as one's hands, but for what is over the water."""
    for (x, cy, z), (name, _, _) in list(b.cells.items()):
        if x > 101 and name.endswith((":ivy", ":ivy_hanging")) and 1 <= cy + b.low <= 3:
            b.cells[x, cy, z] = (VOID, {}, None)


def build(b):
    b.rng, b.east = random.Random("the road"), WIDE
    bank.ground(b)
    street(b)
    lots(b)
    lane(b)
    bridge_foot(b)
    clinic(b)
    guard(b)
    yard(b)
    queue(b)
    garden(b)
    furnish(b)
    grove(b)
    steps(b)
    crest(b)
    crossing(b)
    safehouse(b)
    b.mark(112, 5, 30, "flat", "east")
    b.mark(112, 1, 30, "pit", "north")
    from layout import box, tidy
    box(b, 113, 1, 32, "north", "supply", "splints")
    tidy(b, 102)
    wear(b)
    farm(b)
    bank.grass(b); bank.reeds(b)
    bank.wood(b)
    bank.undergrowth(b)
    out_of_reach(b)
