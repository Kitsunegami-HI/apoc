"""The petrol station: a canopy with red edges over two pumps, a glass office and a bay for repairs behind it, open to the street on its whole width."""
from kits.shops import House
from lib.canvas import E, N, S, W, Place

TOWNS = {"shops": 2, "homes": 1, "outskirts": 4}


def station(p, seed):
    """0: a car still at the pump. 1: held for a while, with barriers in the drive and a look-out on the canopy. 2: the corner of the canopy is down on a van."""
    r = p.rng
    # the building: bay, office, a room behind; its flat roof runs on into the canopy
    h = House("station", 16, "town_tile_white", (0, 5), back=1, front=6, seed=seed, sides="town_plaster_white", slab="weathered_concrete")
    h.flat(); h.fill(0, 5, 6, 15, 5, 6, "town_fascia_red"); h.clear(1, 6, 6, 14, 7, 6); h.patina(8, 5)
    h.fill(7, 1, 2, 7, 4, 5, h.sides); h.clear(7, 1, 3, 7, 2, 3)
    h.face(S, ("""
 -----  GGGGGG
 .....  GDDGgG
 .....  GDD###""", """
 -----  XGGXGG
 .....  XDDGXX
 .....  XDD###""", """
 =====  GGGGgG
 =====  GDDGGG
 =~~%=  GDD###""")[seed], open=True)
    if seed == 2: h.clear(3, 1, 6, 4, 2, 6)
    h.face(N, "   f    fDD\n         DD", door="apartment_door")
    h.room(0, """
wt  oS#q    #b
      +     / 
p    s#  d  ##
o    s#V Kk  m""", {
        "w": "workbench_vise@S", "t": "industrial_toolbox@S", "o": "oil_drum", "p": "pallet_jack@E", "s": "hardware_shelf[condition=empty]@W", "S": "hardware_shelf[condition=stocked]@W",
        "q": "steel_bookshelf[condition=stocked]@S" if seed == 0 else "sleeping_bag@S", "b": "toilet_home@S", "V": "vending_machine[state=broken]@E", "d": "swivel_chair@S", "K": "cash_register_counter@N", "k": "reception_counter@N", "m": "magazine_rack@W"})
    h.litter(0, 6)
    h.big(12, 6, 2, "rooftop_ac_unit", S); h.ladder(6, 1, 0, 5, S); h.clear(6, 6, 1, 6, 7, 1)
    p.paste(h, 0, 0, 0)
    p.fill(0, 0, 0, 15, 0, 0, "road_gravel_shoulder"); p.fill(0, 0, 7, 15, 0, 15, "weathered_concrete"); p.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
    for x in (2, 13): p.fill(x, 0, 8, x, 0, 14, "road_line_white[facing=east]")
    # the canopy
    x0, x1, z0, z1 = 2, 13, 7, 14
    p.fill(x0, 5, z0, x1, 5, z1, "highway_soffit"); p.fill(x0, 6, z0, x1, 6, z1, None)
    p.fill(x0, 5, z1, x1, 6, z1, "town_fascia_red"); p.fill(x0, 5, z0, x0, 6, z1, "town_fascia_red"); p.fill(x1, 5, z0, x1, 6, z1, "town_fascia_red")
    for x in range(x0 + 1, x1):
        for z in range(z0, z1): p.put(x, 5, z, "highway_soffit")
    for x in (4, 11):
        p.fill(x, 1, 10, x, 4, 10, "mall_cladding_ivory"); p.fill(x, 1, 11, x, 1, 12, "quay_concrete_slab"); p.fill(x, 1, 8, x, 1, 9, "quay_concrete_slab")
        p.big(x, 1, 9, "fuel_pump", W if x == 4 else E); p.big(x, 1, 11, "fuel_pump", W if x == 4 else E)
        p.put(x, 1, 12, "quay_hazard_curb"); p.put(x, 1, 8, "quay_hazard_curb")
    p.big(6, 5, 15, "shop_sign_gas", S)
    for x, z in ((7, 9), (8, 12)): p.put(x, 4, z, "mall_ceiling_light[state=broken]" if r.random() < .5 else "mall_ceiling_light[state=off]")
    p.big(0, 1, 14, "price_sign", S); p.big(15, 1, 8, "drink_machine_red", W); p.fill(15, 1, 9, 15, 1, 10, "mall_trash_bin[facing=west]"); p.put(0, 1, 8, "trash_cage[facing=east]")
    p.put(15, 1, 12, "oil_drum"); p.put(0, 1, 10, "planter[facing=east]"); p.put(0, 1, 11, "planter[facing=east]")
    if seed == 0:
        p.big(8, 1, 9, "kei_car", N); p.put(5, 1, 12, "fuel_jerrycan[facing=south]"); p.put(13, 1, 13, "traffic_cone")
    if seed == 1:
        for x in (2, 3, 5, 6): p.put(x, 1, 14, "jersey_barrier[facing=south]")
        for x in (9, 10, 12): p.put(x, 1, 13, "sandbag[facing=south]")
        p.put(10, 2, 13, "sandbag[facing=south]"); p.put(9, 6, 12, "crate_stack"); p.put(8, 6, 12, "folding_chair[facing=south]"); p.put(5, 6, 12, "sandbag[facing=south]"); p.put(4, 6, 12, "sandbag[facing=south]")
        p.put(7, 1, 9, "field_stove[state=off,facing=south]"); p.put(8, 1, 10, "crate_stack"); p.put(6, 1, 8, "crate_stack")
        p.marker(9, 1, 11, chance=.25)
    if seed == 2:
        p.big(9, 1, 10, "kei_van", N)
        p.crumble(14, 6, 15, 5.2, keep=("fuel_pump", "kei_van", "sidewalk_paver"), rag=.4)
        p.rubble(9, 8, 14, 14, much=.5, big=.2)
        for c in ((12, 1, 12), (13, 1, 13)): p.put(*c, "town_fascia_red")
        p.put(12, 2, 12, "town_fascia_red"); p.put(13, 1, 12, "highway_soffit"); p.put(12, 1, 13, "highway_soffit")


def places():
    for i in range(3):
        p = Place(f"shops_petrol_{i + 1}", seed=i, about="a petrol station with a canopy", ground="weathered_concrete")
        station(p, i)
        yield p
