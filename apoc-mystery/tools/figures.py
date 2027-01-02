from PIL import Image, ImageDraw, ImageColor
from pathlib import Path
import json,random,math
root=Path(__file__).resolve().parent
geo=root.parent/'src/main/resources/assets/apoc_mystery'
for sub in ('geo','textures/entity'):(geo/sub).mkdir(exist_ok=True,parents=True)
gold='eab153'; brass='a45b2e'; red='ad2830'; scarlet='dd3a34'; pearl='ffebbc'; jade='449e93'; cord='642033'; ink='211e2c';warm='864c36'
def rgb(s):return ImageColor.getrgb('#'+s)
def tint(s,v):return tuple(min(255,max(0,x+int(v))) for x in rgb(s))
def tile(c,w,h,k):
 global atx,aty,row
 if (c,w,h,k) in cache:return cache[c,w,h,k]
 im=Image.new('RGBA',(w,h));d=ImageDraw.Draw(im);r=random.Random(str((c,w,h,k)))
 def rect(a,b,x,y,s):d.rectangle((a,b,x,y),fill=rgb(s))
 def dot(x,y,s):d.point((x,y),fill=rgb(s))
 def line(arr,s,l=1):d.line(arr,fill=rgb(s),width=l)
 def flower(x,y,z):
  for dx,dy in [(1,0),(-1,0),(0,1),(0,-1)]:
   rect(x+dx*z-1,y+dy*z-1,x+dx*z+1,y+dy*z+1,pearl if not god else gold)
  rect(x-1,y-1,x+1,y+1,scarlet if not god else pearl)
 if k not in ('eyeL','eyeR','mouth','lid'):
  for x in range(w):
   fl=r.choice([-7,-3,0,5,8]) if k in ('pleat','hair','straw','paper') else 0
   for y in range(h):
    v=fl+r.choice([-2,-1,0,0,1,3])+5-y*9/h
    if x==0 or y==0:v+=6
    if x==w-1 or y==h-1:v-=9
    if k=='hair': v+=12 if h*.26<y<h*.44 and (x//3)%3 else 0
    if k=='pleat':v+=(-16,-14,-2,6,4,2,1)[x%7]
    if k=='straw':v+=((x//2+y//2)%2)*15
    if k=='wood':v+=(-8,3,5,-5,2)[y%5]
    if k=='paper':v-=14 if x%6==0 or y in (2,h-3) else 0
    im.putpixel((x,y),tint(c,v)+(255,))
 if k in ('eyeL','eyeR'):
  if pa:
   line([(1,5),(6,3),(12,2)],'756258',2)
   line([(4,4),(9,2),(12,2)],'b39c82',1)
   line([(2,10),(5,9),(10,9),(12,10)],'463134')
   line([(3,12),(7,13),(11,12)],'9b6046')
   rect(6,9,9,11,'342228');dot(7,9,'dcc093')
  else:
   if god:line([(1,7),(5,10),(13,10)],'c15c53',2)
   line([(3,4),(7,3),(14,4 if god else 2)],'664348' if not god else '432a37')
   rect(4,11,14,13,'f9ddbf')
   rect(7,10,12,14,'482633')
   rect(8,10,11,12,'291924')
   rect(8,13,11,14,'874332' if not god else 'cd751d')
   rect(9,14,10,14,'d5854f' if not god else 'ffda6a')
   line([(2,9),(5,10),(8,9),(12,9),(15,11)],'351e27',2)
   dot(8,11,'ffefce')
   if god:line([(2,12),(4,14),(6,15)],'c7695c')
  if k=='eyeR':im=im.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
 if k=='lid':line([(0,0),(3,1),(9,1),(11,0)],'3a2027',2)
 if k=='mouth':
  if god:
   line([(1,1),(4,2),(7,2),(10,1)],'9d3244');rect(4,2,7,3,'bf3541')
  else:line([(3,2),(8,2)],'a05349',1)
 if k=='skin':
  for x in range(w):
   for y in range(h):
    q=min(x,w-1-x)
    if y<10 or q<2:im.putpixel((x,y),tint(c,-14 if not pa else -10)+(255,))
    if 20<=y<=21 and 4<=q<=8 and not pa:dot(x,y,'f8c1ac' if not god else 'f5ada1')
  if pa:dot(6,20,'643d34')
  else:
   dot(15,21,'de9c7f')
   if god:
    for y in range(12,15):rect(15,y,16,y,'b72d39')
 if k in ('hem','band'):
  for y in [0,h-1]:line([(0,y),(w,y)],gold if god else 'b89960')
  for x in range(1,w,6):line([(x,1),(x+2,h-2),(x+4,1)],pearl if god else 'd2bb85')
 if k=='lotus':
  for m in [-1,1]:
   cx=w//2
   for j in range(3):
    dy=h-6-j*6
    line([(cx,dy),(cx+m*5,dy-4),(cx+m*9,dy-3),(cx+m*8,dy-1)],gold if god else '90c7b9')
  flower(w//2,h//2,3)
 if k=='blossom':
  for x in range(4,w,15):
   y=h-6-((x//15)%2)*4
   line([(x-4,y+6),(x+2,y),(x+3,y-5)],gold if god else '79aea8')
   flower(x,y,2)
 if k=='robe' and w>15:
  for x in [3,w-4]:
   for y in range(5,h,9):
    line([(x-2,y),(x,y-2),(x+2,y),(x,y+2),(x-2,y)],'e88842' if god else '6da298')
 if k=='paper' and w>12:
  line([(3,h-4),(8,h//2),(w-3,4)],'ab8862')
  for x,y in [(6,h-8),(9,h//2),(w-6,6)]:rect(x-1,y-1,x+1,y+1,'b15c44')
 if atx+w+2>=512:atx=2;aty+=row+2;row=0
 assert aty+h<512
 atlas.paste(im,(atx,aty));res=[atx,aty,w,h];cache[c,w,h,k]=res;row=max(row,h);atx+=w+2
 return res
def bone(n,p,x=0,y=0,z=0):
 b={'name':n,'pivot':[x,y,z]}
 if p:b['parent']=p
 bones[n]=b
 return n
def box(b,x,y,z,w,h,l,c,k='',r=0,front=None):
 size=[w,h,l];pos=[x,y,z];origin=[round(q-s*.5,4) for q,s in zip(pos,size)]
 faces={}
 for f,fw,fh in [('north',w,h),('south',w,h),('east',l,h),('west',l,h),('up',w,l),('down',w,l)]:
  if front and f!='north':continue
  if front:ts=front
  else:ts=(max(2,round(fw*2.4)),max(2,round(fh*2.4)))
  art=k if f=='north' or (k in ['straw','hem','band','hair','paper','robe','wood','pleat','blossom'] and f not in ('up','down')) else ''
  u,v,a,t=tile(c,*ts,art)
  faces[f]={'uv':[u,v],'uv_size':[a,t]} if f not in ('up','down') else {'uv':[u+a,v+t],'uv_size':[-a,-t]}
 obj={'origin':origin,'size':size,'uv':faces}
 if r:obj.update(pivot=pos,rotation=[0,0,r] if isinstance(r,(int,float)) else r)
 bones[b].setdefault('cubes',[]).append(obj)
def char(name,face=''):
 global god,pa,bones,atx,aty,row,atlas,cache
 pa=name=='shen_wanfu';god=name=='ciyou';bones={};cache={}
 atlas=Image.new('RGBA',(512,512));atx=aty=2;row=0
 skin='c18c6a' if pa else 'ffe2c4' if not god else 'ffe7cf'
 hair='51494a' if pa else '302738' if not god else '251e31'
 upper='514e4b' if pa else '297572' if not god else 'b62030'
 dark='302e35' if pa else '1d3a44' if not god else '761832'
 trim='8b6b47' if pa else '80bdb0' if not god else gold
 ivory='e1cfaa' if pa else 'ffe6bb'
 bone('Root','');bone('AllBody','Root',0,20.25);bone('UpBody','AllBody',0,23.25)
 bone('DownBody','AllBody',0,20.25);bone('UpperBody','UpBody',0,30.25)
 bone('Arm','UpperBody',0,32.2);bone('AllHead','UpperBody',0,33.25);bone('Head','AllHead',0,34.25)
 bone('Hair','Head',0,41.9);bone('Hat','Head',0,42);bone('BackpackLocator','UpperBody',0,28,2.4)
 bone('RifleLocator','UpperBody',-2,27,3);bone('PistolLocator','DownBody',4,18)
 bone('Eyes','Head',0,36.94,-4.06);bone('Eyelid','Head',0,37,-4)
 bone('Mouth','Head',0,35.13,-4.02)
 head='Head';box(head,0,38.55,0,8.16,7.94,7.96,skin)
 box(head,0,34.7,-.12,7.5,.87,7.52,skin)
 if not face:box(head,0,38.56,-3.987,8.17,7.94,.018,skin,'skin',front=(32,30))
 box('UpperBody',0,33,0,3.3,3.8,3.3,skin)
 for s in (-1,1):
  eye=bone('RightEye' if s<0 else 'LeftEye','Eyes',s*1.8,37,-4)
  if not face:
   box(eye,s*1.8,37.48,-4.018,2.53,2.58,.02,ink,'eyeL' if s<0 else 'eyeR',front=(14,16) if pa else (18,18))
   box('Eyelid',s*1.8,37,-3.83,1.86,.42,.02,ink,'lid',front=(12,3))
  box(head,s*4.09,36.92,0,.7,1.57,1.1,skin)
 if not pa and not face:box('Mouth',0,35.77,-4.02,1.74,.59,.025,red,'mouth',front=(12,4))
 ha='Hair'
 box(ha,0,40.95,.4,8.88,3.87,8.94,hair,'hair')
 box(ha,0,37.93,3.32,8.8,6.28,2.75,hair,'hair')
 box(ha,0,42.7,.28,7.93,1.29,7.91,hair,'hair')
 for s in (-1,1):
  box(ha,s*4.02,39.68,.38,1.2,4.7,7.67,hair,'hair')
  box(ha,s*4.12,38.52,-3.47,1.05,4.63,1.58,hair,'hair',s*5)
  if not pa:
   box(ha,s*3.95,36.12,-3.62,.7,3.75,1.08,hair,'hair',s*-4)
   box(ha,s*4.36,38.12,1.54,1.43,7.14,4.35,hair,'hair')
   box(ha,s*4.68,34.1,1.58,1.29,3.54,2.34,hair,'hair',s*7)
   box(ha,s*4.69,32.25,1.52,1.15,.62,2.02,gold if god else red)
   box(ha,s*4.76,30.6,1.78,1.15,2.98,1.7,hair,'hair',s*4)
   box(ha,s*4.55,35.7,-2.6,.41,1.42,.47,gold)
   box(ha,s*4.55,34.85,-2.6,.64,.92,.66,'dc3c3c' if god else jade)
   box(ha,s*1.95,41.26,-4.12+s*.022,4.3,2.66,1.05,hair,'hair',s*-13)
   box(ha,s*3.18,40.15,-4.25,1.95,2.08,1.03,hair,'hair',-s*20)
  else:
   box(ha,s*4.4,37.69,-2.61,.59,3.81,1.72,'ada599','hair')
   if not face:
    box(ha,s*1.02,35.69,-4.19+s*.018,2.07,.54,.67,'645952','hair',-s*13)
    box(ha,s*1.89,35.13,-4.26,.54,.98,.65,'a6947f','hair',s*7)
 if pa:
  if not face:
   box(head,0,36.53,-4.12,.68,.56,.37,'b97958')
   box(ha,0,34.38,-3.24,2.86,1.23,1.87,'85736a','hair')
   box(ha,0,33.22,-3.4,2.33,1.82,1.47,'baad97','hair')
   box(ha,0,32.08,-3.4,1.45,.91,1.21,'b8ad9b','hair')
  hat=bone('BambooHat','Head',0,42,0)
  for i,w in enumerate([15.8,13.4,10.8,8.2,5.8,3.4]):
   box(hat,0,40.9+i*.74,0,w,.83,w*.82,['685038','a67d48','b18a53','c39a60','b98e58','816340'][i],'straw')
  for s in (-1,1):
   box(hat,s*4.78,37.7,-1.86,.17,6.6,.2,'735234','',s*4)
   box(hat,s*2.83,34.1,-2,.18,3.55,.21,'735234','',-s*68)
 else:
  box(ha,0,35.3,4,7.55,11.48,2.57,hair,'hair')
  for s in [-1,1]:
   box(ha,s*2.05,29.1,4.08,3.14,5.29,1.9,hair,'hair',s*4)
   box(ha,s*1.76,26.43,4,.72,1.23,.9,gold if god else red)
  if not god:
   box(ha,.56,41.24,-4.64,.98,3.29,.65,hair,'hair',16)
   box(ha,-.85,41.33,-4.45,1.38,2.89,.85,hair,'hair',-17)
   box(ha,0,43.12,2.97,6.78,1.29,4,cord)
   box(ha,0,44.53,3.09,5.12,2.87,4.13,hair,'hair')
   box(ha,.3,44.82,2.83,3.31,3.09,4.88,hair,'hair')
   box(ha,.31,44,2.58,10.07,.32,.36,gold,'',9)
   for x,y in [(4.9,44.9),(3.11,42.75)]:
    for a in range(5):
     box(ha,x+.85*math.cos(a*1.257),y+.85*math.sin(a*1.257),-1.96 if x<4 else 2.38,1.13,1.07,1.09,scarlet if a%2 else red,'',a*72)
    box(ha,x,y,-2.59 if x<4 else 1.71,.84,.84,.78,gold,'',45)
   for i in range(2):
    box(ha,4.93+i*.65,42.99-i*.41,2,.14,3.7+i*.4,.14,gold)
    box(ha,4.93+i*.65,40.97-i*.64,2,.56,.9,.56,pearl)
   for i in [-1,1]:box(ha,i*2.3,38.67,5.51,1.15,10.49,.37,red,'',i*12)
  else:crown()
 body(upper,dark,trim,ivory,skin)
 if face:name+='_'+face
 desc={'identifier':'geometry.'+name,'texture_width':512,'texture_height':512,'visible_bounds_width':4,'visible_bounds_height':5,'visible_bounds_offset':[0,1.6,0]}
 model={'format_version':'1.12.0','minecraft:geometry':[{'description':desc,'bones':list(bones.values())}]}
 (geo/'geo'/(name+'.geo.json')).write_text(json.dumps(model,separators=(',',':'))+'\n')
 atlas.save(geo/'textures/entity'/(name+'.png'))
 print(name,len(bones),sum(len(b.get('cubes',[])) for b in bones.values()),aty+row)
def crown():
 b=bone('Phoenix','Head',0,42.4,0)
 box(b,0,43,0,10.3,3.2,8.81,cord,'band')
 box(b,0,44.6,.11,9.63,1.23,8.21,gold)
 box(b,0,45.76,.13,7.55,2.28,6.56,'b63435','hem')
 box(b,0,47,.18,5.8,.46,4.4,gold)
 for s in [-1,1]:
  for i in range(3):
   x=(4.3+i*1.16)*s;y=44.3+i*1.17
   box(b,x,y,-2.34,1.65,4.85-i*.41,.81,brass,'',-s*48)
   box(b,x,y+.42,-2.78,1.06,4.53-i*.41,.56,gold,'',-s*48)
   box(b,x+s*.4,y+.84,-3.2,.6,1.64,.42,pearl if i==1 else jade,'',-s*48)
  for i in range(2):
   box(b,s*(5.6+i*1.22),41.3,-2.08,.22,6,.26,gold)
   for j in range(4):box(b,s*(5.6+i*1.22),43.53-j*1.4,-2.12,.63,.65,.64,pearl if j%2 else scarlet,'',45)
   box(b,s*(5.6+i*1.22),36.47+i*.76,-2.07,.73,4.79-i*1.32,.76,red,'pleat')
   box(b,s*(5.6+i*1.22),38.22,-2.07,.93,.62,.93,gold)
  box(b,s*4.1,41.79,-4.53,3.76,.81,1.03,gold,'',s*7)
  for i in range(5):
   box(b,s*(i+.62),41.13+(.26 if i%2 else 0),-4.74,.75,.74,.55,pearl,'',45)
  box(b,s*3.5,44.48,-4.1,2.15,2.19,1.2,gold,'',45)
  box(b,s*3.5,44.48,-4.85,1.44,1.41,.37,jade,'',45)
  box(b,s*2.31,47.38,-1.21,.29,3.94,.33,brass,'',-s*20)
  box(b,s*3,49.32,-1.21,1.8,1.8,1.8,scarlet,'',25)
  box(b,s*3,49.32,-2.18,.85,.85,.45,pearl,'',45)
  box(b,s*4.65,34.4,4.13,1.6,19,.57,red,'robe',s*4)
  box(b,s*4.99,25.18,4.13,1.65,1.4,.67,'e39b39','band')
 for i in range(8):
  a=i*math.pi/4;box(b,2*math.cos(a),44.29+2*math.sin(a),-4.57,1.55,1.6,1.21,gold if i%2==0 else pearl,'',i*45)
 box(b,0,44.29,-5.12,2.66,2.66,1.6,scarlet,'',45)
 box(b,0,44.29,-6,1.38,1.38,.62,gold,'',45)
 box(b,0,42.1,-5,.96,2.67,.68,gold)
 box(b,0,40.79,-5.02,1.11,1.11,.67,scarlet,'',45)
 box(b,0,48.51,-1.99,1,4,.81,gold)
 box(b,0,50.36,-1.99,2.15,2.09,2.12,red,'',45)
 box(b,0,50.36,-3.07,1.01,1.01,.3,gold,'',45)
def body(upper,dark,trim,ivory,skin):
 t=bone('Jacket','UpperBody',0,30,0)
 skirt=bone('Robe','DownBody',0,21,0)
 box('UpperBody',0,27.26,0,7.78,10.9,4.5,skin)
 box('DownBody',0,20.26,0,9,5.27,4.66,dark)
 box(t,0,28.26,0,8.56,9.63,5.24,upper,'robe' if not pa else '')
 box(t,0,24.59,0,8.81,4.18,5.4,upper)
 box(t,0,33,0,5.27,1.76,4.42,ivory)
 box(t,0,31.28,-2.62,4.73,3.68,.43,ivory)
 for s in [-1,1]:
  box(t,s*2,31.23,-2.97,1.5,6.27,.53,dark,'',-s*43)
  box(t,s*1.7,31.4,-3.23,.35,5.81,.23,trim,'',-s*43)
  box(t,s*4.13,29.37,-2.63,.5,7.25,.38,trim)
 box(t,-1.36,27.25,-3.13,.78,5.78,.55,dark,'',-32)
 for i in range(3):
  box(t,1.21,28.48-i*1.53,-2.78,1.91,.29,.29,trim)
  box(t,1.59,28.48-i*1.53,-3,.57,.57,.39,gold if god else ivory,'',45)
 box(skirt,0,22.38,0,9.54,2.97,5.94,cord if not pa else dark)
 box(skirt,0,22.34,0,9.63,1.35,6.08,red if not pa else trim,'band')
 box(skirt,0,22.31,-3.2,2.05,2.05,.84,gold if god else brass,'',45)
 box(skirt,0,22.31,-3.78,1.34,1.34,.45,jade if not pa else dark,'',45)
 if god:
  box(t,0,29.29,-3.46,3.36,3.36,.58,gold,'',45)
  box(t,0,29.29,-3.89,2.17,2.17,.54,jade,'',45)
  box(t,0,29.29,-4.22,1.03,1.03,.32,scarlet,'',45)
  box(t,0,27.2,3.02,7.53,8.66,.88,'81412c','wood')
  for y in [24.3,30]:box(t,0,y,3.6,7.95,.8,.65,'cf8245')
 for s,p in [(-1,'Right'),(1,'Left')]:
  x=s*2.09
  bone(p+'WaistLocator','DownBody',s*4.5,21,0)
  leg=bone(p+'Leg','DownBody',x,20.4)
  calf=bone(p+'LowerLeg',leg,x,12.6)
  foot=bone(p+'Foot',calf,x,3.4)
  box(leg,x,16.5,0,3.7,7.8,3.7,dark)
  box(calf,x,8,0,3.55,9.2,3.55,dark)
  box(foot,x,1.8,-.71,3.71,3.48,5.44,ink)
  shoe=bone(p+'Shoe',foot,x,2,0)
  box(shoe,x,.39,-.72,3.91,.78,5.61,brass if god else 'c7b895')
  box(shoe,x,2.21,-2.7,3.83,1.8,1.99,red if god else '43343c' if pa else dark)
  box(shoe,x,3.29,-2.81,3.79,.46,1.64,trim)
  box(shoe,x,3.61,0,3.66,.92,3.66,ivory)
  if pa:
   for i in range(3):box(shoe,x,4.57+i*.8,0,3.7,.54,3.69,'a09a84')
  elif not god and s<0:
   for i in range(3):box(shoe,x,4.49+i*.71,0,3.7,.52,3.69,'d3bc9c')
  ax=s*(5.75 if god else 5.56)
  arm=bone(p+'Arm','Arm',ax,32)
  fore=bone(p+'ForeArm',arm,ax,25.58)
  hand=bone(p+'Hand',fore,ax,20.18)
  bone(p+'HandLocator',hand,ax,19,-.51)
  box(arm,ax,28.78,0,2.66,6.48,2.66,skin)
  box(fore,ax,22.88,0,2.61,5.43,2.61,skin)
  box(hand,ax,19.18,-.1,2.28,2.46,2.34,skin)
  sleeve=bone(p+'Sleeve',arm,ax,32)
  cuff=bone(p+'Cuff',fore,ax,25.58)
  box(sleeve,ax,28.96,0,3.57,6.71,4.49,upper,'robe' if not pa else '')
  box(sleeve,ax,31.83,0,3.65,1.04,4.57,trim if god else upper)
  if god:
   box(sleeve,s*6.24,32.45,0,4.55,1.1,5.41,gold,'band',s*13)
   box(sleeve,s*6.38,31.53,0,4.82,1.35,5.43,red,'',s*13)
  xx=ax+s*(1.62 if god else .59)
  box(cuff,xx,23.31,0,5.26 if god else 3.8,5.76,5.56 if god else 4.72,upper,'blossom' if not pa else '')
  box(cuff,xx,20.89,-.03,5.39 if god else 3.9,1.82,5.68 if god else 4.79,dark,'band')
  box(cuff,xx,19.87,-.04,4.69 if god else 3.46,.92,5 if god else 4.1,ivory)
  if god:
   box(cuff,s*9.68,18.84,.88,2.31,12.43,4.4,'cc2731','pleat',s*5)
   box(cuff,s*10.19,12.69,.88,2.57,1.34,4.41,cord,'hem',s*5)
   box(cuff,s*9.64,10,.98,2.06,4.46,3.7,pearl,'pleat')
 if pa:
  box(skirt,0,18,0,10.02,6.02,5.75,upper)
  for s in [-1,1]:
   box(skirt,s*2.54,13,0,4.86,5.16,5.99,upper)
   box(skirt,s*2.54,10.61,0,4.95,.89,6.08,dark)
   box(skirt,s*.46,15.77,-3.07,.49,11.73,.26,trim)
  box(skirt,3.42,19.35,-3.34,2.6,3.49,1.72,'684338','wood')
  box(skirt,3.42,20.17,-4.22,2.71,1.56,.38,'925943')
  box(skirt,3.42,19.56,-4.5,.55,.55,.2,trim)
  lamp=bone('WhiteLantern','RightHand',-5.56,19,0)
  box(lamp,-7.69,18.84,-.64,7,.48,.55,warm)
  box(lamp,-10.09,17.36,-.64,.23,2.7,.23,brass)
  for y in [8.7,15.84]:
   box(lamp,-10.09,y,-.64,4.33,.8,4.33,'604337')
   box(lamp,-10.09,y,-.64,4.42,.26,4.42,trim)
  box(lamp,-10.09,12.27,-.64,4.37,6.44,4.37,'e5ddc2','paper')
  box(lamp,-10.09,12.27,-.64,4.96,5.34,4.96,'dbd6c3','paper')
  box(lamp,-10.09,7.09,-.64,.58,2.55,.58,cord)
 else:
  for i in range(4):
   w=9.16+i*(1.75 if god else .97)
   z=5.42+i*(1 if god else .65)
   box(skirt,0,18.94-4.28*i,0,w,4.37,z,'a22233' if god else dark,'pleat')
   if i==3:
    box(skirt,0,4.61,0,w+.12,1.51,z+.11,cord if god else upper,'band')
    box(skirt,0,3.73,0,w-.1,.7,z-.1,gold if god else ivory)
   else:box(skirt,0,18.94-4.28*i,-z*.5-.16,5,4.33,.45,red if god else upper,'robe')
  for s in [-1,1]:
   box(skirt,s*3.1,13.9,-4.14,.58,14.33,.34,trim,'',s*4)
   box(skirt,s*4.95,9.41,-4.25,2.22,7.65,.39,'c02a2c' if god else '296868','blossom',s*5)
   box(skirt,s*1.4,18.11,-3.91,.58,7,.33,scarlet if god else red,'',s*8)
  box(skirt,0,12.18,-4.09,5.37,10.81,.54,'95142b' if god else '2b6e6c','lotus')
  if not god:
   case=bone('ShoeCase','LeftHand',5.56,19,0)
   for z in [-2.96,1.12]:box(case,6.11,17.43,z,.38,3.12,.37,'875437')
   box(case,6.11,18.8,-.92,.4,.36,4.56,warm)
   box(case,6.11,13.58,-.92,4.25,4.91,8.69,'884229','wood')
   box(case,6.11,15.66,-.92,4.54,1.12,8.89,'ac5836','wood')
   for z in [-3.65,1.79]:box(case,6.11,13.59,z,4.59,5.21,.49,cord)
   for y in [11.42,15.13]:box(case,6.11,y,-.92,4.42,.32,8.87,'e5a458')
   box(case,8.43,14.45,-.92,.44,1.26,1.04,gold)
   box(case,6.11,14.6,-5.44,.98,1.24,.36,gold)
   for q in bones[case]['cubes']:q['origin'][0]=round(q['origin'][0]+1.8,4)
   box(case,6.44,18.77,-.91,3.21,.41,.49,warm)
   for i in (-1,1):
    box(case,7.91+i*1.42,11.93,-5.32,.65,.67,.45,brass)
for n in ['shen_qingyi','shen_wanfu','ciyou']:
 for face in ['','blank']:char(n,face)
