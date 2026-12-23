"""Fields behind the last houses: greenhouses with their film in rags, a leaning shed of tin, a barn with a loft, rows gone to weed."""
from kits.outskirts import SOIL, fence, flip, green, holes, lean, litter, patch, tree, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 4, "edge": 9}


def greenhouse(c, x, z0, z1, gone=(), beds=SOIL):
    """Hoops five wide from z0 to z1, open at both ends; inside a way between two beds. Hoops in `gone` have fallen."""
    r = c.rng
    c.fill(x, 0, z0, x + 4, 0, z1, beds); c.fill(x + 2, 0, z0, x + 2, 0, z1, "road_gravel_shoulder")
    for z in range(z0, z1 + 1):
        if z in gone:
            if r.random() < .6: c.put(x + r.choice((0, 4)), 1, z, f"rebar_burst[facing={r.choice((E, W))}]")
        else: c.big(x, 1, z, "greenhouse_hoop", S)
        for i in (1, 3):
            if (x + i, 1, z) in c.cells or r.random() > .75: continue
            if r.random() < .3 and (x + i, 2, z) not in c.cells: c.big(x + i, 1, z, "silver_grass", r.choice((N, S)))
            else: c.put(x + i, 1, z, "shrub" if r.random() < .3 else f"weeds[variant={r.randrange(4)}]")


def shed(c, x0, z0, x1, z1, wall="town_corrugated_rust", high=3):
    """Tin on posts under a lean roof that rises to its open side, the south. What a farmer throws in it."""
    c.fill(x0, 0, z0, x1, 0, z1, SOIL)
    top = lean(c, x0, z0, x1, z1, high + 1, S)
    c.ring(x0, z0, x1, z1, 1, high, wall); c.clear(x0 + 1, 1, z1, x1 - 1, high, z1); c.clear(x0, 2, z0 + 1, x0, 3, z0 + 1)
    for z in range(z0, z1 + 1):
        for x in (x0, x1): c.fill(x, high + 1, z, x, top, z, wall, over=False) if z - z0 > 1 else None
    for x in (x0, x1): c.fill(x, 1, z1, x, top - 1, z1, "pier_piling[axis=y]")
    c.fill(x0 + 1, top - 1, z1, x1 - 1, top - 1, z1, "pier_piling[axis=x]")


def rows(c, x0, z0, x1, z1, step=2):
    """Beds one deep with a furrow between, some of what grew there come up by itself."""
    r = c.rng
    for z in range(z0, z1 + 1, step):
        for x in range(x0, x1 + 1):
            c.put(x, 0, z, SOIL)
            k = r.random()
            if k < .5 and (x, 1, z) not in c.cells: c.put(x, 1, z, r.choice(("shrub", "weeds[variant=3]", "weeds[variant=0]", "weeds[variant=1]", "weeds[variant=2]")))


def barn(c, x0, z0, wall="town_wood_siding", roof="roof_tile_grey"):
    """Seven by seven, boards over a plinth of blocks, a tiled roof; tools below, a loft of boxes in the roof with a hatch to the street."""
    x1, z1 = x0 + 6, z0 + 6
    c.fill(x0, 0, z0, x1, 0, z1, "weathered_concrete"); c.ring(x0, z0, x1, z1, 1, 5, wall); c.ring(x0, z0, x1, z1, 1, 1, "town_block_wall")
    c.gable_roof(x0, z0, x1, z1, 6, "z", roof, end=wall)
    c.fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, "pier_timber_planks"); c.fill(x0, 5, z1, x1, 5, z1, "pier_timber_planks")
    # the front: sliding doors under a lean-to, firewood beside them, the hatch over it
    c.doors(x0 + 1, 1, z1, S, "sliding_door_wood", open=True); c.window(x0 + 4, 2, z1, S, 2, 1, "window_frosted", ["broken", "whole"])
    for x in range(x0, x1 + 1): c.put(x, 4, z1 + 1, f"{roof}_stairs[facing=north]")
    for x in (x0, x1): c.fill(x, 1, z1 + 1, x, 3, z1 + 1, "pier_piling[axis=y]")
    c.put(x0 + 3, 1, z1 + 1, "wood_debris[facing=south]"); c.put(x0 + 5, 1, z1 + 1, "crate_stack")
    c.clear(x0 + 2, 6, z1, x0 + 4, 7, z1); c.fill(x0 + 2, 6, z1, x0 + 2, 7, z1, wall); c.back(x0 + 3, 6, z1, S, "balcony_railing"); c.back(x0 + 4, 6, z1, S, "balcony_railing")
    c.window(x0, 3, z0 + 3, W, 2, 1, "window_frosted", ["broken", "whole"]); c.window(x0 + 3, 7, z0, N, 1, 1, "window_frosted", "broken"); c.window(x1, 3, z0 + 3, E, 2, 1, "window_frosted", ["whole", "broken"])
    c.door(x1, 1, z0 + 2, E, "apartment_door", "left")
    # up along the back wall
    c.stairs(x0 + 5, 1, z0 + 1, W, 4, block="dark_oak_stairs", under="pier_timber_planks"); c.clear(x0 + 1, 5, z0 + 1, x0 + 4, 5, z0 + 1); c.put(x0 + 1, 4, z0 + 1, "pier_timber_planks")
    c.put(x0 + 1, 1, z0 + 1, "oil_drum"); c.put(x0 + 1, 5, z0 + 2, "dark_oak_stairs[facing=south]"); c.clear(x0 + 1, 6, z0 + 2, x0 + 2, 7, z0 + 2)
    c.put(x0 + 4, 1, z0 + 2, "hardware_shelf[condition=stocked,facing=south]"); c.back(x0 + 1, 1, z0 + 4, W, "workbench_vise"); c.back(x0 + 5, 1, z0 + 5, E, "crate_stack"); c.put(x0 + 2, 1, z0 + 2, "roof_debris[facing=south]")
    c.put(x0 + 4, 6, z0 + 2, "crate_stack"); c.put(x0 + 4, 6, z0 + 3, "cardboard_boxes[facing=west]"); c.put(x0 + 2, 6, z0 + 5, "paper_box_stack[facing=east]")


def ground(c):
    yard(c, 0, 0, 15, 14, grass=.18, dirt=.14); c.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")


def two_houses(c, i):
    """Greenhouses either side of a cart track, the shed at its end."""
    ground(c); patch(c, 7, 13, 26, "road_cracked", ("road_gravel_shoulder", "grass_block", SOIL), (6, 0, 9, 14))
    greenhouse(c, 0, 3, 13, gone=(5, 6, 7) if i else (5, 11)); greenhouse(c, 11, 1, 9, gone=(4,) if i else (2, 3, 7))
    shed(c, 6, 1, 9, 4)
    c.put(8, 1, 2, "crate_stack"); c.put(7, 1, 2, "industrial_shelf[condition=stocked,facing=south]"); c.put(8, 2, 2, "cardboard_boxes[facing=south]")
    c.big(12, 1, 10, "kei_truck", W); c.put(10, 1, 6, "oil_drum"); c.put(10, 1, 7, "crate_stack"); c.put(5, 1, 5, "wood_debris[facing=east]")
    c.put(2, 1, 5, "cardboard_boxes[facing=south]"); c.put(13, 1, 3, "crate_stack"); c.put(5, 1, 12, "crate_stack"); c.put(5, 2, 12, "crate_stack"); c.put(6, 1, 12, "wood_debris[facing=south]")
    fence(c, 10, 14, 15, 14, 1, "guard_pipe[facing=south]"); c.put(3, 1, 14, "standing_board[facing=south]")
    c.put(10, 1, 1, "washing_machine[facing=south]")


def with_barn(c, i):
    """A barn at the street, rows behind it and one greenhouse lying down."""
    ground(c); barn(c, 1, 6, roof=("roof_tile_grey", "roof_tin_red")[i])
    greenhouse(c, 10, 2, 11, gone=(5, 6, 7) if i else (3, 6))
    rows(c, 1, 1, 7, 5)
    c.big(9, 1, 12, "kei_truck", W) if i == 0 else c.big(10, 1, 12, "kei_van", E)
    c.put(8, 1, 7, "oil_drum"); c.put(8, 1, 8, "oil_drum"); c.put(9, 1, 1, "crate_stack");
    c.put(12, 1, 6, "mechanical_parts_crate[facing=south]"); c.put(8, 1, 13, "trash_bags[facing=south]")
    tree(c, 0, 3, 4, 2, bare=.1) if i else None


def places():
    for n, (make, i, turn) in enumerate(((two_houses, 0, False), (with_barn, 0, False), (two_houses, 1, True), (with_barn, 1, True))):
        c = Canvas(16, 16, f"fields {n}")
        make(c, i)
        if turn: c = flip(c)
        p = Place(f"outskirts_fields_{n + 1}", seed=n, about="greenhouses, a shed, a barn, rows gone to weed", fronts=False)
        p.paste(c, 0, 0, 0)
        if make is with_barn: holes(p, 0, 0, 15, 15, 6, 14, n=2, size=4)
        litter(p, 0, 7, 15, 13); green(p, 0, 0, 15, 14, much=.45)
        yield p
