"""Draw the two real block models, their changing water level and a palette of example batches."""
import sys, json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageChops

base = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(base.parent / 'tools/art'))
from apoc_art import iso

assets = base / 'src/main/resources/assets/apoc_meme'
tiles = {'body': Image.open(assets/'textures/block/porcelain.png')}
parts = []
for i,half in enumerate(('head','foot')):
    model = json.loads((assets/f'models/block/bathtub_{half}.json').read_bytes())
    parts.extend(iso.block_faces(model, tiles, (0,0,16*i)))

def render(doses, color, size, yaw, pitch):
    faces = parts.copy()
    if doses:
        texture = Image.open(assets/'textures/block/surface.png').convert('RGB')
        texture = ImageChops.multiply(texture, Image.new('RGB',texture.size,color))
        faces.append(iso.Face((1.92,3.5+1.4*doses,1.92),(12.16,0,0),(0,0,28.16),texture,(0,1,0)))
    picture = iso.solid(faces, yaw=yaw, pitch=pitch, scale=size, smooth=2)
    return picture

canvas = Image.new('RGB',(1120,640),'#e6f0ee')
pen = ImageDraw.Draw(canvas)
pen.rectangle((0,408,1120,640),'#cbdfe1')
def place(obj,x,y):
    w,h = obj.size
    shadow = Image.new('L',canvas.size)
    ink = ImageDraw.Draw(shadow)
    ink.ellipse((x-w*.39,y+h*.12,x+w*.39,y+h*.44),60)
    canvas.paste('#133244',(0,0,*canvas.size),shadow.filter(ImageFilter.GaussianBlur(w*.055)))
    canvas.paste(obj,(x-w//2,y-h//2),obj)
place(render(5,'#ff99c8',15.8,59,31),312,208)
place(render(0,'',11.6,-54,38),879,212)
for i, color in enumerate(['#ff5f58','#ffbc44','#59d298','#419ce1','#a475e4','#c3c6c9']):
    place(render(5,color,4.89,49,41),95+i*186,521)
canvas.save(sys.argv[1])
