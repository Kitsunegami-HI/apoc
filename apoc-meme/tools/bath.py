"""Regenerate the bathtub's models and sprites. Run with Python 3 and Pillow."""
import json
from pathlib import Path
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/apoc_meme'

def write(path, obj):
    file = root / path
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_bytes((json.dumps(obj, separators=(',', ':')) + '\n').encode())

def save(path, image):
    file = root / 'textures' / (path + '.png')
    file.parent.mkdir(parents=True, exist_ok=True)
    image.save(file)

atlas = Image.new('RGB', (64,64))
d = ImageDraw.Draw(atlas)
materials = ['fafffb','e1eeec','adcbce','428884','235965','163d4c','ffd481','c28a46',
             '7a5337','fff5ce','ec8b83','89bbe3','62c7b8','86ded2','aacdc8','668e97']
for i, color in enumerate(materials):
    x,y = i % 4 * 16, i // 4 * 16
    d.rectangle((x,y,x+15,y+15),'#'+color)
    if i in (0,1,2,3,4,6,7,12):
        c = tuple(int(color[j:j+2],16) for j in (0,2,4))
        for j in range(16):
            k = 6 if j<2 else -7 if j>12 else 0
            d.line((x,y+j,x+15,y+j),tuple(max(0,min(255,v+k)) for v in c))
save('block/porcelain', atlas)

def tile(i):
    x,y = (i%4)*4, (i//4)*4
    return [x,y,x+4,y+4]

halves = {'head':[], 'foot':[]}
whole = []

def box(x,y,z,X,Y,Z,side,top=None,bottom=None):
    faces = {}
    for name in ('up','down','north','east','south','west'):
        mat = top if name=='up' else bottom if name=='down' else side
        faces[name] = {'texture':'#body','uv':tile(side if mat is None else mat)}
    whole.append({'from':[x,y,z-8], 'to':[X,Y,Z-8], 'faces':faces})
    for part, offset in [('head',0), ('foot',16)]:
        a,b = max(z,offset), min(Z,offset+16)
        if b<=a: continue
        ends = dict(faces)
        if a>z: ends.pop('north')
        if b<Z: ends.pop('south')
        halves[part].append({'from':[x,y,a-offset],'to':[X,Y,b-offset],'faces':ends})

# Claw feet, glazed porcelain shell with a dark enamel inset and brass ribbons.
for x in [1.5,12]:
    for z in [2,27]:
        box(x,0,z,x+2.5,.75,z+3,8,7)
        box(x+.25,.75,z+.25,x+2.25,2.5,z+2.75,7,6)
box(1,2,1,15,3.5,31,2,1,15)
box(.75,2.7,.75,15.25,3.55,31.25,7,6)
box(1.6,3.55,1.6,14.4,3.62,30.4,2,1)
for x in [.5,14]:
    box(x,3.55,.5,x+1.5,11,31.5,1,0)
for z in [.5,30]:
    box(2,3.55,z,14,11,z+1.5,1,0)
for x in [.36,15.5]:
    box(x,4.2,1,x+.14,8.6,31,4,3)
    box(x-.03,4.15,1,x+.17,4.65,31,7,6)
    box(x-.03,8.35,1,x+.17,8.8,31,6,9)
    for k in range(28):
        y=5.4+[0,.4,.8,.8,.4,0,-.4,-.4][k%8]
        box(x-.06,y,k+2,x+.2,y+.62,k+3,12 if k%8!=2 else 13)
    for z in [3,10,19,27]:
        box(x-.07,7,z,x+.22,7.6,z+.6,9)
for z in [.35,31.5]:
    box(1,4.2,z,15,8.6,z+.15,4,3)
    for y in [4.15,8.35]:
        box(1,y,z-.02,15,y+.45,z+.17,6)
    for i in range(5):
        a = abs(i-2)
        box(6.25+i*.7,5+a*.45,z-.04,6.95+i*.7,7.8-a*.45,z+.21,6 if a else 9)
for x in [0,13.75]:
    box(x,10.65,.5,x+2.25,12,31.5,1,0,2)
for z in [0,29.75]:
    box(2.25,10.65,z,13.75,12,z+2.25,1,0,2)
# Padded head rest, drain and the two tap handles at the foot.
box(3,9,1.95,13,11.6,3.5,3,12)
box(3.5,11.6,.7,12.5,12.65,3.2,12,13)
box(4,12.65,1.2,12,13,2.7,13)
box(6.5,3.62,25,9.5,3.72,28,15,5)
box(7,3.72,25.5,9,3.78,27.5,2,15)
for x,c in [(4,10),(10.5,11)]:
    box(x,12,30,x+1.5,12.65,31.5,7,6)
    box(x+.4,12.65,30.4,x+1.1,13.35,31.1,8)
    box(x-.35,13.35,30.25,x+1.85,13.95,31.25,6,c)
box(7,12,29.9,9,12.5,31.8,7,6)
box(7.4,12.5,30.2,8.6,15.8,31.4,6,9)
box(7.4,14.65,26.6,8.6,15.8,30.2,6,9)
box(7.35,13.8,26.55,8.65,14.65,27.85,7,6,5)

def model(elements):
    return {'parent':'minecraft:block/block','textures':{'particle':'#body','body':'apoc_meme:block/porcelain'},
            'elements':elements}
states={}
for part, elements in halves.items():
    write('models/block/bathtub_'+part+'.json',model(elements))
    for n, direction in enumerate(['north','east','south','west']):
        states['facing='+direction+',part='+part]={'model':'apoc_meme:block/bathtub_'+part,'y':90*n}
write('blockstates/bathtub.json',{'variants':states})
item=model(whole)
item['display']={key:{'rotation':rotation,'translation':[0,0,0],'scale':[size]*3} for key,rotation,size in [
    ('gui',[30,145,0],.46),('ground',[0,0,0],.28),('fixed',[0,90,0],.45),
    ('firstperson_righthand',[10,140,0],.3),('thirdperson_righthand',[70,30,0],.28)]}
write('models/item/bathtub.json',item)
for bottle in ['bathwater', 'cat_bathwater', 'companion_bathwater']:
    write(f'models/item/{bottle}.json',{'parent':'minecraft:item/generated','textures':{
        'layer0':'minecraft:item/potion_overlay','layer1':'minecraft:item/potion'}})
write('particles/pink_bubble.json',{'textures':['apoc_meme:pink_bubble']})
bubble=Image.new('RGBA',(16,16))
pen=ImageDraw.Draw(bubble)
pen.ellipse((1,1,14,14),'#ff7fc535','#ff79bbe0',2)
pen.arc((2,2,13,13),195,315,'#ffd8f3ff')
pen.rectangle((4,4,5,5),'white')
pen.line((7,3,8,3),'white')
pen.arc((3,3,12,12),18,75,'#ffbeeaff')
save('particle/pink_bubble',bubble)
water=Image.new('RGBA',(32,64),'#fafafaee')
pen=ImageDraw.Draw(water)
for x,y,length in [(2,7,4),(6,8,2),(25,5,3),(24,17,4),(2,23,2),(5,24,3),
                   (12,36,4),(18,37,2),(25,43,3),(6,51,4),(3,52,2),(21,57,3)]:
    pen.line((x,y,x+length,y),'#e3e7ebdf')
    pen.line((x+1,y+1,x+length+1,y+1),'#ffffffff')
save('block/surface',water)
