"""A police box as they stand at any station: small and pale, all glass to the street, the board and the red lamp over the door, a room with mats
above. Beside it the yard for the bicycles they had taken away."""
from kits import offices as O
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 1.5, "shops": 1.5, "homes": 1}

LOOKS = [dict(wall="town_plaster_white", roof="flat"), dict(wall="town_tile_white", roof="gable"), dict(wall="town_tile_white", roof="flat", ruin=True)]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_koban_{i + 1}", seed=i, about="a police box, a yard of impounded bicycles", fronts=False)
        r, wall = p.rng, look["wall"]
        p.fill(0, 0, 0, 15, 0, 6, "road_gravel_shoulder"); p.fill(9, 0, 7, 15, 0, 14, "asphalt_road")
        O.shell(p, 0, 6, 8, 14, 2, wall, floor="pier_timber_planks", roof="town_roof_felt" if look["roof"] == "flat" else "pier_timber_planks")
        # front: glass doors and a window on the road, the lamp and the board of the wanted
        p.clear(1, 1, 14, 7, 3, 14); p.doors(3, 1, 14, S, "shop_door_glass", open=True); p.window(3, 3, 14, S, 2, 1, "shopfront_glass", ["whole", "broken"])
        for x0, wide in ((1, 2), (5, 3)): p.window(x0, 1, 14, S, wide, 3, "shopfront_glass", O.fates(r, wide, (("broken", 2), ("whole", 3)), 2))
        for x in range(0, 9): p.put(x, 4, 15, "concrete_canopy[facing=south]")
        p.big(3, 5, 15, "koban_sign", S); p.back(6, 5, 15, N, "emergency_beacon[state=off]"); p.back(8, 2, 15, N, "military_bulletin_board"); p.back(0, 2, 15, N, "quarantine_notice_board")
        O.panes(p, 1, 8, 14, S, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding"); O.panes(p, 5, 8, 14, S, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding")
        for z in (8, 12): p.window(0, 3, z, W, 1, 1, "window_frosted", "whole"); p.window(0, 9, z, W, 1, 1, "window_frosted", "broken")
        O.panes(p, 8, 8, 9, E, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding"); p.window(8, 2, 11, E, 2, 2, "window_sliding", ["broken", "whole"])
        # the room to the street, the one behind it, stairs along the back
        O.inner(p, 1, 10, 7, 10, 1, "town_plaster_white", gaps=((6, "open"),), dado="bunker_dado_concrete")
        p.put(4, 1, 12, "office_desk[facing=north]"); p.put(5, 1, 12, "office_desk[facing=north]"); p.put(5, 2, 12, "crt_monitor[facing=north]"); p.put(4, 1, 11, "swivel_chair[facing=west]"); p.put(7, 1, 13, "folding_chair[facing=west]"); p.back(2, 2, 11, N, "briefing_board"); p.back(4, 3, 11, N, "bunker_wall_clock[state=off]")
        p.back(1, 1, 12, W, "medical_file_cabinet"); p.put(6, 1, 13, "scattered_papers[facing=east]"); p.put(3, 4, 12, f"{O.LAMP}[state=off]"); p.back(7, 1, 11, E, "fire_extinguisher"); p.put(1, 1, 13, "cctv_console[facing=east]")
        p.stairs(7, 1, 7, W, 6, block="town_wood_stairs", under="pier_timber_planks")
        p.back(7, 1, 9, E, "tall_locker_bottom"); p.back(7, 2, 9, E, "tall_locker_top"); p.back(1, 1, 9, W, "steel_footlocker"); p.put(3, 1, 9, "folding_table[facing=north]"); p.put(4, 1, 9, "folding_chair[facing=west]")
        # above: mats, bedding, the pantry
        p.fill(3, 6, 10, 7, 6, 13, "tatami[facing=south]"); O.inner(p, 3, 9, 7, 9, 7, "town_plaster_white", gaps=((5, "open"),))
        p.big(3, 7, 12, "futon", N); p.back(7, 7, 13, E, "tansu"); p.put(5, 7, 12, "low_table"); p.put(6, 7, 12, "floor_cushion"); p.back(7, 7, 10, E, "tv_old")
        p.back(7, 7, 7, N, "kitchen_sink"); p.back(6, 7, 7, N, "kitchen_stove"); p.put(1, 7, 12, "sandbag[facing=south,layers=3]"); p.put(2, 7, 13, "sandbag[facing=south,layers=2]"); p.put(1, 7, 10, "scattered_papers[facing=north]"); p.put(5, 10, 11, f"{O.LAMP}[state=off]")
        if look["roof"] == "flat":
            O.parapet(p, 0, 6, 8, 14, 13, wall); p.put(2, 13, 8, "tv_antenna[facing=south]"); p.back(6, 13, 7, N, "ac_outdoor_unit"); p.big(4, 13, 10, "rooftop_water_tank", S)
        else:
            p.gable_roof(0, 5, 8, 15, 13, "x", "roof_tile_grey", end=wall); p.note("closed", 0, 13, 5, 8, 20, 15)
        # the pound: wire, bicycles in a heap, a car up on blocks
        for z in range(1, 13): p.put(15, 1, z, "wire_mesh_fence"); p.put(15, 2, z, "wire_mesh_fence")
        for x in range(0, 16): p.fill(x, 1, 0, x, 1 + (x % 5 != 3), 0, "town_block_wall")
        for x in range(9, 16):
            if x not in (11, 12): p.fill(x, 1, 13, x, 2, 13, "wire_mesh_fence")
        for x, z, f in ((9, 2, S), (9, 4, S), (12, 2, S), (12, 4, S), (13, 7, W), (13, 9, W)): p.big(x, 1, z, "bicycle", f)
        p.big(10, 1, 8, ("kei_car", "sedan_wreck", "kei_truck")[i], N); p.put(1, 1, 4, "crate_stack"); p.put(2, 1, 4, "oil_drum"); p.back(6, 1, 5, S, "ac_outdoor_unit"); p.back(2, 1, 5, S, "gas_meter"); p.put(4, 1, 2, "shrub"); p.put(7, 1, 2, "trash_bags[facing=west]"); p.put(6, 1, 1, "weeds[variant=3]")
        # what stood on the pavement
        if i == 1:
            for x in (9, 10): p.put(x, 1, 15, "jersey_barrier[facing=south]")
            p.put(14, 1, 15, "sandbag[facing=south,layers=3]"); p.put(15, 1, 15, "sandbag[facing=south,layers=2]")
        p.big(6, 1, 15, "bicycle", S); p.put(13, 1, 15, "traffic_cone"); p.put(1, 1, 15, "standing_board[facing=south,text=1]"); p.back(0, 1, 15, N, "trash_bags") if i == 1 else None
        O.flanks(p, 0, 6, 8, 14, 2, wall, (W, N))
        if look.get("ruin"):
            O.ruin(p, 8, 12, 14, 4.8); p.rubble(5, 11, 7, 13, y=7, much=.4, big=.1); p.rubble(6, 15, 9, 15, much=.6, big=.4)
        p.marker(4, 7, 8, chance=.15)
        O.trim(p, 7)
        yield p
