"""The lamps of apoc-facility's level crossing signal while it rings: the picture of the signal itself ({@code kits/street.py})
knows them dark, and stays as it is; these are laid over it (client/crossing/CrossingLamps).

64 x 32: the glass lit, whole and with a hole in it through which one sees the bulb, 16 x 16 each; and the haze round a lamp, 32 x 32, on black
since it is added to what is behind it.
"""
from __future__ import annotations

import math

from .px import Canvas, h01

# From the rim to the middle.
GLASS = ((126, 20, 12, 255), (176, 30, 16, 255), (222, 44, 22, 255), (248, 74, 36, 255), (255, 122, 66, 255), (255, 178, 120, 255))
BULB = ((255, 214, 160, 255), (255, 240, 214, 255))
HAZE = (255, 46, 20)
HAZE_STEPS = 9


def lamp() -> Canvas:
    c = Canvas(64, 32)
    for k in (0, 1):
        for y in range(16):
            for x in range(16):
                dx, dy = x + .5 - 8, y + .5 - 8
                r = math.hypot(dx, dy) / 8
                if r > 1:
                    continue
                # Ribbed glass: every third row and column a shade darker, as the dark one is drawn.
                rib = (x % 3 == 0) + (y % 3 == 0)
                step = max(0, min(5, int((1 - r) * 6.4) - (rib if r > .35 else 0)))
                colour = GLASS[step]
                if k and math.hypot(dx - 1, dy - 1) < 4.6 + 1.2 * h01('hole', int(math.atan2(dy - 1, dx - 1) * 2)):
                    # The bowl behind the glass, lit by the bare bulb
                    near = math.hypot(dx - 1.5, dy - 1.5)
                    colour = BULB[1] if near < 1.3 else BULB[0] if near < 2.2 else GLASS[4] if near < 3.4 else GLASS[2]
                c.put(16 * k + x, y, colour)
    for y in range(32):
        for x in range(32):
            r = math.hypot(x + .5 - 16, y + .5 - 16) / 16
            much = max(0, 1 - r) ** 2.2 * .85
            much = round(much * HAZE_STEPS * 2) / (HAZE_STEPS * 2)          # in steps, as all light here
            c.put(32 + x, y, tuple(round(v * much) for v in HAZE) + (255,))
    return c


def export(root) -> list:
    from .export import assets
    return [lamp().save(assets(root, 'facility', 'apoc_facility') / 'textures/entity/level_crossing_lamp.png')]
