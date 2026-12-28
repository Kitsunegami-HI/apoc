"""The sheet of the water's infected (``drowned_kinds``) for the owner to look at. It draws a body and its growth as the game
does, posed by the same parts, nearest first, both sides of every face, the glow added on top; nothing of this goes into the
mod. ``apoc-art drowned-sheet <file.jpg>`` writes it.
"""
from __future__ import annotations

import math
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from . import drowned_kinds, infected, iso, optics_sheet
from .partmodel import FACES, Cube, Model, add, local, net
from . import palette as P
from .px import Canvas, h01
from .skin import BODY, CORE, HEAD, LEFT_ARM, LEFT_LEG, RIGHT_ARM, RIGHT_LEG, Part

CORE_GLOW, GROWTH_GLOW = 0.62, 0.7
"""How bright the core and what grows glow: the game has 0.3 for a core that is whole and 1 for one nearly gone, 0.7 for a growth."""


# --- What is drawn: textured parallelograms --------------------------------------------------------------------------------------

@dataclass
class Quad:
    p: np.ndarray                   # the tile's top left corner in the world, and its two edges: x right, y up, z out to the viewer
    u: np.ndarray
    v: np.ndarray
    n: np.ndarray
    tile: np.ndarray                # h, w, rgba, 0-255
    glow: np.ndarray | None
    bright: float
    size: tuple[float, float]       # in texels, which may be a broken number


def body_model() -> Model:
    """``InfectedModel``'s body, in the space the growths are written in."""
    m = Model()
    trunk = m.group('body', (0, 12, 0))
    on = {'body': trunk, 'head': m.group('head', (0, 24, 0), trunk), 'right_arm': m.group('right_arm', (-5, 22, 0), trunk),
          'left_arm': m.group('left_arm', (5, 22, 0), trunk), 'right_leg': m.group('right_leg', (-1.9, 12, 0)), 'left_leg': m.group('left_leg', (1.9, 12, 0))}
    for name, cube, lo in (('body', BODY, (-4, -12, -2)), ('head', HEAD, (-4, -8, -4)), ('head', CORE, (-2, -7, -4.6)), ('right_arm', RIGHT_ARM, (-3, -2, -2)),
                           ('left_arm', LEFT_ARM, (-1, -2, -2)), ('right_leg', RIGHT_LEG, (-2, 0, -2)), ('left_leg', LEFT_LEG, (-2, 0, -2))):
        on[name].cubes.append(Cube(lo, (cube.w, cube.h, cube.d), FACES, None, uv=(cube.u, cube.v)))
    return m


def quads(model: Model, sheet: Canvas, glow: Canvas | None, pose: dict, at, bright: float, hide=()) -> list[Quad]:
    """``pose``: a part's turns in degrees as the game's animations give them; ``at`` takes a point of the figure into the world."""
    tex, lit = np.asarray(sheet.img, float), None if glow is None else np.asarray(glow.img, float)
    turns = {k: tuple(math.radians(a) for a in v) for k, v in pose.items()}
    out = []

    def hidden(part) -> bool:
        return part.name in hide or part.parent is not None and hidden(part.parent)
    for part, c in model.cubes():
        if hidden(part):
            continue
        w, h, d = (math.ceil(v - 1e-6) for v in c.size)
        for face, u0, v0, fw, fh in net(c.uv, w, h, d):
            if face not in c.faces:
                continue
            tall = fh if face in ('DOWN', 'UP') else c.size[1]
            corners = [local(face, i, j, c, w, h, d) for i, j in ((0, 0), (fw, 0), (0, tall))]
            world = [np.array(at((q[0], -q[1], -q[2]))) for q in (part.to_model(p, turns) for p in corners)]
            u, v = world[1] - world[0], world[2] - world[0]
            n = np.cross(v, u)
            tile = tex[v0:v0 + fh, u0:u0 + fw]
            shine = None if lit is None else lit[v0:v0 + fh, u0:u0 + fw]
            if tile[..., 3].any():
                out.append(Quad(world[0], u, v, n / (np.linalg.norm(n) or 1), tile, shine if shine is not None and shine[..., 3].any() else None, bright, (fw, tall)))
    return out


@dataclass
class Figure:
    """One of them: a kind or a look, how it stands, and where."""
    body: Canvas
    glow: Canvas
    growth: object
    size: int = 64
    pose: dict = field(default_factory=dict)
    turns: tuple = ()               # ('x' or 'z', pivot, degrees) of the whole figure, one after another
    move: tuple = (0, 0, 0)
    hide: tuple = ()

    def quads(self, core: float = CORE_GLOW, growth: float = GROWTH_GLOW) -> list[Quad]:
        def at(p):
            for axis, pivot, deg in self.turns:
                p = (iso.rot_x if axis == 'x' else iso.rot_z)(p, pivot, deg)
            return add(p, self.move)
        out = quads(body_model(), self.body, self.glow, self.pose, at, core)
        if self.growth is not None:
            sheet, lit = self.growth.model.paint(self.size)
            out += quads(self.growth.model, sheet, lit, self.pose, at, growth, self.hide)
        return out


def light(n) -> float:
    return float(n[0] ** 2 * 0.62 + n[1] ** 2 * (1.0 if n[1] > 0 else 0.5) + n[2] ** 2 * 0.86)


def draw(items: list[Quad], w: int, h: int, origin, scale: float, yaw: float = 25, pitch: float = 10, dark: float = 1.0, smooth: int = 2,
         sea=None) -> Image.Image:
    """What a camera ``yaw`` degrees round to the figure's right and ``pitch`` above sees, ``scale`` pixels to a texel; the world's
    origin is at the pixel ``origin``. ``sea``: (height, colour, how much of it at the surface, how much more per texel down)."""
    k = scale * smooth
    W, H = w * smooth, h * smooth
    cy, sy, cp, sp = (f(math.radians(a)) for a in (yaw, pitch) for f in (math.cos, math.sin))
    turn = np.array(((cy * k, 0, sy * k), (-sy * sp * k, -cp * k, cy * sp * k), (-sy * cp, sp, cy * cp)))
    out, near = np.zeros((H, W, 4)), np.full((H, W), -1e9)
    high = np.zeros((H, W))
    o = np.array((origin[0] * smooth, origin[1] * smooth, 0))
    for q in items:
        p, u, v = turn @ q.p + o, turn @ q.u, turn @ q.v
        det = u[0] * v[1] - v[0] * u[1]
        if abs(det) < 1e-6:
            continue
        xs, ys = [p[0] + a * u[0] + b * v[0] for a in (0, 1) for b in (0, 1)], [p[1] + a * u[1] + b * v[1] for a in (0, 1) for b in (0, 1)]
        x0, x1, y0, y1 = max(0, math.floor(min(xs))), min(W, math.ceil(max(xs)) + 1), max(0, math.floor(min(ys))), min(H, math.ceil(max(ys)) + 1)
        if x0 >= x1 or y0 >= y1:
            continue
        dx, dy = np.arange(x0, x1)[None, :] + 0.5 - p[0], np.arange(y0, y1)[:, None] + 0.5 - p[1]
        a, b = (dx * v[1] - dy * v[0]) / det, (dy * u[0] - dx * u[1]) / det
        z = p[2] + a * u[2] + b * v[2]
        th, tw = q.tile.shape[:2]
        i, j = np.clip((a * q.size[0]).astype(int), 0, tw - 1), np.clip((b * q.size[1]).astype(int), 0, th - 1)
        texel = q.tile[j, i]
        see = (a >= 0) & (a < 1) & (b >= 0) & (b < 1) & (texel[..., 3] > 25) & (z > near[y0:y1, x0:x1])
        colour = texel[..., :3] * light(q.n) * dark
        if q.glow is not None:
            g = q.glow[j, i]
            colour = colour + g[..., :3] * (g[..., 3:] / 255) * q.bright
        near[y0:y1, x0:x1][see] = z[see]
        high[y0:y1, x0:x1][see] = (q.p[1] + a * q.u[1] + b * q.v[1])[see]
        out[y0:y1, x0:x1][see] = np.concatenate((np.minimum(colour, 255), np.full((*see.shape, 1), 255.0)), -1)[see]
    if sea:
        level, tint, first, more = sea
        deep = level - high
        f = np.where(deep > 0, np.minimum(first + deep * more, 0.93), 0)[..., None]
        out[..., :3] = out[..., :3] * (1 - f) + np.array(tint[:3]) * f * (out[..., 3:] > 0)
    return Image.fromarray(out.round().astype('uint8'), 'RGBA').convert('RGBa').resize((w, h), Image.BOX).convert('RGBA')


# --- The sheet ----------------------------------------------------------------------------------------------------------------------

W = 1600
GROUND, NIGHT, INK, FAINT = (38, 41, 47), (0, 0, 0), (246, 246, 242), (196, 200, 204)
AIR, SEA, DEEP, FOAM = (46, 52, 62), (30, 66, 82), (12, 27, 37), (120, 164, 178)
STAND = {'body': (8, 0, -2), 'head': (-4, 0, 3), 'right_arm': (-14, 0, 10), 'left_arm': (-8, 0, -9), 'right_leg': (3, 0, 0), 'left_leg': (-4, 0, 0)}
OF = {k.id: k for k in drowned_kinds.KINDS + drowned_kinds.LOOKS}
HOW = {'lurer': {'body': (4, 0, 0)}, 'hauler': {'anchor': (60, 0, 16), 'right_arm': (-8, 0, 12)}}

NAMES = (('sunken', '沉者', '成群站在海底。听见响声就直直升上来，', '抓住人往下拽'),
         ('finned', '泅者', '绕着响声游大圈，从背后冲过来', '划一下就走'),
         ('floater', '浮胀者', '脸朝下漂着，远看是件空救生衣，', '碰到就炸'),
         ('lurer', '引灯者', '水面上只露一盏灯，像航标。你靠近，', '灯一灭，附近的沉者全醒'),
         ('hauler', '拖锚者', '把铁锚甩上来，钩住船，', '或者把人拽下水'))
WATERS = (('frozen', '冰尸', '冰洋', '抓人降体温、减速'), ('barnacled', '藤壶尸', '普通的海', '硬，手脚难砍断，慢一成'), ('weeded', '藻尸', '河、湖、沼泽、暖海', '抓到的人被缠住，慢 2 秒'))


def one(name: str, pose: dict | None = None, **more) -> Figure:
    k = OF[name]
    return Figure(*k.draw(), k.size, pose=pose if pose is not None else {**STAND, **HOW.get(name.split('_')[0], {})}, **more)


def shambler() -> Figure:
    a = infected.LOOKS[0]
    return Figure(infected.shambler(a), infected.glow(a), None, pose=STAND)


def somebody() -> Canvas:
    """A person to be held by the legs."""
    c = Canvas(64, 64)
    c.img = optics_sheet.person()
    c.px = c.img.load()
    for cube in (RIGHT_LEG, LEFT_LEG):
        leg = Part(c, cube)
        for s, y in leg.each_strip():
            leg.strip(s, y, P.LINEN[4 - (y == 11) * 2] if y > 9 else P.DENIM[4 - (h01('somebody', cube.name, s, y) < 0.15)])
        for x in range(4):
            for z in range(4):
                leg.bottom(x, z, P.IRON[2])
    return c


class Sheet:
    def __init__(self, h: int):
        self.im = Image.new('RGB', (W, h), GROUND)
        self.d = ImageDraw.Draw(self.im)

    def text(self, x: int, y: int, words: str, size: int = 28, bold: bool = False, fill=INK) -> None:
        self.d.text((x, y), words, font=ImageFont.truetype('C:/Windows/Fonts/' + ('msyhbd.ttc' if bold else 'msyh.ttc'), size), fill=fill)

    def label(self, x: int, y: int, name: str, *lines: str, beside: str = '') -> None:
        self.text(x, y, name, 42, True)
        if beside:
            self.text(x + 42 * len(name) + 18, y + 13, beside, 28, fill=FAINT)
        for k, line in enumerate(lines):
            self.text(x, y + 58 + 38 * k, line, 28, fill=FAINT)

    def put(self, picture: Image.Image, x: int, y: int) -> None:
        self.im.paste(picture, (x, y), picture)

    def water(self, x: int, y: int, w: int, h: int, line: int) -> None:
        """A cut through air and water, the surface at row ``line`` of it."""
        for k in range(h):
            f = max(0, k - line) / max(1, h - line)
            c = AIR if k < line else tuple(round(a + (b - a) * f) for a, b in zip(SEA, DEEP))
            self.d.line((x, y + k, x + w - 1, y + k), fill=c)
        for k in range(0, w if line >= 0 else 0, 8):               # little waves, stepped
            up = round(math.sin(k * 0.045 + x) * 1.6 + math.sin(k * 0.021) * 1.4) * 2
            self.d.rectangle((x + k, y + line + up, x + min(k + 7, w - 1), y + line + 2 + up), fill=FOAM)

    def bubbles(self, x: int, y: int, w: int, h: int, n: int, tag: str) -> None:
        for i in range(n):
            a, b, e = x + h01(tag, i) * w, y + h01(tag, i, 'y') * h, 4 + int(h01(tag, i, 'e') * 3) * 2
            self.d.rectangle((a, b, a + e, b + e), outline=(150, 192, 204))


def scene(s: Sheet, x: int, y: int, w: int, h: int, items: list[Quad], origin, scale: float, yaw: float, pitch: float, level: float | None, more: float = 0.02,
          extra=None) -> None:
    """A picture of its own with water in it: ``level`` is the surface's height in the world; None: all under water."""
    line = -20 if level is None else round(origin[1] - level * scale * math.cos(math.radians(pitch)))
    s.water(x, y, w, h, line)
    if extra:
        extra()
    s.put(draw(items, w, h, origin, scale, yaw, pitch, sea=(1000 if level is None else level, SEA, 0.12 if level is None else 0.42, 0 if level is None else more)), x, y)


def build() -> Image.Image:
    s = Sheet(4000)
    s.text(20, 14, '夜里远远看过去（最左是陆地上的蹒跚者）', 34, True)
    s.d.rectangle((20, 70, W - 21, 429), fill=NIGHT)
    for i, f in enumerate([shambler()] + [one(n[0]) for n in NAMES]):
        s.put(draw(f.quads(0.8, 0.75), 300, 360, (150 + (i == 5) * 12, 338), 6.9, 25, 10, dark=0.2), 20 + i * 256, 70)
    # The five, from the front and from behind.
    y0 = 450
    for i, (n, name, *lines) in enumerate(NAMES):
        x, y, q = i % 3 * 533, y0 + i // 3 * 560, one(n).quads()
        for k, yaw in enumerate((28, 208)):
            s.put(draw(q, 400, 410, (200, 386), 8.1, yaw, 12), x - 58 + k * (212 if n == 'hauler' else 252), y)
        s.label(x + 20, y + 402, name, *lines)
    x, y = 2 * 533, y0 + 560
    q = one('hauler', {}, hide=('glass',)).quads()
    lamp = one('lurer', {})
    for left, wide, words, items, at, seen in ((20, 200, '玻璃碎了', q, (92, 508), 8), (230, 135, '灯亮着', lamp.quads(), (52, 632), -6),
                                               (375, 135, '灯碎了', one('lurer', {}, hide=('bulb',)).quads(growth=0), (52, 632), -6)):
        s.d.rectangle((x + left, y + 60, x + left + wide - 1, y + 379), fill=(26, 28, 33))
        s.put(draw(items, wide, 270, at, 13, 20, seen), x + left, y + 60)
        s.text(x + left + (wide - 26 * len(words)) // 2, y + 336, words, 26)
    s.label(x + 20, y + 402, '能单独打碎的', '头盔玻璃：碎了才打得到核。', '灯：碎了就叫不了人。座下有青光')
    # What each does.
    y = y0 + 1130
    s.text(20, y, '各自的动作', 34, True)
    y += 58
    held = Figure(somebody(), Canvas(64, 64), None, pose={'right_leg': (6, 0, 4), 'left_leg': (-8, 0, -5), 'right_arm': (-60, 0, 30), 'left_arm': (-40, 0, -40), 'head': (10, 0, 0)}, move=(0, 32.2, 1.5))
    up = one('sunken', {'body': (-4, 0, 0), 'head': (-40, 0, 0), 'right_arm': (-174, 0, -14), 'left_arm': (-178, 0, 14), 'right_leg': (14, 0, 2), 'left_leg': (4, 0, -3), 'hair': (-80, 0, 0)}, hide=('water',))
    scene(s, 20, y, 500, 560, held.quads() + up.quads(), (250, 520), 7.4, 30, 6, 52, 0.005, lambda: s.bubbles(150, y + 190, 240, 340, 30, 'rise'))
    s.label(20, y + 570, '沉者', '举着手升上来，抓住腿往下拖')
    q = one('lurer', {'body': (4, 0, 0), 'head': (-8, 0, 0), 'right_arm': (-20, 0, 24), 'left_arm': (-14, 0, -26)}).quads()
    scene(s, 550, y, 500, 560, q, (250, 480), 9.4, 25, 7, 27.2, 0.028)
    s.label(550, y + 570, '引灯者', '水没到眼睛，灯在头顶亮着')
    q = one('hauler', {'body': (-8, 14, 0), 'head': (-10, -10, 0), 'right_arm': (-158, 0, 26), 'left_arm': (30, 0, -24), 'anchor': (-26, 0, 24), 'right_leg': (14, 0, 3), 'left_leg': (-16, 0, -3)}).quads()
    scene(s, 1080, y, 500, 560, q, (270, 510), 8, 24, 6, None)
    s.label(1080, y + 570, '拖锚者', '站在海底，把锚甩过头顶')
    y += 690
    q = one('finned', {'head': (-66, 0, 0), 'right_arm': (-174, 0, -14), 'left_arm': (-170, 0, 13), 'right_leg': (10, 0, 0), 'left_leg': (-6, 0, 0), 'flipper': (80, 0, 0),
                       'hose_1': (-26, 0, 0), 'hose_2': (10, 0, 0), 'hose_3': (-16, 0, 0)}, turns=(('x', (0, 16, 0), 84),)).quads()
    scene(s, 20, y, 765, 330, q, (360, 340), 9.4, 58, 24, None, extra=lambda: s.bubbles(30, y + 130, 180, 60, 16, 'swim'))
    s.label(20, y + 340, '泅者', '伸直了像一支镖，断掉的气管拖在后面')
    lie = {'head': (48, 0, 6), 'right_arm': (-84, 0, 24), 'left_arm': (-70, 0, -30), 'right_leg': (-50, 0, 6), 'left_leg': (-66, 0, -8)}
    q = one('floater', lie, turns=(('x', (0, 17.5, 0), 90),)).quads()
    scene(s, 815, y, 765, 330, q, (330, 290), 9.4, 60, 28, 16.8, 0.035)
    far = draw(q, 48, 40, (24, 48), 1.6, 60, 14, sea=(16.8, SEA, 0.55, 0.05))
    line = round(48 - 16.8 * 1.6 * math.cos(math.radians(14)))
    s.water(1382, y + 12, 186, 120, line * 3)
    s.put(far.resize((144, 120), Image.NEAREST), 1403, y + 12)
    s.d.rectangle((1382, y + 132, 1567, y + 167), fill=(26, 28, 33))
    s.text(1391, y + 133, '30 格外（放大）', 23)
    s.d.rectangle((1382, y + 12, 1567, y + 167), outline=FAINT)
    s.label(815, y + 340, '浮胀者', '只有背露在水面上，头和手脚都垂在水里')
    # The looks by water.
    y += 480
    s.text(20, y, '按水域换的样子（上排沉者，下排泅者）', 34, True)
    y += 50
    for i, (look, name, where, what) in enumerate(WATERS):
        x = i * 533
        for r, kind in enumerate(('sunken', 'finned')):
            q = one(f'{kind}_{look}').quads()
            for k, yaw in enumerate((28, 208)):
                s.put(draw(q, 290, 410, (140, 386), 7.9, yaw, 12), x + 2 + k * 252, y + r * 390)
        s.label(x + 20, y + 796, name, what, beside=where)
    return s.im.crop((0, 0, W, y + 916))


def write(out: Path) -> Path:
    build().save(out, quality=92, subsampling=0)
    return out
