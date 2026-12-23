"""千両's faces (the companion spec, 表情): her face rig, its textures and her face clips, added to her two Blockbench
projects and exported to the game.

    python -I tools/art/apoc_art/companion_faces.py [--src DIR] [--out DIR] [--repo DIR] [--check]

Reads her v8 projects (``小满_v8-第三批动画``: ``xiaoman_field_8.bbmodel``, ``xiaoman_shop_5.bbmodel``), and writes:

* ``<out>/senryou_field_v12.bbmodel``, ``<out>/senryou_shop_v12.bbmodel``: the projects with the face rig, every part
  that is not her everyday face hidden (``visibility: false``), and the face clips; the field one also with the bangs
  that stand out past a helmet in ``HelmetFit…`` groups, and the clip ``gear_helmet`` that tucks them in (``helmet_fit``);
* ``<out>/README.md``: the face list, the parts each uses, how to preview one and how the game hides the rest;
* ``apoc-companion/src/main/resources/assets/apoc_companion/{geo,animations,textures/entity}/senryou_{field,shop}.*``:
  what the game loads (the geometry and texture as Blockbench exports them; the animation file as it was, with the face
  clips added at the end).

Deterministic: the same inputs give the same bytes. Only Pillow is needed. ``--check`` writes nothing: it exports the
v12 projects in ``--out`` and says whether the game's files are what they export (``--src`` with the v8 projects: whether
the game's files were theirs, as they were before the faces). ``--sheet <screenshots>`` makes the contact sheets from the
faces scene's screenshots (``./gradlew :apoc-companion:runClient -PcompanionScenes=faces``).

How it is built: her head is the same in both outfits up to scale (the trader's is 10/9 of the field one), so every part
is placed here in the field head's terms, relative to her eyes, mouth and head, and scaled for the other. Faces are
planes with drawn textures (eyes, mouths, marks) in a block added to the right of her texture, so the old UVs keep.
"""
from __future__ import annotations

import argparse
import base64
import copy
import io
import json
import math
import sys
import uuid
from collections import OrderedDict
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[3]
# The pack folder sits beside the main checkout (a worktree is .claude/worktrees/<name> inside it).
MAIN = ROOT.parents[2] if ROOT.parent.name == 'worktrees' else ROOT
PACK = MAIN.parent / '苍穹方舟：魔蚀残响' / '美术样张'
SRC = {'field': 'xiaoman_field_8.bbmodel', 'shop': 'xiaoman_shop_5.bbmodel'}
OUT = {'field': 'senryou_field_v12.bbmodel', 'shop': 'senryou_shop_v12.bbmodel'}
ASSETS = 'apoc-companion/src/main/resources/assets/apoc_companion'
NS = uuid.UUID('5e1f0a3c-7a51-4c55-9d0e-f00ce5e1f0a3')

# ---------------------------------------------------------------------------------------------------------- palette

LINE = (57, 40, 60)          # her lashes
LINE_SOFT = (86, 55, 71)
SKIN = (255, 225, 211)
SKIN_SHADE = (240, 190, 182)
MOUTH_LINE = (122, 38, 62)
MOUTH = (150, 47, 73)
MOUTH_MID = (188, 69, 87)
TONGUE = (255, 137, 145)
TEETH = (255, 250, 240)
TEETH_SHADE = (226, 214, 214)
BLUSH = (255, 150, 160)
BLUSH_DEEP = (250, 112, 128)
BLUSH_LINE = (232, 72, 96)
TEAR = (160, 226, 255)
TEAR_DEEP = (84, 168, 232)
TEAR_LINE = (40, 104, 176)
WHITE = (255, 255, 255)
GOLD = (255, 206, 72)
GOLD_LIGHT = (255, 238, 150)
GOLD_DEEP = (222, 146, 34)
GOLD_LINE = (118, 64, 22)
IRIS_DARK = (38, 31, 67)
ANGER = (236, 44, 64)
ANGER_LINE = (120, 16, 40)
ALERT = (255, 112, 56)
ALERT_LIGHT = (255, 214, 120)
QUESTION = (112, 200, 255)
QUESTION_LIGHT = (214, 244, 255)
SWEAT = (150, 220, 255)

# Where the new block of texture goes: to the right of the old texture, from the top.
X0 = 112
TEX_W, TEX_H = 320, 224


# ------------------------------------------------------------------------------------------------------ the textures

class Atlas:
    """The face block of her texture: named regions (x, y, w, h) in the whole texture's texels."""

    def __init__(self):
        self.img = Image.new('RGBA', (TEX_W - X0, TEX_H), (0, 0, 0, 0))
        self.regions: dict[str, tuple[int, int, int, int]] = {}
        self.colours: dict[str, tuple[float, float]] = {}

    def put(self, name: str, x: int, y: int, im: Image.Image):
        self.img.alpha_composite(im, (x, y))
        self.regions[name] = (X0 + x, y, im.width, im.height)

    def colour(self, name: str, x: int, y: int, rgb):
        self.img.putpixel((x, y), (*rgb, 255))
        self.colours[name] = (X0 + x + 0.5, y + 0.5)


def canvas(w, h):
    return Image.new('RGBA', (w, h), (0, 0, 0, 0))


def px(im, pts, rgb):
    for x, y in pts:
        if 0 <= x < im.width and 0 <= y < im.height:
            im.putpixel((x, y), (*rgb, 255))


def thick_line(d: ImageDraw.ImageDraw, pts, rgb, w):
    d.line(pts, fill=(*rgb, 255), width=w, joint='curve')
    r = (w - 1) / 2
    for x, y in (pts[0], pts[-1]):
        d.ellipse([x - r, y - r, x + r, y + r], fill=(*rgb, 255))


def outline(im: Image.Image, rgb, width=1):
    """A ring of {@code rgb} round what is drawn (4-neighbours, {@code width} times)."""
    for _ in range(width):
        src = im.copy()
        a = src.load()
        o = im.load()
        for y in range(im.height):
            for x in range(im.width):
                if a[x, y][3]:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < im.width and 0 <= ny < im.height and a[nx, ny][3]:
                        o[x, y] = (*rgb, 255)
                        break
    return im


def mirror(im):
    return im.transpose(Image.Transpose.FLIP_LEFT_RIGHT)


def iris_slit(iris: Image.Image, centre: int) -> Image.Image:
    """Her iris with the round pupil filled with the iris' own colour row by row, and a cat's slit in the middle."""
    im = iris.copy()
    a = im.load()
    dark = (38, 31, 67, 255)
    for y in range(im.height):
        row = [a[x, y] for x in range(im.width)]
        # the band colour of this row: the commonest opaque colour that is not the pupil or the rim
        counts = {}
        for c in row:
            if c[3] and c != dark and c != (48, 50, 77, 255) and c[:3] not in ((150, 255, 225), (255, 255, 255)):
                counts[c] = counts.get(c, 0) + 1
        if not counts:
            continue
        band = max(counts, key=counts.get)
        for x in range(im.width):
            if a[x, y] == dark:
                a[x, y] = band
    # the slit: 3 wide in the middle, tapering to 1 at its ends
    top, bottom = 3, 28
    for y in range(top, bottom + 1):
        t = (y - top) / (bottom - top)
        half = 1.6 * math.sin(math.pi * t) ** 0.7
        for x in range(im.width):
            if abs(x + 0.5 - centre) <= half + 0.25 and a[x, y][3]:
                a[x, y] = dark
    return im


def coin() -> Image.Image:
    """A gold coin with a square hole (an old mon coin: money, as her name is), filling her eye."""
    im = canvas(36, 36)
    d = ImageDraw.Draw(im)
    d.ellipse([3, 1, 32, 31], fill=(*GOLD_LINE, 255))
    d.ellipse([4, 2, 31, 30], fill=(*GOLD_DEEP, 255))
    d.ellipse([5, 3, 29, 27], fill=(*GOLD, 255))
    d.ellipse([7, 5, 19, 15], fill=(*GOLD_LIGHT, 255))
    d.ellipse([9, 7, 27, 25], outline=(*GOLD_DEEP, 255), width=1)
    d.rectangle([14, 12, 21, 19], fill=(*GOLD_LINE, 255))
    d.rectangle([15, 13, 20, 18], fill=(*IRIS_DARK, 255))
    px(im, [(8, 6), (9, 6), (8, 7), (7, 8), (7, 9)], WHITE)
    px(im, [(25, 24), (26, 23), (24, 25)], GOLD_LIGHT)
    return im


def star(im, cx, cy, r, rgb, core=WHITE):
    d = ImageDraw.Draw(im)
    d.polygon([(cx, cy - r), (cx + 1, cy - 1), (cx + r, cy), (cx + 1, cy + 1), (cx, cy + r), (cx - 1, cy + 1), (cx - r, cy),
               (cx - 1, cy - 1)], fill=(*rgb, 255))
    px(im, [(cx, cy), (cx - 1, cy), (cx + 1, cy), (cx, cy - 1), (cx, cy + 1)], core)


def sparkle() -> Image.Image:
    im = canvas(36, 36)
    star(im, 9, 8, 6, WHITE)
    star(im, 27, 26, 4, WHITE)
    outline(im, GOLD_LINE)
    return im


def tear_rim() -> Image.Image:
    """Tears welling over the lower part of her eye: a glossy band with a wavy top and glints."""
    im = canvas(36, 36)
    a = im.load()
    for x in range(36):
        top = 21 + round(1.3 * math.sin(x / 36 * 2 * math.pi * 1.5))
        for y in range(top, 33):
            a[x, y] = (*TEAR, 255) if y > top else (*WHITE, 255)
    for x in range(36):
        for y in range(29, 33):
            if a[x, y][3]:
                a[x, y] = (*TEAR_DEEP, 255)
    px(im, [(8, 25), (9, 25), (10, 26), (25, 24), (26, 24), (27, 25), (17, 27)], WHITE)
    return im


EYE_W, EYE_H = 48, 36   # a closed eye's plane: 3.06 x 2.295 units (16 texels to the unit, as her eye is)


def happy_eye() -> Image.Image:
    """^ for her right eye (on the left as you look at her): a thick arc with a lash flick at its outer end, the left."""
    im = canvas(EYE_W, EYE_H)
    d = ImageDraw.Draw(im)
    pts = [(9 + i, 27 - 15 * math.sin(math.pi * i / 30) ** 0.9) for i in range(0, 31)]
    thick_line(d, pts, LINE, 7)
    thick_line(d, [(8, 27), (3, 31)], LINE, 4)
    return im


def squint_eye() -> Image.Image:
    """>: shut tight. For her right eye (on the left as you look at her) the point is toward her nose."""
    im = canvas(EYE_W, EYE_H)
    d = ImageDraw.Draw(im)
    thick_line(d, [(12, 7), (35, 18), (12, 29)], LINE, 7)
    return im


def closed_eye() -> Image.Image:
    """A gentle downward curve with lashes at its outer end: asleep, out cold."""
    im = canvas(EYE_W, EYE_H)
    d = ImageDraw.Draw(im)
    pts = [(9 + i, 17 + 6 * math.sin(math.pi * i / 30)) for i in range(0, 31)]
    thick_line(d, pts, LINE, 6)
    thick_line(d, [(10, 18), (4, 14)], LINE, 4)
    thick_line(d, [(13, 21), (8, 25)], LINE, 3)
    return im


def tear_drop() -> Image.Image:
    im = canvas(16, 20)
    d = ImageDraw.Draw(im)
    d.polygon([(8, 1), (13, 10), (3, 10)], fill=(*TEAR, 255))
    d.ellipse([3, 7, 13, 17], fill=(*TEAR, 255))
    outline(im, TEAR_LINE)
    d.ellipse([5, 9, 8, 13], fill=(*WHITE, 255))
    px(im, [(10, 15), (11, 14)], TEAR_DEEP)
    return im


def brow() -> Image.Image:
    """A brow for her right eye: thick at its inner end (the right of the picture), tapering out."""
    im = canvas(32, 12)
    d = ImageDraw.Draw(im)
    d.polygon([(2, 7), (8, 4), (20, 3), (29, 3), (30, 7), (21, 8), (9, 8), (3, 9)], fill=(*LINE, 255))
    return im


MOUTH_W, MOUTH_H = 40, 22   # 2.5 x 1.375 units


def mouth(kind: str) -> Image.Image:
    """Her mouths, bold enough to read a few blocks off: about twice her everyday ω across, lines 4 texels thick."""
    im = canvas(MOUTH_W, MOUTH_H)
    d = ImageDraw.Draw(im)
    cx = MOUTH_W // 2
    W = 4
    if kind == 'smile':
        pts = [(cx - 11 + i, 7 + 5 * math.sin(math.pi * i / 22)) for i in range(23)]
        thick_line(d, pts, MOUTH_LINE, W)
    elif kind == 'open':
        # a wide open smile: flat top, round bottom, a strip of teeth, the tongue
        d.chord([cx - 12, -8, cx + 12, 20], 0, 180, fill=(*MOUTH_LINE, 255))
        d.chord([cx - 10, -6, cx + 10, 18], 0, 180, fill=(*MOUTH, 255))
        d.ellipse([cx - 6, 11, cx + 6, 19], fill=(*TONGUE, 255))
        d.chord([cx - 12, -8, cx + 12, 20], 0, 180, outline=(*MOUTH_LINE, 255), width=2)
        d.rectangle([cx - 12, 5, cx + 12, 6], fill=(*MOUTH_LINE, 255))
        d.rectangle([cx - 9, 7, cx + 9, 8], fill=(*TEETH, 255))
        im = _clip(im, lambda x, y: y >= 5)
    elif kind == 'small_o':
        d.ellipse([cx - 5, 4, cx + 5, 17], fill=(*MOUTH_LINE, 255))
        d.ellipse([cx - 3, 6, cx + 3, 15], fill=(*MOUTH, 255))
        d.ellipse([cx - 2, 11, cx + 2, 15], fill=(*MOUTH_MID, 255))
    elif kind == 'frown':
        pts = [(cx - 10 + i, 13 - 5 * math.sin(math.pi * i / 20)) for i in range(21)]
        thick_line(d, pts, MOUTH_LINE, W)
    elif kind == 'grit':
        d.rectangle([cx - 12, 4, cx + 12, 16], fill=(*MOUTH_LINE, 255))
        d.rectangle([cx - 10, 6, cx + 10, 14], fill=(*TEETH, 255))
        d.line([(cx - 10, 10), (cx + 10, 10)], fill=(*TEETH_SHADE, 255), width=1)
        for x in (cx - 5, cx, cx + 5):
            d.line([(x, 6), (x, 14)], fill=(*TEETH_SHADE, 255), width=1)
    elif kind == 'wavy':
        pts = [(cx - 14 + i * 0.5, 10 + 2.8 * math.sin(i * 0.5 * 2 * math.pi / 9.3)) for i in range(57)]
        thick_line(d, pts, MOUTH_LINE, W)
    elif kind == 'pout':
        # a small 'hmph': ㅅ, its point up
        thick_line(d, [(cx - 7, 14), (cx, 7), (cx + 7, 14)], MOUTH_LINE, W)
    elif kind == 'flat':
        thick_line(d, [(cx - 9, 10), (cx + 9, 10)], MOUTH_LINE, W)
    elif kind == 'cat':
        # a bold ω, a little open in the middle (:3)
        d.polygon([(cx - 5, 9), (cx + 5, 9), (cx, 16)], fill=(*MOUTH, 255))
        d.polygon([(cx - 2, 12), (cx + 2, 12), (cx, 15)], fill=(*TONGUE, 255))
        pts = [(cx - 14 + i, 6 + 5 * math.sin(math.pi * (i % 14) / 14)) for i in range(29)]
        thick_line(d, pts, MOUTH_LINE, W)
    elif kind == 'fang':
        # a grin, open, one fang
        d.chord([cx - 12, -10, cx + 12, 20], 0, 180, fill=(*MOUTH_LINE, 255))
        d.chord([cx - 10, -8, cx + 10, 18], 0, 180, fill=(*MOUTH, 255))
        d.ellipse([cx - 5, 12, cx + 7, 19], fill=(*TONGUE, 255))
        d.chord([cx - 12, -10, cx + 12, 20], 0, 180, outline=(*MOUTH_LINE, 255), width=2)
        d.rectangle([cx - 12, 5, cx + 12, 6], fill=(*MOUTH_LINE, 255))
        d.polygon([(cx + 3, 7), (cx + 9, 7), (cx + 6, 12)], fill=(*TEETH, 255))
        im = _clip(im, lambda x, y: y >= 5)
    elif kind == 'yawn':
        d.ellipse([cx - 7, 1, cx + 7, 21], fill=(*MOUTH_LINE, 255))
        d.ellipse([cx - 5, 3, cx + 5, 19], fill=(*MOUTH, 255))
        d.ellipse([cx - 4, 12, cx + 4, 19], fill=(*TONGUE, 255))
    else:
        raise ValueError(kind)
    return im


def _clip(im, keep):
    a = im.load()
    for y in range(im.height):
        for x in range(im.width):
            if not keep(x, y):
                a[x, y] = (0, 0, 0, 0)
    return im


MOUTHS = ['smile', 'open', 'small_o', 'frown', 'grit', 'wavy', 'pout', 'flat', 'cat', 'fang', 'yawn']


def blush_patch() -> Image.Image:
    im = canvas(48, 24)
    d = ImageDraw.Draw(im)
    d.ellipse([2, 4, 45, 20], fill=(*BLUSH, 255))
    d.ellipse([8, 7, 39, 17], fill=(*BLUSH_DEEP, 255))
    return im


def blush_lines() -> Image.Image:
    im = canvas(48, 24)
    d = ImageDraw.Draw(im)
    for x in (12, 20, 28, 36):
        thick_line(d, [(x + 3, 6), (x - 3, 17)], BLUSH_LINE, 2)
    return im


def anger() -> Image.Image:
    """💢: four corner pieces of a cross of veins, red, outlined."""
    im = canvas(40, 40)
    d = ImageDraw.Draw(im)
    for sx in (-1, 1):
        for sy in (-1, 1):
            cx, cy = 20 + sx * 8, 20 + sy * 8
            # an L bending away from the middle
            pts = [(cx + sx * 9, cy - sy * 3), (cx + sx * 2, cy - sy * 3), (cx - sx * 3, cy + sy * 2), (cx - sx * 3, cy + sy * 9)]
            pts = [(x, y) for x, y in pts]
            thick_line(d, pts, ANGER, 5)
    outline(im, ANGER_LINE, 2)
    return im


def sweat() -> Image.Image:
    im = canvas(24, 32)
    d = ImageDraw.Draw(im)
    d.polygon([(12, 2), (20, 17), (4, 17)], fill=(*SWEAT, 255))
    d.ellipse([4, 11, 20, 28], fill=(*SWEAT, 255))
    outline(im, TEAR_LINE, 2)
    d.ellipse([7, 15, 11, 21], fill=(*WHITE, 255))
    return im


def exclaim() -> Image.Image:
    im = canvas(24, 80)
    d = ImageDraw.Draw(im)
    d.polygon([(4, 4), (20, 4), (16, 54), (8, 54)], fill=(*ALERT, 255))
    d.ellipse([6, 60, 18, 72], fill=(*ALERT, 255))
    d.line([(8, 8), (10, 46)], fill=(*ALERT_LIGHT, 255), width=3)
    outline(im, LINE, 3)
    return im


def question() -> Image.Image:
    im = canvas(40, 80)
    d = ImageDraw.Draw(im)
    d.arc([6, 4, 34, 34], 160, 405, fill=(*QUESTION, 255), width=8)
    d.polygon([(24, 30), (29, 33), (23, 44), (16, 44), (16, 40)], fill=(*QUESTION, 255))
    d.rectangle([16, 40, 23, 54], fill=(*QUESTION, 255))
    d.ellipse([14, 60, 26, 72], fill=(*QUESTION, 255))
    d.arc([9, 7, 31, 31], 190, 260, fill=(*QUESTION_LIGHT, 255), width=2)
    outline(im, LINE, 3)
    return im


def build_atlas(tex: Image.Image, iris_r, iris_l) -> Atlas:
    """The face block. {@code iris_r}, {@code iris_l}: where her irises are in her texture (x, y; 36 square)."""
    at = Atlas()
    ir = tex.crop((iris_r[0], iris_r[1], iris_r[0] + 36, iris_r[1] + 36))
    il = tex.crop((iris_l[0], iris_l[1], iris_l[0] + 36, iris_l[1] + 36))
    at.put('slit_r', 0, 0, iris_slit(ir, pupil_centre(ir)))
    at.put('slit_l', 36, 0, iris_slit(il, pupil_centre(il)))
    at.put('coin', 72, 0, coin())
    at.put('sparkle', 108, 0, sparkle())
    at.put('tear_rim', 144, 0, tear_rim())
    at.put('happy', 0, 36, happy_eye())
    at.put('squint', 48, 36, squint_eye())
    at.put('closed', 96, 36, closed_eye())
    at.put('tear_drop', 144, 36, tear_drop())
    at.put('brow', 160, 36, brow())
    for i, m in enumerate(MOUTHS):
        at.put('mouth_' + m, (i % 5) * MOUTH_W, 72 + (i // 5) * MOUTH_H, mouth(m))
    at.put('blush_patch', 40, 116, blush_patch())
    at.put('blush_lines', 88, 116, blush_lines())
    at.put('anger', 0, 140, anger())
    at.put('sweat', 40, 140, sweat())
    at.put('exclaim', 64, 140, exclaim())
    at.put('question', 88, 140, question())
    # flat colours for boxes: one texel each
    for i, (name, rgb) in enumerate([('skin', SKIN), ('skin_shade', SKIN_SHADE), ('line', LINE)]):
        at.colour(name, 200 + i, 140, rgb)
    return at


def pupil_centre(iris: Image.Image) -> float:
    a = iris.load()
    xs = [x for y in range(8, 24) for x in range(iris.width) if a[x, y] == (38, 31, 67, 255)]
    return (min(xs) + max(xs) + 1) / 2


# --------------------------------------------------------------------------------------------------------- bbmodel


class Project:
    def __init__(self, d: dict, outfit: str):
        self.d = d
        self.outfit = outfit
        self.groups = {g['uuid']: g for g in d['groups']}
        self.els = {e['uuid']: e for e in d['elements']}
        self.nodes = {}       # group uuid -> outliner node
        self.parent = {}

        def walk(node, parent):
            self.nodes[node['uuid']] = node
            self.parent[node['uuid']] = parent
            for c in node['children']:
                if isinstance(c, str):
                    self.parent[c] = node['uuid']
                else:
                    walk(c, node['uuid'])

        for n in d['outliner']:
            if isinstance(n, dict):
                walk(n, None)

    def group(self, name) -> dict:
        for g in self.d['groups']:
            if g['name'] == name:
                return g
        raise KeyError(name)

    def element(self, name, under: str | None = None) -> dict:
        for e in self.d['elements']:
            if e['name'] == name and (under is None or self.groups[self.parent[e['uuid']]]['name'] == under):
                return e
        raise KeyError(name)

    def uid(self, *names) -> str:
        return str(uuid.uuid5(NS, '/'.join((self.outfit,) + names)))

    def add_group(self, name, parent, origin, hidden, rotation=(0, 0, 0), after=None):
        g = copy.deepcopy(self.group('RightEye'))
        g.update(name=name, uuid=self.uid('group', name), origin=[r5(v) for v in origin], rotation=list(rotation), visibility=not hidden,
                 isOpen=False)
        self.d['groups'].append(g)
        self.groups[g['uuid']] = g
        node = {'uuid': g['uuid'], 'isOpen': False, 'children': []}
        pnode = self.nodes[self.group(parent)['uuid']]
        if after is None:
            pnode['children'].append(node)
        else:
            i = next(i for i, c in enumerate(pnode['children']) if isinstance(c, dict) and self.groups[c['uuid']]['name'] == after)
            pnode['children'].insert(i + 1, node)
        self.nodes[g['uuid']] = node
        self.parent[g['uuid']] = pnode['uuid']
        return g

    def move(self, element: dict, group: str):
        old = self.nodes[self.parent[element['uuid']]]
        old['children'].remove(element['uuid'])
        new = self.nodes[self.group(group)['uuid']]
        new['children'].append(element['uuid'])
        self.parent[element['uuid']] = new['uuid']

    def add_element(self, group: str, e: dict):
        e['uuid'] = self.uid('element', group, e['name'])
        self.d['elements'].append(e)
        self.els[e['uuid']] = e
        node = self.nodes[self.group(group)['uuid']]
        node['children'].append(e['uuid'])
        self.parent[e['uuid']] = node['uuid']

    def hide(self, group_name):
        """Hidden in the project: the group and every cube under it."""
        g = self.group(group_name)
        g['visibility'] = False

        def walk(node):
            for c in node['children']:
                if isinstance(c, str):
                    self.els[c]['visibility'] = False
                else:
                    self.groups[c['uuid']]['visibility'] = False
                    walk(c)

        walk(self.nodes[g['uuid']])


def r5(v):
    return round(float(v), 5) + 0.0


def element(name, frm, to, faces, origin=None, rotation=None):
    e = OrderedDict()
    e['name'] = name
    e['box_uv'] = False
    e['render_order'] = 'default'
    e['locked'] = False
    e['export'] = True
    e['scope'] = 0
    e['allow_mirror_modeling'] = True
    e['from'] = [r5(v) for v in frm]
    e['to'] = [r5(v) for v in to]
    e['autouv'] = 0
    e['color'] = 0
    if rotation and any(rotation):
        e['rotation'] = [r5(v) for v in rotation]
    e['origin'] = [r5(v) for v in (origin or [(a + b) / 2 for a, b in zip(frm, to)])]
    e['faces'] = faces
    e['type'] = 'cube'
    return e


def plane_faces(uv, face='north'):
    out = OrderedDict()
    for f in ('north', 'east', 'south', 'west', 'up', 'down'):
        out[f] = {'uv': list(uv), 'texture': 0} if f == face else {'uv': [0, 0, 0, 0], 'texture': None}
    return out


# ---------------------------------------------------------------------------------------------------------- the rig

# Field-head places (Blockbench units). The trader's head is these scaled by K round her head's pivot.
HEAD = (0.0, 34.25, 0.0)
FACE_Z = -4.0545
EYE = (2.295, 36.9275)        # her right eye's middle (her right is +x)
EYE_HALF = 1.1475
EYE_TOP, EYE_BOTTOM = EYE[1] + EYE_HALF, EYE[1] - EYE_HALF
LID_DROP = 1.65               # the upper lid's plane rests this far down (hidden): faces raise it to how far it is down
LID_RISE = 1.2                # the lower lid's plane rests this far up (hidden)
TEXEL = 2 * EYE_HALF / 36     # her eye's texels, in units

# Depths in front of (minus) and behind (plus) her face's plane, inside the eye, frontmost first.
Z_SHUT = 0.006
Z_UPPER_LID = 0.014
Z_LOWER_LID = 0.024
Z_TEAR_RIM = 0.034
Z_SPARKLE = 0.044
Z_SLIT = 0.078
Z_COIN = 0.090

# What every part is: name -> (parent, hidden by default).
PARTS: list[tuple[str, str, bool]] = []


def rig(p: Project, at: Atlas, k: float, head):
    """Adds her face rig to project {@code p} (its head is the field head scaled by {@code k} round {@code head})."""

    def P(x, y, z):
        return (head[0] + k * (x - HEAD[0]), head[1] + k * (y - HEAD[1]), head[2] + k * (z - HEAD[2]))

    def uv(name, flip=False):
        x, y, w, h = at.regions[name]
        return [x + w, y, x, y + h] if flip else [x, y, x + w, y + h]

    def plane(group, name, x0, y0, x1, y1, z, region, flip=False, face='north'):
        """A plane facing {@code face} (north: out of her face; south: from behind) with {@code region} drawn on it,
        as you see it from that side (mirrored with {@code flip})."""
        a, b = P(min(x0, x1), y0, z), P(max(x0, x1), y1, z)
        p.add_element(group, element(name, a, b, plane_faces(uv(region, flip), face)))

    def flat(group, name, x0, y0, x1, y1, z, colour):
        """A plane of one colour facing out of her face."""
        u, v = at.colours[colour]
        p.add_element(group, element(name, P(x0, y0, z), P(x1, y1, z), plane_faces([u, v, u, v])))

    def group(name, parent, origin, hidden, after=None):
        p.add_group(name, parent, P(*origin), hidden, after=after)
        PARTS.append((name, parent, hidden)) if p.outfit == 'field' else None

    f = FACE_Z
    for side, s in (('Right', 1), ('Left', -1)):
        ex = s * EYE[0]
        eye = side + 'Eye'
        # the open eye's insides, in groups: where she looks (iris and its shine), and her lashes
        group(side + 'EyeLook', eye, (ex, EYE[1], f + 0.05), False)
        group(side + 'Iris', side + 'EyeLook', (ex, EYE[1], f + 0.1), False)
        group(side + 'EyeShine', side + 'EyeLook', (ex, EYE[1], f + 0.05), False)
        group(side + 'Lash', eye, (ex, EYE_TOP, f), False)
        iris_el = 'eye_8' if side == 'Right' else 'eye_26'
        shine_el = 'eye_7' if side == 'Right' else 'eye_25'
        p.move(p.element(iris_el, eye), side + 'Iris')
        p.move(p.element(shine_el, eye), side + 'EyeShine')
        lash = ['lash_11', 'trim_10', 'trim_12', 'trim_13', 'trim_14'] if side == 'Right' else ['lash_29', 'trim_28', 'trim_30', 'trim_31', 'trim_32']
        for n in lash:
            p.move(p.element(n, eye), side + 'Lash')
        x0, x1 = ex - EYE_HALF, ex + EYE_HALF
        flip = side == 'Left'
        # the iris' other looks (in front of it, behind the shine)
        group(side + 'PupilSlit', side + 'EyeLook', (ex, EYE[1], f + Z_SLIT), True)
        plane(side + 'PupilSlit', side.lower() + '_slit', x0, EYE_BOTTOM, x1, EYE_TOP, f + Z_SLIT, 'slit_r' if side == 'Right' else 'slit_l')
        group(side + 'Coin', side + 'EyeLook', (ex, EYE[1], f + Z_COIN), True)
        plane(side + 'Coin', side.lower() + '_coin', x0, EYE_BOTTOM, x1, EYE_TOP, f + Z_COIN, 'coin', flip)
        group(side + 'Sparkle', side + 'EyeLook', (ex, EYE[1], f + Z_SPARKLE), True)
        plane(side + 'Sparkle', side.lower() + '_sparkle', x0, EYE_BOTTOM, x1, EYE_TOP, f + Z_SPARKLE, 'sparkle', flip)
        # lids: skin, in front of the iris and behind her face's plane, so they show only in her eye
        lw = 1.6
        group(side + 'UpperLid', eye, (ex, EYE_TOP - LID_DROP, f + Z_UPPER_LID), True)
        flat(side + 'UpperLid', side.lower() + '_upper_lid', ex - lw, EYE_TOP - LID_DROP, ex + lw, EYE_TOP + 0.4, f + Z_UPPER_LID, 'skin')
        group(side + 'LowerLid', eye, (ex, EYE_BOTTOM + LID_RISE, f + Z_LOWER_LID), True)
        flat(side + 'LowerLid', side.lower() + '_lower_lid', ex - lw, EYE_BOTTOM - 0.38, ex + lw, EYE_BOTTOM + LID_RISE, f + Z_LOWER_LID, 'skin')
        flat(side + 'LowerLid', side.lower() + '_lower_lid_line', ex - lw, EYE_BOTTOM + LID_RISE - 3 * TEXEL, ex + lw, EYE_BOTTOM + LID_RISE,
             f + Z_LOWER_LID - 0.004, 'skin_shade')
        group(side + 'TearRim', eye, (ex, EYE[1], f + Z_TEAR_RIM), True)
        plane(side + 'TearRim', side.lower() + '_tear_rim', x0, EYE_BOTTOM, x1, EYE_TOP, f + Z_TEAR_RIM, 'tear_rim', flip)
        # shut eyes: her open eye goes (scale 0); skin over the hole; a line in front of her face
        cw = EYE_W * TEXEL / 2
        group(side + 'EyeShut', 'Eyes', (ex, EYE[1], f + Z_SHUT), True)
        flat(side + 'EyeShut', side.lower() + '_eye_shut', x0 - 0.02, EYE_BOTTOM - 0.02, x1 + 0.02, EYE_TOP + 0.02, f + Z_SHUT, 'skin')
        for look in ('Happy', 'Squint', 'Closed'):
            group(side + 'Eye' + look, 'Eyes', (ex, EYE[1], f - 0.015), True)
            plane(side + 'Eye' + look, side.lower() + '_eye_' + look.lower(), ex - cw, EYE_BOTTOM, ex + cw, EYE_TOP, f - 0.015,
                  look.lower(), flip)
        # a tear at the outer corner (inside her eyes' height, which goggles are fitted to)
        tx = ex + s * 0.95
        group(side + 'TearDrop', 'Eyes', (tx, EYE_BOTTOM + 0.2, f - 0.02), True)
        plane(side + 'TearDrop', side.lower() + '_tear_drop', tx - 0.45, EYE_BOTTOM - 0.33, tx + 0.45, EYE_BOTTOM + 0.795, f - 0.02, 'tear_drop', flip)

    # brows: over her fringe (it hides her forehead), shown only when a face wants them
    bz = BROW_Z
    group('Brows', 'Head', (0, 39.1, bz), True, after='Eyelid')
    for side, s in (('Right', 1), ('Left', -1)):
        bx = s * 2.25
        group(side + 'Brow', 'Brows', (bx, 39.1, bz), True)
        plane(side + 'Brow', side.lower() + '_brow', bx - 1.0, 38.725, bx + 1.0, 39.475, bz, 'brow', side == 'Left')

    # mouths: planes in front of her face, where her mouth is
    my0, my1 = 34.325, 34.325 + MOUTH_H / 16
    for m in MOUTHS:
        name = 'Mouth' + ''.join(w.capitalize() for w in m.split('_'))
        group(name, 'Mouth', (0, 35.0, f - 0.02), True)
        plane(name, 'mouth_' + m, -1.25, my0, 1.25, my1, f - 0.02, 'mouth_' + m)

    # blush: over the blush she always has
    group('Blush', 'Head', (0, 35.45, f), True, after='Brows')
    group('BlushPatch', 'Blush', (0, 35.45, f - 0.012), True)
    group('BlushLines', 'Blush', (0, 35.45, f - 0.1), True)
    for side, s in (('right', 1), ('left', -1)):
        plane('BlushPatch', side + '_blush_patch', s * 1.35, 34.65, s * 4.15, 35.85, f - 0.012, 'blush_patch', side == 'left')
        plane('BlushLines', side + '_blush_lines', s * 1.35, 34.65, s * 4.15, 35.85, f - 0.1, 'blush_lines', side == 'left')

    # marks: anger at her brow, sweat at the side of her head, ! and ? over it (seen from any side)
    group('Marks', 'Head', (0, 45, 0), True, after='Blush')
    group('MarkAnger', 'Marks', (3.4, 44.4, BROW_Z - 0.15), True)
    plane('MarkAnger', 'mark_anger', 2.1, 43.1, 4.7, 45.7, BROW_Z - 0.15, 'anger')
    group('MarkSweat', 'Marks', (-5.6, 41.0, -5.95), True)
    plane('MarkSweat', 'mark_sweat', -6.35, 40.0, -4.85, 42.0, -5.95, 'sweat')
    for name, region, w in (('MarkExclaim', 'exclaim', 1.65), ('MarkQuestion', 'question', 2.75)):
        group(name, 'Marks', (0, 48.6, -0.4), True)
        lo = name.lower().replace('mark', 'mark_')
        y0, y1 = 48.6, 48.6 + 5.5
        plane(name, lo + '_front', -w / 2, y0, w / 2, y1, -0.41, region)
        plane(name, lo + '_back', -w / 2, y0, w / 2, y1, -0.39, region, face='south')
        # across: facing her right and her left
        a, b = P(0.01, y0, -0.4 - w / 2), P(0.01, y1, -0.4 + w / 2)
        p.add_element(name, element(lo + '_right', a, (a[0], b[1], b[2]), plane_faces(uv(region), 'east')))
        a, b = P(-0.01, y0, -0.4 - w / 2), P(-0.01, y1, -0.4 + w / 2)
        p.add_element(name, element(lo + '_left', a, (a[0], b[1], b[2]), plane_faces(uv(region), 'west')))


BROW_Z = -6.46   # just in front of her fringe (its front is at -6.38 over her right eye)


# ----------------------------------------------------------------------------------------------------- face clips

def mirror_key(bone: str, ch: str, v):
    """Her left side's key from her right side's: across x."""
    if ch == 'position':
        return [-v[0], v[1], v[2]]
    if ch == 'rotation':
        return [v[0], -v[1], -v[2]]
    return v


SIDED = ('Right', 'Left')


def sides(bone: str):
    """{@code bone} on both sides: 'Eye' -> RightEye, LeftEye; 'ear' -> Right_ear, Left_ear; else itself."""
    if bone.startswith('*'):
        b = bone[1:]
        return [('Right' + b, False), ('Left' + b, True)]
    if bone == '_ear':
        return [('Right_ear', False), ('Left_ear', True)]
    return [(bone, False)]


ON, OFF = [1, 1, 1], [0, 0, 0]


def shut(look):
    return {'*Eye': {'scale': OFF}, '*EyeShut': {'scale': ON}, '*Eye' + look: {'scale': ON}}


def lids(down=0.0, tilt=0.0, up=0.0, lash=None):
    """Her upper lids down by {@code down} units (and her lashes with them), turned {@code tilt} degrees (more than 0: the
    inner corners down, cross; less: the inner corners up, sad); her lower lids up by {@code up}."""
    keys = {}
    if down or tilt:
        keys['*UpperLid'] = {'scale': ON, 'position': [0, LID_DROP - down, 0], 'rotation': [0, 0, -tilt]}
        keys['*Lash'] = {'position': [0, -down if lash is None else lash, 0], 'rotation': [0, 0, -tilt]}
    elif lash is not None:
        keys['*Lash'] = {'position': [0, lash, 0]}
    if up:
        keys['*LowerLid'] = {'scale': ON, 'position': [0, -(LID_RISE - up), 0]}
    return keys


def says(name):
    """Her everyday mouth gone, {@code name} in its place."""
    return {'SmileSoft': {'scale': OFF}, name: {'scale': ON}}


def ears(rx, rz):
    """Her ears turned: {@code rx} back (more than 0) or forward; {@code rz} out and down (more than 0) or up."""
    return {'_ear': {'rotation': [rx, 0, -rz]}}


def merge(*parts):
    out = {}
    for p in parts:
        for bone, chans in p.items():
            out.setdefault(bone, {}).update(chans)
    return out


def iris(scale=1.0, x=0.0, y=0.0):
    keys = {}
    if scale != 1:
        keys['*Iris'] = {'scale': [scale, scale, 1]}
        keys['*EyeShine'] = {'scale': [scale, scale, 1]}
    if x or y:
        keys['*EyeLook'] = {'position': [x, y, 0]}
    return keys


BROWS_WORRIED = {'*Brow': {'scale': ON, 'rotation': [0, 0, -14], 'position': [0, 0.12, 0]}}
BROWS_CROSS = {'*Brow': {'scale': ON, 'rotation': [0, 0, 18], 'position': [0, -0.05, 0]}}
BROWS_UP = {'*Brow': {'scale': ON, 'position': [0, 0.3, 0]}}

# A face: its length (seconds) and its keys, static ({bone: {channel: value}}) and animated ({bone: {channel: [(t, v),...]}}).
# Bones with '*' are both sides' (the left's keys mirrored); '_ear' is both ears.
FACES: dict[str, dict] = OrderedDict()


def face(name, keys, length=2.0, anim=None, use=''):
    FACES[name] = {'length': length, 'keys': keys, 'anim': anim or {}, 'use': use}


face('face_default', {'Eyes': {'scale': ON}, 'Mouth': {'scale': ON}}, use='平常')
face('face_happy', merge(shut('Happy'), says('MouthOpen'), ears(0, -6)), 1.2,
     anim={'Tail': {'rotation': [(0, [0, 0, 0]), (0.3, [0, 8, 0]), (0.9, [0, -8, 0]), (1.2, [0, 0, 0])]}}, use='开心')
face('face_content', merge(lids(0.3, 0, 0.6), says('MouthSmile'), ears(0, 4)), 2.4,
     anim={'Tail': {'rotation': [(0, [0, 0, 0]), (0.6, [0, 5, 0]), (1.8, [0, -5, 0]), (2.4, [0, 0, 0])]}}, use='安心')
face('face_smug', merge(lids(0.8, -4, 0.3), says('MouthCat'), iris(1, -0.1, 0), ears(0, -4)), use='得意')
face('face_greedy', merge({'*Iris': {'scale': OFF}, '*EyeShine': {'scale': OFF}, '*Coin': {'scale': ON}, '*Sparkle': {'scale': ON}},
                          lids(lash=0.12), says('MouthFang'), ears(0, -8)), 0.8,
     anim={'Tail': {'rotation': [(0, [0, 0, 0]), (0.2, [0, 12, 0]), (0.6, [0, -12, 0]), (0.8, [0, 0, 0])]},
           '*Sparkle': {'scale': [(0, [1, 1, 1]), (0.4, [1.25, 1.25, 1]), (0.8, [1, 1, 1])]}}, use='见钱眼开')
face('face_focus', merge({'*PupilSlit': {'scale': ON}}, lids(0.5, 6, 0.2), says('MouthFlat'), ears(-8, -2)), use='专注（交战）')
face('face_alert', merge(iris(0.72), lids(lash=0.18), BROWS_UP, says('MouthSmallO'), {'MarkExclaim': {'scale': ON}}, ears(-6, -10)), 1.0,
     anim={'MarkExclaim': {'position': [(0, [0, 0, 0]), (0.5, [0, 0.35, 0]), (1.0, [0, 0, 0])]}}, use='吃惊、警觉（！）')
face('face_angry', merge(lids(0.6, 16, 0.25), BROWS_CROSS, says('MouthGrit'), {'MarkAnger': {'scale': ON}}, ears(18, 12)), 0.8,
     anim={'MarkAnger': {'scale': [(0, [1, 1, 1]), (0.4, [1.2, 1.2, 1]), (0.8, [1, 1, 1])]}}, use='生气')
face('face_pain', merge(shut('Squint'), BROWS_WORRIED, says('MouthGrit'), {'MarkSweat': {'scale': ON}}, ears(10, 22)), use='疼')
face('face_flashed', merge(shut('Squint'), {'*TearDrop': {'scale': ON}}, BROWS_WORRIED, says('MouthWavy'), ears(14, 26)), 1.0,
     anim={'*TearDrop': {'position': [(0, [0, 0, 0]), (1.0, [0, -0.3, 0])]}}, use='被闪光弹晃到')
face('face_worried', merge(lids(0.3, -12), iris(1, 0.08, -0.1), BROWS_WORRIED, says('MouthWavy'), {'MarkSweat': {'scale': ON}}, ears(6, 16)),
     use='担心')
face('face_sad', merge(lids(0.5, -14), {'*TearRim': {'scale': ON}, '*TearDrop': {'scale': ON}}, iris(1, 0, -0.12), BROWS_WORRIED,
                       says('MouthFrown'), ears(8, 24)), use='难过（含泪）')
face('face_flustered', merge({'BlushPatch': {'scale': ON}, 'BlushLines': {'scale': ON}}, iris(0.85), lids(0.15), BROWS_WORRIED,
                             says('MouthWavy'), ears(12, 6)), 0.6,
     anim={'*EyeLook': {'position': [(0, [0, 0, 0]), (0.15, [0.06, 0, 0]), (0.3, [0, 0, 0]), (0.45, [-0.06, 0, 0]), (0.6, [0, 0, 0])]}},
     use='害羞、慌')
face('face_sleepy', merge(lids(1.3, -3, 0.3), iris(1, 0, -0.15), ears(4, 18)), 9.0,
     anim={'*UpperLid': {'position': [(0, [0, LID_DROP - 1.2, 0]), (3.0, [0, LID_DROP - 1.5, 0]), (3.3, [0, LID_DROP - 1.1, 0]),
                                      (6.0, [0, LID_DROP - 1.45, 0]), (9.0, [0, LID_DROP - 1.2, 0])]},
           '*Lash': {'position': [(0, [0, -1.2, 0]), (3.0, [0, -1.5, 0]), (3.3, [0, -1.1, 0]), (6.0, [0, -1.45, 0]), (9.0, [0, -1.2, 0])]},
           # a yawn, once round
           '*Eye': {'scale': [(0, ON, 'step'), (6.6, OFF, 'step'), (8.0, ON, 'step')]},
           '*EyeShut': {'scale': [(0, OFF, 'step'), (6.6, ON, 'step'), (8.0, OFF, 'step')]},
           '*EyeClosed': {'scale': [(0, OFF, 'step'), (6.6, ON, 'step'), (8.0, OFF, 'step')]},
           'SmileSoft': {'scale': [(0, ON, 'step'), (6.6, OFF, 'step'), (8.0, ON, 'step')]},
           'MouthYawn': {'scale': [(0, OFF, 'step'), (6.6, ON, 'step'), (8.0, OFF, 'step')]}},
     use='困（歇了一阵）')
face('face_out', merge(shut('Closed'), says('MouthSmallO'), ears(10, 34)), use='昏迷、待救、瘫着')
face('face_puzzled', merge({'MarkQuestion': {'scale': ON}, 'LeftBrow': {'scale': ON, 'position': [0, 0.3, 0]},
                            'RightBrow': {'scale': ON, 'rotation': [0, 0, 8]}},
                           {'RightUpperLid': {'scale': ON, 'position': [0, LID_DROP - 0.35, 0]}, 'RightLash': {'position': [0, -0.35, 0]}},
                           iris(1, -0.12, 0.1), says('MouthPout'), {'Right_ear': {'rotation': [0, 0, -14]}, 'Left_ear': {'rotation': [0, 0, -4]}}),
     use='不解（？）')


def clip_keys(spec: dict, k: float) -> dict:
    """A face's keys, both sides, in Blockbench's terms: bone -> channel -> [(time, value, lerp)]. Positions scale by k."""
    out: dict[str, dict] = OrderedDict()
    length = spec['length']

    def add(bone, ch, frames):
        for b, mirrored in sides(bone):
            fr = []
            for f in frames:
                t, v = f[0], f[1]
                lerp = f[2] if len(f) > 2 else 'linear'
                v = mirror_key(b, ch, v) if mirrored else list(v)
                if ch == 'position':
                    v = [x * k for x in v]
                fr.append((t, v, lerp))
            out.setdefault(b, OrderedDict())[ch] = fr

    for bone, chans in spec['keys'].items():
        for ch, v in chans.items():
            if bone in spec['anim'] and ch in spec['anim'][bone]:
                continue
            add(bone, ch, [(0.0, v)])
    for bone, chans in spec['anim'].items():
        for ch, frames in chans.items():
            add(bone, ch, frames)
    return out


# ------------------------------------------------------------------------------------------------------ helmet fit

HELMET_FIT = 'HelmetFit'
HELMET_CLIP = 'gear_helmet'
# How far behind a helmet's front her tucked bangs end up, in model units.
HELMET_MARGIN = 0.15
# What of hers out in front is hidden under a helmet, not tucked in: her fish hairpin, on her bangs (it would peek out
# from under the rim).
HELMET_HIDE = ('FishPin',)


def turn(r):
    """Blockbench's Euler angles (degrees) as a matrix, Rz·Ry·Rx."""
    x, y, z = (math.radians(v) for v in r)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    rx = ((1, 0, 0), (0, cx, -sx), (0, sx, cx))
    ry = ((cy, 0, sy), (0, 1, 0), (-sy, 0, cy))
    rz = ((cz, -sz, 0), (sz, cz, 0), (0, 0, 1))

    def mul(a, b):
        return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))
    return mul(rz, mul(ry, rx))


def at_rest(p: Project, e: dict) -> list[tuple]:
    """An element's eight corners in the model's space at rest: its own turn, then each group's above it."""
    i = e.get('inflate', 0) or 0
    lo, hi = [v - i for v in e['from']], [v + i for v in e['to']]
    pts = [(x, y, z) for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])]

    def about(pts, r, o):
        if not any(abs(v) > 1e-9 for v in r):
            return pts
        m = turn(r)
        return [tuple(o[a] + sum(m[a][b] * (q[b] - o[b]) for b in range(3)) for a in range(3)) for q in pts]

    pts = about(pts, e.get('rotation') or (0, 0, 0), e.get('origin', (0, 0, 0)))
    g = p.parent[e['uuid']]
    while g:
        pts = about(pts, p.groups[g].get('rotation') or (0, 0, 0), p.groups[g].get('origin', (0, 0, 0)))
        g = p.parent[g]
    return pts


def own_box(p: Project, name: str):
    pts = [q for c in p.nodes[p.group(name)['uuid']]['children'] if isinstance(c, str) for q in at_rest(p, p.els[c])]
    return [min(q[a] for q in pts) for a in range(3)], [max(q[a] for q in pts) for a in range(3)]


def helmet_fit(p: Project) -> dict:
    """
    Her bangs under a helmet (the companion spec, section 2), and the keys of the clip that tucks them in. A helmet goes
    round her skull and ``BaseHair``, armour's thickness (1) over them, so its front is 1 before theirs. Her hair cubes
    that reach past it go, each group's, into a new child group ``HelmetFit<group>`` (so they keep to their group's turns
    and clips). The clip ``gear_helmet``, played while something is on her head, squeezes those groups towards her face
    (scale z, about the front of her face) until the foremost is ``HELMET_MARGIN`` behind the helmet's front; the groups
    of ``HELMET_HIDE`` (each all out in front) it scales to nothing instead.
    """
    lo, hi = own_box(p, 'Head')
    face = lo[2]
    b_lo, _ = own_box(p, 'BaseHair')
    front = min(lo[2], b_lo[2]) - 1.0
    bottom = min(lo[1], b_lo[1])
    picked = OrderedDict()

    def walk(u):
        g = p.groups[u]
        if g['name'].startswith(HELMET_FIT):
            return
        for c in p.nodes[u]['children']:
            if isinstance(c, str):
                e = p.els[c]
                q = at_rest(p, e)
                if e.get('export', True) and min(v[2] for v in q) < front - 0.02 and max(v[1] for v in q) > bottom:
                    picked.setdefault(g['name'], []).append(e)
            else:
                walk(c['uuid'])

    walk(p.group('Hair')['uuid'])
    for group in HELMET_HIDE:
        if len(picked.get(group, ())) != sum(1 for c in p.nodes[p.group(group)['uuid']]['children'] if isinstance(c, str)):
            raise SystemExit(f'{group} is not all out in front of a helmet: hide it whole or not at all')
    nearest = min(v[2] for group, es in picked.items() if group not in HELMET_HIDE for e in es for v in at_rest(p, e))
    s = (front + HELMET_MARGIN - face) / (nearest - face)
    keys = OrderedDict()
    for group, es in picked.items():
        o = p.group(group)['origin']
        name = HELMET_FIT + group
        p.add_group(name, group, (o[0], o[1], face), hidden=False)
        for e in es:
            p.move(e, name)
        keys[name] = OrderedDict(scale=[(0.0, (0.0, 0.0, 0.0) if group in HELMET_HIDE else (1.0, 1.0, round(s, 4)), 'linear')])
    return keys


def rest_keys(hidden: list[str]) -> dict:
    return OrderedDict((b, OrderedDict(scale=[(0.0, OFF, 'linear')])) for b in hidden)


def num(v: float) -> float:
    v = round(float(v), 5) + 0.0
    return v


def to_bedrock(keys: dict, length: float) -> OrderedDict:
    bones = OrderedDict()
    for bone in sorted(keys):
        chans = OrderedDict()
        for ch in ('rotation', 'position', 'scale'):
            if ch not in keys[bone]:
                continue
            frames = OrderedDict()
            for t, v, lerp in keys[bone][ch]:
                if ch == 'rotation':
                    v = [-v[0], -v[1], v[2]]
                elif ch == 'position':
                    v = [-v[0], v[1], v[2]]
                key = time_key(t)
                if key in frames:
                    raise ValueError(f'{bone} {ch}: two keys at {key}')
                frames[key] = OrderedDict(post=[num(x) for x in v], lerp_mode=lerp)
            chans[ch] = frames
        bones[bone] = chans
    return OrderedDict(loop=True, animation_length=length, bones=bones)


def time_key(t: float) -> str:
    t = round(float(t), 5)
    return repr(t) if t != int(t) else f'{int(t)}.0' if t == 0 else str(int(t))


def to_blockbench(p: Project, name: str, keys: dict, length: float) -> dict:
    animators = OrderedDict()
    for bone in sorted(keys):
        g = p.group(bone)
        kfs = []
        for ch in ('rotation', 'position', 'scale'):
            for i, (t, v, lerp) in enumerate(keys[bone].get(ch, [])):
                kfs.append(OrderedDict(channel=ch, data_points=[OrderedDict(x=str(num(v[0])), y=str(num(v[1])), z=str(num(v[2])))],
                                       uuid=p.uid('kf', name, bone, ch, str(i)), time=round(float(t), 5), color=-1, interpolation=lerp))
        animators[g['uuid']] = OrderedDict(name=bone, type='bone', rotation_global=False, quaternion_interpolation=False, keyframes=kfs)
    return OrderedDict(uuid=p.uid('animation', name), name=name, loop='loop', override=False, length=length, snapping=100, selected=False,
                       saved=True, path='', scope=0, anim_time_update='', blend_weight='', start_delay='', loop_delay='', animators=animators)


# --------------------------------------------------------------------------------------------------------- exports

def fl(v):
    return float(v) + 0.0


def export_geo(p: Project, identifier: str) -> dict:
    """The geometry as Blockbench's Bedrock export writes it."""
    bones = []

    def walk(node, parent):
        g = p.groups[node['uuid']]
        b = OrderedDict(name=g['name'])
        if parent is not None:
            b['parent'] = parent
        o = g['origin']
        b['pivot'] = [fl(-o[0]), fl(o[1]), fl(o[2])]
        r = g.get('rotation', [0, 0, 0])
        if any(r):
            b['rotation'] = [fl(-r[0]), fl(-r[1]), fl(r[2])]
        cubes = [cube(p.els[c]) for c in node['children'] if isinstance(c, str) and p.els[c].get('export', True)]
        if cubes:
            b['cubes'] = cubes
        bones.append(b)
        for c in node['children']:
            if isinstance(c, dict):
                walk(c, g['name'])

    for n in p.d['outliner']:
        if isinstance(n, dict):
            walk(n, None)
    d = p.d
    res = d['resolution']
    return OrderedDict([('format_version', '1.12.0'), ('minecraft:geometry', [OrderedDict(
        description=OrderedDict(identifier=identifier, texture_width=res['width'], texture_height=res['height'],
                                visible_bounds_width=d['visible_box'][0], visible_bounds_height=d['visible_box'][1],
                                visible_bounds_offset=[0, d['visible_box'][2], 0]), bones=bones)])])


def cube(e):
    f, t = e['from'], e['to']
    c = OrderedDict(origin=[fl(-t[0]), fl(f[1]), fl(f[2])], size=[fl(round(t[i] - f[i], 5)) for i in range(3)])
    if e.get('inflate'):
        c['inflate'] = e['inflate']
    r = e.get('rotation', [0, 0, 0])
    if any(r):
        o = e['origin']
        c['pivot'] = [fl(-o[0]), fl(o[1]), fl(o[2])]
        c['rotation'] = [fl(-r[0]), fl(-r[1]), fl(r[2])]
    uv = OrderedDict()
    for face in ('north', 'east', 'south', 'west', 'up', 'down'):
        fd = e['faces'].get(face)
        if not fd or fd.get('texture') is None:
            continue
        u = fd['uv']
        if face in ('up', 'down'):
            entry = OrderedDict(uv=[u[2], u[3]], uv_size=[u[0] - u[2], u[1] - u[3]])
        else:
            entry = OrderedDict(uv=[u[0], u[1]], uv_size=[u[2] - u[0], u[3] - u[1]])
        if fd.get('rotation'):
            entry['uv_rotation'] = fd['rotation']
        uv[face] = entry
    c['uv'] = uv
    return c


def export_animations(p: Project) -> dict:
    """The project's animations as Blockbench's Bedrock export writes them (values; key spelling aside)."""
    out = OrderedDict()
    for a in p.d['animations']:
        loop = {'once': False, 'loop': True, 'hold': 'hold_on_last_frame'}[a['loop']]
        bones = OrderedDict()
        for an in a.get('animators', {}).values():
            chans = OrderedDict()
            for kf in sorted(an['keyframes'], key=lambda k: k['time']):
                ch = kf['channel']
                dp = kf['data_points'][0]
                v = [float(dp['x']), float(dp['y']), float(dp['z'])]
                if ch == 'rotation':
                    v = [-v[0] + 0.0, -v[1] + 0.0, v[2]]
                elif ch == 'position':
                    v = [-v[0] + 0.0, v[1], v[2]]
                chans.setdefault(ch, []).append((round(float(kf['time']), 5), v, kf.get('interpolation', 'linear')))
            if chans:
                bones[an['name']] = chans
        out[a['name']] = (loop, a['length'], bones)
    return out


def same_animations(project: dict, game: dict) -> list[str]:
    """Clips whose values differ between the project's export and the game's file."""
    bad = []
    for name, clip in game['animations'].items():
        if name not in project:
            bad.append(name + ' (not in the project)')
            continue
        loop, length, bones = project[name]
        if loop != clip['loop'] or abs(length - clip['animation_length']) > 1e-6 or set(bones) != set(clip['bones']):
            bad.append(name)
            continue
        for b, chans in clip['bones'].items():
            if set(chans) != set(bones[b]):
                bad.append(name)
                break
            for ch, frames in chans.items():
                mine = {t: ([round(x, 5) for x in v], lerp) for t, v, lerp in bones[b][ch]}
                theirs = {round(float(t), 5): ([round(x, 5) for x in f['post']], f.get('lerp_mode', 'linear')) for t, f in frames.items()}
                if mine != theirs:
                    bad.append(f'{name}/{b}/{ch}')
                    break
    return bad


def texture(d: dict) -> Image.Image:
    src = d['textures'][0]['source']
    return Image.open(io.BytesIO(base64.b64decode(src.split(',', 1)[1]))).convert('RGBA')


def png(im: Image.Image) -> bytes:
    buf = io.BytesIO()
    im.save(buf, 'PNG', optimize=True)
    return buf.getvalue()


def dumps(o) -> str:
    return json.dumps(o, separators=(',', ':'), ensure_ascii=False)


# ---------------------------------------------------------------------------------------------------- the README

# When each face shows (the game's face.Mood; kept here for the README).
WHEN = OrderedDict([
    ('face_default', '平常；下面都不成立时'),
    ('face_happy', '台词 fight_over、revived_thanks、recruited；动作 act_greet、act_hand_over；主人打开她的装备；主人在旁、无事时偶尔'),
    ('face_content', '台词 rest_chat；主人在旁、无事时偶尔（多数是这个）'),
    ('face_smug', '台词 room_clear、charge_set、enemy_down'),
    ('face_greedy', '动作 act_greedy（被雇下、收到钱时）'),
    ('face_focus', '交战中（她或小队知道有敌人）；台词 breach_countdown、breach_go'),
    ('face_alert', '台词 contact（报敌）；player_downed 的头一秒'),
    ('face_angry', '被小队以外的人打了（疼过以后）；主人被打'),
    ('face_pain', '倒地但清醒；1.5 秒内挨过打；台词 hurt、downed'),
    ('face_flashed', '失明（闪光弹、催泪烟）'),
    ('face_worried', '台词 low_meds、no_item、low_ammo、out_of_ammo、reviving、cover_me；player_downed 一秒以后'),
    ('face_sad', '无事时主人在旁且血量低于 35%'),
    ('face_flustered', '台词 outfit_shop、outfit_field（主人给她换衣服）'),
    ('face_sleepy', '躺下休息，或坐了 5 秒以上；动作 act_yawn'),
    ('face_out', '昏迷、待救、被扣住（死亡取消）：布娃娃'),
    ('face_puzzled', '台词 cant_reach'),
])

DESCRIBE = {
    'EyeLook': '看的方向（虹膜和高光一起移动）', 'Iris': '虹膜（原 eye_8 / eye_26），缩小 = 瞪眼', 'EyeShine': '高光（原 eye_7 / eye_25）',
    'Lash': '睫毛（原 lash 和 trim），随上眼皮下移、倾斜', 'PupilSlit': '竖瞳（猫眼）虹膜', 'Coin': '铜钱眼（方孔钱）', 'Sparkle': '星星高光',
    'UpperLid': '上眼皮：皮肤片，在脸面后、虹膜前，只在眼洞里看得到', 'LowerLid': '下眼皮', 'TearRim': '眼眶里的泪', 'EyeShut': '闭眼时盖住眼洞的皮肤',
    'EyeHappy': '^ 笑眼', 'EyeSquint': '> < 紧闭', 'EyeClosed': '︶ 闭眼（睡、昏迷）', 'TearDrop': '眼角的泪珠', 'Brows': '眉毛（只在要时显示，画在刘海前面）',
    'Brow': '眉毛', 'Blush': '红晕', 'BlushPatch': '大片红晕', 'BlushLines': '红晕斜线', 'Marks': '符号', 'MarkAnger': '💢 青筋',
    'MarkSweat': '汗滴', 'MarkExclaim': '！（四面可见）', 'MarkQuestion': '？（四面可见）',
}


def describe(name):
    for k in sorted(DESCRIBE, key=len, reverse=True):
        if name.endswith(k) or name == k:
            return DESCRIBE[k]
    if name.startswith('Mouth'):
        return '嘴：' + name[5:]
    return ''


def both(bones):
    """Right/Left pairs written once (as *X)."""
    out = []
    for b in bones:
        if b.startswith('Left') and 'Right' + b[4:] in bones:
            continue
        out.append(b.replace('Right', '左右') if b.startswith('Right') and 'Left' + b[5:] in bones else b)
    return [{'左右_ear': '左右耳', 'Right_ear': '右耳', 'Left_ear': '左耳', 'Tail': '尾巴'}.get(b, b) for b in out]


def readme(out: Path, n_hidden: int):
    rows = []
    for name, spec in FACES.items():
        keys = clip_keys(spec, 1.0)
        shown, gone, moved = [], [], []
        hidden = {n for n, _, h in PARTS if h}
        for bone, chans in keys.items():
            sc = chans.get('scale')
            if sc and bone in hidden and any(v[0] >= 0.5 for _, v, _ in sc):
                shown.append(bone)
            elif sc and bone not in hidden and any(v[0] < 0.5 for _, v, _ in sc):
                gone.append(bone)
            if any(c in chans for c in ('position', 'rotation')) or (sc and len(sc) > 1):
                moved.append(bone)
        rows.append(f'| `{name}` | {spec["use"]} | {"、".join(both(shown)) or "—"} | {"、".join(both(gone)) or "—"} | '
                    f'{"、".join(both(moved)) or "—"} | {WHEN.get(name, "")} |')
    parts = [f'| `{n}` | `{p}` | {"隐藏" if h else "显示"} | {describe(n)} |' for n, p, h in PARTS]
    text = README.format(faces='\n'.join(rows), parts='\n'.join(parts), n_faces=len(FACES), n_hidden=n_hidden)
    (out / 'README.md').write_text(text, encoding='utf-8')


README = '''# 千两 v12 · 表情

给千两（模型名 `senryou`，早先占位名小满）加了一套表情：{n_faces} 种表情，眼、眉、嘴、红晕、符号、耳朵和尾巴配合。做法参考 Logos 附属琥珀（`kohaku_companion`）的表情，区别是**除了平常的脸，其余部件在工程里默认都隐藏**，打开工程只看得到她平常的脸。

## 文件

| 文件 | 是什么 |
|---|---|
| `senryou_field_v12.bbmodel` | 轻装工程（来自 `小满_v8-第三批动画/xiaoman_field_8.bbmodel`） |
| `senryou_shop_v12.bbmodel` | 行商装工程（来自 `xiaoman_shop_5.bbmodel`） |
| `表情样张_轻装.png`、`表情样张_行商装.png` | 游戏内截图：每种表情近景和 5 格外（5 格外按屏幕原像素） |
| `表情样张_戴头盔.png` | 戴铁头盔时的几种（眉毛画在剩下的刘海前面，符号在头盔上） |

- 两个工程相对 v8 只加不改：原有的方块、动画（129 段）和贴图都在；眼睛里的几块挪进了新的子组（见下表），位置不变。
- 贴图从 112×103（行商装 112×85）扩到 320×224，新东西都画在右边和下面，原有 UV 不变。
- 头部两套衣服只差大小（行商装是轻装的 10/9），所以表情部件按轻装画一次，按比例放到行商装上。
- 工程由仓库里的脚本生成，可以重跑：`python -I tools/art/apoc_art/companion_faces.py`（读 v8 的两个工程，写本目录的工程和本说明，以及游戏里的 geo、动画、贴图）。`--check` 只核对游戏里的文件是不是本目录两个工程导出的样子；`--sheet <截图目录>` 拼表情样张（截图来自 `./gradlew :apoc-companion:runClient -PcompanionScenes=faces`）。

## 怎么预览一个表情

1. 打开工程。大纲里灰掉的（眼睛图标关着的）组就是隐藏的表情部件。
2. 看下面“表情”表里这个表情“显示”一列：在大纲里把这些组的眼睛图标点开（左右成对的两个都要点；眉毛、红晕、符号还要点开装它们的 `Brows`、`Blush`、`Marks`）。
3. 到动画页，选中 `face_…` 播放。它会把这些部件放大到 1、把平常的部件（“藏起”一列）缩到 0、挪眼皮和耳朵。
4. 看完把点开的组再关上，保持工程整洁。

`face_rest` 不用播：它是给游戏用的（见下）。

## 游戏里怎么藏

- 动画文件里有一段常驻的 `face_rest`：脚本按工程里**隐藏的、自己带方块的组**生成，把它们缩放到 0。游戏里它在最底层一直播，表情片段（`face_…`）在它上面把要用的部件放大回 1。缩放为 0 的骨骼渲染时直接跳过，不画。
- 以后加部件：在工程里建组、把它隐藏，重跑脚本，`face_rest` 就跟着更新。也可以手改 `face_rest`：每个默认隐藏的组一行“缩放 0”。
- 层的顺序：`face_rest` → 姿态 → 上身 → 探身 → **表情** → 眨眼 → 说话 → 动作。带自己表情的动作（`act_greet`、`act_greedy`、`act_pain`、`act_yawn` 等，会动眼睛或嘴的）播的时候，表情层让开，动作播完再回来。
- 眨眼（`act_blink`）每 2.5–6 秒一次，闭着眼的表情不眨。说话时：表情用的是平常的嘴就播 `act_talk`，否则让表情自己的嘴一张一合。
- 原来的眼皮（`Eyelid/RightLid`、`LeftLid`）和张嘴（`SmileOpen`）照旧藏在脸后面，由眨眼、说话和 `act_…` 动作推到前面；它们不算隐藏部件，工程里照旧显示（本来就看不见）。

## 表情

“显示”：要点亮的部件（左右 = 左右各一个）；“藏起”：这时缩到 0 的平常部件；“动”：位置、角度有变化或有动画的。

| 片段 | 表情 | 显示 | 藏起 | 动 | 什么时候 |
|---|---|---|---|---|---|
{faces}

## 部件

{n_hidden} 个隐藏部件（`face_rest` 缩放到 0 的），另有只装它们的 `Brows`、`Blush`、`Marks` 三个组也隐藏。名字照琥珀：`Right…`、`Left…` 是她的右、左（在 Blockbench 里 x 为正的一边是右）。

| 组 | 父组 | 默认 | 是什么 |
|---|---|---|---|
{parts}

- 眼睛里由前到后：脸面（`face_1`，眼洞透明）和眼角遮罩 `eye_6` → 上眼皮 → 下眼皮 → 泪 → 星星 → 高光 → 竖瞳 / 铜钱 → 虹膜 → 眼白 `panel_9`。眼皮在脸面后面，所以只在眼洞里露出来。
- 闭眼类（笑眼、紧闭、闭眼）：把整只睁着的眼（`RightEye`）缩到 0，`RightEyeShut` 的皮肤盖住眼洞，线画在脸前面。
- 眉毛平常被刘海挡住；要用时显示的眉毛画在刘海前面（动漫的“眉毛透过头发”）。
- 所有放进 `Eyes` 里的新部件都在原来眼睛的高度范围里（护目镜按这个高度对齐，新部件不改它）。
'''


# ---------------------------------------------------------------------------------------------- contact sheets

OUTFIT_NAMES = {'field': '轻装', 'shop': '行商装'}


def font(size):
    from PIL import ImageFont
    for f in ('C:/Windows/Fonts/msyh.ttc', 'C:/Windows/Fonts/simhei.ttf'):
        try:
            return ImageFont.truetype(f, size)
        except OSError:
            pass
    return ImageFont.load_default()


def sheets(shots: Path, out: Path):
    """Contact sheets of the faces scene's screenshots ({@code -PcompanionScenes=faces}): per outfit, each face close up
    and from five blocks off (that one at the screen's own pixels), named."""
    out.mkdir(parents=True, exist_ok=True)
    big, small = font(26), font(18)
    for outfit, cn in OUTFIT_NAMES.items():
        tiles = []
        for name, spec in FACES.items():
            face = name[len('face_'):]
            near = shots / f'apoc-companion_face_{outfit}_{face}_near.png'
            far = shots / f'apoc-companion_face_{outfit}_{face}_far.png'
            if not near.exists() or not far.exists():
                raise SystemExit(f'no screenshot {near.name} or {far.name} in {shots}')
            a, b = Image.open(near).convert('RGB'), Image.open(far).convert('RGB')
            # close up: her head and what is over it (the camera looks a little over her face)
            H = a.height
            a = a.crop((a.width // 2 - round(0.32 * H), round(0.02 * H), a.width // 2 + round(0.32 * H), round(0.8 * H)))
            a = a.resize((330, round(330 * a.height / a.width)), Image.Resampling.LANCZOS)
            # five blocks off: as the screen has it, and the same pixels twice the size
            t = round(b.height * 0.2)
            b = b.crop((b.width // 2 - t // 2, b.height // 2 - t // 2 - b.height // 80, b.width // 2 + t // 2, b.height // 2 + t // 2 - b.height // 80))
            b2 = b.resize((b.width * 2, b.height * 2), Image.Resampling.NEAREST)
            tile = Image.new('RGB', (a.width + 12 + b2.width, 44 + max(a.height, b.height + 30 + b2.height)), (32, 30, 40))
            tile.paste(a, (0, 44))
            x = a.width + 12
            tile.paste(b, (x, 44 + 26))
            tile.paste(b2, (x, 44 + 26 + b.height + 4))
            d = ImageDraw.Draw(tile)
            d.text((6, 6), f'{spec["use"]}  {name}', font=big, fill=(240, 236, 228))
            d.text((x + 2, 46), '5 格：原像素 / 放大 2 倍', font=small, fill=(170, 166, 176))
            tiles.append(tile)
        cols = 4
        w, h = tiles[0].size
        rows = (len(tiles) + cols - 1) // cols
        sheet = Image.new('RGB', (cols * (w + 16) + 16, rows * (h + 16) + 76), (20, 19, 26))
        ImageDraw.Draw(sheet).text((16, 18), f'千两 · {cn}（senryou_{outfit}）· 表情一览：左为近景，右为 5 格外（游戏内截图，1280×800，视野 70）', font=font(32), fill=(255, 250, 240))
        for i, tile in enumerate(tiles):
            sheet.paste(tile, (16 + (i % cols) * (w + 16), 76 + (i // cols) * (h + 16)))
        path = out / f'表情样张_{cn}.png'
        sheet.save(path, optimize=True)
        print('wrote', path)
    # under a helmet (the scene's last shots): brows over what is left of her fringe, the marks
    helmeted = sorted(shots.glob('apoc-companion_face_helmet_*.png'))
    if helmeted:
        ims = []
        for f in helmeted:
            im = Image.open(f).convert('RGB')
            H = im.height
            ims.append(im.crop((im.width // 2 - round(0.39 * H), 0, im.width // 2 + round(0.39 * H), round(0.8 * H))).resize((420, 431), Image.Resampling.LANCZOS))
        sheet = Image.new('RGB', (len(ims) * 436 + 16, 431 + 76), (20, 19, 26))
        ImageDraw.Draw(sheet).text((16, 18), '戴铁头盔：' + '、'.join(f.stem.rsplit('_', 1)[1] for f in helmeted), font=font(32), fill=(255, 250, 240))
        for i, im in enumerate(ims):
            sheet.paste(im, (16 + i * 436, 76))
        path = out / '表情样张_戴头盔.png'
        sheet.save(path, optimize=True)
        print('wrote', path)


# ------------------------------------------------------------------------------------------------------------ main

def build(src: dict, outfit: str, game_animations: dict):
    """The new project, geometry, texture and animation file for {@code outfit}."""
    d = copy.deepcopy(src)
    p = Project(d, outfit)
    old = texture(d)
    eye6 = p.element('eye_6', 'RightEye')
    k = (eye6['to'][0] - eye6['from'][0]) / (2 * EYE_HALF)
    head = tuple(p.group('Head')['origin'])
    iris_r = p.element('eye_8', 'RightEye')['faces']['north']['uv'][:2]
    iris_l = p.element('eye_26', 'LeftEye')['faces']['north']['uv'][:2]
    at = build_atlas(old, iris_r, iris_l)
    tex = Image.new('RGBA', (TEX_W, TEX_H), (0, 0, 0, 0))
    tex.alpha_composite(old, (0, 0))
    tex.alpha_composite(at.img, (X0, 0))

    PARTS.clear() if outfit == 'field' else None
    rig(p, at, k, head)
    hidden = [g['name'] for g in d['groups'] if not g['visibility'] and any(isinstance(c, str) for c in p.nodes[g['uuid']]['children'])]
    for g in [g for g in d['groups'] if not g['visibility']]:
        p.hide(g['name'])

    # names and texture
    d['name'] = f'senryou_{outfit}_v12'
    d['model_identifier'] = f'senryou_{outfit}'
    d['resolution'] = {'width': TEX_W, 'height': TEX_H}
    t = d['textures'][0]
    t.update(name=f'senryou_{outfit}.png', width=TEX_W, height=TEX_H, uv_width=TEX_W, uv_height=TEX_H)
    t['source'] = 'data:image/png;base64,' + base64.b64encode(png(tex)).decode('ascii')

    # clips: the resident one that hides what is hidden, then the faces
    anims = OrderedDict(game_animations['animations'])
    new = [('face_rest', rest_keys(hidden), 1.0)] + [(n, clip_keys(s, k), s['length']) for n, s in FACES.items()]
    if outfit == 'field':  # her trader's clothes take no gear (the companion spec, section 4)
        new.append((HELMET_CLIP, helmet_fit(p), 1.0))
    names = {g['name'] for g in d['groups']}
    for name, keys, length in new:
        for b in keys:
            if b not in names:
                raise SystemExit(f'{name} keys {b}, which {outfit} has not')
        d['animations'] = [a for a in d['animations'] if a['name'] != name] + [to_blockbench(p, name, keys, length)]
        anims[name] = to_bedrock(keys, length)
    game = OrderedDict(format_version=game_animations['format_version'], animations=anims)
    bad = same_animations(export_animations(p), game)
    if bad:
        raise SystemExit(f'{outfit}: the project does not export to the game\'s animations: {bad[:5]}')
    return d, export_geo(p, f'geometry.senryou_{outfit}'), tex, game, hidden


def main(argv=None) -> int:
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    ap = argparse.ArgumentParser(description=__doc__.split('\n\n')[0])
    ap.add_argument('--src', type=Path, default=PACK / '小满_v8-第三批动画')
    ap.add_argument('--out', type=Path, default=PACK / '千两_v12-表情')
    ap.add_argument('--repo', type=Path, default=ROOT)
    ap.add_argument('--check', action='store_true', help='only say whether the game\'s files are what the projects in --out export')
    ap.add_argument('--sheet', type=Path, metavar='SCREENSHOTS', help='only make the contact sheets, from the faces scene\'s screenshots')
    a = ap.parse_args(argv)
    assets = a.repo / ASSETS
    if a.sheet:
        sheets(a.sheet, a.out)
        return 0
    if a.check:
        ok = True
        for outfit in SRC:
            path = a.out / OUT[outfit] if (a.out / OUT[outfit]).exists() else a.src / SRC[outfit]
            p = Project(json.loads(path.read_text(encoding='utf-8')), outfit)
            print(f'{outfit}: {path.name}')
            geo = dumps(export_geo(p, f'geometry.senryou_{outfit}'))
            same_geo = geo == (assets / 'geo' / f'senryou_{outfit}.geo.json').read_text(encoding='utf-8')
            game = json.loads((assets / 'animations' / f'senryou_{outfit}.animation.json').read_text(encoding='utf-8'), object_pairs_hook=OrderedDict)
            bad = same_animations(export_animations(p), game)
            same_png = png(texture(p.d)) == png(Image.open(assets / 'textures' / 'entity' / f'senryou_{outfit}.png').convert('RGBA'))
            print(f'{outfit}: geometry {"same" if same_geo else "DIFFERENT"}, animations {"same" if not bad else "DIFFERENT " + str(bad[:5])}, '
                  f'texture {"same" if same_png else "DIFFERENT"}')
            ok &= same_geo and not bad and same_png
        return 0 if ok else 1
    a.out.mkdir(parents=True, exist_ok=True)
    for outfit, name in SRC.items():
        src = json.loads((a.src / name).read_text(encoding='utf-8'), object_pairs_hook=OrderedDict)
        # the game's animation file, as it was before the faces (the faces are added again on every run)
        game_path = assets / 'animations' / f'senryou_{outfit}.animation.json'
        game = json.loads(game_path.read_text(encoding='utf-8'), object_pairs_hook=OrderedDict)
        game['animations'] = OrderedDict((n, c) for n, c in game['animations'].items() if not n.startswith('face_') and n != HELMET_CLIP)
        d, geo, tex, anims, hidden = build(src, outfit, game)
        (a.out / OUT[outfit]).write_text(json.dumps(d, ensure_ascii=False), encoding='utf-8')
        (assets / 'geo' / f'senryou_{outfit}.geo.json').write_text(dumps(geo), encoding='utf-8')
        game_path.write_text(dumps(anims), encoding='utf-8')
        (assets / 'textures' / 'entity' / f'senryou_{outfit}.png').write_bytes(png(tex))
        print(f'{outfit}: {len(hidden)} hidden parts, {len(FACES)} faces -> {a.out / OUT[outfit]}')
    readme(a.out, len(hidden))
    return 0


if __name__ == '__main__':
    sys.exit(main())
