"""Block models with every face painted on its own: boxes go in with painters, a model JSON and its sheets come out.

A block here is a list of boxes in sixteenths of a block (the front faces north, z = 0). Each box names a painter for its
faces; the painter is asked for one texel at a time, knowing which face it is on, where on that face, and where in the
block, so a band or a seam can run on from box to box. The faces are packed into a sheet (faces that come out the same
share a place on it) and the model's UVs point there, at vanilla's 16 texels to a block.

A box can be lit (it glows: full light, no shading), turned (the angles block models allow), or sit on a sheet of its
own, which is how a part moves (an animated sheet) or is see-through (a layer the game draws translucent). Boxes can be
put together in a part, which is turned as a whole, any way and any number of times.
"""
from __future__ import annotations

import json
import math
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

from PIL import Image

from .px import CLEAR, Colour

FACES = ('north', 'south', 'west', 'east', 'up', 'down')
SIDES = FACES[:4]


@dataclass(frozen=True)
class Tx:
    """The texel being painted: its face, its column and row there and the face's size, and where its middle is in the
    block. {@code frame} counts through an animated sheet's pictures."""
    face: str
    i: int
    j: int
    w: int
    h: int
    x: float
    y: float
    z: float
    frame: int = 0

    @property
    def edge(self) -> int:
        """How many texels in from the face's nearest edge."""
        return min(self.i, self.j, self.w - 1 - self.i, self.h - 1 - self.j)


Painter = Callable[[Tx], 'Colour | None']


@dataclass
class Sheet:
    """A texture the model's faces are packed on. {@code frames} above one animates it, {@code ticks} each."""
    name: str
    frames: int = 1
    ticks: int = 1
    blend: bool = False
    layer: str = ''                      # its part of the model is drawn apart: a render type, say minecraft:translucent
    tiles: list = field(default_factory=list)           # (faces' spec dicts, frames' images)

    def pack(self) -> tuple[int, list[Image.Image]]:
        """Puts the tiles on the smallest square sheet they fit, one texel of their own edge round each (so that
        mipmaps do not bleed one into another). Fills in the specs' UVs; returns the size and each frame."""
        unique: dict[bytes, list] = {}
        for spec, dims, images in self.tiles:
            key = b''.join(im.tobytes() for im in images) + repr(images[0].size).encode()
            unique.setdefault(key, [images, []])[1].append((spec, dims))
        todo = sorted(unique.values(), key=lambda t: (-t[0][0].height, -t[0][0].width))
        for size in (16, 32, 64, 128):
            places = self._shelves([t[0][0].size for t in todo], size)
            if places:
                break
        else:
            raise ValueError(f'{self.name}: too much for a 128 sheet')
        ground = self._ground(todo)
        if self.layer:
            # Once a texel is wholly clear the game drops every faint one from the mipmaps, and a thin glow is gone from
            # a few blocks off: leave none wholly clear.
            first = todo[0][0][0]
            ground = (*first.convert('RGB').resize((1, 1), Image.BOX).getpixel((0, 0)), 1)
            for images, _ in todo:
                for im in images:
                    im.putalpha(im.getchannel('A').point(lambda a: max(1, a)))
        frames = [Image.new('RGBA', (size, size), ground) for _ in range(self.frames)]
        for (images, uses), (x, y) in zip(todo, places):
            for frame, im in zip(frames, images):
                w, h = im.size
                for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
                    frame.paste(im, (x + dx, y + dy))
            for spec, (dw, dh) in uses:
                k = 16 / size
                spec['uv'] = [_num(x * k), _num(y * k), _num((x + dw) * k), _num((y + dh) * k)]
        return size, frames

    @staticmethod
    def _shelves(sizes: list, size: int) -> list | None:
        # A face as big as the sheet needs no room round it.
        gap = 0 if any(w >= size or h >= size for w, h in sizes) else 1
        x = y = gap
        row = 0
        out = []
        for w, h in sizes:
            if x + w + gap > size:
                x, y, row = gap, y + row + 2 * gap, 0
            if x + w + gap > size or y + h + gap > size:
                return None
            out.append((x, y))
            x += w + 2 * gap
            row = max(row, h)
        return out

    @staticmethod
    def _ground(todo) -> Colour:
        """What shows between the tiles: the middling colour, for mipmaps; nothing at all if any tile is see-through."""
        if any(im.getchannel('A').getextrema()[0] < 255 for images, _ in todo for im in images):
            return CLEAR
        total, n = [0, 0, 0], 0
        for images, _ in todo:
            im = images[0].convert('RGB').resize((1, 1), Image.BOX)
            k = images[0].width * images[0].height
            for c in range(3):
                total[c] += im.getpixel((0, 0))[c] * k
            n += k
        return total[0] // n, total[1] // n, total[2] // n, 255


def turned(*turns) -> list[list[float]]:
    """The turns, one after another, as a matrix over the block's own space (a block is 1 wide). Each is (axis, degrees,
    the point it turns about, in sixteenths)."""
    m = [[float(i == j) for j in range(4)] for i in range(4)]
    for axis, degrees, about in turns:
        a, b = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[axis]
        c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
        r = [[float(i == j) for j in range(4)] for i in range(4)]
        r[a][a], r[a][b], r[b][a], r[b][b] = c, -s, s, c
        for i in range(3):
            r[i][3] = about[i] / 16 - sum(r[i][j] * about[j] / 16 for j in range(3))
        m = [[sum(r[i][k] * m[k][j] for k in range(4)) for j in range(4)] for i in range(4)]
    return [[round(v, 6) + 0.0 for v in row] for row in m[:3]]


def no_flicker(elements: list[dict]) -> None:
    """Refuses a model with two faces in one plane that look the same way and overlap: in the game they flicker."""
    seen = []
    for k, el in enumerate(elements):
        lo, hi = el['from'], el['to']
        for face in el['faces']:
            across = {'north': 2, 'south': 2, 'west': 0, 'east': 0, 'up': 1, 'down': 1}[face]
            plane = (face, (lo if face in ('north', 'west', 'down') else hi)[across], repr(el.get('rotation')))
            u, v = (a for a in range(3) if a != across)
            for other, other_plane, a, b in seen:
                if other != k and other_plane == plane and all(min(hi[c], b[c]) - max(lo[c], a[c]) > 1e-6 for c in (u, v)):
                    raise ValueError(f'two {face} faces share a plane: {lo} to {hi}, and {a} to {b}')
            seen.append((k, plane, lo, hi))


def _num(v: float):
    v = round(v, 4)
    return int(v) if v == int(v) else v


class Block:
    """A block's model. {@code path} is where its textures go, as a model names them: {@code apoc_ark:block/ferry_desk}."""

    def __init__(self, path: str):
        self.path = path
        self.sheets: dict[str, Sheet] = {}
        self.elements: list[tuple[str, dict, str]] = []          # each box's sheet, what the model says of it, its part
        self.parts: dict[str, list] = {}                          # each part's turns, as a matrix

    def sheet(self, name: str, frames: int = 1, ticks: int = 1, blend: bool = False, layer: str = '') -> str:
        self.sheets[name] = Sheet(name, frames, ticks, blend, layer)
        return name

    def part(self, name: str, *turns) -> str:
        """A part, turned ({@link turned}). The model then comes in children, one to a part."""
        self.parts[name] = turned(*turns)
        return name

    def box(self, lo, hi, paint: Painter | dict, only=FACES, skip=(), lit: bool = False, turn=None, sheet: str = '',
            shade: bool = True, part: str = '') -> None:
        """A box from {@code lo} to {@code hi}. {@code paint}: one painter, or painters by face ('side' for the four
        sides, 'all' for the rest). {@code turn}: (axis, degrees, the point it turns about)."""
        if sheet not in self.sheets:
            self.sheet(sheet)
        sh = self.sheets[sheet]
        faces = {}
        for face in FACES:
            if face not in only or face in skip:
                continue
            p = paint
            if isinstance(paint, dict):
                p = paint.get(face) or (paint.get('side') if face in SIDES else None) or paint.get('all')
                if p is None:
                    continue
            dims = self._dims(face, lo, hi)
            w, h = (max(1, math.ceil(d - 1e-6)) for d in dims)
            images = [self._tile(face, lo, hi, w, h, p, f) for f in range(sh.frames)]
            spec = {'uv': None, 'texture': '#' + (sheet or 'all')}
            if turn is None and not part and self._on_edge(face, lo, hi):
                spec['cullface'] = face
            sh.tiles.append((spec, dims, images))
            faces[face] = spec
        el = {'from': [_num(v) for v in lo], 'to': [_num(v) for v in hi]}
        if turn:
            axis, angle, origin = turn
            el['rotation'] = {'origin': [_num(v) for v in origin], 'axis': axis, 'angle': angle}
        if lit or not shade:
            el['shade'] = False
        if lit:
            el['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
        elif part or min(lo) < 0 or max(hi) > 16:
            # The game works out its corner shading from inside the block's cube: a face outside it comes out black.
            el['neoforge_data'] = {'ambient_occlusion': False}
        el['faces'] = faces
        self.elements.append((sheet, el, part))

    def plane(self, lo, hi, face: str, paint: Painter, **kw) -> None:
        """One face of a box."""
        self.box(lo, hi, paint, only=(face,), **kw)

    @staticmethod
    def _dims(face, lo, hi):
        dx, dy, dz = (hi[k] - lo[k] for k in range(3))
        return (dx, dy) if face in ('north', 'south') else (dz, dy) if face in ('east', 'west') else (dx, dz)

    @staticmethod
    def _on_edge(face, lo, hi) -> bool:
        """Whether the block next door, if full, hides this face: it lies in that side of the block, all of it."""
        return min(lo) >= 0 and max(hi) <= 16 and {'north': lo[2] == 0, 'south': hi[2] == 16, 'west': lo[0] == 0, 'east': hi[0] == 16,
                'up': hi[1] == 16, 'down': lo[1] == 0}[face]

    @staticmethod
    def _tile(face, lo, hi, w, h, paint: Painter, frame: int) -> Image.Image:
        im = Image.new('RGBA', (w, h))
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        for j in range(h):
            for i in range(w):
                a, b = i + 0.5, j + 0.5
                x, y, z = {'north': (x1 - a, y1 - b, z0), 'south': (x0 + a, y1 - b, z1),
                           'west': (x0, y1 - b, z0 + a), 'east': (x1, y1 - b, z1 - a),
                           'up': (x0 + a, y1, z0 + b), 'down': (x0 + a, y0, z1 - b)}[face]
                c = paint(Tx(face, i, j, w, h, x, y, z, frame))
                if c is not None:
                    im.putpixel((i, j), c)
        return im

    def build(self) -> tuple[dict, dict[str, Image.Image], dict[str, dict]]:
        """The model, its textures (an animated one is its frames in a column) and their .mcmeta, by name."""
        textures, metas, holes = {}, {}, set()
        variables = {}
        for name, sh in self.sheets.items():
            size, frames = sh.pack()
            strip = Image.new('RGBA', (size, size * len(frames)))
            for k, f in enumerate(frames):
                strip.paste(f, (0, size * k))
            textures[name] = strip
            if sh.frames > 1:
                metas[name] = {'animation': {'frametime': sh.ticks, **({'interpolate': True} if sh.blend else {})}}
            if not sh.layer and strip.getchannel('A').getextrema()[0] < 255:
                holes.add(name)
            variables[name or 'all'] = self.path + ('_' + name if name else '')
        particle = variables.get('all') or next(iter(variables.values()))
        solid = {'parent': 'minecraft:block/block', 'textures': {'particle': particle, **{
            k: v for k, v in variables.items() if not self.sheets['' if k == 'all' else k].layer}}}
        if holes:
            solid['render_type'] = 'minecraft:cutout'
        # What is drawn translucent goes in its own child, so the rest of the block still draws solid; so does each part.
        groups: dict[tuple[str, str], list] = {}
        for s, el, part in self.elements:
            groups.setdefault((part, s if self.sheets[s].layer else ''), []).append(el)
        if list(groups) == [('', '')]:
            return {**solid, 'elements': groups['', '']}, textures, metas
        children = {}
        for (part, s), els in groups.items():
            child = {**solid, 'elements': els}
            if s:
                child = {'parent': 'minecraft:block/block', 'render_type': self.sheets[s].layer,
                         'textures': {'particle': particle, s: variables[s]}, 'elements': els}
            if part:
                child = {'transform': {'matrix': self.parts[part]}, **child}
            children['_'.join(filter(None, (part, s))) or 'block'] = child
        whole = {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': particle},
                 'children': children}
        return whole, textures, metas

    def _bounds(self, el: dict, part: str) -> dict:
        """The box a box fills, its part turned."""
        if not part:
            return el
        m, lo, hi = self.parts[part], el['from'], el['to']
        at = [[sum(m[i][k] * p[k] for k in range(3)) + m[i][3] * 16 for i in range(3)]
              for p in ((x, y, z) for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2]))]
        return {'from': [min(p[i] for p in at) for i in range(3)], 'to': [max(p[i] for p in at) for i in range(3)]}

    def view(self) -> dict:
        """How its item shows: sized to fit a slot, however far the block reaches out of its cube."""
        from .containers import display
        return display({'elements': [self._bounds(el, part) for _, el, part in self.elements]})

    def write(self, assets: Path, model: str, item: str = '') -> list[Path]:
        """Writes the model ({@code models/block/<model>.json}) and its textures under a mod's assets. {@code item}:
        also the model of the item of that name, sized to fit a slot (for a block that reaches out of its cube)."""
        from .export import model_json
        m, textures, metas = self.build()
        for part in m.get('children', {'': m}).values():
            no_flicker(part['elements'])
        out = [assets / 'models/block' / f'{model}.json']
        out[0].parent.mkdir(parents=True, exist_ok=True)
        out[0].write_text(model_json(m), encoding='utf-8')
        base = assets / 'textures' / self.path.split(':', 1)[1]
        for name, im in textures.items():
            p = base.with_name(base.name + ('_' + name if name else '') + '.png')
            p.parent.mkdir(parents=True, exist_ok=True)
            im.save(p)
            out.append(p)
            if name in metas:
                q = p.with_name(p.name + '.mcmeta')
                q.write_text(json.dumps(metas[name], indent=2) + '\n', encoding='utf-8')
                out.append(q)
        if item:
            p = assets / 'models/item' / f'{item}.json'
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(model_json({'parent': f'{self.path.split(":")[0]}:block/{model}', 'display': self.view()}), encoding='utf-8')
            out.append(p)
        return out
