"""The clinic of the quarter: two storeys in white tiles behind a little forecourt, wards over the consulting rooms, a steel stair down its flank."""
from kits.shops import House, lane
from lib.canvas import E, N, S, W, Place

TOWNS = {"shops": 3, "homes": 2, "centre": 1}


def clinic(seed, wall="town_tile_white", band="mall_cladding_green"):
    """Waiting room, records, consulting and X-ray below; two wards and the nurses above; the roof where the sheets hung."""
    h = House("clinic", 14, wall, (0, 5, 10), back=2, front=11, seed=seed, sides="town_plaster_white", slab="weathered_concrete", ground="clinical_tile")
    r = h.rng
    h.inside_door = "hospital_swing_door"
    h.flat(); h.patina(14, 6)
    h.fill(1, 5, 3, 12, 5, 10, "clinical_tile"); h.fill(0, 5, 11, 13, 5, 11, band)
    for level in (0, 1): h.up(level, 12, 9, N, "clinical_tile_stairs", "clinical_tile")
    h.stairhead(10, 3, 13, 10, (10, 8), W)
    h.face(S, """
 rrr GGGG rr
 rrr GDDG rr
     GDDG""" if seed == 0 else """
 rrr XGGX rr
 rrr GDDX rr
     GDDX""", open=True)
    h.face(S, " rrr rrrr rrr\n rrr rrrr rrr", y=7)
    h.hang(S, "x        x", y=7)
    h.sign(13, 5, "doctor"); h.back(4, 2, 12, N, "hospital_wayfinding_sign[symbol=clinic]")
    h.face(N, "  s  DD   s\n     DD", door="apartment_door"); h.face(N, "  s  s  s", y=7)
    h.room(0, """
FpM#    #  G
   #   d#
   # Dc #   g
#+####/###/#
  k        #
 cK        #
     bb    #
p b    b m #""", {"F": "medical_file_cabinet@S", "M": "medicine_cabinet@S", "d": "medical_screen@W", "D": "office_desk@N", "c": "swivel_chair@W", "G": "medical_screen@S", "g": "wheelchair@W",
                  "k": "reception_counter@E", "K": "cash_register_counter@E", "b": "waiting_bench@S", "p": "planter@S", "m": "magazine_rack@N"}, inner="clinical_tile")
    for y in range(1, 5): h.put(12, y, 10, None)
    h.put(9, 2, 3, "xray_lightbox[facing=south]"); h.put(10, 2, 3, "xray_lightbox[facing=south]")
    h.litter(0, 8, ("scattered_papers", "scattered_papers", "broken_glass_debris", "leaf_litter"))
    h.room(1, """
TS#n r#
  /   /
  #g i#
########+##
B B B  #
f f f  / s
       # W
 i i  w#
""", {"T": "toilet_home@S", "S": "scrub_sink@S", "n": "pharmacy_glass_cabinet[condition=stocked]@S", "r": "medical_refrigerator@S", "g": "folding_chair@E", "i": "iv_stand", "B": "hospital_ward_bed_head@S", "f": "hospital_ward_bed_foot@S",
           "s": "steel_wardrobe@W" if seed else "paper_box_stack@W", "W": "washing_machine@W", "w": "wheelchair@N"}, inner="clinical_tile")
    for y in (6, 7, 8, 9): h.put(11, y, 6, None)
    h.litter(1, 6, ("scattered_papers", "broken_glass_debris"))
    for x, z in ((3, 8), (8, 8), (6, 4)): h.put(x, 4, z, "mall_ceiling_light[state=broken]"); h.put(x, 9, z, "mall_ceiling_light[state=off]")
    h.big(1, 11, 4, "rooftop_water_tank", S); h.big(5, 11, 4, "rooftop_ac_unit", S)
    for x in (3, 6): h.put(x, 11, 8, "laundry_rack[facing=south]")
    h.yard(6, things={(2, 1): "oil_drum", (9, 1): "ac_outdoor_unit", (10, 1): "ac_outdoor_unit"})
    # out over the flank
    h.door(13, 6, 4, E, "hospital_swing_door", "left", True)
    c = lane(h, E, 2)
    c.stairs(14, 1, 9, N, 5, 1, "steel_stairs"); c.fill(14, 5, 3, 15, 5, 4, "metal_catwalk")
    for x in (14, 15): c.put(x, 6, 3, "catwalk_railing[facing=north]")
    c.put(15, 6, 3, "catwalk_railing[facing=east]"); c.put(15, 6, 4, "catwalk_railing[facing=east]")
    # the forecourt
    c.fill(0, 0, 12, 15, 0, 14, "sidewalk_paver")
    c.fill(5, 4, 12, 8, 4, 13, "concrete_canopy[facing=south]"); c.fill(5, 1, 13, 5, 3, 13, "weathered_concrete_wall"); c.fill(8, 1, 13, 8, 3, 13, "weathered_concrete_wall")
    for x in (0, 1, 2, 3, 10, 11, 12): c.put(x, 1, 14, "planter[facing=south]")
    c.put(3, 1, 12, "wheelchair[facing=east]"); c.big(10, 1, 12, "bicycle", S)
    c.put(4, 1, 14, "quarantine_notice_board[facing=south]") if seed == 1 else c.put(9, 1, 13, "street_bench[facing=south]")
    if seed == 1:
        for x, z in ((10, 13), (12, 13)): c.put(x, 1, z, "body_bag[facing=south]")
        c.put(6, 1, 15, "traffic_barrier[facing=south]")
    return c


def places():
    for i, (wall, band) in enumerate((("town_tile_white", "mall_cladding_green"), ("town_plaster_ochre", "mall_cladding_ivory"))):
        p = Place(f"shops_clinic_{i + 1}", seed=i, about="a clinic of two storeys behind a forecourt", fronts=False)
        p.paste(clinic(i, wall, band), 0, 0, 0)
        if i: p.marker(3, 6, 10, chance=.25)
        yield p
