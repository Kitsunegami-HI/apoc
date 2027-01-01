"""Modular Ark furniture. The first cell indices match Furniture.java save IDs."""
from functools import partial
from pathlib import Path

import numpy as np

from . import few, stuff
from .bath import MATS, grains, lightbox
from .bridge import GOLD, NS, crest, belt, edge, finish, glow, panel, solid, trim, variants
from .export import assets, model_json
from .kits.barriers import prism
from .surface import Tone

MATERIALS = MATS | {name: finish(name, colour, kind) for name, colour, kind in (
    ('pearl', '#ede4d0', 'enamel'), ('sage', '#94ad89', 'cloth'), ('oat', '#f6e5c4', 'cloth'),
    ('wool', '#e3aa56', 'cloth'), ('teal', '#306064', 'cloth'), ('brick', '#ab5040', 'cloth'),
    ('darkoak', '#56372b', 'wood'), ('cane', '#c68f50', 'wood'), ('navy', '#253b54', 'cloth'),
    ('apricot', '#e57931', 'cloth'), ('sienna', '#8a4529', 'cloth'), ('honey', '#edb457', 'brass'),
    ('pine', '#3c653e', 'leaf'), ('lime', '#8ea643', 'leaf'), ('fruit', '#ffbb38', 'paint'),
    ('milk', '#fff9e7', 'enamel'))}

PIECES = (
    ('berth', 3, 3, 2, 0),
    ('window_seat', 3, 1, 1, 18),
    ('writing_desk', 2, 2, 1, 21),
    ('coat_locker', 1, 2, 1, 25),
    ('tile_stove', 2, 3, 1, 27),
    ('settee', 2, 1, 1, 33),
    ('wing_chair', 1, 2, 1, 35),
    ('ottoman', 1, 1, 1, 37),
    ('tea_table', 2, 1, 2, 38),
    ('floor_chair', 1, 1, 1, 42),
    ('valve_radio', 2, 2, 1, 43),
    ('orrery', 1, 2, 1, 47),
    ('plush_fox', 1, 1, 1, 49),
    ('book_wall', 2, 3, 1, 50),
    ('sideboard', 2, 1, 1, 56),
    ('citrus', 2, 3, 2, 58),
    ('cloud_window', 3, 3, 1, 70),
    ('shoji', 2, 2, 1, 79),
    ('reading_lamp', 1, 1, 1, 83),
    ('desk_stool', 1, 1, 1, 84),
    ('ivy', 2, 1, 1, 85),
    ('tea_set', 1, 1, 1, 87),
    ('pantry', 3, 3, 1, 88),
    ('olive_tree', 3, 5, 3, 97),
    ('star_chart', 3, 2, 1, 142),
    ('woven_rug', 3, 1, 3, 148),
    ('floor_light', 1, 2, 1, 157),
    ('telescope', 1, 2, 1, 159),
    ('breakfast', 2, 1, 1, 161),
    ('flower_vase', 1, 1, 1, 163),
    ('pendant', 1, 1, 1, 164),
    ('wall_sconce', 1, 2, 1, 165),
    ('crest_panel', 1, 1, 1, 167),
    ('tatami', 1, 1, 1, 168),
)
CHANGES = {'berth', 'writing_desk', 'tile_stove', 'settee', 'tea_table', 'valve_radio', 'orrery',
           'cloud_window', 'reading_lamp', 'floor_light', 'pendant', 'wall_sconce'}
ON = {'writing_desk', 'tile_stove', 'orrery', 'reading_lamp', 'floor_light', 'pendant', 'wall_sconce'}


def weave(p):
    d = edge(p)
    p.joint((abs(d - 1.5) < .54).astype(float), .13, .12)
    p.lift(.045 * np.sin(p.x * 2.4) * np.cos(p.y * 2.4))


def plaid(p):
    weave(p)
    x, y = p.x, p.y
    p.lay('#ffffff', .19 * (x % 8 < 4) + .18 * (y % 8 < 4), of='cloth')
    p.lay('#533929', .3 * ((x % 16 < 1) | (y % 16 < 1)), of='cloth')


def compass(p):
    weave(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r, a = np.hypot(x, y), np.arctan2(y, x)
    h = min(p.w, p.h) / 2
    d = edge(p)
    star = r < h * (.13 + .45 * np.maximum(np.cos(4 * a), 0) ** 4)
    p.lay('#245757', (abs(d - .19 * h) < h * .046) | (abs(x) + abs(y) < .45 * h), of='cloth')
    p.lay('#d8a356', star | (abs(d - h * .12) < max(h * .022, .62)), of='cloth')
    p.lay('#fff3d6', (star & (np.sin(a * 4) > 0)) | (r < .075 * h), of='cloth')


def chart(p):
    trim(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r, a = np.hypot(x, y), np.arctan2(y, x)
    k = min(p.h, p.w)
    p.lay(GOLD, (abs(r % (k * .115)) < .72) & (r < k * .46) |
          (abs(np.sin(a * 16)) < .27) & (r > .3 * k) & (r < .42 * k), of='brass')
    glow(p, (abs(x) + abs(y) < k * .14) | ((edge(p) > 5) & (np.cos(.6*x) * np.sin(y * 2.82) > .973)), '#ffd581')


def velvet(p):
    p.lift(.18 * np.cos(p.x * .8))
    p.lay('#ffdf9f', (abs(edge(p)-2) < .62) | (abs(p.y - p.h + 6) < 1.2), of='cloth')


def clouds(p, night=False):
    x, y = p.x * 96 / p.w, p.y * 96 / p.h
    p.fill(Tone(*(['#19233e', '#39557b', '#b08da4'] if night else ['#70a1cf', '#fac3ad', '#ffebc0'])),
           y / 96, of='glass')
    p.lay('#ffefbd', np.hypot(x-32, y-39) < 10, of='lamp')
    if night:
        glow(p, (np.sin(x*2.9) * np.cos(y*.7) > .985) & (y < 52), '#ffe9ae')
    palette = ('#516183', '#384b6d', '#243953') if night else ('#f6e6d3', '#d59f98', '#9d8397')
    for i, colour in enumerate(palette):
        cloud = np.cos(x*.28-i) * 2 + np.cos(x*.147 + i) * 5 + np.sin(x*.6)
        p.lay(colour, y > 54 + cloud + 9*i, of='glass')
    if night:
        p.lay('#99b2c5', .45 * (((x + .25*y) % 10 < .7) & ((y + x * 3) % 27 < 8)), of='glass')


def brass_cabinet(s, w, h, count=2):
    s.box((.5, 0, 2), (w-.5, 2, 15.7), 'darkoak', skip=('down',))
    s.box((.2, 2, 1.3), (w-.2, h-1.6, 15.8), 'cedar', on={'side': trim})
    s.box((0, h-1.6, .7), (w, h, 16), 'cane', on={'north': belt, 'up': grains})
    for i in range(count):
        x, r = .85 + i*w/count, (i+1)*w/count - .85
        s.box((x, 2.55, .82), (r, h-2.15, 1.3), 'pearl', on={'north': trim}, skip=('south',))
        mid = (x + r) / 2
        s.box((mid-2, h*.56, .22), (mid+2, h*.56+.94, .82), 'brass', skip=('south',))


def books(s, x, y, z, n=4, step=1.68):
    for j in range(n):
        h = 5 + (j * 3 + int(y)) % 4
        start = x + j * step
        s.box((start, y, z), (start + step - .06, y+h, z+4), ('jade','wine','indigo','cedar','mint')[j%5],
              on={'north': belt}, skip=('down',))


def lamp(s, x, y, z, on, height=11):
    s.cyl('y', (x, z), 3.5, y, y+1.1, 'bronze', 8, caps=(False, True))
    s.cyl('y', (x, z), .65, y+1.1, y+height-4, 'brass', 7)
    s.cyl('y', (x, z), 4.5, y+height-4.1, y+height, 'light' if on else 'oat',
          8, r2=3.25, lit=14 if on else 0)
    s.cyl('y', (x, z), 3.32, y+height, y+height+.52, 'brass', 8)


def pillow(s, x, y, z, mat='oat', w=6):
    prism(s, 'x', [(z, y), (z + 1, y + 5.4), (z+3.7, y+5.4), (z+3, y)], x, x+w,
          mat, on={0: compass}, skip=(3,))


def plant(s, x, y, z, flowers=False):
    s.cyl('y', (x, z), 2.5, y, y+4, 'porcelain' if flowers else 'jade', 8, r2=3.25, on=belt)
    s.cyl('y', (x, z), 3.32, y+4, y+4.65, 'brass', 8)
    for j in range(7):
        a = j * 2*np.pi / 7
        tip = (x + 3.65*np.cos(a), y+7+j%3, z+3.65*np.sin(a))
        s.tube([(x, y+4.61, z), tip], .58 if flowers else 1, 'pine' if j%2 else 'lime', sides=4)
        if flowers and j%2==0:
            u, v, t = tip
            s.box((u-1.15,v-.68,t-1), (u+1.15,v+1.27,t+1.24), 'milk')


def tea(s, x, y, z):
    s.cyl('y', (x, z), 2.75, y, y+3.4, 'mint', 8, r2=2.18, on=belt)
    s.cyl('y', (x, z), 1.94, y+3.4, y+4.2, 'honey', 8, r2=1.25)
    s.tube([(x+1.6,y+1,z), (x+4.4,y+3.6,z)], .69, 'jade', sides=6)
    s.tube([(x-1.65,y+1,z), (x-3.8,y+1.2,z), (x-4,y+4.2,z), (x-.88,y+3.7,z)], .34, 'brass', sides=5)
    for dx in (-3, 3):
        s.cyl('y', (x+dx, z-4.4), 1.45, y, y+1.97, 'ivory', 8, on=belt)
        s.cyl('y', (x+dx, z-4.4), 1.12, y+1.97, y+2.05, 'cedar', 8)


def bed(s, closed):
    s.box((.33, 0, 2.6), (47.67, 8.6, 31.95), 'cedar', on={'side': trim}, skip=('down',))
    s.box((2.2, .4, 2.21), (45.8, 1.36, 2.6), 'amber', lit=12, skip=('south',))
    for x in (2, 24.5):
        s.box((x, 1.7, 1.75), (x+21.42, 7.28, 2.6), 'pearl', on={'north': trim}, skip=('south',))
        s.box((x+8.2, 4, 1.02), (x+13, 5.22, 1.75), 'brass')
    s.box((.25, 8.6, 29.5), (47.75, 41, 31.86), 'cedar', on={'north': grains})
    s.box((2.8, 8.6, 4), (45.2, 10, 29.5), 'oat', on=weave)
    s.box((3, 10, 3.75), (33.5, 11.9, 29.38), 'sage', on=plaid)
    s.box((9, 11.9, 3.7), (16.5, 12.5, 29.28), 'wool', on=weave)
    for z in (6, 17):
        s.box((34, 10, z), (44, 13, z+9), 'oat', on={'up': weave})
    for x in (0,45.5):
        s.box((x, 8.6, 2), (x+2.5, 41, 29.5), 'pearl', on={'east': trim, 'west': trim})
        s.box((x+.1, 8.7, 1.4), (x+2.4, 40.8, 2), 'brass')
    s.box((0, 41, .35), (48, 47.4, 31.99), 'pearl', on={'north': trim, 'up': panel})
    s.box((18, 41.4, .12), (30, 47, .35), 'jade', on={'north': crest}, skip=('south',))
    s.box((27, 23, 24.4), (45, 24.3, 29.5), 'cane', on={'north': belt})
    books(s, 29, 24.3, 25, 4)
    lamp(s, 39.9, 24.3, 25.55, not closed)
    s.cyl('z', (14.5, 26), 10.45, 27.9, 29.5, 'brass', 12)
    s.cyl('z', (14.5, 26), 9.14, 27.54, 27.9, 'display', 12, cap=clouds, caps=(True, False), lit=9)
    if closed:
        for j in range(12):
            s.box((2.6+3.57*j, 8.55, .6+j%2*.48), (6.15+3.57*j, 41, 2.7), 'sage', on={'north': velvet})
    else:
        for mirror in (False,True):
            for j in range(3):
                x = 2.65+j*2.1
                def u(a):
                    return 48-a if mirror else a
                profile = [(u(x),40.9),(u(x+2),40.9),(u(4.4+j*.9),22),(u(6.25+j*1.4),8.7),
                           (u(4.95+j*1.4),8.7),(u(3.54+j*.9),22)]
                for a in (0,1):
                    lo, hi = .45 + j*.21, 2.91 - j*.12
                    if not a:
                        path=[profile[0],profile[1],profile[2],profile[5]]
                    else:
                        path=[profile[5],profile[2],profile[3],profile[4]]
                    prism(s,'z',path,lo,hi,'sage',end_on=velvet,skip=(2,) if not a else (0,))
            x=3 if not mirror else 41
            s.box((x,20.8,.06),(x+4,23.5,3.04),'brass',on={'north': crest})


def stove(p, on):
    p.fill('#252128', of='iron')
    trim(p)
    x, y = p.x-p.w/2, p.h-3-p.y
    if on:
        h = 7 + np.sin(x*.97)*3 + np.sin(x*1.86)*2.1 - abs(x)*.22
        glow(p, (y>0)&(y<h)&(edge(p)>3.6), '#fb6927')
        glow(p, (y>0)&(y<h*.65)&(edge(p)>4.6), '#ffcd57')
        glow(p, (y>1)&(y<h*.4)&(abs(x)<6), '#fff5b5')


def seats(s, name, on):
    if name == 'window_seat':
        brass_cabinet(s, 48, 6, 3)
        for j in range(3):
            s.box((.18+j*16,6,1), (15.82+j*16,9.2,15.75),'sage',on=weave,skip=('down',))
        s.box((.22,9.2,13.4),(47.78,13.9,15.83),'sage',on=weave)
        pillow(s,5,9.2,9.45)
        pillow(s,34,9.2,9.45,'teal')
    if name in ('settee','wing_chair'):
        w = 32 if name == 'settee' else 16
        h = 15.92 if w==32 else 20.4
        fabric='teal' if on or w==16 else 'brick'
        s.box((1,0,2),(w-1,2.45,15),'darkoak',on={'north':belt},skip=('down',))
        s.box((.35,2.45,.72),(w-.35,5.7,15.7),fabric,on=weave)
        for x in (.3,w-3.3):
            s.box((x,5.7,.48),(x+3,11.6,15.81),fabric,on=weave)
            if w==16:
                s.box((x+.25,11.6,9.8),(x+2.85,19.4,15.55),'teal',on=weave)
        for j in range(w//16):
            a=(w-6.8)/(w//16)
            x=3.4+j*a
            s.box((x,5.7,.5),(x+a-.1,9.1,11.87),fabric,on=weave)
            prism(s, 'x', [(12,5.7),(10.7,h),(15.6,h),(15.6,5.7)],x,x+a-.09,fabric,
                  on={0:compass if w==16 else weave})
        if w==32:
            pillow(s,20.4,9.1,7,'oat',7)
            pillow(s,14.3,9.1,7.4,'teal',5.8)
            s.box((4,9.1,.37),(11.7,9.6,10.4),'wool',on=plaid)
            s.box((4.08,3.4,.04),(11.62,9.6,.37),'wool',on={'north':plaid})
    if name in ('ottoman','desk_stool','floor_chair'):
        h=4 if name=='floor_chair' else 9
        for x in (2,12):
            for z in (2,12):
                s.box((x,0,z),(x+2,h-3,z+2),'cedar',skip=('down',))
        s.box((1,h-3,1),(15,h-2,15),'brass',on={'north':belt})
        s.box((1,h-2,.8),(15,h,14.9),'wool' if name=='ottoman' else 'sage',on=plaid if name=='ottoman' else weave)
        if name=='floor_chair':
            for x in (1.2,5,9,12.9):
                s.box((x,4,13),(x+1.85,12,14.95),'darkoak')
            s.box((1,12,12.6),(15,13.3,15.4),'cane',on={'north':belt})
            pillow(s,4.4,4,8.9,'oat',7)


def furniture(s, name, on):
    box, cyl = s.box, s.cyl
    if name == 'berth':
        bed(s, on)
    elif name in ('window_seat','settee','wing_chair','ottoman','floor_chair','desk_stool'):
        seats(s, name, on)
    elif name == 'writing_desk':
        for z in (2.5,12):
            box((1,0,z),(3.4,12,z+2.3),'cedar')
        box((21,0,2),(31.3,12,15),'pearl',on={'north':trim})
        for y in (2.2,5.8,9.4):
            box((24,y,1.42),(28,y+1,2),'brass')
        box((.25,12,.8),(31.75,14.2,15.85),'cane',on={'north':belt,'up':grains})
        box((1,14.2,13.6),(31,31,15.64),'darkoak',on={'north':trim})
        for j,x in enumerate((3,12,21)):
            box((x,19+j%2*2,13.16),(x+7.3,25.3+j%2*2,13.6),'porcelain',on={'north':partial(clouds,night=j==1)})
            box((x+2.85,24.65+j%2*2,12.94),(x+4.5,25.95+j%2*2,13.16),'brass')
        lamp(s,6.2,14.2,8.1,on)
        box((12,14.2,3),(21,14.8,10),'jade',on={'up':trim})
        box((12.5,14.8,3.5),(20.5,15.05,9.5),'linen')
        plant(s,26.2,14.2,7,True)
    elif name=='coat_locker':
        box((1,0,3),(15,1.36,15.7),'beam')
        box((1,1.36,13.6),(15,31.3,15.6),'cedar',on={'north':grains})
        for x in (.3,13.6):
            box((x,1.36,2.8),(x+2,30,13.6),'ivory',on={'north':belt})
        box((.13,30,2.5),(15.87,31.9,13.59),'brass')
        box((2.32,24.65,3),(13.58,30,5),'pearl',on={'north':crest})
        box((2.36,5.31,1.7),(13.55,7.6,13.5),'sage',on=weave)
        for x in (5,10):
            box((x-1.58,1.36,3),(x+1.58,3.05,10),'oat',on={'north':belt})
            cyl('z',(x,22),.79,10.5,13.6,'brass')
        box((3.35,10.6,9.1),(6.48,22.6,10.5),'teal',on=plaid)
        s.tube([(8,14,10.6),(10,22,11.15),(12.7,14,10.6)],.29,'darkoak',sides=4)
        box((7.45,9.95,8.35),(13.25,15.4,12.2),'sienna',on={'north':trim})
    elif name=='tile_stove':
        box((.35,0,1.78),(31.65,2.1,15.84),'stone',on={'north':belt})
        prism(s,'y',[(2,5),(5,2.5),(27,2.5),(30,5),(30,15.65),(2,15.65)],2.1,25,'pearl',on={1:panel})
        box((7,5,2),(25,19.9,2.5),'brass',on={'north':trim})
        box((8,6,1.53),(24,18.9,2),'dark',on={'north':partial(stove,on=on)},lit=14 if on else 0)
        box((1.5,21.3,2.26),(30.5,23,15.83),'jade',on={'north':belt})
        box((.26,25,1.2),(31.74,27.3,15.9),'cedar',on={'north':belt})
        for x in (5,27):
            cyl('y',(x,1.12),.57,2.1,8.7,'brass')
        cyl('x',(8.6,.95),.6,4,28,'brass')
        cyl('y',(17,11),3.25,27.3,46,'bronze',10)
        for y in (29,39,46):
            cyl('y',(17,11),3.9,y,y+1.34,'brass',10)
        plant(s,6,27.3,8)
        cyl('y',(25.9,7),4.1,27.3,32,'teal',10,r2=3)
        cyl('y',(25.9,7),2.9,32,33,'honey')
        s.tube([(23.4,31,7),(23.6,35,7),(28.4,35,7),(28.5,31,7)],.43,'brass')
    elif name == 'tea_table':
        cyl('y',(16,16),12,0,1.4,'beam',8)
        cyl('y',(16,16),10.5,1.4,6.5,'cedar',8,on=grains)
        cyl('y',(16,16),15.6,6.5,7.45,'brass',8)
        cyl('y',(16,16),15.66,7.45,9,'cane',8,cap=trim)
        if on:
            box((8,9,8),(24,9.46,24),'jade',on={'up':chart})
            for j in range(6):
                x,z=10.5+5*(j%3),11+(j//3)*10
                cyl('y',(x,z),1.5,9.46,10.7,'brass' if j>2 else 'oat',6)
        else:
            tea(s,18,9,17)
            for z in (12,17):
                box((8,9,z),(12,11.1,z+4),'wool',on={'up':compass})
    elif name=='valve_radio':
        brass_cabinet(s,32,15)
        box((2,15,4),(16,24.9,13),'beam',on={'north':trim})
        box((3,19,3.47),(15,24,4),'amber' if on else 'cedar',on={'north':lightbox if on else grains},lit=12 if on else 0)
        for x in (4.5,13.5):
            cyl('z',(x,17),1.02,3,4,'brass')
        books(s,16.7,15,7,3)
        plant(s,26,15,9)
    elif name=='orrery':
        cyl('y',(8,8),7.7,0,2,'bronze',8)
        cyl('y',(8,8),6,2,11,'darkoak',8,r2=5,on=trim)
        cyl('y',(8,8),6.3,11,12.7,'brass',8)
        cyl('y',(8,8),.7,12.7,21.7,'bronze')
        cyl('y',(8,8),3.3,19.4,24.63,'amber' if on else 'honey',9,lit=14 if on else 0)
        for j in (-1,1):
            points=[(8 + np.cos(t)*7.54,22 + np.sin(t)*3.8 + j*np.cos(t)*4.23,8 + j*np.sin(t)*5)
                    for t in np.linspace(0,2*np.pi,13)]
            s.tube(points,.23,'brass',sides=4,ends=False)
            for n in (2,8):
                x,y,z=points[n]
                cyl('y',(x,z),1.68,y-1.42,y+1.42,'visor' if j<0 else 'honey',7)
    elif name=='plush_fox':
        box((4,1,6),(12,7.5,13),'apricot',on=weave)
        box((2.5,5.8,2.45),(13.5,12.5,10),'apricot',on=weave)
        for x in (3.15,10.13):
            box((x,12.5,5),(x+2.73,14.8,8),'sienna')
            box((x+.45,12.55,4.53),(x+2.28,14,5),'oat')
            box((x+.32,8.6,2.03),(x+2.46,9.33,2.45),'coal')
            box((x,.2,2.75),(x+2.62,3.12,7.1),'sienna')
        box((2.95,5.48,1.62),(13.05,8.22,4.6),'oat')
        box((7,7.46,1.03),(9,8.56,2),'coal')
        box((11.5,1.1,6.37),(15.6,5.23,14.76),'apricot')
        box((11.72,1.23,3.37),(15.49,5.1,6.37),'linen')
    elif name=='book_wall':
        box((.25,0,9.7),(31.75,47.9,16),'darkoak',on={'north':grains})
        for y in (0,10,20,30,40):
            box((.12,y,1.8),(31.88,y+1.45,9.7),'cedar',on={'north':belt})
            if y<40:
                books(s,3,y+1.45,4.8,6,1.98)
                books(s,17,y+1.45,4.63,6,1.94)
        for x in (.1,29.66):
            box((x,1.55,1.4),(x+2.24,41.5,9.66),'beam',on={'north':trim})
        box((.05,41.5,1.07),(31.95,47.8,9.64),'beam',on={'north':crest})
        box((4,40.8,1.15),(28,41.47,1.74),'light',lit=13)
    elif name=='sideboard':
        brass_cabinet(s,32,16)
    elif name in ('citrus','olive_tree'):
        large = name=='olive_tree'
        c = 24 if large else 16
        cyl('y',(c,c),c*.66,0,12.82,'pearl',8,r2=c*.83,on=trim)
        cyl('y',(c,c),c*.9,12.82,14,'brass',8)
        cyl('y',(c,c),c*.78,14,14.4,'moss',8,caps=(False,True))
        if large:
            for j in range(7):
                a=2.37*j
                x,z=c+12*np.cos(a),c+12*np.sin(a)
                s.tube([(x,14.35,z),(c+6*np.cos(a),18,c+6*np.sin(a)),(c-1,30,c+1)],1.31,'beam',sides=6)
                box((x-4,14.29,z-4),(x+4,17+j%3,z+4),'pine' if j%2 else 'lime',on=foliage,loose=True)
                cyl('y',(x,z),1.42,16.91+j%3,18.23+j%3,'milk',6)
        h=51 if large else 32
        s.tube([(c,14,c),(c-1,h*.67,c+1),(c+2,h,c)],c*.124,'beam',sides=7)
        rng=np.random.default_rng(1446 if large else 2629)
        for j in range(24 if large else 8):
            a=2.37*j
            x,z=c+c*.51*np.cos(a),c+c*.51*np.sin(a)
            top=h + (j%3)*c*.27
            if large:
                top += 4.51*np.sin(j*2) + .054*j - (6 if j>14 else 0)
                if j>14:
                    x,z=c+c*.26*np.cos(a),c+c*.26*np.sin(a)
            r=c*rng.uniform(.29,.43)
            if j<6:
                s.tube([(c,h*.74,c),(x,top,z)],1.18,'cedar',sides=5)
            box((x-r,top-r*.6,z-r),(x+r,top+r*.66,z+r),'lime' if j%3 else 'pine',on=foliage,loose=True)
            if large and j < 8:
                low=top-r*.6-4.74
                x,z=x+.21,z-.44
                cyl('y',(x,z),.23,low+1,top,'brass',5)
                cyl('y',(x,z),1.7,low-1.4,low+1.52,'light',6,lit=13)
                cyl('y',(x,z),1.82,low+1.52,low+2.1,'honey',6,r2=1.32)
            if not large:
                box((x-1.5,top-r*.54,z-r-1),(x+1.5,top-r*.54+3,z-r+1.86),'fruit')
        box((c-6,h+c*.38,c-6.28),(c+6,h+c*.95,c+6),'lime',on=foliage)
    elif name=='cloud_window':
        box((0,0,13),(48,48,15.92),'darkoak',on={'north':grains})
        prism(s,'z',[(.33,11),(11,.33),(37,.33),(47.67,11),(47.67,37),(37,47.67),(11,47.67),(.33,37)],
              11.7,13,'pearl',end_on=trim)
        prism(s,'z',[(2,12),(12,2),(36,2),(46,12),(46,36),(36,46),(12,46),(2,36)],
              10.7,11.7,'brass')
        prism(s,'z',[(3.4,12.5),(12.5,3.4),(35.5,3.4),(44.6,12.5),(44.6,35.5),(35.5,44.6),(12.5,44.6),(3.4,35.5)],
              10.4,10.7,'display',end_on=partial(clouds,night=on))
        if not on:
            for x in (14,32.8):
                box((x,2.9,9.68),(x+1.2,45,10.4),'brass')
        else:
            for x in (0,43):
                box((x,1,7.8),(x+5,47,10.24),'wine',on={'north':velvet})
    elif name=='shoji':
        box((.1,0,13.5),(31.9,32,15.96),'beam',on={'north':lightbox},lit=10)
        for x in (.17,15.25,30.2):
            box((x,0,12.7),(x+1.48,32,13.5),'cedar')
        box((1.7,0,12.86),(15.22,6,13.5),'cedar',on={'north':trim})
        box((16.78,0,12.86),(30.16,6,13.5),'cedar',on={'north':trim})
    elif name in ('reading_lamp','floor_light'):
        lamp(s,8,0,8,on,13.5 if name=='reading_lamp' else 27.4)
    elif name=='ivy':
        box((0,11,9),(32,12,15.93),'cedar',on={'north':belt})
        for x in (4,12,20,28):
            box((x-3.5,12,10),(x+3.5,15.4,15.6),'jade',on={'north':trim})
            for j in range(3):
                y = 9.46-3.1*j + np.sin(x)*j
                u=x+j*.42
                box((u-1.73,y,6-j*.17),(u+1.73,y+3.67,9.93-j*.19),'pine' if j==1 else 'lime',on=foliage)
    elif name=='tea_set':
        box((1,0,1),(15,1,14.8),'cedar',on={'up':trim})
        tea(s,8,1,9)
    elif name=='pantry':
        brass_cabinet(s,48,15,3)
        box((.52,15,13.5),(47.48,47,15.93),'cedar',on={'north':grains})
        box((.66,30,5),(47.34,31.36,13.5),'darkoak',on={'north':belt})
        box((1.5,29,6),(46.5,30,7.27),'light',lit=12)
        tea(s,12,15,9)
        plant(s,40,15,7,True)
        for x in (6,19,32):
            box((x-5.6,31.36,5),(x+5.6,46,13.48),'pearl',on={'north':trim})
            box((x-1,34,4.36),(x+1,35.2,5),'brass')
        for x in (5,14,23,32,41):
            cyl('z',(x,24),3.2,11.8,13.5,'honey',10,cap=panel)
            box((x-.58,26,12.12),(x+.58,29.6,12.98),'bronze')
        box((0,46,4.45),(48,47.97,13.49),'beam',on={'north':belt})
    elif name=='star_chart':
        box((.05,0,13.5),(47.95,32,15.85),'brass',on={'north':trim})
        box((1.45,1.45,13.17),(46.55,30.55,13.5),'navy',on={'north':chart},lit=10)
    elif name=='woven_rug':
        box((.36,0,.36),(47.64,.78,47.64),'oat',on={'up':compass},skip=('down',))
    elif name=='telescope':
        for j in range(3):
            a=j*2*np.pi/3
            s.tube([(8+6.25*np.cos(a),.6,8+6.25*np.sin(a)),(8,18,8)],.72,'brass',sides=6)
        cyl('y',(8,8),1.4,17,23,'bronze')
        s.tube([(8,18.65,14.6),(8,26.2,2.35)],1.89,'honey',sides=8)
        s.tube([(8,24.8,4.64),(8,26.48,1.91)],2.34,'bronze',sides=8)
    elif name=='breakfast':
        for x in (2,27):
            for z in (2,11):
                box((x,0,z),(x+3,11.73,z+3),'cedar')
        box((.1,11.73,.1),(31.9,13.46,15.9),'cane',on={'north':belt,'up':grains})
        box((11,13.46,.3),(21,13.69,15.7),'teal',on={'up':compass})
        for x in (6,26):
            cyl('y',(x,8),4.9,13.46,14,'ivory',10)
            cyl('y',(x,8),3.4,14,15.93,'wool',7,r2=2.61)
    elif name=='pendant':
        cyl('y',(8,8),3.7,14.4,16,'bronze',10,r2=4.4)
        cyl('y',(8,8),.9,11.9,14.4,'honey',8)
        cyl('y',(8,8),5.6,10.8,11.9,'brass',10,r2=3.8)
        mat = 'light' if on else 'oat'
        cyl('y',(8,8),6.35,7.3,10.8,mat,10,r2=5.4,lit=15 if on else 0)
        cyl('y',(8,8),6.54,6.5,7.3,'brass',10)
        cyl('y',(8,8),3.5,2,6.5,mat,10,r2=6.35,lit=15 if on else 0)
        cyl('y',(8,8),2.3,1,2,'honey',10,r2=3.58)
        for j in range(5):
            angle=j*2*np.pi/5
            s.tube([(8+r*np.sin(angle),y,8+r*np.cos(angle)) for r,y in ((3.4,1.9),(6.37,6.59),(6.39,7.23),(5.6,11))],
                   .2,'honey',sides=5)
    elif name=='wall_sconce':
        box((5,.4,14.2),(11,31.6,15.94),'beam',on={'north':crest})
        box((7,3.1,10),(9,29,14.2),'bronze')
        for y in (4,25):
            cyl('y',(8,11),3.59,y,y+2.6,'brass',8)
        cyl('y',(8,11),3.2,6.6,25,'light' if on else 'oat',8,lit=14 if on else 0)
        for x in (5.54,10.46):
            box((x-.29,6.6,8.28),(x+.29,25,9.11),'brass')
    elif name=='crest_panel':
        box((0,0,0),(16,16,16),'pearl',on={'north':crest,'south':crest,'east':trim,'west':trim,'up':panel})
    elif name=='tatami':
        box((0,0,0),(16,16,16),'cane',on={k:belt for k in ('north','east','west','south')},skip=('up',))
        box((0,15.83,0),(16,16,16),'sage',on={'up':weave},skip=('north','south','east','west','down'))
    elif name=='flower_vase':
        plant(s,8,0,8,True)
    else:
        raise ValueError(name)


def foliage(p):
    v = p.cloud(4,'sprigs')
    p.lay('#507536', v < .36, of='leaf')
    p.lay('#bacc55', v > .67, of='leaf')
    p.lift((v-.5)*.28,flat=True)


def export(root: Path):
    a=assets(root,'ark','apoc_ark')
    out=[]
    parts={}
    def write(path,data):
        target=a/(path+'.json')
        target.write_text(model_json(data),encoding='utf-8')
        out.append(target)

    for name,w,h,d,start in PIECES:
        main={}
        pivot=(d-1)*w+w//2
        for on in ((False,True) if name in CHANGES else (False,)):
            s=solid('home_'+name+('_on' if on else ''))
            furniture(s,name,on)
            few.fresh()
            s.bake(MATERIALS.__getitem__)
            s.square()
            path=a/'textures/block'/(s.name+'.png')
            few.save(s.sheet,path)
            out.extend([path,*stuff.write(path,s.maps)])
            models=s.models(NS+s.name,(w,h,d))
            for i in range(w*h*d):
                part=s.name+'_'+str(i)
                model=models.get((i%w,i//(w*d),i//w%d),{'textures':{'particle':NS+s.name}})
                write('models/block/'+part,model)
                key=('active='+str(on).lower()+',') if name in CHANGES else ''
                parts.update(variants(part,f'cell={start+i},'+key))
                if i==pivot:
                    main.update(variants(part,key))
            if on == (name in ON):
                item=s.models(NS+s.name,free=True)[0,0,0]
                for q in item['quads']:
                    for point in q['points']:
                        for axis,n in enumerate((w,h,d)):
                            point[axis]-=8*(n-1)
                scale=.76/max(w,h,d)
                item['display']={k:{'rotation':r,'scale':[scale*factor]*3} for k,r,factor in (
                    ('gui',[28,215,0],1),('ground',[0,0,0],.4),('fixed',[0,0,0],.8),
                    ('firstperson_righthand',[0,45,0],.55),('thirdperson_righthand',[75,45,0],.55))}
                write('models/item/'+name,item)
        write('blockstates/'+name,{'variants':main})
    write('blockstates/furniture_part',{'variants':parts})
    return out
