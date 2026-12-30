"""The piano room as one job for tools/preview and for -PfacilityScenes=job: x east, z south; the windows west, the door north."""
import json,random,sys
S='C:/Users/saber/AppData/Local/Temp/claude/s/255003727145/scratchpad/manor/'
A='apoc_facility:'; O='starbloom_orchestra:'
g={}
def put(x,y,z,s): g[x,y,z]=s if ':' in s.split('[')[0] else A+s
def st(name,**p): return name+('['+','.join(f'{k}={v}' for k,v in p.items())+']' if p else '')
R={'north':(1,0),'east':(0,1),'south':(-1,0),'west':(0,-1)}; B={'north':(0,1),'east':(-1,0),'south':(0,-1),'west':(1,0)}
def big(name,x,y,z,f,W,H,D=1,skip=(),**p):
    for d in range(D):
        for h in range(H):
            for w in range(W):
                n=w+W*(h+H*d)
                if n in skip: continue
                put(x+R[f][0]*w+B[f][0]*d,y+h,z+R[f][1]*w+B[f][1]*d,st(name,facing=f,part=n,**p))
rnd=random.Random(7)
X,Z,H=11,9,6                                                             # the room: 0..10 by 0..8, 1..6 high
# ground, shell
for x in range(-3,X+3):
    for z in range(-7,Z+3): put(x,-1,z,'town_turf'); put(x,0,z,'town_turf')
for x in range(-1,X+1):
    for z in range(-1,Z+1): put(x,0,z,'manor_floor')
for x in range(-2,X+2):
    for z in range(-2,Z+2):
        edge=x in(-2,X+1) or z in(-2,Z+1)
        if edge and not (x==-2 and 1<=z<=7 and 0):
            for y in range(1,H+3): put(x,y,z,'dry_stone_wall' if False else 'town_plaster_grey')
def paper(x,y,z,f): put(x,y,z,st('manor_wainscot',facing=f) if y==1 else 'manor_wallpaper')
for y in range(1,H+1):
    for x in range(-1,X+1): paper(x,y,-1,'south'); paper(x,y,Z,'north')
    for z in range(0,Z): paper(-1,y,z,'east'); paper(X,y,z,'west')
# bare places: broad on the north wall, one by the corner, one low by the door
bare=[(4,6),(5,6),(3,5),(4,5),(5,5),(6,5),(3,4),(4,4),(5,4),(4,3),(4,6),(9,6),(10,6),(10,5),(7,2),(0,6),(0,5)]
for x,y in bare: put(x,y,-1,'manor_wallpaper_worn')
for z,y in [(4,6),(4,5),(4,4),(8,6),(8,5)]: put(-1,y,z,'manor_wallpaper_worn')
for z,y in [(2,6),(3,6),(2,5),(6,3),(6,2),(5,3)]: put(X,y,z,'manor_wallpaper_worn')
# two windows; the hole through the outer wall
for z0,c in ((1,'broken'),(5,'broken')):
    big('manor_window',-1,2,z0,'east',3,4,condition=c)
    for z in range(z0,z0+3):
        for y in range(2,6): g.pop((-2,y,z),None)
for x0 in (1,6):                                                          # two more south, behind whoever stands at the door
    big('manor_window',x0,2,Z,'north',3,4,condition='broken')
    for x in range(x0,x0+3):
        for y in range(2,6): g.pop((x,y,Z+1),None)
for x in range(1,X-1): put(x,H,Z-1,'manor_cornice[facing=north,variant=0]')
big('manor_curtain',1,2,Z-1,'north',2,4,variant=0)
# the door, a dark passage behind it
big('manor_doorway',9,1,-1,'south',2,4)
for x in (8,9):
    for y in range(1,5): g.pop((x,y,-2),None)
for x in range(6,12):
    for z in range(-6,-1):
        for y in (0,5): put(x,y,z,'manor_floor' if y==0 else 'manor_ceiling')
        if x in(6,11) or z==-6:
            for y in range(1,5): put(x,y,z,'manor_wallpaper' if y>1 else 'town_plaster_grey')
# ceiling with its hole; rafters, roof boards, gaps
hole={(x,z) for x in range(3,9) for z in range(1,6)}-{(3,1),(8,1),(3,5),(8,5),(3,4)}|{(9,3),(5,0),(5,6),(2,2)}
for x in range(-1,X+1):
    for z in range(-1,Z+1):
        put(x,H+1,z,'manor_ceiling_broken[facing=north]' if (x,z) in hole else 'manor_ceiling')
for x in range(-1,X+1):
    if x%2==1:
        for z in range(-1,Z+1): put(x,H+2,z,'timber_post[axis=z]')
gone={(4,2),(5,2),(5,3),(6,3),(6,2),(4,3),(8,2),(4,1),(5,1),(3,2),(3,3),(6,1),(5,4),(7,2),(7,3)}
for x in range(-2,X+2):
    for z in range(-2,Z+2):
        if not(3<=x<=9 and 0<=z<=6) or (x,z) in((3,0),(9,6),(3,6),(9,0),(3,1),(8,6)): put(x,H+3,z,'barn_boards_gaps' if (x+z*3)%4==0 else 'town_wood_siding')
# cornice
for x in range(1,X):
    if x not in(4,5): put(x,H,0,'manor_cornice[facing=south,variant=0]')
for z in range(1,Z): put(0,H,z,'manor_cornice[facing=east,variant=0]')
put(0,H,0,'manor_cornice[facing=south,variant=1]')
for z in range(0,Z): put(X-1,H,z,'manor_cornice[facing=west,variant=0]')
# curtains
big('manor_curtain',0,2,1,'east',2,4,variant=1)
big('manor_curtain',0,2,6,'east',2,4,variant=2)
# the piano: its keys to the south
f='south'; px,pz=5,3
SIDE={'north':(1,0),'east':(0,1),'south':(-1,0),'west':(0,-1)}; BACK=B
for part in range(4):
    dx=(SIDE[f][0] if part&1 else 0)+(BACK[f][0] if part&2 else 0); dz=(SIDE[f][1] if part&1 else 0)+(BACK[f][1] if part&2 else 0)
    put(px+1+dx,1,pz+1+dz,st(O+'nocturne_grand_piano',facing=f,part=part))
put(px,1,pz+2,st(O+'nocturne_bench',facing='north'))
# what hangs
for z in (3,5): put(0,5,z,'ivy_hanging[facing=east]')
big('manor_portrait',3,3,0,'south',2,2,variant=0)
# floor
for x,z in ((2,1),(3,1),(4,1),(3,2),(4,0),(9,4),(8,5),(10,2),(2,8),(9,7)): put(x,1,z,st('manor_scraps',facing=rnd.choice(list(R))))
for x,z in ((7,2),(8,2),(7,1),(4,2)): put(x,1,z,st('roof_debris',facing=rnd.choice(list(R))) if (x,z)!=(4,2) else 'manor_puddle[facing=north]')
for x,z in ((2,4),(3,4),(3,5),(2,5),(4,5),(4,6),(3,6),(3,3),(2,3),(8,3),(8,4),(9,3),(7,6),(8,6),(8,7),(7,7)): put(x,1,z,'manor_puddle[facing=north]')
for x,z in ((0,1),(0,5),(1,2),(0,7)): put(x,1,z,st('broken_glass_debris',facing='east'))
for x,z in ((1,1),(1,3),(1,6),(2,7),(6,8),(5,7)): put(x,1,z,st('leaf_litter',facing=rnd.choice(list(R))))
for x,z in ((10,5),(6,2)): put(x,1,z,st('scattered_papers',facing='west'))
for z in (0,4,8):
    for y in (2,3,4,5):
        if (z*7+y*3)%4: put(-3,y,z,'ivy[east=true]')
for z,y in ((1,5),(3,5),(5,5),(7,5)): put(-3,y+1,z,'ivy[east=true]')
for x,z in ((-3,2),(-3,6)): put(x,5,z,'ivy_hanging[facing=east]')
# outside: trees and light
for z in range(-6,16):
    for x in range(-30,-2): put(x,-1,z,'town_turf'); 
for (tx,tz,th) in ((-13,-9,6),(-12,15,7),(-9,-13,6),(-24,6,3)):
    for y in range(0,th): put(tx,y,tz,'town_trunk[axis=y]')
    for x in range(tx-2,tx+3):
        for z in range(tz-2,tz+3):
            for y in range(th-2,th+2):
                if abs(x-tx)+abs(z-tz)+abs(y-th)<5 and (x,y,z) not in g: put(x,y,z,'town_leaves')
def scene(): return [{'blocks':[[s,x,y,z] for (x,y,z),s in sorted(g.items(),key=lambda e:(e[0][1],e[0][2],e[0][0]))]}]
cams={'a':([9.3,2.62,7.9],[3.6,2.35,2.2],66),'b':([9.4,2.5,3.6],[1.0,2.9,4.4],72),'c':([1.0,2.62,8.0],[8.6,2.7,-.6],78),'d':([3.6,2.1,7.2],[6.4,2.0,1.0],62),'e':([7.6,2.3,6.2],[3.0,2.5,2.6],58),'f':([5.2,1.7,6.8],[6.0,5.6,2.4],80)}
TIMES=[10200]
if __name__=='__main__':
    mode=sys.argv[1]; out=S+(sys.argv[2] if len(sys.argv)>2 else mode)+'/'
    import os; os.makedirs(out,exist_ok=True)
    shots=[]; TIMES_=[int(x) for x in sys.argv[3].split(',')] if len(sys.argv)>3 else [10200]
    for k,(e,l,fov),tm in [(k,c,tm) for k,c in cams.items() for tm in (TIMES_ if k in'ae' and mode!='preview' else (TIMES_[0],))]:
        o={'out':out+k+str(tm)+'.png','eye':e,'look':l,'fov':fov,'width':1280,'height':760}
        if mode=='preview': o.update(ambient=.45,sun=[-.75,.5,.25])
        else: o.update(time=tm,settle=80)
        shots.append(o)
    json.dump({'scene':scene(),'shots':shots,'commands':['apoc_fx atmosphere set @a apoc_facility:manor apoc_facility:manor 1 0 100']},open(S+mode+'.json','w'))
    print(len(g),'blocks')
