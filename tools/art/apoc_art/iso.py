"""A small software renderer for previews: textured boxes seen from any angle, orthographic, flat light per face (the
way Minecraft shades entities and blocks). It draws the same boxes and UVs the game does, so a sheet can show a skin on
its model or a block model from its JSON before anyone opens a client. It is a preview, not the game: the in-game
screenshots are what decide.

World axes: +X to the viewer's right when facing the model's front, +Y up, +Z out of the front (Minecraft's south).
"""
from __future__ import annotations

import math
from dataclasses import dataclass, field

from PIL import Image, ImageDraw

Vec = tuple[float, float, float]


def add(a: Vec, b: Vec) -> Vec:
    return a[0] + b[0], a[1] + b[1], a[2] + b[2]


def sub(a: Vec, b: Vec) -> Vec:
    return a[0] - b[0], a[1] - b[1], a[2] - b[2]


def rot_x(p: Vec, pivot: Vec, deg: float) -> Vec:
    """Turns {@code p} about the X axis through {@code pivot}; positive tips the top towards +Z (forwards)."""
    a = math.radians(deg)
    y, z = p[1] - pivot[1], p[2] - pivot[2]
    return p[0], pivot[1] + y * math.cos(a) - z * math.sin(a), pivot[2] + y * math.sin(a) + z * math.cos(a)


def rot_z(p: Vec, pivot: Vec, deg: float) -> Vec:
    """Turns {@code p} about the Z axis through {@code pivot}; positive turns +X towards +Y."""
    a = math.radians(deg)
    x, y = p[0] - pivot[0], p[1] - pivot[1]
    return pivot[0] + x * math.cos(a) - y * math.sin(a), pivot[1] + x * math.sin(a) + y * math.cos(a), p[2]


@dataclass
class Face:
    """A textured quad: the tile's top-left lands on {@code p}; its width runs along {@code u}, its height along {@code v}.
    {@code normal} is the outward normal before any posing (used for the light)."""
    p: Vec
    u: Vec
    v: Vec
    tile: Image.Image
    normal: Vec
    emissive: bool = False


@dataclass
class Pose:
    """Rotations applied to a box, innermost first: each is ('x' or 'z', pivot, degrees)."""
    turns: list = field(default_factory=list)

    def apply(self, p: Vec) -> Vec:
        for axis, pivot, deg in self.turns:
            p = rot_x(p, pivot, deg) if axis == 'x' else rot_z(p, pivot, deg)
        return p


def entity_box(sheet: Image.Image, uv: tuple[int, int], size: tuple[int, int, int], lo: Vec, pose: Pose | None = None,
               inflate: float = 0.0) -> list[Face]:
    """The six faces of a model-part cube the way Minecraft maps a skin onto it. {@code size} is (w, h, d) in texels,
    {@code lo} the cube's minimum corner in world units (one texel = one unit)."""
    u0, v0 = uv
    w, h, d = size
    x0, y0, z0 = lo[0] - inflate, lo[1] - inflate, lo[2] - inflate
    x1, y1, z1 = lo[0] + w + inflate, lo[1] + h + inflate, lo[2] + d + inflate
    W, H, D = x1 - x0, y1 - y0, z1 - z0

    def tile(x, y, tw, th):
        return sheet.crop((x, y, x + tw, y + th))

    faces = [
        Face((x0, y1, z1), (W, 0, 0), (0, -H, 0), tile(u0 + d, v0 + d, w, h), (0, 0, 1)),            # front
        Face((x0, y1, z0), (0, 0, D), (0, -H, 0), tile(u0, v0 + d, d, h), (-1, 0, 0)),                 # right side
        Face((x1, y1, z1), (0, 0, -D), (0, -H, 0), tile(u0 + d + w, v0 + d, d, h), (1, 0, 0)),         # left side
        Face((x1, y1, z0), (-W, 0, 0), (0, -H, 0), tile(u0 + 2 * d + w, v0 + d, w, h), (0, 0, -1)),    # back
        Face((x0, y1, z0), (W, 0, 0), (0, 0, D), tile(u0 + d, v0, w, d), (0, 1, 0)),                   # top
        Face((x0, y0, z0), (W, 0, 0), (0, 0, D), tile(u0 + d + w, v0, w, d), (0, -1, 0)),              # bottom
    ]
    if pose:
        faces = [posed(f, pose) for f in faces]
    return faces


def posed(f: Face, pose: Pose) -> Face:
    p = pose.apply(f.p)
    pu = pose.apply(add(f.p, f.u))
    pv = pose.apply(add(f.p, f.v))
    n = sub(pose.apply(add(f.p, f.normal)), p)
    return Face(p, sub(pu, p), sub(pv, p), f.tile, n, f.emissive)


def block_faces(model: dict, textures: dict[str, Image.Image], offset: Vec = (0, 0, 0)) -> list[Face]:
    """The faces of a block model's elements (axis-aligned; no element rotation), in block units of 1/16. {@code textures}
    maps the model's texture variables (without '#') to 16x16 (or larger, square) images."""
    faces = []
    for el in model['elements']:
        (fx, fy, fz), (tx, ty, tz) = el['from'], el['to']
        x0, y0, z0 = fx + offset[0], fy + offset[1], fz + offset[2]
        x1, y1, z1 = tx + offset[0], ty + offset[1], tz + offset[2]
        dx, dy, dz = x1 - x0, y1 - y0, z1 - z0
        geo = {
            'north': ((x1, y1, z0), (-dx, 0, 0), (0, -dy, 0), (0, 0, -1)),
            'south': ((x0, y1, z1), (dx, 0, 0), (0, -dy, 0), (0, 0, 1)),
            'east': ((x1, y1, z1), (0, 0, -dz), (0, -dy, 0), (1, 0, 0)),
            'west': ((x0, y1, z0), (0, 0, dz), (0, -dy, 0), (-1, 0, 0)),
            'up': ((x0, y1, z0), (dx, 0, 0), (0, 0, dz), (0, 1, 0)),
            'down': ((x0, y0, z1), (dx, 0, 0), (0, 0, -dz), (0, -1, 0)),
        }
        for name, spec in el['faces'].items():
            img = textures[spec['texture'].lstrip('#')]
            k = img.width / 16
            u0, v0, u1, v1 = spec.get('uv', default_uv(name, el['from'], el['to']))
            t = img.crop((round(min(u0, u1) * k), round(min(v0, v1) * k), round(max(u0, u1) * k), round(max(v0, v1) * k)))
            if u0 > u1:
                t = t.transpose(Image.FLIP_LEFT_RIGHT)
            if v0 > v1:
                t = t.transpose(Image.FLIP_TOP_BOTTOM)
            rot = spec.get('rotation', 0)
            if rot:
                t = t.rotate(-rot, expand=True)
            p, u, v, n = geo[name]
            faces.append(Face(p, u, v, t, n, emissive=spec.get('apoc_emissive', False)))
    return faces


def default_uv(face: str, f, t):
    """Minecraft's UV when a face gives none: the element's own extent on that face."""
    (x0, y0, z0), (x1, y1, z1) = f, t
    return {
        'north': (16 - x1, 16 - y1, 16 - x0, 16 - y0),
        'south': (x0, 16 - y1, x1, 16 - y0),
        'east': (16 - z1, 16 - y1, 16 - z0, 16 - y0),
        'west': (z0, 16 - y1, z1, 16 - y0),
        'up': (x0, z0, x1, z1),
        'down': (x0, 16 - z1, x1, 16 - z0),
    }[face]


LIGHT = {(0, 1, 0): 1.0, (0, -1, 0): 0.5, (0, 0, 1): 0.8, (0, 0, -1): 0.8, (1, 0, 0): 0.6, (-1, 0, 0): 0.6}


def light_of(n: Vec) -> float:
    """Minecraft's fixed face shading, blended for faces that a pose has turned off the axes."""
    length = math.sqrt(sum(c * c for c in n)) or 1
    nx, ny, nz = (c / length for c in n)
    up = 1.0 if ny > 0 else 0.5
    return nx * nx * 0.6 + ny * ny * up + nz * nz * 0.8


def render(faces: list[Face], yaw: float = 30, pitch: float = 25, scale: float = 8, margin: int = 4,
           shading: bool = True) -> Image.Image:
    """Draws the faces seen from {@code yaw} degrees round (positive shows the -X side, the model's right) and
    {@code pitch} degrees above, at {@code scale} pixels per unit. Returns a tightly cropped RGBA image."""
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def cam(p: Vec) -> Vec:
        x = p[0] * cy + p[2] * sy
        z = -p[0] * sy + p[2] * cy
        y = p[1] * cp - z * sp
        z2 = p[1] * sp + z * cp
        return x, y, z2

    def to_screen(p: Vec):
        x, y, _ = cam(p)
        return x * scale, -y * scale

    items = []
    for f in faces:
        n = cam(f.normal)
        if n[2] <= 1e-6:
            continue
        corners = [f.p, add(f.p, f.u), add(add(f.p, f.u), f.v), add(f.p, f.v)]
        depth = sum(cam(c)[2] for c in corners) / 4
        items.append((depth, f, [to_screen(c) for c in corners]))
    if not items:
        return Image.new('RGBA', (1, 1))
    xs = [x for _, _, cs in items for x, _ in cs]
    ys = [y for _, _, cs in items for _, y in cs]
    ox, oy = math.floor(min(xs)) - margin, math.floor(min(ys)) - margin
    W, H = math.ceil(max(xs)) - ox + margin, math.ceil(max(ys)) - oy + margin
    out = Image.new('RGBA', (W, H))
    items.sort(key=lambda it: it[0])
    for _, f, cs in items:
        tile = f.tile.convert('RGBA')
        if shading and not f.emissive:
            k = light_of(f.normal)
            r, g, b, a = tile.split()
            r, g, b = (ch.point(lambda c: round(c * k)) for ch in (r, g, b))
            tile = Image.merge('RGBA', (r, g, b, a))
        draw_face(out, tile, [(x - ox, y - oy) for x, y in cs])
    return out


def draw_face(out: Image.Image, tile: Image.Image, cs) -> None:
    """Maps {@code tile} onto the screen quad {@code cs} (top-left, top-right, bottom-right, bottom-left)."""
    tw, th = tile.size
    if tw == 0 or th == 0:
        return
    # Pad by one texel (edges repeated) so the quad can be drawn a little oversize without a seam.
    padded = Image.new('RGBA', (tw + 2, th + 2))
    padded.paste(tile, (1, 1))
    padded.paste(tile.crop((0, 0, tw, 1)), (1, 0))
    padded.paste(tile.crop((0, th - 1, tw, th)), (1, th + 1))
    padded.paste(padded.crop((1, 0, 2, th + 2)), (0, 0))
    padded.paste(padded.crop((tw, 0, tw + 1, th + 2)), (tw + 1, 0))
    (ax, ay), (bx, by), _, (dx, dy) = cs
    ux, uy = (bx - ax) / tw, (by - ay) / tw
    vx, vy = (dx - ax) / th, (dy - ay) / th
    det = ux * vy - vx * uy
    if abs(det) < 1e-9:
        return
    i11, i12, i21, i22 = vy / det, -vx / det, -uy / det, ux / det
    xs, ys = [c[0] for c in cs], [c[1] for c in cs]
    bx0, by0 = math.floor(min(xs)) - 1, math.floor(min(ys)) - 1
    bw, bh = math.ceil(max(xs)) - bx0 + 2, math.ceil(max(ys)) - by0 + 2
    # Pillow samples output pixel centres (x + .5, y + .5); those are screen (x + .5 + bx0, ...) -> texel (+1: padding).
    sx0, sy0 = bx0 - ax, by0 - ay
    data = (i11, i12, i11 * sx0 + i12 * sy0 + 1, i21, i22, i21 * sx0 + i22 * sy0 + 1)
    face = padded.transform((bw, bh), Image.AFFINE, data, resample=Image.NEAREST)
    mask = Image.new('L', (bw, bh))
    grow = 0.5
    cxm, cym = sum(xs) / 4, sum(ys) / 4
    poly = []
    for x, y in cs:
        ddx, ddy = x - cxm, y - cym
        dist = math.hypot(ddx, ddy) or 1
        poly.append((x + ddx / dist * grow - bx0, y + ddy / dist * grow - by0))
    ImageDraw.Draw(mask).polygon(poly, fill=255)
    alpha = face.getchannel('A')
    face.putalpha(Image.composite(alpha, Image.new('L', (bw, bh)), mask))
    out.alpha_composite(face, (bx0, by0))


# --- Things put together at any angle, and pixel by pixel ------------------------------------------------------------------

def carried(f: Face, at) -> Face:
    """{@code f} where {@code at(point)} puts each of its points; the corners keep to a parallelogram."""
    p = at(f.p)
    return Face(p, sub(at(add(f.p, f.u)), p), sub(at(add(f.p, f.v)), p), f.tile, sub(at(add(f.p, f.normal)), p), f.emissive)


def model_faces(model: dict, textures: dict[str, Image.Image]) -> list[Face]:
    """As {@link block_faces}, for models with boxes turned and parts turned as a whole (see blockmodel), and boxes
    that glow."""
    faces = []
    for part in model.get('children', {'': model}).values():
        m = part.get('transform', {}).get('matrix')
        for el in part['elements']:
            box = block_faces({'elements': [el]}, textures)
            if turn := el.get('rotation'):
                a, b = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[turn['axis']]
                c, s, o = math.cos(math.radians(turn['angle'])), math.sin(math.radians(turn['angle'])), turn['origin']

                def spin(p, a=a, b=b, c=c, s=s, o=o):
                    q, u, v = list(p), p[a] - o[a], p[b] - o[b]
                    q[a], q[b] = o[a] + u * c - v * s, o[b] + u * s + v * c
                    return tuple(q)
                box = [carried(f, spin) for f in box]
            if m:
                box = [carried(f, lambda p: tuple(sum(m[i][k] * p[k] for k in range(3)) + m[i][3] * 16 for i in range(3))) for f in box]
            for f in box:
                f.emissive = 'block_light' in el.get('neoforge_data', {})
            faces += box
    return faces


def solid(faces: list[Face], yaw: float = 30, pitch: float = 25, scale: float = 8, margin: int = 4, smooth: int = 2) -> Image.Image:
    """As {@link render}, but each pixel shows what is nearest, so things may run into one another. Slow; {@code smooth}:
    how many times finer it is drawn."""
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    k = scale * smooth

    def cam(p: Vec) -> Vec:
        z = -p[0] * sy + p[2] * cy
        return (p[0] * cy + p[2] * sy) * k, (z * sp - p[1] * cp) * k, p[1] * sp + z * cp

    quads = []
    for f in faces:
        p, u, v = cam(f.p), cam(f.u), cam(f.v)
        if cam(f.normal)[2] > 1e-6:
            quads.append((f, p, u, v))
    xs = [p[0] + a * u[0] + b * v[0] for _, p, u, v in quads for a in (0, 1) for b in (0, 1)]
    ys = [p[1] + a * u[1] + b * v[1] for _, p, u, v in quads for a in (0, 1) for b in (0, 1)]
    ox, oy = math.floor(min(xs) / smooth) * smooth - margin * smooth, math.floor(min(ys) / smooth) * smooth - margin * smooth
    W, H = (math.ceil((max(xs) - ox) / smooth) + margin) * smooth, (math.ceil((max(ys) - oy) / smooth) + margin) * smooth
    out = Image.new('RGBA', (W, H))
    px, near = out.load(), [-1e9] * (W * H)
    for f, p, u, v in quads:
        det = u[0] * v[1] - v[0] * u[1]
        if abs(det) < 1e-9:
            continue
        tile, (tw, th) = f.tile.convert('RGBA').load(), f.tile.size
        lit = 1 if f.emissive else light_of(f.normal)
        corners = [(p[0] + a * u[0] + b * v[0] - ox, p[1] + a * u[1] + b * v[1] - oy) for a in (0, 1) for b in (0, 1)]
        x0, x1 = math.floor(min(c[0] for c in corners)), math.ceil(max(c[0] for c in corners))
        for y in range(math.floor(min(c[1] for c in corners)), math.ceil(max(c[1] for c in corners))):
            for x in range(x0, x1):
                dx, dy = x + 0.5 + ox - p[0], y + 0.5 + oy - p[1]
                a, b = (dx * v[1] - dy * v[0]) / det, (dy * u[0] - dx * u[1]) / det
                if not (0 <= a < 1 and 0 <= b < 1):
                    continue
                z = p[2] + a * u[2] + b * v[2]
                if z <= near[y * W + x]:
                    continue
                c = tile[int(a * tw), int(b * th)]
                if c[3] > 25:
                    near[y * W + x] = z
                    px[x, y] = (round(c[0] * lit), round(c[1] * lit), round(c[2] * lit), 255)
    return out.convert('RGBa').resize((W // smooth, H // smooth), Image.BOX).convert('RGBA')


def first_person(faces: list[Face], w: int, h: int, ground: tuple, fov: float = 70, smooth: int = 2) -> Image.Image:
    """The faces as an eye at the origin that looks to -Z sees them (the game draws what is in the hand so, at 70 degrees)."""
    W, H = w * smooth, h * smooth
    far = H / 2 / math.tan(math.radians(fov / 2))
    out = Image.new('RGBA', (W, H), ground)
    px, near = out.load(), [0.0] * (W * H)

    def cross(a, b):
        return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]

    def dot(a, b):
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    for f in faces:
        n, along, down = cross(f.u, f.v), cross(f.v, f.p), cross(f.p, f.u)
        corners = [f.p, add(f.p, f.u), add(f.p, f.v), add(add(f.p, f.u), f.v)]
        if dot(f.normal, f.p) >= 0 or any(c[2] > -0.05 for c in corners):
            continue
        xs, ys = [W / 2 - c[0] / c[2] * far for c in corners], [H / 2 + c[1] / c[2] * far for c in corners]
        tile, (tw, th) = f.tile.convert('RGBA').load(), f.tile.size
        lit = 1 if f.emissive else light_of(f.normal)
        for y in range(max(0, int(min(ys))), min(H, int(max(ys)) + 1)):
            for x in range(max(0, int(min(xs))), min(W, int(max(xs)) + 1)):
                d = ((x + 0.5 - W / 2) / far, (H / 2 - y - 0.5) / far, -1)
                k = dot(d, n)
                if abs(k) < 1e-12:
                    continue
                a, b, close = dot(d, along) / k, dot(d, down) / k, k / dot(f.p, n)
                if 0 <= a < 1 and 0 <= b < 1 and close > near[y * W + x]:
                    c = tile[int(a * tw), int(b * th)]
                    if c[3] > 25:
                        near[y * W + x] = close
                        px[x, y] = (round(c[0] * lit), round(c[1] * lit), round(c[2] * lit), 255)
    return out.resize((w, h), Image.BOX)
