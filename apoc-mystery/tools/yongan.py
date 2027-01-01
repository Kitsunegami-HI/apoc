"""Build Yongan. Run from the checkout with Python 3.14 and -B. Each piece has one parent."""
from pathlib import Path
import json
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "apoc-instance/tools"))
import gametest_buildings as nbt

OUT = ROOT / "apoc-mystery/src/main/resources/data/apoc_mystery"
nbt.OUT = OUT / "structure/yongan"
rng = random.Random(18746)
pieces = {(i, j): nbt.Piece(48, 44, 48) for i in range(3) for j in range(3)}


def setb(x, y, z, name, **props):
    p = pieces[x // 48, z // 48]
    if name == "air":
        p.cells.pop((x % 48, y, z % 48), None)
    else:
        p.set(x % 48, y, z % 48, name, props)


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
    fill(a, 16, z - depth, b, 16, z + depth, "spruce_planks")
    for s in [-1, 1]:
        X, Z = x + s*w, z + s*depth
        fill(X, 17, z-depth, X, y-1, z+depth, "white_terracotta")
        fill(a, 17, Z, b, y-1, Z, "calcite")
        for k in range(-depth+2, depth, 3):
            fill(X, 18, z+k, X, 19, z+k, "spruce_trapdoor", half="top", open="true",
                 facing="west" if s < 0 else "east")
        for u in (a, b, x-2, x+2):
            fill(u, 17, Z, u, y, Z, "stripped_dark_oak_log")
            setb(u, 17, Z, "andesite")
        fill(x-1, 17, Z, x+1, 20, Z, "air")
        for u in (a+1, b-3):
            fill(u, 18, Z, u+2, 19, Z, "orange_stained_glass")
            fill(u, 20, Z, u+2, 20, Z, "dark_oak_slab")
        fill(a, y-1, Z, b, y-1, Z, "dark_oak_log", axis="x")
        fill(X, y-1, z-depth, X, y-1, z+depth, "dark_oak_log", axis="z")
        # Low eaves, raised tips, a separate cap on the ridge.
        for t in range(depth+3):
            rz, h = z + s*t, y+(depth+2-t)//2
            fill(a-2, h, rz, b+2, h, rz, "deepslate_tiles")
            if (depth+2-t)%2:
                fill(a-2, h+1, rz, b+2, h+1, rz, "deepslate_tile_slab")
            for u in (a-2, b+2):
                setb(u, h+1, rz, "polished_blackstone_brick_slab" if t < depth+1 else "polished_blackstone_bricks")
            if t<=depth:
                fill(X, y, rz, X, h-1, rz, "white_terracotta")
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
            fill(u,17,z+depth,u,y-2,z+depth,"red_wool")
        fill(a+1,16,z+depth,b-1,16,z+depth+3,"mangrove_planks")
        fill(a+3,17,z+1,b-3,17,z+depth+2,"red_carpet")
        for u in (x-5,x+5):
            fill(u,17,z+depth+1,u,y-1,z+depth+1,"stripped_mangrove_log")
            setb(u,18,z+depth+1,"yellow_terracotta")
    elif kind=="red":
        fill(x-1,17,z+depth,x+1,20,z+depth,"red_terracotta")
        for k,half in enumerate(("lower","upper")):
            setb(x,17+k,z+depth,"mangrove_door",half=half,facing="north")
    else:
        fill(a+1,17,z+depth-1,a+3,17,z+depth-1,"spruce_planks")
        setb(a+2,18,z+depth-1,"lantern")
        fill(x+2,17,z,b-2,17,z,"dark_oak_slab",type="top")
        setb(x+2,18,z,"flower_pot")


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
                setb(x,16,z,rng.choice(["stone_bricks","stone_bricks","andesite","stone","mossy_stone_bricks"]))
    for x in range(18,126,6):
        for z in (29,59,83,104,116):
            if 66<=x<=78:continue
            setb(x,16,z,"polished_andesite")
    river(14,36,128,44)
    river(14,88,128,96)
    river(20,45,26,87)
    for x in (40,72,108):
        bridge(x,92,4 if x==72 else 2,5)
    for x in (37,90,118):bridge(x,40,2,5)
    for x,z,w,h,k in [
        (72,21,10,6,"temple"),(38,21,7,5,"home"),(108,21,9,5,"kiln"),
        (72,44,11,8,"stage"),(41,57,8,5,"dye"),(106,57,9,6,"hall"),
        (50,75,7,4,"red"),(104,76,7,4,"home"),(30,76,6,4,"home"),
        (119,76,5,4,"home"),(43,108,8,5,"pier"),(102,108,9,5,"tea"),
        (23,109,6,5,"home"),(122,110,6,5,"home"),(57,24,5,4,"home"),
        (58,108,5,4,"home")]:
        house(x,z,w,h,k,7 if k in ("temple","stage","hall") else 5)
    # The rear walkway and the rotten hatch above the opening.
    fill(70,16,27,74,16,36,"spruce_planks")
    for x in (62,67,77,82):
        fill(x,13,36,x,16,36,"dark_oak_log")
        fill(x,13,44,x,16,44,"dark_oak_log")
    fill(71,16,39,73,16,41,"air")
    fill(63,17,43,69,19,43,"red_wool")
    fill(75,17,43,81,19,43,"red_wool")
    # The old stage has a second, lower proscenium: gilded rails, brocade and two lantern galleries.
    for x,z,w,d in [(72,44,11,8),(72,21,10,6)]:
        for s in (-1,1):
            u=x+s*(w-2)
            fill(u,17,z+d+2,u,23,z+d+2,"stripped_mangrove_log")
            for v in [17,21,23]:
                setb(u,v,z+d+2,"yellow_terracotta")
            for j in range(4, w-2):
                fill(x+s*j,17,z+d+3,x+s*j,17,z+d+3,"mangrove_fence",east="true",west="true")
                fill(x+s*j,21,z+d+2,x+s*j,22,z+d+2,"red_wool")
            for j in (4,7):
                fill(x+s*j,23,z+d+3,x+s*j,23,z+d+3,"dark_oak_planks")
                setb(x+s*j,22,z+d+3,"chain")
                setb(x+s*j,21,z+d+3,"ochre_froglight")
                setb(x+s*j,20,z+d+3,"mangrove_trapdoor",half="top")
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
        for z in (58,66,74,83,102,111):
            u=72+s*9
            fill(u,17,z,u,20,z,"dark_oak_fence")
            setb(u,21,z,"dark_oak_slab",type="top")
            setb(u,20,z+1,"lantern",hanging="true")
            setb(u,21,z+1,"dark_oak_slab")
    for x in (68,76):
        for z in range(58,70,3):
            fill(x-2,17,z,x+2,17,z,"spruce_slab")
    for s in (-1,1):
        for i in range(6):
            x=72+s*(4+i*3)
            fill(x-1,17,77,x+1,20,77,"dark_oak_planks")
            fill(x-1,20,76,x+1,20,78,"deepslate_tiles")
            setb(x,18,76,"skeleton_skull")
            setb(x,17,76,"stripped_mangrove_log")
            setb(x,19,76,"redstone_torch")
        for z in [121,129]:
            fill(72+6*s,17,z,72+6*s,23,z,"stripped_dark_oak_log")
            lamp(72+4*s,21,z)
            fill(65,22,z,79,22,z,"dark_oak_planks")
            fill(64,23,z-1,80,23,z+1,"deepslate_tile_slab")
        for x in range(18,126,7):
            z=123+3*s
            if 60<=x<=84:continue
            fill(x,17,z,x,21,z,"oak_log")
            fill(x-2,21,z-2,x+2,23,z+2,"azalea_leaves",persistent="true")
            fill(x-1,24,z-1,x+1,24,z+1,"oak_leaves",persistent="true")
    # Mud figures, dye racks, tea cargo, shrine and a line tied below the bridge.
    for x in (103,106,109,112):
        fill(x,17,19,x,18,19,"terracotta")
        setb(x,19,19,"carved_pumpkin")
    for x in (30,34,38,42):
        fill(x,17,49,x,21,49,"spruce_fence")
        fill(x+1,18,49,x+3,21,49,"cyan_wool" if x%4 else "blue_wool")
        setb(x,17,50,"water_cauldron",level="3")
        fill(x,17,100,x+1,17,101,"barrel")
    fill(65,17,19,79,17,19,"dark_oak_planks")
    for x in [66,69,75,78]:setb(x,18,19,"red_candle",lit="true",candles="3")
    for x,z in [(106,56),(102,107),(38,20),(108,23),(43,108)]:
        fill(x-2,17,z,x+2,17,z,"spruce_slab",type="top")
        setb(x-2,18,z,"lantern")
        setb(x+2,18,z,"flower_pot")
        setb(x,18,z,"lectern",facing="south")
    fill(68,13,92,68,15,92,"orange_terracotta")
    for z in (85,81,75,69,63,57,51,46):
        setb(68,16,z,"orange_terracotta")
    for x,z in [(52,110),(92,116),(57,69),(91,67),(59,31),(83,31),(44,84),(98,84)]:
        fill(x,17,z,x,20,z,"dark_oak_fence")
        setb(x,21,z,"lantern")
    mark(72,17,124,"gate north")
    mark(72,17,71,"seats north")
    mark(38,17,29,"home south")
    mark(72,17,51,"stage south")
    mark(70,17,38,"backstage south")
    mark(41,17,61,"dye north")
    mark(72,17,25,"temple north")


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
        p.write(tile)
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
    write()
