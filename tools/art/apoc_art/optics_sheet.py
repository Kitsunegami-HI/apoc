"""Sheets of apoc-optics' gear for the owner to look at: its icons, and how it looks on a head (bare, under a helmet's
shell, over the hazmat suit's hood) and in a hand. What wears it is drawn here too; nothing of this goes into the mod."""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image

from . import goods, iso, optics, sheet, suit
from . import palette as P
from .merchants import TAN
from .px import Canvas, h01, upscale
from .skin import BODY, HEAD, LEFT_ARM, RIGHT_ARM, Part

NAMES = {'flashlight': '手电', 'headlamp': '头灯', 'weapon_light': '枪灯', 'old_monocular': '老式单筒', 'old_binocular': '老式双筒', 'new_binocular': '新式双筒',
         'quad': '四筒', 'white_phosphor': '白磷四筒', 'thermal': '热成像仪'}
BACK = (92, 100, 112, 255)
DARK = (34, 38, 46, 255)


# --- Who wears it ------------------------------------------------------------------------------------------------------------

def person() -> Image.Image:
    """A player's skin: brown hair, a plain jacket; the eyes where vanilla's skins have them, in the fifth row."""
    c = Canvas(64, 64)
    h = Part(c, HEAD)
    for s, y in h.each_strip():
        (face, i), n = h.face_of(s), h01('optics', 'who', s, y)
        ahead = {'right': i, 'left': 7 - i, 'front': 8, 'back': 0}[face]
        hair = y < 4 or y < 6 and ahead < 4 if face != 'front' else y < 1 or y == 1 and i in (0, 1, 6, 7) or y == 2 and i in (0, 7)
        h.strip(s, y, P.HAIR_DUST[3 + (n > 0.7) - (n < 0.2)] if hair else TAN[4 - (n < 0.12) - (y == 7)])
    for x, white in ((1, True), (2, False), (5, False), (6, True)):
        h.front(x, 3, P.HAIR_DUST[2])
        h.front(x, 4, P.CALCITE[6] if white else P.DENIM[4])
    for x in (3, 4):
        h.front(x, 5, TAN[3])
        h.front(x, 6, TAN[2])
    for x in range(8):
        for z in range(8):
            h.top(x, z, P.HAIR_DUST[3 + (h01('optics', 'top', x, z) > 0.7)])
            h.bottom(x, z, TAN[3])
    for cube in (BODY, RIGHT_ARM, LEFT_ARM):
        part = Part(c, cube)
        for s, y in part.each_strip():
            hand = cube is not BODY and y >= 10
            part.strip(s, y, TAN[4] if hand else P.NAVY[4 - (h01('optics', cube.name, s, y) < 0.15) + (y == 0)])
        for x in range(cube.w):
            for z in range(cube.d):
                part.top(x, z, P.NAVY[5])
                part.bottom(x, z, TAN[3])
    return c.img


def helmet() -> Image.Image:
    """An armour sheet with a plain steel helmet on it, as far down as vanilla's iron one."""
    c = Canvas(64, 32)
    h = Part(c, HEAD)
    for s, y in h.each_strip():
        face, i = h.face_of(s)
        ahead = {'right': i, 'left': 7 - i}.get(face)
        low = 5 if face == 'front' and i in (3, 4) else 3 if face == 'front' else 6 if face == 'back' else 5 if ahead < 4 else 4
        if y < low:
            h.strip(s, y, P.IRON[5 + (y == 0) - (h01('optics', 'helm', s, y) < 0.2)])
    for x in range(8):
        for z in range(8):
            h.top(x, z, P.IRON[6 - (h01('optics', 'helm', 'top', x, z) < 0.2)])
    return c.img


SKIN, HELMET, HOOD = person(), helmet(), suit.armour()['hazmat_layer_1'].img


def bust(armour: Image.Image | None = None) -> list[iso.Face]:
    """A head, its middle over the origin, and the shoulders; {@code armour}: the sheet of what it wears."""
    f = iso.entity_box(SKIN, (0, 0), (8, 8, 8), (-4, 0, -4))
    for uv, size, lo in (((16, 16), (8, 4, 4), (-4, -4, -2)), ((40, 16), (4, 4, 4), (-8, -4, -2)), ((32, 48), (4, 4, 4), (4, -4, -2))):
        f += iso.entity_box(SKIN, uv, size, lo)
    if armour:
        f += iso.entity_box(armour, (0, 0), (8, 8, 8), (-4, 0, -4), inflate=1.0)
        f += iso.entity_box(armour, (32, 0), (8, 8, 8), (-4, 0, -4), inflate=1.5)
    return f


def worn(name: str, on: bool) -> list[iso.Face]:
    """The model on {@link bust}'s head, as the game puts it there."""
    *models, tex = optics.build(name)
    model = models[on]
    k = 0.625 * model['display']['head']['scale'][0]
    return [iso.carried(f, lambda p: ((8 - p[0]) * k, 4 + (p[1] - 8) * k, (8 - p[2]) * k)) for f in iso.model_faces(model, {'all': tex})]


# --- In a hand ---------------------------------------------------------------------------------------------------------------

def _held(at: str, on: bool, *moves) -> list[iso.Face]:
    """The flashlight in a hand; {@code moves}: what the game does before it applies the model's own, the last one first."""
    *models, tex = optics.build('flashlight')
    d = models[on]['display'][at]

    def turn(axis, degrees):
        a, b = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[axis]
        c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))

        def go(p):
            q = list(p)
            q[a], q[b] = p[a] * c - p[b] * s, p[a] * s + p[b] * c
            return q
        return go

    def by(v):
        return lambda p: [p[i] + v[i] for i in range(3)]

    k = d['scale'][0]
    steps = [lambda p: [(p[i] / 16 - 0.5) * k for i in range(3)], *(turn(a, d['rotation'][i]) for i, a in reversed(list(enumerate('xyz')))),
             by([v / 16 for v in d['translation']])]
    steps += [turn(*m) if isinstance(m[0], str) else by(m) for m in reversed(moves)]

    def place(p):
        for s in steps:
            p = s(p)
        return tuple(p)
    return [iso.carried(f, place) for f in iso.model_faces(models[on], {'all': tex})]


def standing(on: bool) -> list[iso.Face]:
    """Someone to the waist, the flashlight in the right hand. (The game's bodies: y down, the front at -z, in blocks.)"""
    f = iso.entity_box(SKIN, (0, 0), (8, 8, 8), (-4, 0, -4)) + iso.entity_box(SKIN, (16, 16), (8, 12, 4), (-4, -12, -2))
    f += iso.entity_box(SKIN, (32, 48), (4, 12, 4), (4, -12, -2))
    f += iso.entity_box(SKIN, (40, 16), (4, 12, 4), (-8, -12, -2), iso.Pose([('x', (-5, -2, 0), -18)]))
    item = _held('thirdperson_righthand', on, (-5 / 16, 2 / 16, 0), ('x', -18), ('x', -90), ('y', 180), (1 / 16, 0.125, -0.625))
    return f + [iso.carried(q, lambda p: (p[0] * 16, -p[1] * 16, -p[2] * 16)) for q in item]


# --- The sheets --------------------------------------------------------------------------------------------------------------

def _cell(im: Image.Image, w: int, h: int, bg=BACK) -> Image.Image:
    out = Image.new('RGBA', (w, h), bg)
    out.alpha_composite(im, ((w - im.width) // 2, h - im.height))
    return out


def _label(s: str, w: int, size: int = 15, colour=sheet.TEXT, bold: bool = False) -> Image.Image:
    t = sheet.text_img(s, size, colour, bold)
    out = Image.new('RGBA', (max(w, t.width), t.height))
    out.alpha_composite(t, ((out.width - t.width) // 2, 0))
    return out


def icons() -> Image.Image:
    k = 10
    big = []
    for draw in optics.ITEMS:
        im = sheet.pad(upscale(draw().img, k), 8, sheet.SLOT)
        big.append(sheet.vstack([im, _label(NAMES[draw.__name__], im.width, 17, bold=True)], gap=6))
    lit = [sheet.vstack([sheet.pad(upscale(d(True).img, 5), 5, sheet.SLOT), _label(NAMES[d.__name__] + '（开）', 90, 13, sheet.MUTED)], gap=4)
           for d in optics.ITEMS if d.__name__ in optics.LAMPS]

    def row(draws, k):
        return sheet.hstack([sheet.pad(upscale(d().img, k), k, sheet.SLOT) for d in draws], gap=0)
    old = (goods.dry_batteries, goods.optical_lens, goods.circuit_board, goods.night_vision_tube, goods.radar_module, goods.encrypted_drive)
    sizes = sheet.vstack([sheet.text_img('实际大小（1 倍、2 倍、3 倍），后面六个是已有的军用物资，比一比像不像一套', 14, sheet.MUTED),
                          *(row(optics.ITEMS + old, k) for k in (1, 2, 3))], gap=8)
    return sheet.vstack([sheet.hstack(big, gap=10), sheet.hstack([sizes, *lit], gap=28, align='top')], gap=18)


def heroes(scale: float = 11) -> Image.Image:
    out = []
    for name in optics.MODELS:
        faces = standing(True) if name == 'flashlight' else bust() + worn(name, True)
        im = iso.solid(faces, yaw=32, pitch=14, scale=scale * (0.72 if name == 'flashlight' else 1), smooth=3)
        out.append(sheet.vstack([_cell(im, 200, 200), _label(NAMES[name], 200, 15)], gap=4))
    return sheet.hstack(out, gap=6, align='top')


def flashlight() -> Image.Image:
    cells = []
    for on, yaw, what in ((False, 30, '关'), (True, 30, '开'), (True, 90, '侧面'), (True, -35, '开')):
        cells.append(sheet.vstack([_cell(iso.solid(standing(on), yaw=yaw, pitch=8, scale=9, smooth=3), 190, 236), _label(what, 190, 14, sheet.MUTED)], gap=4))
    for on in (False, True):
        im = iso.first_person(_held('firstperson_righthand', on, (0.56, -0.52, -0.72)), 420, 236, DARK)
        cells.append(sheet.vstack([im, _label('第一人称' + '（开）' * on, 420, 14, sheet.MUTED)], gap=4))
    return sheet.hstack(cells, gap=8)


VIEWS = (('开，正面', True, None, 0, 0), ('开，斜前', True, None, 35, 14), ('开，侧面', True, None, 90, 0),
         ('关，正面', False, None, 0, 0), ('关，斜前', False, None, -35, 14), ('关，侧面', False, None, 90, 0),
         ('戴头盔，开', True, HELMET, 35, 14), ('戴头盔，关', False, HELMET, -35, 14), ('戴头盔，侧面', False, HELMET, 90, 0),
         ('戴头盔，背面', True, HELMET, 205, 18), ('防化头罩，开', True, HOOD, 30, 10))


def on_heads(scale: float = 11) -> Image.Image:
    w, h = 208, 176
    rows = [sheet.hstack([_label('', 92)] + [_label(v[0], w, 15, sheet.MUTED) for v in VIEWS], gap=4)]
    for name in optics.MODELS:
        if name == 'flashlight':
            continue
        row = [_cell(sheet.text_img(NAMES[name], 17, sheet.TEXT, bold=True), 92, h // 2 + 12, sheet.BG)]
        for _, on, armour, yaw, pitch in VIEWS:
            row.append(_cell(iso.solid(bust(armour) + worn(name, on), yaw=yaw, pitch=pitch, scale=scale, smooth=3, margin=0), w, h))
        rows.append(sheet.hstack(row, gap=4, align='top'))
    return sheet.vstack(rows, gap=4)


def write(out: Path) -> list[Path]:
    out.mkdir(parents=True, exist_ok=True)
    body = sheet.vstack([sheet.text_img('物品图标', 20, sheet.HEAD, bold=True), icons(),
                         sheet.text_img('戴上、拿着的样子（都开着；枪灯装在枪上不画出来，没有）', 20, sheet.HEAD, bold=True), heroes(),
                         sheet.text_img('手电', 20, sheet.HEAD, bold=True), flashlight()], gap=14)
    first = sheet.page('夜视装备', '图标 16×16，和军用物资同一套画法：老的橄榄绿旧漆，新的黑色或沙色；绿镜片是普通的，蓝白镜片是白磷，橙红的是热成像。', body)
    second = sheet.page('夜视装备：头上的样子', '开着时放下来挡在眼前，关了掀到额头上；头灯只有亮不亮。没戴头盔时有一圈头带；戴了头盔，头带藏在里面，只露出前面的底座。', on_heads())
    paths = [out / '夜视装备.png', out / '头上的样子.png']
    for im, p in zip((first, second), paths):
        im.convert('RGB').save(p, optimize=True)
    return paths
