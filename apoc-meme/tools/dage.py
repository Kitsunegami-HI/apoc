"""Generate the gunner's material atlas, item badge and original mono sounds. Pillow, NumPy and FFmpeg."""
from pathlib import Path
import random
import subprocess
import sys

import numpy as np
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/apoc_meme"
colors = ["11151d","292e38","494e56","434d61","50617a","9b907a","b13d1e","ff762d",
          "ffd456","d7b77d","86d7ec","dbd3bd","254353","fff9d6","8d9cb7","0f141d"]
rng = random.Random(24)
atlas = Image.new("RGB", (128,128))
for n, hex_color in enumerate(colors):
    rgb = bytes.fromhex(hex_color)
    for x in range(32):
        for y in range(32):
            k = rng.randint(-6,6)
            if n in (3,4):
                k += [0, 8, -14, -4][(x//3 + y//2 + (x*y//9)) % 4]
            atlas.putpixel((n%4*32+x,n//4*32+y),tuple(max(0,min(255,c+k)) for c in rgb))
for folder in ("textures/item","textures/entity","sounds/dage"):
    (root / folder).mkdir(parents=True,exist_ok=True)
atlas.save(root / "textures/entity/dage.png")
icon = Image.new("RGBA",(32,32))
pen = ImageDraw.Draw(icon)
def rect(x,y,a,b,n):
    pen.rectangle((x,y,a,b),"#"+colors[n])
for box in [(8,6,23,24,15),(6,11,25,22,15),(11,4,20,6,15),(9,6,22,10,3),(11,5,20,8,4),
            (11,6,15,6,5),(8,9,23,12,2),(9,10,22,12,1),(14,7,17,11,0),(15,8,16,9,9),
            (7,14,8,20,2),(23,14,24,20,2),
            (11,19,20,23,1),(13,20,18,23,2),(14,21,17,22,15),(12,24,19,25,11)]:
    rect(*box)
for x in (12,19):
    pen.ellipse((x-3,12,x+3,18),"#254353","#c7b394")
    rect(x-1,13,x+1,14,10)
    rect(x-1,14,x-1,15,13)
for xy in [[(1,15),(2,10),(6,5),(12,2),(22,2),(22,0),(29,4),(21,7),(22,5),(12,4),(6,7),(3,11)],
           [(30,16),(29,21),(25,26),(19,29),(9,29),(9,31),(2,27),(10,24),(9,26),(19,27),(25,24),(28,20)]]:
    pen.polygon(xy,"#ff8b32")
    pen.line(xy[:5],"#ffdf78")
icon.save(root / "textures/item/dage.png")

rate = 32000
noise = np.random.default_rng(122)
def save(name, samples):
    subprocess.run([sys.argv[1] if len(sys.argv)>1 else "ffmpeg","-v","error","-y","-f","f32le",
                    "-ar",str(rate),"-ac","1","-i","pipe:0","-c:a","libvorbis","-q:a","4",
                    str(root / f"sounds/dage/{name}.ogg")],input=samples.astype("<f4").tobytes(),check=True)
def time(duration):
    return np.arange(round(rate*duration))/rate
sin = lambda phase: np.sin(np.pi*2*phase)
t = time(.32)
blast = noise.normal(size=t.size)
save("shot",.77*np.tanh(1.6*blast*np.exp(-49*t)+sin(94*t+1.7*(1-np.exp(-150*t)))*np.exp(-27*t)
                        +np.convolve(blast,np.ones(15)/8,"same")*np.exp(-13*t)))
# 144 BPM: the six-beat rise ends exactly when the gun comes up at 2.5 seconds.
beat = 60/144
track = np.zeros(60*rate)
def mix(b,wave):
    start = round(b*beat*rate)
    chunk = track[start:start+len(wave)]
    chunk += wave[:len(chunk)]
def key(note):
    return 440*2**((note-69)/12)
def pluck(b,note,dur,vol):
    t = time(dur*beat)
    f = key(note)
    env = np.minimum(1,t*220)*np.exp(-t*6)*np.minimum(1,(dur*beat-t)*50)
    mix(b,vol*env*(sin(f*t+.11*sin(2*f*t))+ .48*sin(f*1.006*t)+ .23*sin(f*3*t)))
t = time(2.5)
mix(0,.16*(.4+t/2.5)*sin(155*t+82*t*t+.25*sin(4*t)))
for i in range(18):
    pluck(i/3, [62,65,69,72,74,77][i//3],.32,.1)
for b in range(144):
    bar = ((b-6)//4)%8
    bass = [38,38,34,36,38,41,34,33][bar]
    part = (b-6)//32
    t = time(.35)
    if b<6 or not (65<=b-6<71):
        mix(b,.68*sin(53*t+2.7*(1-np.exp(-48*t)))*np.exp(-13*t))
    if b<6:
        continue
    if b%2:
        t = time(.17)
        mix(b,.14*noise.normal(size=t.size)*np.exp(-22*t))
    for off in [.25,.5,.75]:
        t = time(.09)
        mix(b+off,(.09 if off==.5 else .035)*np.diff(noise.normal(size=t.size+1))*np.exp(-48*t))
    if part!=2 or b>76:
        t = time(.2)
        f = key(bass)
        mix(b+.48,.26*(sin(f*t)+.28*sin(2*f*t)+.15*sin(3*f*t))*np.minimum(1,t*110)*np.minimum(1,(.2-t)*40))
    melody = [[74,69,72,77,76,72,69,65],[70,65,69,72,76,79,76,72],
              [74,77,81,79,77,76,72,69],[70,74,77,81,76,73,69,73]][bar//2]
    i = (b-6)%8
    note = melody[i]
    pluck(b,note,.85,.135)
    pluck(b+.75,note,.6,.042)
    if i in (1,3,6) or part in (1,3):
        pluck(b+.5,note-12,.43,.1)
    if part in (1,3,4):
        pluck(b+.25,bass+24,.66,.085)
track[-rate//2:] *= np.linspace(1,0,rate//2)
save("music",.83*np.tanh(1.26*track))
