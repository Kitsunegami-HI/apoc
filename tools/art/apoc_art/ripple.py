"""The ring that goes out on the dream's shallow water where a foot is set down (apoc-instance, client/Ripples): eight pictures of it, 48 pixels for a block and a half.

Run in tools/art:  uv run python -X utf8 -m apoc_art.ripple
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[3] / "apoc-instance/src/main/resources/assets/apoc_instance/textures/particle"
SIDE, FRAMES = 48, 8
LIGHT, SHADE = (222, 234, 240), (150, 172, 190)


def ring(frame: int) -> Image.Image:
    out = Image.new("RGBA", (SIDE, SIDE))
    far = 3.5 + 19 * (frame / (FRAMES - 1)) ** 0.75
    for x in range(SIDE):
        for y in range(SIDE):
            dx, dy = x - SIDE / 2 + 0.5, y - SIDE / 2 + 0.5
            r = math.hypot(dx, dy)
            for at, strong in ((far, 1.0), (far * 0.55, 0.4)):         # a second one after the first
                if at > 2.5 and abs(r - at) < 0.62:
                    # Its far side takes the light of the sky, the near one is in its own shade.
                    sky = (1 - dy / max(r, 1)) / 2
                    colour = LIGHT if sky > 0.4 else SHADE
                    out.putpixel((x, y), (*colour, round(255 * strong * (0.45 + 0.55 * sky))))
    return out


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for k in range(FRAMES):
        ring(k).save(OUT / f"ring_{k}.png")
    print(FRAMES, "pictures")
