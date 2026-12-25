"""What a street of homes has besides homes: a small shrine under its trees, a playground nobody mowed, a public bath with its chimney."""
from kits.homes import BOARDS, Home, place, weed
from lib import blocks as B
from lib.canvas import E, N, S, W

TOWNS = {"homes": 6, "shops": 2}
TILE, TIN = "roof_tile_grey", "roof_tin_red"
PAINT = "mall_cladding_red"         # vermilion after twenty summers
STONE = "weathered_concrete"
LEAF, PINE, DYING = "town_leaves", "town_leaves_pine", "town_leaves_withered"
POST, SLIDE = "steel_post", "quay_concrete"


def torii(c, x0, x1, z, high=6, red=True):
    """A gate: two posts, a tie beam that passes between them, a lintel that sticks out, a cap on it. Of timber once painted, or of stone."""
    for x in (x0, x1): c.put(x, 1, z, "quay_concrete" if red else STONE)
    if red:
        for x in (x0, x1): c.fill(x, 2, z, x, high, z, PAINT)
        c.fill(x0 + 1, high - 1, z, x1 - 1, high - 1, z, PAINT); c.fill(x0 - 1, high + 1, z, x1 + 1, high + 1, z, PAINT)
        c.fill(x0 - 1, high + 2, z, x1 + 1, high + 2, z, TILE + "_slab")
    else:
        for x in (x0, x1): c.fill(x, 2, z, x, high, z, STONE + "_wall")
        for x in range(x0, x1 + 1):
            c.put(x, high - 1, z, f"{STONE}_wall[" + ",".join(k for k in ("east=low" if x < x1 else "", "west=low" if x > x0 else "", "up=" + ("true" if x in (x0, x1) else "false")) if k) + "]")
        c.fill(x0 - 1, high + 1, z, x1 + 1, high + 1, z, f"{STONE}_slab[type=top]"); c.fill(x0 - 1, high + 2, z, x1 + 1, high + 2, z, STONE + "_slab")


def lantern(c, x, z):
    """A stone lantern."""
    c.put(x, 1, z, STONE + "_wall"); c.put(x, 2, z, "quay_concrete"); c.put(x, 3, z, STONE + "_slab")


def shrine(k, gate="red", hall="town_wood_siding", tile=TILE, sunk=False):
    """A gate, a path of slabs between lanterns, a basin, a hall on stilts with its box for coins, cedars over all of it."""
    c = Home(seed=f"shrine {k}", wall=hall, inner=hall, base=0, fence=("town_block_wall",) if k % 2 else (STONE + "_wall",), earth="road_gravel_shoulder")
    g = """
HHHHHHHHHHHHHHHH
H              H
H              H
H              H
H              H
H              H
H              H
H              H
H      pp      H
H      pp      H
H      pp      H
H      pp      H
H      pp      H
       pp       
HHHH pppppp HHHH
PPPPPPPPPPPPPPPP"""
    c.plan(g)
    # the hall: a deck a step up, a room of two by four behind it, doors of paper
    c.fill(4, 0, 1, 11, 0, 7, STONE); c.fill(4, 1, 1, 11, 1, 7, BOARDS)
    c.fill(7, 1, 8, 8, 1, 8, "pier_timber_slab")
    c.ring(5, 2, 10, 5, 2, 4, hall)
    c.clear(6, 2, 3, 9, 4, 4)
    for x in (6, 9):
        for y in (2, 3): c.put(x, y, 5, "shoji_screen[facing=south]")
    c.clear(7, 2, 5, 8, 3, 5); c.fill(5, 5, 2, 10, 5, 5, BOARDS);
    for x in (4, 11):
        for z in (1, 7): c.fill(x, 2, z, x, 4, z, "timber_post")
    for x in (6, 9): c.fill(x, 2, 7, x, 4, 7, "timber_post")
    c.back(4, 2, 2, W, "balcony_railing"); [c.back(4, 2, z, W, "balcony_railing") for z in (3, 4, 5, 6)]; [c.back(11, 2, z, E, "balcony_railing") for z in (2, 3, 4, 5, 6)]
    c.back(5, 2, 7, S, "balcony_railing"); c.back(10, 2, 7, S, "balcony_railing")
    c.fill(5, 5, 1, 10, 5, 1, BOARDS); c.fill(4, 5, 1, 4, 5, 7, BOARDS); c.fill(11, 5, 1, 11, 5, 7, BOARDS); c.fill(5, 5, 6, 10, 5, 7, BOARDS)
    c.roof(4, 1, 11, 7, 5, "half", tile, "x", over=1, courses=2)
    c.put(6, 2, 3, "tansu[facing=south]"); c.put(9, 2, 3, "planter[facing=south]"); c.put(7, 2, 3, "low_table"); c.put(8, 2, 3, "scattered_papers[facing=south]")
    c.put(6, 2, 4, "floor_cushion[facing=south]");
    c.put(7, 2, 6, None); c.put(9, 2, 6, "shipping_crate[facing=south]")
    c.note("closed", 5, 6, 2, 10, 9, 6)
    # the basin under its little roof, and the rack for wooden wishes
    c.fill(12, 1, 10, 13, 1, 10, "quay_concrete"); c.put(12, 2, 10, "moss_carpet_patch[facing=south]"); c.fill(12, 1, 9, 12, 2, 9, "timber_post");
    c.fill(14, 1, 9, 14, 2, 9, "timber_post"); c.fill(12, 3, 9, 14, 3, 10, f"{tile}_slab"); c.put(14, 1, 10, "trash_bags[facing=west]")
    c.put(2, 1, 10, "standing_board[facing=east,text=1]"); c.fill(1, 1, 7, 1, 1, 7, "wood_debris[facing=south]")
    # stone lanterns either side of the path, one of them down
    lantern(c, 5, 10); lantern(c, 10, 10); lantern(c, 5, 12)
    c.put(10, 1, 12, STONE + "_wall"); c.put(11, 1, 12, "concrete_rubble[size=medium,facing=east]")
    torii(c, 4, 11, 13, red=gate == "red")
    if sunk:
        c.crumble(11, 7, 3, 3.6); c.fall(9, 1, 13, 6, 1, .5); c.fall(8, 3, 9, 4, 2, .5)
        c.clear(9, 7, 13, 12, 8, 13); c.put(11, 6, 13, None)
    c.tree(2, 3, 11, 3, PINE); c.tree(13, 4 if not sunk else 6, 12, 3, PINE); c.tree(2, 12, 8, 2, DYING if sunk else LEAF)
    c.grow(.7, .16, 8)
    return c


def playground(k, hill=True, camp=False):
    """A playground between the houses: a hill of concrete with a tunnel under it, swings, a slide, three drainpipes, a sandpit, a toilet hut."""
    c = Home(seed=f"playground {k}", wall="town_tile_white", inner="town_tile_white", fence=("town_block_wall",))
    g = """
HHHHHHHHHHHHHHHH
H         #0#0#H
H         #c%c#H
H         #:%:#H
H         #..s#H
H         #:###H
J              H
J              H
J              H
J              J
J              J
J              J
J              J
J              J
JJJJ       JJJJJ
PPPPPPPPPPPPPPPP"""
    c.plan(g.replace("s#H", "'#H").replace("..", "''"))
    q = c.rng
    c.fill(10, 4, 1, 14, 4, 5, "weathered_concrete_slab"); c.put(12, 1, 6, "scrub_sink[facing=south]");
    c.put(10, 1, 6, "trash_bags[facing=south]")
    if hill:            # the hill: steps no higher than a child, a tunnel from one side to the other
        for x in range(1, 9):
            for z in range(1, 9):
                far = ((x - 4.5) ** 2 + (z - 4.5) ** 2) ** .5
                h = round(8.4 * max(0, 1 - (far / 4.1) ** 2) ** .5)
                if h and (x, 1, z) not in c.cells:
                    c.fill(x, 1, z, x, h // 2, z, STONE) if h > 1 else None
                    if h % 2: c.put(x, h // 2 + 1, z, STONE + "_slab")
        c.clear(1, 1, 4, 8, 2, 4)
        for x in (4, 5):        # steps up its front
            for i, z in enumerate((8, 7, 6, 5)): c.fill(x, 1, z, x, i + 1, z, STONE); c.clear(x, i + 1, z, x, 6, z); c.put(x, i + 1, z, STONE + "_stairs[facing=north]")
        c.put(3, 1, 4, "leaf_litter[facing=south]"); c.put(5, 1, 4, "cardboard_boxes[facing=south]"); c.put(6, 1, 4, "scattered_papers[facing=east]")
    else:               # a climbing frame
        for x in range(3, 8):
            for z in range(2, 7):
                if x % 2 and not z % 2: c.fill(x, 1, z, x, 4 if (x, z) == (5, 4) else 3, z, POST)
                elif x % 2 or not z % 2: c.put(x, 3, z, POST + ("[axis=z]" if x % 2 else "[axis=x]"))
                elif (x, z) != (6, 3): c.put(x, 3, z, "metal_catwalk")
        c.ladder(3, 1, 7, 3, N)
    # swings: a beam on two frames, one seat hangs by a single chain
    for x in (9, 14): c.fill(x, 1, 8, x, 4, 8, POST)
    c.fill(10, 4, 8, 13, 4, 8, POST + "[axis=x]")
    for x in (10, 13): c.fill(x, 2, 8, x, 3, 8, "chain[axis=y]"); c.put(x, 1, 8, "pier_timber_slab[type=top]")
    c.put(11, 3, 8, "chain[axis=y]"); c.put(11, 1, 9, "wood_debris[facing=east]")
    # the slide, up from the back
    c.put(2, 3, 11, "metal_catwalk"); c.put(3, 3, 11, "metal_catwalk");
    c.fill(2, 1, 11, 2, 2, 11, POST); c.fill(3, 1, 11, 3, 2, 11, POST)
    c.ladder(2, 1, 10, 3, S); c.ladder(3, 1, 10, 3, S)
    for x in (2, 3):
        for i in range(2): c.put(x, 2 - i, 12 + i, SLIDE + "_stairs[facing=north]")
    c.back(2, 4, 11, W, "catwalk_railing"); c.back(3, 4, 11, E, "catwalk_railing")
    # drainpipes to crawl through, and a sandpit in a kerb
    for z in (11, 12): c.fill(11, 1, z, 13, 1, z, "pipe_large[axis=x]")
    c.fill(11, 2, 11, 13, 2, 11, "pipe_large[axis=x]") if k % 2 else None
    c.fill(5, 0, 10, 9, 0, 13, "sidewalk_paver"); c.fill(6, 0, 11, 8, 0, 12, "town_soil"); c.put(7, 1, 11, "traffic_cone") if camp else c.put(8, 1, 12, weed(q))
    c.put(5, 1, 9, "street_bench[facing=south]"); c.put(8, 1, 9, "street_bench[facing=south]"); c.put(4, 1, 13, "standing_board[facing=south,text=1]")
    if camp:
        c.put(2, 1, 4, "sleeping_bag[facing=east]"); c.put(8, 1, 6, "field_stove[facing=south,state=off]"); c.put(9, 1, 6, "ration_box"); c.put(9, 1, 7, "crate_stack")
    c.tree(14, 13, 7, 3, LEAF); c.tree(1, 8, 8, 3, LEAF if hill else DYING); c.tree(1, 1, 7, 2, PINE)
    for x in range(1, 15):
        if x not in range(4, 11) and (x, 2, 14) not in c.cells and (x, 1, 14) in c.cells and q.random() < .35: c.put(x, 2, 14, c.hedge)
    c.age(4); c.grow(.65, .2, 8)
    return c


def places():
    looks = [
        ("playground", playground, dict(), dict(hill=False, camp=True)),
        ("shrine", shrine, dict(), dict(gate="stone", hall="town_plaster_white", sunk=True)),
    ]
    foes = {"playground_2": (6, 1, 7), "shrine_2": (7, 1, 10)}
    for name, house, *them in looks:
        for i, look in enumerate(them): yield place(f"homes_corner_{name}_{i + 1}", house(i + 1, **look), i, house.__doc__, foe=foes.get(f"{name}_{i + 1}"), chance=.15)
