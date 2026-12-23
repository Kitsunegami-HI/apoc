"""What is left of houses: a tiled roof come down on its own walls, a corner that stayed up with its rooms open to the street, a house
burnt to its posts, floors of concrete fallen into a ramp, a lot half cleared. One can climb every one of them and look out."""
from kits.outskirts import SOIL, fence, flip, green, lean, litter, mound, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 7, "shops": 5, "centre": 4, "edge": 7}
SOOT = "blackstone"


def lot(c, wall=True, opening=(6, 9)):
    """The ground of a house, what stands of the wall to the street."""
    yard(c, 0, 0, 15, 14, grass=.08, dirt=.2); c.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
    if wall:
        for x in range(16):
            if not opening[0] <= x <= opening[1]: c.fill(x, 1, 14, x, 1 + (c.rng.random() < .55), 14, "town_block_wall")


def pancake(i):
    """The walls gave way and the roof sat down on them: one walks up the tiles, or creeps in at the gable."""
    c = Canvas(16, 16, f"pancake {i}")
    lot(c)
    x0, z0, x1, z1 = 2, 2, 12, 10
    c.fill(x0, 0, z0, x1, 0, z1, "pier_timber_planks"); c.ring(x0, z0, x1, z1, 0, 0, "weathered_concrete")
    c.ring(x0, z0, x1, z1, 1, 2, "town_plaster_ochre"); c.gable_roof(x0 - 1, z0, x1 + 1, z1, 2, "z", "roof_tile_grey", end="town_wood_siding"); c.ring(x0, z0, x1, z1, 1, 1, "town_plaster_ochre_worn")
    # ways in: the broken gable, a hole in the tiles, one long side burst open
    c.clear(6, 1, z1, 8, 3, z1); c.clear(6, 1, z0, 7, 2, z0); c.clear(x0, 1, 5, x0, 1, 6)
    c.crumble(9, 7, 4, 2.3); c.crumble(13, 6, 11, 5.2)
    c.put(4, 1, 4, "tansu[facing=south]"); c.put(5, 1, 7, "low_table[facing=south]"); c.big(8, 1, 6, "futon", S); c.put(10, 1, 5, "tv_old[facing=west]"); c.put(5, 1, 9, "wood_debris[facing=south]"); c.put(9, 1, 3, "roof_debris[facing=south]")
    c.put(7, 1, 3, "pier_piling[axis=x]"); c.put(8, 1, 3, "pier_piling[axis=x]"); c.fill(4, 1, 8, 4, 1, 9, "pier_piling[axis=z]")
    # the end that did fall apart: beams, tiles, what had been in the kitchen
    mound(c, 13, 5, 3, 2, what="town_plaster_ochre_worn"); c.clear(10, 1, 7, 10, 2, 7); c.big(10, 1, 7, "home_fridge", W); c.put(10, 1, 9, "kitchen_sink[facing=north]"); c.fill(9, 1, 12, 11, 1, 12, "pier_piling[axis=x]"); c.put(4, 1, 12, "washing_machine[facing=south]"); c.put(12, 1, 12, "wood_debris[facing=west]")
    c.big(1, 1, 12, "bicycle", S); c.put(8, 1, 12, "roof_debris[facing=south]")
    return c


def corner(i):
    """Two walls and the piece of floor between them: a stair still goes up to a room with no front."""
    c = Canvas(16, 16, f"corner {i}")
    lot(c, opening=(4, 8))
    wall, inner = "town_plaster_white", "town_wood_siding"
    c.fill(2, 0, 1, 13, 0, 11, "pier_timber_planks"); c.ring(2, 1, 13, 11, 0, 0, "weathered_concrete")
    c.ring(2, 1, 13, 11, 1, 10, wall); c.fill(3, 4, 2, 12, 4, 10, "pier_timber_planks"); c.fill(7, 1, 2, 7, 10, 6, inner); c.clear(7, 1, 5, 7, 3, 6); c.clear(7, 5, 5, 7, 7, 5)
    c.gable_roof(1, 1, 14, 11, 11, "x", "roof_tile_grey", end=wall)
    c.window(4, 2, 1, N, 2, 2, "window_sliding", ["broken", "whole"]); c.window(4, 6, 1, N, 2, 2, "window_sliding", ["whole", "broken"]); c.window(9, 6, 1, N, 3, 2, "window_sliding", ["broken", "broken", "whole"]); c.window(2, 6, 4, W, 2, 2, "window_sliding", ["whole", "broken"]); c.window(2, 2, 7, W, 2, 2, "window_sliding", ["broken", "whole"])
    c.door(9, 1, 1, N, "apartment_door", "left")
    c.stairs(12, 1, 8, N, 4, block="spruce_stairs")
    c.crumble(12, 9, 13, 9.4, keep=("spruce_stairs",)); c.crumble(6, 12, 12, 4.5, keep=("spruce_stairs",))
    c.note("closed", 1, 10, 1, 14, 16, 12); c.note("closed", 13, 5, 1, 13, 10, 11); c.stairs(12, 1, 8, N, 4, block="spruce_stairs", under="pier_timber_planks"); c.fill(8, 4, 2, 12, 4, 4, "pier_timber_planks"); c.fill(3, 4, 2, 6, 4, 6, "pier_timber_planks"); c.put(7, 4, 5, "pier_timber_planks"); c.settle()
    # below: a kitchen and a bath one sees from the pavement; above: a bed, a chest
    c.back(3, 1, 2, N, "kitchen_sink"); c.back(4, 1, 2, N, "kitchen_stove"); c.back(5, 1, 2, N, "kitchen_counter"); c.back(6, 1, 2, N, "home_fridge"); c.put(4, 1, 5, "low_table[facing=south]"); c.back(8, 1, 2, N, "washing_machine"); c.back(3, 1, 8, W, "shoe_rack"); c.put(10, 1, 3, "bathtub_home[facing=west]")
    c.back(3, 5, 2, N, "tansu"); c.big(5, 5, 2, "futon", S); c.back(8, 5, 2, N, "steel_wardrobe") ; c.put(9, 5, 2, "paper_box_stack[facing=south]"); c.back(3, 5, 5, W, "tv_old")
    mound(c, 10, 11, 3, 2, what="town_plaster_white_worn"); mound(c, 5, 10, 2, 1, what="town_plaster_white_worn"); c.put(6, 1, 12, "roof_debris[facing=south]"); c.put(13, 1, 13, "ac_outdoor_unit[facing=south]"); c.fill(1, 1, 12, 1, 1, 13, "pier_piling[axis=z]")
    return c


def burnt(i):
    """Posts and beams like coal, the back wall and a third of the roof; ash on everything, and what does not burn standing in it."""
    c = Canvas(16, 16, f"burnt {i}")
    r = c.rng
    lot(c, opening=(5, 10))
    c.fill(2, 0, 2, 13, 0, 11, "smooth_basalt"); c.ring(2, 2, 13, 11, 0, 0, "weathered_concrete")
    for x, z in ((4, 9), (9, 5), (11, 9)): patch(c, x, z, 8, SOOT, ("smooth_basalt",))
    post, beam = "pier_piling[axis=y]", "pier_piling[axis={}]"
    for x in (2, 6, 10, 13):
        for z in (2, 6, 11): c.fill(x, 1, z, x, {2: 9, 6: r.choice((6, 7, 9)), 11: r.choice((2, 5, 6, 7))}[z], z, post)
    for x in (2, 6, 10, 13): c.fill(x, 4, 2, x, 4, 11 if x < 10 else 6, beam.format("z"), over=False)
    c.fill(2, 4, 6, 13, 4, 6, beam.format("x"), over=False); c.fill(2, 9, 2, 13, 9, 2, beam.format("x"), over=False); c.fill(2, 9, 6, 9, 9, 6, beam.format("x"), over=False); c.fill(2, 4, 11, 6, 4, 11, beam.format("x"), over=False)
    c.fill(3, 4, 3, 12, 4, 5, "pier_timber_planks"); c.fill(3, 4, 7, 5, 4, 9, "pier_timber_planks"); c.fill(7, 4, 7, 8, 4, 7, "pier_timber_planks"); c.put(4, 4, 9, None); c.put(9, 4, 4, None)
    # walls where the fire stopped: the back, a piece of either side, black at their feet
    for x0, x1, y0, y1, w in ((2, 13, 1, 3, SOOT), (2, 9, 5, 8, "town_plaster_grey_worn")): c.fill(x0, y0, 2, x1, y1, 2, w, over=False)
    c.fill(2, 1, 3, 2, 3, 9, "town_plaster_grey_worn", over=False); c.fill(2, 5, 3, 2, 8, 5, "town_plaster_grey_worn", over=False); c.fill(13, 1, 3, 13, 3, 5, SOOT, over=False); c.fill(2, 1, 3, 2, 1, 9, SOOT)
    c.window(7, 2, 2, N, 2, 1, "window_sliding", "broken"); c.window(4, 6, 2, N, 2, 2, "window_sliding", "broken"); c.clear(11, 1, 2, 12, 2, 2); c.clear(2, 1, 8, 2, 2, 8)
    lean(c, 1, 1, 7, 6, 10, S, "roof_tile_grey"); c.crumble(8, 12, 5, 2.6); c.note("closed", 1, 9, 1, 13, 13, 6)
    c.stairs(12, 1, 10, N, 4, block="polished_blackstone_stairs", under=SOOT); c.fill(12, 4, 6, 12, 4, 6, "pier_timber_planks"); c.settle()
    c.back(4, 1, 3, N, "home_fridge"); c.back(3, 1, 3, N, "kitchen_stove"); c.put(8, 1, 9, "bathtub_home[facing=west]"); c.put(7, 1, 4, "washing_machine[facing=south]"); c.back(3, 5, 3, N, "steel_wardrobe"); c.put(3, 5, 8, "commercial_safe[facing=east]"); c.put(10, 5, 3, "tv_old[facing=south]"); c.put(4, 1, 9, "oil_drum")
    for x, z in ((6, 7), (10, 5), (5, 6), (7, 11), (10, 10), (9, 12), (4, 12), (11, 4), (5, 10)):
        if (x, 1, z) not in c.cells: c.put(x, 1, z, r.choice(("wood_debris[facing=south]", "roof_debris[facing=west]", "wood_debris[facing=east]")))
    c.fill(5, 1, 12, 7, 1, 12, beam.format("x")); mound(c, 11, 12, 2, 2, what=SOOT); c.big(1, 1, 12, "bicycle", S); c.put(13, 1, 13, "trash_bags[facing=south]")
    return c


def slabs(i):
    """An office of three floors: the front of each slid down on the one under it. The back still stands, its rooms like shelves."""
    c = Canvas(16, 16, f"slabs {i}")
    lot(c, wall=False)
    skin, frame = ("town_tile_white", "town_tile_brown")[i % 2], "weathered_concrete"
    c.fill(1, 0, 1, 14, 0, 11, frame); c.ring(1, 1, 14, 6, 1, 14, skin); c.clear(2, 1, 6, 13, 14, 6)
    for y in (5, 10): c.fill(1, y, 1, 14, y, 5, frame)
    c.fill(1, 14, 1, 14, 14, 3, frame)
    for y in (2, 7, 12):
        for x in (3, 9): c.window(x, y, 1, N, 3, 2 if y < 12 else 1, "window_ribbon", ["broken", "whole", "broken"])
    # the fallen floors: one from the street up to the first storey, one across it from there up to the second
    lean(c, 2, 5, 8, 13, 1, N, frame, thick=True); lean(c, 2, 4, 10, 8, 6, E, frame, thick=True); c.fill(11, 10, 4, 12, 10, 6, frame)
    for x, y0, z, y1 in ((12, 1, 6, 9), (10, 1, 8, 8)): c.fill(x, y0, z, x, y1, z, frame)
    q = c.rng
    for z in range(8, 14):          # their edges broken off, iron sticking out
        for x in (2, 8, 7) if z > 10 else (8,):
            if q.random() < .55: c.clear(x, 1, z, x, 4, z)
    for x in range(3, 11):
        if q.random() < .5: c.clear(x, 5, 8, x, 11, 8); c.put(x, 5 + (x - 1) // 2, 8, "rebar_burst[facing=south]") if (x, 5 + (x - 1) // 2, 7) in c.cells else None
    c.crumble(15, 14, 7, 4); c.crumble(1, 15, 7, 4)
    for x in range(2, 9):
        if (x, 1, 13) in c.cells: c.put(x, 1, 14, "rebar_burst[facing=south]") if x % 2 else None
    c.settle(); c.note("closed", 1, 11, 1, 1, 15, 6); c.note("closed", 14, 11, 1, 14, 15, 6)
    # rooms like shelves: desks, files, one toilet
    c.back(3, 1, 2, N, "customs_file_cabinet"); c.back(12, 1, 2, N, "crew_locker"); c.put(6, 1, 3, "office_desk[facing=south]"); c.put(10, 1, 4, "paper_box_stack[facing=south]"); c.back(7, 1, 2, N, "photocopier")
    c.back(3, 6, 2, N, "steel_bookshelf[condition=stocked]"); c.back(6, 6, 2, N, "office_desk"); c.back(12, 6, 2, N, "tall_locker_bottom"); c.back(12, 7, 2, N, "tall_locker_top"); c.back(10, 11, 2, N, "commercial_safe"); c.put(6, 11, 3, "office_desk[facing=west]"); c.back(4, 11, 2, N, "steel_bookshelf[condition=empty]")
    mound(c, 12, 12, 3, 2); mound(c, 14, 8, 1, 2); mound(c, 0, 12, 1, 1); litter(c, 2, 5, 8, 12, y=3, much=.3)
    return c


def cleared(i):
    """The wreckers had begun: the base of a house, its bath, a heap already sorted, their machine's shed. Then nobody came to work."""
    c = Canvas(16, 16, f"cleared {i}")
    lot(c, opening=(3, 11))
    c.fill(2, 0, 2, 11, 0, 9, "weathered_concrete"); c.ring(2, 2, 11, 9, 1, 1, "weathered_concrete"); c.fill(6, 1, 3, 6, 1, 8, "weathered_concrete"); c.clear(6, 1, 5, 6, 1, 6); c.clear(8, 1, 9, 9, 1, 9); c.clear(2, 1, 5, 2, 1, 6)
    c.fill(2, 1, 2, 2, 4, 4, "town_plaster_ochre_worn"); c.fill(3, 1, 2, 5, 3, 2, "town_plaster_ochre_worn"); c.window(2, 2, 3, W, 1, 2, "window_frosted", "broken"); c.put(2, 4, 4, None)
    c.put(3, 1, 4, "bathtub_home[facing=south]"); c.put(4, 1, 3, "toilet_home[facing=south]"); c.put(3, 1, 3, "washing_machine[facing=east]"); c.put(10, 1, 3, "kitchen_sink[facing=south]")
    c.stairs(8, 1, 7, N, 4, block="weathered_concrete_stairs", under="weathered_concrete"); c.fill(8, 1, 3, 9, 4, 3, "weathered_concrete")
    mound(c, 13, 5, 3, 4); mound(c, 3, 12, 2, 2, what="roof_tile_grey", top="roof_debris")
    for y in range(1, 4): c.fill(0, y, 0, 4 - y, y, 0, "pier_piling[axis=x]")
    c.big(9, 1, 11, "kei_truck", E); c.put(13, 1, 10, "industrial_toolbox[facing=west]"); c.put(14, 1, 10, "oil_drum"); c.put(7, 1, 12, "traffic_barrier[facing=south]"); c.put(4, 1, 7, "cardboard_boxes[facing=south]"); c.put(10, 1, 7, "wood_debris[facing=south]"); c.put(14, 1, 12, "caution_a_frame[facing=south]"); c.put(13, 1, 13, "tansu[facing=south]")
    return c


def places():
    for n, (make, i, turn) in enumerate(((pancake, 0, False), (corner, 0, False), (burnt, 0, False), (slabs, 0, False), (cleared, 0, False), (corner, 1, True), (slabs, 1, True), (pancake, 1, True))):
        c = make(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_ruin_{n + 1}", seed=n, about=make.__doc__.split(":")[0].split(".")[0].lower(), fronts=False)
        p.paste(c, 0, 0, 0)
        for y in (1, 5, 6): litter(p, 0, 1, 15, 13, y=y, much=.07)
        green(p, 0, 0, 15, 14, much=.4)
        yield p
