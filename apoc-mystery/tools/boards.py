"""Draw the trade boards. Use the tools/art environment and Noto Sans SC (variable)."""
import json
import os
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/art"))
from apoc_art import marks, few
from apoc_art.belongs import judged

OUT = ROOT / "apoc-mystery/src/main/resources/assets/apoc_mystery"
# Letter, old stock, lettering, construction. The menu and lettering belong to the shop.
BOARDS = {
    "tea": ("茶", "#546154", "#e8dbb3", "rim"),
    "cloth": ("布", "#4a5458", "#e7dbc0", "hem"),
    "wine": ("酒", "#844239", "#eedfb6", "rim"),
    "books": ("書", "#c3b394", "#382f27", "rule"),
    "clay": ("陶", "#67554a", "#f2ddb3", "seal"),
    "dye": ("染", "#495958", "#e2dbba", "rule"),
    "boat": ("渡", "#ad956d", "#3c372d", "hem"),
    "shoes": ("履", "#675449", "#efd7a4", "seal"),
}


def write(path, obj):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf8")


def board(name, text, ground, ink, style):
    base = judged("accent", ground)[2]
    art = Image.new("RGB", (64, 64), base)
    d = ImageDraw.Draw(art)
    dark = "#413932"
    d.rectangle((0, 0, 63, 63), outline=dark, width=3)
    if style == "rim":
        d.rectangle((5, 5, 58, 58), outline=ink)
        for x in (4, 54):
            for y in (4, 54):
                d.rectangle((x, y, x+5, y+5), fill=dark, outline=ink)
    if style == "hem":
        for y in (5, 56):
            d.line((3, y, 60, y), fill=ink, width=2)
    if style == "rule":
        for x in (5, 57):
            d.line((x, 3, x, 60), fill=ink, width=2)
    if style == "seal":
        d.polygon([(31,3),(60,31),(31,60),(3,31)], outline=ink)
    for x in (11, 49):
        d.rectangle((x, 0, x+3, 6), fill=dark)
        d.point((x+1, 4), fill="#c5b99c")
    glyph = marks.glyph(text, style != "rule")
    size = 35 if style == "seal" else 42
    art.paste(ink, ((64-size)//2, (64-size)//2), glyph.crop(glyph.getbbox()).resize((size,size)))
    key = "board_" + name
    tex = "apoc_mystery:block/" + key
    (OUT / "textures/block").mkdir(exist_ok=True, parents=True)
    few.flat([art])[0].save(OUT / "textures/block" / (key + ".png"))
    sides = {f: {"texture": "#ink" if f in ("north","south") else "#edge"}
             for f in ("north","east","south","west","up","down")}
    write(OUT / "models/block" / (key+".json"), {
        "textures": {"ink": tex, "particle": tex, "edge": "minecraft:block/dark_oak_planks"},
        "elements": [{"from":[0,0,7], "to":[16,16,9], "faces":sides}]})
    write(OUT / "blockstates" / (key+".json"), {"variants":{
        "axis=x":{"model":tex}, "axis=z":{"model":tex, "y":90}}})


if __name__ == "__main__":
    with TemporaryDirectory() as directory:
        marks.GLYPHS = Path(directory)
        marks.FONT = os.getenv("YONGAN_FONT", marks.FONT)
        for trade, spec in BOARDS.items():
            board(trade, *spec)
