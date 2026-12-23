"""The konbini: one low glass front the width of the lot under a band of stripes, its car park before it and its sign on a mast at the kerb."""
from kits.offices import ivy
from kits.shops import House
from lib.canvas import E, N, S, W, Place

TOWNS = {"shops": 3, "homes": 3, "edge": 2}
FRONTS = ("""
 GgGgGGGGGgG=
 GgGgGDDGGgG=
 GgGgGDDGGgG=""", """
 GG#GGGGG...G
 GG#G.DD....G
 G  #.DD....G""", """
 XGXXGGGGXG==
 XGXXGDDGXX==
 XXXXGDDXXX==""")
PLANS = ("""
eeceec.#bq p
.......#
 sSs ..+
 sss   #####


        kKk
 mM""", """
e C de #bb p
       #
 s ff  +
  ss   #####
     f

         Kk
  f""", """
Ceeedc #bzyw
       #
  s    /
       #####
ssf
  fss
f   s   kKk
 m""")


def konbini(seed):
    """0 stands as it was closed, 1 has had a car through its glass, 2 somebody held for a winter: glass boarded, the shelves pushed together before the door."""
    h = House("konbini", 14, "town_tile_white", (0, 5), back=1, front=9, seed=seed, sides="town_plaster_white", slab="weathered_concrete", ground="mall_terrazzo_tile", awning="green")
    r = h.rng
    h.flat(); h.patina(9, 6)
    for z in (7, 8, 9): h.fill(0, 4, z, 0, 5, z, "town_fascia_stripes"); h.fill(13, 4, z, 13, 5, z, "town_fascia_stripes")
    h.fill(0, 4, 9, 13, 5, 9, "town_fascia_stripes"); h.fill(0, 1, 9, 0, 3, 9, "mall_cladding_ivory"); h.fill(13, 1, 9, 13, 3, 9, "mall_cladding_ivory")
    h.face(S, FRONTS[seed], open=True)
    h.sign(5, 4, "conbini")
    h.face(N, "   f    fDD\n         DD", door="apartment_door"); h.face(E, "   D\n   D", door="apartment_door")
    h.room(0, PLANS[seed], {
        "b": "paper_box_stack", "q": "crate_stack", "e": "supermarket_shelf[condition=empty]@S", "M": "photocopier@N", "p": "toilet_home@W", "c": "display_cooler[state=off]@S", "C": "display_cooler[state=broken]@S",
        "d": "chest_freezer@S", "s": "supermarket_shelf[condition=empty]@S", "S": "supermarket_shelf[condition=stocked]@S", "f": "supermarket_shelf[condition=collapsed]@S", "m": "magazine_rack@N",
        "K": "cash_register_counter@N", "k": "canteen_counter@N", "z": "sleeping_bag@S", "y": "field_stove[state=off]@S", "w": "water_jerrycan"})
    h.litter(0, 7, ("scattered_papers", "broken_glass_debris", "leaf_litter"))
    if seed != 1: h.put(12, 1, 8, "atm_kiosk[facing=north,state=broken]")
    h.put(3, 4, 4, "mall_ceiling_light[state=off]"); h.put(9, 4, 6, "mall_ceiling_light[state=broken]"); h.put(3, 4, 7, "mall_ceiling_light[state=broken]")
    h.big(2, 6, 3, "rooftop_ac_unit", S); h.big(5, 6, 3, "rooftop_ac_unit", S); h.put(9, 6, 3, "roof_vent"); h.put(9, 6, 6, "satellite_dish[facing=south]")
    h.ladder(12, 1, 0, 5, S); h.clear(12, 6, 1, 12, 7, 1)
    if seed == 2:
        for x in (3, 4, 9, 10): h.put(x, 6, 7, "sandbag[facing=south]")
        h.put(7, 6, 5, "folding_chair[facing=south]"); h.put(6, 6, 5, "crate_stack")
    return h


def places():
    for i in range(3):
        p = Place(f"shops_konbini_{i + 1}", seed=i, about="a konbini with its car park", ground="asphalt_road", fronts=False)
        h = konbini(i); r = p.rng
        p.paste(h, 0, 0, 0)
        p.fill(14, 0, 0, 15, 0, 9, "road_gravel_shoulder"); p.fill(0, 0, 0, 13, 0, 0, "road_gravel_shoulder")
        p.fill(0, 0, 10, 15, 0, 10, "sidewalk_paver"); p.fill(0, 0, 11, 15, 0, 14, "asphalt_road"); p.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
        for x in (3, 6, 9, 12): p.fill(x, 0, 11, x, 0, 14, "road_line_white[facing=east]")
        # the mast with the sign
        p.fill(15, 1, 14, 15, 9, 14, "gantry_steel_truss"); p.fill(14, 8, 14, 15, 10, 14, "town_fascia_stripes"); p.fill(14, 9, 14, 15, 9, 14, "mall_cladding_ivory")
        # what stands before the glass
        p.big(0, 1, 10, "drink_machine_blue", S); p.put(1, 1, 10, "planter[facing=south]")
        p.fill(12, 1, 10, 13, 1, 10, "mall_trash_bin[facing=south]") if i != 1 else p.big(13, 1, 10, "phone_booth", S)
        p.put(3, 1, 10, "planter[facing=south]")
        if i == 0: p.big(10, 1, 11, "kei_car", S); p.big(4, 1, 10, "bicycle", S)
        if i == 1:
            p.big(9, 1, 7, "kei_van" , N)                            # through the glass, as far as the counter
            p.rubble(8, 10, 12, 12, much=.35, big=0); p.put(8, 1, 11, "broken_glass_debris[facing=south]"); p.put(11, 1, 11, "broken_glass_debris[facing=east]")
        if i == 2:
            for x in (4, 5, 9): p.put(x, 1, 11, "jersey_barrier[facing=south]")
            p.put(10, 1, 11, "oil_drum"); p.put(3, 1, 12, "shopping_cart[facing=east]")
            p.marker(7, 1, 6, chance=.25)
        ivy(p, 0, 13, 3, 10, 2, .12)
        yield p
