"""The pachinko hall: a whole lot of it, a front of coloured sheets with its name down both sides and a hoarding on the roof bigger than the shop."""
from kits.offices import billboard
from kits.shops import House, row
from lib.canvas import E, N, S, W

TOWNS = {"shops": 4, "centre": 3}
SIGN = """
rrrrrrrrrrrr
ryyrryyrryyr
yrryyrryyrry
ryyrryyrryyr
rrrrrrrrrrrr"""


def hall(seed, band="mall_cladding_red", spark="mall_cladding_yellow"):
    """The hall with its islands of machines, the counter for prizes; over it the office with the safe, where the staff changed, and a store of machines for repair."""
    h = House("hall", 16, "mall_cladding_ivory", (0, 6, 11), back=2, front=13, seed=seed, sides="town_plaster_grey", slab="weathered_concrete", ground="mall_terrazzo_tile")
    r = h.rng
    h.inside_door = "hospital_swing_door"
    h.flat(); h.patina(20, 7)
    h.up(0, 14, 10, N, "weathered_concrete_stairs", "weathered_concrete"); h.up(1, 14, 10, N, "weathered_concrete_stairs", "weathered_concrete")
    h.stairhead(12, 3, 15, 11, (12, 9), W)
    # the front
    h.fill(0, 5, 13, 15, 6, 13, band); h.fill(0, 1, 13, 0, 12, 13, band); h.fill(15, 1, 13, 15, 12, 13, band)
    for x in (4, 11): h.fill(x, 7, 13, x, 11, 13, band)
    h.face(S, """
 GGGGGGGGGGGGGG
 GgGgGGGGGGgGgG
 ==GgDDXDDgG%==
 ==GgDDXDDgG%==""" if seed % 2 == 0 else """
 GGGGGGGGGGGGGG
 GGgG-GGGG-=GgG
 GG=-DDGDD-=GG
 GG=-DDGDD-=GG """, open=True)
    h.face(S, "     rrrrrr\n rrr rrrrrr rrr", y=9)
    h.hang(S, "________________", y=5)
    for x in (1, 14): h.sign(x, 7, "pachinko")
    h.hang(S, "  x         x", y=8)
    billboard(h, 2, 13, 12, 13, 5, band); h.note("closed", 2, 12, 12, 13, 18, 12)          # between the struts
    gone = {(9, 4), (10, 4), (10, 3)} if seed % 2 == 0 else {(4, 2), (3, 2), (3, 1), (11, 4)}
    for j, line in enumerate(SIGN.strip().split("\n")):
        for i, ch in enumerate(line):
            y = 17 - j
            if (i, y - 13) in gone: h.put(2 + i, y, 13, None)
            elif ch == "y": h.put(2 + i, y, 13, spark)
    h.face(N, "   s  s   DD\n          DD", door="apartment_door"); h.face(N, "  s   s   s", y=8)

    # the hall: islands of machines back to back, a stool to each
    a, b = ["pachinko_machine[state=off]@N", band], ["pachinko_machine[state=off]@S", band]
    h.room(0, """
.
   oo o ooo
   aaaa aaaa
   bbbb bbbb
   o o  oo o
    o  o o
k  aaaa aaa
K  bbbb bbb
p   oo  o o
q
""", {"a": a, "b": b, "o": "bar_stool", "k": "display_showcase@E", "K": "cash_register_counter@E", "p": "display_showcase@E", "q": "paper_box_stack@E"})
    for (x, y, z), l in list(h.cells.items()):          # one in four had its glass put in
        if "pachinko_machine" in l.state and "half=lower" in l.state and r.random() < .25: h.put(x, y, z, l.state.replace("half=lower,", "").replace("state=off", "state=broken"))
    h.note("closed", 3, 4, 5, 12, 5, 11)            # the tops of the islands
    h.litter(0, 9, ("scattered_papers", "broken_glass_debris", "broken_glass_debris"))
    for x, z in ((3, 6), (7, 9), (11, 6), (11, 11)): h.put(x, 5, z, "mall_ceiling_light[state=broken]" if r.random() < .5 else "mall_ceiling_light[state=off]")
    # the staff's floor
    h.room(1, """
kS   #L  B#
     #    #
 t   +    /
 b   #    #
###+#######
c    #  s #
c    +    /
c  d # DV #
     # w  #
 p   #    #
""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "t": "folding_table", "b": "folding_chair@N", "L": "tall_locker_bottom@S", "B": "steel_bookshelf[condition=empty]@S",
      "c": "pachinko_machine[state=broken]@E", "d": "paper_box_stack", "p": "industrial_toolbox@N", "s": "commercial_safe@S", "D": "office_desk@S", "V": "cctv_console@S", "w": "swivel_chair@N"},
           inner="town_plaster_white")
    h.put(7, 8, 3, "tall_locker_top[facing=south]")
    h.litter(1, 6, ("scattered_papers",))
    h.big(3, 12, 5, "rooftop_ac_unit", S); h.big(7, 12, 5, "rooftop_ac_unit", S); h.put(10, 12, 8, "roof_vent"); h.put(6, 12, 9, "crate_stack")
    # left before the door
    for x in (3, 11): h.big(x, 1, 15, "bicycle", S)
    h.big(0, 1, 15, "drink_machine_red", S); h.put(8, 1, 15, "standing_board[facing=south,text=2]"); h.put(15, 1, 15, "mall_trash_bin[facing=south]")
    h.yard(7, things={(3, 1): "ac_outdoor_unit", (13, 1): "crate_stack"})
    h.marker(8, 1, 8, chance=.25)
    return h


def places():
    yield row("shops_pachinko_1", [hall(0)], 0, "a pachinko hall with a hoarding on its roof", fronts=False)
    yield row("shops_pachinko_2", [hall(1, "mall_cladding_blue", "mall_cladding_ivory")], 1, "a pachinko hall in blue, looted", fronts=False)
