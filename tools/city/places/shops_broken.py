"""Three storeys of concrete whose corner came down with the last earthquake, so that its rooms stand open and the heap is a way up; and an old sweet shop, spared."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 5, "homes": 1, "centre": 1}


def broken(seed, wall="town_plaster_grey", band="mall_cladding_green"):
    """A shoe shop, a school of the abacus over it, a room to let on top. `band` is the colour of the shop's sign, or what is left of it."""
    h = House("broken", 9, wall, (0, 5, 10, 15), seed=seed, awning="blue", slab="weathered_concrete")
    h.flat(); h.patina(18, 7)
    for level in range(3): h.up(level, 1, 12, N, "weathered_concrete_stairs", "weathered_concrete")
    h.face(S, """
 GgGGgG-
 DDGGgG~
 DDGGG= """, open=True)
    h.face(S, " rrrrrrr\n rrrrrrr", y=7); h.face(S, " ss ss s\n ss ss s", y=12)
    h.fill(0, 5, 14, 8, 5, 14, band); h.hang(S, "_________", y=10); h.hang(S, "   x", y=8); h.hang(S, "x", y=13)
    h.face(N, "   s DD\n     DD", door="apartment_door"); h.face(N, "   s s", y=7); h.face(N, "   s s", y=12)
    h.room(0, """
  pp

     xx


  xx
  xx

""", {"p": "paper_box_stack", "x": "shoe_rack@S"})
    h.swap(1, 1, 5, 7, 1, 13, "shoe_rack[facing=south]", "supermarket_shelf[condition=collapsed,facing=south]")
    h.put(6, 1, 7, "shoe_rack[facing=south]"); h.put(3, 1, 7, "cash_register_counter[facing=south]"); h.litter(0, 5, ("scattered_papers", "broken_glass_debris"))
    h.room(1, """
  B  b



  d d d

  d d

""", {"B": "briefing_board@S", "b": "steel_bookshelf[condition=stocked]@S", "d": "low_table"})
    h.floor(1, "pier_timber_planks"); h.litter(1, 8, ("scattered_papers",))
    h.room(2, """
  kS T

  #+###


   w


""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "T": "steel_wardrobe@S", "w": "wood_debris"})
    h.floor(2, "pier_timber_planks"); h.litter(2, 4)
    h.big(3, 16, 5, "rooftop_water_tank", S); h.put(6, 16, 6, "tv_antenna[facing=south]")
    # the corner to the south-east, from the roof down to the slab over the shop, and more of it higher up
    r = h.rng
    h.crumble(8, 16, 13, 6.2 if seed % 2 else 5.6, rag=.4)
    h.crumble(9, 9, 14, 4.6, rag=.4)
    h.crumble(8, 5, 14, 2.4)
    for x, y, z in ((4, 15, 9), (5, 10, 10), (6, 10, 9), (5, 5, 13), (6, 5, 12), (4, 10, 13)):          # bars out of the broken edges
        for dx, dz, f in ((1, 0, E), (0, 1, S)):
            if h.get(x, y, z) and not h.get(x + dx, y, z + dz): h.put(x + dx, y, z + dz, f"rebar_burst[facing={f}]")
    # the heap: one climbs it from the pavement to the first floor
    for x, y, z, what in ((7, 1, 13, "weathered_concrete"), (7, 1, 12, "weathered_concrete"), (6, 1, 13, "weathered_concrete"), (7, 2, 12, "weathered_concrete"), (7, 2, 11, "weathered_concrete"), (7, 1, 11, "weathered_concrete"), (7, 1, 10, "weathered_concrete"),
                          (7, 2, 10, "weathered_concrete"), (7, 3, 11, "weathered_concrete_slab"), (7, 3, 10, "weathered_concrete"), (6, 1, 12, "weathered_concrete_slab"), (7, 2, 13, "weathered_concrete_slab"), (6, 1, 11, "weathered_concrete"), (6, 2, 11, "weathered_concrete_slab")):
        h.put(x, y, z, what)
    h.rubble(4, 10, 6, 13, y=1, much=.6, big=.35); h.rubble(5, 15, 8, 15, y=1, much=.8, big=.4); h.rubble(4, 9, 7, 13, y=6, much=.5, big=.15); h.rubble(2, 9, 5, 13, y=11, much=.3, big=.1)
    h.note("closed", 0, 14, 4, 8, 18, 14); h.note("closed", 8, 1, 4, 8, 14, 14); h.note("closed", 0, 4, 14, 8, 14, 14)
    h.yard(5, things={(2, 3): "ac_outdoor_unit", (7, 2): "concrete_rubble[size=medium]"})
    return h


def sweets(seed, wall="town_wood_siding", tile="roof_tin_red"):
    """Jars on low counters at a child's height, a bench before the door, the grandmother's room behind and over it."""
    h = House("sweets", 8, wall, (0, 4, 8), front=13, seed=seed, doors="sliding_door_wood")
    h.inside_door = "sliding_door_wood"
    h.gable(tile, ridge="z" if seed % 2 else "x", over=0 if seed % 2 else 1); h.up(0, 6, 10, N); h.patina(8, 5)
    h.face(S, "\n||||||||\n|gDDDDg|\n|#DDDD#|".replace("||||||||", " ||||||"), open=True)
    h.face(S, "  ssss\n  ssss", y=5)
    h.hang(S, "tttttttt" if "tin" in tile else "^^^^^^^^", y=4); h.hang(S, "  !!!!", y=5)
    h.put(1, 1, 14, "street_bench[facing=south]"); h.put(6, 1, 14, "standing_board[facing=south,text=1]"); h.put(0, 3, 14, "lantern_red[facing=south,text=1]"); h.sign(2, 7, "sweets")
    h.big(7, 1, 14, "drink_machine_red", S)
    h.face(N, "  s D\n    D", door="apartment_door"); h.face(N, "  s", y=5); h.hang(N, "tttttttt", y=4)
    h.room(0, """
 T
f  t
##+#

d
d  dd
d

""", {"T": "tv_old@S", "f": "floor_cushion", "t": "low_table", "d": "display_showcase@S"}, inner="town_plaster_white")
    h.mats(0, 1, 5, 2, 6); h.put(1, 1, 9, "display_showcase[facing=east]"); h.put(1, 1, 10, "display_showcase[facing=east]"); h.put(1, 1, 11, "chest_freezer[facing=east]"); h.put(5, 1, 10, "cash_register_counter[facing=south]")
    h.litter(0, 5)
    h.mats(1, 1, 8, 5, 12)
    h.room(1, """
kSc

#+###
T
  t
 
f   v
""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "c": "kitchen_counter@S", "T": "tansu@E", "t": "low_table", "f": "futon@S", "v": "tv_old@W"}, inner="town_plaster_white")
    h.litter(1, 3)
    h.yard(6, things={(1, 3): "ac_outdoor_unit", (4, 2): "crate_stack", (1, 2): "crate_stack"}); h.put(4, 2, 2, "crate_stack")          # one comes down from the roof by these
    return h


def places():
    for i in range(3):
        a, b = broken(i, ("town_plaster_grey", "town_tile_white", "town_plaster_ochre")[i], ("mall_cladding_green", "mall_cladding_blue", "mall_cladding_red")[i]), sweets(i, ("town_wood_siding", "town_plaster_white", "town_plaster_grey")[i], ("roof_tin_red", "roof_tile_grey", "roof_tile_grey")[i])
        yield row(f"shops_broken_{i + 1}", [b, a] if i != 1 else [a, b], i, "a sweet shop, and three storeys of concrete with their corner down", fronts=False)
