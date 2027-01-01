"""What stands where between the footbridge and the safehouse: the second stretch of the street. x 101-118 are the flats and the way round behind them, 119-183 the shops, the clinic and the
police box over the road from it, 184-206 the dike, 207-216 the river, 217-266 the fields and the safehouse.

The rows across the street are those of layout.py. The clinic and the safehouse are the scripts' of tools/structures, block for block but for what is said here."""
from __future__ import annotations

import random

import bank
import houses
from scene import B, E, FIRST, N, S, SOFT, VOID, W, WIDE, stone, strewn, weed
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
    b.put(116, 2, 34, "mailbox_bank[facing=east]") if B.is_full(b.at(115, 2, 34) or "air") else None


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
    b.mark(*at(3, 1, 9), "guard", "west")
    b.mark(165, 1, 55, "yard", "west")


def yard(b):
    x0, z0, x1, z1 = POUND
    r = b.rng
    for x in range(x0, x1 + 1):
        for z in range(50, z1 + 2):
            b.put(x, 0, z, "road_gravel_shoulder" if r.random() < .5 else r.choice(("town_turf", "town_soil", "weathered_concrete")))
        for z in (z1 + 1,):
            for y in (1, 2):
                b.put(x, y, z, "town_block_wall")
            b.put(x, 3, z, "wire_mesh_fence")
        for z in (50,):
            for y in (1, 2, 3):
                b.put(x, y, z, "town_corrugated_rust" if x % 7 else "town_corrugated_blue")
    for z in range(50, z1 + 2):
        for y in (1, 2, 3):
            b.put(x1 + 1, y, z, "town_block_wall")
    for z in range(51, z1 + 1):                                         # the fence across it, torn open
        if z not in (54, 55, 56):
            for y in (1, 2):
                b.put(160, y, z, "wire_mesh_fence")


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
    """Straw stacked round a pole, as it was done before there were machines; the rain has had most of it."""
    y = bank.heights()[0][x, z] + 1
    for k in range(3):
        b.put(x, y + k, z, "timber_post[axis=y]")
    for dx, dz in B.STEP.values():
        b.put(x + dx, y + 1, z + dz, None); b.put(x + dx, y, z + dz, "tall_dry_grass")
    for dx in (-1, 1):
        for dz in (-1, 1):
            b.put(x + dx, y + 1, z + dz, None); b.put(x + dx, y, z + dz, f"loose_hay[facing={b.rng.choice(B.SIDES)}]" if b.rng.random() < .6 else f"dry_grass[facing={b.rng.choice(B.SIDES)}]")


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
    for x, z in ((226, 30), (229, 38), (247, 62), (226, 62)):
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
    for x in (246, 247):                                                # the lane goes on to the gate; its bright squares of gravel are for the open country
        for z in range(40, 50):
            b.put(x, 0, z, "road_gravel_shoulder" if b.rng.random() < .6 else b.rng.choice(("town_soil", "town_turf")))
    b.mark(249, 1, 44, "shelter", "east")
    b.mark(251, 1, 46, "camp", "west")                                  # under the porch, beside the door
    b.mark(257, 1, 45, "generator", "north")
    b.mark(260, 7, 45, "pad", "west")
    b.mark(228, 1, 44, "gateway", "east")
    b.mark(177, 1, 44, "far_road", "west")


def inside(x, z):
    """Where one may be from the footbridge on."""
    x0, z0, x1, z1 = POUND
    return (26 <= z <= 60 and x <= 192 or 22 <= z < 26 and x <= 118 or 15 <= z < 26 and 137 <= x <= 166 or 49 <= z <= z1 and x0 <= x <= x1
            or 34 <= z <= 56 and 192 < x <= bank.TOP[1] or 43 <= z <= 46 and bank.TOP[1] < x <= 218 or x > 218 and bank.margin().get((x, z), 0) >= 2)


def shut(x, z):
    """From which height on a column is walled up though it lies inside, None for the others: nobody gets over the footbridge, over the roof of the flats or from the open lot to the lane behind them."""
    if x == 102 and 34 <= z <= 60:
        return 1
    if x == 102 and 26 <= z < 34:
        return 13
    return 3 if x == 100 and 22 <= z < 26 else None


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
    steps(b)
    crossing(b)
    safehouse(b)
    b.mark(112, 5, 30, "flat", "east")
    b.mark(112, 1, 30, "pit", "north")
    from layout import box, tidy
    box(b, 113, 1, 32, "north", "supply", "splints")
    tidy(b, 102)
    farm(b)
    bank.grass(b); bank.reeds(b)
    bank.wood(b)
    bank.undergrowth(b)
    out_of_reach(b)
