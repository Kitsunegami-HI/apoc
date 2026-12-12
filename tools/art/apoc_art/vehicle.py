"""Vehicles several blocks big: drawn whole, then cut into one block model per cell.

A vehicle is a list of boxes in its own pixels: x across from its left to its right (0 .. 16 * width), y up from the ground,
z back from the nose (0 .. 16 * length). Facing north, its left is the west and its back the south, so the model of cell
(x, y, z) is the boxes inside that cell, moved to the cell's corner; the block state turns it to face the other ways.

The faces of the body boxes take their pixels from five pictures of the whole vehicle, one per side, seen from outside:
the left and right sides, the front, the back and the top. A face is cut from its picture where it lies, so the
stripes and windows run on from one cell to the next, one texture pixel to a model pixel. Other boxes take a small
picture of their own (a wheel's sides) or one colour. Everything sits in one square atlas texture.

Cell index: x + width * (y + height * z). The edge cells keep what stands out past the vehicle's box (mirrors, a step).
"""
from __future__ import annotations

from dataclasses import dataclass, field

from .px import Canvas

ATLAS = 256
"""The atlas texture's size in pixels; a model uv unit is ATLAS / 16 of them."""


@dataclass(frozen=True)
class Box:
    lo: tuple[float, float, float]
    hi: tuple[float, float, float]
    skin: str
    """'body' (cut from the pictures), 'decal:<region>' (the region spans the box's sides), or a swatch region's name."""
    faces: str = 'nsewud'


@dataclass
class Atlas:
    canvas: Canvas = field(default_factory=lambda: Canvas(ATLAS, ATLAS))
    regions: dict[str, tuple[int, int, int, int]] = field(default_factory=dict)
    _x: int = 0
    _y: int = 0
    _row: int = 0

    def place(self, name: str, picture: Canvas) -> None:
        """Puts a picture into the atlas, left to right in rows, two pixels apart."""
        w, h = picture.w, picture.h
        if self._x + w > ATLAS:
            self._x, self._y, self._row = 0, self._y + self._row + 2, 0
        if self._y + h > ATLAS:
            raise ValueError(f'the atlas is full at {name}')
        for y in range(h):
            for x in range(w):
                self.canvas.put(self._x + x, self._y + y, picture.get(x, y))
        self.regions[name] = (self._x, self._y, w, h)
        self._x += w + 2
        self._row = max(self._row, h)


def _uv(px: tuple[float, float, float, float]) -> list[float]:
    k = 16 / ATLAS
    return [round(v * k, 4) for v in px]


def export_vehicle(write_json, name: str, size: tuple[int, int, int], boxes: list[Box], atlas: Atlas, texture: str,
                   particle: str, horizontal_y) -> None:
    """Writes the models models/block/<name>/part_<i>.json and the block state of a vehicle of {@code size} cells."""
    width, height, length = size
    W, H, L = 16 * width, 16 * height, 16 * length
    reg = atlas.regions

    def body_uv(face, lx, hx, ly, hy, lz, hz):
        if face == 'north':
            x, y, _, _ = reg['front']
            return (x + W - hx, y + H - hy, x + W - lx, y + H - ly)
        if face == 'south':
            x, y, _, _ = reg['back']
            return (x + lx, y + H - hy, x + hx, y + H - ly)
        if face == 'west':
            x, y, _, _ = reg['left']
            return (x + lz, y + H - hy, x + hz, y + H - ly)
        if face == 'east':
            x, y, _, _ = reg['right']
            return (x + L - hz, y + H - hy, x + L - lz, y + H - ly)
        if face == 'up':
            x, y, _, _ = reg['top']
            return (x + lx, y + lz, x + hx, y + hz)
        return swatch_uv('underside')

    def swatch_uv(region):
        x, y, w, h = reg[region]
        return (x + 0.5, y + 0.5, x + w - 0.5, y + h - 0.5)

    def decal_uv(face, region, box, lx, hx, ly, hy, lz, hz):
        """A picture spanning the box's west and east faces (a wheel's sides); its other faces are one colour."""
        if face not in ('west', 'east'):
            return swatch_uv('tyre')
        x, y, _, _ = reg[region]
        top = box.hi[1]
        if face == 'west':
            return (x + lz - box.lo[2], y + top - hy, x + hz - box.lo[2], y + top - ly)
        return (x + box.hi[2] - hz, y + top - hy, x + box.hi[2] - lz, y + top - ly)

    sides = {'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1)}
    letters = {'n': 'north', 's': 'south', 'w': 'west', 'e': 'east', 'd': 'down', 'u': 'up'}
    for cz in range(length):
        for cy in range(height):
            for cx in range(width):
                cell = (cx, cy, cz)
                lo = [16 * c for c in cell]
                hi = [16 * c + 16 for c in cell]
                # The edge cells keep what stands out past the vehicle's box.
                for axis, (n, c) in enumerate(((width, cx), (height, cy), (length, cz))):
                    if c == 0:
                        lo[axis] -= 16
                    if c == n - 1:
                        hi[axis] += 16
                elements = []
                for box in boxes:
                    a = [max(box.lo[i], lo[i]) for i in range(3)]
                    b = [min(box.hi[i], hi[i]) for i in range(3)]
                    if any(a[i] >= b[i] for i in range(3)):
                        continue
                    faces = {}
                    for letter in box.faces:
                        face = letters[letter]
                        axis, upper = sides[face]
                        # A face the cell cut through is inside the box: none.
                        if (b[axis] if upper else a[axis]) != (box.hi[axis] if upper else box.lo[axis]):
                            continue
                        lx, ly, lz = a
                        hx, hy, hz = b
                        if box.skin == 'body':
                            px = body_uv(face, lx, hx, ly, hy, lz, hz)
                        elif box.skin.startswith('decal:'):
                            px = decal_uv(face, box.skin[6:], box, lx, hx, ly, hy, lz, hz)
                        else:
                            px = swatch_uv(box.skin)
                        faces[face] = {'texture': '#a', 'uv': _uv(px)}
                    if faces:
                        origin = [16 * c for c in cell]
                        elements.append({'from': [round(a[i] - origin[i], 4) for i in range(3)],
                                         'to': [round(b[i] - origin[i], 4) for i in range(3)],
                                         'faces': faces})
                index = cx + width * (cy + height * cz)
                write_json(f'models/block/{name}/part_{index}.json', {
                    'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout',
                    'textures': {'particle': particle, 'a': texture}, 'elements': elements})
    write_json(f'blockstates/{name}.json', {'variants': {
        f'facing={f},part={i}': {'model': f'{texture.split(":")[0]}:block/{name}/part_{i}', 'y': horizontal_y(f)}
        for f in ('north', 'east', 'south', 'west') for i in range(width * height * length)}})
