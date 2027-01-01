"""Street-front coordinates. One set of plans for both the facility and the minimal palette."""
from collections import deque
from nbt_writer import _states

F = "apoc_facility:"
DIR = ["north", "east", "south", "west"]
# The fallback never changes dimensions, door positions, stairs or clues.
BASE = dict(
    flagstone_path="stone_bricks", valley_stone="cobblestone", dry_stone_wall="mossy_stone_bricks",
    moss_ground="moss_block", town_soil="coarse_dirt", town_trunk="oak_log", town_leaves="oak_leaves",
    garden_hedge="azalea_leaves", shrub="azalea", inn_wall="calcite", inn_wall_worn="diorite",
    town_plaster_grey="light_gray_concrete", town_plaster_white="white_terracotta",
    town_plaster_white_worn="calcite", town_plaster_grey_worn="andesite", heavy_timber="stripped_dark_oak_log",
    town_wood_siding="dark_oak_planks", pier_timber_planks="spruce_planks", town_wood_stairs="spruce_stairs",
    roof_tile_grey="deepslate_tiles", roof_tile_grey_slab="deepslate_tile_slab",
    roof_tile_grey_stairs="deepslate_tile_stairs", town_wood_slab="spruce_slab", timber_post="spruce_log",
    lattice_panel="dark_oak_trapdoor", shoji_screen="white_stained_glass", sliding_door_wood="spruce_door",
    shoe_rack="bookshelf", tansu="dark_oak_planks", low_table="dark_oak_slab", floor_cushion="brown_carpet", crate_stack="spruce_planks",
    bath_bucket="composter", clothes_basket="loom", timber_rail="spruce_fence", offering_set="flower_pot",
    valley_stone_stairs="stone_brick_stairs", dry_stone_wall_slab="stone_brick_slab",
)


def basic(name, props):
    if not name.startswith(F):
        return name, props
    key = name.split(":")[1]
    result = {}
    if key in ("town_trunk","heavy_timber","timber_post","sliding_door_wood") or key.endswith(("_stairs","_slab")):
        result = props
    if key in ("garden_hedge","town_leaves"):
        result = {"persistent":"true"}
    if key == "lattice_panel":
        result = {"open":"true","facing": props["facing"]}
    if key == "timber_rail":
        along = ("east","west") if props["facing"] in ("north","south") else ("north","south")
        result = {d:"true" for d in along}
    return "minecraft:"+BASE[key], result


def material(name, props):
    if name not in BASE:
        return name
    full = F+name
    states = _states(full)
    assert states is not None and all(k in states and v in states[k] for k,v in props.items()), (full,props,states)
    return full


# Signs must have evidence apart from the sign and the evidence must still be present after decoration.
DISPLAY = [(-3,2),(-2,3),(-3,5),(-3,7)]
GOODS = {
    "tea": ("smoker", "water_cauldron", "potted_fern", "offering_set"),
    "wine": ("barrel", "brewing_stand", "water_cauldron", "offering_set"),
    "cloth": ("loom", "clothes_basket", "white_carpet", "brown_carpet"),
    "books": ("bookshelf", "lectern", "chiseled_bookshelf", "bookshelf"),
    "shoes": ("cauldron", "clothes_basket", "shoe_rack", "loom"),
    "boat": ("crate_stack", "barrel", "composter", "smoker"),
    "clay": ("furnace", "terracotta", "flower_pot", "bricks"),
    "dye": ("water_cauldron", "loom", "clothes_basket", "light_blue_carpet"),
    "home": ("tansu", "low_table", "floor_cushion", "potted_bamboo"),
    "red": ("smoker", "tansu", "low_table", "red_carpet"),
    "hall": ("bookshelf", "lectern", "crate_stack", "tansu"),
}
# Origins on the street threshold. Left/right side streets keep their own approach to the water.
LOTS = [
    (66,115,1,"wine",2), (78,115,3,"books",1), (66,103,1,"tea",1), (78,103,3,"cloth",2),
    (43,113,2,"boat",2), (102,112,2,"tea",1), (23,113,2,"home",2), (121,114,2,"home",1),
    (47,83,2,"red",1), (33,80,2,"home",2), (104,83,2,"home",1), (119,79,2,"home",2),
    (41,62,2,"dye",2), (106,62,2,"hall",2), (38,26,2,"home",1), (108,29,2,"clay",1),
    (57,28,2,"shoes",2), (88,26,2,"home",1),
    (57,65,1,"home",1), (90,65,3,"home",2),
]
# At the central reading positions leave clearance for the five fixed story desks.
DESKS = [(106,56),(102,107),(38,20),(108,23),(43,108)]
WALLS = ("inn_wall","town_plaster_white","town_plaster_grey")


class Shop:
    def __init__(self, x, z, turn, use, floors):
        self.x, self.z, self.turn, self.use, self.floors = x,z,turn,use,floors

    def signed(self):
        return self.use not in ("red","home","hall") and self.x!=102

    def pos(self, u,v):
        dx,dz = ((u,v),(-v,u),(-u,-v),(v,-u))[self.turn]
        return self.x+dx,self.z+dz

    def put(self,u,h,v,name,face=None,**kw):
        if face is not None:
            kw["facing"] = DIR[(face+self.turn)%4]
        if self.turn%2 and kw.get("axis") in ("x","z"):
            kw["axis"] = "x" if kw["axis"] == "z" else "z"
        x,z = self.pos(u,v)
        self.set(x,16+h,z,name,**kw)

    def build(self,setb,variant):
        self.set = setb
        p = self.put
        wall = WALLS[variant%3]
        height = self.floors*5
        for u in range(-4,5):
            for v in range(11):
                edge = abs(u)==4 or v in (0,10)
                p(u,0,v,"valley_stone" if edge and u else "pier_timber_planks")
                for floor in range(self.floors):
                    y = floor*5
                    p(u,y+5,v,"pier_timber_planks")
                    if not edge:
                        continue
                    side = abs(u)==4
                    face = (1 if u>0 else 3) if side else (2 if v else 0)
                    post = v in (0,10) and (side or abs(u)==2) or side and v==5
                    for h in range(1,5):
                        block = "town_wood_siding" if h==1 else wall
                        if v in (7,8) and h in (2,3) and side and not floor:
                            block = wall+"_worn"
                        if post:
                            p(u,y+h,v,"heavy_timber",axis="y")
                        elif h in (2,3) and ((side and v in (2,3,6)) or (not side and abs(u) in (1,3))):
                            if h==2 and (side or not floor):
                                p(u,y+h,v,"lattice_panel",face,condition="whole")
                            else:
                                p(u,y+h,v,"shoji_screen",face)
                        else:
                            p(u,y+h,v,block)
                    p(u,y+5,v,"heavy_timber",axis="z" if side else "x")
        for v,face in ((0,0),(10,2)):
            for y,half in ((1,"lower"),(2,"upper")):
                p(0,y,v,"mangrove_door" if self.use=="red" else "sliding_door_wood",
                  face,half=half,hinge="left",open="false")
            p(0,3,v,"heavy_timber",axis="x")
        # Low tile courses and closed gables. The frame supports both the sign and the eave.
        for u in range(-5,6):
            for v in range(-1,12):
                k = min(v+1,11-v)
                h = height+min(2,k//2)
                if k<4 and k%2 == 0:
                    p(u,h,v,"roof_tile_grey_stairs",2 if v<5 else 0)
                else:
                    p(u,h,v,"roof_tile_grey")
                if abs(u)<=4 and k>=2:
                    for dy in range(height+1,h):
                        p(u,dy,v,wall if abs(u)==4 else "town_wood_siding")
                if self.floors>1 and v==5:
                    p(u,h+1,v,"roof_tile_grey_slab")
        for u in range(-4,5):
            p(u,5,-1,"roof_tile_grey")
            p(u,5,-2,"roof_tile_grey_stairs",2)
            p(u,4,-1,"heavy_timber",axis="x")
            if self.floors>1 and -3<=u<=3:
                p(u,6,-1,"timber_rail",0,make="wood")
        for u in (-4,4):
            for h in range(1,5):
                p(u,h,-1,"timber_post",axis="y")
        for v in (2,7):
            p(-1,4,v,"lantern",hanging="true")
        if not self.signed():
            p(-2,3,-1,"lantern",hanging="true")
        else:
            p(-3,4,-2,"heavy_timber",axis="z")
            p(-3,3,-2,"apoc_mystery:board_"+self.use,axis="z")
        p(2,3,-1,"lantern",hanging="true")
        if variant%2:
            p(-3,1,-1,"crate_stack")
            p(3,1,-1,"shrub",0)
        else:
            p(3,1,-1,"barrel")
            p(3,2,-1,"potted_bamboo")
        # Goods face a lane from the front to the rear door. Tall shelves sit against the upper wall.
        for j,name in enumerate(GOODS[self.use]):
            u,v = DISPLAY[j]
            if name in ("potted_bamboo","flower_pot","potted_fern","brewing_stand","offering_set"):
                p(u,1,v,"town_wood_slab",type="top")
                if name=="offering_set":
                    p(u,2,v,name,1,kind="cup")
                else:
                    p(u,2,v,name)
            elif name=="water_cauldron":
                p(u,1,v,name,level="3")
            elif name in ("shoe_rack","loom","smoker","furnace","low_table","floor_cushion","tansu","clothes_basket","lectern","chiseled_bookshelf"):
                p(u,1,v,name,1)
            else:
                p(u,1,v,name)
        for v in (1,4,8):
            p(-3,3,v,"town_wood_slab",type="top")
            p(-3,4,v,("flower_pot","potted_fern","potted_bamboo")[v%3])
        for u,v in [(-2,2),(-2,4),(2,8),(3,8),(2,9),(-3,8),(-2,8)]:
            p(u,1,v,"town_wood_slab",type="top")
        p(-2,2,4,"flower_pot")
        p(2,2,8,"lantern")
        p(1,1,3,"floor_cushion",0)
        if self.floors==1:
            for v in (1,3,5,6):
                p(3,1,v,"tansu" if v%2 else "low_table",3)
            p(2,1,4,"floor_cushion",2)
        else:
            for i in range(5):
                for j in range(1,4):
                    p(3,1+i+j,3+i,"air")
                p(3,1+i,3+i,"town_wood_stairs",2)
            for v in range(5,8):
                p(2,6,v,"timber_rail",3,make="wood")
            p(1,9,6,"lantern",hanging="true")
            mode = variant%4
            for u,v in [(-3,1),(-2,1),(-3,6),(-3,8),(1,9)]:
                if mode==1:
                    p(u,6,v,"crate_stack" if v%2 else "barrel")
                elif mode==2:
                    p(u,6,v,"bookshelf")
                else:
                    p(u,6,v,"tansu" if v%2 else "clothes_basket",1)
            for u in (-2,-1):
                p(u,6,4,"low_table",2)
            for v in (3,5):
                p(-1,6,v,"floor_cushion",2 if v==3 else 0)
            p(1,6,1,"potted_bamboo")
            p(-3,8,5,"town_wood_slab",type="top")
            p(-3,9,5,"flower_pot")
        # Back corners differ even where the fronts face each other.
        for u in [-4,-3,3,4]:
            p(u,1,11,("garden_hedge","dry_stone_wall","moss_ground","crate_stack")[(variant+u//3)%4])
        p(-3,2,11,"potted_fern" if variant%2 else "shrub", **({} if variant%2 else {"facing":"north"}))


def audit(pieces):
    """Check final cells after all street props, furniture and story markers have landed."""
    for fallback in (False,True):
        def at(x,y,z):
            if not (0 <= x < 144 and 0 <= z < 144):
                return "air"
            cells = pieces[x//48,z//48].cells
            name,props,_ = cells.get((x%48,y,z%48), ("minecraft:air",{},None))
            if fallback:
                name,_ = basic(name,props)
            return name.split(":")[1]

        clear = {"air","light","structure_block","spruce_door","mangrove_door","sliding_door_wood","red_carpet"}

        def open_at(x,z,y=17):
            return all(at(x,yy,z) in clear for yy in (y,y+1))

        def neighbours(x,z):
            return [(x+1,z),(x-1,z),(x,z+1),(x,z-1)]

        reached = {(72,124)}
        queue = deque(reached)
        while queue:
            for point in neighbours(*queue.popleft()):
                x,z = point
                if point not in reached and at(x,16,z) not in ("air","water") and open_at(x,z):
                    reached.add(point)
                    queue.append(point)
        for x,z in DESKS:
            assert at(x,18,z)=="lectern" and reached.intersection(neighbours(x,z)), ("desk",x,z)
        signs = set()
        for lot in LOTS:
            shop = Shop(*lot)
            for v in (-2,-1,0,1,2,9,10,11):
                x,z = shop.pos(0,v)
                assert (x,z) in reached, (lot,v,x,z,at(x,17,z),at(x,18,z))
            if shop.floors>1:
                assert shop.pos(3,2) in reached, ("stair entry",lot)
                for i in range(5):
                    x,z = shop.pos(3,3+i)
                    assert at(x,17+i,z).endswith("_stairs") and open_at(x,z,18+i), ("stair",lot,i)
                for u in range(4):
                    x,z = shop.pos(u,8)
                    assert open_at(x,z,22) and at(x,21,z).endswith("_planks"), ("landing",lot,u)
            if not shop.signed():
                continue
            x,z = shop.pos(-3,-2)
            assert at(x,19,z)=="board_"+shop.use and at(x,20,z).endswith(("timber","log")), ("board",lot)
            assert shop.use not in signs
            signs.add(shop.use)
            for (u,v),good in zip(DISPLAY,GOODS[shop.use],strict=True):
                x,z = shop.pos(u,v)
                expected = BASE.get(good,good) if fallback else good
                assert expected in (at(x,17,z),at(x,18,z)), ("goods",lot,good)
        assert signs==set(GOODS)-{"red","hall","home"}
        for point in ((38,29),(72,71),(72,51),(72,25),(37,49)):
            assert point in reached, ("story",point)
