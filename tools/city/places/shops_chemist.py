"""A chemist's with a dentist over it, tall and tiled, and a greengrocer's in a wooden house with its gable to the street."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 6, "centre": 2, "homes": 1}


def chemist(seed, wall="town_tile_white", awning="green"):
    """Three storeys, the stair with its own door: shop, dentist, and the rooms of the dentist's family; the roof."""
    h = House("chemist", 9, wall, (0, 5, 10, 15), seed=seed, awning=awning, slab="weathered_concrete")
    h.fill(6, 1, 5, 6, 14, 13, h.sides); h.clear(6, 1, 6, 6, 2, 6)
    h.flat(); h.patina(14, 6)
    for level in range(3): h.up(level, 7, 12, N, "weathered_concrete_stairs", "weathered_concrete")
    h.stairhead(5, 5, 8, 12, (5, 8), W)
    h.face(S, """
 GGgGG
 GgDDG D
 XXDDX D""", open=True)
    h.face(S, " rrrrr f", y=7); h.face(S, " rrrrr f\n rrrrr", y=12)
    h.hang(S, "aaaaaa e", y=4)
    h.hang(S, "_______", y=10); h.hang(S, "     x", y=8); h.hang(S, "x   v", y=14)
    for y in range(1, 14):
        if y not in (4, 10): h.back(0, y, 15, N, "downpipe")
    h.sign(2, 5, "pharmacy"); h.sign(8, 6, "dentist")
    h.face(N, " f DD  s\n   DD", door="apartment_door"); h.face(N, " s     s", y=7); h.face(N, " f f   s", y=12)
    # the shop: what was worth anything went first; the back room was forced
    h.room(0, """
mp

##/##

cc Kc

e   e
e   w
e
""", {"m": "medicine_cabinet@S", "c": "reception_counter@S", "K": "cash_register_counter@S", "p": "paper_box_stack@S", "e": f"pharmacy_glass_cabinet[condition={'collapsed' if seed % 2 else 'empty'}]", "w": "pharmacy_glass_cabinet[condition=stocked]"})
    h.floor(0, "mall_terrazzo_tile", 1, 5, 5); h.put(4, 1, 13, "standing_board[facing=north,text=1]"); h.litter(0, 7); h.pin(0, {(5, 9): "quarantine_notice_board@W", (1, 9): "bunker_wall_clock[state=broken]@E"})
    # the dentist: two chairs behind the desk where the bills were paid
    h.fill(6, 6, 13, 6, 7, 13, None)
    h.room(1, """
m  B
w
     /
w B
###+#

d   c

bbn
""", {"n": "planter@N", "m": "medicine_cabinet@E", "B": "barber_chair@W", "w": "scrub_sink@E", "d": "steel_bookshelf[condition=empty]@E", "c": "reception_counter@W", "b": "waiting_bench@N"}, x=1)
    h.floor(1, "clinical_tile", 1, 5, 5); h.back(2, 7, 5, N, "xray_lightbox[state=off]"); h.litter(1, 5); h.pin(1, {(5, 12): "military_bulletin_board@W"})
    for x, z in ((4, 5), (3, 8)): h.put(x, 9, z, "surgical_lamp[state=off,facing=south]")
    # over it: the family's rooms, packed for leaving
    h.fill(6, 11, 13, 6, 12, 13, None); h.floor(2, "pier_timber_planks", 1, 5, 5); h.mats(2, 1, 9, 5, 13)
    h.room(2, """
kSF

     /
##+##
T
   t
f

v p
""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "F": "kitchen_counter@S", "T": "tansu@E", "t": "low_table", "f": "futon@S", "v": "tv_old@N", "p": "paper_box_stack@N"})
    h.litter(2, 3)
    h.big(1, 16, 5, "rooftop_ac_unit", S); h.put(3, 16, 12, "tv_antenna[facing=south]")
    h.yard(5, things={(1, 3): "ac_outdoor_unit", (2, 3): "ac_outdoor_unit", (6, 2): "oil_drum"})
    h.marker(3, 1, 11, chance=.2)
    return h


def greengrocer(seed, wall="town_wood_siding", tile="roof_tin_red"):
    """The whole ground floor open to the street under a tin roof, crates out on the pavement as on any morning."""
    h = House("greengrocer", 8, wall, (0, 5, 9), front=13, seed=seed)
    h.gable(tile, ridge="z", over=0)
    h.up(0, 6, 11, N)
    h.face(S, """
 ------
 ......
 ......""")
    h.face(S, "  ssss\n  ssss", y=6)
    if seed % 3 == 1: h.face(S, "    ==\n    ==\n    ==")
    h.hang(S, "tttttttt", y=4); h.hang(S, "  !!!!", y=6)
    h.fill(0, 4, 15, 7, 4, 15, f"{tile}_slab")
    h.sign(2, 5, "greengrocer")
    for x in (0, 7): h.fill(x, 1, 15, x, 3, 15, "timber_post"); h.put(x, 4, 15, "pier_timber_slab")
    h.face(N, " s DD\n   DD", door="apartment_door"); h.face(N, "  s", y=7)
    h.room(0, """
C

b

 a  a
 aa K

b
""", {"C": "chest_freezer@S", "b": "crate_stack", "a": "folding_table@S", "K": "folding_table@W"})
    for x, y, z, what in ((2, 1, 14, "crate_stack"), (3, 1, 14, "planter[facing=south]"), (1, 1, 14, "crate_stack"), (6, 1, 14, "crate_stack"), (2, 2, 9, "shrub" if seed % 2 else "leaf_litter[facing=north]")):
        h.put(x, y, z, what)
    h.litter(0, 5, ("leaf_litter", "scattered_papers"))
    h.mats(1, 1, 9, 5, 12)
    h.room(1, """
bb  b



T   #
  t
f

""", {"b": "crate_stack", "T": "tansu@E", "t": "low_table", "f": "futon@S"})
    h.litter(1, 3)
    h.yard(5, things={(1, 3): "crate_stack", (2, 2): "wood_debris"})
    return h


def places():
    for i in range(3):
        c, g = chemist(i, ("town_tile_white", "town_plaster_ochre", "town_plaster_white")[i], ("green", "blue", "green")[i]), greengrocer(i, tile=("roof_tin_red", "roof_tile_grey", "roof_tin_red")[i])
        yield row(f"shops_chemist_{i + 1}", [c, g] if i != 1 else [g, c], i, "a chemist's with a dentist over it, a greengrocer's under a tin roof")
