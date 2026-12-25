"""A cleaner's and an izakaya side by side on one lot, a passage between them to the yards behind; people lived over both.

The pattern for the other places: each house is a canvas of its own with its front to the south, a variant says what is
different about it, and `places()` sets two of them on a lot."""
from lib import signs
from lib.canvas import E, N, S, W, Canvas, Place, mix

TOWNS = {"shops": 6, "homes": 3, "centre": 2}

# wall, its worn look, the colour of the awning, how the shop front was left, which house is west, what has come down
LOOKS = [
    dict(wall="town_plaster_grey", awning="red", front="half", roof="roof_tile_grey", west="cleaner"),
    dict(wall="town_plaster_white", awning="blue", front="broken", roof="roof_tin_red", west="izakaya"),
    dict(wall="town_plaster_ochre", awning="green", front="shut", roof="roof_tile_grey", west="cleaner", ruin="izakaya"),
    dict(wall="town_tile_white", awning="green", front="broken", roof="roof_tile_grey", west="izakaya"),
    dict(wall="town_plaster_grey", awning="blue", front="boarded", roof="roof_tin_red", west="cleaner"),
    dict(wall="town_plaster_white", awning="red", front="half", roof="roof_tile_grey", west="izakaya", ruin="cleaner"),
]


def cleaner(look, seed):
    """Eight wide, two storeys of plaster under a flat roof. Shop and wash room below; kitchen and a mat room above."""
    c = Canvas(8, 16, f"cleaner {seed}"); c.trades, c.floors = {0: "cleaning"}, (0, 6, 12)
    wall, worn = look["wall"], look["wall"] + "_worn" if "plaster" in look["wall"] else look["wall"]
    # ground: yard behind, floor, pavement before the door
    c.fill(0, 0, 0, 7, 0, 3, "road_gravel_shoulder"); c.fill(0, 0, 4, 7, 0, 14, "weathered_concrete"); c.fill(0, 0, 15, 7, 0, 15, "sidewalk_paver")
    # shell: walls, the floor between, the roof
    c.ring(0, 4, 7, 14, 1, 12, wall)
    c.fill(1, 5, 5, 6, 5, 13, "pier_timber_planks"); c.fill(1, 6, 5, 6, 6, 13, "pier_timber_planks")
    c.fill(1, 11, 5, 6, 11, 13, "acoustic_ceiling_tile")
    c.flat_roof(0, 4, 7, 14, 12, rim=wall)
    c.wear(0, 1, 4, 7, 13, 14, wall, worn, spots=9, size=5)

    # the shop front: a pair of doors, a show window three high, and whatever became of it
    c.clear(1, 1, 14, 6, 3, 14)
    c.doors(1, 1, 14, S, "shop_door_glass", open=look["front"] != "shut"); c.window(1, 3, 14, S, 2, 1, "shopfront_glass", "broken")
    if look["front"] == "half":
        c.window(3, 1, 14, S, 2, 3, "shopfront_glass", ["broken", "whole"]); c.shutter(5, 1, 14, S, 2, 3, down=3, state="closed")
    elif look["front"] == "broken": c.window(3, 1, 14, S, 4, 3, "shopfront_glass", ["broken", "broken", "whole", "broken"])
    elif look["front"] == "boarded": c.window(3, 1, 14, S, 4, 3, "shopfront_glass", ["boarded", "boarded", "broken", "boarded"])
    else: c.shutter(3, 1, 14, S, 4, 3, down=3, state="bent")
    for x in range(1, 7): c.back(x, 4, 15, N, f"awning_{look['awning']}")
    c.big(2, 5, 15, "shop_sign_cleaning", S)
    for y in range(1, 13): c.back(7, y, 15, N, "downpipe")
    # above: a balcony, a glass door out to it (a way out, for who dares the jump), a window beside
    for x in range(0, 7):
        c.put(x, 6, 15, "concrete_canopy[facing=south]"); c.back(x, 7, 15, S, "balcony_panel" if seed % 2 else "balcony_railing")
    c.clear(2, 7, 14, 3, 8, 14); c.doors(2, 7, 14, S, "shop_door_glass", open=True)
    c.window(4, 8, 14, S, 2, 2, "window_sliding", [c.rng.choice(("whole", "broken", "boarded")), "whole"])
    c.window(2, 9, 14, S, 2, 1, "window_ribbon", ["whole", "broken"])
    c.back(1, 9, 15, N, "wall_vent"); c.back(6, 9, 15, N, "window_box_ac")

    # inside, below: the counter with the till, racks of coats nobody came for, the wash room behind
    c.fill(3, 1, 9, 6, 4, 9, wall); c.clear(4, 1, 9, 4, 2, 9)
    c.fill(4, 1, 11, 5, 1, 11, "reception_counter[facing=south]"); c.put(3, 1, 11, "cash_register_counter[facing=south]")
    c.put(6, 1, 12, "clothing_rack[facing=west]"); c.put(6, 1, 13, "clothing_rack[facing=west]"); c.put(6, 1, 10, "clothing_rack[facing=south]")
    c.back(2, 1, 5, N, "washing_machine"); c.back(6, 1, 5, N, "folding_table"); c.back(6, 1, 7, E, "clothing_rack"); c.put(5, 1, 6, "scattered_papers[facing=east]")
    c.put(2, 1, 12, "broken_glass_debris[facing=south]"); c.put(5, 1, 13, "scattered_papers[facing=north]")
    # the way up, along the west wall; the back door
    c.stairs(1, 1, 11, N, 6, block="town_wood_stairs", under="pier_timber_planks")
    c.door(4, 1, 4, N, "apartment_door", "left"); c.window(5, 2, 4, N, 1, 1, "window_frosted", "whole")

    # inside, above: kitchen by the stairs, the mat room to the street
    c.fill(2, 7, 9, 6, 10, 9, wall); c.clear(4, 7, 9, 5, 8, 9); c.put(4, 8, 9, None)
    c.fill(2, 6, 10, 6, 6, 13, "tatami[facing=south]")
    c.back(6, 7, 13, E, "tansu"); c.big(3, 7, 12, "futon", W); c.put(5, 7, 11, "low_table"); c.put(6, 7, 11, "floor_cushion"); c.back(2, 7, 13, W, "tv_old")
    c.back(5, 7, 5, N, "kitchen_sink"); c.back(4, 7, 5, N, "kitchen_stove"); c.back(3, 7, 5, N, "kitchen_counter")
    c.big(6, 7, 5, "home_fridge", S); c.window(4, 9, 4, N, 2, 1, "window_sliding", ["broken", "whole"])
    c.put(6, 7, 8, "cardboard_boxes[facing=west]" if seed % 3 == 1 else "paper_box_stack[facing=west]")
    # small windows in the flank, for a lot at a corner: the back room below, the landing and the mat room above
    side, face = (0, W) if look["west"] == "cleaner" else (7, E)
    for y, z in ((3, 12), (8, 7), (8, 12)): c.window(side, y, z, face, 1, 1, "window_frosted", c.rng.choice(("whole", "broken")))
    # roof: what every roof has
    c.put(2, 13, 6, "tv_antenna[facing=south]"); c.put(5, 13, 6, "roof_vent"); c.big(4, 13, 10, "rooftop_ac_unit", S) if seed % 2 == 0 else c.big(1, 13, 9, "rooftop_water_tank", S)
    # yard: units, gas bottles, a wash line, a wall with a gate to the next yard
    c.back(1, 1, 3, S, "ac_outdoor_unit"); c.back(6, 1, 3, S, "gas_meter"); c.put(7, 1, 3, "fuel_jerrycan"); c.put(5, 1, 1, "laundry_rack")
    c.fill(0, 1, 0, 7, 1, 0, "town_block_wall"); c.clear(3, 1, 0, 3, 1, 0); c.put(1, 1, 1, "shrub"); c.put(7, 1, 1, "weeds[variant=2]")
    return c


def izakaya(look, seed):
    """Seven wide, timber, a tiled roof with its eaves to the street, set back one behind a lean-to with a lantern under it."""
    c = Canvas(7, 16, f"izakaya {seed}"); c.trades, c.floors = {0: "izakaya"}, (0, 6, 12)
    wall, tile = "town_wood_siding", look["roof"]
    c.fill(0, 0, 0, 6, 0, 3, "road_gravel_shoulder"); c.fill(0, 0, 4, 6, 0, 13, "weathered_concrete"); c.fill(0, 0, 14, 6, 0, 15, "sidewalk_paver")
    c.ring(0, 4, 6, 13, 1, 12, wall)
    c.fill(1, 5, 5, 5, 5, 12, "pier_timber_planks"); c.fill(1, 6, 5, 5, 6, 12, "pier_timber_planks")
    c.fill(1, 11, 5, 5, 11, 12, "pier_timber_planks")
    # the frame, and the roof
    for z in (4, 13): c.fill(0, 6, z, 6, 6, z, "pier_timber_planks"); c.fill(0, 11, z, 6, 11, z, "pier_timber_planks")
    c.gable_roof(0, 3, 6, 14, 12, "x", tile, end=wall)
    c.note("closed", 0, 12, 4, 6, 20, 13)

    # front: a sliding pair of doors under a lean-to, a latticed window, the sign over it
    c.doors(1, 1, 13, S, "sliding_door_wood", open=seed % 2 == 0)
    c.window(4, 2, 13, S, 2, 1, "window_frosted", ["whole", "broken"]); c.put(3, 3, 13, wall)
    for x in range(7): c.put(x, 4, 14, f"{tile}_stairs[facing=north]")
    for x in (1, 2): c.back(x, 3, 14, N, "noren[text=0]")
    c.put(5, 3, 14, "lantern_red[facing=south,text=0]"); c.put(0, 1, 14, "standing_board[facing=south,text=0]"); c.put(6, 1, 14, "planter[facing=south]")
    c.big(2, 5, 14, "shop_sign_izakaya", S)
    c.window(1, 8, 13, S, 2, 2, "window_sliding", ["whole", "broken"]); c.window(4, 8, 13, S, 2, 2, "window_sliding", ["boarded", "whole"])
    for x in (1, 2, 4, 5): c.back(x, 8, 14, N, "balcony_railing")

    # below: the counter with its stools, the kitchen behind it; a table by the window
    for z in range(8, 12): c.put(3, 1, z, "izakaya_counter[facing=west]")
    for z in (8, 9, 11): c.put(2, 1, z, "bar_stool")
    c.back(5, 1, 8, E, "kitchen_stove"); c.back(5, 1, 9, E, "kitchen_sink"); c.back(5, 1, 10, E, "kitchen_counter"); c.big(5, 1, 11, "home_fridge", W)
    c.put(4, 1, 12, "crate_stack"); c.put(1, 1, 11, "wood_debris[facing=east]") if seed % 3 == 0 else None
    # the way up at the back, turning; the back door beside it
    c.stairs(5, 1, 6, W, 4, block="town_wood_stairs", under="pier_timber_planks")       # four up along the wall between kitchen and yard …
    c.fill(1, 4, 6, 1, 4, 6, "pier_timber_planks"); c.clear(1, 5, 5, 1, 8, 7)        # … a corner …
    c.put(1, 5, 7, "town_wood_stairs[facing=south]"); c.put(1, 6, 8, "town_wood_stairs[facing=south]"); c.clear(1, 6, 7, 1, 9, 7); c.clear(1, 7, 8, 1, 9, 8)
    c.put(1, 4, 7, "pier_timber_planks")
    c.door(3, 1, 4, N, "apartment_door", "right")
    # above: a room of mats with low tables, a store behind it
    c.fill(2, 6, 9, 5, 6, 12, "tatami[facing=south]")
    c.put(3, 7, 11, "low_table"); c.put(2, 7, 11, "floor_cushion"); c.put(4, 7, 11, "floor_cushion"); c.back(5, 7, 9, E, "tansu")
    c.fill(3, 7, 8, 5, 10, 8, "pier_timber_planks"); c.clear(3, 7, 8, 3, 8, 8)
    c.back(5, 7, 5, N, "cardboard_boxes" if seed % 2 else "crate_stack"); c.window(3, 8, 4, N, 1, 2, "window_sliding", "whole")
    # small windows in the flank, as next door
    side, face = (0, W) if look["west"] == "izakaya" else (6, E)
    for y, z in ((3, 9), (8, 6), (8, 10)): c.window(side, y, z, face, 1, 1, "window_frosted", c.rng.choice(("whole", "broken")))
    # yard
    c.back(1, 1, 3, S, "ac_outdoor_unit"); c.put(5, 1, 3, "oil_drum"); c.put(6, 1, 3, "oil_drum"); c.put(5, 1, 2, "trash_bags[facing=north]" if seed % 2 else "wood_debris"); c.back(4, 1, 3, S, "gas_meter")
    c.fill(0, 1, 0, 6, 1, 0, "town_block_wall"); c.clear(4, 1, 0, 4, 1, 0); c.put(2, 1, 1, "shrub")
    return c


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"shop_pair_{i + 1}", seed=i, about="a cleaner's and an izakaya with dwellings above, yards behind, a passage between")
        a, b = cleaner(look, i), izakaya(look, i)
        if look["west"] == "cleaner": p.paste(a, 0, 0, 0); p.paste(b, 9, 0, 0); gap = 8
        else: p.paste(b, 0, 0, 0); p.paste(a, 8, 0, 0); gap = 7
        p.trades = signs.tenants(a, 0, 7) + signs.tenants(b, 9, 15) if gap == 8 else signs.tenants(b, 0, 6) + signs.tenants(a, 8, 15)
        # the passage: one wide, from the pavement to the yards
        p.fill(gap, 0, 4, gap, 0, 14, "road_gravel_shoulder"); p.put(gap, 1, 0, "town_block_wall")
        p.put(gap, 1, 9, "weeds[variant=1]")
        if look.get("ruin") == "izakaya":
            p.crumble(15 if gap == 8 else 0, 12, 8, 5.2)
            p.rubble(*((10, 5, 14, 12) if gap == 8 else (1, 5, 5, 12)), y=7, much=.35, big=.1)
            p.rubble(9, 1, 15, 3, much=.5)
        if look.get("ruin") == "cleaner":
            p.crumble(15, 12, 13, 5)
            p.rubble(9, 10, 14, 13, y=7, much=.4, big=.15); p.rubble(9, 15, 15, 15, much=.6, big=.4)
        p.marker(*((3, 7, 7) if gap == 8 else (11, 7, 7)), chance=.2)
        yield p
