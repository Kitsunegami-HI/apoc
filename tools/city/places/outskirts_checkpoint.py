"""Where the army held the street and lost it: a gate with a booth beside it, walls of concrete and wire, sandbags in the corners, two
tents, a tower of scaffold with its light, a truck that went through the barrier."""
from kits.outskirts import flip, green, litter, patch, tent, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 1, "shops": 2, "centre": 2, "edge": 3}


def bags(c, cells, layers=3, over=False):
    """Sandbags along cells, each looking to its side; `over` a second course on them."""
    for i, (x, z, f) in enumerate(cells):
        torn = "true" if c.rng.random() < .25 else "false"
        c.put(x, 1, z, f"sandbag[damaged={'false' if over else torn},facing={f},layers={3 if over else layers if torn == 'false' else max(1, layers - 1)}]")
        if over and c.rng.random() < .6: c.put(x, 2, z, f"sandbag[damaged={torn},facing={f},layers={c.rng.choice((1, 2))}]")


def wall(c, x0, z0, x1, z1, high=3, wire=True, gone=()):
    """Slabs of concrete stood on end, three high, wire on them; `gone` cells have been pushed over."""
    along = [(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)]
    f = S if z0 == z1 else W
    for i, (x, z) in enumerate(along):
        if i in gone: continue
        c.fill(x, 1, z, x, high, z, "weathered_concrete")
        if wire and i not in (0, len(along) - 1): c.put(x, high + 1, z, f"razor_wire[facing={f}]")


def tower(c, x, z):
    """Three by three on scaffold, a flight up to it from the yard, sandbags round the top, a light."""
    for y in range(1, 6):
        for dx in (0, 2):
            for dz in (0, 2): c.put(x + dx, y, z + dz, "gantry_steel_truss")
    c.fill(x, 6, z, x + 2, 6, z + 2, "metal_catwalk[facing=north]")
    for dx, dz in ((0, 0), (2, 0), (0, 2), (2, 2)): c.put(x + dx, 6, z + dz, "gantry_steel_truss")
    for dx, dz, f in ((0, 0, N), (1, 0, N), (2, 0, N), (2, 1, E), (2, 2, S), (1, 2, S), (0, 2, S)): c.put(x + dx, 7, z + dz, f"sandbag[damaged=false,facing={f},layers=3]")
    c.put(x + 2, 8, z + 2, "searchlight[facing=south,state=off]")


def checkpoint(i):
    c = Canvas(32, 16, f"checkpoint {i}")
    yard(c, 0, 0, 31, 14, "asphalt_road", grass=0, dirt=0, cracks=.5); c.fill(0, 0, 15, 31, 0, 15, "sidewalk_paver"); yard(c, 0, 0, 31, 6, grass=.08, dirt=.2)
    for x, z in ((12, 11), (24, 9)): patch(c, x, z, 12, "road_patched", ("asphalt_road", "road_cracked"))
    # walls at the back and the sides, a slab down in each
    wall(c, 0, 0, 31, 0, gone=(13, 14)); wall(c, 0, 1, 0, 12); wall(c, 31, 1, 31, 12, gone=(4, 5))
    c.fill(13, 1, 1, 14, 1, 2, "weathered_concrete_slab[type=bottom]"); c.fill(29, 1, 5, 30, 1, 6, "weathered_concrete_slab[type=bottom]")
    # the front: barriers, the gate between two posts with its board over it, the booth, nests at both ends
    for x in (11, 19): c.fill(x, 1, 13, x, 5, 13, "gantry_steel_truss")
    c.fill(11, 6, 13, 19, 6, 13, "gantry_steel_truss"); c.big(14, 5, 13, "checkpoint_sign", S); c.back(17, 5, 13, N, "biohazard_banner_tarp")
    c.put(12, 1, 13, "barrier_gate[facing=south,open=false]"); c.put(13, 1, 13, "barrier_gate_pole[facing=south,open=false]"); c.put(14, 1, 12, "wood_debris[facing=south]"); c.big(9, 1, 11, "guard_booth", S)
    for x in (3, 4, 5, 6, 20, 21, 25, 26): c.put(x, 1, 13, "jersey_barrier[facing=south]")
    c.put(23, 1, 12, "jersey_barrier[facing=west]"); c.put(7, 1, 14, "czech_hedgehog"); c.put(22, 1, 14, "czech_hedgehog"); c.put(16, 1, 14, "traffic_cone"); c.put(8, 1, 13, "traffic_barrier[facing=south]")
    bags(c, [(0, 13, W), (1, 14, S), (2, 14, S), (3, 14, S)], over=True); bags(c, [(28, 14, S), (29, 14, S), (30, 14, S), (31, 13, E), (27, 13, S)], over=True)
    for x in (3, 4, 5, 25, 26): c.put(x, 2, 13, "razor_wire[facing=south]")
    c.put(1, 1, 11, "floodlight[facing=south,state=broken]"); c.put(30, 1, 12, "ration_box[facing=west]")
    # the truck that came through, what it knocked over, one that never left
    c.big(20, 1, 6, "army_truck", S); c.put(20, 1, 14, "roof_debris[facing=south]"); c.big(26, 1, 5, "army_truck", N) if i == 0 else c.big(25, 1, 6, "ambulance", N); c.put(23, 1, 5, "body_bag[facing=south]")
    # tents: the medics' and the post's
    tent(c, 1, 2, 7, 6, door=[(S, 4), (E, 4)], torn=2); tent(c, 10, 2, 17, 6, "quarantine_tarp" if i else "military_tent_wall", "quarantine_tarp_roof" if i else "military_tent_roof", door=[(S, 12), (S, 13)], torn=3)
    for z in (3, 4): c.put(2, 1, z, "field_stretcher[facing=south]")
    c.put(5, 1, 3, "medical_screen[facing=south]"); c.put(6, 1, 3, "steel_footlocker[facing=south]"); c.put(3, 1, 3, "transit_case[facing=south]"); c.put(2, 1, 5, "iv_stand[facing=east]")
    c.put(11, 1, 3, "tactical_map_table[facing=south]") ; c.put(13, 1, 3, "radio_station[facing=south]"); c.put(14, 1, 3, "folding_chair[facing=west]"); c.put(16, 1, 3, "transit_case[facing=west]"); c.put(16, 1, 4, "ration_box[facing=west]"); c.put(16, 1, 5, "field_stove[facing=west,state=broken]"); c.put(11, 1, 5, "folding_table[facing=east]")
    # the tower and its steps, the light and the machine for it, water, wire in loops across the yard
    tower(c, 2, 8); c.stairs(10, 1, 9, W, 5, block="steel_stairs"); c.put(5, 6, 9, "metal_catwalk[facing=north]"); c.put(5, 5, 9, None); c.fill(5, 1, 9, 5, 5, 9, "gantry_steel_truss")
    c.put(13, 1, 8, "field_generator[facing=south,state=broken]"); c.put(14, 1, 8, "fuel_jerrycan[facing=south]"); c.put(18, 1, 8, "water_dispenser_military[facing=south]"); c.put(15, 1, 10, "razor_wire[facing=south]"); c.put(16, 1, 10, "razor_wire[facing=south]")
    c.put(18, 1, 11, "czech_hedgehog"); c.put(25, 1, 3, "supply_pallet[facing=south]"); c.put(26, 1, 3, "crate_stack"); c.put(28, 1, 2, "steel_footlocker[facing=south]"); c.put(29, 1, 2, "oil_drum"); c.put(24, 1, 2, "quarantine_notice_board[facing=south]"); bags(c, [(16, 7, S), (17, 7, S), (12, 9, W), (12, 10, W)])
    c.big(27, 1, 9, "kei_car", E) if i else None
    return c


def places():
    for i, turn in enumerate((False, True)):
        c = checkpoint(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_checkpoint_{i + 1}", lots=(2, 1), seed=i, about="an army post at the street: gate and booth, tents, a tower, trucks", fronts=False)
        p.paste(c, 0, 0, 0)
        p.marker(*((15, 1, 5) if turn else (15, 1, 5)), chance=.25)
        litter(p, 0, 0, 31, 14, much=.05); green(p, 0, 0, 31, 14, much=.35)
        yield p
