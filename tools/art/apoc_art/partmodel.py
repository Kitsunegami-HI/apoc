"""Entity models in code: shape and paint written together, then split into what the game wants, a Java layer definition
(vanilla ModelParts) and the textures it reads.

Shapes are written in "up" space: x to the model's left, h the height above the ground, z to the back (the front is -z),
one unit a sixteenth of a block. The game's model space is the same with y = -h. Beside plain boxes there are plates (any
flat convex polygon in space, cut out of a thin box by the texture's alpha) and beams (a bar from one point to another),
which is what makes slanted hulls possible. A mirrored twin shares its original's texture.

A painter is called once per texel with a Texel and answers a colour, None (see-through), or Lit(colour, glow): a texel
that also goes on the glow layer.
"""
from __future__ import annotations

import math
from dataclasses import dataclass, field
from typing import Callable, NamedTuple

from .px import Canvas, Colour

Vec = tuple[float, float, float]
FACES = ('DOWN', 'UP', 'WEST', 'NORTH', 'EAST', 'SOUTH')
"""Vanilla's names. DOWN is the face at the least y, which is the top of the thing: y points down in model space."""
TOP, BOTTOM = 'DOWN', 'UP'


class Lit(NamedTuple):
    colour: Colour
    glow: Colour


class Texel(NamedTuple):
    face: str
    i: int              # column and row on the face as it reads from outside, upright
    j: int
    w: int              # the face's size in texels
    h: int
    x: float            # the texel's place on the model at rest, in up space
    up: float
    z: float


Painter = Callable[[Texel], 'Colour | Lit | None']


# --- Vectors -----------------------------------------------------------------------------------------------------------

def add(a: Vec, b: Vec) -> Vec:
    return a[0] + b[0], a[1] + b[1], a[2] + b[2]


def sub(a: Vec, b: Vec) -> Vec:
    return a[0] - b[0], a[1] - b[1], a[2] - b[2]


def mul(a: Vec, k: float) -> Vec:
    return a[0] * k, a[1] * k, a[2] * k


def dot(a: Vec, b: Vec) -> float:
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a: Vec, b: Vec) -> Vec:
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def unit(a: Vec) -> Vec:
    return mul(a, 1 / math.sqrt(dot(a, a)))


def flip(p: Vec) -> Vec:
    """Up space to model space, and back."""
    return p[0], -p[1], p[2]


def euler(ex: Vec, ey: Vec, ez: Vec) -> Vec:
    """The (xRot, yRot, zRot) that turns the axes onto ex, ey, ez the way ModelPart does (x first, then y, then z)."""
    if abs(ex[2]) > 1 - 1e-9:           # x turned onto z: one angle of the three is spare
        return math.atan2(-ey[0] * ex[2], ey[1]), -math.copysign(math.pi / 2, ex[2]), 0.0
    b = math.asin(max(-1.0, min(1.0, -ex[2])))
    return math.atan2(ey[2], ez[2]), b, math.atan2(ex[1], ex[0])


def matrix(rot: Vec):
    (a, b, c) = rot
    ca, sa, cb, sb, cc, sc = math.cos(a), math.sin(a), math.cos(b), math.sin(b), math.cos(c), math.sin(c)
    return ((cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa),
            (sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa),
            (-sb, cb * sa, cb * ca))


def turn(m, p: Vec) -> Vec:
    return tuple(m[r][0] * p[0] + m[r][1] * p[1] + m[r][2] * p[2] for r in range(3))


# --- The model ---------------------------------------------------------------------------------------------------------

@dataclass
class Cube:
    lo: Vec                         # least corner, in its part's space
    size: Vec
    faces: tuple[str, ...]
    painter: Painter | None
    share: str | None = None        # cubes with the same key read the same texels
    mirror: bool = False
    twin: 'Cube | None' = None      # what a mirrored cube copies
    uv: tuple[int, int] = (0, 0)

    @property
    def net(self) -> tuple[int, int]:
        w, h, d = (math.ceil(v - 1e-6) for v in self.size)
        if abs(w - self.size[0]) > 1e-6 or abs(d - self.size[2]) > 1e-6:
            raise ValueError(f'a cube must be whole texels wide and deep, or its faces read past their own texels: {self.size}')
        return 2 * (w + d), h + d


@dataclass
class Part:
    name: str
    parent: 'Part | None'
    pivot: Vec = (0, 0, 0)          # in the parent's space (model space, y down)
    rot: Vec = (0, 0, 0)
    cubes: list[Cube] = field(default_factory=list)
    children: list['Part'] = field(default_factory=list)
    public: bool = False            # a part the game drives by name

    def to_model(self, p: Vec, pose: dict[str, Vec] | None = None) -> Vec:
        """A point of this part in model space; {@code pose} adds rotations to parts by name."""
        rot = self.rot
        if pose and self.name in pose:
            rot = add(rot, pose[self.name])
        p = add(turn(matrix(rot), p), self.pivot)
        return self.parent.to_model(p, pose) if self.parent else p

    def direction(self, v: Vec, pose: dict[str, Vec] | None = None) -> Vec:
        return sub(self.to_model(v, pose), self.to_model((0, 0, 0), pose))

    def walk(self):
        yield self
        for c in self.children:
            yield from c.walk()


class Model:
    def __init__(self):
        self.root = Part('root', None)
        self.count = 0

    # --- Parts

    def group(self, name: str, pivot: Vec = (0, 0, 0), parent: Part | None = None) -> Part:
        """A named part the game moves, its pivot given in up space (from the model's origin)."""
        parent = parent or self.root
        part = Part(name, parent, sub(flip(pivot), self.origin(parent)), public=True)
        parent.children.append(part)
        return part

    @staticmethod
    def origin(part: Part) -> Vec:
        return part.to_model((0, 0, 0))

    def child(self, part: Part, pivot: Vec, rot: Vec) -> Part:
        """An unnamed, turned part; {@code pivot} in model space from the model's origin. Groups rest unturned, so a
        group's space is the model's, moved."""
        self.count += 1
        c = Part(f'p{self.count}', part, sub(pivot, self.origin(part)), rot)
        part.children.append(c)
        return c

    # --- Shapes

    def box(self, part: Part, x: tuple, h: tuple, z: tuple, painter: Painter, faces=FACES, share: str | None = None,
            both: bool = False) -> None:
        """A box from x[0] to x[1] and so on, in up space. {@code both} adds its twin across the middle."""
        o = self.origin(part)
        lo = sub((x[0], -h[1], z[0]), o)
        cube = Cube(lo, (x[1] - x[0], h[1] - h[0], z[1] - z[0]), tuple(faces), painter, share)
        part.cubes.append(cube)
        if both:
            part.cubes.append(Cube((-x[1] - o[0], lo[1], lo[2]), cube.size, cube.faces, None, None, True, cube))

    def turned(self, part: Part, centre: Vec, size: Vec, rot: Vec, painter: Painter, faces=FACES,
               share: str | None = None, both: bool = False) -> None:
        """A box about {@code centre} (up space), turned by {@code rot} (model space angles, radians)."""
        self._add(part, flip(centre), rot, Cube(mul(size, -0.5), size, tuple(faces), painter, share), both)

    def beam(self, part: Part, a: Vec, b: Vec, w: float, d: float, painter: Painter, towards: Vec = (0, 1, 0),
             share: str | None = None, both: bool = False, ends: bool = False, over: float = 0.0) -> None:
        """A bar from a to b, w wide and d deep, its NORTH face looking {@code towards} (up space)."""
        ma, mb = flip(a), flip(b)
        ey = unit(sub(mb, ma))
        n = flip(towards)
        n = sub(n, mul(ey, dot(n, ey)))
        if dot(n, n) < 1e-6:
            n = sub((1, 0, 0), mul(ey, ey[0]))
        ez = mul(unit(n), -1)
        ex = cross(ey, ez)
        length = math.sqrt(dot(sub(mb, ma), sub(mb, ma))) + 2 * over
        faces = ('WEST', 'NORTH', 'EAST', 'SOUTH') + (('DOWN', 'UP') if ends else ())
        self._add(part, sub(ma, mul(ey, over)), euler(ex, ey, ez),
                  Cube((-w / 2, 0, -d / 2), (w, length, d), faces, painter, share), both)

    def plate(self, part: Part, pts: list[Vec], away: Vec, outside: Painter | None, inside: Painter | None = None,
              thick: float = 1.0, grow: float = 0.6, both: bool = False, proud: float = 0.0,
              hole: Callable[[float, float, float], bool] | None = None) -> None:
        """A flat plate: the polygon {@code pts} (up space), facing away from the point {@code away}; {@code outside}
        paints that face, {@code inside} the other. {@code hole} says which places are cut out of it."""
        m = [flip(p) for p in pts]
        n = unit(cross(sub(m[1], m[0]), sub(m[2], m[0])))
        if dot(n, sub(m[0], flip(away))) < 0:
            n = mul(n, -1)
        ez = mul(n, -1)
        ex = cross(n, (0, 1, 0))
        ex = unit(ex) if dot(ex, ex) > 1e-6 else (1, 0, 0)
        ey = cross(ez, ex)
        if ey[1] < -1e-6:
            ex, ey = mul(ex, -1), mul(ey, -1)
        s = [dot(sub(p, m[0]), ex) for p in m]
        t = [dot(sub(p, m[0]), ey) for p in m]
        w, h = math.ceil(max(s) - min(s) + 2 * grow - 1e-6), math.ceil(max(t) - min(t) + 2 * grow - 1e-6)
        s0, t0 = (max(s) + min(s) - w) / 2, (max(t) + min(t) - h) / 2
        o = add(add(add(m[0], mul(ex, s0)), mul(ey, t0)), mul(n, proud))
        poly = [(a - s0, b - t0) for a, b in zip(s, t)]
        area = sum(poly[k][0] * poly[(k + 1) % len(poly)][1] - poly[(k + 1) % len(poly)][0] * poly[k][1] for k in range(len(poly)))
        sign = 1 if area > 0 else -1

        def within(x: float, y: float) -> bool:
            for k in range(len(poly)):
                (ax, ay), (bx, by) = poly[k], poly[(k + 1) % len(poly)]
                dx, dy = bx - ax, by - ay
                if sign * (dx * (y - ay) - dy * (x - ax)) / math.hypot(dx, dy) < -grow:
                    return False
            return True

        def paint(tx: Texel):
            px = tx.i + 0.5 if tx.face == 'NORTH' else tx.w - tx.i - 0.5
            if not within(px, tx.j + 0.5) or (hole and hole(tx.x, tx.up, tx.z)):
                return None
            f = outside if tx.face == 'NORTH' else inside
            return f(tx) if f else None
        faces = tuple(f for f, p in (('NORTH', outside), ('SOUTH', inside)) if p)
        self._add(part, o, euler(ex, ey, ez), Cube((0, 0, 0), (w, h, thick), faces, paint), both)

    def _add(self, part: Part, pivot: Vec, rot: Vec, cube: Cube, both: bool) -> None:
        lo, size = cube.lo, cube.size
        if not any(abs(r) > 1e-9 for r in rot):     # not turned after all: it needs no part of its own
            o = self.origin(part)
            cube.lo = sub(add(lo, pivot), o)
            part.cubes.append(cube)
            if both:
                part.cubes.append(Cube((-lo[0] - size[0] - pivot[0] - o[0], cube.lo[1], cube.lo[2]), size, cube.faces,
                                       None, None, True, cube))
            return
        self.child(part, pivot, rot).cubes.append(cube)
        if both:
            self.child(part, (-pivot[0], pivot[1], pivot[2]), (rot[0], -rot[1], -rot[2])).cubes.append(
                Cube((-lo[0] - size[0], lo[1], lo[2]), size, cube.faces, None, None, True, cube))

    def mirrored(self, part: Part, rename: Callable[[str], str]) -> Part:
        """A copy of a named group and all under it on the other side, every texture shared."""
        def copy(p: Part, parent: Part) -> Part:
            if p.public:
                name = rename(p.name)
            else:
                self.count += 1
                name = f'p{self.count}'
            q = Part(name, parent, (-p.pivot[0], p.pivot[1], p.pivot[2]), (p.rot[0], -p.rot[1], -p.rot[2]), public=p.public)
            for c in p.cubes:
                q.cubes.append(Cube((-c.lo[0] - c.size[0], c.lo[1], c.lo[2]), c.size, c.faces, None, None, not c.mirror,
                                    c.twin or c))
            q.children = [copy(k, q) for k in p.children]
            return q
        twin = copy(part, part.parent)
        part.parent.children.append(twin)
        return twin

    # --- Texture

    def cubes(self):
        for part in self.root.walk():
            for c in part.cubes:
                yield part, c

    def paint(self, size: int) -> tuple[Canvas, Canvas]:
        """Packs every cube's net into a square texture, paints it, and returns the texture and its glow layer."""
        slots: dict[object, tuple[int, int]] = {}
        for _, c in self.cubes():
            if c.twin is None:
                key = c.share or id(c)
                w, h = c.net
                old = slots.get(key, (0, 0))
                slots[key] = (max(w, old[0]), max(h, old[1]))
        at: dict[object, tuple[int, int]] = {}
        x = y = row = 0
        for key, (w, h) in sorted(slots.items(), key=lambda kv: (-kv[1][1], -kv[1][0])):
            if x + w > size:
                x, y, row = 0, y + row, 0
            if y + h > size:
                raise ValueError(f'the texture is full at {y + h} of {size}')
            at[key] = (x, y)
            x, row = x + w, max(row, h)
        self.used = y + row
        base, glow = Canvas(size, size), Canvas(size, size)
        done: set = set()
        for part, c in self.cubes():
            if c.twin is not None:
                continue
            key = c.share or id(c)
            c.uv = at[key]
            w, h, d = (math.ceil(v - 1e-6) for v in c.size)
            for face, u0, v0, fw, fh in net(c.uv, w, h, d):
                if face not in c.faces:
                    continue
                for j in range(fh):
                    for i in range(fw):
                        if (u0 + i, v0 + j) in done:
                            continue        # shared: the first (or longer) cube has painted here
                        p = part.to_model(local(face, i + 0.5, j + 0.5, c, w, h, d))
                        got = c.painter(Texel(face, i, j, fw, fh, p[0], -p[1], p[2]))
                        done.add((u0 + i, v0 + j))
                        if isinstance(got, Lit):
                            base.put(u0 + i, v0 + j, got.colour)
                            glow.put(u0 + i, v0 + j, got.glow)
                        elif got is not None:
                            base.put(u0 + i, v0 + j, got)
        for _, c in self.cubes():
            if c.twin is not None:
                c.uv = c.twin.uv
        return base, glow

    # --- Java

    def java(self, ground: float = 24) -> list[str]:
        """The body of createBodyLayer: one addOrReplaceChild per part, parents before children. {@code ground} is the y
        the model stands on, 24 for every vanilla entity."""
        out: list[str] = []

        def num(v: float) -> str:
            v = round(v, 4) + 0.0
            return f'{v:.4f}'.rstrip('0').rstrip('.') + 'F'

        def visit(part: Part, var: str) -> None:
            for k in part.children:
                cubes = 'CubeListBuilder.create()'
                uv = None
                for c in k.cubes:
                    if c.mirror:
                        cubes += '.mirror()'
                    if c.uv != uv:
                        cubes += f'.texOffs({c.uv[0]}, {c.uv[1]})'
                        uv = c.uv
                    faces = '' if set(c.faces) == set(FACES) else ', ' + face_set(c.faces)
                    cubes += f'.addBox({", ".join(num(v) for v in (*c.lo, *c.size))}{faces})'
                    if c.mirror:
                        cubes += '.mirror(false)'
                x, y, z = k.pivot
                pivot = (x, y + (ground if part is self.root else 0), z)
                pose = 'PartPose.ZERO'
                if any(abs(r) > 1e-6 for r in k.rot):
                    pose = f'PartPose.offsetAndRotation({", ".join(num(v) for v in (*pivot, *k.rot))})'
                elif any(abs(v) > 1e-6 for v in pivot):
                    pose = f'PartPose.offset({", ".join(num(v) for v in pivot)})'
                call = f'{var}.addOrReplaceChild("{k.name}", {cubes}, {pose});'
                if k.children:
                    out.append(f'PartDefinition {camel(k.name)} = {call}')
                    visit(k, camel(k.name))
                else:
                    out.append(call)
        visit(self.root, 'root')
        return out


def camel(name: str) -> str:
    head, *tail = name.split('_')
    return head + ''.join(t.capitalize() for t in tail)


SETS = {frozenset(('WEST', 'NORTH', 'EAST', 'SOUTH')): 'SIDES', frozenset(('NORTH',)): 'FRONT',
        frozenset(('SOUTH',)): 'BACK'}


def face_set(faces: tuple[str, ...]) -> str:
    if frozenset(faces) in SETS:
        return SETS[frozenset(faces)]
    return 'EnumSet.of(' + ', '.join(f'Direction.{f}' for f in FACES if f in faces) + ')'


def net(uv: tuple[int, int], w: int, h: int, d: int):
    """Vanilla's cube unwrapped: each face with its corner and size on the texture."""
    u, v = uv
    yield 'DOWN', u + d, v, w, d
    yield 'UP', u + d + w, v, w, d
    yield 'WEST', u, v + d, d, h
    yield 'NORTH', u + d, v + d, w, h
    yield 'EAST', u + d + w, v + d, d, h
    yield 'SOUTH', u + 2 * d + w, v + d, w, h


def local(face: str, i: float, j: float, c: Cube, w: int, h: int, d: int) -> Vec:
    """Where a point of a face's texture lies on the cube, in its part's space (vanilla's vertex order)."""
    x0, y0, z0 = c.lo
    if face == 'NORTH':
        return x0 + i, y0 + j, z0
    if face == 'SOUTH':
        return x0 + (w - i), y0 + j, z0 + c.size[2]
    if face == 'WEST':
        return x0, y0 + j, z0 + (d - i)
    if face == 'EAST':
        return x0 + c.size[0], y0 + j, z0 + i
    if face == 'DOWN':
        return x0 + i, y0, z0 + (d - j)
    return x0 + i, y0 + c.size[1], z0 + (d - j)
