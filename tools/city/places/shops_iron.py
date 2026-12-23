"""An ironmonger's in rusting sheets and an electrical shop, three storeys of shop windows: what people came for when they still meant to stay."""
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 6, "homes": 2}


def ironmonger(seed, wall="town_corrugated_rust", tile="roof_tin_red"):
    """A shed with a shop front: racks picked clean, a bench at the back, a loft for timber and rope up a stair of steel."""
    h = House("ironmonger", 8, wall, (0, 6, 11), seed=seed, fate=((2, "whole"), (4, "broken"), (4, "boarded")))
    h.gable(tile, ridge="x"); h.up(0, 1, 11, N, "steel_stairs", None)
    h.face(S, " ss  ss\n ss  ss" if seed % 2 == 0 else "  rrrr\n  rrrr", y=8)
    h.face(S, """
 ==----
 ==....
 %%....
 %%....""" if seed % 2 == 0 else """
 --====
 ..====
 ..=%%=
 ..=%%=""")
    h.fill(0, 5, 14, 7, 5, 14, "mall_cladding_yellow" if seed % 2 else "mall_cladding_green")
    h.hang(S, "x      v", y=9); h.hang(S, "     k", y=5); h.sign(2, 5, "ironmonger")
    h.face(N, "    fD\n     D", door="apartment_door"); h.face(N, "   ff", y=8)
    h.room(0, """
  w  t



  s se
  s ss
  s ss
     e
  c
    K
""", {"w": "workbench_vise@S", "t": "industrial_toolbox@S", "s": "hardware_shelf[condition=empty]@W", "e": f"hardware_shelf[condition={'collapsed' if seed % 2 else 'stocked'}]@W", "c": "cable_reel@E", "K": "cash_register_counter@S"})
    h.litter(0, 5, ("scattered_papers", "wood_debris", "leaf_litter")); h.pin(0, {(6, 6): "electric_breaker[state=off]@W"})
    h.room(1, """
    pP


  r

   j  
   bB
""", {"p": "pallet_rack[condition=empty]@S", "P": "pallet_rack[condition=loaded]@S", "r": "cable_reel@S", "b": "crate_stack", "B": "paper_box_stack@N", "j": "wood_debris"})
    h.litter(1, 3, ("wood_debris", "scattered_papers"))
    h.put(6, 1, 15, "crate_stack"); h.put(1, 1, 15, "oil_drum"); h.put(0, 1, 15, "oil_drum")
    h.yard(6, things={(1, 3): "oil_drum", (2, 3): "wood_debris", (3, 2): "cable_reel"})
    return h


def electrician(seed, wall="town_plaster_grey", band="mall_cladding_blue"):
    """Sets piled in the window, a repair bench over the shop, and on top the room of whoever stayed to listen."""
    h = House("electrician", 9, wall, (0, 5, 10, 15), seed=seed, slab="weathered_concrete")
    h.flat(); h.patina(12, 6)
    for level in range(3): h.up(level, 1, 6, S, "weathered_concrete_stairs", "weathered_concrete")
    h.stairhead(0, 5, 3, 13, (3, 12), E)
    h.face(S, """
   GgGgG
 DDGggGG
 DDGggGG""", open=True)
    h.face(S, "   rrrrr\n   rrrrr", y=7); h.face(S, "  ss ss", y=12)
    for y in (5, 10): h.fill(0, y, 14, 8, y, 14, band)
    h.hang(S, "    x   ", y=12); h.hang(S, " v", y=8); h.hang(S, "x", y=5)
    h.sign(4, 5, "electric")
    h.face(N, "    f  D\n       D", door="apartment_door"); h.face(N, "    s", y=7); h.face(N, "    s", y=12)
    h.room(0, """
  pp


   cK


   e e
     e
   vV
""", {"p": "paper_box_stack@S", "c": "reception_counter@S", "K": "cash_register_counter@S", "e": "electronics_shelf[condition=empty]@W", "v": "tv_old@S", "V": "paper_box_stack@S"})
    h.put(6, 1, 11, f"electronics_shelf[condition={'stocked' if seed % 2 else 'collapsed'},facing=west]"); h.put(5, 1, 13, "tv_old[facing=south]"); h.put(6, 1, 13, "tv_old[facing=south]"); h.put(7, 1, 12, "tv_old[facing=west]")
    h.floor(0, "mall_terrazzo_tile"); h.litter(0, 6, ("broken_glass_debris", "scattered_papers", "broken_glass_debris")); h.pin(0, {(7, 9): "electric_breaker[state=off]@W"})
    # the bench: sets opened up and never closed again
    h.room(1, """
   s  s


   ddd



  t   b
     tb
""", {"s": "steel_bookshelf[condition=empty]@S", "d": "office_desk@N", "t": "tv_old@N", "b": "paper_box_stack@W"})
    h.put(5, 7, 8, "crt_monitor[facing=north]"); h.put(4, 6, 7, "swivel_chair[facing=south]"); h.put(4, 6, 5, "steel_bookshelf[condition=stocked,facing=south]"); h.floor(1, "pier_timber_planks"); h.litter(1, 5); h.pin(1, {(7, 8): "electric_breaker[state=broken]@W", (7, 10): "bunker_wall_clock[state=off]@W"})
    # the last one here: a set to listen with, a bed, boards over the glass
    h.room(2, """
   s f


     b

   R

 cc
""", {"s": "steel_wardrobe@S", "f": "field_stove[state=off]@S", "b": "sleeping_bag@S", "R": ["folding_table@S", "radio_station[state=off]@S"], "c": "crate_stack"}, z=6)
    h.floor(2, "pier_timber_planks"); h.litter(2, 4, ("scattered_papers",)); h.pin(2, {(7, 11): "briefing_board@W", (7, 10): "briefing_board@W", (7, 8): "military_bulletin_board@W"})
    h.put(5, 16, 6, "satellite_dish[facing=south]"); h.put(7, 16, 8, "satellite_dish[facing=south]"); h.put(5, 16, 11, "tv_antenna[facing=south]"); h.put(7, 16, 12, "tv_antenna[facing=west]"); h.put(6, 16, 5, "comms_antenna")
    h.yard(5, things={(2, 3): "ac_outdoor_unit", (5, 3): "cable_reel"})
    return h


def places():
    for i in range(3):
        a, b = ironmonger(i, tile=("roof_tin_red", "roof_tile_grey", "roof_tin_red")[i]), electrician(i, ("town_plaster_grey", "town_tile_white", "town_plaster_ochre")[i], ("mall_cladding_blue", "mall_cladding_red", "mall_cladding_blue")[i])
        yield row(f"shops_iron_{i + 1}", [a, b] if i != 1 else [b, a], i, "an ironmonger's and an electrical shop")
