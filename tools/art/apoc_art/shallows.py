"""The dream's shallow water (apoc-instance, world/Shallows): the silt under it, and the rings that go out on it where a foot is set down.

The silt is nearly black and has next to nothing on it: through the water one is to see the sky in it, not the ground. Four
pictures of it, each turned as it comes, so that no square of it is known again. The ring is eight pictures, 48 pixels for a block and a half.

Run in tools/art:  uv run python -X utf8 -m apoc_art.shallows
"""
from __future__ import annotations

import json
import math
from pathlib import Path

from PIL import Image

from .px import h01

OUT = Path(__file__).resolve().parents[3] / "apoc-instance/src/main/resources/assets/apoc_instance"
SILT = ((41, 41, 44), (47, 47, 50), (53, 52, 54), (60, 58, 59), (69, 66, 65))
SIDE, FRAMES = 48, 8
LIGHT, SHADE = (222, 234, 240), (150, 172, 190)


def cloud(x: float, y: float, wide: int, key) -> float:
    """Soft noise that goes round at 32."""
    at = lambda i, j: h01("silt", key, wide, i % (32 // wide), j % (32 // wide))
    i, j = int(x // wide), int(y // wide)
    u, v = (x / wide) % 1, (y / wide) % 1
    u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
    return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v


def silt(n: int) -> Image.Image:
    """Its rim is the same for all of them, so that any two go together whichever way they are turned."""
    out = Image.new("RGB", (32, 32))
    for x in range(32):
        for y in range(32):
            rim = min(x, y, 31 - x, 31 - y)
            own = min(1.0, rim / 6)
            level = 1.2 + own * (1.5 * cloud(x, y, 8, n) + 0.9 * cloud(x, y, 4, n) - 1.1)
            # What little the water has drawn into it.
            level += own * 0.3 * max(0.0, math.sin((y + 3.2 * cloud(x, y, 16, (n, "bend"))) * math.tau / 8) - 0.72) / 0.28
            level += 0.55 * (h01("grain", n if rim > 1 else 0, x, y) - 0.5)
            out.putpixel((x, y), SILT[max(0, min(4, round(level)))])
    for k in range(3):                                                  # a pebble or two
        if h01("pebble", n, k) < 0.45: continue
        x, y = 7 + int(17 * h01("px", n, k)), 7 + int(17 * h01("py", n, k))
        for dx, dy, c in ((0, 0, 4), (1, 0, 3), (0, 1, 2), (1, 1, 0)): out.putpixel((x + dx, y + dy), SILT[c])
    return out


def ring(frame: int) -> Image.Image:
    out = Image.new("RGBA", (SIDE, SIDE))
    far = 3.5 + 19 * (frame / (FRAMES - 1)) ** 0.75
    for x in range(SIDE):
        for y in range(SIDE):
            dx, dy = x - SIDE / 2 + 0.5, y - SIDE / 2 + 0.5
            r = math.hypot(dx, dy)
            for at, strong in ((far, 1.0), (far * 0.55, 0.4)):          # a second one after the first
                if at > 2.5 and abs(r - at) < 0.62:
                    # Its far side takes the light of the sky, the near one is in its own shade.
                    sky = (1 - dy / max(r, 1)) / 2
                    out.putpixel((x, y), (*(LIGHT if sky > 0.4 else SHADE), round(255 * strong * (0.45 + 0.55 * sky))))
    return out


def main() -> None:
    def put(path: str, doc: dict) -> None:
        (OUT / path).write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8", newline="\n")
    (OUT / "textures/particle").mkdir(parents=True, exist_ok=True)
    for k in range(FRAMES): ring(k).save(OUT / f"textures/particle/ring_{k}.png")
    for n in range(4):
        silt(n).save(OUT / f"textures/block/shallows_{n}.png")
        put(f"models/block/shallows_{n}.json", {"parent": "apoc_instance:block/shallows", "textures": {"bed": f"apoc_instance:block/shallows_{n}"}})
    faces = {d: {"texture": "#bed", **({"cullface": d} if d != "up" else {})} for d in ("down", "up", "north", "south", "west", "east")}
    put("models/block/shallows.json", {"parent": "minecraft:block/block", "textures": {"particle": "#bed"}, "elements": [{"from": [0, 0, 0], "to": [16, 14, 16], "faces": faces}]})
    put("blockstates/shallows.json", {"variants": {"": [{"model": f"apoc_instance:block/shallows_{n}", **({"y": turn} if turn else {})} for n in range(4) for turn in (0, 90, 180, 270)]}})
    print(FRAMES + 4, "pictures")


if __name__ == "__main__":
    main()
