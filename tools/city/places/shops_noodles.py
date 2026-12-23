"""Three narrow houses on one lot: a noodle shop, a second-hand bookshop, and a stack of snack bars."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 6, "centre": 2}


def ramen(seed, wall="town_tile_white", awning="red"):
    """The counter to the street, the kitchen behind it; the cook lived over it."""
    h = House("ramen", 6, wall, (0, 5, 10), seed=seed, awning=awning, doors="sliding_door_wood")
    h.shield(2); h.gable("roof_tin_red", over=0); h.patina()
    h.up(0, 4, 6, S)
    h.face(S, """
 ||Gg
 DDGg
 DD==""")
    h.face(S, " ssss\n ssss", y=7)
    h.hang(S, "aaaaaa\n nn l", y=3); h.hang(S, " !!!!", y=7); h.hang(S, " x  v", y=9)
    h.sign(1, 5, "ramen")
    h.face(N, "  fDD\n   DD", door="apartment_door"); h.face(N, " s", y=7)
    h.room(0, """
S
Q
Q
k
F

cc c
oo o""", {"S": "kitchen_sink@E", "Q": "kitchen_stove@E", "k": "kitchen_counter@E", "F": "home_fridge@E", "c": "izakaya_counter@S", "o": "bar_stool"})
    h.litter(0, 3)
    h.mats(1, 1, 8, 3, 13)
    h.room(1, """
BU

jj
T

f t

v
""", {"B": "bathtub_home@S", "U": "washing_machine@S", "j": "shoji_screen@S", "T": "tansu@E", "f": "futon@S", "t": "low_table", "v": "tv_old@E"})
    h.litter(1, 2)
    h.yard(3, things={(1, 3): "gas_meter", (2, 2): "crate_stack", (5, 3): "ac_outdoor_unit"})
    return h


def books(seed, wall="town_plaster_ochre", tile="roof_tile_grey"):
    """Low and old, set back behind a lean-to of tiles; shelves to the ceiling, boxes nobody sorted."""
    h = House("books", 6, wall, (0, 4, 9), front=13, seed=seed)
    h.gable(tile); h.patina(10, 6)
    h.up(0, 4, 10, N)
    h.face(S, " GDDx\n GDDx", open=True); h.face(S, " ssss\n ssss", y=6)
    h.hang(S, "^^^^^^" if "grey" in tile else "tttttt", y=4)
    h.sign(1, 5, "books")
    h.face(N, " D\n D", door="apartment_door"); h.face(N, "  s", y=6)
    h.room(0, """
  p
b K
b
b b
b b
b
b m
""", {"p": "paper_box_stack", "b": "steel_bookshelf[condition=empty]", "K": "cash_register_counter@S", "m": "magazine_rack@W"})
    h.put(1, 2, 7, "steel_bookshelf[condition=empty,facing=east]"); h.put(1, 2, 8, "steel_bookshelf[condition=empty,facing=east]")
    h.litter(0, 6, ("scattered_papers",))
    h.mats(1, 1, 8, 3, 12)
    h.room(1, """
kS


  T
f
  t
  p
""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "T": "tansu@W", "f": "futon@S", "t": "low_table", "p": "paper_box_stack@W"})
    h.litter(1, 3, ("scattered_papers",))
    h.put(0, 1, 14, "planter[facing=south]"); h.put(5, 1, 14, "standing_board[facing=south]")
    h.yard(1, things={(4, 3): "ac_outdoor_unit", (3, 2): "paper_box_stack"})
    return h


def snacks(seed, wall="town_tile_brown", lit="snack"):
    """A bar a floor, up one flight of stairs open to the street; the roof with the tank."""
    h = House("snacks", 6, wall, (0, 5, 10, 15), seed=seed, slab="weathered_concrete")
    h.flat(); h.patina(6, 6)
    for level in range(3): h.up(level, 4, 12, N, "weathered_concrete_stairs", "weathered_concrete")
    h.face(S, """
    .
 GG .
 DD .
 DD .""")
    for y in (5, 10):
        h.face(S, " rrrr", y=y + 2); h.hang(S, "x" if y == 10 else "  x", y=y + (1 if y == 10 else 3))
    h.hang(S, "______", y=5)
    h.hang(S, " aaa\n   l", y=3)
    h.sign(5, 6, lit); h.sign(5, 10, "snack")
    # three bars of one plan, and what became of each
    kit = {"Q": "kitchen_stove@S", "S": "kitchen_sink@S", "F": "home_fridge@S", "K": "kitchen_counter@S", "c": "izakaya_counter@S", "o": "bar_stool", "b": "waiting_bench@E", "t": "low_table",
           "s": "sleeping_bag@S", "w": "wood_debris", "C": "crate_stack", "m": "mess_table@S", "h": "folding_chair@E", "H": "folding_chair@W"}
    bars = ["QSF\n\n\ncc\noo\n\nb\nt", "KSK\n\n\ncc\n o\n w\n\nb w", "  C\n\n\n\nhmH\n\n\ns"]
    for level, plan in enumerate(bars[seed % 3:] + bars[:seed % 3]):
        h.floor(level, "pier_timber_planks", 1, 5, 3); h.room(level, plan, kit); h.litter(level, 4)
        h.pin(level, {(1, 10): "mall_neon_sign[state=off]@E"} if "c" in plan else {(1, 10): "military_bulletin_board@E"})
    h.big(1, 16, 5, "rooftop_water_tank", S); h.put(1, 16, 11, "tv_antenna[facing=south]"); h.put(2, 16, 9, "roof_vent")
    h.face(N, " s", y=2); h.face(N, " s", y=7); h.face(N, " s", y=12)
    h.yard(3, things={(1, 3): "ac_outdoor_unit"})
    return h


def places():
    yield row("shops_noodles_1", [ramen(0), books(0), snacks(0)], 0, "noodles, second-hand books, a stack of snack bars")
    yield row("shops_noodles_2", [snacks(1, "town_plaster_grey"), ramen(1, "town_plaster_ochre", "blue"), books(1, "town_wood_siding")], 1, "snack bars, noodles, second-hand books")
    yield row("shops_noodles_3", [books(2, "town_plaster_white", "roof_tin_red"), snacks(2, "town_tile_white"), ramen(2, "town_wood_siding", "green")], 2, "second-hand books, snack bars, noodles")
