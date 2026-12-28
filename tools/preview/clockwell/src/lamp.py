"""Build a small brass-and-iron hanging lamp using only Clockwell's own materials."""

import json
import shutil
from pathlib import Path

base = Path(__file__).resolve().parents[1] / "build"
root = base / "fallback/assets"


def write(p, d):
    f = root / p
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(d, indent=2), encoding="utf8")


def make_lamp():
    els = []

    def box(lo, hi, t):
        el = dict(
            element=t,
            **{
                "from": lo,
                "to": hi,
                "faces": {
                    k: {"texture": "#" + t, "uv": [0, 0, 2, 2]}
                    for k in ["north", "east", "south", "west", "up", "down"]
                },
            },
        )
        if t == "light":
            el["neoforge_data"] = {"block_light": 15}
        els.append(el)

    for y, r, h, t in [
        (1, 3.6, 1, "brass"),
        (2, 4, 1, "iron"),
        (3, 3, 7, "light"),
        (10, 4, 1, "iron"),
        (11, 3, 1, "brass"),
        (12, 2, 1, "iron"),
        (13, 0.6, 3, "iron"),
    ]:
        box([8 - r, y, 8 - r], [8 + r, y + h, 8 + r], t)
    for x in (4.6, 10.6):
        for z in (4.6, 10.6):
            box([x, 3, z], [x + 0.8, 10, z + 0.8], "iron")
    for y in [4, 8.9]:
        box([4.75, y, 4.75], [11.25, y + 0.42, 11.25], "brass")
    tex = {}
    for key in ("light", "brass", "iron"):
        dest = root / "clockwell/textures/block" / (key + ".png")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(base / "guide/textures" / (key + ".png"), dest)
        tex[key] = "clockwell:block/" + key
    write("minecraft/blockstates/lantern.json", {"variants": {"": {"model": "clockwell:block/lamp"}}})
    write("clockwell/models/block/lamp.json", {"textures": tex, "elements": els})
