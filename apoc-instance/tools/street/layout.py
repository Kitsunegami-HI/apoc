"""What stands where between the lorry and the footbridge. x 0-45 is the mountain road, 44-101 the shops, 101-115 the bridge and what closes the view beyond it.

Rows across the street: 36 the fronts of the north side, 37-40 their pavement, 41-47 the asphalt, 48 and 49 the pavement of the south side, 50 its fronts."""
from __future__ import annotations

import random

import bank
import houses
import land
import road
from scene import AIR, B, E, FIRST, N, S, SOFT, VOID, W, WIDE, Scene, stone, strewn, weed
from streets import frontage

F = "apoc_facility:"
SOUTH = 49                              # the row before the walls of the south side: the lots there, turned round, begin with it
ROAD = ("asphalt_road", "road_cracked", "road_patched")
UP = land.HIGH + 1                       # where one's feet are on the mountain road


def box(b, x, y, z, facing, look, kind):
    """One of raid's boxes with what the prologue wants in it; on a wall for the first-aid one."""
    from scene import nbt_string
    name = "apoc_raid:wall_container" if look == "first_aid" else "apoc_raid:loot_container"
    b.set(x, y, z, name, {"facing": facing} if look == "first_aid" else {"facing": facing, "look": look},
          {"id": nbt_string(name), "type": nbt_string(f"apoc_instance:prologue_{kind}")})


# ---------------------------------------------------------------- the mountain road

def tunnel(b):
    """Where the convoy came from. The hill has come down in it since: the last lorry stands with its load under the rock."""
    p, r = land.PORTAL, b.rng
    top = 12
    for z in range(56, 68):                                             # the face, two deep, and its coping
        for y in range(land.HIGH, top + 1):
            for x in (p, p + 1):
                b.put(x, y, z, "weathered_concrete" if (z + y) % 7 else "quay_concrete")
        b.put(p + 1, top + 1, z, "parapet_cap[facing=east]")
        b.put(p, top + 1, z, "town_turf")
    for z in range(58, 66):
        high = 4 if z in (58, 65) else 5
        for x in range(0, p + 2):
            b.put(x, land.HIGH, z, "asphalt_road")
            for y in range(UP, UP + high):
                b.put(x, y, z, None)
    for x in range(0, 4):                                               # what fell in: whole rock at the back, loose before it
        for z in range(58, 66):
            for y in range(UP, UP + 5):
                if b.name(x, y, z) is None and (x < 3 or y < UP + 3 - z % 3):
                    b.put(x, y, z, "rough_rock" if (x + y + z) % 4 else "town_soil")
    b.big(3, UP, 60, "box_truck_wreck", E)
    for x, z in ((4, 59), (5, 58), (4, 62), (4, 63), (5, 64), (6, 63), (4, 65), (6, 58)):
        if b.name(x, UP, z) is None:
            b.put(x, UP, z, f"stone_rubble[facing={r.choice(B.SIDES)}]")
    for z in range(56, 68):                                             # ivy over the coping, in tongues
        long = [0, 2, 3, 3, 2, 1, 0, 0, 2, 4, 3, 1][z - 56]
        for y in range(top + 1 - long, top + 1):
            if b.name(p + 2, y, z) is None and b.name(p + 1, y, z):
                b.put(p + 2, y, z, "ivy[west=true]")
    for z, y in ((60, 10), (63, 9), (57, 7), (66, 8)):
        b.put(p + 2, y, z, "surface_cracks[facing=east]", over=False)


LORRY = (8, 17, 21)                      # from the tail of its load space to its end, and the end of its cab


def lorry(b):
    """On its right side against the guardrail, its wheels to the road, its cab ahead. One wakes in the load space, she is in the cab, and one comes out where the windscreen was."""
    x0, x1, x2 = LORRY
    z0, z1, g = 62, 67, land.HIGH
    shell, cab = "apoc_facility:shipping_container_green", "apoc_facility:mall_cladding_blue"
    b.fill(x0, g, z0, x1, g + 4, z1, shell)
    b.fill(x0 + 1, UP, z0, x1 - 1, UP + 2, z0, "apoc_facility:pier_timber_planks")      # the boards it was loaded on: its floor once, a wall now
    b.fill(x1 + 1, g, z0, x2, g + 4, z1 - 1, cab)
    b.fill(x0 + 1, UP, z0 + 1, x1 - 1, UP + 2, z1 - 1, VOID); b.fill(x1, UP, 64, x1, UP + 1, 65, VOID)
    b.fill(x1 + 1, UP, z0 + 1, x2 - 1, UP + 2, z1 - 2, VOID); b.fill(x2, UP, 64, x2, UP + 1, 65, VOID)
    # its front, from its wheels to its roof: lights and grille, then the windscreen, of which the upper side has kept some glass
    for z in (64, 65):
        b.put(x2, UP + 2, z, "shopfront_glass[facing=east,condition=broken]")
    for y in (UP, UP + 2):
        b.put(x2 + 1, y, z0, "port_warning_strobe[facing=east,state=off]")
    for y in (UP, UP + 1, UP + 2):
        b.put(x2 + 1, y, z0 + 1, "vent_grate[facing=east]")
    b.put(x1 + 2, g + 5, 64, "parapet_cap[facing=north]")               # the door on its upper side, sprung; the step of it
    b.put(x1 + 1, g + 5, 63, "fallen_door[facing=east]")
    # its underside, turned to the road: the frame along it, and a wheel at the foot and at the head of every axle
    for x in range(x0 + 1, x2 + 1):
        b.put(x, UP + 1, z0 - 1, "highway_girder")
    for x in (x0 + 2, x0 + 4, x2):
        b.put(x, UP, z0 - 1, "dock_rubber_fender[facing=north]"); b.put(x, UP + 2, z0 - 1, "dock_rubber_fender[facing=north]")
    b.put(x0 + 6, UP, z0 - 1, "fuel_jerrycan[facing=north]", over=False)
    # within
    b.put(12, UP + 2, 64, "industrial_lamp[facing=east,state=on]")
    box(b, 14, UP + 1, 63, "south", "first_aid", "bandages")
    # what it carried slid down to what is its floor now: heaps against the side it lies on, the rest where it rolled; one gets by along the boards
    look = {"C": "crate_stack", "p": "paper_box_stack[facing=north]", "q": "paper_box_stack[facing=east]", "b": "sleeping_bag[facing=west]", "w": "water_jerrycan[facing=south]", "s": "scattered_papers[facing=north]", "t": "scattered_papers[facing=east]"}
    for z, row in ((66, ("CCq", "Cp", "q", "Cb", "C", "", "CC", "Cq")), (65, ("Cq", "p", "s", "", "w", "q", "C", "t")), (64, ("C", "t", "", "", "", "", "s", "")), (63, ("Cq", "", "", "w", "", "", "", ""))):
        for x, pile in enumerate(row, x0 + 1):
            for k, what in enumerate(pile):
                b.put(x, UP + k, z, look[what])
    for x, y, z, what in ((14, UP, 64, "blood_decal[amount=1]"),
                          (19, UP, 63, "crane_seat[facing=east]"), (20, UP + 1, 63, "soviet_gauge_panel[facing=west,state=off]"), (18, UP, 63, "crate_stack"), (20, UP, 64, "broken_glass_debris[facing=east]"),
                          (19, UP, 64, "broken_glass_debris[facing=north]"), (18, UP + 1, 63, "radio_station[facing=south,state=on]")):
        b.put(x, y, z, what)
    b.mark(11, UP, 64, "gate", "east")
    b.mark(25, UP, 63, "outside")
    b.mark(20, UP, 65, "front_seat", "west")


def rail(b, x, z, facing, y=UP):
    if b.name(x, y, z) in (None, "weeds", "leaf_litter", "moss_carpet_patch"):
        b.put(x, y, z, f"guardrail[facing={facing}]")


def mountain(b):
    r = b.rng
    # the rail along the drop: broken by the lorry, gone where the van went through
    for x in range(5, 40):
        if x in range(7, 24) or 33 <= x <= 36:
            continue
        rail(b, x, 66 if x < 37 else 65, N)
    for x, z in ((22, 66), (23, 67), (32, 67), (37, 67)):
        b.put(x, land.HIGH + 1, z, f"steel_post[axis={'x' if x % 2 else 'z'}]", over=False)
    # who else was in the convoy
    b.big(24, UP, 58, "army_truck", E)                                  # stands with its nose in the wall
    b.big(30, UP, 63, "sedan_wreck", W)
    b.big(29, -5, 77, "kei_van", E)                                     # went over the edge
    b.big(10, UP, 58, "kei_car", E)
    for x, z, what in ((23, 65, "crate_stack"), (24, 64, "clothes_basket[facing=east]"), (26, 65, "paper_box_stack[facing=west]"), (24, 61, "paper_box_stack[facing=south]"), (25, 65, "scattered_papers[facing=east]"),
                       (27, 63, "scattered_papers[facing=north]"), (23, 62, "scattered_papers[facing=west]")):
        b.put(x, UP, z, what, over=False)
    for x, z in ((23, 63), (24, 65), (29, 61), (31, 61), (33, 65), (35, 66), (9, 60)):
        b.put(x, UP, z, strewn(r, ("broken_glass_debris",)), over=False)
    for x, z, what in ((37, 62, "traffic_cone"), (28, 65, "trash_bags[facing=north]"), (34, 63, "twigs"), (22, 59, "left_behind[facing=south]"),
                       (6, 65, "traffic_barrier[facing=east]"), (39, 55, "road_sign[kind=speed,facing=west]"), (21, 57, "road_sign[kind=speed,facing=west]")):
        if B.states_of("apoc_facility:" + what.split("[")[0]) is None:
            continue
        b.put(x, land.floor_of(x, z) + 1, z, what, over=False)
    # poles on the shelves above the road; the wires end at the second one, the next went with the slope
    b.pole(16, 53, E, UP, transformer=False, sheet=0); b.pole(32, 53, E, UP, transformer=True)
    b.wires(0, 32, 53, UP + 9)


# ---------------------------------------------------------------- the street

def pavement(b):
    r = b.rng
    for x in range(43, FIRST):
        for z in (*range(37, 41), 48, 49):
            if b.name(x, 0, z) in ("town_turf", "road_gravel_shoulder", "town_soil") or b.name(x, 0, z) is None:
                b.put(x, 0, z, "sidewalk_paver" if r.random() < .84 else r.choice(("weathered_concrete", "road_gravel_shoulder")))
    for x in range(56, FIRST):
        for z, f in ((42, S), (46, N)):
            if r.random() < .82:
                b.put(x, 0, z, f"road_line_edge[facing={f}]")
    for x in range(50, FIRST - 4, 7):
        b.put(x, 0, 40, "gutter_grate[facing=north]"); b.put(x + 3, 0, 48, "gutter_grate[facing=south]")


def strip(b, side, x0, draw, seed):
    """Something of tools/city's own before the houses, four deep from their pavement to the asphalt: `draw(strip)` as in streets/frontage, z counted from the right as one looks at the houses."""
    s = frontage.Strip(f"street/{seed}", ())
    s.rng = random.Random(f"street/{seed}")
    draw(s)
    s.done()
    b.lay(s, x0, 0, 37 if side == "n" else SOUTH - 3, 1 if side == "n" else 3, over=False)


def lamp(b, x, z, to, high=6):
    b.put(x, 1, z, "utility_pole_base[band=false]")
    for y in range(2, high):
        b.put(x, y, z, "utility_pole[sheet=0]")
    b.put(x, high, z, f"street_lamp_head[facing={to}]")


def street(b):
    for i, x in enumerate((48, 64, 80, 96, 112)):
        b.pole(x, 40, E, 1, transformer=i in (1, 3), sheet=(1, 0, 5, 0, 0)[i], band=i == 0)
    b.wires(48, 115, 40, 10)
    for x in (56, 73, 89):
        lamp(b, x, 48, N)
    # the corner: the machine that still has light in it is the first one sees of the town
    for y in (1, 2):
        b.put(48, y, 37, None)
    b.put(48, 1, 37, "vending_machine[facing=south,state=on]")
    b.big(49, 1, 37, "drink_machine_white", S); b.put(47, 1, 38, "standing_board[facing=south,text=1]", over=False)
    b.big(51, 1, 38, "bicycle", E); b.put(45, 1, 38, "post_box[facing=south]"); b.put(44, 1, 39, "road_sign[kind=stop,facing=west]")
    b.put(69, 1, 37, "trash_cage[facing=south]"); b.put(74, 1, 37, "street_bench[facing=south]", over=False)
    # before the grocer's: what he carried out every morning, the axe behind it
    b.big(60, 1, 38, "nobori[text=1]", S); b.put(65, 1, 38, "crate_stack"); b.put(66, 1, 38, "crate_stack"); b.put(65, 2, 38, "paper_box_stack[facing=south]"); b.put(61, 1, 39, "shopping_cart[facing=east]")
    b.put(68, 2, 37, "fire_extinguisher[facing=south]", over=False)
    b.mark(67, 1, 37, "axe", "south")
    # the ironmonger's, then the one who sleeps against the greengrocer's shutter
    b.put(71, 1, 38, "oil_drum"); b.put(72, 1, 38, "cable_reel[facing=south]"); b.put(74, 1, 39, "wood_debris[facing=south]")
    for x in range(77, 82):
        for z in (36, 37, 38):
            for y in (1, 2, 3):
                if b.name(x, y, z) not in (None, "timber_post", "lantern_red"):
                    b.put(x, y, z, None)
    b.mark(80, 1, 36, "sleeper", "south")
    b.put(81, 1, 36, "crate_stack"); b.put(78, 1, 36, "clothes_basket[facing=south]"); b.put(82, 1, 37, "trash_bags[facing=south]", over=False)
    b.put(86, 1, 38, "planter[facing=south]", over=False); b.put(88, 1, 38, "standing_board[facing=south,text=1]", over=False); b.big(85, 1, 38, "bicycle", W, over=False)
    strip(b, "n", 54, lambda s: frontage.stall(s, 11, 14), "stall")      # columns 55 to 58: where one ate standing after work, before the barber's
    strip(b, "n", 76, lambda s: frontage.machines(s, 0, 2, 1), "machines")    # 89 to 91
    for x in (49, 53):                                                  # a roof of sheets on posts before the café
        for y in (1, 2, 3):
            b.put(x, y, 40, "steel_post")
    for x in range(49, 54):
        for z in (38, 39, 40):
            if not (x == 51 and z == 40):
                b.put(x, 4, z, f"roof_tin_red_slab[type={'top' if z == 38 else 'bottom'}]", over=False)
    # the south side: the bus stop under its own roof, a telephone, what was put out for the dustmen
    b.big(70, 1, SOUTH, "phone_booth", N)
    b.put(72, 1, 48, "bus_stop_sign[facing=north]")
    for x in (73, 77):
        for y in (1, 2, 3):
            b.put(x, y, 48, "steel_post")
    for x in range(73, 78):
        for z in (48, 49):
            b.put(x, 4, z, f"roof_tile_grey_slab[type={'top' if z == 49 else 'bottom'}]", over=False)
    for x in (74, 75):
        b.put(x, 1, 49, "bus_shelter_seat[facing=north]")
    b.put(76, 1, 49, "mall_trash_bin[facing=north]")
    b.put(80, 1, 48, "trash_bags[facing=north]"); b.put(81, 1, 48, "clothes_basket[facing=north]")
    b.big(88, 1, 48, "nobori[text=2]", N); b.big(86, 1, 48, "bicycle", E); b.put(93, 1, 48, "standing_board[facing=north,text=0]"); b.put(94, 1, SOUTH, "oil_drum")
    for x, z, f in ((60, 40, S), (84, 48, N)):                          # the shopkeepers' own plates on their posts
        for y in range(1, 7):
            b.put(x, y, z, "steel_post", over=False)
        b.big(x + 1, 4, z, "blade_sign_trade[of=street]", f, over=False)
    # on the road
    b.big(53, 1, 46, "kei_car", W); b.big(66, 1, 45, "kei_van", E); b.big(75, 1, 43, "sedan_wreck", S)
    b.big(82, 1, 43, "box_truck_wreck", W)                                # not by the awnings: one gets from its roof to theirs
    b.heap(83, 46, 1, .5); b.heap(60, 43, 1, .2)
    b.put(79, 1, 47, "wood_debris[facing=south]", over=False); b.put(81, 1, 47, "oil_drum", over=False)


def open_lot(b):
    """Nothing stands here since long: a few cars were left on it for the month, and the way to the flats goes over it."""
    r = b.rng
    for x in range(92, 100):
        for z in range(22, 38):
            b.put(x, 0, z, "road_gravel_shoulder" if r.random() < .6 else r.choice(("town_turf", "town_turf", "weathered_concrete", "town_soil")))
    for z in range(27, 41):
        for x in (97, 98, 99):
            b.put(x, 0, z, "sidewalk_paver" if r.random() < .8 else "road_gravel_shoulder")
    for x in range(92, 97):                                             # a fence of wire to the street, a wall at the back
        for y in (1, 2):
            b.put(x, y, 37, "wire_mesh_fence")
    for x in range(92, 100):
        b.put(x, 1, 22, "town_block_wall"); b.put(x, 2, 22, "town_block_wall")
    b.big(92, 1, 31, "kei_truck", S); b.big(95, 1, 25, "sedan_wreck", N)
    b.big(98, 1, 34, "bicycle", N)
    b.put(92, 1, 28, "washing_machine[facing=east]"); b.put(92, 1, 27, "trash_bags[facing=east]"); b.put(92, 1, 24, "wood_debris[facing=east]"); b.put(93, 1, 23, "shrub"); b.put(98, 1, 24, "shrub"); b.put(97, 1, 23, "shrub")
    b.put(94, 1, 36, "road_sign[kind=no_parking,facing=south]")
    for z in range(22, 26):                                             # and between it and the yard of the flats
        for y in (1, 2):
            b.put(100, y, z, "town_block_wall")
        b.put(100, 3, z, "wire_mesh_fence")
    # the door of the flats: nailed up from without, a lamp burning over it
    for z in (28, 29, 30, 31):
        b.put(99, 4, z, "concrete_canopy[facing=west]")
    b.put(99, 3, 30, "industrial_lamp[facing=north,state=on]")
    b.put(99, 4, 33, "industrial_lamp[facing=west,state=on]"); b.put(99, 5, 33, "concrete_canopy[facing=west]")     # and one at their corner, to be seen from the street
    b.put(99, 2, 27, "mailbox_bank[facing=west]"); b.put(99, 1, 32, "planter[facing=west]"); b.put(99, 3, 27, "electric_meter[facing=west]")
    b.mark(98, 1, 30, "tunnel", "east")


# ---------------------------------------------------------------- the bridge

DECK, SPAN = 7, (100, 101, 102)          # the floor of the footbridge, one's feet a block higher; its columns


def stump(b, zs, pier, out, broken):
    """What stands of it on one side: the deck on its girders, the pier, the stair down behind it. `out`: the side it broke off to; `broken`: how many rows each column has lost there."""
    step = 1 if out == S else -1
    end = max(zs) if out == S else min(zs)
    for i, x in enumerate(SPAN):
        last = end - step * broken[i]
        for z in zs:
            if (z - last) * step > 0:
                continue
            b.put(x, DECK, z, "weathered_concrete")
            b.put(x, DECK - 1, z, "highway_girder" if i != 1 else "highway_soffit")
            if i != 1 and (last - z) * step > 0:
                b.put(x, DECK + 1, z, f"catwalk_railing[facing={E if i == 0 else W}]")
        b.put(x, DECK, last + step, f"rebar_burst[facing={out}]")
        b.put(x, DECK - 1, last + step if i != 1 else last, "highway_girder")
    for x in (SPAN[0], SPAN[2]):
        for y in range(1, DECK - 2):
            b.put(x, y, pier, "weathered_concrete")
    for x in SPAN:
        b.put(x, DECK - 2, pier, "weathered_concrete")
        b.put(x, DECK - 1, pier, "weathered_concrete")
    back = min(zs) if out == S else max(zs)
    for z in (back, back + step):
        for y in (1, 2, 3, 4):
            b.put(SPAN[2] + 7, y, z, None)
    for z in (back, back + step):                                       # the stair to the east
        b.put(SPAN[2], DECK + 1, z, None)
        for k in range(6):
            x = SPAN[2] + 1 + k
            b.put(x, DECK - k, z, "weathered_concrete_stairs[facing=west]")
            b.put(x, DECK - 1 - k, z, "weathered_concrete")
        b.put(SPAN[2] + 7, 1, z, "weathered_concrete_stairs[facing=west]")


# The span as it lies: three plates, each level in itself, x from and to, the first of their four rows, how high they lie. The first on the road, the second on a car, the third on the tin.
PLATES = ((88, 91, 43, 1), (94, 98, 42, 3), (99, 102, 41, 5))


def bridge(b):
    """A footbridge from the flats over to the shops. The span has come off its southern pier and broken in three: it lies aslant in the road, girders and rails still on it, its head by the northern
    stump. From one plate to the next is higher than one jumps. The stair down to the pavement of the flats hangs on the northern stump, the lower half of it gone: the way to them goes under it. Under
    the bridge somebody had shut the road with tin before it fell."""
    r, (x0, x1, x2) = random.Random("the bridge"), SPAN
    stump(b, range(35, 41), 38, S, (0, 1, 0)); stump(b, range(48, SOUTH + 1), 48, N, (0, 0, 0))
    # the tin, from wall to wall
    for z in range(36, 51):
        for y in (1, 2, 3, 4):
            if b.name(x1, y, z) in (None, *SOFT) and not (y == 4 and z in (37, 46, 49)):
                b.put(x1, y, z, "town_corrugated_rust" if z not in (40, 47, 50) else "town_corrugated_blue")
    b.big(94, 1, 43, "sedan_wreck", W)
    for a, e, z0, y in PLATES:
        for x in range(a, e + 1):
            for i, z in enumerate(range(z0, z0 + 4)):                   # girders all round: a girder hides the side of what stands by it without covering it, and at an open end one sees through there
                b.put(x, y, z, "weathered_concrete" if i in (1, 2) and a < x < e else "highway_girder")
        for z in (z0 + 1, z0 + 2):
            b.put(a - 1, y, z, "rebar_burst[facing=west]", over=False)
            if e < x2:
                b.put(e + 1, y, z, "rebar_burst[facing=east]", over=False)
        for z, facing in ((z0, S), (z0 + 3, N)):                        # the rails: on both sides, but where it broke
            for x in range(a, e + (y > 3)):
                if b.name(x, y, z) and b.name(x, y + 1, z) is None:
                    b.put(x, y + 1, z, f"catwalk_railing[facing={facing}]")
        for x in range(a, e + 1):                                       # what blew on to it since, and took root
            for z in (z0 + 1, z0 + 2):
                if b.name(x, y + 1, z) is None and r.random() < .5:
                    b.put(x, y + 1, z, stone(r, 0) if r.random() < .3 and x < e else low(r))
    # the stair to the west: its landing and the steps that are left, on their girders
    for z in (38, 39):
        b.put(x0, DECK + 1, z, None); b.put(x0 - 1, DECK, z, "weathered_concrete"); b.put(x0 - 1, DECK - 1, z, "highway_girder")
        for k in range(4):
            b.put(x0 - 2 - k, DECK - k, z, "weathered_concrete_stairs[facing=east]"); b.put(x0 - 2 - k, DECK - 1 - k, z, "highway_girder")
        b.put(94, DECK - 3, z, "rebar_burst[facing=west]", over=False)
    b.put(93, 1, 38, "concrete_rubble[size=large,facing=south]", over=False); b.put(93, 1, 39, "concrete_rubble[size=medium,facing=east]", over=False); b.put(94, 1, 39, "concrete_rubble[size=small,facing=west]", over=False); b.put(92, 1, 39, "concrete_rubble[size=medium,facing=south]", over=False)
    # what else broke off it, in heaps between the plates and at the foot of the tin
    for x, z, n in ((100, 44, 2), (99, 45, 1), (93, 44, 1), (92, 45, 1), (87, 46, 1)):
        b.heap(x, z, n, .45)
    # loose pieces on what is left of the deck
    for x in SPAN:
        for z in (*range(35, 41), 48, 49):
            if b.name(x, DECK, z) not in (None, "rebar_burst") and b.name(x, DECK + 1, z) is None and r.random() < .3:
                b.put(x, DECK + 1, z, stone(r, .05) if r.random() < .5 else weed(r))
    # the flats' garden wall meets the pier
    for z in (34, 35, 36):
        for y in (1, 2):
            b.put(x0, y, z, "town_block_wall")
        for y in (3, 4):
            b.put(x0, y, z, "wire_mesh_fence")
    b.put(x0 - 1, 1, 42, "traffic_barrier[facing=west]", over=False); b.put(87, 1, 42, "traffic_cone", over=False)
    # green that got there since: down from both ends and up the piers, all of it over one's head
    for x, z, long in ((x0 - 1, 36, 3), (x0 - 1, 37, 2), (x0 - 1, 40, 3), (x0 - 1, 49, 2), (x0 - 1, 48, 1)):
        for k in range(long):
            b.put(x, DECK - k, z, "ivy[east=true]" if b.name(x + 1, DECK - k, z) else "ivy_hanging", over=False)


def beyond(b):
    """The view past the bridge until the next stretch is built: an inn on the south side, the wires going on, and fog over the road."""
    from places.shops_inn import inn
    h = houses.shut(inn(1, "town_plaster_grey"))
    b.lay(h, 104, 0, SOUTH, 2)
    b.big(105, 1, 41, "sedan_wreck", S)


# ---------------------------------------------------------------- years

def low(r):
    """What grows where one treads: nothing that stands."""
    return f"{'moss_carpet_patch' if r.random() < .6 else 'leaf_litter'}[facing={r.choice(B.SIDES)}]"


def cracks(b, cells, floor=land.floor_of):
    """Patches, cracks and holes in the asphalt of these columns."""
    r = b.rng
    whole = [c for c in cells if b.name(c[0], floor(*c), c[1]) == "asphalt_road" and c[0] > land.PORTAL + 1]
    for _ in range(len(whole) // 60):
        x, z = r.choice(whole)
        w, d = r.choice(((2, 3), (3, 2), (4, 2), (2, 2)))
        for i in range(w):
            for k in range(d):
                if (x + i, z + k) in b.road and b.name(x + i, floor(x + i, z + k), z + k) == "asphalt_road":
                    b.put(x + i, floor(x + i, z + k), z + k, "road_patched")
    for _ in range(len(whole) // 26):
        x, z = r.choice(whole)
        b.blot(x, z, r.randint(5, 13), "road_cracked", y=floor(x, z))
    for _ in range(len(whole) // 80):
        x, z = r.choice(whole)
        b.blot(x, z, r.randint(2, 5), "road_gravel_shoulder", ROAD, lambda q: low(q) if q.random() < .75 else None, floor(x, z))


def green(b, cells, floor=land.floor_of):
    """Grass on the asphalt: thick at the edges, thin in the middle."""
    r = b.rng
    solid = {(x, z) for (x, y, z), (n, *_ ) in b.cells.items() if y + b.low in (1, UP) and n.startswith(F) and n.split(":")[1] in {"kei_car", "kei_van", "sedan_wreck", "army_truck", "box_truck_wreck", "kei_truck", "bus_wreck", "ambulance"}}
    for x, z in cells:
        y = floor(x, z) + 1
        if b.name(x, y, z) is not None or x <= land.PORTAL + 3 or x <= 28 and z > 60 or not B.is_full(B.join(*b.get(x, y - 1, z)[:2])):
            continue
        out = next((n for n in (1, 2, 3) if any((x + dx * n, z + dz * n) not in b.road for dx, dz in B.STEP.values())), 9)
        by = any((x + dx, z + dz) in solid for dx in (-1, 0, 1) for dz in (-1, 0, 1))
        patch = land.waves(91, x, z, 6)
        chance = (.42 if out == 1 else .2 if out == 2 else .025) * (.35 + 1.5 * patch) + (.18 if by else 0) + (.4 if b.name(x, y - 1, z) == "road_gravel_shoulder" else 0)
        if r.random() < chance:
            b.put(x, y, z, weed(r) if out == 1 or by else low(r))


def verges(b, x0, x1):
    """And along the walls."""
    r = b.rng
    for x in range(x0, x1):
        for z in (*range(37, 41), 48, 49):
            if b.name(x, 1, z) is None and b.name(x, 0, z) and B.is_full(B.join(*b.get(x, 0, z)[:2])):
                near = z in (37, 49) or b.name(x, 0, z) == "road_gravel_shoulder"
                if r.random() < (.3 if near else .1):
                    b.put(x, 1, z, weed(r) if near else low(r))


def age(b):
    """Cracks, holes and patches in the asphalt; grass in bands along its edges, round what stands on it and out of its worst places."""
    r = b.rng
    cells = sorted(b.road)
    cracks(b, cells)
    for x, z in ((57, 44), (77, 45), (94, 43)):
        b.put(x, 0, z, "road_manhole")
    green(b, cells)
    verges(b, 43, FIRST)
    for x in range(92, 100):
        for z in range(23, 38):
            if b.name(x, 1, z) is None and r.random() < (.14 if x > 96 else .42):
                b.put(x, 1, z, weed(r))


def fences(b):
    """Behind the houses nobody goes: tin across the gaps between them and the hill."""
    for x0, z0, x1, z1 in ((43, 33, 43, 33), (92, 22, 92, 25), (54, 57, 58, 57), (69, 55, 69, 55)):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in (1, 2, 3):
                    b.put(x, y, z, "town_corrugated_rust" if (x + z) % 3 else "town_corrugated_blue")


    for z in range(50, 55):                                             # one climbs by ivy: none where it leads over the houses
        for y in range(1, 12):
            if b.name(69, y, z) == "ivy":
                b.put(69, y, z, None)


def ivy(b):
    """Down the walls from the gutters, in tongues that end over one's head: whoever gets hold of it is on the roofs."""
    r = b.rng
    for x, side, rows, top in ((92, "west", range(23, 36), 9), (69, "east", range(51, 60), 9), (91, "east", (), 9)):
        inner = x - 1 if side == "west" else x + 1
        for z in rows:
            long = round(4.5 * land.waves(83, x * 7, z, 5) + 3 * land.waves(84, x, z, 2) - .8)
            for y in range(top, top - long, -1):
                if y > 4 and b.name(x, y, z) is None and b.name(inner, y, z) and B.is_full(B.join(*b.get(inner, y, z)[:2])):
                    b.put(x, y, z, f"ivy[{side}=true]")
    for x in range(44, 92):                                             # and from the eaves of a few houses
        for z in (37, 48):
            if land.waves(85, x, z, 5) > .62 and b.name(x, 8, z) is None and b.name(x, 9, z) and r.random() < .8:
                for y in range(8, 8 - r.randint(1, 3), -1):
                    if b.name(x, y, z) is None:
                        b.put(x, y, z, "ivy_hanging")


def tidy(b, x0=0):
    """What the town hangs on its walls and has no room here goes: a pipe in the rock, a meter in the next house."""
    gone = []
    for (x, cy, z), (name, props, _) in list(b.cells.items()):
        if x >= x0 and name in LOOSE and (f := props.get("facing")) in B.STEP:
            dx, dz = B.STEP[f]
            for sx, sz in ((dx, dz), (-dx, -dz)):
                there = b.cells.get((x + sx, cy, z + sz), (VOID, {}, None))
                full = there[0] not in (VOID, AIR) and B.is_full(B.join(*there[:2]))
                if full == ((sx, sz) == (dx, dz)):
                    b.cells[x, cy, z] = (VOID, {}, None)
                    gone.append((x, cy, z, name))
                    break
    for x, cy, z, name in gone:                                         # of a pipe that lost its foot the rest goes too
        while name.endswith("downpipe") and b.cells.get((x, cy + 1, z), (VOID,))[0] == name:
            cy += 1
            b.cells[x, cy, z] = (VOID, {}, None)


LOOSE = {F + n for n in ("downpipe", "wall_vent", "electric_meter", "gas_meter", "electric_breaker", "ivy", "awning_red", "awning_green", "awning_blue", "window_box_ac", "military_bulletin_board")} - {F + "ivy"}


def rooms(b):
    """Names for the places GameTests ask the way to: in both shops, on both storeys, and one nobody is to get to."""
    for name, x, y, z in (("grocer", 65, 1, 34), ("grocer_upstairs", 64, 6, 31), ("noodles", 91, 1, 54), ("noodles_upstairs", 91, 6, 55), ("beyond", 85, 1, 23)):
        for up in (0, 1):
            if b.name(x, y + up, z) not in (None, "weeds", "leaf_litter", "scattered_papers", "broken_glass_debris", "moss_carpet_patch", "concrete_rubble"):
                raise AssertionError(f"{name}: {b.name(x, y + up, z)} is there")
            b.put(x, y + up, z, None)
        b.mark(x, y, z, name)


def dusk(b):
    """What comes in by the windows of the two shops at this hour is too little to see the shelves by: an unseen light behind each front, weaker than any lamp. The same in the flats: on the stair, in
    the flat one crosses, and where one comes down, there least by the box and most by the door one goes on to; and in the police box."""
    for x, y, z, much in ((64, 4, 32, 11), (65, 9, 32, 9), (61, 4, 28, 8), (92, 4, 53, 11), (90, 4, 58, 9), (92, 9, 53, 9),
                          (101, 3, 29, 11), (101, 7, 28, 10), (107, 7, 31, 9), (114, 7, 30, 12), (114, 3, 31, 10), (110, 3, 28, 13), (146, 3, 52, 10), (150, 3, 55, 13)):
        assert b.name(x, y, z) is None, (x, y, z, b.name(x, y, z))
        b.set(x, y, z, "minecraft:light", {"level": much, "waterlogged": "false"})


def inside(x, z):
    """Where one may be, on the ground or on what stands there: the road, the edge of the bank along it, the gully, the street with its houses, the open lot; from the footbridge on see road.py."""
    _, far = land.heights()
    if x > SPAN[1]:
        return road.inside(x, z)
    if x >= 44:
        return 26 <= z <= 60 and (x > 53 or z < 49 or far[x, z] < 2) or 92 <= x <= 99 and 22 <= z < 26
    shelf = any(abs(x - a) < 3 and abs(z - c) < 4 for a, c in land.SHELVES)
    return x > land.PORTAL and z > 32 and far[x, z] < 2 and not shelf or land.gully(x, z)


def rim(b):
    """The last ring, and an unseen wall round where one may be: over the edge of the bank, behind the roofs, over the bridge. On foot nobody comes to it, there is hill, wall and wreck before it;
    whoever jumps from the roof of a lorry on to the bank or an awning stands there, looks about and gets down again."""
    tops = {**land.heights()[0], **bank.heights()[0]}
    for x in range(WIDE):
        near = (-1, 0, 1) if x < FIRST else (-2, -1, 0, 1, 2)           # two deep where ivy and eaves are in the way of the first
        for z in range(b.d):
            if x in (0, WIDE - 1) or z in (0, b.d - 1):
                for y in range(b.low + 1, b.top + 1):
                    b.set(x, y, z, "minecraft:barrier")
            elif (up := tops[x, z] + 1 if not inside(x, z) and any(inside(x + dx, z + dz) for dx in near for dz in near) else road.shut(x, z)) is not None:
                for y in range(up, b.top + 1):
                    if b.get(x, y, z)[0] in (VOID, AIR):
                        b.set(x, y, z, "minecraft:barrier")


def build() -> Scene:
    b = Scene()
    land.ground(b)
    pavement(b)
    for p, x in houses.north():
        b.place(p, x, 22)
    for p, x in houses.south():
        b.place(p, x, SOUTH, turn=2)
    b.place(houses.home(), 54, SOUTH, turn=2)
    b.lay(houses.apartments(), 100, 0, 22)
    beyond(b)
    tunnel(b)
    lorry(b)
    mountain(b)
    open_lot(b)
    street(b)
    bridge(b)
    fences(b)
    ivy(b)
    tidy(b)
    age(b)
    clear = {(x, z) for x in range(0, 36) for z in range(50, 57)} | {(x, z) for x in range(26, 38) for z in range(66, 81)} | {(x, z) for x in range(0, 9) for z in range(54, 71)}
    b.rng = random.Random("the hills")                                  # their own dice: what is changed on the street moves no tree
    land.wood(b, clear)
    land.undergrowth(b, {(x, z) for x, z, _ in land.WAY_UP})
    road.build(b)
    rooms(b)
    dusk(b)
    rim(b)
    return b
