"""The picture everyone has of such a street: four storeys of flats with deep balconies over a clothes shop, and beside them a barber's half as high."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 6, "centre": 3}


def mansion(seed, wall="town_plaster_white", awning="red", sign=None):
    """Four storeys: a shop, three flats over it, one on each floor, a stair with a door of its own, the roof. Which flat is what goes by the dice."""
    h = House("mansion", 10, wall, (0, 5, 10, 15, 20), front=13, seed=seed, awning=awning, slab="weathered_concrete", doors="shop_door_glass")
    r = h.rng
    h.fill(6, 1, 5, 6, 19, 12, h.sides)
    h.flat()
    h.patina(26, 6)
    for level in range(4): h.up(level, 8, 11, N, "weathered_concrete_stairs", "weathered_concrete")
    h.stairhead(6, 5, 9, 11, (6, 9), W)

    # the front: glass and shutters under the lowest balcony; above, a glass door and a window to each balcony
    h.face(S, ("""

 GGG==
 DDGG= D
 DDGG= D""", """

 ==XX=
 =%DDX D
 =%DDX D""", """

 G-GG~
 DDGG  D
 DDG   D""")[seed % 3], open=True)
    for y in (6, 11, 16):
        h.face(S, """
 ...ss f
 DDzss
 DD""", y=y, open=r.random() < .6)
        h.fill(0, y - 1, 14, 6, y - 1, 15, "concrete_canopy[facing=south]")
        for x in range(7): h.back(x, y, 15, S, "balcony_railing" if 1 < x < 5 else "balcony_panel")
        h.back(0, y, 14, W, "balcony_panel"); h.back(6, y, 14, E, "balcony_panel")
        h.put(5, y, 14, r.choice(("ac_outdoor_unit[facing=south]", "laundry_rack[facing=south]", "planter[facing=south]", "crate_stack")))
    for y in (6, 11, 16): h.put(1, y + 2, 13, h.wall); h.put(2, y + 2, 13, h.wall)
    for y in range(1, 21): h.back(9, y, 14, N, "downpipe")
    h.back(8, 2, 14, N, "mailbox_bank"); h.back(8, 3, 14, N, "electric_meter")
    if seed % 2 == 0: h.sign(2, 4, "clothes")
    else:
        for x in range(1, 6): h.back(x, 4, 14, N, f"awning_{awning}")
    if sign: h.sign(7, 7, sign)
    h.face(N, "  s    D\n       D", door="apartment_door")
    for y in (7, 12, 17): h.face(N, "  f    s", y=y)

    # the shop: racks nobody emptied, a counter at the back, a changing room
    h.room(0, """
b#p
b/

  Kc

r   r
r   r
""", {"b": "paper_box_stack", "p": "wood_debris", "K": "cash_register_counter@S", "c": "reception_counter@S", "r": "clothing_rack@E"})
    h.floor(0, "mall_terrazzo_tile", 1, 5, 5); h.litter(0, 5)
    h.pin(0, {(1, 9): "bunker_wall_clock[state=broken]@E", (5, 12): "mall_wayfinding_sign[symbol=anchor_red]@W"})

    # the flats: lived in, stripped bare, and one somebody shut himself into
    lived = """
UB#kSF
  /
###+##
T    /
     #
f  t #
    v#

"""
    bare = """
 B#kS
  +
###+##
     +
     #
     #
 p   #

"""
    camp = """
U #kS
  /  j
###+##
b    /
     #
s j  #
 w   #
c c
"""
    kit = {"U": "toilet_home@S", "B": "bathtub_home@S", "k": "kitchen_stove@S", "S": "kitchen_sink@S", "F": "home_fridge@S", "T": "tansu@E", "f": "futon@S", "t": "low_table",
           "v": "tv_old@W", "p": "wood_debris", "j": "water_jerrycan", "b": "steel_footlocker@E", "s": "sleeping_bag@S", "w": "field_stove[state=off]@S", "c": "crate_stack"}
    order = r.sample((lived, bare, camp), 3)
    for level, plan in zip((1, 2, 3), order):
        h.floor(level, "pier_timber_planks", 1, 5, 5); h.floor(level, "clinical_tile", 1, 5, 2, 6)
        if plan is lived: h.mats(level, 1, 8, 5, 12)
        h.room(level, plan, kit)
        h.pin(level, {(5, 11): "bunker_wall_clock[state=off]@W"} if plan is lived else {(1, 10): "electric_breaker[state=broken]@E"} if plan is bare else {(5, 9): "briefing_board@W"})
        h.litter(level, {lived: 3, bare: 5, camp: 2}[plan])
    h.big(1, 21, 5, "rooftop_water_tank", S); h.put(4, 21, 12, "tv_antenna[facing=south]"); h.put(2, 21, 11, "satellite_dish[facing=south]"); h.put(4, 21, 7, "laundry_rack[facing=east]")
    h.yard(4, things={(1, 3): "crate_stack", (3, 3): "gas_meter", (8, 2): "oil_drum"})
    h.marker(7, 11, 12, chance=.2)
    return h


def barber(seed, wall="town_plaster_grey", fascia="mall_cladding_blue"):
    """Two chairs before two mirrors, a bench for who waits; the family's rooms above, behind a front of blue sheets."""
    h = House("barber", 7, wall, (0, 5, 9), seed=seed, awning="blue")
    h.shield(3); h.gable("roof_tin_red", over=0); h.patina(9, 6)
    h.fill(0, 5, 14, 6, 5, 14, fascia)
    h.up(0, 5, 11, N)
    h.face(S, """
 GG#Gx
 DD#gx
 DD###""")
    h.face(S, " sss s\n sss s", y=7)
    h.hang(S, "   k", y=4); h.sign(2, 5, "barber"); h.hang(S, "   p", y=2)
    h.face(N, " s DD\n   DD", door="apartment_door"); h.face(N, " f  s", y=7); h.hang(N, "ttttttt", y=4)
    h.room(0, """
p




M

M
  b
""", {"p": "paper_box_stack", "M": ["scrub_sink@E", "window_frosted[condition=broken]@E"], "b": "waiting_bench@N"})
    h.put(1, 1, 11, "reception_counter[facing=east]"); h.put(2, 1, 10, "barber_chair[facing=west]"); h.put(2, 1, 12, "barber_chair[facing=west]"); h.put(4, 1, 13, "magazine_rack[facing=north]")
    h.floor(0, "clinical_tile"); h.litter(0, 4); h.pin(0, {(1, 8): "bunker_wall_clock[state=broken]@E"})
    h.mats(1, 1, 9, 4, 13)
    h.room(1, """
kSc


##+#
T
   t
f

v   p
""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "c": "kitchen_counter@S", "T": "tansu@E", "t": "low_table", "f": "futon@S", "v": "tv_old@E", "p": "paper_box_stack@N"})
    h.litter(1, 3)
    h.yard(4, things={(1, 3): "ac_outdoor_unit"})
    return h


def places():
    for i in range(3):
        m, b = mansion(i, ("town_plaster_white", "town_plaster_grey", "town_tile_white")[i], ("red", "green", "blue")[i], ("clinic", None, "snack")[i]), barber(i)
        yield row(f"shops_mansion_{i + 1}", [m, b] if i % 2 == 0 else [b, m], i, "flats with balconies over a clothes shop, a barber's beside them", fronts=False)
