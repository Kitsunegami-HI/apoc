"""Draw the Yongan gazetteer. Pillow, NumPy and the OFL Ma Shan Zheng face (not distributed).
https://github.com/google/fonts/tree/main/ofl/mashanzheng
"""
import math
import os
from pathlib import Path
import random
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "apoc-instance/tools"))
import gametest_buildings
from riverside import LOTS, Shop

OUT = ROOT / "apoc-mystery/src/main/resources/assets/apoc_mystery/textures"
FONT = os.environ["YONGAN_BRUSH"]
r = random.Random(754)
npgen = np.random.default_rng(714)
N = 1152
ink, mid, light, red = 226, 165, 92, 250
wash=Image.new("L",(N,N))
d=ImageDraw.Draw(wash)


def brush(points, w=2, tone=ink, jitter=.6):
    # Taper the tip and vary pressure through the stroke.
    for a,b in zip(points,points[1:]):
        x,y=a
        dx,dy=b[0]-x,b[1]-y
        count=max(1,round(math.hypot(dx,dy)/3))
        prev=a
        for j in range(1,count+1):
            t=j/count
            p=(x+t*dx+r.uniform(-jitter,jitter),y+t*dy+r.uniform(-jitter,jitter))
            d.line([prev,p],fill=max(0,tone-r.randrange(18)),
                   width=max(1,round(w*(.46+.72*math.sin(t*2.8))*r.uniform(.7,1.3))))
            prev=p


def crag(x,y,w,h):
    top=[]
    for i in range(31):
        a=i/30
        k=(1-abs(a-.52)*1.95)**1.35 if a>.01 else 0
        top.append((x+w*(a-.5),y-h*k*(1+.08*math.sin(18*a))+r.uniform(-4,4)))
    shade=r.randrange(26,63)
    d.polygon(top,shade)
    brush(top,3,mid)
    for i in range(2,29):
        u,v=top[i]
        k=(y-v)*r.uniform(.45,.88)
        pts=[(u,v),(u-3,v+.18*k),(u-9,v+.38*k),(u-10,v+.60*k),(u-19,v+k)]
        brush(pts, r.choice([1,2,4]),r.randrange(75,145))
        if i%3==1:
            for j in range(9):
                u1=u+r.gauss(0,5)
                v1=v+r.gauss(0,3)
                d.ellipse((u1,v1,u1+3,v1+1),mid)


def pine(x,y,h):
    s=r.choice([-1,1])
    brush([(x,y),(x-2*s,y-h*.45),(x+2*s,y-h)],3,ink)
    for k in range(5):
        a,b=x+(-1)**k*s*h*(.32-.047*k),y-h*(.47+.12*k)
        brush([(x,b+4),(a,b-2)],2,ink)
        for j in range(24):
            u=a+r.gauss(0,h*.095)
            v=b+r.gauss(0,h*.034)
            d.ellipse((u,v,u+r.uniform(1,6),v+r.uniform(1,3)),r.randrange(110,235))


def stream(x,y,X,Y):
    horizontal=X-x>Y-y
    start,end=(x,X) if horizontal else (y,Y)
    banks=[]
    for v in ((y,Y) if horizontal else (x,X)):
        path=[]
        for a in range(start,end+1,3):
            b=v+2.6*math.sin(a*.052)+2.1*math.sin(a*.108)+r.uniform(-1,1)
            path.append((a,b) if horizontal else (b,a))
        banks.append(path)
    d.polygon(banks[0]+banks[1][::-1],31)
    for path in banks:
        brush(path,3,mid)
        for u,v in path[::5]:
            for _ in range(4):
                a,b=u+r.gauss(0,5),v+r.gauss(0,3)
                d.ellipse((a,b,a+r.randint(2,5),b+2),r.randint(83,172))
    for _ in range((X-x)*(Y-y)//290):
        a,b=r.randint(x,X-16),r.randint(y+5,Y-6)
        brush([(a,b),(a+5,b-1),(a+9,b+1),(a+16,b)],1,r.randrange(70,120),.27)
    # The river ends disappear behind reeds, with no direction or exit indicated.
    for u,v in [(x,y),(X,Y)]:
        for i in range(40):
            a,b=u+r.gauss(0,10),v+r.gauss(0,10)
            brush([(a,b),(a+r.randint(-6,6),b-r.randint(6,22))],2,r.randint(110,210))


def house(x,y,w,h,grand=False):
    x,y,w,h=x*8,y*8,w*4,h*4
    d.rectangle((x-w,y-h,x+w,y+h),10)
    for t in range(3):
        brush([(x-w-5,y+h+t*3),(x+w+5,y+h+t*3)],2,mid)
    for a in range(x-w,x+w+1,12):
        brush([(a,y),(a,y+h)],4,ink)
        if a<x+w-9:
            d.rectangle((a+2,y+h-19,a+10,y+h-6),mid)
            d.line((a+6,y+h-18,a+6,y+h-7),25)
    d.rectangle((x-7,y+h-20,x+7,y+h),ink)
    for k in range(2 if grand else 1):
        a,b=w+6-k*10,y-h-k*14
        roof=[(x-a-9,b+h-12),(x-a+1,b+h-10),(x-a+13,b),(x+a-13,b),
              (x+a-1,b+h-10),(x+a+9,b+h-12),(x+a-1,b+h-2),(x,b+h+7),(x-a+1,b+h-2)]
        d.polygon(roof,r.randrange(105,168))
        brush(roof+[roof[0]],3,ink)
        for i in range(-a+14,a-10,4):
            brush([(x+i,b+1),(x+i+i//6,b+h-abs(i)*.14)],1,r.choice([30,65,204]),.3)
        brush([(x-a+3,b-6),(x-a+9,b-1),(x+a-9,b-1),(x+a-3,b-6)],4,ink)
        brush([(x-a,b+h+2),(x,b+h+9),(x+a,b+h+2)],2,mid)
        if grand:
            for s in (-1,1):
                brush([(x+s*(a-10),b),(x+s*(a-14),b-8),(x+s*(a-18),b-7)],3,ink)


def layout():
    for i in range(34):
        x=32*i+r.randint(0,20)
        for y in (r.randint(57,102),r.randint(1112,1174)):
            crag(x,y,r.randint(95,190),r.randint(36,111))
        if i%2==0:
            for a in [r.randint(23,72),r.randint(1086,1140)]:
                crag(a,x+61,r.randint(75,135),r.randint(70,142))
    for x in (37,72,108):
        for a in (x*8-15,x*8+15):
            brush([(a+r.gauss(0,1.6),b) for b in range(108,1050,8)],2,light)
    for y in (32,68,85,98,122):
        for b in (y*8-9,y*8+9):
            brush([(a,b+r.gauss(0,1.3)) for a in range(113,1034,6)],1,light)
    stream(160,330,208,735)
    stream(110,288,1024,352)
    stream(110,704,1024,768)
    for x,y in [(40,92),(72,92),(108,92),(37,40),(90,40),(118,40)]:
        w=26 if x==72 else 14
        x,y=x*8,y*8
        d.rectangle((x-w,y-40,x+w,y+40),10)
        for i in range(-37,40,7):
            brush([(x-w,y+i),(x+w,y+i)],2,mid)
        for a in (x-w,x+w):
            brush([(a,y-42),(a,y+42)],4,ink)
            for b in (y-38,y,y+38):
                d.ellipse((a-4,b-4,a+4,b+4),ink)
    for x,y in [(19,49),(30,32),(17,82),(24,98),(31,117),(52,86),(93,84),
                (97,34),(113,32),(125,48),(122,86),(93,117),(51,118),(126,119)]:
        for i in range(4):
            pine(x*8+r.randint(-13,13),y*8+r.randint(0,16),r.randint(25,58))
    for i in range(105):
        x=r.choice([r.randint(66,130),r.randint(1024,1100)])
        y=r.randint(140,1034)
        if i%3==1:
            x,y=r.randint(84,1030),r.randint(1012,1060)
        if abs(x-576)>68:
            pine(x,y,r.randint(23,62))
    for lot in LOTS:
        s=Shop(*lot)
        house(*s.pos(0,5),*[(9,11),(11,9)][s.turn%2])
    house(72,21,20,12,True)
    house(72,44,22,16,True)
    for x in (68,76):
        for y in range(56,72,3):
            if (x,y)!=(76,71):
                brush([(8*x-17,8*y),(8*x+17,8*y)],5,mid)
    for x in range(53,93,3):
        if abs(x-72)>3:
            d.rectangle((8*x-6,603,8*x+6,618),mid,ink)
            brush([(8*x-9,602),(8*x+9,602)],4,ink)
    for x in (537,615):
        brush([(x,998),(x,1040)],7,ink)
    for y in (1000,1008):
        brush([(517,y-4),(532,y),(620,y),(635,y-4)],5,ink)
    # Vertical colophon and vermilion seal. No place names are baked into the base sheet.
    d.rectangle((31,68,108,467),5)
    for margin in [0,5]:
        d.rectangle((31+margin,68+margin,108-margin,467-margin),outline=ink,width=1 if margin else 3)
    for i,c in enumerate("永安村舆图"):
        d.text((69,114+i*63),c,font=ImageFont.truetype(FONT,61),anchor="mm",fill=249)
    d.text((1044,80),"北",font=ImageFont.truetype(FONT,52),anchor="mm",fill=231)
    brush([(1043,44),(1043,20)],3,ink)


def noise(scale):
    data=npgen.normal(128,27,(N//scale,N//scale)).clip(0,255).astype("uint8")
    return (np.asarray(Image.fromarray(data).resize((N,N),Image.Resampling.BICUBIC),float)-128)/27


def finish():
    y,x=np.mgrid[:N,:N]
    edge=np.minimum.reduce([x,y,N-1-x,N-1-y])+noise(10)*1.7+noise(2)*1.2
    fibers=noise(1)
    age=noise(135)*5+noise(33)*3+noise(8)*2+fibers*6
    for t in [(N//3,x),(2*N//3,x),(N//2,y)]:
        dist=t[1]-t[0]+noise(68)*.9
        age+=10*np.exp(-((dist-2)/2)**2)-16*np.exp(-((dist+2)/3)**2)
    age-=53*np.exp(-np.maximum(0,edge)/17)
    for i in range(58):
        a,b=r.randrange(N),r.randrange(N)
        radius=r.randint(4,69)
        dist=np.hypot(a-x,b-y)+noise(25)*2
        age-=r.uniform(3,13)*np.clip((radius-dist)*.5,0,1)
    stock=np.array([217,181,124])+age[:,:,None]
    arr=np.asarray(wash,float)
    rows=np.clip(np.rint(y+.47*noise(3)),0,N-1).astype(int)
    cols=np.clip(np.rint(x+.48*noise(3)),0,N-1).astype(int)
    pigment=arr[rows,cols]
    bleed=np.asarray(wash.filter(ImageFilter.GaussianBlur(1.4)),float)
    alpha=np.clip((pigment*.94+.23*bleed)*(1+.095*fibers)/255,0,1)[:,:,None]
    img=Image.fromarray((stock*(1-alpha)+np.array([44,34,23])*alpha).clip(0,255).astype("uint8"))
    stamp=ImageDraw.Draw(img)
    stamp.rectangle((46,398,92,444),outline="#943520",width=4)
    for i,c in enumerate("永安旧印"):
        stamp.text((59+20*(i%2),409+21*(i//2)),c,font=ImageFont.truetype(FONT,20),anchor="mm",fill="#913521")
    img.putalpha(Image.fromarray(np.clip((edge-5)*145,0,255).astype("uint8")))
    return img


def names():
    atlas=Image.new("RGBA",(1024,512))
    # Rows follow Landmark's saved order. Last five cells are the altered titles.
    labels="村口 永安戏楼 石桥 沈宅 染坊 祠堂 泥作坊 茶栈 南茶埠 慈佑娘娘庙 红门 十二龛 南街 后台 暗河 旧竹排 像后 归客堂 无此路 你的戏台 回不去的家 你的住处 待入册 恭迎新神归位".split()
    for i,text in enumerate(labels):
        mask=Image.new("L",(256,64))
        pen=ImageDraw.Draw(mask)
        font=ImageFont.truetype(FONT,min(53,242//len(text)))
        pen.text((128,30),text,font=font,anchor="mm",fill=255)
        halo=mask.filter(ImageFilter.MaxFilter(13)).filter(ImageFilter.GaussianBlur(3))
        tag=Image.new("RGBA",mask.size,(237,206,150))
        tag.putalpha(halo)
        tag.paste("#2c1e10" if i<17 else "#801a11",(0,0,256,64),mask)
        atlas.paste(tag,(256*(i%4),64*(i//4)))
    return atlas


def icon():
    pale,ink,teal,umber,red="#cfaa70","#3b2a1c","#705537","#624834","#983023"
    img=Image.new("RGBA",(32,32))
    d=ImageDraw.Draw(img)
    d.polygon([(2,7),(11,3),(20,6),(28,2),(30,24),(21,29),(12,26),(3,30)],pale,ink,2)
    d.polygon([(11,5),(19,8),(20,27),(12,24)],"#c69e66")
    d.line([(5,12),(11,9),(19,13),(27,9)],teal,3)
    d.line([(5,20),(12,15),(19,19),(26,15)],umber,1)
    d.rectangle((20,18,26,24),red)
    d.rectangle((22,20,24,22),outline=pale)
    return img


if __name__ == "__main__":
    for part in ("gui","item"):
        (OUT/part).mkdir(exist_ok=True,parents=True)
    layout()
    finish().save(OUT/"gui/village.png")
    names().save(OUT/"gui/names.png")
    icon().save(OUT/"item/guide.png")
