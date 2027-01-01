"""The two pictures of the homecoming (apoc-ark, client/ferry/HomecomingScreen): the mark of 狐神重工, and the ark as it is seen
from far off in the evening. The ark is block by block, 480 by 300, and not in colours: red is how near (the nearer the darker
against the sky), green what shines warm, blue what shines violet, alpha that it is there; shaders/core/homecoming.fsh paints with it.
Its real hull is a placeholder; when the city has moved aboard this is to be drawn after it.

    uv run python -X utf8 -m apoc_art.homecoming <folder>      (in tools/art) both, to look at
"""
from __future__ import annotations

import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

W, H, WATER = 480, 300, 176             # its size, and the row of its deck
N, FINE = 512, 4                        # the mark's side, and how much larger it is drawn


def ark() -> Image.Image:
    r=random.Random(11)
    shade=[[None]*W for _ in range(H)]; warm={}; cold={}
    def box(x0,y0,x1,y1,s):
        for y in range(max(0,round(y0)),min(H,round(y1))):
            for x in range(max(0,round(x0)),min(W,round(x1))): shade[y][x]=s
    def put(x,y,s):
        if 0<=x<W and 0<=y<H: shade[round(y)][round(x)]=s
    def envelope(x):                # how high the town is over the deck there: a hill with its top two thirds back
        t=(x-96)/300
        if t<0 or t>1: return 0
        return 10+74*math.exp(-((t-.58)/.17)**2)+30*math.exp(-((t-.30)/.13)**2)+26*math.exp(-((t-.86)/.08)**2)
    def house(x,w,h,s,lit=.10):
        y=WATER-h; box(x,y,x+w,WATER,s)
        k=r.random()
        if k<.40:                    # a gable in steps
            for i in range(1,w//2+1): box(x-1+i,y-i*.7,x+w+1-i,y-(i-1)*.7+1,s)
        elif k<.52 and w>=7:         # a dome of glass
            for i in range(w): d=math.sqrt(max(0,(w/2)**2-(i+.5-w/2)**2)); box(x+i,y-d*.9,x+i+1,y,s*.92); 
            for i in range(1,w-1,2): warm[(x+i,y-2)]=.35
        elif k<.66: box(x+w//3,y-5,x+w//3+3,y-1,s); box(x+w//3,y-1,x+w//3+1,y,s); box(x+w//3+2,y-1,x+w//3+3,y,s)      # a water tank on legs
        elif k<.80: box(x+w//2,y-r.randint(6,13),x+w//2+1,y,s)                                                   # a pole
        for yy in range(y+3,WATER-2,4):
            for xx in range(x+1,x+w-1,2):
                if r.random()<lit: warm[(xx,yy)]=r.choice((.55,.8,1)); 
    def town(s,scale,lit,shift=0):
        x=100
        while x<392:
            w=r.choice((5,6,7,8,9,11)); e=envelope(x+w/2+shift)*scale
            if e>3: house(x,w,round(max(4,e*r.uniform(.72,1.05))),s,lit)
            x+=w-r.choice((0,0,1))+(r.random()<.10)*3
    town(.62,1.12,.05,-6); town(.80,.92,.10); town(1,.60,.14,4)
    # the high tower and its ring
    tx=274; box(tx-4,54,tx+4,110,.80); box(tx-3,34,tx+3,54,.80); box(tx-1,14,tx+1,34,.80); box(tx-6,84,tx+6,87,.80); box(tx-5,54,tx+5,57,.80); box(tx,4,tx+1,14,.80)
    for y in range(60,108,6):
        for x in (tx-2,tx+1): warm[(x,y)]=.8 if r.random()<.6 else 0
    for a in range(0,720):
        t=a/720*2*math.pi; x,y=tx+.5+24*math.cos(t),30+6.2*math.sin(t)
        front=math.sin(t)>-.05
        if front or abs(x-tx)>3: cold[(round(x),round(y))]=1 if front else .55
    for dx in (-24,24): cold[(tx+dx,30)]=1; cold[(tx+dx,29)]=.8; cold[(tx+dx,31)]=.8
    # cranes at the docks
    def crane(x,h,arm,s=1):
        box(x,WATER-h,x+2,WATER,s)
        for i in range(abs(arm)): put(x+(i if arm>0 else -i),WATER-h+(i%3==0),s)
        for i in range(0,8): put(x+(-i if arm>0 else i),WATER-h,s)
        for i in range(6): put(x+1+(1 if arm>0 else -1)*i*2,WATER-h-3+i*.6,s)
        put(x+1,WATER-h-4,s); put(x+1,WATER-h-3,s)
        e=x+arm-(3 if arm>0 else -3)
        for i in range(1,9): put(e,WATER-h+i,s)
        warm[(x+1,WATER-h-4)]=1
    crane(112,40,-26); crane(384,34,24); crane(150,30,18,.8)
    # the hull: a long ship's, its bow to the left, drawn out thin; its keel in steps
    BOW,STERN=8,448
    def bottom(x):
        t=(x-BOW)/(STERN-BOW)
        if t<0 or t>1: return 0
        return 3+47*min(1,(t/.52))**1.25*min(1,((1-t)/.13))**.55
    def deck(x):
        t=(x-BOW)/(STERN-BOW)
        return WATER-(round(13*(1-t/.24)**1.5) if t<.24 else 0)-(round(6*(t-.9)/.1) if t>.9 else 0)
    for x in range(BOW,STERN):
        top=deck(x); b=WATER+2*round(bottom(x)/2)
        for y in range(top,b):
            k=y-top; shade[y][x]=1 if k<5 else .86 if k<7 else 1 if (y-WATER)<24 else .88 if (y-WATER)<26 else 1
        if x>40 and x<440: put(x,top-3,1) if x%9<7 else None
        if x%4==0 and 40<x<440: put(x,top-2,1); put(x,top-1,1)
    for y,step,p in ((WATER+11,5,.42),(WATER+19,7,.36),(WATER+32,9,.28)):
        for x in range(70,436,step):
            if y<WATER+bottom(x)-4 and r.random()<p: warm[(x,y)]=r.choice((.6,.9))
    # what bears it: three pods under it, their light falling on the cloud
    for x,w in ((132,22),(232,26),(352,22)):
        y=WATER+round(bottom(x+w//2))-3; box(x,y,x+w,y+6,1); box(x+3,y+6,x+w-3,y+10,1)
        for i in range(-w//2+4,w//2-3):
            for k in range(0,16-abs(i)):
                if shade[y+10+k][x+w//2+i] is None: cold[(x+w//2+i,y+10+k)]=max(0,(1-k/16)**1.5)
    # fins: two small ones forward, the great one aft, one at the stern
    def fin(x,w,h,lean):
        y=WATER+round(bottom(x+w//2))-2
        for k in range(h):
            a=w*(1-k/h)**.8; x0=x+lean*k/h*w; box(x0,y+k,x0+a,y+k+1,1)
    fin(168,16,13,.5); fin(286,40,34,.55); fin(402,18,20,.7); fin(196,10,8,.5)
    # a wing on the near side
    for k in range(7): box(296+k*3,WATER+26+k,392+k*5,WATER+27+k,.92)
    # anchors on chains
    def anchor(x,n,big):
        y0=WATER+round(bottom(x))
        for i in range(n):
            if i%3<2: put(x,y0+i,1)
        y=y0+n
        if not big: put(x,y,1); return
        box(x-1,y,x+2,y+1,1); box(x,y+1,x+1,y+8,1); box(x-4,y+7,x+5,y+8,1); box(x-5,y+5,x-4,y+7,1); box(x+5,y+5,x+6,y+7,1)
    for x,n,g in ((92,40,True),(104,22,False),(212,16,False),(276,18,False),(388,30,True),(420,24,False)): anchor(x,n,g)
    # a chain that hangs from the one to the other
    for x in range(104,150):
        t=(x-104)/46; y=WATER+bottom(104)+ (bottom(150)-bottom(104))*t+16*math.sin(t*math.pi)
        if x%3<2: put(x,y,1)
    # flags at the stem and the stern, lights that say which side is which
    box(34,WATER-34,35,WATER-8,1); box(35,WATER-34,44,WATER-29,1); box(438,WATER-34,439,WATER-4,1); box(439,WATER-34,447,WATER-30,1); warm[(34,WATER-35)]=1; warm[(438,WATER-35)]=1
    im=Image.new('RGBA',(W,H),(0,0,0,0)); px=im.load()
    for y in range(H):
        for x in range(W):
            s=shade[y][x]; a=warm.get((x,y),0); b=cold.get((x,y),0)
            if s is None and not b: continue
            px[x,y]=(round(255*(s or 0)),round(255*a) if s else 0,round(255*b),255 if s else 0)
    for (x,y),b in cold.items():
        if 0<=x<W and 0<=y<H and shade[round(y)][round(x)] is None: px[x,y]=(0,0,round(255*b),1)
    return im


def house():
    S=N*FINE
    im=Image.new('L',(S,S),0); d=ImageDraw.Draw(im); c=S/2; u=S/200.    # 200 units across
    def P(pts): return [(c+x*u,c+y*u) for x,y in pts]
    def line(pts,w,closed=False):
        p=P(pts); p=p+[p[0],p[1]] if closed else p
        d.line(p,fill=255,width=round(w*u),joint='curve')
        for q in (p if not closed else []): r=w*u/2; d.ellipse((q[0]-r,q[1]-r,q[0]+r,q[1]+r),fill=255)
    # the wheel: teeth outside, a thin ring within
    T=16; pts=[]
    for i in range(T):
        for a,r in ((-.27,84),(-.19,94),(.19,94),(.27,84)):
            t=(i+a)/T*2*math.pi; pts.append((r*math.sin(t),-r*math.cos(t)))
        t0=(i+.27)/T*2*math.pi; t1=(i+.73)/T*2*math.pi
        for k in range(1,5): t=t0+(t1-t0)*k/5; pts.append((84*math.sin(t),-84*math.cos(t)))
    line(pts,2.6,True)
    r=73; d.ellipse((c-r*u,c-r*u,c+r*u,c+r*u),outline=255,width=round(1.3*u))
    # the mask: ears, cheeks, the long chin; left half and its mirror
    half=[(0,-27),(15,-31),(25,-38),(42,-63),(47,-34),(45,-10),(38,10),(25,28),(13,43),(6,53),(0,56)]
    line([(-x,y) for x,y in half[::-1]]+half,3.0)
    line([(31,-37),(40,-50),(42,-32)],1.5); line([(-31,-37),(-40,-50),(-42,-32)],1.5)
    def curve(p0,p1,p2,w0,w1,n=40):
        prev=None
        for i in range(n+1):
            t=i/n; x=(1-t)**2*p0[0]+2*t*(1-t)*p1[0]+t*t*p2[0]; y=(1-t)**2*p0[1]+2*t*(1-t)*p1[1]+t*t*p2[1]
            w=(w0+(w1-w0)*abs(2*t-1))*u/2; X,Y=c+x*u,c+y*u; d.ellipse((X-w,Y-w,X+w,Y+w),fill=255)
    for m in (1,-1):
        curve((m*12,7),(m*23,-7),(m*36,-11),4.6,1.0)            # the eyes, drawn long
        curve((m*14,11),(m*24,0),(m*34,-4),1.1,.6)
        curve((m*40,14),(m*30,15),(m*22,20),1.6,.5); curve((m*36,21),(m*28,22),(m*21,26),1.6,.5)   # its whiskers, as they are painted
        curve((m*3,44),(m*9,42),(m*14,36),1.3,.5)
    d.polygon(P([(0,-22),(4.2,-12),(0,-1),(-4.2,-12)]),fill=255)     # the flame on its brow
    for m in (1,-1): d.polygon(P([(m*8,-20),(m*10.5,-13),(m*8,-7),(m*6.2,-13)]),fill=255)
    d.polygon(P([(-5,42),(5,42),(0,47)]),fill=255)
    a=im.resize((N,N),Image.LANCZOS)
    out=Image.new('RGBA',(N,N),(0xF6,0xEF,0xE0,0)); out.putalpha(a); return out


def export(root: Path) -> list[Path]:
    folder = root / "apoc-ark/src/main/resources/assets/apoc_ark/textures/homecoming"
    folder.mkdir(parents=True, exist_ok=True)
    out = []
    for name, picture in (("ark", ark()), ("house", house())):
        out.append(folder / f"{name}.png")
        picture.save(out[-1], optimize=True)
    return out


if __name__ == "__main__":
    for name, picture in (("ark", ark()), ("house", house())):
        black = Image.new("RGBA", picture.size, (8, 7, 12, 255))
        black.alpha_composite(picture)
        black.convert("RGB").save(Path(sys.argv[1]) / f"homecoming_{name}.png")
