"""A café in brown tiles, a tobacconist with a hatch to the street, and a drinking house with a steel stair to the bar over it, in the slit between."""
from kits.shops import House, lane, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 6, "centre": 1}


def cafe(seed, wall="town_tile_brown", awning="green"):
    """Two rooms of small tables, one over the other; upstairs somebody read by the window to the end."""
    h = House("cafe", 6, wall, (0, 5, 10), seed=seed, awning=awning)
    h.flat(); h.patina(8, 6)
    h.up(0, 1, 6, S)
    h.face(S, """
 xGGg
 DGGg
 D###""")
    h.face(S, " rr r\n rr r", y=7)
    h.hang(S, "aaaaaa", y=4); h.sign(1, 5, "cafe"); h.hang(S, "   x", y=8)
    h.fill(0, 10, 14, 5, 10, 14, "weathered_concrete")
    h.put(3, 1, 15, "planter[facing=south]"); h.put(4, 1, 15, "planter[facing=south]"); h.put(0, 1, 15, "standing_board[facing=south,text=0]")
    h.face(N, "  sD\n   D", door="apartment_door"); h.face(N, "   s", y=7)
    h.room(0, """
 QS


 cc
 oo

   H
   t
   h""", {"Q": "kitchen_stove@S", "S": "kitchen_sink@S", "c": "izakaya_counter@S", "o": "bar_stool", "t": "food_court_table@S", "h": "folding_chair@N", "H": "folding_chair@S"})
    h.floor(0, "pier_timber_planks"); h.put(2, 1, 13, "magazine_rack[facing=north]"); h.litter(0, 3); h.pin(0, {(4, 11): "mall_neon_sign[state=off]@W", (4, 7): "bunker_wall_clock[state=off]@W"})
    h.room(1, """
  bB

   H
   t
   h

  H
  t
""", {"b": "steel_bookshelf[condition=empty]@S", "B": "steel_bookshelf[condition=stocked]@S", "t": "food_court_table@S", "h": "folding_chair@N", "H": "folding_chair@S"})
    h.litter(1, 4, ("scattered_papers",))
    h.big(3, 11, 6, "rooftop_ac_unit", S); h.put(2, 11, 11, "tv_antenna[facing=south]")
    h.yard(2, things={(1, 3): "ac_outdoor_unit", (4, 2): "crate_stack"})
    return h


def tobacco(seed, wall="town_plaster_white", tile="roof_tile_grey"):
    """Four strides wide: a hatch, a till, a stool; the old woman slept over it."""
    h = House("tobacco", 5, wall, (0, 4, 8), seed=seed)
    h.gable(tile); h.patina(6, 5)
    h.up(0, 3, 10, N)
    h.face(S, "   g\n D..\n D##", door="sliding_door_wood", open=True)
    h.face(S, " ss\n ss", y=6)
    h.hang(S, "ttttt" if "tin" in tile else "^^^^^", y=4); h.hang(S, " !!", y=6)
    h.sign(1, 5, "tobacco")
    h.big(4, 1, 15, "drink_machine_white", S)
    h.face(N, " D\n D", door="apartment_door"); h.face(N, " s", y=6)
    h.room(0, """
  p



b
b

 o
 cK""", {"p": "paper_box_stack", "b": "supermarket_shelf[condition=empty]@E", "o": "bar_stool", "c": "display_showcase@S", "K": "cash_register_counter@S"})
    h.litter(0, 3, ("scattered_papers",))
    h.mats(1, 1, 8, 2, 13)
    h.room(1, """
kS


T

f
 
 t
v""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "T": "tansu@E", "f": "futon@S", "t": "low_table", "v": "tv_old@E"})
    h.yard(2, things={(3, 3): "gas_meter"})
    return h


def drinks(seed, wall="town_wood_siding", tile="roof_tin_red"):
    """Five wide, a bar below and one above it that has only the stair of steel in the slit to the west; a ladder down from its landing to the yards."""
    h = House("drinks", 5, wall, (0, 5, 10), seed=seed, awning="red", doors="sliding_door_wood")
    h.shield(3); h.gable(tile, over=0); h.patina()
    h.face(S, " |||\n DDf\n DD#"); h.face(S, " rrr", y=8)
    h.hang(S, " nn l", y=3); h.hang(S, "ttttt", y=4); h.hang(S, "   x", y=9)
    h.sign(1, 5, "izakaya")
    h.face(N, "  D\n  D", door="apartment_door"); h.face(N, " s", y=7)
    h.room(0, """
Q
S

cc
oo


t
b""", {"Q": "kitchen_stove@E", "S": "kitchen_sink@E", "c": "izakaya_counter@S", "o": "bar_stool", "t": "low_table", "b": "floor_cushion"})
    h.put(3, 1, 13, "crate_stack"); h.litter(0, 3)
    h.room(1, """
FQ


 cc
 oo

b
t
b""", {"F": "home_fridge@S", "Q": "kitchen_sink@S", "c": "izakaya_counter@S", "o": "bar_stool", "b": "waiting_bench@E", "t": "low_table"})
    h.litter(1, 4)
    h.yard(2, things={(4, 3): "ac_outdoor_unit"})
    h.door(0, 6, 7, W, "apartment_door", "left", True)
    c = lane(h, W)
    c.stairs(0, 1, 13, N, 5, 1, "steel_stairs"); c.fill(0, 5, 6, 0, 5, 8, "metal_catwalk")
    c.put(0, 6, 6, "catwalk_railing[facing=south]")
    c.big(1, 7, 15, "blade_sign_snack", S)
    c.put(0, 1, 5, "oil_drum"); c.put(0, 1, 0, "town_block_wall")
    return c


def places():
    yield row("shops_cafe_1", [cafe(0), tobacco(0), drinks(0)], 0, "a café, a tobacconist, a drinking house with a bar over it")
    yield row("shops_cafe_2", [cafe(1, "town_plaster_white", "red"), drinks(1, "town_plaster_ochre", "roof_tile_grey"), tobacco(1, "town_wood_siding", "roof_tin_red")], 1, "a café, a drinking house with a bar over it, a tobacconist")
    yield row("shops_cafe_3", [tobacco(2, "town_plaster_ochre"), cafe(2, "town_plaster_grey", "blue"), drinks(2, "town_corrugated_rust")], 2, "a tobacconist, a café, a drinking house with a bar over it")
