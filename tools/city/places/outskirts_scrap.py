"""A scrap yard behind a fence of tin: cars in stacks one goes between, one still in the crane, a heap to climb, two containers for an office."""
from kits.outskirts import fence, flip, green, litter, mound, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 2, "shops": 1, "edge": 6}
OTHER = {S: N, N: S, E: W, W: E}


def stack(c, x, z, high, facing=S, lowest="sedan_wreck"):
    """Cars on one another; the lowest may be one that can still be opened."""
    for k in range(high): c.big(x, 1 + 2 * k, z, "sedan_wreck" if k else lowest, facing if c.rng.random() < .6 else OTHER[facing])


def container(c, x0, z0, x1, z1, y, colour):
    """A steel box one can stand in, its floor at y."""
    c.ring(x0, z0, x1, z1, y + 1, y + 3, colour); c.fill(x0, y + 3, z0, x1, y + 3, z1, "shipping_container_roof")


def scrapyard(i):
    c = Canvas(32, 16, f"scrap {i}")
    yard(c, 0, 0, 31, 14, grass=.05, dirt=.12); c.fill(0, 0, 15, 31, 0, 15, "sidewalk_paver")
    for x, z in ((14, 12), (15, 7), (20, 8)): patch(c, x, z, 14, "road_patched")
    # the fence: tin three high, a gate that has been driven through, holes at the side and at the back
    fence(c, 0, 0, 31, 0, 3, gaps=2); fence(c, 0, 1, 0, 13, 3, gaps=1); fence(c, 31, 1, 31, 13, 3); fence(c, 0, 14, 31, 14, 3, gaps=3)
    c.clear(12, 1, 14, 17, 3, 14); c.clear(0, 1, 7, 0, 2, 8); c.clear(13, 1, 0, 14, 2, 0); c.fill(13, 3, 0, 14, 3, 0, "town_corrugated_rust")
    for x in (11, 18): c.fill(x, 1, 14, x, 4, 14, "gantry_steel_truss")
    c.fill(12, 1, 14, 12, 2, 14, "wire_mesh_fence"); c.put(17, 1, 12, "roof_debris[facing=south]"); c.put(16, 1, 13, "wood_debris[facing=west]")
    # cars in rows, a way three wide between them
    stack(c, 2, 1, 3, S, "kei_car"); stack(c, 2, 9, 3); stack(c, 6, 1, 2); stack(c, 6, 6, 3); stack(c, 6, 11, 1, E)
    stack(c, 10, 1, 3); stack(c, 10, 6, 1, S, "kei_truck"); stack(c, 20, 10, 2, E); stack(c, 25, 10, 3, E); c.big(12, 1, 4, "box_truck_wreck", E)
    # the crane over the middle with a car in it, its beam a place to look out from
    for x in (14, 22): c.fill(x, 1, 7, x, 9, 7, "gantry_steel_truss"); c.fill(x, 9, 6, x, 9, 8, "gantry_steel_truss")
    c.fill(13, 10, 7, 23, 10, 7, "gantry_steel_truss"); c.put(18, 9, 7, "chain_hoist[facing=south]"); c.big(17, 6, 6, "sedan_wreck", E); c.note("float", 16, 5, 5, 21, 8, 8)
    for y in range(1, 10): c.back(23, y, 7, W, "caged_ladder")
    c.fill(18, 1, 7, 19, 1, 7, "roof_debris[facing=south]")
    # the office: a container to work in, one over it to watch the gate from, steps along them
    container(c, 24, 1, 30, 4, 0, "shipping_container_green"); c.clear(24, 1, 2, 24, 2, 3); container(c, 26, 1, 30, 4, 3, "shipping_container_blue"); c.clear(26, 4, 2, 26, 5, 2)
    c.back(29, 1, 2, E, "hardware_shelf[condition=stocked]"); c.back(29, 1, 3, E, "workbench_vise"); c.back(27, 1, 2, N, "industrial_toolbox")
    c.stairs(28, 1, 5, W, 3, block="steel_stairs"); c.put(25, 3, 5, "shipping_container_roof"); c.fill(25, 1, 5, 25, 2, 5, "gantry_steel_truss")
    c.window(28, 5, 4, S, 2, 1, "window_sliding", ["broken", "whole"]); c.back(24, 4, 4, W, "catwalk_railing"); c.back(24, 4, 1, W, "catwalk_railing")
    c.back(29, 4, 2, E, "crew_locker"); c.put(28, 4, 3, "office_desk[facing=north]"); c.put(27, 4, 3, "folding_chair[facing=east]"); c.put(29, 4, 3, "tv_old[facing=west]"); c.put(29, 7, 2, "tv_antenna[facing=south]")
    # a heap, and what is worth picking out of it all
    mound(c, 19, 3, 2 + i, 3, what="town_corrugated_rust" if i == 0 else "town_corrugated_blue")
    c.fill(26, 1, 7, 26, 2, 7, "washing_machine[facing=south]"); c.put(27, 1, 7, "oil_drum"); c.put(4, 1, 12, "mechanical_parts_crate[facing=east]"); c.put(4, 1, 6, "mechanical_parts_crate[facing=east]"); c.put(4, 1, 7, "oil_drum")
    for y, z in ((1, 7), (1, 8), (2, 8)): c.put(30, y, z, "oil_drum")
    c.put(29, 1, 8, "cable_reel[facing=west]"); c.fill(8, 1, 9, 8, 1, 10, "pipe_large[axis=z]"); c.put(12, 1, 2, "crate_stack"); c.put(1, 1, 6, "trash_bags[facing=east]"); c.put(18, 1, 12, "crate_stack"); c.put(24, 1, 8, "wood_debris[facing=west]")
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = scrapyard(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_scrap_{i + 1}", lots=(2, 1), seed=i, about="cars in stacks, a crane, an office of two containers", fronts=False)
        p.paste(c, 0, 0, 0)
        p.marker(*((22, 1, 5) if turn else (9, 1, 5)), chance=.2)
        litter(p, 0, 0, 31, 14, much=.03); green(p, 0, 0, 31, 14, much=.35)
        yield p
