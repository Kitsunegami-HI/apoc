"""Houses of one family behind a garden wall: low, under tiles or tin, with a verandah, a bath, mats, a car nobody came back for.

Each house is a function that draws a whole lot (plans in letters, see kits/homes.py) and takes a look; `places()` says which looks there are."""
from kits.homes import Home, place, weed
from lib.canvas import E, N, S, W

TOWNS = {"homes": 20, "shops": 3}
BOARDED = ((1, "boarded"),)
TILE, TIN = "roof_tile_grey", "roof_tin_red"


def verandah(k, wall="town_plaster_ochre", tile=TILE, left="lived", fence=("town_plaster_white", TILE + "_slab"), sunk=False):
    """The old house: one storey raised off the ground, a deck along the mat rooms, a big tiled roof with a small gable on it."""
    c = Home(seed=f"verandah {k}", wall=wall, base=1, fence=fence, left=left)
    g = """
HHHHHHH  HHHHHHH
     A      e   
 #2####0####1D# 
 #t,,%b'c%ksv.# 
 #,,x%w''%....# 
 #,,,%%:%%f...# 
 #=-=%...%=-..# 
 #n,,,-,,,,=..# 
 #,lu,=,q,,-..# 
 #u,,,=,q,K=_h# 
 #3:33#3:33#ii# 
 ~~~~~~~~~~~pp  
   U         p y
 T    y      p  
HHHHHHHHHHH ppHH
PPPPPPPPPPPPPPPP"""
    c.plan(g, 1)
    c.lid(g, 5)
    c.roof(1, 2, 14, 11, 5, "half", tile, courses=3)
    for x in (1, 6, 11): c.fill(x, 2, 11, x, 4, 11, "dark_oak_fence")
    c.put(8, 2, 6, "scattered_papers[facing=north]"); c.put(12, 2, 7, "broken_glass_debris[facing=east]")
    if sunk:        # the roof gave way over the middle rooms, and a tree has come up through it
        c.crumble(8, 8, 6, 4.3); c.note("closed", 1, 5, 2, 14, 11, 11)
        c.fall(6, 7, 10, 9, 2, .45, ("wood_debris", "roof_debris", "roof_debris", "concrete_rubble[size=small]")); c.tree(9, 8, 8, 3)
    c.tree(1, 13, 5, 2)
    c.age(10); c.litter((1,)); c.grow(.5); c.flanks((1,))
    for side, y in ((W, 4), (N, 4)): c.creep(1, 2, 14, 10, side, y, 2)
    return c


def gabled(k, wall="town_plaster_white", tile=TILE, left="lived", fence=("town_block_wall", "town_block_wall"), car="kei_car", burnt=False, fate=None):
    """Two storeys with the gable to the street, a low wing beside them, a balcony over the door, a car under a roof of sheets."""
    c = Home(seed=f"gabled {k}", wall=wall, fence=fence, left=left, **({"fate": fate} if fate else {}))
    g = """
HHHH   HHHHHHHHH
  e       A    H
               H
 ##1#0###D#    H
 #svk%b'%.#    H
 #...%w'%.#    H
 #...%%:%.#    H
 #........#    H
 #.%=-=%-%#    H
 #..=,,,,n#    /
 #..-,lu,,1    /
 #_h=,,u,t#    /
 #S##3:3###    /
  p          y /
HpHHHHHHHHH/////
PPPPPPPPPPPPPPPP"""
    u = """
                
                
                
 #1###2#        
 #t,,,,#        
 #,,qq,#        
 #.,,,,#        
 #o=-==#        
 #o..E.#        
 #o...x#        
 #o....#        
 #...K.#        
 #1#3:3#        
                
                
                """
    c.plan(g); c.lid(g, 4); c.plan(u, 4); c.lid(u, 8)
    c.up(2, 10, N)
    c.rail(3, 8, 3, 10, 5, W, gone=((3, 8),))
    c.lean(8, 2, 11, 13, 4, W, tile)
    c.fill(8, 5, 3, 9, 5, 3, wall); c.put(8, 6, 3, wall); c.fill(8, 5, 12, 9, 5, 12, wall); c.put(8, 6, 12, wall)
    c.note("closed", 8, 5, 3, 10, 7, 12)
    c.roof(1, 3, 7, 12, 8, "gable", tile, "z")
    for x in range(1, 8): c.put(x, 4, 13, "concrete_canopy[facing=south]")
    c.rail(1, 13, 7, 13, 5, S); c.put(2, 5, 13, "laundry_rack[facing=south]"); c.put(7, 5, 13, "ac_outdoor_unit[facing=west]")
    c.pipe(8, 13, 1, 3, N); c.back(0, 2, 5, E, "electric_meter")
    c.carport(12, 6, 15, 13, 4, TIN, posts=((12, 13), (15, 13)), gone=((14, 8), (14, 9)))
    if car: c.big(13, 1, 8, car, S)
    c.put(12, 1, 3, "wood_debris[facing=north]"); c.put(13, 1, 2, "shrub"); c.big(12, 1, 5, "bicycle", E); c.put(14, 1, 6, "cardboard_boxes[facing=south]")
    if burnt: c.burn(1, 3, 10, 12, (5, 3, 9), 8, 8)
    else: c.creep(1, 3, 7, 12, W, 9, 3, 24); c.creep(1, 3, 7, 12, N, 8, 1, 14)
    c.age(12); c.litter((0, 4)); c.grow(.5); c.flanks((0, 4))
    return c


def pencil(c, k, wall, x0=0, left="lived"):
    """The eighties: seven wide, three storeys, flat on top; the car lives in the ground floor behind a shutter."""
    h = Home(7, 16, f"pencil {k}", wall, left=left, fence=("town_block_wall",))
    h.plan("""
  A    
       
     e 
##0#D##
#b'%..#
#w'%..#
#%:%..#
#.....#
#%%:%.#
#___%.#
#___%.#
#___%.#
#___%_#
#___#S#
PPPPPPP
PPPPPPP""")
    one = """
       
       
       
#1##0##
#sv.K.#
#k....#
#..l..#
#n....#
#,,,.o#
#,u,.o#
#,,,.o#
#K,,.o#
#,,,..#
#3:3#1#
       
       """
    two = """
       
       
       
#1###1#
#,,,,t#
#,qq,,#
#,,,,,#
#-=%%-#
#..%o.#
#..%o.#
#.x%o.#
#..%o.#
#.....#
#33:31#
       
       """
    h.plan(one, 4); h.plan(two, 8)
    h.up(5, 11, N); h.up(4, 8, S, 4, under=None)
    h.flat_roof(0, 3, 6, 13, 12, rim=wall)
    h.clear(1, 1, 13, 3, 3, 13); h.shutter(1, 1, 13, S, 3, 3, down=2, state="half" if k % 2 else "bent")
    h.big(1, 1, 9, "kei_car", S)
    for y in (4, 8):
        for x in range(0, 7): h.put(x, y, 14, "concrete_canopy[facing=south]"); h.back(x, y + 1, 14, S, "balcony_panel" if k % 2 else "balcony_railing")
    h.put(4, 9, 14, "laundry_rack[facing=south]"); h.put(0, 5, 14, "ac_outdoor_unit[facing=east]"); h.put(5, 5, 14, "planter[facing=south]")
    h.pipe(6, 14, 1, 3); h.back(4, 2, 14, N, "electric_meter")
    h.big(2, 13, 5, "rooftop_water_tank", S); h.put(5, 13, 10, "tv_antenna[facing=south]"); h.put(1, 13, 11, "laundry_rack[facing=north]")
    h.age(6, 5, 13); h.litter((0, 4, 8)); h.grow(.5); h.flanks((0, 4, 8), much=1, long=3)
    return h


def shack(c, k, wall, tile, x0=8, left="lived"):
    """Eight wide, two low storeys of boards under a roof of sheets, one patched wall of rust, right at the pavement."""
    h = Home(8, 16, f"shack {k}", wall, left=left, inner="pier_timber_planks", fence=("town_corrugated_rust",))
    h.plan("""
HHHH  HH
        
 A      
    e   
##0##D##
#b'%..k#
#c'%..s#
#%:%..v#
#.....f#
#.-,,,,#
#.=,l,n#
#.=,u,,#
#__h,,,#
#SS##33#
PPPPPPPP
PPPPPPPP""")
    u = """
        
        
        
        
#1###11#
#,,,,,t#
#,,q,,,#
#.,q,,.#
#o-=%-=#
#o.....#
#o.K...#
#o.....#
#......#
#12##21#
        
        """
    h.plan(u, 4); h.lid(u, 8)
    h.up(1, 11, N)
    h.roof(0, 4, 7, 13, 8, "low", tile, courses=3, ends=0)
    for x in range(0, 8): h.put(x, 4, 14, f"{tile}_stairs[facing=north]")
    h.flanks((0, 4), long=3)
    h.swap(5, 1, 4, 7, 8, 13, wall, "town_corrugated_rust") if k % 2 else h.swap(0, 5, 13, 7, 8, 13, wall, "town_corrugated_blue")
    h.back(4, 7, 14, N, "window_box_ac"); h.put(3, 1, 14, "planter[facing=south]"); h.back(6, 5, 14, S, "balcony_railing"); h.back(5, 5, 14, S, "balcony_railing")
    h.litter((0, 4)); h.grow(.55)
    return h


def pair(k, wall="town_tile_white", boards="town_wood_siding", tile=TIN, left="lived", west="pencil", other=None):
    """Two narrow houses side by side with a crack between them: one of the eighties with its car inside, one of boards and tin."""
    c = Home(seed=f"pair {k}", wall=wall)
    a, b = pencil(c, k, wall, left=left), shack(c, k, boards, tile, left=other or left)
    if west == "pencil": c.paste(a, 0, 0, 0); c.paste(b, 8, 0, 0); gap = 7
    else: c.paste(b, 0, 0, 0); c.paste(a, 9, 0, 0); gap = 8
    c.fill(gap, 0, 0, gap, 0, 13, "road_gravel_shoulder"); c.fill(gap, 0, 14, gap, 0, 15, "sidewalk_paver")
    for z in (2, 5, 8, 11): c.put(gap, 1, z, weed(c.rng))
    return c


def bungalow(k, wall="town_wood_siding", tile=TIN, left="lived", fence=("town_corrugated_rust",), patch="town_corrugated_rust"):
    """One low storey under tin, a shed, and rows of vegetables where others have a garden."""
    c = Home(seed=f"bungalow {k}", wall=wall, inner="pier_timber_planks", fence=fence, left=left)
    g = """
NNNNNN  NNNNNNNN
     A          
 #0##1#D#  #### 
 #b%ksv.#  #CO# 
 #':....#  #x.# 
 #c%f...#  #..# 
 #%%=-==#  #1:# 
 #......1       
 #.,lu,n#      p
 #.,qq,,#     pp
 #h,,,,t#  ppppp
 #S##3:3#pppF   
  pppppppp      
                
NNNN NNNNNNNN NN
PPPPPPPPPPPPPPPP"""
    c.plan(g, 0)
    c.lid(g, 4)
    c.roof(1, 2, 8, 11, 4, "gable", tile, "x")
    c.clear(11, 4, 2, 14, 4, 6); c.carport(10, 1, 15, 7, 4, TIN, gone=((13, 5),))
    c.fill(11, 1, 2, 14, 3, 2, patch); c.fill(14, 1, 2, 14, 3, 6, patch); c.fill(11, 1, 2, 11, 3, 6, patch); c.fill(12, 1, 6, 12, 3, 6, patch); c.put(13, 3, 6, patch)
    q = c.rng
    for x in range(10, 15):
        for z in (12, 13) if x % 2 else ():
            c.put(x, 0, z, "coarse_dirt"); c.put(x, 1, z, q.choice(("shrub", "weeds[variant=3]", "weeds[variant=0]")))
    for z in (12, 13): c.put(3, 0, z, "coarse_dirt"); c.put(5, 0, z, "coarse_dirt"); c.put(5, 1, z, "shrub")
    c.put(13, 1, 13, "cable_reel[facing=south]"); c.put(9, 1, 8, "laundry_rack[facing=east]"); c.put(9, 1, 3, "washing_machine[facing=east]"); c.put(10, 1, 9, "wood_debris[facing=east]")
    c.swap(1, 1, 2, 1, 3, 7, wall, patch); c.swap(5, 1, 2, 8, 3, 2, wall, patch)
    c.litter(); c.grow(.6, .18)
    return c


def nineties(k, wall="town_plaster_white", tile=TILE, left="lived", fence=("town_tile_brown", "guard_pipe"), held=False, car="kei_van"):
    """Square, two storeys, four slopes of tiles, a balcony along the front and the drive beside it: the last houses that were built here."""
    c = Home(seed=f"nineties {k}", wall=wall, fence=fence, left=left, **({"fate": BOARDED} if held else {}))
    g = """
HHHHHHHH  HHHHHH
                
   A    e       
 #1##0###D#     
 #ks.%b'%.#     
 #v..%w':.#     
 #f..%%%%.#     
 #n.......#     
 #,,,=....#     
 #,l,-..._#    /
 #,u,=.h__#    /
 #3:3##1SS#    /
        pp  y  /
 T  y   pp    //
HHHHHHHHppHH////
PPPPPPPPPPPPPPPP"""
    u = """
                
                
                
 #1##0##1##     
 #t,,%B...#     
 #,,,:.qq.#     
 #=-=%%%%%#     
 #...oooo%#     
 #........#     
 #..x..,,,#     
 #,n,..,l,#     
 #1##3:3#1#     
                
                
                
                """
    c.plan(g, turn={"n": S}); c.lid(g, 4); c.plan(u, 4); c.lid(u, 8)
    c.up(8, 7, W, under=None)
    c.rail(5, 8, 8, 8, 5, N, "catwalk_railing")
    c.roof(1, 3, 10, 11, 8, "hip", tile)
    for x in range(3, 11): c.put(x, 4, 12, "concrete_canopy[facing=south]"); c.back(x, 5, 12, S, "balcony_panel")
    for x in (3, 10): c.fill(x, 1, 12, x, 3, 12, "weathered_concrete_wall") if x == 3 else None
    c.put(9, 5, 12, "laundry_rack[facing=south]"); c.back(3, 6, 12, N, "window_box_ac"); c.pipe(1, 12, 1, 7)
    if car: c.big(12, 1, 7, car, S)
    c.big(12, 1, 3, "bicycle", S); c.put(14, 1, 4, "trash_cage[facing=west]")
    if held:        # someone held out here: the front door blocked from inside, sacks on the balcony, one way in through the kitchen
        for x in (7, 8): c.put(x, 1, 10, "crate_stack")
        c.put(7, 2, 10, "crate_stack"); c.put(6, 1, 10, None)
        for x in range(4, 9): c.put(x, 5, 12, "sandbag[facing=south,layers=3]") if x % 3 else None
        c.put(3, 5, 10, "sleeping_bag[facing=south]"); c.put(5, 5, 9, "field_stove[facing=south,state=off]"); c.put(4, 5, 8, "water_jerrycan"); c.put(2, 5, 8, "ration_box"); c.put(6, 1, 13, "razor_wire")
    c.tree(1, 13, 6, 2)
    c.creep(1, 3, 10, 11, W, 7, 2, 18); c.creep(1, 3, 10, 11, E, 7, 2, 12)
    c.age(10); c.litter((0, 4)); c.grow(.5); c.flanks((0, 4))
    return c


def lodger(k, wall="town_plaster_grey", tile=TIN, left="lived", fence=("town_block_wall", "weathered_concrete_slab")):
    """A square house of plaster whose upper floor was let: an iron stair outside goes up to a door of its own."""
    c = Home(seed=f"lodger {k}", wall=wall, fence=fence, left=left)
    g = """
HHHHHHHHHHH  HHH
     A       e  
                
     #0##1##D## 
     #b'%ksv..# 
     #c'%....f# 
     #%:%-=%-=# 
     #........# 
     #_h=,,,,.# 
     S_.-,lu,,1 
     #__=,,,,n# 
     ####3:33## 
  pppp        y 
  p      y   y  
HHpHHHHHHHHHHHHH
PPPPPPPPPPPPPPPP"""
    u = """
                
                
                
     #1###0##1# 
     #,,,=b'%K# 
     #,qq=c':.# 
     #,,t=%%%.# 
     D...-....1 
     #..k=-=%=# 
     #..s=,,,t# 
     #..m=,ln,# 
     #11###22## 
                
                
                
                """
    c.plan(g); c.lid(g, 4); c.plan(u, 4, turn={"k": E, "s": E, "f": W}); c.lid(u, 8)
    c.roof(5, 3, 14, 11, 8, "hip", tile)
    # the stair outside, along the west wall from the street, and its landing before the upper door
    for z in (6, 7, 8): c.put(4, 4, z, "metal_catwalk"); c.put(3, 4, z, "metal_catwalk")
    c.stairs(3, 1, 12, N, 4, 2, "steel_stairs")
    for z in (6, 7, 8): c.back(3, 5, z, W, "catwalk_railing")
    c.back(4, 5, 6, N, "catwalk_railing")
    for x, z in ((3, 6),): c.fill(x, 1, z, x, 3, z, "weathered_concrete_wall")
    c.carport(3, 6, 4, 9, 8, tile)
    c.back(4, 6, 8, E, "electric_meter"); c.put(4, 5, 6, "washing_machine[facing=south]")
    c.pent(8, 12, 4, 12, tile); c.pipe(5, 12, 1, 7); c.back(12, 6, 12, N, "window_box_ac"); c.put(1, 1, 4, "oil_drum"); c.put(1, 1, 5, "trash_bags[facing=east]"); c.big(1, 1, 8, "bicycle", E)
    c.creep(5, 3, 14, 11, E, 7, 3, 20); c.age(12); c.litter((0, 4)); c.grow(.55, .16); c.flanks((0, 4), long=3)
    return c


def places():
    looks = [
        ("verandah", verandah, dict(), dict(wall="town_wood_siding", tile=TILE, left="packed", fence=("town_block_wall", "weathered_concrete_slab")), dict(wall="town_plaster_white", sunk=True, fence=("town_block_wall",))),
        ("gabled", gabled, dict(), dict(wall="town_plaster_ochre", left="packed", car=None, fence=("town_block_wall",)), dict(wall="town_wood_siding", burnt=True)),
        ("pair", pair, dict(), dict(wall="town_tile_brown", west="shack", left="packed", other="lived", tile=TILE)),
        ("bungalow", bungalow, dict(), dict(wall="town_plaster_ochre", tile=TILE, fence=("town_block_wall",), patch="town_corrugated_blue", left="packed")),
        ("nineties", nineties, dict(), dict(wall="town_plaster_ochre", held=True, left="held", tile=TIN, car="kei_car", fence=("town_block_wall", "town_block_wall"))),
        ("lodger", lodger, dict(), dict(wall="town_plaster_white", tile=TILE, left="packed")),
    ]
    foes = {"verandah_3": (9, 2, 9), "gabled_2": (4, 5, 6), "pair_2": (3, 5, 10), "bungalow_2": (3, 1, 7), "nineties_2": (3, 1, 8), "lodger_2": (8, 1, 9)}
    for name, house, *them in looks:
        for i, look in enumerate(them): yield place(f"homes_house_{name}_{i + 1}", house(i + 1, **look), i, house.__doc__, foe=foes.get(f"{name}_{i + 1}"))
