"""Surface painters for 16x16 block textures: planks, sheet metal, calcite panels, rivets, edges. Vanilla's texel
density (16 per block) and light from the top left, so the art sits next to vanilla blocks without a seam in style."""
from __future__ import annotations

from .palette import Ramp
from .px import Canvas, Colour, h01, mix


def planks(c: Canvas, ramp: Ramp, x0: int, y0: int, x1: int, y1: int, board: int, seed: str,
           vertical: bool = False, base: int = 3) -> None:
    """Boards across x0..x1, y0..y1 (inclusive), {@code board} texels each; vertical boards run top to bottom."""
    span = (x1 - x0 + 1) if vertical else (y1 - y0 + 1)
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            along, across = (y - y0, x - x0) if vertical else (x - x0, y - y0)
            k = across // board
            pos = across % board
            # Each board its own tone; its first texel catches light, its last sits in the gap's shadow.
            i = base + (1 if h01(seed, 'board', k) > 0.6 else 0) - (1 if h01(seed, 'board2', k) < 0.25 else 0)
            if pos == 0:
                i += 1
            if pos == board - 1 or (across == span - 1):
                i = 1
            # Grain: long streaks a shade darker, broken now and then.
            if 0 < pos < board - 1 and h01(seed, 'grain', k, pos) < 0.35 and h01(seed, 'gbreak', k, pos, along // 5) > 0.3:
                i -= 1
            # Knots.
            if 0 < pos < board - 1 and h01(seed, 'knot', k, along) < 0.03:
                i = 1
            c.put(x, y, ramp[i])


def metal(c: Canvas, ramp: Ramp, x0: int, y0: int, x1: int, y1: int, seed: str, base: int = 3,
          scratches: float = 0.06) -> None:
    """Sheet metal: a gentle top-to-bottom fall-off, a few scratches and dents."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            i = base + (1 if y - y0 < 2 else 0) - (1 if y1 - y < 1 else 0)
            r = h01(seed, 'm', x, y)
            if r < scratches:
                i += 1
            elif r > 1 - scratches * 0.7:
                i -= 1
            c.put(x, y, ramp[i])


def bevel(c: Canvas, ramp: Ramp, x0: int, y0: int, x1: int, y1: int, light: int, dark: int) -> None:
    """A raised rectangle's edge: light on the top and left, dark on the bottom and right."""
    for x in range(x0, x1 + 1):
        c.put(x, y0, ramp[light])
        c.put(x, y1, ramp[dark])
    for y in range(y0, y1 + 1):
        c.put(x0, y, ramp[light])
        c.put(x1, y, ramp[dark])
    c.put(x1, y0, ramp[(light + dark) // 2])
    c.put(x0, y1, ramp[(light + dark) // 2])


def rivet(c: Canvas, ramp: Ramp, x: int, y: int) -> None:
    c.put(x, y, ramp[5])
    c.put(x + 1, y, ramp[3])
    c.put(x, y + 1, ramp[2])
    c.put(x + 1, y + 1, ramp[1])


def weather(c: Canvas, x0: int, y0: int, x1: int, y1: int, stain: Colour, amount: float, seed: str,
            from_top: bool = True) -> None:
    """Stains that run down from the top (rain on copper, soot) or gather at the bottom."""
    h = y1 - y0 + 1
    for y in range(y0, y1 + 1):
        t = (y - y0) / max(1, h - 1)
        p = amount * ((1 - t) if from_top else t)
        for x in range(x0, x1 + 1):
            if h01(seed, 'col', x) < 0.5 and h01(seed, 'w', x, y) < p:
                c.put(x, y, mix(c.get(x, y), stain, 0.55))


def copy_region(src: Canvas, dst: Canvas, x0: int, y0: int, x1: int, y1: int) -> None:
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            dst.put(x, y, src.get(x, y))
