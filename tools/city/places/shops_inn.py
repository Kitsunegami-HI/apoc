"""An inn of three wooden storeys with galleries to the street, and a butcher's one storey high with a big front of sheets and its flat roof behind."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 4, "homes": 2, "centre": 1}


def inn(seed, wall="town_wood_siding", tile="roof_tile_grey"):
    """A hall with racks for shoes, a stair, two rooms a floor along a passage; the last guests never paid."""
    h = House("inn", 10, wall, (0, 5, 9, 13), front=13, seed=seed, doors="sliding_door_wood")
    h.inside_door = "sliding_door_wood"
    h.gable(tile); h.patina(16, 6)
    h.up(0, 8, 11, N); h.up(1, 8, 11, N, under=None)
    h.face(S, """
  |||||| f
 f|DDff| f
  |DD  |""", open=True)
    for y in (6, 10):
        h.face(S, " DDssss s\n DDssss s", y=y, open=h.rng.random() < .5)
        h.fill(0, y - 1, 14, 8, y - 1, 14, "pier_timber_slab[type=top]")
        for x in range(9): h.back(x, y, 14, S, "balcony_railing")
    h.put(8, 10, 14, None); h.put(8, 9, 14, None); h.back(7, 10, 14, S, "balcony_railing")
    h.put(3, 4, 14, "lantern_red[facing=south,text=1]"); h.put(6, 4, 14, "lantern_red[facing=south,text=1]")
    for y in range(1, 13): h.put(9, y, 14, "downpipe[facing=south]") if y not in (6, 7, 8) else None
    h.big(9, 6, 14, "blade_sign_hotel", S)
    h.put(1, 1, 14, "planter[facing=south]"); h.put(7, 1, 14, "planter[facing=south]"); h.put(2, 1, 14, "standing_board[facing=south,text=1]")
    h.face(N, "  s  DD\n     DD", door="apartment_door")
    for y in (7, 11): h.face(N, "  s   s", y=y)
    h.room(0, """
BB  k S
  +
###
   #/##
c  #  x
K  #   
      b
""", {"B": "bathtub_home@S", "k": "kitchen_stove@S", "S": "kitchen_sink@S", "c": "reception_counter@E", "K": "cash_register_counter@E", "x": "shoe_rack@W", "b": "street_bench@W"}, inner="town_plaster_white")
    h.floor(0, "pier_timber_planks"); h.floor(0, "clinical_tile", 1, 5, 2, 6); h.litter(0, 5, ("leaf_litter", "scattered_papers")); h.pin(0, {(5, 10): "bunker_wall_clock[state=off]@E", (3, 12): "military_bulletin_board@W"})
    rooms = ["""
T   p#
  t  /
f    #
######
u    #
 utu /
f    #
 v  p#""", """
f    #
f    +
     #
######
 w u #
  t  +
cu   #
  q  #"""]
    kit = {"T": "tansu@E", "t": "low_table", "f": "futon@E", "u": "floor_cushion", "v": "tv_old@N", "w": "wood_debris", "c": "cardboard_boxes@E", "p": "planter@S", "q": "magazine_rack@N"}
    for level in (1, 2):
        h.mats(level, 1, 5, 5, 7); h.mats(level, 1, 9, 5, 12)
        plan = rooms[(level + seed) % 2]
        h.room(level, plan, kit, inner="town_plaster_white"); h.litter(level, 3, ("scattered_papers", "leaf_litter"))
    h.yard(4, things={(1, 3): "gas_meter", (2, 2): "laundry_rack", (8, 2): "crate_stack"})
    h.marker(7, 6, 12, chance=.2)
    return h


def butcher(seed, wall="town_plaster_white", band="mall_cladding_red"):
    """Cutlets over the counter to the street, a cold room behind. Its flat roof is a way between the houses: a ladder goes up at the back."""
    h = House("butcher", 7, wall, (0, 5), seed=seed, awning="red", slab="weathered_concrete")
    h.fill(1, 5, 5, 5, 5, 13, "town_roof_felt")
    for x in (0, 6): h.fill(x, 6, 4, x, 6, 14, h.sides)
    h.fill(0, 6, 4, 6, 6, 4, h.sides); h.clear(1, 6, 4, 1, 6, 4)
    h.shield(4); h.fill(0, 7, 14, 6, 8, 14, band); h.patina(6, 5)
    h.face(S, """
 GG...
 DD...
 DD###""", open=True)
    if seed % 3 == 2: h.face(S, "   ==~\n   ==", y=2)
    h.hang(S, "aaaaaaa", y=4); h.sign(2, 7, "butcher")
    h.face(N, "   fDD\n    DD", door="apartment_door")
    h.ladder(1, 1, 3, 5, S)
    h.room(0, """
F
#/###



  dsd

""", {"F": "chest_freezer@S", "d": "display_showcase@S", "s": "display_showcase@S"}, inner="clinical_tile")
    h.put(5, 1, 13, "cash_register_counter[facing=south]"); h.put(3, 1, 13, "display_showcase[facing=south]"); h.put(1, 1, 8, "kitchen_sink[facing=east]"); h.put(1, 1, 9, "kitchen_counter[facing=east]")
    h.floor(0, "clinical_tile"); h.litter(0, 4); h.pin(0, {(5, 9): "bunker_wall_clock[state=broken]@W"})
    h.big(3, 6, 6, "rooftop_ac_unit", S); h.put(5, 6, 10, "roof_vent"); h.put(2, 6, 11, "crate_stack"); h.put(4, 6, 12, "laundry_rack[facing=south]")
    h.big(0, 1, 15, "drink_machine_red", S) if seed % 2 else h.put(0, 1, 15, "crate_stack")
    h.yard(3, things={(3, 3): "ac_outdoor_unit"})
    return h


def places():
    for i in range(3):
        a, b = inn(i, ("town_wood_siding", "town_plaster_ochre", "town_plaster_white")[i], ("roof_tile_grey", "roof_tile_grey", "roof_tin_red")[i]), butcher(i, ("town_plaster_white", "town_tile_white", "town_plaster_grey")[i], ("mall_cladding_red", "mall_cladding_yellow", "mall_cladding_green")[i])
        yield row(f"shops_inn_{i + 1}", [a, b] if i != 1 else [b, a], i, "an inn of three wooden storeys, a butcher's of one", fronts=False)
