"""A timber dealer's: boards and beams stood on end in a tall open shed, logs in a heap before it, a wooden office with a room over it."""
from kits.outskirts import SOIL, fence, flip, green, holes, litter, pile, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 3, "shops": 1, "edge": 5}
BOARDS = ("pier_piling[axis=y]", "town_wood_siding", "pier_timber_planks", "pier_timber_planks", "pier_piling[axis=y]")


def timber(i):
    c = Canvas(16, 16, f"timber {i}")
    r, wall = c.rng, ("town_corrugated_rust", "town_wood_siding")[i]
    yard(c, 0, 0, 15, 14, grass=.25, dirt=.2); c.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
    # the tall shed, open to the street, its boards on end between posts, a gallery over them along the front of the back wall
    c.fill(0, 0, 1, 9, 0, 7, SOIL); c.fill(0, 1, 1, 9, 8, 1, wall); c.fill(0, 1, 1, 0, 8, 7, wall)
    for x in (3, 6, 9): c.fill(x, 1, 7, x, 8, 7, "timber_post[axis=y]"); c.fill(x, 1, 2, x, 8, 2, "timber_post[axis=y]"); c.fill(x, 8, 3, x, 8, 6, "timber_post[axis=z]")
    for x in (1, 2, 4, 5, 7, 8): c.put(x, 8, 7, "timber_post[axis=x]")
    c.fill(0, 9, 1, 9, 9, 8, "roof_tin_red_slab[type=bottom]"); c.fill(0, 8, 8, 9, 8, 8, "roof_tin_red_slab[type=top]")
    for x in range(1, 9):
        if x in (3, 6): continue
        for z in (2, 3):
            if r.random() < (.95 if z == 2 else .6): c.fill(x, 1, z, x, r.randint(3, 6), z, r.choice(BOARDS))
    c.note("closed", 1, 4, 2, 8, 8, 3)
    c.fill(4, 1, 5, 5, 1, 5, "conveyor_belt[facing=east]"); c.put(7, 1, 5, "workbench_vise[facing=south]"); c.put(8, 1, 5, "wood_debris[facing=south]"); c.back(1, 1, 5, W, "hardware_shelf[condition=stocked]"); c.put(2, 1, 6, "wood_debris[facing=west]")
    # the office: one room with a counter, a flight up to where the old man slept; a way out of it onto the stacks
    c.fill(10, 0, 2, 15, 0, 9, "weathered_concrete"); c.ring(10, 2, 15, 9, 1, 8, "town_wood_siding"); c.ring(10, 2, 15, 9, 1, 1, "town_block_wall"); c.fill(11, 4, 3, 14, 4, 8, "pier_timber_planks")
    c.gable_roof(10, 2, 15, 9, 9, "z" if i == 0 else "x", ("roof_tile_grey", "roof_tin_red")[i], end="town_wood_siding"); c.fill(10, 4, 9, 15, 4, 9, "pier_timber_planks")
    c.clear(11, 1, 9, 12, 2, 9); c.doors(11, 1, 9, S, "sliding_door_wood", open=True); c.window(13, 2, 9, S, 2, 1, "window_sliding", ["broken", "whole"]); c.window(11, 6, 9, S, 3, 2, "window_sliding", ["whole", "broken", "whole"])
    for x in range(10, 16): c.put(x, 4, 10, f"{('roof_tile_grey', 'roof_tin_red')[i]}_slab[type=top]")
    c.stairs(14, 1, 7, N, 4, block="town_wood_stairs", under=None); c.window(12, 6, 2, N, 2, 1, "window_frosted", ["broken", "whole"]); c.window(15, 2, 7, E, 1, 1, "window_frosted", "whole")
    c.door(12, 1, 2, N, "apartment_door", "left"); c.door(10, 5, 5, W, "apartment_door", "right", True)
    c.fill(7, 4, 4, 9, 4, 6, "pier_timber_planks"); c.back(9, 5, 6, S, "balcony_railing"); c.back(8, 5, 6, S, "balcony_railing"); c.back(7, 5, 6, S, "balcony_railing"); c.put(7, 5, 4, "crate_stack"); c.clear(7, 5, 3, 8, 6, 3)
    c.put(12, 1, 6, "office_desk[facing=south]"); c.put(13, 1, 6, "steel_bookshelf[condition=stocked,facing=south]"); c.back(11, 1, 4, W, "magazine_rack") if i else c.back(11, 1, 4, W, "shoe_rack"); c.put(12, 1, 5, "folding_chair[facing=south]"); c.back(11, 1, 8, W, "tv_old")
    c.back(11, 5, 3, N, "tansu"); c.put(13, 5, 8, "low_table[facing=south]"); c.put(12, 5, 8, "floor_cushion[facing=east]"); c.big(12, 5, 6, "futon", S); c.put(11, 5, 8, "paper_box_stack[facing=north]")
    # logs, stacks of sawn wood with sticks between, a truck come for them
    pile(c, 0, 10, 6, 12, 3, "pier_piling[axis=x]", step=0)
    for x, z in ((0, 12), (6, 12), (0, 10), (3, 10)): c.put(x, 3, z, None)
    c.put(7, 1, 12, "pier_piling[axis=x]"); c.put(7, 1, 10, "wood_debris[facing=west]"); c.clear(2, 3, 12, 6, 3, 12)
    c.big(10, 1, 11, "kei_truck", W); c.put(14, 1, 12, "crate_stack"); c.put(8, 1, 13, "mechanical_parts_crate[facing=south]")
    c.back(9, 1, 8, W, "oil_drum"); c.put(14, 1, 10, "ac_outdoor_unit[facing=south]"); c.put(15, 1, 10, "trash_bags[facing=south]"); c.put(13, 1, 13, "standing_board[facing=south,text=1]")
    for x, h in ((2, 1), (3, 2), (4, 1)): c.fill(x, 1, 0, x, h, 0, "pier_timber_planks")
    c.later(11, 5, 10, "name_board[of=timber]")
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = timber(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_timber_{i + 1}", seed=i, about="boards on end in a tall open shed, logs, a wooden office with a room over it", fronts=False)
        p.paste(c, 0, 0, 0)
        holes(p, 0, 1, 15, 14, 9, 14, n=2, size=4)
        litter(p, 0, 1, 15, 14); green(p, 0, 0, 15, 14, much=.35)
        yield p
