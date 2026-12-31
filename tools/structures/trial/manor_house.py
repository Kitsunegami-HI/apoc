"""The whole house as a job for tools/preview and -PfacilityScenes=job: x east, z south (the garden), y 0 the garden's ground.
West wing x 0..14, middle 15..30, east wing 31..45; back wall z 2, wings' fronts z 27, the piano room's bay to z 30; terrace at y 3."""
import json,math,random,sys,os
S='C:/Users/saber/AppData/Local/Temp/claude/s/255003727145/scratchpad/manor/'
A='apoc_facility:'; O='starbloom_orchestra:'
g={}; rnd=random.Random(11)
def put(x,y,z,s):
    if s is None: g.pop((x,y,z),None); return
    g[x,y,z]=s if ':' in s.split('[')[0] else A+s
def st(name,**p): return name+('['+','.join(f'{k}={v}' for k,v in p.items())+']' if p else '')
R={'north':(1,0),'east':(0,1),'south':(-1,0),'west':(0,-1)}; B={'north':(0,1),'east':(-1,0),'south':(0,-1),'west':(1,0)}
OPP={'north':'south','south':'north','east':'west','west':'east'}
def big(name,x,y,z,f,W,H,D=1,**p):
    for d in range(D):
        for h in range(H):
            for w in range(W): put(x+R[f][0]*w+B[f][0]*d,y+h,z+R[f][1]*w+B[f][1]*d,st(name,facing=f,part=w+W*(h+H*d),**p))
def box(x0,y0,z0,x1,y1,z1,s):
    for x in range(x0,x1+1):
        for y in range(y0,y1+1):
            for z in range(z0,z1+1): put(x,y,z,s)
F1,F2,CE=3,10,17                                                         # floors of the two storeys, the ceiling over them
WW,EW=(0,14),(31,45)

# --- from the rooms' floors: paper round them, stone round that ---------------------------------------------------------
rect=lambda x0,x1,z0,z1: {(x,z) for x in range(x0,x1+1) for z in range(z0,z1+1)}
WEST,EAST,MID,BAY=rect(2,12,4,25),rect(33,43,4,25),rect(15,30,4,18),rect(4,10,26,30)
IN=WEST|EAST|MID|BAY
near=lambda s: {(x+a,z+b) for x,z in s for a in(-1,0,1) for b in(-1,0,1)}
PAPER=near(IN)-IN; STONE=near(PAPER)-PAPER-IN; ALL=IN|PAPER|STONE
FACE={'east':(1,0),'west':(-1,0),'south':(0,1),'north':(0,-1)}
def looks(x,z): return next((f for f,(a,b) in FACE.items() if (x+a,z+b) in IN),None)
def under_gable(x,z):                                                    # how high the roof lies over a column: (height, way it climbs)
    best=(-1,None)
    for x0 in (-1,30):
        if x0<=x<=x0+16 and 1<=z<=28:
            i=min(x-x0,x0+16-x); best=max(best,(CE+i,'east' if x-x0<8 else 'west' if x-x0>8 else 'ridge'))
    if 1<=z<=21 and 7<=x<=38:
        i=min(z-1,21-z); h=(CE+min(i,7),'south' if z-1<=7 and i<7 else 'north' if i<7 else 'flat')
        if h[0]>best[0] or not(-1<=x<=15 or 30<=x<=46): best=h
    return best
for x,z in ALL:
    for y in range(-1,F1): put(x,y,z,'manor_stone')
    for f in (F1,F2):
        put(x,f,z,'manor_stone' if (x,z) in STONE else 'manor_floor')
        for y in range(f+1,f+7):
            if (x,z) in STONE: put(x,y,z,'manor_stone')
            elif (x,z) in PAPER:
                f_=looks(x,z); put(x,y,z,st('manor_wainscot',facing=f_) if y==f+1 and f_ else 'manor_wallpaper')
    put(x,CE,z,'manor_stone' if (x,z) in STONE else 'manor_ceiling')
for f,xs,zs,hi in ((F1,(13,14),(13,14),5),(F1,(13,14),(6,7),5),(F1,(31,32),(9,10),5),(F1,(31,32),(16,17),5),(F2,(13,14),(13,14),5),(F2,(31,32),(13,14),5)):  # from wing to wing
    for x in xs:
        for z in zs:
            for y in range(f+1,f+hi): put(x,y,z,None)

def window(x,y,z,face,shut=(0,0),c='broken'):
    """A tall window; (x, y, z) its lower left cell as seen from the room, in the inner wall; its front to the room, {face}. The wall outside is cut, sill and
    lintel dressed, a shutter either side."""
    big('manor_window',x,y,z,face,3,4,condition=c)
    o=B[face]; r=R[face]
    for w in range(-1,4):
        X,Z=x+r[0]*w+o[0],z+r[1]*w+o[1]
        for h in range(4):
            if 0<=w<3: put(X,y+h,Z,None)
        if 0<=w<3: put(X,y-1,Z,'manor_trim')
    if shut is None: return
    out=OPP[face]
    for w,v in ((-1,shut[0]),(3,shut[1])):
        if v is None: continue
        X,Z=x+r[0]*w+o[0]*2,z+r[1]*w+o[1]*2
        big('manor_shutter',X,y,Z,out,1,4,variant=v)


# --- windows ----------------------------------------------------------------------------------------------------------
for f in (F1,F2):
    y=f+2
    for z0 in (6,18,22): window(1,y,z0,'east',(0,rnd.choice((0,1,3))) if z0!=18 or f==F1 else (3,0))
    for x0 in (4,8): window(x0,y,31,'north',None)                          # the bay's front, and its cheeks
    window(3,y,28,'east',None); window(11,y,30,'west',None)
    for z0 in (8,14,20): window(44,y,z0+2,'west',(0,rnd.choice((0,1))),rnd.choice(('broken','whole')))
    for x0 in (4,9,16,21,26,35,40): window(x0+2,y,3,'south',(rnd.choice((0,3)),0),rnd.choice(('broken','whole')))
window(37,F2+2,26,'north',(1,0)); window(34,F1+2,26,'north',(0,0)); window(40,F1+2,26,'north',(0,2))
for x0 in (16,27): window(x0,F2+2,19,'north',(0,0),'broken' if x0!=27 else 'whole')

# --- the loggia: three arches, a balcony on them ----------------------------------------------------------------------
for x in range(15,31):
    for z in range(21,27):
        for y in range(-1,F1): put(x,y,z,'manor_stone')
        put(x,F1,z,'manor_tile' if z<26 else 'manor_trim')
        if z<=25: put(x,F2,z,'manor_trim'); put(x,F2-1,z,'manor_ceiling' if z<25 else 'manor_stone')
for a in (15,21,27):
    big('manor_arch',a+3,F1+4,25,'south',4,2)
    for x in (a+1,a+2): put(x,F1+4,25,None)
for x in (19,20,25,26):
    for y in range(F1+1,F2-1): put(x,y,25,'manor_stone')
for x in range(15,31): put(x,F2+1,25,st('manor_balustrade',facing='south',variant=int(x==24)))
for x0,c in ((17,'whole'),(22,'broken'),(27,'whole')):
    for w in range(2):
        for y in range(F1+1,F1+5): put(x0+w,y,19,None); put(x0+w,y,20,None)
    big('manor_glass_door',x0+1,F1+1,20,'south',2,4,condition=c); big('manor_doorway',x0,F1+1,19,'north',2,4)

# --- roof -------------------------------------------------------------------------------------------------------------
GONE={(x,z) for x in range(4,14) for z in range(17,26)}-{(4,17),(4,18),(4,23),(5,23),(4,24),(4,25),(5,25),(6,25),(5,24),(11,17),(12,17),(13,17),(13,18),(12,18),(4,22),(13,25),(7,25),(13,24)}
GONE|={(17,18),(18,18),(18,19),(19,19),(17,19),(18,17),(28,19),(29,19),(29,20)}
for x in range(-1,47):
    for z in range(0,30):
        h,way=under_gable(x,z)
        if way is None: continue
        for y in range(CE+1,h):                                            # gable ends and what shows of walls under the slope
            if z in(2,27) and (0<=x<=14 or 31<=x<=45): put(x,y,z,'manor_stone')
        if (x,z) in GONE: continue
        if way in('ridge','flat'): put(x,h,z,'manor_slate_slab[type=bottom,waterlogged=false]' if way=='ridge' else 'manor_slate')
        else: put(x,h,z,st('manor_slate_stairs',facing=way,half='bottom',shape='straight',waterlogged='false'))
for x in range(5,11):                                                    # rafters where the slates are gone
    if x%2:
        pass
for z in (18,20,22):
    for x in range(1,14):
        h,_=under_gable(x,z)
        if h-1>CE and (x,h-1,z) not in g and x!=7: put(x,h-1,z,'timber_post[axis=x]')
for x in range(3,12): put(x,CE+4,16,'timber_post[axis=x]'); put(x,CE+4,24,'timber_post[axis=x]')
for x0 in (7,38):
    big('manor_finial',x0,CE+9,27,'south',1,2)
    big('manor_sash',x0+1,CE+3,27,'south',2,2,condition='broken')
# bay's own flat top with a parapet
for x in range(2,13):
    for z in range(28,33):
        if (x,z) not in IN: put(x,CE,z,'manor_trim')
        put(x,CE+1,z,st('manor_balustrade',facing='south' if z==32 else 'east',variant=int((x,z)==(9,32))) if x in(2,12) or z==32 else 'manor_trim_slab[type=bottom,waterlogged=false]')
# dormer
for x in range(20,26):
    for z in range(17,20):
        for y in (CE+2,CE+3): put(x,y,z,'manor_stone' if (x in(21,24) and z==19) or (z<19 and 21<=x<=24) else g.get((x,y,z)))
big('manor_sash',23,CE+2,19,'south',2,2,condition='broken')
for z in range(15,21):
    for x,y,f in ((20,CE+3,'east'),(21,CE+4,'east'),(22,CE+5,'east'),(23,CE+5,'west'),(24,CE+4,'west'),(25,CE+3,'west')): put(x,y,z,st('manor_slate_stairs',facing=f,half='bottom',shape='straight',waterlogged='false'))
for x0,z0 in ((17,9),(28,12)):
    for x in (x0,x0+1):
        for z in (z0,z0+1):
            for y in range(CE+1,CE+11): put(x,y,z,'manor_stone')
            put(x,CE+11,z,'manor_trim'); put(x,CE+12,z,'manor_chimney_pots[facing=north]')

# --- terrace, steps, garden -------------------------------------------------------------------------------------------
T=36                                                                      # the terrace's edge
for x in range(-22,68):
    for z in range(-10,78):
        if (x,0,z) not in g: put(x,0,z,'town_turf')
for x in range(-1,47):
    for z in range(26,T+1):
        if (x,z) in ALL or (15<=x<=30 and z<=26): continue
        for y in range(0,F1): put(x,y,z,'manor_stone')
        put(x,F1,z,'manor_trim' if z==T or x in(-1,46) else 'flagstone_path')
        if z==T-1 and not 19<=x<=26: put(x,F1+1,z,'garden_hedge')
STEP=[(F1,1),(F1-1,0),(F1-1,1),(F1-2,0),(F1-2,1),(F1-3,0)]
for i,(y,half) in enumerate([(3,1),(2,0),(2,1),(1,0),(1,1)]):              # wide shallow steps: a slab, a block, a slab
    z=T+1+i
    for x in range(20,26):
        for q in range(0,y if half else y+1): put(x,q,z,'manor_trim')
        if half: put(x,y,z,'manor_trim_slab[type=bottom,waterlogged=false]')
    for x in (19,26):
        for q in range(0,y+1): put(x,q,z,'manor_trim')
        put(x,y+1,z,'manor_trim_slab[type=bottom,waterlogged=false]')
    for x in list(range(1,19))+list(range(27,45)):                         # the bank, clipped once
        top=F1-(i+1)//2
        for q in range(1,top): put(x,q,z,'town_soil' if False else 'town_turf')
        if top>=1:
            q=rnd.random(); wild=math.sin(x*.7)+math.sin(x*.31+i)
            if q<.90: put(x,top,z,'garden_hedge')
            else: put(x,top,z,st('weeds',facing='north',variant=0))
            if wild>1.05 and q<.7: put(x,top+1,z,'garden_hedge')
put(20,F1+1,T+1,None)
for z in range(T+6,60):
    for x in range(21,25): put(x,0,z,'flagstone_path')
for z in (T+12,):
    for x in range(4,42): put(x,0,z,'flagstone_path') if not 21<=x<=24 else None
def bed(x0,x1,z0,z1):
    for x in range(x0,x1+1):
        for z in range(z0,z1+1):
            if x in(x0,x1) or z in(z0,z1):
                if rnd.random()>.17:
                    put(x,1,z,'garden_hedge')
                    if rnd.random()<.10: put(x,2,z,'garden_hedge')
                else: put(x,1,z,st('weeds',facing='north',variant=rnd.randrange(3)))
            else:
                put(x,0,z,'town_soil')
                q=rnd.random()
                if q<.62: put(x,1,z,st('manor_rose',facing=rnd.choice(list(R)),variant=rnd.choices((0,1,2,3),(5,3,3,3))[0]))
                elif q<.80: put(x,1,z,st('weeds',facing='north',variant=rnd.randrange(3)))
for x0,x1 in ((3,10),(12,19),(26,33),(35,42)):
    bed(x0,x1,T+7,T+11); bed(x0,x1,T+13,T+18)
for x in range(-2,48):
    for z in range(T+6,62):
        if (x,1,z) not in g and (x,z) not in ALL and g.get((x,0,z),'').endswith('town_turf') and rnd.random()<.42: (put(x,1,z,'silver_grass[facing=north,part=0]'),put(x,2,z,'silver_grass[facing=north,part=1]')) if rnd.random()<.10 and not 17<=x<=29 else put(x,1,z,st('weeds',facing='north',variant=rnd.choice((0,0,1,1,2))))
        elif (x,1,z) not in g and g.get((x,0,z),'').endswith('flagstone_path') and rnd.random()<.10: put(x,1,z,rnd.choice([st('leaf_litter',facing='north'),st('weeds',facing='north',variant=0)]))
# ivy: it has the east wing's front, a corner of the bay, the west side
def ivy(cells,f):
    for x,y,z in cells:
        if (x,y,z) not in g: put(x,y,z,st('ivy',**{f:'true'}))
import math
def spread(n,hi,seed):                                                   # how high it has got, column by column
    q=random.Random(seed); return [max(1,int(hi*(.55+.45*math.sin(i*.55+seed))+q.randrange(-1,2))) for i in range(n)]
ivy([(x,F1+1+k,28) for i,x in enumerate(range(31,47)) for k in range(spread(16,13,2)[i]) if not(33<=x<=43 and k>9 and rnd.random()<.5)],'north')
ivy([(x,F1+1+k,33) for i,x in enumerate(range(2,6)) for k in range((13,11,6,2)[i])],'north')
ivy([(1,F1+1+k,z) for i,z in enumerate(range(28,33)) for k in range((14,12,13,9,12)[i])],'east')
ivy([(-1,1+k,z) for i,z in enumerate(range(2,17)) for k in range(spread(15,15,4)[i])],'east')
ivy([(x,F2-1-k,26) for x in (17,18,23,24,29) for k in range(rnd.randrange(1,3))],'north')
for x in (16,17,20,22,23,28): put(x,F2,26,'ivy_hanging[facing=south]') if (x,F2,26) not in g else None
for x in range(0,46):                                                    # the terrace: moss, leaves, what came up between the flags
    for z in range(26,36):
        if g.get((x,F1,z),'').endswith('flagstone_path') and (x,F1+1,z) not in g:
            q=rnd.random()
            if q<.16: put(x,F1+1,z,st('weeds',facing='north',variant=rnd.randrange(2)))
            elif q<.27: put(x,F1+1,z,st('leaf_litter',facing=rnd.choice(list(R))))
            elif q<.31: put(x,F1+1,z,st('moss_carpet_patch',facing='north'))

# --- the piano room, on the upper floor of the west wing -----------------------------------------------------------------
Y=F2+1
for x,y in [(6,16),(7,16),(5,15),(6,15),(7,15),(8,15),(5,14),(6,14),(7,14),(6,13),(11,16),(12,16),(12,15),(3,16),(2,16),(2,15)]: put(x,y,16,'manor_wallpaper_worn')

for x in range(2,13): put(x,Y,16,'manor_wainscot[facing=south]'); put(x,Y,15,'manor_wainscot[facing=north]'); [put(x,y,q,'manor_wallpaper') for y in range(Y+1,Y+6) for q in (15,16) if (x,y,q) not in g]
big('manor_doorway',11,Y,16,'south',2,4)
for x in (10,11):
    for y in range(Y,Y+4): put(x,y,15,None)
for z,y in ((21,16),(21,15),(21,14),(25,16),(25,15)): put(1,y,z,'manor_wallpaper_worn')
for z,y in ((19,16),(20,16),(19,15),(23,13),(23,12),(22,13)): put(13,y,z,'manor_wallpaper_worn')
hole={(x,z) for x in range(5,11) for z in range(18,23)}-{(5,18),(10,18),(5,22),(10,22),(5,21)}|{(11,20),(7,17),(7,23),(4,19)}
for x,z in hole: put(x,CE,z,'manor_ceiling_broken[facing=north]')
def cornice(cells,f):
    for x,z in cells: put(x,Y+5,z,st('manor_cornice',facing=f,variant=0))
cornice([(x,17) for x in range(3,13) if x not in(6,7)],'south'); cornice([(2,z) for z in range(18,26)],'east'); cornice([(12,z) for z in range(17,26)],'west')
put(2,Y+5,17,'manor_cornice[facing=south,variant=1]')
big('manor_curtain',2,Y+1,18,'east',2,4,variant=1); big('manor_curtain',2,Y+1,23,'east',2,4,variant=2)
big('manor_curtain',4,Y+1,30,'north',2,4,variant=0); big('manor_curtain',9,Y+1,30,'north',2,4,variant=3)
for z in (20,22): put(2,Y+4,z,'ivy_hanging[facing=east]')
px,pz=7,20
for part in range(4):
    dx=(R['south'][0] if part&1 else 0); dz=(B['south'][1] if part&2 else 0)
    put(px+1+dx,Y,pz+1+dz,st(O+'nocturne_grand_piano',facing='south',part=part))
put(px,Y,pz+2,st(O+'nocturne_bench',facing='north'))
big('manor_portrait',5,Y+2,17,'south',2,2,variant=0)
for x,z in ((4,18),(5,18),(6,18),(5,19),(6,17),(11,21),(11,18),(4,25),(11,24)): put(x,Y,z,st('manor_scraps',facing=rnd.choice(list(R))))
for x,z in ((10,19),(11,19),(10,18)): put(x,Y,z,st('roof_debris',facing=rnd.choice(list(R))))
for x,z in ((4,21),(5,21),(5,22),(4,22),(6,22),(6,23),(5,23),(4,20),(10,21),(10,22),(9,25),(10,25)): put(x,Y,z,'manor_puddle[facing=north]')
for x,z,f in ((2,19,'east'),(2,22,'east'),(3,24,'east'),(6,30,'north'),(8,30,'north')): put(x,Y,z,st('broken_glass_debris',facing=f))
for x,z in ((3,20),(3,23),(7,28),(5,27),(9,28)): put(x,Y,z,st('leaf_litter',facing=rnd.choice(list(R))))
put(12,Y,22,'scattered_papers[facing=west]'); put(9,Y,23,'scattered_papers[facing=west]')
# curtains gone grey at some of the other windows
for x,z,f,v in ((17,18,'north',0),(35,25,'north',2),(41,25,'north',0)): big('manor_curtain',x,Y+1,z,f,2,4,variant=v)

# --- the other rooms ----------------------------------------------------------------------------------------------------
G=F1+1                                                                    # one's feet on the ground floor
for w in (22,23):                                                         # out to the balcony
    for y in range(Y,Y+4): put(w,y,19,None); put(w,y,20,None)
big('manor_glass_door',23,Y,20,'south',2,4,condition='broken'); big('manor_doorway',22,Y,19,'north',2,4)
def wall(x0,x1,z0,z1,y0,s=None,low=True):
    """A partition, papered both sides."""
    for x in range(x0,x1+1):
        for z in range(z0,z1+1):
            for y in range(y0,y0+6):
                f=('south' if x0!=x1 else 'east') if (z==z1 if x0!=x1 else x==x1) else ('north' if x0!=x1 else 'west')
                put(x,y,z,s or (st('manor_wainscot',facing=f) if y==y0 and low else 'manor_wallpaper'))
def door(x,y,z,f,leaf=None):
    """A cased opening two wide through a partition two thick; (x, z) as for the casing."""
    b=B[f]
    for w in range(2):
        for h in range(4): put(x+R[f][0]*w+b[0],y+h,z+R[f][1]*w+b[1],None)
    big('manor_doorway',x,y,z,f,2,4)
def worn(cells):
    for x,y,z in cells:
        if g.get((x,y,z))==A+'manor_wallpaper': put(x,y,z,'manor_wallpaper_worn')
def blot(x,y,z,along,n,seed):                                             # a bare place, some blocks together
    q=random.Random(seed); at=[(0,0)]
    while len(at)<n:
        a,b=q.choice(at); c=q.choice(((a+1,b),(a-1,b),(a,b+1),(a,b-1)))
        if c not in at and -2<=c[1]<=2: at.append(c)
    worn([(x+a*(along=='x'),y+b,z+a*(along=='z')) for a,b in at])
def strew(cells,names):
    for x,y,z in cells:
        if (x,y,z) not in g: put(x,y,z,st(rnd.choice(names),facing=rnd.choice(list(R))))
def litter(x0,x1,z0,z1,y,n,names=('manor_scraps','leaf_litter','scattered_papers')):
    strew([(rnd.randint(x0,x1),y,rnd.randint(z0,z1)) for _ in range(n)],names)
def carpet(x0,x1,z0,z1,y):
    for x in range(x0,x1+1):
        for z in range(z0,z1+1):
            if (x,y,z) not in g: put(x,y,z,'manor_carpet[facing=north]')

# ground floor west: kitchen behind, the dining room and its bay in front
wall(2,12,10,11,G); door(4,G,10,'north')
for x in (13,14):                                                         # the kitchen's door to the hall is plain
    pass
for y in range(G,G+3): put(1,y,7,None); put(0,y,7,None); put(1,y,6,None); put(0,y,6,None)
for x,s in ((3,'kitchen_stove'),(5,'kitchen_counter'),(6,'kitchen_sink'),(7,'kitchen_counter'),(8,'kitchen_counter')): put(x,G,4,st(s,facing='south')) if s!='kitchen_stove' else put(x,G,4,st(s,facing='south'))
for x,z,s,f in ((12,4,'cardboard_boxes','west'),(11,4,'cardboard_boxes','south'),(12,9,'clothes_basket','west'),(9,9,'low_table','north')): put(x,G,z,st(s,facing=f))
big('manor_fireplace',9,G,12,'south',3,3); big('manor_mirror',8,G+3,12,'south',2,3) if False else None
big('manor_mirror',4,G+1,12,'south',2,3)
big('manor_dining_table',6,G,14,'west',4,2,1,variant=1) if False else None
for z0,v in ((15,1),(19,0)): 
    for d in range(2):
        for w in range(4): put(7-d,G,z0+w,st('manor_dining_table',facing='east',part=w+4*d,variant=v))
for i,z in enumerate((15,16,18,20,22)): put(8,G,z,st('manor_chair',facing='west',variant=(0,0,1,0,3)[i]))
for i,z in enumerate((15,17,18,21)): put(5,G,z,st('manor_chair',facing='east',variant=(1,0,0,2)[i]))
put(6,G,14,'manor_chair[facing=south,variant=0]'); put(7,G,24,'manor_chair[facing=north,variant=0]')
big('manor_sideboard',12,G,20,'west',3,2,condition='stocked')
big('manor_chandelier',5,F2-2,20,'north',3,2,3,variant=0) if False else None
for d in range(3):
    for h in range(2):
        for w in range(3): put(5+w,F2-2+h,17+d,st('manor_chandelier',facing='north',part=w+3*(h+2*d),variant=0))
put(5,G,29,'manor_armchair[facing=north,variant=0]'); put(9,G,28,'manor_armchair[facing=west,variant=1]')
carpet(4,9,13,25,G)
big('manor_portrait',12,G+2,26 if False else 24,'west',2,2,variant=0)
big('manor_curtain',4,G+1,30,'north',2,4,variant=1); big('manor_curtain',9,G+1,30,'north',2,4,variant=2); big('manor_curtain',2,G+1,19,'east',2,4,variant=0)
blot(9,G+4,11,'x',6,3); blot(1,G+4,16,'z',5,4); blot(13,G+3,17,'z',7,5); litter(2,12,12,30,G,12)

# the hall: stairs up the middle, a gallery round them
for i in range(7):
    z,y=13-i,G+i
    for x in range(21,25):
        put(x,y,z,'manor_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')
        for q in range(G,y): put(x,q,z,None) if 21<x<24 else put(x,q,z,'manor_wainscot[facing=%s]'%('west' if x==21 else 'east'))
    for x,f in ((20,'west'),(25,'east')): put(x,y,z,st('manor_banister',facing='east' if False else ('west' if x==20 else 'east'),variant=1)) if False else None
for x in range(21,25):
    for z in range(7,15): put(x,F2,z,None)
for i in range(7):
    z,y=13-i,G+i
    for x in range(21,25): put(x,y,z,'manor_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')
for z in range(7,15):
    for x,f in ((20,'east'),(25,'west')): put(x,Y,z,st('manor_banister',facing=f,variant=2 if (x,z)==(25,11) else 0))
for x in range(21,25): put(x,Y,15,st('manor_banister',facing='north',variant=0))
for x in (22,23):                                                         # the front door, on the north
    for y in range(G,G+4): put(x,y,3,None); put(x,y,2,None)
big('manor_glass_door',22,G,2,'north',2,4,condition='whole'); big('manor_doorway',23,G,3,'south',2,4)
for i in range(2):
    for x in range(20,26): put(x,F1-i,1-i,'manor_trim'); [put(x,q,1-i,'manor_trim') for q in range(0,F1-i)]
    for x in range(20,26): put(x,F1-1-i,-1-i if False else 0-i,'manor_trim_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]')
put(15,G,5,None); big('manor_clock',15,G,5,'east',1,3); big('manor_sofa',15,G,8,'east',2,1); put(30,G,6,'manor_armchair[facing=west,variant=0]'); big('manor_portrait',15,G+2,8,'east',2,2,variant=0); big('manor_portrait',30,G+2,14,'west',2,2,variant=1)
for d in range(3):
    for h in range(2):
        for w in range(3): put(21+w,G+h,15+d,st('manor_chandelier',facing='north',part=w+3*(h+2*d),variant=1))
carpet(17,28,15,17,G); carpet(16,18,6,13,G); carpet(17,19,5,16,Y); carpet(26,28,5,16,Y); carpet(20,25,16,17,Y)
put(16,Y,17,'manor_armchair[facing=east,variant=1]'); big('manor_portrait',15,Y+1,9,'east',2,2,variant=1); big('manor_portrait',30,Y+1,9,'west',2,2,variant=0); big('manor_bookcase',15,Y,6,'east',2,4,condition='empty')
blot(14,G+3,16,'z',6,6); blot(31,Y+3,10,'z',8,7); blot(18,Y+4,3,'x',6,8); litter(15,30,4,18,G,9); litter(15,30,4,18,Y,9)

# ground floor east: the study behind, the billiard room in front
wall(33,43,12,13,G); door(39,G,13,'south')
big('manor_desk',39,G,7,'south',2,1); put(38,G,6,'manor_chair[facing=south,variant=1]')
for z0,c in ((5,'stocked'),(7,'empty')): big('manor_bookcase',33,G,z0,'east',2,4,condition=c)
for x0,c in ((36,'stocked'),(34,'empty')): big('manor_bookcase',x0-1,G,11,'north',2,4,condition=c)
put(41,G,10,'manor_armchair[facing=north,variant=0]'); carpet(36,42,5,10,G); big('manor_clock',43,G,5,'west',1,3)
strew([(36,G,8),(37,G,8),(35,G,7),(38,G,8),(35,G,9),(40,G,7),(34,G,10)],('scattered_papers',))
for w in range(4):
    for d in range(2): put(36+w,G,19+d,st('manor_billiard_table',facing='north',part=w+4*d))
big('manor_cue_rack',33,G+1,20,'east',2,3); big('manor_fireplace',36,G,14,'south',3,3); big('manor_mirror',42,G+1,14,'south',2,3)
big('manor_sofa',43,G,19,'west',2,1); put(42,G,24,'manor_armchair[facing=north,variant=1]'); put(34,G,24,'manor_chair[facing=east,variant=2]'); big('manor_bookcase',33,G,23,'east',2,4,condition='empty') if False else None
carpet(35,41,17,22,G); big('manor_curtain',33+1,G+1,25,'north',2,4,variant=0); big('manor_curtain',41,G+1,25,'north',2,4,variant=3)
blot(32,G+3,21,'z',7,9); blot(38,G+4,13,'x',6,10); blot(45-1,G+3,18,'z',4,11); litter(33,43,14,25,G,8)

# upper floor west, behind the piano room: music, and somewhere to sit
for z0,c in ((5,'stocked'),(7,'empty'),(9,'stocked')): big('manor_bookcase',12,Y,z0+1,'west',2,4,condition=c)
big('manor_sofa',2,Y,10,'east',2,1); put(3,Y,13,'manor_armchair[facing=east,variant=0]'); carpet(4,10,6,12,Y); put(7,Y,9,'low_table[facing=north]')
strew([(8,Y,8),(9,Y,7),(6,Y,10),(10,Y,12),(9,Y,13)],('scattered_papers',)); blot(1,Y+3,13,'z',4,12); blot(7,Y+4,3,'x',5,13); litter(2,12,4,14,Y,6)

# upper floor east: a board passage between painted doors, the family's two rooms
W_='inn_wall'
for x in range(33,44):
    for z in range(4,26):
        if z not in(12,13,14,15): put(x,F2,z,st('tatami',facing=('south','east')[(x//2+z)%2]))
for x,z in PAPER:
    if 32<=x<=44 and z<=26 and z not in(13,14):
        for y in range(Y,Y+6):
            s=g.get((x,y,z),'')
            if s.endswith('manor_wallpaper') or 'manor_wainscot' in s: put(x,y,z,W_)
for z,f in ((12,'south'),(15,'north')):
    for x in range(33,44):
        for y in range(Y,Y+6): put(x,y,z,W_)
    for i,x0 in enumerate((33,35,37,39,41)): big('manor_fusuma',x0+1 if f=='south' else x0,Y,z,f,2,3,variant=((0,2,0,1,0) if z==15 else (1,0,2,0,0))[i])
    put(43,Y,z,W_)
put(33,Y,17,'pier_timber_planks') if False else None
for z in (17,18,19): put(33,F2,z,'pier_timber_planks')
for y in range(Y,Y+4): put(33,y,20,'timber_post[axis=y]'); 
put(33,Y+4,17,W_); put(33,Y+4,18,W_); put(33,Y+4,19,W_); put(33,Y+4,20,W_)
big('manor_scroll',33,Y+1,18,'east',1,3); big('manor_altar',33,Y,22,'east',2,3)
put(38,Y,20,'low_table[facing=north]')
for x,z,f in ((37,20,'east'),(39,20,'west'),(38,21,'north')): put(x,Y,z,st('floor_cushion',facing=f))
put(43,Y,17,'tansu[facing=west]'); put(43,Y,18,'tansu[facing=west]'); put(34,Y,25,'shoji_screen[facing=north]') if False else None
for n,(x,z) in enumerate(((36,6),(39,6))):
    big('futon',x,Y,z,'north',1,1,2) if n==0 else None
put(43,Y,6,'tansu[facing=west]'); put(33,Y,5,'tansu[facing=east]'); put(39,Y,8,'left_suitcase[facing=south]'); put(40,Y,8,'left_suitcase[facing=west]'); put(41,Y,10,'cardboard_boxes[facing=north]')
litter(33,43,4,11,Y,5,('leaf_litter','scattered_papers')); litter(33,43,16,25,Y,4,('leaf_litter',))

for f,x0,zs in ((F1,13,(13,14)),(F1,13,(6,7)),(F1,31,(9,10)),(F1,31,(16,17)),(F2,13,(13,14)),(F2,31,(13,14))):   # casings to both sides of the ways through
    big('manor_doorway',x0,f+1,zs[1],'west',2,4); big('manor_doorway',x0+1,f+1,zs[0],'east',2,4)
for x in range(33,44):
    for z in range(4,26):
        if z not in(13,12): put(x,F2-1,z,'manor_ceiling')
for x in range(1,14):                                                     # the kitchen: tiles
    for z in range(3,11):
        if 2<=x<=12 and 4<=z<=9: put(x,F1,z,'clinical_tile')
        for y in range(G,G+6):
            s=g.get((x,y,z),'')
            if (s.endswith('manor_wallpaper') or 'manor_wainscot' in s) and (x in(1,13) or z in(3,10)): put(x,y,z,'town_tile_white')
# --- trees round it all -------------------------------------------------------------------------------------------------
def cedar(tx,tz,h):
    for y in range(1,h): put(tx,y,tz,'town_trunk[axis=y]')
    for y in range(4,h+3):
        rad=min(4.4,(h+3-y)*.40)*rnd.uniform(.72,1.08)
        for x in range(tx-4,tx+5):
            for z in range(tz-4,tz+5):
                if (x-tx)**2+(z-tz)**2<=rad*rad+.4 and (x,y,z) not in g and rnd.random()<.93: put(x,y,z,'town_leaves_pine')
for tx,tz,h in ((-9,-5,24),(-16,1,27),(-19,-8,22),(54,-3,26),(58,14,22),(53,36,18),(60,50,26),(8,-7,26),(24,-8,22),(40,-7,27),(64,0,24),(56,64,22),(62,34,24),(-20,74,16)): cedar(tx,tz,h)

def scene(): return [{'blocks':[[s,x,y,z] for (x,y,z),s in sorted(g.items(),key=lambda e:(e[0][1],e[0][2],e[0][0]))]}]
OUT={'front':([23,3.2,67],[23,11,22],58),'steps':([23.4,2.7,56],[21,11.5,26],70),'west':([-13,5,60],[17,10,20],60),'garden':([38.5,2.9,56.5],[15,9,28],62),'loggia':([33,6,34.5],[17,8,22],70),'air':([-16,33,72],[22,8,22],52)}
IND={'a':([11.3,12.62,24.9],[5.6,12.35,19.2],66),'b':([10.8,12.6,17.8],[5.4,12.5,28.5],76),'c':([3.0,12.62,25.0],[10.6,12.7,16.4],78),'d':([5.2,12.2,28.6],[8.4,12.4,17.0],64),'e':([9.6,12.3,23.2],[5.0,12.5,19.6],58),'f':([7.2,11.7,23.8],[8.0,15.6,19.4],80)}
ROOMS={'dining':([11.6,5.62,13.2],[5.0,5.6,28.0],80),'dining2':([3.0,5.62,26.6],[9.5,5.2,12.0],78),'hall':([28.8,5.62,17.6],[19.5,8.4,6.0],84),'stairs':([22.9,12.4,5.6],[22.9,8.2,19.0],84),'gallery':([16.0,12.62,17.8],[28.0,12.0,6.0],82),'billiard':([42.6,5.62,24.6],[34.8,5.2,15.4],80),'study':([42.6,5.62,11.0],[34.4,5.6,5.0],80),'music':([11.4,12.62,13.6],[3.4,12.2,5.4],80),'passage':([33.6,12.62,14.0],[43.5,12.3,14.0],80),'tatami':([42.6,12.62,25.0],[34.0,12.0,16.4],80),'tatami2':([33.6,12.62,11.2],[42.6,11.8,4.6],80),'kitchen':([11.6,5.62,8.8],[3.2,5.2,4.6],78)}
if __name__=='__main__':
    mode,out,which=sys.argv[1],S+sys.argv[2]+'/',sys.argv[3]
    os.makedirs(out,exist_ok=True)
    cams={k:v for k,v in {**OUT,**IND,**ROOMS}.items() if which=='all' or (which=='rooms' and k in ROOMS) or k in which.split(',') or (which=='out' and k in OUT) or (which=='in' and k in IND)}
    tm=int(sys.argv[4]) if len(sys.argv)>4 else 35250
    shots=[]
    for k,(e,l,fov) in cams.items():
        o={'out':out+k+'.png','eye':e,'look':l,'fov':fov,'width':1280,'height':720}
        o.update(dict(ambient=.45,sun=[-.6,.6,.5]) if mode=='preview' else dict(time=tm,settle=60)); shots.append(o)
    j={'scene':scene(),'shots':shots}
    if which in('in','rooms') and mode!='preview': j['commands']=['apoc_fx atmosphere set @a apoc_facility:manor apoc_facility:manor 1 0 100']
    json.dump(j,open(S+sys.argv[2]+'.json','w')); print(len(g),'blocks',len(shots),'shots')
