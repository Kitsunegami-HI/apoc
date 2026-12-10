"""The 64x64 humanoid sheet apoc-mobs' InfectedModel reads, and a way to paint each cube on it by face.

A cube of size (w, h, d) whose texture starts at (u, v) lays out like this (Minecraft's cube UV):

    row v      : [ d ][ top w ][ bottom w ]
    row v + d  : [ right d ][ front w ][ left d ][ back w ]   <- the "strip", h rows tall

The strip wraps round the cube without a break: right side -> front -> left side -> back -> right side, so a band or a
crack painted across it runs on round the corner. "Right" and "left" are the model's own (its right arm is on the left
as you face it). On the top and on the bottom alike, the front edge is the last row (checked against ModelPart.Cube).
"""
from __future__ import annotations

from dataclasses import dataclass

from .px import Canvas, Colour


@dataclass(frozen=True)
class Cube:
    name: str
    u: int
    v: int
    w: int
    h: int
    d: int


# InfectedModel.createBodyLayer: the parts, their cubes and texture offsets.
HEAD = Cube('head', 0, 0, 8, 8, 8)
BODY = Cube('body', 16, 16, 8, 12, 4)
RIGHT_ARM = Cube('right_arm', 40, 16, 4, 12, 4)
LEFT_ARM = Cube('left_arm', 32, 48, 4, 12, 4)
RIGHT_LEG = Cube('right_leg', 0, 16, 4, 12, 4)
LEFT_LEG = Cube('left_leg', 16, 48, 4, 12, 4)
CORE = Cube('core', 0, 32, 4, 3, 1)
CUBES = (HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, CORE)

# The vanilla player skin's outer layer, over the same body (half a texel proud of the head, a quarter elsewhere).
HAT = Cube('hat', 32, 0, 8, 8, 8)
JACKET = Cube('jacket', 16, 32, 8, 12, 4)
RIGHT_SLEEVE = Cube('right_sleeve', 40, 32, 4, 12, 4)
LEFT_SLEEVE = Cube('left_sleeve', 48, 48, 4, 12, 4)
RIGHT_PANTS = Cube('right_pants', 0, 32, 4, 12, 4)
LEFT_PANTS = Cube('left_pants', 0, 48, 4, 12, 4)


class Part:
    """Paints one cube of the sheet by face. Coordinates count from each face's top left as you look at it."""

    def __init__(self, canvas: Canvas, cube: Cube):
        self.c, self.cube = canvas, cube

    @property
    def strip_w(self) -> int:
        return 2 * (self.cube.w + self.cube.d)

    def strip(self, s: int, y: int, col: Colour | None) -> None:
        c = self.cube
        self.c.put(c.u + s % self.strip_w, c.v + c.d + y, col)

    def strip_get(self, s: int, y: int) -> Colour:
        c = self.cube
        return self.c.get(c.u + s % self.strip_w, c.v + c.d + y)

    def front(self, x: int, y: int, col: Colour | None) -> None:
        self.strip(self.cube.d + x, y, col)

    def back(self, x: int, y: int, col: Colour | None) -> None:
        """x counts from the back's own left as you look at the back."""
        self.strip(2 * self.cube.d + self.cube.w + x, y, col)

    def right(self, z: int, y: int, col: Colour | None) -> None:
        """The model's right side; z counts from the back (0) to the front (d - 1)."""
        self.strip(z, y, col)

    def left(self, z: int, y: int, col: Colour | None) -> None:
        """The model's left side; z counts from the front (0) to the back (d - 1)."""
        self.strip(self.cube.d + self.cube.w + z, y, col)

    def top(self, x: int, z: int, col: Colour | None) -> None:
        """z counts from the back (0) to the front (d - 1)."""
        c = self.cube
        if 0 <= x < c.w and 0 <= z < c.d:
            self.c.put(c.u + c.d + x, c.v + z, col)

    def bottom(self, x: int, z: int, col: Colour | None) -> None:
        """z counts from the front (0) to the back (d - 1)."""
        c = self.cube
        if 0 <= x < c.w and 0 <= z < c.d:
            self.c.put(c.u + c.d + c.w + x, c.v + c.d - 1 - z, col)

    def each_strip(self):
        for y in range(self.cube.h):
            for s in range(self.strip_w):
                yield s, y

    def face_of(self, s: int) -> tuple[str, int]:
        """Which face a strip column is on, and the column within that face."""
        c = self.cube
        s %= self.strip_w
        if s < c.d:
            return 'right', s
        if s < c.d + c.w:
            return 'front', s - c.d
        if s < 2 * c.d + c.w:
            return 'left', s - c.d - c.w
        return 'back', s - 2 * c.d - c.w


def cube_mask() -> Canvas:
    """Where the sheet is used at all: white on every face of every cube."""
    m = Canvas(64, 64)
    for cube in CUBES:
        p = Part(m, cube)
        for s, y in p.each_strip():
            p.strip(s, y, (255, 255, 255, 255))
        for x in range(cube.w):
            for z in range(cube.d):
                p.top(x, z, (255, 255, 255, 255))
                p.bottom(x, z, (255, 255, 255, 255))
    return m
