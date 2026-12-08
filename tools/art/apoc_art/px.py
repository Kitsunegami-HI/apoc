"""Pixel helpers shared by every asset: a canvas with clipped puts, outlines, a hash for repeatable noise."""
from __future__ import annotations

import hashlib
from pathlib import Path

from PIL import Image

Colour = tuple[int, int, int, int]
CLEAR: Colour = (0, 0, 0, 0)


class Canvas:
    """An RGBA image with pixel-art primitives. Everything clips to the canvas."""

    def __init__(self, w: int, h: int, fill: Colour = CLEAR):
        self.w, self.h = w, h
        self.img = Image.new('RGBA', (w, h), fill)
        self.px = self.img.load()

    def put(self, x: int, y: int, c: Colour | None) -> None:
        if c is not None and 0 <= x < self.w and 0 <= y < self.h:
            self.px[x, y] = c

    def get(self, x: int, y: int) -> Colour:
        if 0 <= x < self.w and 0 <= y < self.h:
            return self.px[x, y]
        return CLEAR

    def opaque(self, x: int, y: int) -> bool:
        return self.get(x, y)[3] > 0

    def rect(self, x0: int, y0: int, x1: int, y1: int, c: Colour) -> None:
        """Fills x0..x1, y0..y1 inclusive."""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.put(x, y, c)

    def hline(self, x0: int, x1: int, y: int, c: Colour) -> None:
        self.rect(x0, y, x1, y, c)

    def vline(self, x: int, y0: int, y1: int, c: Colour) -> None:
        self.rect(x, y0, x, y1, c)

    def points(self, pts, c: Colour) -> None:
        for x, y in pts:
            self.put(x, y, c)

    def line(self, x0: int, y0: int, x1: int, y1: int, c: Colour) -> None:
        """Bresenham, inclusive of both ends."""
        dx, dy = abs(x1 - x0), -abs(y1 - y0)
        sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
        err = dx + dy
        while True:
            self.put(x0, y0, c)
            if x0 == x1 and y0 == y1:
                return
            e2 = 2 * err
            if e2 >= dy:
                err += dy
                x0 += sx
            if e2 <= dx:
                err += dx
                y0 += sy

    def disc(self, cx: float, cy: float, r: float, c: Colour) -> None:
        for y in range(int(cy - r) - 1, int(cy + r) + 2):
            for x in range(int(cx - r) - 1, int(cx + r) + 2):
                if (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2 <= r * r:
                    self.put(x, y, c)

    def paste(self, other: 'Canvas', x: int, y: int) -> None:
        self.img.alpha_composite(other.img, (x, y))

    def save(self, path: Path) -> Path:
        path.parent.mkdir(parents=True, exist_ok=True)
        self.img.save(path)
        return path


def outline(canvas: Canvas, colour_of, diagonal: bool = False) -> None:
    """Rings every opaque area with a 1-pixel line just outside it. {@code colour_of(x, y)} picks each line pixel's
    colour from the pixel it borders (so a line can follow the hue of what it outlines)."""
    src = [[canvas.opaque(x, y) for x in range(canvas.w)] for y in range(canvas.h)]
    around = [(-1, 0), (1, 0), (0, -1), (0, 1)] + ([(-1, -1), (1, -1), (-1, 1), (1, 1)] if diagonal else [])
    for y in range(canvas.h):
        for x in range(canvas.w):
            if src[y][x]:
                continue
            for dx, dy in around:
                nx, ny = x + dx, y + dy
                if 0 <= nx < canvas.w and 0 <= ny < canvas.h and src[ny][nx]:
                    canvas.put(x, y, colour_of(nx, ny))
                    break


def h01(*key) -> float:
    """A repeatable value in [0, 1) from any key: noise that is the same every run and on every machine."""
    d = hashlib.blake2b(repr(key).encode(), digest_size=8).digest()
    return int.from_bytes(d, 'big') / 2 ** 64


def upscale(img: Image.Image, k: int) -> Image.Image:
    return img.resize((img.width * k, img.height * k), Image.NEAREST)


def mix(a: Colour, b: Colour, t: float) -> Colour:
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(4))


def shade(c: Colour, f: float) -> Colour:
    return (min(255, round(c[0] * f)), min(255, round(c[1] * f)), min(255, round(c[2] * f)), c[3])
