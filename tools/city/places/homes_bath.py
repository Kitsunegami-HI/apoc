"""The public bath: a front like a temple, shoes off, men left and women right of the woman who takes the money, a hall of white tiles with a
mountain painted over the tubs, the boiler behind it and a chimney one sees from everywhere. One lot wide, two deep."""
from kits.homes import BOARDS, Home, place, weed
from lib import blocks as B
from lib.canvas import E, N, S, W

TOWNS = {"homes": 4, "shops": 2}
TILE, TIN = "roof_tile_grey", "roof_tin_red"
STONE, WHITE = "weathered_concrete", "town_tile_white"
MOUNTAIN = """
aaaaaaaaaaaa
aaaaawwaaaaa
aaaawwwwaaaa
aaabbwbbbaaa
gabbbbbbbbag""".strip().split("\n")
PAINT = {"a": "mall_cladding_ivory", "w": "town_tile_white", "b": "mall_cladding_blue", "g": "mall_cladding_green"}


def bath(k, wall="town_plaster_white", tile=TILE, broken=False):
    """Twelve wide inside; a forecourt with bicycles, a porch, a hall for shoes, two changing rooms, the hall with the tubs, the boiler room."""
    c = Home(16, 32, seed=f"bath {k}", wall=wall, inner="town_wood_siding", fence=("town_block_wall",))
    g = """
                
 ##0###0##D#1## 
 #____________# 
 #____________# 
 #____________# 
 ###:########## 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 #''''''%'''''# 
 ##3::33%33::3# 
 #......%.....# 
 #......%.....# 
 1......%.....1 
 #......%.....# 
 1......%.....1 
 #......%.....# 
 ###::##.##::## 
 #____________# 
 #____________# 
 ##1#SS##SS#1## 
     pppppp     
    pppppppp    
 HH pppppppp HH 
pppppppppppppppp
pppppppppppppppp
PPPPPPPPPPPPPPPP"""
    c.plan(g, wall=wall, inner="town_wood_siding")
    rows = [r for r in g.split("\n") if r]
    # the hall is of tiles, inside and out; the rooms before it are four high
    for z in range(5, 16):
        for x in range(1, 15):
            if (x, 1, z) in c.cells or (x, 3, z) in c.cells:
                for y in range(1, 4):
                    if c.name(x, y, z) in (wall, "town_wood_siding"): c.put(x, y, z, WHITE)
    for z in range(16, 26):
        for x in range(1, 15):
            if rows[z][x] in "#%123:S": c.put(x, 4, z, wall if x in (1, 14) or z == 25 else "town_wood_siding")
    c.fill(1, 5, 15, 14, 5, 25, BOARDS); c.ring(1, 15, 14, 25, 5, 5, wall)
    c.roof(1, 16, 14, 25, 5, "half", tile, "z", courses=3)
    # the hall: eight high, a band of frosted glass under the roof, a lantern on it for the steam
    for x in (1, 14): c.fill(x, 4, 5, x, 7, 15, wall)
    for z in (5, 15): c.fill(1, 4, z, 14, 7, z, wall)
    c.fill(2, 4, 6, 13, 7, 14, None); c.fill(2, 4, 14, 2, 4, 14, None)
    for z in (6, 7, 9, 10, 12, 13):
        for x, side in ((1, W), (14, E)): c.put(x, 6, z, f"window_frosted[facing={side},condition={c.rng.choice(('whole', 'broken', 'whole'))}]")
    c.fill(1, 8, 5, 14, 8, 15, BOARDS)
    c.fill(1, 5, 4, 14, 8, 4, wall)          # a second skin outside, behind the picture
    c.roof(1, 4, 14, 15, 8, "low", TIN, "z", over=1, courses=2, ends=0)
    c.clear(5, 8, 8, 10, 10, 12); c.ring(4, 7, 11, 13, 9, 11, wall); c.clear(5, 8, 8, 10, 11, 12); c.fill(4, 8, 7, 11, 8, 13, BOARDS); c.clear(5, 8, 8, 10, 8, 12)
    for z in (8, 9, 11, 12):
        for x, side in ((4, W), (11, E)): c.put(x, 11, z, f"window_ribbon[facing={side},condition={c.rng.choice(('whole', 'broken'))}]")
    c.fill(4, 12, 7, 11, 12, 13, BOARDS); c.fill(3, 12, 6, 12, 12, 14, f"{TIN}_slab")
    c.note("closed", 0, 9, 4, 15, 16, 15); c.note("closed", 0, 13, 4, 15, 14, 15); c.note("closed", 8, 4, 6, 8, 7, 14); c.note("closed", 4, 5, 25, 11, 8, 29)
    # the mountain, and the tubs under it
    q = c.rng
    for i, row in enumerate(MOUNTAIN):
        for x, ch in enumerate(row):
            if q.random() > .06: c.put(x + 2, 7 - i, 5, PAINT[ch])
            else: c.put(x + 2, 7 - i, 5, STONE)
    for a, b, wet in ((2, 6, True), (9, 13, False)):        # x of a tub; its rim is one high, a step before it
        c.fill(a, 1, 8, b, 1, 8, WHITE); c.fill(b if a == 2 else a, 1, 6, b if a == 2 else a, 1, 8, WHITE)
        for x in range(a, b + 1):
            for z in (6, 7):
                if (x, 1, z) in c.cells: continue
                c.put(x, 0, z, "clinical_tile")
                if wet: c.put(x, 1, z, "water")
                elif q.random() < .5: c.put(x, 1, z, q.choice(("leaf_litter[facing=south]", "moss_carpet_patch[facing=west]", "broken_glass_debris[facing=east]")))
        c.put((a + b) // 2, 1, 9, "clinical_tile_slab")
    for z in (10, 12, 14):          # taps along the walls, and along the wall between the two halves
        for x, side in ((2, E), (7, W), (9, E), (13, W)):
            if z > 10 or x in (2, 13): c.put(x, 1, z, f"barracks_washbasin[facing={side}]")
    c.clear(8, 1, 10, 8, 2, 11); c.put(8, 1, 11, "concrete_rubble[size=small,facing=east]")            # the wall between them has a hole now
    # changing rooms
    for x, side in ((2, E), (13, W)):
        for z in (17, 19) if x == 2 else (17,): c.put(x, 1, z, f"tall_locker_bottom[facing={side}]"); c.put(x, 2, z, f"tall_locker_top[facing={side}]")
    c.put(7, 1, 18, "barber_chair[facing=west]"); c.put(4, 1, 19, "mess_bench[facing=east]"); c.put(5, 1, 19, "mess_bench[facing=east]"); c.put(11, 1, 19, "mess_bench[facing=east]")
    c.put(7, 1, 20, "display_cooler[facing=west,state=off]"); c.put(9, 1, 17, "washing_machine[facing=east]"); c.put(9, 1, 18, "washing_machine[facing=east]"); c.put(9, 1, 20, "tv_old[facing=east]")
    c.put(2, 1, 21, "scattered_papers[facing=west]"); c.put(12, 1, 21, "wood_debris[facing=west]"); c.put(6, 1, 16, "broken_glass_debris[facing=west]")
    # where the money was taken, seen from both sides, and the racks for shoes
    c.put(8, 1, 22, "cash_register_counter[facing=south]"); c.put(8, 3, 22, "town_wood_siding"); c.put(8, 1, 21, "swivel_chair[facing=south]")
    for x, side in ((2, E), (13, W)): c.put(x, 1, 23, f"shoe_rack[facing={side}]"); c.put(x, 1, 24, f"planter[facing={side}]")
    c.put(7, 1, 24, "standing_board[facing=south,text=1]")
    # the boiler room, wood stacked for a winter that was not needed
    c.fill(1, 4, 1, 14, 4, 4, "town_roof_felt"); c.fill(1, 4, 1, 14, 4, 1, STONE)
    for x in range(1, 15): c.put(x, 5, 1, "parapet_cap[facing=north]")
    c.fill(6, 1, 3, 9, 2, 4, "tank_shell"); c.put(5, 1, 4, "pipe_valve[facing=west]"); c.put(10, 1, 4, "sump_pump[facing=south]")
    for y in (1, 2): c.fill(12, y, 4, 13, y, 4, "pier_piling[axis=x]") if y == 1 else c.put(13, y, 4, "pier_piling[axis=x]")
    c.put(2, 1, 2, "steel_footlocker[facing=east]"); c.put(2, 1, 3, "workbench_vise[facing=east]"); c.put(7, 1, 2, "ash_scorch_decal[facing=east]")
    top = 27 if not broken else 13
    c.fill(12, 1, 2, 13, top, 3, STONE)
    for y in (9, 15, 21, 25):
        if y < top: c.fill(12, y, 2, 13, y, 3, "deck_plate")
    if not broken: c.fill(12, top, 2, 13, top, 3, "reinforced_bunker_concrete")
    # the porch: a gable of its own over the doors, on two posts
    c.roof(5, 25, 10, 28, 5, "low", tile, "z", over=1, courses=2, ends=0, end="town_wood_siding")
    for x in (7, 8): c.put(x, 3, 27, "lantern_red[text=1]")
    c.fill(5, 4, 26, 10, 4, 28, BOARDS)
    for x in (5, 10): c.fill(x, 1, 28, x, 4, 28, "timber_post")
    c.big(6, 5, 29, "shop_sign_bath", S)
    for x in (5, 6, 9, 10): c.back(x, 3, 26, N, f"noren[text={2 if x < 8 else 3}]")           # men left, women right
    c.big(1, 1, 29, "bicycle", E); c.put(12, 1, 29, "street_bench[facing=south]"); c.put(13, 1, 27, "trash_bags[facing=south]"); c.put(2, 1, 27, "shrub"); c.put(14, 1, 26, "ac_outdoor_unit[facing=south]") if (14, 1, 26) not in c.cells else None
    c.put(1, 1, 27, "shrub")
    c.pipe(1, 26, 1, 4); c.pipe(14, 26, 1, 4)
    if broken:          # the chimney came down through the roof of the hall
        painted = {at: b for at, b in c.cells.items() if at[2] in (4, 5) and at[1] < 9}
        c.crumble(9, 9, 9, 4.6, rag=.6); c.cells.update(painted); c.rubble(6, 8, 12, 13, 1, .45, .3)
        for i, (x, z) in enumerate(((10, 9), (10, 10), (9, 12), (11, 9))): c.put(x, 1, z, STONE)
        c.put(10, 2, 9, STONE)
    c.creep(1, 5, 14, 15, W, 7, 2, 20); c.creep(1, 1, 14, 25, E, 6, 3, 18)
    c.age(14, 6, 9); c.litter((0,), .04); c.grow(.5); c.tree(14, 28, 6, 2, "town_leaves_pine")
    return c


def places():
    for i, look in enumerate((dict(), dict(wall="town_plaster_ochre", broken=True))):
        yield place(f"homes_bath_{i + 1}", bath(i + 1, **look), i, bath.__doc__, lots=(1, 2), foe=(5, 1, 12) if i else None)
