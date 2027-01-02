"""Build Yongan. Run from the checkout with Python 3.14 and -B. Each piece has one parent."""
from pathlib import Path
import json
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "apoc-instance/tools"))
import gametest_buildings as nbt
from riverside import DESKS, LOTS, Shop, audit, basic, material

OUT = ROOT / "apoc-mystery/src/main/resources/data/apoc_mystery"
nbt.OUT = OUT / "structure/yongan"
rng = random.Random(18746)
pieces = {(i, j): nbt.Piece(48, 44, 48) for i in range(3) for j in range(3)}


def setb(x, y, z, name, **props):
    p = pieces[x // 48, z // 48]
    if name == "air":
        p.cells.pop((x % 48, y, z % 48), None)
    else:
        p.set(x % 48, y, z % 48, material(name, props), props)


def fill(x0, y0, z0, x1, y1, z1, name, **props):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in range(y0, y1 + 1):
                setb(x, y, z, name, **props)


def mark(x, y, z, text):
    pieces[x // 48, z // 48].mark(x % 48, y, z % 48, text)


def lamp(x, y, z, cold=False):
    setb(x, y, z, "soul_lantern" if cold else "lantern", hanging="true")


def light(x, y, z, level=6):
    setb(x, y, z, "light", level=str(level))


def river(x, z, X, Z):
    fill(x, 12, z, X, 12, Z, "gravel")
    fill(x, 13, z, X, 15, Z, "water")
    fill(x, 16, z, X, 16, Z, "air")


def bridge(x, z, width, length):
    for side in [-width, width]:
        fill(x + side, 17, z - length, x + side, 17, z + length, "polished_andesite_slab")
        for step in (-length, 0, length):
            fill(x + side, 13, z + step, x + side, 18, z + step, "stone_bricks")
            setb(x + side, 19, z + step, "lantern")
    fill(x - width, 16, z - length, x + width, 16, z + length, "polished_andesite")


def house(x, z, w, depth, kind="home", tall=6):
    # Shopfronts, cross beams and a windowed rear entrance under a continuous tiled roof.
    a, b, y = x - w, x + w, 17 + tall
    fill(a, 16, z - depth, b, 16, z + depth, "pier_timber_planks")
    for s in [-1, 1]:
        X, Z = x + s*w, z + s*depth
        fill(X, 17, z-depth, X, y-1, z+depth, "inn_wall")
        fill(a, 17, Z, b, y-1, Z, "town_plaster_white")
        for k in range(-depth+2, depth, 3):
            fill(X, 18, z+k, X, 19, z+k, "spruce_trapdoor", half="top", open="true",
                 facing="west" if s < 0 else "east")
        for u in (a, b, x-2, x+2):
            fill(u, 17, Z, u, y, Z, "heavy_timber")
            setb(u, 17, Z, "andesite")
        fill(x-1, 17, Z, x+1, 20, Z, "air")
        for u in (a+1, b-3):
            fill(u, 18, Z, u+2, 19, Z, "lattice_panel",facing="north" if s<0 else "south",condition="whole")
            fill(u, 20, Z, u+2, 20, Z, "dark_oak_slab")
        fill(a, y-1, Z, b, y-1, Z, "dark_oak_log", axis="x")
        fill(X, y-1, z-depth, X, y-1, z+depth, "dark_oak_log", axis="z")
        # Low eaves, raised tips, a separate cap on the ridge.
        for t in range(depth+3):
            rz, h = z + s*t, y+(depth+2-t)//2
            fill(a-2, h, rz, b+2, h, rz, "roof_tile_grey")
            if (depth+2-t)%2:
                fill(a-2, h+1, rz, b+2, h+1, rz, "roof_tile_grey_slab")
            for u in (a-2, b+2):
                setb(u, h+1, rz, "roof_tile_grey_slab" if t < depth+1 else "polished_blackstone_bricks")
            if t<=depth:
                fill(X, y, rz, X, h-1, rz, "inn_wall")
        u=x+s*(w-1)
        fill(u, 17, z-depth+1, u, 17, z-depth+3, "barrel" if s==1 else "bookshelf")
        setb(u,18,z-depth+2,"flower_pot")
        fill(u,17,z+1,u,17,z+2,"spruce_slab")
        lamp(x+s*2,y-1,z+depth+1)
        fill(x+s*2,y,z+depth+1,x+s*2,y,z+depth+1,"dark_oak_planks")
        fill(x+s*3,17,z+depth+2,x+s*3,y-1,z+depth+2,"stripped_mangrove_log" if kind in ("stage","temple") else "spruce_log")
    top=y+(depth+2)//2
    fill(a-2,top+1,z,b+2,top+1,z,"polished_blackstone_bricks")
    for u in [a-2,b+2]:
        setb(u,top+2,z,"polished_blackstone_brick_wall")
    fill(a+1,y-1,z,b-1,y-1,z,"dark_oak_log",axis="x")
    lamp(x,y-2,z)
    if kind in ("stage", "temple"):
        fill(a+1,17,z+depth,b-1,20,z+depth,"air")
        for u in [a+1,a+2,b-2,b-1]:
            fill(u,17,z+depth,u,y-2,z+depth,"mangrove_planks")
        fill(a+1,16,z+depth,b-1,16,z+depth+3,"mangrove_planks")
        fill(a+3,17,z+1,b-3,17,z+depth+2,"red_carpet")
        for u in (x-5,x+5):
            fill(u,17,z+depth+1,u,y-1,z+depth+1,"stripped_mangrove_log")
            setb(u,18,z+depth+1,"stripped_spruce_log")


def town():
    for x in range(144):
        for z in range(144):
            edge=min(x,143-x,z,143-z)
            if not edge:
                fill(x,0,z,x,43,z,"bedrock")
                continue
            setb(x,0,z,"bedrock")
            # A deep layer below the streets keeps the culvert dark even under the canal.
            fill(x,1,z,x,14,z,"deepslate")
            setb(x,15,z,"stone")
            if edge<=11:
                top=17+(11-edge)*2+rng.randrange(4)
                fill(x,16,z,x,top,z,"stone")
                setb(x,top,z,"moss_block")
                if rng.random()<.13:
                    fill(x,top+1,z,x,top+3,z,"spruce_leaves",persistent="true")
            else:
                setb(x,16,z,"moss_ground" if edge<19 or (abs(x-72)>15 and (z//7+x//9)%4==0) else "valley_stone")
    for z in (*range(30,35),*range(66,71),*range(83,88),*range(97,100),*range(120,126)):
        fill(14,16,z,129,16,z,"flagstone_path")
    for x in (37,72,108):
        fill(x-3,16,13,x+3,16,130,"flagstone_path")
    river(14,36,128,44)
    river(14,88,128,96)
    river(20,45,26,87)
    for x in (40,72,108):
        bridge(x,92,4 if x==72 else 2,5)
    for x in (37,90,118):bridge(x,40,2,5)
    for index, lot in enumerate(LOTS):
        Shop(*lot).build(setb,index)
    for x,z,w,d,kind in [(72,21,10,6,"temple"),(72,44,11,8,"stage")]:
        house(x,z,w,d,kind,7)
    # The rear walkway and the rotten hatch above the opening.
    fill(70,16,27,74,16,36,"pier_timber_planks")
    for x in (62,67,77,82):
        fill(x,13,36,x,16,36,"dark_oak_log")
        fill(x,13,44,x,16,44,"dark_oak_log")
    fill(71,16,39,73,16,41,"air")
    fill(63,17,43,69,19,43,"mangrove_planks")
    fill(75,17,43,81,19,43,"mangrove_planks")
    # The old stage has a second, lower proscenium: gilded rails, brocade and two lantern galleries.
    for x,z,w,d in [(72,44,11,8),(72,21,10,6)]:
        for s in (-1,1):
            u=x+s*(w-2)
            fill(u,17,z+d+2,u,23,z+d+2,"stripped_mangrove_log")
            for v in [17,21,23]:
                setb(u,v,z+d+2,"stripped_spruce_log")
            for j in range(4, w-2):
                fill(x+s*j,17,z+d+3,x+s*j,17,z+d+3,"mangrove_fence",east="true",west="true")
                fill(x+s*j,21,z+d+2,x+s*j,22,z+d+2,"mangrove_planks")
            for j in (4,7):
                fill(x+s*j,23,z+d+3,x+s*j,23,z+d+3,"dark_oak_planks")
                setb(x+s*j,22,z+d+3,"chain")
                setb(x+s*j,21,z+d+3,"lantern",hanging="true")

            for v in (z-3,z+2):
                fill(x+s*4,17,v,x+s*4,19,v,"dark_oak_fence")
                setb(x+s*4,20,v,"lantern")
        fill(x-w,23,z+d+2,x+w,23,z+d+2,"dark_oak_log",axis="x")
        fill(x-2,22,z+d+2,x+2,22,z+d+2,"chiseled_polished_blackstone")
        light(x,19,z+d+1,15)
        light(x,19,z,14)
    # Two bars outside a hollow idol. Leave the side aisles open.
    fill(70,17,16,74,21,16,"terracotta")
    for y in (18,20):
        fill(69,y,15,75,y,15,"dark_oak_log",axis="x")
    for x,z in ((72,118),(38,28),(72,80),(72,103)):
        light(x,20,z,14)
    for s in (-1,1):
        for z in (58,66,83):
            u=72+s*9
            fill(u,17,z,u,20,z,"dark_oak_fence")
            setb(u,21,z,"dark_oak_slab",type="top")
            setb(u,20,z+1,"lantern",hanging="true")
            setb(u,21,z+1,"dark_oak_slab")
    for s in (-1,1):
        for i in range(6):
            x=72+s*(4+i*3)
            fill(x-1,17,77,x+1,20,77,"dark_oak_planks")
            fill(x-1,20,76,x+1,20,78,"roof_tile_grey")
            setb(x,18,76,"skeleton_skull")
            setb(x,17,76,"stripped_mangrove_log")
            setb(x,19,76,"redstone_torch")
        for z in [129]:
            fill(72+6*s,17,z,72+6*s,23,z,"heavy_timber")
            lamp(72+4*s,21,z)
            fill(65,22,z,79,22,z,"dark_oak_planks")
            fill(64,23,z-1,80,23,z+1,"roof_tile_grey_slab")
        for x in range(18,126,7):
            z=123+3*s
            if 60<=x<=84:continue
            fill(x,17,z,x,21,z,"oak_log")
            fill(x-2,21,z-2,x+2,23,z+2,"azalea_leaves",persistent="true")
            fill(x-1,24,z-1,x+1,24,z+1,"oak_leaves",persistent="true")
    # Mud figures, dye racks, tea cargo, shrine and a line tied below the bridge.
    for x in (103,106,109,112):
        fill(x,17,17,x,18,17,"terracotta")
        setb(x,19,17,"carved_pumpkin")
    fill(30,21,49,45,21,49,"heavy_timber",axis="x")
    for x in (30,34,39,45):
        fill(x,17,49,x,20,49,"spruce_fence")
        setb(x,17,50,"water_cauldron",level="3")
        fill(x,17,100,x+1,17,101,"barrel")
    for x,h,color in ((31,18,"cyan"),(32,18,"cyan"),(33,19,"light_blue"),
                      (35,17,"blue"),(40,18,"blue"),(41,19,"blue"),(43,17,"cyan"),(44,17,"cyan")):
        fill(x,h,49,x,20,49,color+"_wool")
    fill(65,17,19,79,17,19,"dark_oak_planks")
    for x in [66,69,75,78]:setb(x,18,19,"red_candle",lit="true",candles="3")
    for x,z in DESKS:
        fill(x-2,17,z,x+2,17,z,"spruce_slab",type="top")
        setb(x-2,18,z,"lantern")
        setb(x+2,18,z,"flower_pot")
        setb(x,18,z,"lectern",facing="south")
    fill(68,13,92,68,15,92,"orange_terracotta")
    for z in (85,81,75,69,63,57,51,46):
        setb(68,16,z,"orange_terracotta")
    for x,z in [(51,110),(92,116),(60,70),(87,67),(59,31),(83,31),(44,84),(98,84)]:
        fill(x,17,z,x,20,z,"dark_oak_fence")
        setb(x,21,z,"lantern")
    streets()
    guest_room()
    mark(72,17,124,"gate north")
    mark(72,17,71,"seats north")
    mark(38,17,32,"home north")
    mark(72,17,110,"market north")
    mark(58,22,115,"loft east")
    mark(72,17,48,"stage south")
    mark(70,17,38,"backstage south")
    mark(41,17,61,"dye north")
    mark(72,17,25,"temple north")


def guest_room():
    # The map adds this name in act three. The wall faces south, towards the bank.
    fill(117,16,51,125,16,61,"pier_timber_planks")
    for y in range(17,22):
        for z in (51,61):
            fill(117,y,z,125,y,z,"town_plaster_grey")
        for x in (117,125):
            fill(x,y,51,x,y,61,"town_plaster_grey")
            for z in (51,56,61):
                setb(x,y,z,"heavy_timber",axis="y")
    for distance in range(7):
        y=22+distance//2
        for z in {50+distance,62-distance}:
            fill(116,y,z,126,y,z,"roof_tile_grey")
            if y>22:
                fill(117,22,z,125,y-1,z,"town_wood_siding")
    for x in (119,123):
        fill(x,17,61,x,21,61,"heavy_timber",axis="y")
        fill(x,17,53,x,17,58,"town_wood_slab")
        for z in (54,56,58):
            setb(x,18,z,"skeleton_skull",rotation="0")
        setb(x,21,55,"soul_lantern",hanging="true")
    fill(121,17,61,121,18,61,"chiseled_stone_bricks")
    fill(120,17,52,122,17,52,"dark_oak_planks")
    setb(121,18,52,"red_candle",candles="3",lit="true")


def streets():
    # Four rows of different frontage depths. The beams land on posts rather than hanging in mid-air.
    for z in (101,117):
        for x in (68,76):
            fill(x,17,z,x,21,z,"timber_post",axis="y")
            setb(x,17,z,"valley_stone")
        fill(68,22,z,76,22,z,"heavy_timber",axis="x")
        for x in (69,75):
            setb(x,21,z,"chain")
            lamp(x,20,z)
    for x,z in [(68,108),(75,110),(68,118),(76,98),(67,80),(77,86),(65,55),(80,72)]:
        fill(x,17,z,x,17,z+1,"crate_stack")
        setb(x,18,z,"barrel")
        setb(x,17,z-1,"shrub",facing="north")
    for x in (60,84):
        fill(x,17,53,x,17,72,"dry_stone_wall")
        for z in (55,59,66,71):
            setb(x,18,z,"garden_hedge")
        for z in (56,62,63,64,69,70):
            setb(x,17,z,"air")
    # Eleven benches. Only flowers mark the missing twelfth bench.
    for x in (68,76):
        for z in range(56,72,3):
            if (x,z)!=(76,71):
                fill(x-2,17,z,x+2,17,z,"town_wood_slab")
    setb(78,17,71,"offering_set",kind="flowers",facing="north")
    # Down to the water on both banks. The northwest gallery remains open to the river.
    for x in (32,48,64,80,99,115):
        for z,step in ((87,1),(97,-1),(35,1),(45,-1)):
            for i in range(3):
                for xx in (x,x+1):
                    fill(xx,14,z+i*step,xx,16-i,z+i*step,"valley_stone")
                    setb(xx,16-i,z+i*step,"valley_stone_stairs",facing="north" if step==1 else "south")
                    for y in range(17-i,17):
                        setb(xx,y,z+i*step,"water" if y<=15 else "air")
    for x,z in [(19,49),(30,32),(17,82),(24,98),(31,117),(52,86),(93,84),
                (97,34),(113,32),(125,48),(122,86),(93,117),(51,118),(126,119)]:
        fill(x,17,z,x,22,z,"town_trunk",axis="y")
        for v,r in [(21,2),(22,3),(23,2),(24,1)]:
            for u in range(-r,r+1):
                for w in range(-r,r+1):
                    if u*u+w*w <= r*r+1 and not (u==w==0 and v<=22):
                        setb(x+u,v,z+w,"town_leaves")
    for z in (30,84,98,120):
        for x in (18,28,52,89,114,124):
            fill(x,17,z,x+2,17,z,"garden_hedge")
            setb(x+3,17,z,"shrub",facing="north")
    # Daylight through the paper screens, not electric lamps.
    for x,z in [(72,114),(72,106),(72,94),(72,56)]:
        light(x,20,z,12)


def underground():
    # No extraction marker on the surface. Red halls are dead ends; only the green-lit stream reaches the raft.
    fill(70,5,38,74,14,42,"water")
    for y in [6,10,13]:
        setb(69,y,40,"sea_lantern")
    fill(71,9,38,73,9,42,"spruce_planks")
    for x,z,X,Z in [(71,40,73,88),(71,61,119,63),(95,61,97,91),(95,89,125,91)]:
        fill(x,5,z,X,7,Z,"water")
        fill(x,4,z,X,4,Z,"tuff")
    for x,z in [(72,62),(96,62),(96,90)]:
        fill(x-3,5,z-3,x+3,7,z+3,"water")
        fill(x-3,8,z-3,x+3,11,z+3,"air")
        fill(x-3,5,z-3,x-3,7,z-2,"mossy_cobblestone")
        fill(x+2,5,z+2,x+3,7,z+3,"mossy_stone_bricks")
        fill(x-2,8,z-3,x+2,8,z-3,"spruce_slab")
        lamp(x-2,11,z-2,True)
    for x,z in [(72,47),(72,54),(77,62),(85,62),(91,62),(96,68),(96,75),(96,84),(102,90),(110,90),(118,90)]:
        setb(x,4,z,"orange_terracotta")
        setb(x+1,4,z,"sea_lantern")
        setb(x-1,4,z,"moss_block")
        for i in [-1,1]:
            setb(x+i,7,z+i,"mossy_cobblestone")
    for x,z in [(72,85),(116,62)]:
        fill(x-3,5,z-3,x+3,7,z+3,"water")
        fill(x-3,8,z-3,x+3,12,z+3,"air")
        fill(x-3,13,z-3,x+3,13,z+3,"deepslate_tiles")
        fill(x-3,8,z+1,x+3,8,z+3,"mangrove_planks")
        fill(x-2,9,z+2,x+2,11,z+2,"red_wool")
        for dx in (-2,2):
            lamp(x+dx,12,z)
            setb(x+dx,9,z+1,"skeleton_skull")
    for x,z in [(72,71),(72,78),(105,62),(111,62)]:
        setb(x,4,z,"red_terracotta")
        setb(x,8,z,"shroomlight")
    # Vaulted chamber, last air bell, broken raft and a basket from outside the village.
    fill(120,5,86,131,7,100,"water")
    fill(120,8,86,131,12,100,"air")
    fill(120,13,86,131,13,100,"deepslate_tiles")
    for z in (87,92,97):
        fill(120,12,z,131,12,z,"dark_oak_log",axis="x")
        for x in (121,130):
            fill(x,5,z,x,11,z,"dark_oak_log")
            lamp(x+(-1 if x==130 else 1),11,z,True)
    fill(123,8,86,127,11,86,"mossy_stone_bricks")
    fill(124,8,86,126,10,86,"iron_bars",east="true",west="true")
    fill(124,8,85,126,10,85,"sea_lantern")
    fill(121,8,94,129,8,99,"bamboo_planks")
    for x in [121,129]:
        fill(x,8,94,x,8,99,"stripped_spruce_log",axis="z")
        setb(x,9,99,"lantern")
    setb(122,9,98,"composter",level="3")
    for z in [88,91,95,98]:light(125,12,z,12)
    mark(125,9,97,"raft north")
    mark(72,8,61,"breath east")


def write():
    folder=OUT / "worldgen/template_pool/yongan"
    folder.mkdir(parents=True,exist_ok=True)
    # Join the central column first, then its two wings per row. Each pool points to exactly one tile.
    for i,j in pieces:
        if (i,j)==(1,1):continue
        a,b=(1,j) if i!=1 else (1,1)
        di,dj=i-a,j-b
        out,back={(1,0):("east","west"),(-1,0):("west","east"),(0,1):("south","north"),(0,-1):("north","south")}[di,dj]
        x,z=24+23*di+min(di,0),24+23*dj+min(dj,0)
        pieces[a,b].jigsaw(x,2,z,out,f"apoc_mystery:yongan/p{i}{j}","minecraft:deepslate")
        pieces[i,j].jigsaw(x-47*di,2,z-47*dj,back,"minecraft:empty","minecraft:deepslate")
        joint = nbt.nbt_string(f"apoc_mystery:join_{i}{j}")
        pieces[a,b].cells[x,2,z][2]["target"] = joint
        pieces[i,j].cells[x-47*di,2,z-47*dj][2]["name"] = joint
    for (i,j),p in pieces.items():
        tile=f"p{i}{j}"
        nbt.OUT = OUT.parents[1] / "packs/riverfront/data/apoc_mystery/structure/yongan"
        p.write(tile)
        nbt.OUT = OUT / "structure/yongan"
        plain = nbt.Piece(*p.size)
        plain.cells = {pos: (*basic(name, props), extra) for pos,(name,props,extra) in p.cells.items()}
        plain.write(tile)
        element={"element_type":"minecraft:single_pool_element","location":"apoc_mystery:yongan/"+tile,
                 "projection":"rigid","processors":"minecraft:empty"}
        data={"fallback":"minecraft:empty","elements":[{"weight":1,"element":element}]}
        (folder / (tile+".json")).write_text(json.dumps(data,indent=2)+"\n",encoding="utf8")
    nbt.OUT=OUT/"structure/gametest"
    test=nbt.Piece(8,6,8)
    test.fill((0,0,0),(7,0,7),"stone")
    test.write("room")


if __name__=="__main__":
    town()
    underground()
    audit(pieces)
    write()
