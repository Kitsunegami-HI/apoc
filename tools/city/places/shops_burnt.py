"""A liquor store with a tiled roof like a storehouse, and the timber house beside it that burned: its roof is open to the sky and one half of its upper floor
came down, so a heap of it now leads up."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 5, "homes": 1}


def burnt(seed, wall="town_wood_siding", tile="roof_tile_grey"):
    """It was somebody's hat shop. What stands is the frame."""
    h = House("burnt", 8, wall, (0, 5, 9), seed=seed)
    h.gable(tile, ridge="z" if seed % 2 else "x", over=0 if seed % 2 else 1); h.up(0, 1, 11, N)
    h.face(S, """
 ....||
 ....||
 ......""" if seed % 2 == 0 else """
 ||....
 ......
 ..||..""")
    h.face(S, "  .. ..\n  .. ..", y=6)
    h.hang(S, "^^^^^^^^", y=4)
    h.face(N, "   .\n   .", y=1); h.face(N, "  .  .", y=7)
    h.face(E, "    . .", y=3); h.face(E, "    .", y=7)
    h.room(0, """
  p  K

    ###




  t
""", {"p": "wood_debris", "K": "kitchen_sink@S", "t": "wood_debris"})
    h.room(1, """
  w

  ## ##
     T

  f
""", {"w": "wood_debris", "T": "tansu@S", "f": "wood_debris"})
    h.char(9)
    # the roof fell in, and with it the half of the floor away from the stair
    h.crumble(4, 13, 10, 5.4, rag=.5)
    h.crumble(6, 6, 11, 2.4)
    h.rubble(4, 8, 6, 13, much=.45, big=.12)
    for x, z in ((5, 11), (6, 10), (6, 11), (6, 12), (5, 12)): h.put(x, 1, z, "crate_stack" if (x, z) in ((6, 11), (6, 12)) else "roof_debris")
    h.put(6, 2, 11, "wood_debris"); h.put(6, 1, 9, "commercial_safe[facing=west]" if seed % 2 else "steel_footlocker[facing=west]")
    h.note("closed", 7, 4, 4, 7, 9, 14)          # tops of a broken wall
    h.yard(5, things={(2, 2): "wood_debris", (2, 3): "gas_meter", (6, 3): "oil_drum"})
    return h


def liquor(seed, wall="town_plaster_white", tile="roof_tile_grey"):
    """The oldest shop of the street, white walls and heavy tiles; barrels and crates, the dearest bottles went first."""
    h = House("liquor", 9, wall, (0, 5, 10), seed=seed, awning="green")
    h.gable(tile); h.patina(10, 5); h.up(0, 7, 11, N)
    h.face(S, """
 ==GGG-
 ==GDD.
 =%GDD.""" if seed % 2 == 0 else """
 GgGG==
 GDDG~=
 GDDG =""", open=True)
    h.face(S, "  ss ss\n  ss ss", y=7)
    h.hang(S, "^^^^^^^^^", y=4); h.hang(S, "  !! !!", y=7); h.sign(3, 5, "liquor")
    if seed % 2: h.put(6, 1, 14, h.wall)
    h.big(0, 1, 15, "drink_machine_red", S); h.big(1 if seed % 2 == 0 else 7, 1, 15, "drink_machine_blue", S)
    h.put(8, 1, 15, "crate_stack"); h.put(8, 2, 15, "crate_stack")
    h.fill(0, 1, 14, 0, 1, 14, "weathered_concrete"); h.fill(8, 1, 14, 8, 1, 14, "weathered_concrete")
    h.face(N, " f  DD\n    DD", door="apartment_door"); h.face(N, "  s  s", y=7)
    h.room(0, """
C c

cc

   s s
   s s
   e s
b
bb   K
""", {"C": "display_cooler[state=broken]@S", "c": "crate_stack", "s": "supermarket_shelf[condition=empty]@W", "e": "supermarket_shelf[condition=stocked]@W", "b": "crate_stack", "K": "cash_register_counter@N"})
    h.put(1, 2, 7, "crate_stack"); h.put(1, 2, 13, "crate_stack"); h.litter(0, 5, ("broken_glass_debris", "broken_glass_debris", "scattered_papers"))
    h.mats(1, 1, 9, 5, 13)
    h.room(1, """
kSc   
       
       
##+##
T
   t
   u
f    v

""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "c": "kitchen_counter@S", "T": "tansu@E", "t": "low_table", "u": "floor_cushion", "f": "futon@S", "v": "tv_old@W"})
    h.litter(1, 4)
    h.yard(5, things={(1, 3): "crate_stack", (2, 3): "crate_stack", (7, 3): "ac_outdoor_unit"})
    return h


def places():
    for i in range(3):
        a, b = burnt(i, "town_wood_siding", ("roof_tile_grey", "roof_tin_red", "roof_tile_grey")[i]), liquor(i, ("town_plaster_white", "town_tile_white", "town_plaster_grey")[i])
        yield row(f"shops_burnt_{i + 1}", [b, a] if i == 0 else [a, b], i, "a liquor store, and a timber house that burned down to its frame")
