"""Small works of tin at the edge of town: a garage and an ironworks, one hall with its gable or its slope to the street, an office
leaning on it, a yard behind. A loft on the back wall looks down on the hall and out over the shutter."""
from kits.outskirts import fence, flip, gate, green, hall, holes, litter, patch, yard
from lib.canvas import E, N, S, W, Canvas, Place
from lib.signs import Tenant

TOWNS = {"homes": 3, "shops": 2, "edge": 8}
LOOKS = [
    dict(kind="garage", wall="town_corrugated_rust", roof="gable", left="low", right="half", office="town_plaster_white"),
    dict(kind="iron", wall="town_corrugated_blue", roof="saw", left="half", right="bent", office="town_block_wall", flip=True),
    dict(kind="garage", wall="town_corrugated_blue", roof="long", left="shut", right="low", office="town_plaster_ochre", flip=True),
    dict(kind="iron", wall="town_corrugated_rust", roof="gable", left="open", right="low", office="town_plaster_grey", ruin=True),
]


def works(look, i):
    c = Canvas(16, 16, f"works {i}")
    r, wall, garage = c.rng, look["wall"], look["kind"] == "garage"
    yard(c, 0, 0, 15, 1, grass=.12); yard(c, 0, 12, 15, 14, "weathered_concrete", grass=0, dirt=.04, cracks=.25); c.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
    yard(c, 15, 2, 15, 11)
    # the hall: ten by ten, a big shuttered gate to the street; as high as its roof needs for a man to stand on the loft
    eave = {"gable": 6, "long": 7, "saw": 8}[look["roof"]]
    hall(c, 0, 2, 9, 11, eave, wall, "town_block_wall", look["roof"])
    gate(c, 2, 1, 11, S, 6, 4, look["left"], look["right"], frame="weathered_concrete")
    c.fill(1, 6, 11, 8, 6, 11, "town_fascia_red" if garage else wall)
    if look["roof"] == "gable": c.window(3, 8, 11, S, 4, 2, "window_ribbon", ["broken", "whole", "broken", "boarded"])
    else: c.window(1, 7, 11, S, 8, eave - 6, "window_ribbon", ["whole", "broken", "broken", "whole", "boarded"])
    if garage: c.big(4, 6, 12, "name_board[of=garage]", S)
    c.back(0, 5, 12, N, "wall_vent"); c.back(9, 3, 12, N, "electric_meter")
    for z in (4, 7): c.window(0, 3, z, W, 2, 2, "window_ribbon", ["broken", "whole"] if z == 4 else ["boarded", "broken"])
    # the loft along the back wall, up a flight by the west wall: a store, with the way to look out
    c.fill(2, 6, 3, 8, 6, 5, "pier_timber_planks"); c.stairs(2, 1, 9, N, 5, block="steel_stairs"); c.put(2, 6, 4, "steel_stairs[facing=north]"); c.clear(2, 7, 4, 2, 8, 5); c.clear(2, 6, 5, 2, 6, 5)
    for x in range(3, 9): c.back(x, 7, 5, S, "catwalk_railing")
    c.back(8, 7, 3, N, f"hardware_shelf[condition={'stocked' if i % 2 else 'empty'}]"); c.back(7, 7, 3, N, "industrial_shelf[condition=empty]"); c.put(6, 7, 3, "paper_box_stack[facing=south]")
    c.window(4, 8, 2, N, 2, 1, "window_ribbon", ["broken", "whole"])
    # the hall's floor: what was being mended or made, benches, a hoist on its beam
    c.fill(1, 6, 8, 8, 6, 8, "gantry_steel_truss"); c.put(5, 5, 8, "chain_hoist[facing=west]"); c.note("closed", 0, 7, 7, 9, 9, 9)
    c.back(8, 1, 3, N, "industrial_shelf[condition=stocked]"); c.back(7, 1, 3, N, "industrial_shelf[condition=empty]"); c.back(8, 1, 5, E, "workbench_vise"); c.back(8, 1, 6, E, "workbench_vise")
    c.back(8, 1, 8, E, "industrial_toolbox"); c.put(6, 1, 3, "oil_drum")
    if garage:
        c.big(4, 1, 5, ("kei_car", "kei_van", "kei_truck")[i % 3], S); c.put(3, 1, 10, "traffic_cone"); c.put(7, 1, 9, "fuel_jerrycan"); c.put(6, 1, 10, "wood_debris[facing=west]")
        c.put(8, 1, 9, "cable_reel[facing=west]")
    else:
        for z in (6, 7, 8): c.put(5, 1, z, "pipe_large[axis=z]"); c.put(6, 1, z, "pipe_large[axis=z]") if z < 8 else None
        c.put(5, 2, 7, "pipe_large[axis=z]"); c.put(4, 1, 10, "mechanical_parts_crate[facing=south]"); c.put(8, 1, 9, "oil_drum"); c.put(3, 1, 6, "roof_debris[facing=west]")
    c.put(3, 1, 4, "cardboard_boxes[facing=south]") if i % 2 else c.put(3, 1, 4, "crate_stack")
    c.door(5, 1, 2, N, "apartment_door", "right")
    # the office: one room, a hatch to the hall, stairs outside to its roof
    office, top = look["office"], 5
    c.fill(10, 0, 5, 14, 0, 11, "weathered_concrete"); c.ring(9, 5, 14, 11, 1, top - 1, office); c.fill(9, 1, 5, 9, 4, 10, wall)
    c.flat_roof(10, 5, 14, 11, top, rim=None, cap=None)
    for x in range(10, 15): c.put(x, top + 1, 11, "parapet_cap[facing=south]") if x != 12 else None
    c.door(10, 1, 11, S, "shop_door_glass", "right", i % 2 == 0); c.window(12, 2, 11, S, 2, 2, "window_sliding", ["broken", "whole"]); c.back(12, 2, 12, N, "balcony_railing"); c.back(13, 2, 12, N, "balcony_railing")
    c.door(9, 1, 8, E, "apartment_door", "left"); c.window(14, 2, 7, E, 2, 1, "window_frosted", ["whole", "broken"])
    c.put(12, 1, 8, "office_desk[facing=south]"); c.put(12, 1, 9, "swivel_chair[facing=north]"); c.back(13, 1, 6, N, "tall_locker_bottom"); c.back(13, 2, 6, N, "tall_locker_top"); c.back(12, 1, 6, N, f"steel_bookshelf[condition={'empty' if i % 2 else 'stocked'}]")
    c.back(11, 1, 6, N, "steel_bookshelf[condition=empty]"); c.back(13, 1, 10, E, "tv_old"); c.put(13, 1, 8, "paper_box_stack[facing=west]")
    for y in range(1, 6): c.put(15, y, 10, "caged_ladder[facing=east]")
    c.big(12, top + 1, 6, "rooftop_ac_unit", S); c.put(11, top + 1, 9, "tv_antenna[facing=south]")
    # the forecourt and the yard behind
    c.big(11, 1, 12, "drink_machine_blue" if garage else "drink_machine_white", S) if i % 2 == 0 else c.put(11, 1, 12, "planter[facing=south]")
    c.put(0, 1, 13, "oil_drum"); c.put(0, 1, 12, "oil_drum"); c.put(1, 1, 12, "crate_stack") if garage else c.fill(0, 1, 14, 3, 1, 14, "pipe_large[axis=x]")
    c.put(8, 1, 13, "trash_cage[facing=south]" if i % 2 else "standing_board[facing=south,text=1]")
    fence(c, 0, 0, 15, 0, 2, "town_corrugated_rust", gaps=2); c.clear(12, 1, 0, 13, 3, 0)
    c.put(1, 1, 1, "pallet_rack[condition=empty,facing=north]"); c.put(8, 1, 1, "wood_debris[facing=north]"); c.back(3, 1, 1, S, "ac_outdoor_unit"); c.put(10, 1, 3, "oil_drum"); c.put(11, 1, 3, "roof_debris[facing=south]")
    yard(c, 10, 2, 15, 4, grass=.12)
    return c


def places():
    for i, look in enumerate(LOOKS):
        c = works(look, i)
        if look.get("flip"): c = flip(c)
        p = Place(f"outskirts_workshop_{i + 1}", seed=i, about="a works of tin with a loft, its office beside it", fronts=False)
        p.paste(c, 0, 0, 0)
        if look["kind"] == "garage": p.trades = [Tenant("garage", 0, 15)]
        if look.get("ruin"):
            p.crumble(0, 12, 12, 6.5); p.rubble(0, 7, 3, 14, much=.5, big=.25)
        else: holes(p, 0, 2, 15, 11, 7, 14, n=2, size=6)
        p.marker(*((9, 1, 4) if look.get("flip") else (6, 1, 4)), chance=.15) if i % 2 else None
        litter(p, 0, 3, 15, 11); green(p, 0, 0, 15, 15, much=.35)
        yield p
