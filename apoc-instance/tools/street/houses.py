"""The houses of the street. Most are the town's own (tools/city/places), shut for good; three are drawn here by the town's kit (tools/city/kits/shops):
the grocer's and the noodle shop one goes into, and the apartment house the next stretch of the prologue leads through."""
from __future__ import annotations

from scene import B, E, N, S, W

from kits.shops import House, row
from places.homes_house import gabled
from places.shops_broken import sweets
from places.shops_burnt import burnt, liquor
from places.shops_cafe import cafe, tobacco
from places.shops_chemist import chemist, greengrocer
from places.shops_inn import butcher, inn
from places.shops_iron import electrician, ironmonger
from places.shops_mansion import barber
from places.shops_pachinko import hall as pachinko

DOORS = {"shop_door_glass", "sliding_door_wood", "apartment_door"}
PANE = {"shopfront_glass", "window_sliding", "window_ribbon", "window_frosted"}

# Nailed up, and nothing written on it: a shop window that is nailed up says KEEP OUT every few blocks, and that is for the door of the flats to say
BOARDED = "window_sliding[facing=south,condition=boarded]"


def shut(h, front="", how="=", behind=(), plain=False):
    """The house, its ground floor closed to the street: whatever stood open there or had a door in it has its shutter down (`=`) or is nailed up (`X`), and no glass is out
    down here. `front`: a letter a column where they are not all alike. `behind`: columns where something was pushed against the glass from within. `plain`: it never had anything on offer, so no
    pane with the paper of a sale on it."""
    z = h.front
    for x in range(h.w):
        for y in (1, 2, 3):
            state, name = h.get(x, y, z), h.name(x, y, z)
            way = front[x] if x < len(front) and front[x] != " " else how
            if name is None or name in DOORS or name in ("roller_shutter", "cash_register_counter"):
                if name is None and y == 3 and h.name(x, 2, z) not in (None, "roller_shutter", "shopfront_glass", *DOORS):
                    continue
                h.put(x, y, z, "roller_shutter[facing=south,state=closed]" if way == "=" else BOARDED if way == "X" else f"{h.wall}")
            elif name in PANE and "broken" in state:
                h.put(x, y, z, B.join(B.split(state)[0], {**B.split(state)[1], "condition": "whole" if name == "window_frosted" or way != "X" and not (x * 7 + y) % 3 else "boarded"}))
            if name == "shopfront_glass" and "boarded" in (h.get(x, y, z) or ""):
                h.put(x, y, z, BOARDED)
            if plain and name == "shopfront_glass" and h.name(x, y, z) == name and "whole" in h.get(x, y, z):
                h.put(x, y, z, "window_sliding[facing=south,condition=whole]")
    for x in range(h.w):                                                # and what was half up in a high front
        if h.name(x, 4, z) == "roller_shutter":
            h.put(x, 4, z, "roller_shutter[facing=south,state=closed]")
    for x in behind:
        for y in (1, 2):
            if h.name(x, y, z - 1) is None and (y == 1 or h.name(x, 1, z - 1) == "crate_stack"):
                h.put(x, y, z - 1, "crate_stack" if (x + y) % 3 else "paper_box_stack[facing=south]")
    for x in range(h.w):                                               # and at its back
        if h.name(x, 1, h.back_) in DOORS:
            h.clear(x, 1, h.back_, x, 2, h.back_)
            h.fill(x, 1, h.back_, x, 2, h.back_, "window_sliding[facing=north,condition=boarded]")
    return h


def under_panes(h, level):
    """Glass and leaves lie where a pane is out, and nowhere else."""
    y = h.floors[level] + 1
    free = lambda x, z: h.get(x, y, z) is None and h.get(x, y - 1, z) is not None and B.is_full(h.get(x, y - 1, z))
    for x in range(h.w):
        for z in (h.back_, h.front):
            if any("condition=broken" in (h.get(x, y + k, z) or "") for k in (0, 1, 2)):
                inner = z + (1 if z == h.back_ else -1)
                if free(x, inner):
                    h.put(x, y, inner, f"broken_glass_debris[facing={B.SIDES[x % 4]}]")
                elif z == h.front and free(x, inner - 1):
                    h.put(x, y, inner - 1, f"broken_glass_debris[facing={B.SIDES[x % 4]}]")
                if x % 3 == 1 and z == h.front and free(x, inner - 1):
                    h.put(x, y, inner - 1, f"leaf_litter[facing={B.SIDES[(x + 1) % 4]}]")


def board(h, x, y, z, facing, on=None):
    """A shelf on the wall behind it, over what stands on the floor, and what lies on it."""
    h.put(x, y, z, f"supermarket_shelf[condition=empty,facing={facing}]")
    if on:
        h.put(x, y + 1, z, f"{on}[facing={facing}]")


def plastered(h, z, wall):
    """The front from within: its boards are the wall's outer side, so a skin of plaster stands before them, and the windows and the door lie deep in it."""
    for x in range(1, h.w - 1):
        for y in range(1, h.floors[-1]):
            out = h.name(x, y, h.front)
            if out not in DOORS | PANE | {None} and h.get(x, y, z) is None and y not in h.floors:
                h.put(x, y, z, wall)


def grocer(seed=3):
    """まるしお, groceries and dry goods. In the last week all the street bought at once; what the old man had put by for his regulars still stands in the back, their names chalked on the crates
    once. Upstairs they packed for two: the bedding is gone, the table is laid as it always was."""
    h = House("grocer", 9, "town_plaster_white", (0, 5, 10), seed=seed, awning="green", doors="shop_door_glass")
    h.trades = {0: "market"}
    h.inside_door = "sliding_door_wood"
    h.gable("roof_tile_grey"); h.patina(8, 5)
    h.up(0, 2, 5, E, under=None)
    h.face(S, """
 xGgx==
 xDDGx=
 xDDG%=""", open=True)
    h.face(S, "  ss ss\n  ss ss", y=7)
    h.hang(S, "aaaaaaaaa", y=4); h.hang(S, "  !! !!", y=7); h.hang(S, "x", y=8); h.sign(3, 5, "market")
    h.face(N, " Z", y=2); h.face(N, "    s", y=7)
    # the shop: shelves along the back wall and one row in the middle, the freezer and the till by the shutter
    h.room(0, """
.
k   pp
###/###
sss cCF

b tT
b    
m    K
""", {"s": "supermarket_shelf[condition=empty]@S", "c": "display_cooler[state=off]@S", "C": "display_cooler[state=off]@S", "F": "chest_freezer@S", "b": "supermarket_shelf[condition=empty]@E",
      "t": "supermarket_shelf[condition=empty]@S", "T": "supermarket_shelf[condition=collapsed]@S", "m": "magazine_rack@E", "K": "canteen_counter@W",
      "k": "crate_stack", "p": "paper_box_stack@S"}, inner="town_plaster_white")
    h.floor(0, "mall_terrazzo_tile", 1, 8, 7, 13)
    h.put(3, 1, 9, "supermarket_shelf[condition=stocked,facing=north]"); h.put(4, 1, 9, "supermarket_shelf[condition=empty,facing=north]")
    h.put(3, 1, 10, "supermarket_shelf[condition=empty,facing=south]"); h.put(4, 1, 10, "supermarket_shelf[condition=stocked,facing=south]")
    h.put(5, 1, 10, "supermarket_shelf[condition=collapsed,facing=south]")
    h.put(7, 1, 11, "canteen_counter[facing=west]"); h.put(7, 1, 12, "cash_register_counter[facing=west]"); h.put(6, 1, 13, None)
    # high on the walls: what stood on top of the shelves, the clock, the board over the food
    for x, what in ((1, "crate_stack"), (2, "cardboard_boxes[facing=south]"), (3, "paper_box_stack[facing=south]")):
        h.put(x, 2, 8, "supermarket_shelf[condition=empty,facing=south]"); h.put(x, 3, 8, what if x != 2 else "crate_stack")
    h.pin(0, {(7, 10): "electric_breaker[state=off]@W"})
    h.put(1, 3, 12, "bunker_wall_clock[state=off,facing=east]"); board(h, 1, 3, 10, E, "paper_box_stack"); board(h, 7, 3, 11, W); board(h, 7, 3, 12, W, "paper_box_stack")
    for x, z, s in ((3, 11, "off"), (6, 9, "off")): h.put(x, 4, z, f"industrial_lamp[facing=south,state={s}]")
    # the back: crates to the ceiling, a way through to the stair; what he had put by for his regulars is the one full shelf in the house
    h.put(1, 1, 6, None); h.put(7, 1, 6, "crate_stack"); h.put(7, 2, 6, "crate_stack"); h.put(7, 2, 5, "paper_box_stack[facing=west]")
    h.put(5, 1, 5, "cardboard_boxes[facing=south]"); h.put(6, 1, 5, "crate_stack"); h.put(6, 2, 5, "crate_stack"); h.put(5, 1, 6, None); h.put(6, 1, 6, None); h.put(7, 1, 5, "crate_stack"); h.put(4, 1, 5, "supermarket_shelf[condition=stocked,facing=south]")
    h.put(3, 4, 6, "industrial_lamp[facing=east,state=off]")
    h.litter(0, 3, ("scattered_papers",)); under_panes(h, 0)
    # upstairs: the kitchen along the stair, the room with mats behind its paper doors
    h.mats(1, 1, 8, 7, 13)
    h.room(1, """
.
      W
jjj jjj
T     v

   u
  ut
 f   
     B""", {"W": "washing_machine@W", "j": "shoji_screen@S", "T": "tansu@S", "v": "tv_old@W", "t": "low_table", "u": "floor_cushion", "f": "paper_box_stack@S", "B": "tansu@W"})
    for x in (1, 2, 3, 5, 6, 7):
        h.put(x, 7, 7, "shoji_screen[facing=south]")
    for x in range(1, 8): h.fill(x, 8, 7, x, 9, 7, "town_plaster_white")
    h.put(1, 6, 6, "kitchen_sink[facing=east]"); h.put(1, 6, 5, "kitchen_stove[facing=south]")
    h.put(1, 8, 5, "exhaust_fan[state=off,facing=south]"); h.put(1, 8, 9, "wall_vent[facing=east]"); h.put(7, 8, 9, "vent_duct[facing=west]"); h.put(7, 8, 10, "vent_duct[facing=west]")
    board(h, 1, 8, 11, E, "offering_set"); board(h, 7, 8, 12, W, "paper_box_stack")      # the household's gods over the chest, and what was not needed every day
    h.put(4, 9, 10, "industrial_lamp[facing=south,state=off]"); h.put(2, 6, 13, "planter[facing=north]"); h.put(1, 6, 12, "cardboard_boxes[facing=east]"); h.put(1, 6, 13, "paper_box_stack[facing=east]")
    h.litter(1, 2, ("scattered_papers",)); under_panes(h, 1)
    h.yard(None, "town_block_wall", {(2, 3): "ac_outdoor_unit", (5, 3): "crate_stack", (6, 3): "crate_stack", (7, 2): "laundry_rack", (3, 1): "shrub"})
    return h


def noodles(seed=5):
    """らーめん. He cooked for whoever still came until the gas ran out: the stools stand as they were left. He slept over the shop among the sacks of flour, on a mat by the window,
    and left his good apron on the line."""
    h = House("noodles", 10, "town_wood_siding", (0, 5, 10), seed=seed, awning="red", doors="sliding_door_wood", sides="town_wood_siding")
    h.trades = {0: "ramen"}
    h.inside_door = "sliding_door_wood"
    h.shield(2); h.gable("roof_tin_red", over=0)
    h.up(0, 8, 10, N, under=None)
    h.face(S, """
 ||||zz|
 zzDDzz|=
 zzDDzS|=""", open=True)
    h.face(S, "  sss ss\n  sss ss", y=7)
    h.fill(0, 4, 14, 9, 4, 14, "town_wood_siding"); h.fill(1, 3, 14, 7, 3, 14, "pier_timber_planks"); h.fill(8, 1, 14, 8, 2, 14, "window_sliding[facing=south,condition=boarded]")
    h.hang(S, "tttttttttt", y=4); h.hang(S, "   nn  l", y=3); h.hang(S, "  !!! !!", y=7); h.hang(S, "         x", y=8); h.sign(3, 5, "ramen"); h.hang(S, "        v", y=6)
    h.face(N, "   f f", y=2); h.face(N, "  s   s", y=7)
    # plaster within, where nobody sees the wall from without, and tiles behind the stoves
    lined(h, 0, 5, 13, 1, 9, "town_plaster_white"); lined(h, 9, 5, 13, 1, 9, "town_plaster_ochre")
    for x in range(1, 9):
        for y in range(1, 10):
            if h.get(x, y, 4) and B.is_full(h.get(x, y, 4)) and y != 5:
                h.put(x, y, 4, "town_tile_white" if y < 4 and x < 7 else "town_plaster_white")
    h.room(0, """
FQQSk 

cccccc
oo oo 


th  t 
     h
    
""", {"F": "home_fridge@S", "Q": "kitchen_stove@S", "S": "kitchen_sink@S", "k": "kitchen_counter@S", "c": "izakaya_counter@S", "o": "bar_stool", "t": "food_court_table@S", "h": "folding_chair@W"})
    h.clear(6, 1, 7, 6, 1, 7)                                           # the way behind the counter
    h.put(2, 1, 11, "folding_chair[facing=west]"); h.put(5, 1, 12, "folding_chair[facing=north]"); h.put(6, 1, 12, "crate_stack"); h.put(6, 1, 12, None)
    h.floor(0, "clinical_tile", 1, 5, 7, 6)
    for x, what in ((2, "exhaust_fan[state=off,facing=south]"), (3, "vent_duct[facing=south]")): h.put(x, 4, 5, what)
    for x in (4, 6): h.put(x, 3, 5, "supermarket_shelf[condition=empty,facing=south]")
    h.pin(0, {(1, 7): "fire_extinguisher@E"})
    h.put(3, 4, 7, "lantern_red[facing=south,text=2]"); h.put(5, 4, 7, "lantern_red[facing=south,text=2]"); h.put(4, 4, 10, "industrial_lamp[facing=east,state=off]"); h.put(3, 4, 6, "industrial_lamp[facing=east,state=off]")
    h.put(8, 1, 7, "crate_stack"); h.put(8, 1, 6, "crate_stack"); h.put(8, 2, 6, "paper_box_stack[facing=west]"); h.put(8, 1, 5, "cardboard_boxes[facing=west]"); h.put(8, 1, 12, "planter[facing=west]"); h.put(8, 1, 13, "trash_cage[facing=north]")
    h.put(1, 3, 9, "bunker_wall_clock[state=off,facing=east]"); board(h, 1, 3, 11, E); board(h, 1, 3, 12, E, "paper_box_stack"); board(h, 8, 3, 12, W, "paper_box_stack"); board(h, 8, 3, 11, W)
    for z in (5, 6, 7): h.put(1, 4, z, "bunker_wall_pipes[facing=east]")
    h.litter(0, 3, ("scattered_papers",)); under_panes(h, 0)
    # upstairs: two rooms, sacks and boxes in the one at the stair, the cook's own behind paper doors
    h.mats(1, 1, 9, 7, 13)
    h.room(1, """
kSb   
     
pp  c 
###/###
     v#
      #
       
     Br""", {"k": "kitchen_stove@S", "S": "kitchen_sink@S", "b": "bathtub_home@S", "p": "supply_pallet", "c": "crate_stack", "v": "tv_old@S",
           "r": "laundry_rack@S", "B": "magazine_rack@N"}, inner="town_plaster_white")
    h.big(1, 6, 11, "futon", S); h.put(1, 6, 9, "crate_stack"); h.put(1, 6, 10, "clothes_basket[facing=east]"); h.put(1, 7, 9, "paper_box_stack[facing=east]"); h.put(3, 6, 12, "paper_box_stack[facing=north]"); board(h, 1, 8, 10, E, "paper_box_stack"); board(h, 1, 8, 11, E); board(h, 8, 8, 10, W, "paper_box_stack")
    h.put(5, 6, 5, "crate_stack"); h.put(6, 6, 5, "crate_stack"); h.put(5, 7, 5, "crate_stack"); h.put(6, 6, 7, "crate_stack"); h.put(5, 6, 7, "crate_stack"); h.put(5, 7, 7, "paper_box_stack[facing=south]")
    h.pin(1, {(8, 11): "electric_breaker[state=off]@W"})
    h.put(1, 9, 6, "exhaust_fan[state=off,facing=east]"); h.put(8, 8, 12, "wall_vent[facing=west]"); h.put(4, 9, 11, "industrial_lamp[facing=east,state=off]"); h.put(4, 9, 6, "industrial_lamp[facing=east,state=off]")
    plastered(h, 13, "town_plaster_white")
    h.litter(1, 3, ("scattered_papers",)); under_panes(h, 1)
    h.yard(None, "town_block_wall", {(3, 3): "oil_drum", (4, 3): "crate_stack", (7, 3): "ac_outdoor_unit", (8, 2): "shrub", (1, 2): "wood_debris"})
    return h


def apartments(seed=1):
    """Three storeys of flats, their balconies to the street, the way in at the west end under a canopy: glass doors that were nailed up from without, until somebody tore the boards off
    one of them. Whoever stayed shut himself in on the top storey: the last flight is full of furniture. The flats on the ground floor were sealed from outside. One door stands open,
    on the first floor: a family of three, that packed for a few days. The rain has come in at their side window ever since, and the floor before it is rotten."""
    h = House("apartments", 16, "town_plaster_ochre", (0, 4, 8, 12), front=11, seed=seed, slab="weathered_concrete", ground="weathered_concrete", sides="town_plaster_ochre")
    h.flat(rim="town_plaster_ochre"); h.patina(26, 6)
    for level in range(3):
        y = 4 * level + 1
        h.face(S, " sZs D ss D sZs ".replace("D", "f") + "\n" + " sZs   ss   sZs ", y=y + 1)
        if level:
            for x in range(1, 15):
                h.put(x, y - 1, 12, "concrete_canopy[facing=south]")
                h.back(x, y, 12, S, "balcony_panel" if x in (1, 5, 6, 10, 11, 14) else "balcony_railing")
        h.face(N, "  s  f  s  f  s ", y=y + 1)
    for x, y, what in ((2, 5, "laundry_rack[facing=south]"), (8, 5, "ac_outdoor_unit[facing=south]"), (12, 5, "planter[facing=south]"), (3, 9, "ac_outdoor_unit[facing=south]"), (7, 9, "planter[facing=south]"), (13, 9, "laundry_rack[facing=south]")):
        h.put(x, y, 12, what)
    # the way in: two leaves of glass boarded over, a window beside them, letter boxes, the number of the house
    for z in (7, 8):
        h.fill(0, 1, z, 0, 2, z, "shopfront_glass[facing=west,condition=boarded]"); h.put(0, 3, z, "shopfront_glass[facing=west,condition=whole]")
    h.fill(0, 1, 5, 0, 1, 5, h.wall); h.put(0, 2, 5, "window_frosted[facing=west,condition=whole]"); h.put(0, 6, 7, "window_sliding[facing=west,condition=whole]"); h.put(0, 6, 8, "window_sliding[facing=west,condition=broken]")
    h.put(0, 10, 7, "window_sliding[facing=west,condition=broken]"); h.put(0, 10, 8, "window_sliding[facing=west,condition=whole]")
    h.fill(4, 1, 5, 14, 3, 10, "weathered_concrete")                    # nothing to be seen within but dark
    h.big(4, 13, 6, "rooftop_water_tank", S); h.put(9, 13, 8, "tv_antenna[facing=south]"); h.put(12, 13, 6, "roof_vent")
    stairs(h); sealed(h); family(h)
    return h


# The middle of the floor that gives way, and the nine cells of it; what lies under it is the room one comes down in. All by the house's own count.
ROTTEN = (12, 5, 8)


def stairs(h):
    """The stair: a flight, a landing, a flight, as in any such house; the one after that nobody gets up."""
    step, wall = "weathered_concrete_stairs", "town_plaster_white"
    h.clear(1, 1, 5, 4, 3, 10); h.fill(0, 1, 8, 0, 2, 8, None); h.door(0, 1, 8, W, "shop_door_glass", "left", True)
    for level in (0, 1):
        y = 4 * level
        h.fill(5, y + 1, 5, 5, y + 3, 10, wall); h.clear(3, y + 4, 5, 4, y + 4, 7)
        h.stairs(3, y + 1, 7, N, 2, 1, step, head=2); h.fill(3, y + 2, 5, 4, y + 2, 5, "weathered_concrete"); h.stairs(4, y + 3, 6, S, 2, 1, step, head=2)
    for z in (5, 6, 7):
        h.back(2, 5, z, E, "balcony_railing")
    # what was carried down from the top floor and wedged in the flight, up to the ceiling
    for x, y, z, what in ((3, 6, 7, "crate_stack"), (3, 7, 7, "tansu[facing=south]"), (3, 7, 6, "crate_stack"), (4, 7, 5, "paper_box_stack[facing=south]"), (3, 7, 5, "crate_stack"), (4, 8, 7, "crate_stack"), (4, 9, 7, "crate_stack")):
        h.put(x, y, z, what)
    # below: the nailed door of the ground floor with the notice beside it, a bicycle under the stair, what was left by the letter boxes
    h.fill(5, 1, 9, 5, 2, 9, "boarded_window[facing=west,broken=false]"); h.put(4, 2, 10, "quarantine_notice_board[facing=west]"); h.put(4, 3, 8, "electric_meter[facing=west]"); h.put(4, 1, 10, "trash_bags[facing=west]")
    h.big(1, 1, 5, "bicycle", S); h.put(1, 1, 6, "left_behind[thing=umbrella,facing=east]"); h.put(1, 1, 10, "shoe_rack[facing=north]"); h.put(2, 1, 10, "planter[facing=north]"); h.put(4, 1, 5, "crate_stack")
    h.put(2, 1, 9, "scattered_papers[facing=west]"); h.put(3, 1, 8, "leaf_litter[facing=east]"); h.put(1, 1, 7, "wood_debris[facing=north]"); h.put(1, 1, 9, "leaf_litter[facing=south]"); h.put(1, 2, 6, "mailbox_bank[facing=east]"); h.put(4, 2, 7, "surface_cracks[facing=west]")
    h.put(2, 3, 8, "industrial_lamp[facing=east,state=off]"); h.put(1, 3, 10, "electric_breaker[state=off,facing=north]")
    # above: what stood before the neighbours' door and before the pane that is out
    h.put(1, 5, 10, "washing_machine[facing=north]"); h.put(2, 5, 10, "cardboard_boxes[facing=north]"); h.put(3, 5, 10, "crate_stack"); h.put(3, 6, 10, "paper_box_stack[facing=north]"); h.put(3, 7, 10, "paper_box_stack[facing=east]")
    h.put(4, 5, 10, "planter[facing=north]"); h.put(1, 5, 5, "trash_cage[facing=south]"); h.put(1, 5, 8, "broken_glass_debris[facing=east]"); h.put(2, 5, 9, "leaf_litter[facing=north]")
    h.put(2, 7, 9, "industrial_lamp[facing=east,state=off]"); h.put(4, 7, 9, "gas_meter[facing=west]"); h.put(1, 7, 5, "wall_vent[facing=south]")


def sealed(h):
    """The flat on the ground floor one comes down in: shut from the hall, emptied by its people, with a door to the lane behind."""
    wall = "town_plaster_white"
    h.clear(9, 1, 5, 14, 3, 10); h.fill(8, 1, 5, 8, 3, 10, wall); h.fill(9, 0, 5, 14, 0, 10, "pier_timber_planks")
    for x in range(9, 15):                                              # plaster within, as far as no window is there
        for y in (1, 2, 3):
            for z in (4, 11):
                if h.name(x, y, z) == h.wall + "_worn":
                    h.put(x, y, z, h.wall)
    h.clear(10, 1, 4, 10, 2, 4); h.door(10, 1, 4, N, "apartment_door", "left", True)
    for x, z in ((9, 9), (9, 10), (10, 10), (14, 5), (13, 5)):
        h.put(x, 0, z, "tatami[facing=east]")
    for x, y, z, what in ((9, 1, 9, "kitchen_sink[facing=east]"), (9, 1, 10, "kitchen_stove[facing=east]"), (9, 3, 10, "exhaust_fan[state=off,facing=east]"), (9, 1, 5, "tall_locker_bottom[facing=south]"), (9, 2, 5, "tall_locker_top[facing=south]"),
                          (14, 1, 5, "crate_stack"), (14, 2, 5, "paper_box_stack[facing=west]"), (13, 1, 5, "cardboard_boxes[facing=south]"), (12, 1, 5, "wood_debris[facing=south]"), (14, 1, 6, "roof_debris[facing=west]"),
                          (14, 1, 10, "shoe_rack[facing=north]"), (10, 1, 10, "wood_debris[facing=east]"), (12, 1, 10, "roof_debris[facing=north]"), (9, 1, 7, "concrete_rubble[size=small,facing=east]"), (14, 1, 8, "leaf_litter[facing=west]"),
                          (11, 1, 6, "scattered_papers[facing=north]"), (10, 1, 5, "leaf_litter[facing=south]"), (14, 3, 8, "vent_duct[facing=west]"), (14, 3, 7, "vent_duct[facing=west]"), (9, 3, 7, "bunker_wall_clock[state=off,facing=east]")):
        h.put(x, y, z, what)


def family(h):
    """Three of them: three pairs of shoes by the door, three cushions, two of them still at the table. The closet is open and the bedding gone; the satchel stayed."""
    wall, mat = "town_plaster_white", "tatami[facing=south]"
    h.clear(5, 5, 9, 5, 6, 9); h.door(5, 5, 9, W, "apartment_door", "left", True)
    h.fill(6, 4, 5, 8, 4, 10, "pier_timber_planks"); h.fill(6, 4, 9, 6, 4, 10, "weathered_concrete"); h.fill(10, 4, 7, 14, 4, 10, mat); h.fill(9, 4, 5, 9, 4, 10, "pier_timber_planks"); h.fill(10, 4, 5, 14, 4, 6, "pier_timber_planks")
    # the kitchen
    h.big(6, 5, 5, "home_fridge", S); h.put(7, 5, 5, "kitchen_sink[facing=south]"); h.put(8, 5, 5, "kitchen_stove[facing=south]"); h.put(8, 7, 5, "exhaust_fan[state=off,facing=south]"); h.put(7, 7, 5, "supermarket_shelf[condition=empty,facing=south]")
    h.put(8, 5, 10, "washing_machine[facing=north]"); h.put(7, 5, 10, "clothes_basket[facing=north]"); h.put(6, 5, 10, "shoe_rack[facing=north]"); h.put(6, 5, 9, "left_behind[thing=trainers,facing=east]"); h.put(6, 5, 8, "left_behind[thing=sandals,facing=north]")
    h.put(6, 7, 7, "electric_breaker[state=off,facing=east]"); h.put(7, 7, 8, "industrial_lamp[facing=south,state=off]"); h.put(8, 5, 7, "scattered_papers[facing=west]")
    # paper screens to the room with mats, one pushed aside; the closet along its north side
    h.fill(9, 5, 5, 9, 7, 6, wall); h.fill(9, 5, 10, 9, 7, 10, wall); h.fill(9, 7, 7, 9, 7, 9, "pier_timber_planks")
    for y in (5, 6):
        h.put(9, y, 7, "shoji_screen[facing=east]")
    h.fill(10, 5, 6, 14, 7, 6, wall)
    for x in (10, 11, 13, 14):
        for y in (5, 6):
            h.put(x, y, 6, "shoji_screen[facing=south]")
    h.clear(12, 5, 6, 12, 6, 6)
    h.put(12, 6, 5, "pier_timber_slab[type=bottom]"); h.put(12, 5, 5, "cardboard_boxes[facing=south]"); h.put(12, 7, 5, "paper_box_stack[facing=south]")
    # along the windows to the street what there is of furniture, so that the way leads over the mats
    for x, what in ((10, "tansu[facing=north]"), (11, "tv_old[facing=north]"), (12, "paper_box_stack[facing=north]"), (13, "magazine_rack[facing=north]"), (14, "crate_stack")):
        h.put(x, 5, 10, what)
    h.put(12, 6, 10, "paper_box_stack[facing=east]"); h.put(13, 6, 10, "cardboard_boxes[facing=north]")
    h.put(10, 6, 10, "left_behind[thing=photograph,facing=north]"); h.put(14, 6, 10, "left_behind[thing=satchel,facing=north]")
    h.put(10, 5, 9, "floor_cushion[facing=west]"); h.put(10, 7, 8, "industrial_lamp[facing=east,state=off]")
    # the side window down to the floor, its panes out, and what the rain of years has made of the mats before it
    for z in (7, 8):
        for y in (5, 6):
            h.put(15, y, z, "window_sliding[facing=east,condition=broken]")
    x, y, z = ROTTEN
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            h.put(x + dx, y - 1, z + dz, mat if (dx, dz) in ((-1, -1), (-1, 1)) else "moss_ground" if (dx, dz) == (1, 0) else "pier_timber_planks")      # bare: nothing lies on what is to fall
    h.put(14, 5, 7, "broken_glass_debris[facing=west]"); h.put(14, 5, 8, "leaf_litter[facing=south]"); h.put(14, 5, 9, "weeds[variant=3,facing=west]")
    for cx in range(10, 15):                                            # the ceiling has the same stain
        h.put(cx, 8, 8, "town_plaster_white_worn")


def closed(p):
    """A home nobody gets into: its doors and the lower windows are nailed up."""
    for (x, y, z), look in list(p.cells.items()):
        name, state = B.short(look.state), B.split(look.state)[1]
        if y in (1, 2) and name in DOORS and p.name(x, y, z) in DOORS:
            p.put(x, y, z, f"window_sliding[facing={state['facing']},condition=boarded]")
        elif y in (1, 2, 3) and name in PANE and state.get("condition") == "broken":
            p.put(x, y, z, B.join(B.split(look.state)[0], {**state, "condition": "boarded" if name != "window_frosted" else "whole"}))
    return p


def lined(p, x, z0, z1, y0, y1, wall):
    """A wall two houses share is made of what the higher one is; a room one goes into has its own plaster on it."""
    for z in range(z0, z1 + 1):
        for y in range(y0, y1 + 1):
            if p.get(x, y, z) and B.is_full(p.get(x, y, z)):
                p.put(x, y, z, wall)
    return p


def north():
    """[(the lot, the x of its west end)] along the north side, their fronts to the south."""
    corner = row("shops_street_corner", [shut(tobacco(2, "town_plaster_ochre"), " XXX "), shut(cafe(0), "", "X", behind=(2, 3, 4), plain=True), shut(barber(1), " ==  ", plain=True)], 2, fronts=False)
    second = row("shops_street_grocer", [grocer(), shut(ironmonger(1, tile="roof_tin_red"))], 3, fronts=False)
    lined(second, 8, 5, 13, 1, 9, "town_plaster_white"); lined(second, 0, 5, 13, 1, 9, "town_plaster_white")
    third = row("shops_street_greens", [shut(greengrocer(4, tile="roof_tile_grey")), shut(liquor(1, "town_plaster_grey"), "", "=")], 4, fronts=False)
    return [(corner, 44), (second, 60), (third, 76)]


def south():
    """The same of the south side, whose lots are turned round: the first of a row stands east."""
    wares = row("shops_street_wares", [shut(sweets(0), "", "X"), shut(electrician(1, "town_plaster_grey", "mall_cladding_blue"), "", "=", behind=(5, 6))], 6, fronts=False)
    eats = row("shops_street_eats", [shut(butcher(0)), noodles()], 7, fronts=False)
    return [(wares, 70), (eats, 86)]


def home():
    """The one family that lived among the shops: gable to the street, a car under its roof of sheets."""
    from kits.homes import place
    p = closed(place("homes_street_1", gabled(1, "town_plaster_white", "roof_tile_grey", "packed", car="kei_van"), 1))
    p.fill(6, 1, 12, 6, 2, 12, "window_sliding[facing=south,condition=boarded]")
    return p


def north_east():
    """The north side past the footbridge: one that burnt, the chemist who lived on the clinic; on its far side the last house before the dike, low under its tiles."""
    from kits.homes import place
    from places.homes_house import verandah
    cures = row("shops_street_cures", [burnt(1), shut(chemist(0), "", "=")], 11, fronts=False)
    return [(cures, 119), (closed(place("homes_street_2", verandah(1, "town_wood_siding"), 2)), 168)]


def south_east():
    """The south side: the inn behind the bridge with a barber's beside it, the pachinko hall, the police box."""
    from places.offices_koban import places as koban
    stay = row("shops_street_stay", [shut(barber(2, "town_plaster_ochre", "mall_cladding_green"), "", "=", plain=True), shut(inn(1, "town_plaster_grey"))], 12, fronts=False)
    balls = row("shops_street_balls", [shut(pachinko(0))], 13, fronts=False)
    return [(stay, 104), (balls, 120), (list(koban())[1], 136)]
