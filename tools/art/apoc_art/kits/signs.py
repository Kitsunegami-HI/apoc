"""The signs of a small town: over shops, off their walls, along the road.

What is on a wall has the wall to the south (z = 16) and faces north; a blade sign stands out from its wall northwards and is
read from the west and the east. Fronts are painted twice as fine as the rest, 64 texels to a block, for the lettering.
"""
from __future__ import annotations

import math
from functools import lru_cache, partial

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

from ..marks import *
from ..marks import GLYPHS
from ..marks import runs as weep
from ..materials import DUST, GRIME, IRON, RUST, _wood, tone
from ..solid import Mat, Patch
from ..stuff import named
from ..surface import SS, Paint, Tone, seed_of, step
from . import makes
from .nature import CUSHION, GRASS, SEDGE, mass, sheet, shoot, tuft, upright
from .street import Thing, _mat

K = 4                                   # texels to a sixteenth on a front (detail 2)
INK = Tone('#1b1c1e', '#2b2c2e', '#3d3e3f', '#525250')


# --- This file's own materials ------------------------------------------------------------------------------------


def _acrylic(colour: str) -> Paint:
    """A lamp box's milky plastic: even, yellowed in broad clouds by the sun and its own tubes."""
    p = Paint(3, 3, 'acrylic', colour).fill(tone(colour), .54)
    p.lift((p.cloud(36, 'broad', octaves=2) - .5) * .05)
    p.lay('#a98f58', p.patches(.45, 34, 'yellowed', edge=.7) * .2)
    p.lift(p.cloud(1.6, 'grain', octaves=1) * .012)
    return p


def _tin(colour: str) -> Paint:
    """Sheet steel with a baked or brushed coat: a little uneven, chalky where the sun had it. Its rust comes from {@link flake}."""
    p = Paint(3, 3, 'tin', colour).fill(tone(colour), .5)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .07 + (p.cloud(8, 'rub', octaves=3, stretch=2) - .5) * .035)
    p.lay('#b9b7a8', p.patches(.35, 26, 'chalk', edge=.7) * .16)
    return p


def _plank(colour: str) -> Paint:
    return _wood(tone(colour, 1.05), 'sign' + colour, board=64)


def _vinyl(colour: str) -> Paint:
    """Coated cloth stretched over pipes: smooth, slack folds, chalky."""
    p = Paint(3, 3, 'awn', colour).fill(tone(colour), .5)
    p.lift((p.cloud(18, 'slack', octaves=2, stretch=2.4) - .5) * .09 + (p.cloud(5, 'crease', octaves=2) - .5) * .02)
    p.lay('#b9ae9f', p.patches(.4, 30, 'chalk', edge=.7) * .2)
    return p


def _inside() -> Paint:
    """The inside of a lamp box: white paint gone grey, with what blew in."""
    p = Paint(3, 3, 'inside').fill(Tone('#4a4c47', '#6a6c64', '#8b8c81', '#a5a597'), .45)
    p.lift((p.cloud(20, 'b', octaves=3) - .5) * .1)
    p.lay(RUST, p.patches(.08, 9, 'r', edge=.2) * .5, .4)
    return p


def _washi(colour: str) -> Paint:
    """Oiled paper."""
    p = Paint(3, 3, 'washi', colour).fill(tone(colour), .52)
    p.lift((p.cloud(16, 'b', octaves=4) - .5) * .07 + (p.cloud(2.4, 'fibre', octaves=2, stretch=.4) - .5) * .03)
    return p


def _verdigris() -> Paint:
    """Copper sheet after sixty years: brown where it is dry, green wherever water runs."""
    p = Paint(3, 3, 'verdigris').fill(Tone('#3a3029', '#5a4a3d', '#7a6654', '#97836d'), .45)
    p.lift((p.cloud(20, 'b', octaves=3) - .5) * .06)
    n = p.cloud(13, 'green', octaves=5, rough=.58)
    p.lay(Tone('#3c5a4e', '#5a7c6c', '#7d9d8a', '#a3b9a5'), step(n, .36, .56) * .92, np.clip(.45 + (p.cloud(3, 'gl', octaves=3) - .5) * .8, 0, 1))
    return p


def _keysteel() -> Paint:
    """Plate steel painted yellow, most of it still."""
    p = Paint(3, 3, 'keysteel').fill(tone('#96875f'), .50)
    p.lift((p.cloud(18, 'b', octaves=3) - .5) * .07)
    n = p.cloud(9, 'rust', octaves=5, rough=.6)
    m = step(n, .55, .57)
    p.lay(RUST, step(n, .42, .56) * .34, .6)
    p.lay(RUST, m * .92, np.clip(.42 + (p.cloud(3, 'rl', octaves=3) - .5) * .8, 0, 1))
    p.lift(np.clip(p.shift(m, -.7, -.7) - m, 0, 1) * .10)
    return p


def _trim() -> Paint:
    """Bright metal that has been out in the salt air: dull, pitted, rust in freckles."""
    p = Paint(3, 3, 'trim').fill(Tone('#4c5453', '#6f7876', '#949c98', '#b5bab3', '#cdcfc6'), .5)
    p.lift((p.cloud(16, 'b', octaves=3) - .5) * .09)
    n = p.cloud(5, 'pits', octaves=5, rough=.66)
    p.lay('#6b5443', step(n, .55, .70) * .4)
    p.lay(RUST, step(n, .69, .74) * .85, .4)
    return p


def _oldbrass() -> Paint:
    p = Paint(3, 3, 'oldbrass').fill(Tone('#2f2919', '#5a5034', '#8a7c54', '#b3a474', '#cdbf96'), .70)
    p.lift((p.cloud(14, 'b', octaves=3) - .5) * .09)
    return p


OWN = {'inside': lambda: Mat(_inside, edge=.04, grime=.5), 'trim': lambda: Mat(_trim, edge=.07, grime=.35), 'oldbrass': lambda: Mat(_oldbrass, edge=.08, grime=.35),
       'copperold': lambda: Mat(_verdigris, edge=.05, grime=.35), 'keysteel': lambda: Mat(_keysteel, edge=.10, grime=.3)}
FAMILY = {
    'acrylic': lambda c: Mat(lambda: _acrylic(c), edge=.03, grime=.3, ao=.5),
    'tin': lambda c: Mat(lambda: _tin(c), edge=.05, chip=RUST, chips=.3, grime=.4),
    'plank': lambda c: Mat(lambda: _plank(c), edge=.09, chip=Tone('#5a5348', '#7b7365', '#999180'), chips=.4, grime=.45),
    'awn': lambda c: Mat(lambda: _vinyl(c), edge=.05, grime=.4),
    'washi': lambda c: Mat(lambda: _washi(c), edge=.02, grime=.35, ao=.5),
}


@named
@lru_cache(None)
def _own(name: str) -> Mat:
    family, _, colour = name.partition(':')
    if name in OWN: return OWN[name]()
    return FAMILY[family](colour) if family in FAMILY else _mat(name)


# --- Lettering ----------------------------------------------------------------------------------------------------

FACES_ = {'k': ('NotoSansSC-VF.ttf', 900), 'm': ('NotoSerifSC-VF.ttf', 900), 'g': ('NotoSansSC-VF.ttf', 650)}      # heavy, mincho, plain


def _glyph(ch: str, face: str) -> Image.Image:
    """A character 84 high, its em square from top to foot, in one of three hands (Noto Sans and Noto Serif, SIL Open Font
    License); kept in glyphs/ like those of marks.py."""
    f = GLYPHS / f'{face}{ord(ch):04x}.png'
    if f.exists(): return Image.open(f).convert('L')
    font = ImageFont.truetype(f'C:/Windows/Fonts/{FACES_[face][0]}', 84)
    font.set_variation_by_axes([FACES_[face][1]])
    im = Image.new('L', (max(8, round(font.getlength(ch))), 84), 0)
    ImageDraw.Draw(im).text((0, 74), ch, font=font, fill=255, anchor='ls')
    im.quantize(16).save(f, optimize=True)
    return Image.open(f).convert('L')                                   # as it is kept, or the first drawing would differ from the next


def _upright(ch: str, face: str) -> Image.Image:
    """The stroke for a long vowel, which stands up where words go down."""
    g = _glyph(ch, face)
    im = Image.new('L', (84, 84), 0)
    im.paste(g, ((84 - g.width) // 2, 0))
    return im.transpose(Image.TRANSPOSE)


def letters(p, words: str, x: float, y: float, size: float, face: str = 'k', down: bool = False, gap: float = 0, squeeze: float = 1, fit: float = 0, anchor: str = 'middle',
            lean: float = 0, soft: float = 0, fat: float = 0, stand: bool = False) -> np.ndarray:
    """Where the letters lie, as a mask: {@code size} texels high (the em square), their top at y, x their middle, left or
    right. {@code fit}: squeezed or spread to be this long. {@code soft}: corners rounded by so much; {@code fat}: strokes
    thicker; {@code lean}: slanting forward; {@code stand}: in words that go down the stroke for a long vowel stands up, as it ought to."""
    k, gl = size * SS / 84, [_upright(c, face) if stand and down and c == 'ー' else _glyph(c, face) for c in words]
    if fit and not down:
        long = sum(g.width for g in gl) * k / SS
        if long * squeeze > fit: squeeze = fit / long
        elif len(gl) > 1: gap = (fit - long * squeeze) / (len(gl) - 1)
    elif fit and len(gl) > 1: gap = (fit - size * len(gl)) / (len(gl) - 1)
    canvas = Image.new('L', (p.W, p.H), 0)
    wide = [size if down else g.width * k / SS * squeeze for g in gl]
    long, at = sum(wide) + gap * (len(gl) - 1), 0.0
    left = x - (0 if down else {'left': 0, 'middle': long / 2, 'right': long}[anchor])
    for g, w in zip(gl, wide):
        im = g.resize((max(1, round(g.width * k * squeeze)), max(1, round(size * SS))), Image.LANCZOS)
        if lean:
            more = round(abs(lean) * im.height)
            im = im.transform((im.width + more, im.height), Image.AFFINE, (1, lean, -lean * im.height if lean > 0 else 0, 0, 1, 0), Image.BILINEAR)
        gx, gy = (left * SS - im.width / 2, (y + at) * SS) if down else ((left + at) * SS, y * SS)
        one = Image.new('L', (p.W, p.H), 0)
        one.paste(im, (round(gx), round(gy)))
        canvas = ImageChops.lighter(canvas, one)
        at += w + gap
    if soft or fat:
        r = max(soft, abs(fat) * 1.2, .3)
        m = np.asarray(canvas.filter(ImageFilter.GaussianBlur(r * SS / 1.6)), float) / 255
        c = .5 - .32 * fat / r
        return step(m, c - .1, c + .1)
    return np.asarray(canvas, float) / 255


def grow(m: np.ndarray, r: float) -> np.ndarray:
    """The mask, thicker by r all round (for an outline)."""
    im = Image.fromarray((np.clip(m, 0, 1) * 255).astype('uint8'))
    for _ in range(max(1, round(r * SS / 3))): im = im.filter(ImageFilter.MaxFilter(7))
    return np.asarray(im, float) / 255


def brush(p, m: np.ndarray, key, rough: float = 1) -> np.ndarray:
    """The letters as if written with a big brush: a hand that is not quite steady, dry streaks where it ran out of ink."""
    dx, dy = ((p.cloud(15, 'hand', key, i, octaves=1) - .5) * 2.6 * rough for i in 'xy')
    ys, xs = np.mgrid[0:p.H, 0:p.W]
    m = m[np.clip(ys + (dy * SS).astype(int), 0, p.H - 1), np.clip(xs + (dx * SS).astype(int), 0, p.W - 1)]
    im = Image.fromarray((m * 255).astype('uint8')).filter(ImageFilter.GaussianBlur(.35 * SS))
    m = step(np.asarray(im, float) / 255 + (p.cloud(2.4, 'edge', key, octaves=2) - .5) * .2 * rough, .4, .56)
    dry = p.cloud(1.5, 'dry', key, octaves=2, stretch=.5) * .5 + p.cloud(15, 'dry where', key, octaves=2) * .6
    return m * (1 - step(dry, .82, .92) * .55)


def worn(p, m: np.ndarray, amount: float, key, cell: float = 9) -> np.ndarray:
    """What is left of paint or foil after so many years: gone in flakes with hard edges, not alike all over."""
    f = p.cloud(cell, 'worn', key, octaves=5, rough=.6) * .7 + p.cloud(42, 'worn where', key, octaves=2) * .4
    q = np.quantile(f, 1 - amount)
    return m * (1 - step(f, q - .012, q + .012) * .94)


# --- Weather ------------------------------------------------------------------------------------------------------


def bleach(p, amount: float = .35, frm: str = 'top') -> None:
    """The sun: colours pale and chalky from one side in, unevenly."""
    g = {'top': 1 - p.y / p.h, 'left': 1 - p.x / p.w, 'right': p.x / p.w, 'all': np.full_like(p.x, .6)}[frm]
    p.lay('#bfbbaa', np.clip(g * .7 + (p.cloud(30, 'sun', octaves=3) - .5) * .9, 0, 1) * amount)


def flake(p, deep: float = 9, amount: float = .3, key='', at=(), under: Tone = RUST, sides=(1, 1, 1, 1)) -> np.ndarray:
    """The coat knocked off and rust under it: in from the edges ({@code sides}: how badly left, top, right, foot) and round
    the bolts at (x, y, radius); a brown stain ahead of it, the coat's edge catching the light. {@code sides} 'round': a disc."""
    near = np.zeros_like(p.x)
    if sides == 'round': near, sides = step(p.w / 2 - np.hypot(p.x - p.w / 2, p.y - p.h / 2), deep, 0) * .5, (0, 0, 0, 0)
    for d, k in ((p.x, sides[0]), (p.y, sides[1]), (p.w - p.x, sides[2]), (p.h - p.y, sides[3])):
        if k: near = np.maximum(near, step(d, deep * k, 0) * .5)
    rag = (p.cloud(8, 'ragged', key, octaves=3) - .5) * 1.5
    for x, y, r in at: near = np.maximum(near, step(np.hypot(p.x - x, (p.y - y) * .85) + rag * r, r, r * .15) * .66)
    f = p.cloud(11, 'flake', key, octaves=5, rough=.58) * .62 + near + p.cloud(40, 'flake where', key, octaves=2) * .2
    lim = 1.02 - amount * .55
    m = step(f, lim, lim + .025)
    p.lay(Tone('#7b5a44', '#97755c', '#ae9078'), step(f, lim - .17, lim) * .4, .5)
    p.lay(under, m * .95, np.clip(.3 + (f - lim) * .8 + (p.cloud(3.4, 'flake tone', key, octaves=3) - .5) * .55, .02, .95))
    p.lift(-np.clip(m - p.shift(m, .9, .9), 0, 1) * .13 + np.clip(p.shift(m, -.8, -.8) - m, 0, 1) * .11)
    return m


def dregs(p, high: float = 7, strength: float = .5) -> None:
    """Inside a lamp box, along its foot: dust and dead flies, seen through the plastic."""
    p.lay('#4d4738', step(p.y + (p.cloud(8, 'dregs', octaves=3) - .5) * high * 1.1, p.h - high, p.h - high * .2) * strength)
    p.lay('#6a6350', step(p.y, p.h * .2, 0) * p.cloud(20, 'soot', octaves=3) * strength * .5)


def mossy(p, amount: float, frm: str = 'top') -> None:
    """Moss on what lies flat to the rain, in from one side, thick in the middle of each cushion and thin at its edge."""
    g = {'top': 1 - p.y / p.h, 'foot': p.y / p.h, 'left': 1 - p.x / p.w, 'right': p.x / p.w}[frm]
    f = p.cloud(9, 'moss', frm, octaves=4) * .6 + g * .65
    q = np.quantile(f, 1 - amount)
    m = step(f, q, q + .04)
    p.lift(-np.clip(p.shift(m, .7, .9) - m, 0, 1) * .1)
    p.lay(CUSHION, m * .95, np.clip(.28 + (f - q) * 1.5 + (p.cloud(2.4, 'moss tone', frm, octaves=3) - .5) * .6, 0, 1))


# --- What has grown on them: as in nature.py, only less of it --------------------------------------------------------


def tufts(s: Solid, x: float, z: float, wide: float, high: float, turn: float, seed, dry: float = .12, tn: Tone = GRASS) -> None:
    """Grass at a foot: two sheets across each other and a low one that leans out in front."""
    n = max(9, round(wide * 1.7))
    for i, a in enumerate((turn, turn + 82)):
        sheet(s, upright(x, z, wide, 0, high * (1 - .14 * i), a), lambda g, r: tuft(g, r, n, tn, straw=dry, low=.36, foot=.2, spread=.38, t=(.04, .58)), 'tuft', seed, i, both=True)
    sheet(s, upright(x, z, wide * .8, 0, high * .5, turn + 36, lean=high * .34, out=1), lambda g, r: tuft(g, r, max(7, n - 4), tn, straw=dry, low=.5, foot=.24, spread=.42, t=(.04, .54)), 'low', seed, both=True)


def vine(s: Solid, a, b, h: float, seed, far=(1,), roll: bool = True) -> None:
    """Ivy that hangs {@code h} down from the line a to b (left to right as it is seen), thick along the edge it comes over, single
    strands below. {@code far}: how far down it reaches along the way from a to b, as parts of h."""
    def fn(g, r):
        deep = lambda x: float(np.interp(x / g.w, np.linspace(0, 1, len(far)), far)) if len(far) > 1 else far[0]
        n = max(2, round(g.w / 4.6))
        for i in range(n):
            x = min(g.w - 2, max(2, g.w * (i + .5) / n + r.normal(0, 1)))
            e = min(g.h - 1, g.h * deep(x) * r.uniform(.66, 1))
            shoot(g, r, [(x, 0), (x + r.normal(0, .8), e * .5), (min(g.w - 1.5, max(1.5, x + r.normal(0, 1.4))), e)], size=(3.6, 1.7), t=(.2, .52), down=True, every=1.5)
        for i in range(n + 1):
            x = g.w * (i + r.uniform(.1, .9)) / (n + 1)
            d = min(5.5, g.h * deep(x) * .5) * r.uniform(.6, 1.15)
            mass(g, r, min(g.w - 3.2, max(3.2, x)), d * .4, r.uniform(2.6, 4.6), d, size=(2.4, 3.7), t=(.06, .6))
    a, b = np.array(a, float), np.array(b, float)
    down = np.array([0, h, 0])
    sheet(s, [tuple(a), tuple(a - down), tuple(b - down), tuple(b)], fn, 'vine', seed, both=True)
    if roll:                                                            # what lies over the edge, so that it does not begin at a line
        n = np.cross(b - a, down); n = n / np.linalg.norm(n)
        def top(g, r):
            m = max(2, round(g.w / 4.4))
            for i in range(m):                                          # it thins out to both ends
                f = (i + .5) / m
                k = min(1, 1.5 * math.sin(math.pi * f) ** .8) * r.uniform(.7, 1.1)
                mass(g, r, min(g.w - 3, max(3, g.w * f + r.normal(0, 1))), g.h * (.6 + r.normal(0, .06)), 1.6 + 2.9 * k, 1 + g.h * .34 * k, size=(2.3, 3.5), t=(.12, .66))
        up, out = np.array([0, 1.0, 0]), n * 1.5
        if n[2] > 0 or (abs(n[2]) < .1 and n[0] * (a[0] - 24) < 0): out = -out
        sheet(s, [tuple(a + up - out * .6), tuple(a - up * 2.2 + out), tuple(b - up * 2.2 + out), tuple(b + up - out * .6)], top, 'roll', seed, both=True)


def climb(s: Solid, x: float, z: float, high: float, wide: float, turn: float, seed) -> None:
    """Ivy up a pole: thick about its foot, thinner and with gaps above, a shoot or two at the top."""
    def fn(g, r):
        c, n = g.w / 2, max(4, round(g.h / 5))
        for i in range(2): shoot(g, r, [(c + r.normal(0, 1), g.h), (c + r.normal(0, 1.6), g.h * .5), (c + (i * 2 - 1) * 1.6 + r.normal(0, .5), g.h * (.03 + .14 * i))], size=(3.2, 1.6), t=(.2, .5), every=1.5)
        for i in range(n):
            k = 1 - (i + .3) / n * .8                                   # 1 at the foot
            if i > 1 and r.random() < .22: continue
            mass(g, r, c + (1 if i % 2 else -1) * g.w * .1 + r.normal(0, .8), g.h * k - 1, g.w * (.14 + .22 * k * r.uniform(.7, 1.15)), r.uniform(2.6, 4), size=(2.3, 3.6), t=(.05, .58))
    for i, a in enumerate((turn, turn + 88)): sheet(s, upright(x, z, wide, 0, high * (1 - .2 * i), a), fn, 'climb', seed, i, both=True)


def line(p, pts, width: float, blur: float = 0) -> np.ndarray:
    return p.draw(lambda d, at: d.line([at(*q) for q in pts], fill=255, width=max(1, round(width * SS)), joint='curve'), blur)


def area(p, *polys) -> np.ndarray:
    return p.draw(lambda d, at: [d.polygon([at(*q) for q in pts], fill=255) for pts in polys])


def split(p, x: float, y: float, ways, long: float = 30, key=0) -> None:
    """Cracks in a sheet of plastic, straight and long from where it was hit, one side of each catching the light."""
    for i, a in enumerate(ways):
        m = p.crack(x, y, long * (1 - .18 * (i % 3)), a, key, i, width=.5, wander=.1, fork=.05)
        p.lift(-m * .2 + np.clip(p.shift(m, .6, .7) - m, 0, 1) * .1)


def gone(p, pts, more: bool = True) -> None:
    """A piece broken out of a plastic sheet: its broken edge pale, cracks on from its corners, nothing where it was."""
    hole = area(p, pts)
    cx, cy = np.mean([q[0] for q in pts]), np.mean([q[1] for q in pts])
    if more:
        cr = p.draw(lambda d, at: [d.line([at(x, y), at(cx + (x - cx) * k, cy + (y - cy) * k)], fill=255, width=2) for (x, y), k in zip(pts, (1.7, 1.2, 2.1, 1.35, 1.8, 1.25, 1.6, 1.3, 1.9))]) * (1 - hole)
        p.lift(-cr * .2 + np.clip(p.shift(cr, .5, .6) - cr, 0, 1) * .1)
    rim = np.clip(grow(hole, .8) - hole, 0, 1)
    p.lift(rim * .1)
    p.cut(hole)


def board(name: str, w: float, h: float, *key) -> Paint:
    """A sheet w by h sixteenths to be painted whole and then cut over several faces with {@link part}."""
    n = seed_of('board', name, *key)
    p = _own(name).paint().crop(n % 89, n % 83, round(w * K), round(h * K), 'board', name, *key)
    p.k = K
    return p


def part(full: Paint, x: float = 0, y: float = 0, then=None):
    """The painter of a face that shows a piece of a board, from x, y sixteenths on."""
    def on(p):
        a, b = round(y * K) * SS, round(x * K) * SS
        ys, xs = np.clip(np.arange(p.H) + a, 0, full.H - 1), np.clip(np.arange(p.W) + b, 0, full.W - 1)
        p.lab, p.alpha = full.lab[ys][:, xs].copy(), full.alpha[ys][:, xs].copy()
        if then: then(p)
    return on


class Sign(Thing):
    def __init__(self, name: str, **kw):
        super().__init__(name, **{'ground': False, **kw})

    def bake(self, mats=None):
        return super().bake(mats or _own)

    def plate(self, poly, lo: float, hi: float, mat: str, edge: str = 'zinc', front=None, back=None, behind: str | None = 'zinc', axis: str = 'z', detail: float = 2, solid: bool = True) -> None:
        """Something flat with a convex outline: {@code poly} in (x, y), its front to the north at {@code lo}; or with axis x
        in (z, y), its front to the west and its back to the east. {@code behind}: what the back is made of (None: no back)."""
        q = np.array(poly, float)
        (a0, b0), (a1, b1) = q.min(0), q.max(0)
        w, h = a1 - a0, b1 - b0
        at = (lambda a, b, c: np.array([a, b, c], float)) if axis == 'z' else (lambda a, b, c: np.array([c, b, a], float))
        m, t = self.stack[-1]
        mid = q.mean(0)
        planes, corners = [], [m @ at(a, b, c) + t for a, b in q for c in (lo, hi)]
        low_first = axis == 'x'                                         # which end of a is on the left, seen from the front
        for c, n, left, on, stuff in ((lo, -1, low_first, front, mat), (hi, 1, not low_first, back, behind)):
            nv = m @ at(0, 0, n)
            planes.append((nv, m @ at(a0, b0, c) + t))
            if stuff is None: continue
            p0, u = (at(a0, b1, c), at(w, 0, 0)) if left else (at(a1, b1, c), at(-w, 0, 0))
            uv = [((a - a0) / w if left else (a1 - a) / w, (b1 - b) / h) for a, b in q]
            self.patches.append(Patch(m @ p0 + t, m @ u, m @ at(0, -h, 0), nv, stuff, on, -1, poly=uv, detail=detail, name=f'plate {n}', cond=self.conds[-1]))
        for (a, b), (c, d) in zip(q, np.roll(q, -1, 0)):
            n = np.array([d - b, a - c])
            n = n if n @ ((np.array([a + c, b + d]) / 2) - mid) > 0 else -n
            n = n / np.linalg.norm(n)
            nv = m @ at(*n, 0)
            planes.append((nv, m @ at(a, b, lo) + t))
            if edge is None: continue
            tl, bl, br, tr = (m @ v + t for v in (at(a, b, lo), at(a, b, hi), at(c, d, hi), at(c, d, lo)))
            if np.cross(bl - tl, tr - tl) @ nv < 0: tl, bl, br, tr = tr, br, bl, tl
            self._quad([tl, bl, br, tr], nv, edge, None, 1, (0, 0), 0, True)
        if solid:
            i = self._hull(planes, corners)
            for pa in self.patches[-(len(q) + 2):]:
                if pa.name.startswith('plate'): pa.hull = i


def rounded(a0, b0, a1, b1, r: float, n: int = 3) -> list:
    """A rectangle with round corners, as an outline."""
    out = []
    for cx, cy, s in ((a1 - r, b1 - r, 0), (a0 + r, b1 - r, 90), (a0 + r, b0 + r, 180), (a1 - r, b0 + r, 270)):
        out += [(cx + r * math.cos(math.radians(s + 90 * i / n)), cy + r * math.sin(math.radians(s + 90 * i / n))) for i in range(n + 1)]
    return out


def ring(cx, cy, r, n: int = 14) -> list:
    return [(cx + r * math.cos(2 * math.pi * (i + .5) / n), cy + r * math.sin(2 * math.pi * (i + .5) / n)) for i in range(n)]


# --- Lamp boxes ---------------------------------------------------------------------------------------------------


def lamp(s: Sign, a, b, axis: str = 'x', r: float = .62, hold: float = 1) -> None:
    """A dead tube with its black ends, from a to b, and the holders it sits in."""
    def on(p):
        p.lay('#5b5f5b', (step(p.y, 5, 0) + step(p.h - p.y, 6, 0)) * .8)
        p.lift(-step(p.y, 1.4, 1) * .2 - step(p.h - p.y, 1.4, 1) * .2)
    k = 'xyz'.index(axis)
    s.cyl(axis, [v for i, v in enumerate(a) if i != k], r, a[k], b[k], 'plastic:#aeb2a6', sides=6, on=on, caps=(False, False), name='tube')
    for at in (a[k], b[k]):
        lo, hi = [v - hold for v in a], [v + hold for v in a]
        lo[k], hi[k] = at - .35, at + .35
        s.box(lo, hi, 'plastic:#8f9187')


def lampbox(s: Sign, x0, y0, x1, y1, z0, z1, on, stuff: str = 'acrylic:#c3bda4', frame_: str = 'zinc', rim: float = .8, deep: float = .3) -> None:
    """A lamp box on a wall: a tray with a frame, the plastic let into its front."""
    for lo, hi, skip in (((x0, y1 - rim, z0), (x1, y1, z1), ()), ((x0, y0, z0), (x1, y0 + rim, z1), ()), ((x0, y0 + rim, z0), (x0 + rim, y1 - rim, z1), ('up', 'down')), ((x1 - rim, y0 + rim, z0), (x1, y1 - rim, z1), ('up', 'down'))):
        s.box(lo, hi, frame_, skip=skip)
    s.box((x0 + rim, y0 + rim, z1 - .5), (x1 - rim, y1 - rim, z1 - .1), {'north': 'inside', 'south': frame_}, only=('north', 'south'), on={'north': lambda p: p.lift(-.05)})
    s.box((x0 + rim, y0 + rim, z0 + deep), (x1 - rim, y1 - rim, z0 + deep + .3), stuff, only=('north',), on={'north': on}, detail=2, hollow=True, name='front')


# --- Over the shops -----------------------------------------------------------------------------------------------


@makes('shop_sign_cleaning')
def shop_sign_cleaning(k):
    """A dry cleaner's lamp box: three sheets of milky plastic, sea green letters, a shirt; its low corner knocked out."""
    s = Sign('shop_sign_cleaning')
    teal = '#3f7f86'

    def face(p):
        w, h = p.w, p.h
        p.lay(tone(teal), p.box(5, 4, 45, h - 4, .4) * .95, .5)
        body = area(p, ((17, 12), (22, 10), (25, 14), (28, 10), (33, 12), (41, 20), (36.4, 25), (33.4, 22), (33.4, h - 9), (16.6, h - 9), (16.6, 22), (13.6, 25), (9, 20)))
        p.lay(tone('#cfcdbf'), body, .62)
        p.lift(-line(p, ((25, 15), (25, h - 10)), .7) * .16 - sum(p.disc(25, y, .9) for y in (19, 25, 31)) * .1)
        p.lay(tone(teal), line(p, ((21, 10.5), (25, 16), (29, 10.5)), 1) * .8, .3)
        p.lay(tone(teal), worn(p, letters(p, 'クリーニング', 113, 5.8, 25, soft=.5, fit=122), .05, 'a'), .46)
        p.lay(tone('#a2604d'), p.box(52, 32.8, 174, 34.1, .2) * .8, .5)
        p.lay(tone(teal), worn(p, letters(p, 'ワイシャツ・ふとん・きもの', 107, 35.8, 9.4, 'g', fit=110), .05, 'b') * .9, .4)
        bleach(p, .3, 'left'); dregs(p, 6)
        for x in (61.6, 122.6): seam(p, x, 0, x, h, .9, .2)
        weep(p, (30, 62, 98, 123, 171), 0, (10, 30), (2, 5), strength=.45); weep(p, (12, 146, 88), 0, (12, 30), (3, 7), '#5e5e50', .4)
        split(p, 168, 36, (205, 262, 300), 30, 1)
        gone(p, ((163, h + 2), (166, 41), (171, 38), (172, 33), (178, 31), (180, 20), (w + 2, 15), (w + 2, h + 2)))
    lampbox(s, .4, 1.2, 47.6, 14.4, 9.6, 15.7, face)
    s.box((0, 14.4, 8.9), (48, 15, 16), 'zinc', on={'up': lambda p: mossy(p, .16, 'right'), 'north': lambda p: weep(p, (9, 55), 0, (2, 3))})
    for y in (4.6, 9.8): lamp(s, (2.2, y, 13), (22.5, y, 13))
    for x in (8, 38): s.box((x, 0, 13.4), (x + 1.6, 1.2, 16), 'browned')
    s.tube([(4.4, 4.6, 12.8), (5, 2.6, 10.8), (5.6, .8, 9.7), (5, -1.4, 9.5)], .2, 'rubber', sides=3, ends=False)
    vine(s, (48.4, 15.2, 8.6), (39.4, 15.2, 8.6), 9.6, 'cleaning', (1, .62, .24, .2)); vine(s, (48.3, 15.2, 15.8), (48.3, 15.2, 8.5), 13, 'cleaning2', (.6, 1), roll=False)
    k.big('shop_sign_cleaning', (3, 1, 1), s, shape=[(0, 1, 9, 48, 15, 16)])


@makes('shop_sign_izakaya')
def shop_sign_izakaya(k):
    """A drinking house's board under a little roof of its own: planks painted cream once, written on with a big brush."""
    s = Sign('shop_sign_izakaya')
    red = 'plank:#6e4238'
    full = board('plank:#beb08d', 41, 9.4, 'izakaya')

    def paint_(p):
        w, h = p.w, p.h
        for y in (12.6, 25.2): seam(p, 0, y, w, y, 1, .2)
        m = brush(p, letters(p, '居酒屋', w / 2 + 1, 2, 33.4, 'm', fit=112, fat=.3), 'a', .7)
        p.lay(INK, worn(p, m, .05, 'a', 6) * .95, .3)
        for words, x in (('炭火', 11.5), ('焼鳥', w - 11.5)):
            p.lay(tone('#8b3f33'), worn(p, brush(p, letters(p, words, x, 4, 14.4, 'm', down=True, fat=.15, gap=.6), words, .3), .06, words, 5) * .95, .46)
        grey = p.patches(.24, 9, 'bare', edge=.05) * step(p.cloud(3, 'grain', octaves=2, stretch=.2), .2, .5)
        p.lay(Tone('#625a4b', '#857c69', '#a19985'), grey * .4, .6)
        weep(p, (9, 60, 130, 150), 0, (14, 34), (2, 5), '#5d5545', .5)
        bleach(p, .3); p.lift(-step(p.y, 6, 0) * .05)
    paint_(full)
    X0, X1 = 1.6, 46.4
    s.box((X0 + 1.9, 2.2, 13), (X1 - 1.9, 11.6, 14), 'plank:#8a7a5e', skip=('north',), on=None)
    s.box((X0 + 1.9, 2.2, 13), (X1 - 1.9, 11.6, 14), 'plank:#b7a884', only=('north',), on={'north': part(full)}, detail=2, hollow=True, name='board')
    for lo, hi in (((X0, 11.6, 11.8), (X1, 13, 15)), ((X0, .8, 11.8), (X1, 2.2, 15)), ((X0, 2.2, 11.8), (X0 + 1.9, 11.6, 15)), ((X1 - 1.9, 2.2, 11.8), (X1, 11.6, 15))):
        s.box(lo, hi, red, skip=('up', 'down') if lo[1] == 2.2 else ())
    for x in (6, 24, 42):
        s.box((x - .8, 12.4, 15), (x + .8, 14, 16), 'browned'); s.box((x - .8, 1, 15), (x + .8, 2, 16), 'browned')
        s.box((x - .6, 13, 9.4), (x + .6, 13.8, 15.4), red, turn=('x', 22.5, (x, 13.4, 15)))
    with s.turned(('x', -20, (24, 15.4, 15.8))):                         # its roof: tin over a board, a batten each few hands
        s.box((-.2, 14.7, 7.6), (48.2, 15.1, 16), 'plank:#5f5448', skip=('up',))
        s.box((-.4, 15.1, 7.3), (48.4, 15.4, 16), 'tin:#6f5a4d', skip=('down',), on={'up': lambda p: (flake(p, 5, .5, 'roof'), mossy(p, .22, 'left'), weep(p, (20, 70), 0, (6, 14)))})
        for x in range(0, 49, 8): s.box((x - .35, 15.4, 7.4), (x + .35, 16, 15.9), 'tin:#6f5a4d', skip=('down', 'south'))
    vine(s, (48.6, 13.3, 7.2), (43.6, 13.3, 7.2), 7.4, 'izakaya', (1, .3)); vine(s, (48.7, 14.9, 15), (48.7, 13.4, 7.4), 11, 'izakaya2', (.5, 1), roll=False)
    k.big('shop_sign_izakaya', (3, 1, 1), s, shape=[(1, 1, 8, 47, 15, 16)])


@makes('shop_sign_books')
def shop_sign_books(k):
    """A bookshop's tin board on an angle iron frame, mincho letters; its loose end has bent out from the wall."""
    s = Sign('shop_sign_books')
    full = board('tin:#4d6557', 47, 13, 'books')

    def paint_(p):
        w, h, cream = p.w, p.h, tone('#c9bf9f')
        edge = np.clip(p.box(3, 3, w - 3, h - 3, .3) - p.box(4.6, 4.6, w - 4.6, h - 4.6, .3), 0, 1)
        p.lay(cream, worn(p, edge, .2, 'edge'), .5)
        p.lay(cream, worn(p, letters(p, '本屋', 62, 5.4, 41, 'm', gap=5, fat=.2), .07, 'a', 7), .62)
        # an open book over the small print
        x, y = 145, 15
        leaf_ = area(p, ((x, y), (x - 11, y - 4), (x - 21, y - 1), (x - 21, y + 13), (x - 11, y + 10), (x, y + 14)), ((x, y), (x + 11, y - 4), (x + 21, y - 1), (x + 21, y + 13), (x + 11, y + 10), (x, y + 14)))
        p.lay(cream, worn(p, leaf_, .05, 'book'), .66)
        ink = line(p, ((x, y), (x, y + 14)), 1.3) + sum(line(p, ((x + d * 4, y + q - 1.4), (x + d * 11, y + q - 4), (x + d * 18, y + q - 2)), .9) for d in (-1, 1) for q in (3.6, 6.8, 10))
        p.lay(tone('#4d6557'), np.clip(ink, 0, 1) * .8, .35)
        p.lay(cream, worn(p, letters(p, '新刊・文庫・雑誌', x - 2, 32.6, 10.8, 'g', fit=74), .03, 'b'), .62)
        bolts_ = [(7.4, 7.4), (w - 40, 7), (7.4, h - 7.4), (w - 40, h - 7), (94, 7), (94, h - 7)]
        bleach(p, .34, 'left')
        flake(p, 12, .36, 'edge', [(x_, y_, 7) for x_, y_ in bolts_ if x_ < 100], sides=(1, .8, .5, .7))
        for x_, y_ in bolts_: bolt(p, x_, y_, 1.5, '#77736a')
        weep(p, [b[0] for b in bolts_[::2]] + [40, 80], 6, (12, 34), (2, 5), strength=.6)
        seam(p, 94, 0, 94, h, .9, .16)
    paint_(full)
    y0, y1, cut = 1.4, 14.4, 9.5                                       # it bends from here to its end
    x1 = 47.5
    s.box((cut, y0, 12.6), (x1, y1, 13), 'browned', only=('up', 'down', 'east', 'west', 'south'))
    s.box((cut, y0, 12.6), (x1, y1, 13), 'tin:#4d6557', only=('north',), on={'north': part(full)}, detail=2, hollow=True, name='sheet')
    bend, u = [(cut, 12.6), (6.6, 11.9), (3.9, 10.2), (1.8, 7.7)], x1 - cut
    for i, ((xa, za), (xb, zb)) in enumerate(zip(bend, bend[1:])):
        dy = (0, .35, .9, 1.6)
        q = [(xa, y1 - dy[i], za), (xa, y0 + dy[i] * .3, za), (xb, y0 + dy[i + 1] * .3, zb), (xb, y1 - dy[i + 1], zb)]
        s.quad(q, 'tin:#4d6557', on=part(full, u), detail=2, name='bent'); s.quad(q[::-1], 'browned', name='bent back')
        u += math.hypot(xb - xa, zb - za)
    for y in (2.6, 12.2): s.box((1, y, 13), (47, y + 1, 14), 'browned', skip=())
    for x in (2, 23.4, 45): s.box((x, 1.8, 14), (x + 1, 14, 15), 'browned'); s.box((x, 3, 15), (x + 1, 4.4, 16), 'browned'); s.box((x, 11.4, 15), (x + 1, 12.8, 16), 'browned')
    k.big('shop_sign_books', (3, 1, 1), s, shape=[(0, 1, 12, 48, 15, 16)])


@makes('shop_sign_pharmacy')
def shop_sign_pharmacy(k):
    """A chemist's: three round lamp boxes on a rail, a letter each; a wedge is out of the last one, its ring tube behind."""
    s = Sign('shop_sign_pharmacy')
    green = '#4c7a5c'
    R, y = 7.1, 8.4

    def face(ch, light, seed):
        def on(p):
            c = p.w / 2
            a, b = ('#c5bfa6', green) if light else (green, '#cdc8b4')
            p.lay(tone(a), 1, .52 + (p.cloud(22, 'mottle', octaves=2) - .5) * .3)
            p.lay(tone(b), np.clip(p.disc(c, c, c - 3.6, .4) - p.disc(c, c, c - 6, .4), 0, 1) * .9, .5)
            p.lay(tone(b), worn(p, letters(p, ch, c, c - 18.6, 36, soft=1.2, fat=.25), .05, seed), .52)
            bleach(p, .32, 'top'); dregs(p, 11, .55)
            weep(p, (c - 9, c + 6), 3, (10, 26), (2, 5), '#5e5e50', .5)
            if seed == 1: split(p, c + 13, c + 9, (150, 225, 350, 60), 30, 1)
            if seed == 2: gone(p, ((c + 9, c + 12), (c + 17, c + 6), (c + 34, c - 5), (c + 34, c + 34), (c - 3, c + 34), (c + 2, c + 21)))
        return on
    for i, (ch, light) in enumerate((('く', True), ('す', False), ('り', True))):
        x = 40.2 - i * 15.9
        with s.turned(('z', 0 if i < 2 else 7, (x, 15, 12)), move=(0, 0 if i < 2 else -.5, 0)):
            s.cyl('z', (x, y), R, 9.4, 15, 'zinc', sides=14, caps=(False, i < 2), hollow=True, name=f'drum {i}')
            if i < 2: s.box((x - 5, y - 5, 10), (x + 5, y + 5, 14.9), 'iron', only=())
            s.plate(ring(x, y, R - .04, 14), 9.5, 9.9, 'acrylic:#c5bfa6', None, front=face(ch, light, i), behind=None, solid=False)
            if i == 2:
                s.plate(ring(x, y, R - .1), 14.4, 14.9, 'inside', None, behind='zinc', solid=False, detail=1)
                n = 10
                for j in range(n):                                      # its wall from inside, where one can see in
                    a, b = (math.radians(180 + 140 * q / n) for q in (j, j + 1))
                    s.quad([(x + (R - .2) * math.cos(a), y + (R - .2) * math.sin(a), 14.6), (x + (R - .2) * math.cos(a), y + (R - .2) * math.sin(a), 9.6), (x + (R - .2) * math.cos(b), y + (R - .2) * math.sin(b), 9.6), (x + (R - .2) * math.cos(b), y + (R - .2) * math.sin(b), 14.6)][::-1], 'inside')
                at = [(x + 4.4 * math.cos(q), y + 4.4 * math.sin(q), 12.4) for q in np.radians(np.arange(150, 420, 30))]
                s.tube(at, .55, 'plastic:#aeb2a6', sides=4)
                s.box((x - 4.4, y - .5, 13.2), (x + 4.4, y + .5, 14.4), 'zinc')
    s.box((.6, .4, 14.2), (47.4, 1.8, 15.6), 'zinc', on={'north': lambda p: weep(p, (14, 47, 80), 0, (3, 4))})
    s.box((.6, 14.2, 14.2), (47.4, 15.4, 15.6), 'zinc', on={'up': lambda p: mossy(p, .12, 'left')})
    for x in (.6, 16.4, 32.3, 46.4): s.box((x, 1.8, 14.6), (x + 1, 14.2, 15.6), 'zinc', skip=('up', 'down')); s.box((x - .3, 6.8, 15.6), (x + 1.3, 9.2, 16), 'browned')
    s.tube([(10.6, 3, 14.6), (9.4, .4, 13.2), (7.4, -.9, 13.4), (6.6, .9, 14.9)], .2, 'rubber', sides=3, ends=False)
    k.big('shop_sign_pharmacy', (3, 1, 1), s, shape=[(1, 1, 9, 47, 16, 16)])


def _rag(key):
    """A torn strip of coated cloth, its foot in tatters, a fold down it."""
    def on(p):
        w, h, r = p.w, p.h, p.rng('rag', key)
        p.lift(step(np.abs(p.x - w * .4 - p.y * .1), 2.4, .4) * .08 - step(np.abs(p.x - w * .58 - p.y * .1), 3, .6) * .09)
        bleach(p, .3)
        p.cut(area(p, [(-2, h + 2), (-2, h * .7)] + [(w * i / 6, h * (.99 - .3 * r.random() * (i % 2))) for i in range(7)] + [(w + 2, h * .8), (w + 2, h + 2)]))
        p.cut(area(p, ((w + 1, -1), (w - 3, h * .3), (w + 1, h * .5)), ((-1, h * .2), (2.6, h * .4), (-1, h * .6))))
    return on


@makes('shop_sign_ramen')
def shop_sign_ramen(k):
    """A noodle shop's: red coated cloth over a frame of pipe, torn at one end so that the pipes show."""
    s = Sign('shop_sign_ramen')
    line_ = [(15.8, 15.5), (11.6, 14.9), (8.4, 12.9), (6.2, 2.6), (6.3, .7)]      # z, y from the wall forward and down
    lengths = [math.dist(a, b) for a, b in zip(line_, line_[1:])]
    full = board('awn:#8c4b40', 47, sum(lengths) + .2, 'ramen')
    top = lengths[0] + lengths[1]

    def paint_(p):
        w, y0, cream = p.w, top * K, tone('#cdc3a4')
        x, y = 25, y0 + 25
        bowl = p.disc(x, y - 1, 17, .4) * (p.y > y) * (p.y < y + 14.6)
        noodles = sum(line(p, ((x - 12 + i * 5, y + 1), (x - 10 + i * 5, y - 3), (x - 7 + i * 5, y - 3), (x - 5 + i * 5, y + 1)), 1.6) for i in range(4))
        steam = sum(line(p, [(x + q + 2.2 * math.sin(t * 1.25), y - 6 - t * 2.4) for t in np.arange(0, 6.2, .5)], 1.8) for q in (-8, 1, 10))
        sticks = area(p, ((x + 4, y + 1), (x + 20, y - 18), (x + 21.6, y - 17), (x + 7, y + 1)))
        pic = np.clip(bowl + noodles + steam + sticks + p.box(x - 7, y + 14, x + 7, y + 17, .3), 0, 1)
        m = letters(p, 'ラーメン', 107, y0 + 2, 34, fat=.5, fit=112, lean=.08)
        p.lay('#4e2621', np.clip(p.shift(m, 1.8, 1.8) + p.shift(pic, 1.2, 1.2) * .6, 0, 1) * .75)
        p.lay(cream, worn(p, m, .02, 'a'), .64); p.lay(cream, worn(p, pic, .03, 'pic'), .6)
        p.lay(tone('#8c4b40'), line(p, ((x - 13, y + 4), (x + 13, y + 4)), 1.4) * .9, .45)
        # the key pattern along its hem
        ys, u = y0 + lengths[2] * K - 1.6, p.x % 10
        v = p.y - ys
        band_ = p.box(-9, ys - 1.8, w + 9, ys - .8, .2) + p.box(-9, ys + 7.6, w + 9, ys + 8.8, .2)
        key = np.maximum.reduce([(u < 8) * (v > .6) * (v < 1.8), (u > 6.8) * (u < 8) * (v > .6) * (v < 6.6), (u > 1.2) * (u < 8) * (v > 5.4) * (v < 6.6), (u > 1.2) * (u < 2.4) * (v > 3) * (v < 6.6), (u > 1.2) * (u < 5) * (v > 3) * (v < 4.2)]).astype(float)
        p.lay(tone('#b98f4b'), worn(p, np.clip(band_ + key, 0, 1), .15, 'hem') * .9, .55)
        bleach(p, .42)
        for x_ in (2, w * .335, w * .667, w - 2): p.lift(p.box(x_ - 1.4, 0, x_ + 1.4, p.h, 1.6) * .055 - p.box(x_ + 1.4, 0, x_ + 4, p.h, 2) * .05)
        weep(p, (40, 84, 128, 160), y0 - 4, (22, 50), (3, 8), '#4e4438', .4)
        p.lay(GRIME, step(p.y, y0, y0 * .3) * (.3 + .5 * p.cloud(14, 'dirt', octaves=3)), .7)
        p.lay(CUSHION, step(p.y, y0 * .8, 0) * step(p.cloud(12, 'moss', octaves=4), .52, .62) * .8, .4)
        hole = area(p, ((w - 9.4, y0 + 6), (w - 7, y0 + 13), (w - 8.4, y0 + 19), (w - 5.4, y0 + 27), (w - 6.4, y0 + 36), (w - 4, p.h + 3), (w - 29, p.h + 3), (w - 26, y0 + 40), (w - 20, y0 + 29), (w - 16, y0 + 19)))
        p.lift(np.clip(grow(hole, .8) - hole, 0, 1) * .13); p.cut(hole)
    paint_(full)
    v = 0
    for i, ((za, ya), (zb, yb)) in enumerate(zip(line_, line_[1:])):
        s.quad([(47.5, ya, za), (47.5, yb, zb), (.5, yb, zb), (.5, ya, za)], 'awn:#8c4b40', on=part(full, 0, v), detail=2, name=f'cloth {i}', both=True)
        v += lengths[i]
    for x, far in ((.5, False), (47.5, True)):                          # its cheeks
        for a, b in (((15.8, 15.5), (15.8, .7)),):
            for q in ([(15.8, 15.5), (11.6, 14.9), (11.6, .7), (15.8, .7)], [(11.6, 14.9), (8.4, 12.9), (8.4, .7), (11.6, .7)], [(8.4, 12.9), (6.2, 2.6), (6.3, .7), (8.4, .7)]):
                pts = [(x, y_, z_) for z_, y_ in q]
                s.quad(pts if not far else [pts[0], pts[3], pts[2], pts[1]], 'awn:#7b433b', both=True, on=lambda p: weep(p, (5,), 0, (8, 30), (2, 5), '#4e4438', .4), name='cheek')
    for x in (1.2, 10.4, 31.5, 46.8): s.tube([(x, 15, 15.7), (x, 14.4, 11.7), (x, 12.5, 8.8), (x, 2.4, 6.7), (x, 1, 6.8)], .34, 'browned')
    s.tube([(.9, 1, 6.8), (47.1, 1, 6.8)], .34, 'browned')
    for x in (1.2, 10.4): s.tube([(x, 1, 7.3), (x, 1, 16)], .34, 'browned')
    s.quad([(3.2, 10.6, 7.7), (7.8, .9, 6.1), (11, -.8, 5), (8.6, 4.8, 5.8)], 'awn:#76423a', both=True, detail=2, on=_rag('ramen'))      # what was torn is folded back over it
    k.big('shop_sign_ramen', (3, 1, 1), s, shape=[(1, 1, 7, 47, 15, 16)])


@makes('shop_sign_liquor')
def shop_sign_liquor(k):
    """A liquor store's: three dark planks strapped together, the lid of a sake cask in front with its one letter."""
    s = Sign('shop_sign_liquor')
    wood = 'plank:#544538'
    boards = board(wood, 47, 12, 'liquor')

    def paint_(p):
        gold = tone('#b8a06a')
        p.lay(gold, worn(p, letters(p, '地酒・ビール', 125.5, 3.4, 22, 'm', fit=80, fat=.25), .1, 'a', 6), .6)
        p.lay(gold, worn(p, letters(p, '米・味噌・醤油', 118, 32, 12.4, 'm', fit=68, fat=.1), .12, 'b', 5), .5)
        weep(p, (80, 140), 0, (14, 40), (2, 6), '#33302a', .5); bleach(p, .22)
    paint_(boards)
    for i, (x0, y0, y1) in enumerate(((.5, 9.7, 13.6), (.9, 5.8, 9.7), (7.2, 1.9, 5.8))):       # the lowest has lost its end
        s.box((x0 + 2.3, y0, 13), (47.3, y1, 14), wood, skip=('north',))
        s.box((x0, y0, 13), (47.3, y1, 14), wood, only=('north',), hollow=True, detail=2, on={'north': part(boards, 0, 13.6 - y1, (lambda p: p.cut(area(p, ((p.w - 9, -1), (p.w - 5, 5), (p.w - 11, 8), (p.w - 4, 12), (p.w - 7, p.h + 1), (p.w + 2, p.h + 1), (p.w + 2, -1)))) if i == 2 else None))}, name=f'plank {i}')
    for x in (3.2, 27.6): s.box((x, 1.2, 12.7), (x + 1.4, 14.2, 13), 'browned', on={'north': lambda p: [bolt(p, 1.4, y, .8) for y in (3, 11, 18, 23)]}, skip=('south',)); s.box((x, 4.6, 14), (x + 1.4, 6, 16), 'browned'); s.box((x, 11, 14), (x + 1.4, 12.4, 16), 'browned')
    s.box((43.6, 4.6, 14), (45, 6, 16), 'browned'); s.box((43.6, 11, 14), (45, 12.4, 16), 'browned')

    def lid(p):
        c = p.w / 2
        for x in (11, 22, 33, 44): seam(p, x, 0, x, p.h, .8, .13)
        p.lay(tone('#8a4035'), worn(p, np.clip(p.disc(c, c, c - 4.4, .4) - p.disc(c, c, c - 7, .4), 0, 1), .1, 'ring'), .45)
        p.lay(INK, worn(p, brush(p, letters(p, '酒', c, c - 19, 38, 'm'), 'sake', .35), .03, 'sake', 6) * .95, .28)
        weep(p, (c - 12, c + 14), 2, (14, 36), (2, 5), '#5d5545', .45); bleach(p, .2)
    s.plate(ring(38.6, 8, 7.8, 16), 11.4, 12.6, 'plank:#b3a27c', 'plank:#7d6b4f', front=lid, behind='plank:#7d6b4f')
    s.box((34.8, 6.8, 12.6), (42.4, 9.2, 13), 'browned', only=('up', 'down', 'east', 'west'))
    k.big('shop_sign_liquor', (3, 1, 1), s, shape=[(0, 1, 11, 48, 16, 16)])


@makes('shop_sign_electric')
def shop_sign_electric(k):
    """An electrical shop's: letters of folded tin stand off the wall on two rails; the second hangs askew."""
    s = Sign('shop_sign_electric')
    for y in (3.4, 11.8): s.box((.6, y, 13.6), (47.4, y + 1.2, 14.8), 'zinc', on={'north': lambda p: weep(p, (16, 52), 0, (2, 3)), 'up': lambda p: mossy(p, .1, 'left')})
    for x in (1.6, 17, 31.4, 45.2): s.box((x, 2.8, 14.8), (x + 1.2, 5.2, 16), 'browned'); s.box((x, 11.2, 14.8), (x + 1.2, 13.6, 16), 'browned')

    def flash(p):
        w, h, gold = p.w, p.h, tone('#c0a04e')
        p.lay(gold, worn(p, area(p, ((33, 4), (15, 24), (24, 24), (18, 38), (39, 18), (29, 18), (38, 4))), .06, 'flash'), .6)
        p.lay(tone('#c6c2b0'), worn(p, letters(p, 'ヒカリ', w / 2, h - 16.4, 13, 'k', fit=40), .08, 'b'), .6)
        bleach(p, .34, 'left'); flake(p, 9, .36, 'plate', [(5, 5, 7), (w - 5, 5, 7), (5, h - 5, 7), (w - 5, h - 5, 9)])
        for x in (5, w - 5):
            for y in (5, h - 5): bolt(p, x, y, 1.4, '#77736a')
        weep(p, (5, w - 5), 6, (10, 30), (2, 4), strength=.6)
    s.box((33.4, 1, 12.6), (46.8, 15, 13.6), {'north': 'tin:#46627a', 'all': 'zinc'}, on={'north': flash}, detail=2)

    def cast(ch, colour):
        def m(p): return letters(p, ch, p.w / 2, 0, p.h, 'k', fat=.3)
        def front(p):
            mask = m(p)
            weep(p, (12, 30, 47), 4, (12, 34), (2, 5), strength=.4); bleach(p, .34)
            f = flake(p, 5, .22, ch)
            p.lift(-np.clip(mask - p.shift(mask, -1, -1), 0, 1) * .12 + np.clip(mask - p.shift(mask, 1, 1), 0, 1) * .12)
            p.cut(1 - mask)
        def side(p): p.lift(-.03); p.cut(1 - m(p))
        return front, side
    for i, ch in enumerate('電器'):
        x1, S, front, side = 31.8 - i * 15.4, 14.6, *cast(ch, 'red')
        with s.turned(('z', 0 if i == 0 else -9, (x1 - 1, 12.4, 12)), move=(0, .7 if i == 0 else .1, 0)):
            for j, z in enumerate((10.8, 11.3, 11.8, 12.3, 12.8, 13.3)):
                s.quad([(x1, S, z), (x1, 0, z), (x1 - S, 0, z), (x1 - S, S, z)], 'tin:#9a5747' if j == 0 else 'tin:#6f4339', on=front if j == 0 else side, detail=2, both=j == 5, name=f'{ch} {j}')
    s.tube([(9.6, 3.6, 13.8), (8.8, 1.2, 12.6), (6.6, .2, 12.4), (3.4, 1.6, 13.4), (2.6, 3.6, 14)], .2, 'rubber', sides=3, ends=False)
    k.big('shop_sign_electric', (3, 1, 1), s, shape=[(1, 1, 11, 47, 15, 16)])


@makes('shop_sign_cafe')
def shop_sign_cafe(k):
    """A coffee house's carved board, hung by chains from an iron bar; one hook has let it down."""
    s = Sign('shop_sign_cafe')
    dark = 'plank:#4f3b2e'

    def face(p):
        w, h, cream = p.w, p.h, tone('#c8b58a')
        n = 6                                                           # a routed line with cut-in corners
        pts = [(4 + n, 4), (w - 4 - n, 4), (w - 4 - n, 4 + n), (w - 4, 4 + n), (w - 4, h - 4 - n), (w - 4 - n, h - 4 - n), (w - 4 - n, h - 4), (4 + n, h - 4), (4 + n, h - 4 - n), (4, h - 4 - n), (4, 4 + n), (4 + n, 4 + n), (4 + n, 4)]
        p.lay(cream, worn(p, line(p, pts, 1.2), .12, 'line'), .45)
        m = letters(p, '喫茶', 97, 3.4, 29, 'm', gap=7, fat=.25)
        p.lift(-np.clip(p.shift(m, -.8, -.8) - m, 0, 1) * .14); p.lay(cream, worn(p, m, .06, 'a', 6), .66)
        x, y = 34, 12.6
        cup = p.box(x - 11, y, x + 9, y + 2, .3) + area(p, ((x - 10, y), (x + 8, y), (x + 5, y + 11), (x + 2, y + 13), (x - 4, y + 13), (x - 7, y + 11))) + p.box(x - 13, y + 14, x + 11, y + 16.4, 1)
        cup += np.clip(p.disc(x + 9, y + 5, 4.6) - p.disc(x + 9, y + 5, 2.6), 0, 1) * (p.x > x + 7)
        steam = sum(line(p, [(x + q + 1.4 * math.sin(t * 1.3), y - 1.6 - t * 1.6) for t in np.arange(0, 4.6, .5)], 1.2) for q in (-6, -1, 4))
        p.lay(cream, worn(p, np.clip(cup + steam, 0, 1), .06, 'cup'), .6)
        p.lay(cream, worn(p, letters(p, '軽食', 142, 5.6, 12, 'm', down=True, gap=.6), .1, 'b', 5), .5)
        weep(p, (22, 84, 128), 0, (12, 30), (2, 6), '#33291f', .5); bleach(p, .2)
        p.lay(CUSHION, step(p.y, p.h - 6, p.h) * step(p.cloud(13, 'moss', octaves=4), .55, .66) * .7, .35)
    s.box((1.6, 14.4, 11.2), (46.4, 15.4, 12.4), 'browned')
    for x in (4, 43):
        s.box((x - .5, 14.5, 12.4), (x + .5, 15.3, 15.4), 'browned'); s.box((x - 1.2, 10.6, 15.4), (x + 1.2, 16, 16), 'browned', on={'north': lambda p: bolts(p, 1.4, r=.6)})
        s.tube([(x, 11.4, 15.6), (x, 11.8, 13.6), (x, 13.4, 12.2), (x, 14.6, 11.9)], .35, 'browned')
    tilt, about = 4.6, (40, 12.6, 11.8)
    with s.turned(('z', tilt, about)):
        s.box((3.6, 3.4, 11.1), (44.4, 12.4, 12.3), dark, on={'north': face, 'south': lambda p: weep(p, (30, 90), 0, (10, 26), (2, 5), '#33291f', .5)}, detail=2)
        s.box((15, 12.4, 11.3), (33, 13.2, 12.1), dark, skip=('down',)); s.box((19, 2.6, 11.3), (29, 3.4, 12.1), dark, skip=('up',))
        for x in (8, 40): s.box((x - .5, 11.6, 10.9), (x + .5, 13.2, 12.5), 'browned')
    c, sn = math.cos(math.radians(tilt)), math.sin(math.radians(tilt))
    for x in (8, 40):
        dx, dy = x - about[0], 13 - about[1]
        end = (about[0] + dx * c - dy * sn, about[1] + dx * sn + dy * c)
        n = max(2, round((14.6 - end[1]) / .95))
        for j in range(n):                                              # links, each turned to the last
            t0, t1 = j / n, (j + 1.15) / n
            a, b = [(x + (end[0] - x) * t, 14.7 + (end[1] - 14.7) * t) for t in (t0, t1)]
            wide = (.42, .1) if j % 2 else (.1, .42)
            s.box((min(a[0], b[0]) - wide[0], min(a[1], b[1]), 11.8 - wide[1]), (max(a[0], b[0]) + wide[0], max(a[1], b[1]), 11.8 + wide[1]), 'rust', skip=('up', 'down'))
    k.big('shop_sign_cafe', (3, 1, 1), s, shape=[(2, 1, 11, 46, 16, 16)])


@makes('shop_sign_conbini')
def shop_sign_conbini(k):
    """The corner shop's long lamp box, the stripes of its eaves on it; the last sheet is gone and three tubes show, one down."""
    s = Sign('shop_sign_conbini')
    split_at = 9.6                                                      # from here on the plastic is gone

    def face(p):
        w, h, green = p.w, p.h, tone('#557463')
        for y0, y1, c, t in ((0, 5.6, '#a4714f', .55), (8, 13.6, '#65796c', .5), (h - 5.6, h, '#a4714f', .5)): p.lay(tone(c), p.box(-9, y0, w + 9, y1, .3) * .95, t)
        p.lay(green, worn(p, letters(p, 'ミドリマート', 86, 16.4, 26, soft=.6, fit=100), .05, 'a'), .4)
        x, y = 18, 30.4                                                 # two leaves in a disc
        p.lay(green, p.disc(x, y, 12.4, .4) * .97, .45)
        leaf_ = lambda a, n, wide: [(x + math.cos(a) * n * v + math.cos(a + 1.571) * wide * q * math.sin(math.pi * v ** .8), y + 6 + math.sin(a) * n * v + math.sin(a + 1.571) * wide * q * math.sin(math.pi * v ** .8)) for q in (1, -1) for v in (np.linspace(0, 1, 8) if q > 0 else np.linspace(1, 0, 8))]
        two = np.clip(area(p, leaf_(-2.15, 15, 3.9), leaf_(-.75, 12, 3.4)) + line(p, ((x, y + 9.6), (x + .2, y + 5.4)), 1.6), 0, 1)
        p.lay(tone('#ccc8b2'), two, .62)
        bleach(p, .36, 'right'); dregs(p, 7, .55)
        seam(p, w * .42, 0, w * .42, h, 1, .22)
        weep(p, (22, 64, 65, 120, 140), 0, (14, 40), (2, 5), strength=.42); weep(p, (40, 90, 110), 0, (16, 46), (4, 9), '#5e5e50', .4)
        split(p, w - 1, 40, (190, 215, 160), 34, 2)
        gone(p, ((w - 6, h + 2), (w - 4, 45), (w - 8, 38), (w - 3, 27), (w - 5, 14), (w + 2, 6), (w + 2, h + 2)), False)
    x0, x1, y0, y1, z0, z1, r = 0, 48, .8, 15.2, 8, 15.8, .9
    for lo, hi, skip in (((x0, y1 - r, z0), (x1, y1, z1), ()), ((x0, y0, z0), (x1, y0 + r, z1), ()), ((x0, y0 + r, z0), (x0 + r, y1 - r, z1), ('up', 'down')), ((x1 - r, y0 + r, z0), (x1, y1 - r, z1), ('up', 'down'))):
        s.box(lo, hi, 'zinc', skip=skip, on={'north': lambda p: weep(p, (10, 44, 83), 0, (2, 4)), 'up': lambda p: mossy(p, .12, 'left')})
    s.box((r, y0 + r, 15.2), (x1 - r, y1 - r, 15.7), {'north': 'inside', 'south': 'zinc'}, only=('north', 'south'))
    s.box((split_at, y0 + r, 8.3), (x1 - r, y1 - r, 8.6), 'acrylic:#c3bda4', only=('north',), on={'north': face}, detail=2, hollow=True, name='front')
    s.box((split_at + .4, y0 + r, 8.6), (split_at + 1.4, y1 - r, 9.6), 'zinc', only=('north', 'west', 'east'))
    for y in (11.6, 8): lamp(s, (1.5, y, 12.8), (15, y, 12.8), r=.7)
    s.box((1.2, 3.5, 11.8), (1.9, 5.5, 13.8), 'plastic:#8f9187')
    with s.turned(('z', 24, (15, 4.5, 12.6)), ('y', 9, (15, 4.5, 12.6))): lamp(s, (2.6, 4.5, 11.6), (15, 4.5, 11.6), r=.7)
    s.box((3.4, 9, 14.2), (8, 10.6, 15.2), 'enamel:#7f8178')
    for q in ([(4, 9.2, 14.2), (4.4, 6.4, 13), (3, 4.6, 11), (3.6, 1.4, 8.4), (3.2, -1.6, 7.8)], [(7, 9.2, 14.2), (6.4, 6, 12.6), (7.6, 3.6, 11.4), (6.6, 2, 9.4)]): s.tube(q, .2, 'rubber', sides=3, ends=False)
    k.big('shop_sign_conbini', (3, 1, 1), s, shape=[(0, 1, 8, 48, 15, 16)])


@makes('shop_sign_gas')
def shop_sign_gas(k):
    """The oil company's: a pan of enamelled tin with the sun coming up over its edge."""
    s = Sign('shop_sign_gas')
    white, red = 'tin:#bdb8a6', tone('#94453a')
    full = board(white, 47, 15.4, 'gas')
    top, foot = 11, .9

    def paint_(p):
        w, h, cx = p.w, p.h, p.w / 2
        y_ = lambda y: (15.9 - y) * K                                   # heights of the drawing to rows
        p.lay(red, p.disc(cx, y_(8), 25.4, .4) * (p.y < y_(8) + .6), .5)
        for y in (3.4, 9.4, 15.4): p.lay(red, p.box(cx - 25 + y * .5, y_(8) + y, cx + 25 - y * .5, y_(8) + y + 3.4 - y * .08, .3), .5)
        p.lay(red, p.box(0, y_(foot) - 5.6, w, y_(foot) - 1.6, .3) * .96, .48)
        p.lay(red, worn(p, letters(p, '日ノ出', 32, y_(top) + 5.4, 21.6, fit=54, fat=.2), .05, 'a'), .45)
        p.lay(red, worn(p, letters(p, '石油', w - 33, y_(top) + 5.4, 21.6, fit=48, fat=.2), .05, 'b'), .45)
        at = [(5, y_(top) + 4.4), (w - 5, y_(top) + 4.4), (5, y_(foot) - 9), (w - 5, y_(foot) - 9), (cx - 33, y_(top) + 4), (cx + 33, y_(top) + 4)]
        bleach(p, .3, 'all')
        top_ = np.where(np.hypot(p.x - cx, p.y - y_(8)) < 30, 99, p.y - y_(top))
        near = step(top_, 9, 0) * .42
        f = p.cloud(12, 'eaten', octaves=5, rough=.6) * .62 + near + step(np.abs(p.x - cx) - (w / 2 - 12), 0, 12) * .34 + step(p.y, y_(foot) - 12, y_(foot)) * .4
        for x, y in at: f = np.maximum(f, step(np.hypot(p.x - x, p.y - y), 9, 1) * .62 + p.cloud(5, 'round', octaves=3) * .4)
        m = step(f, .86, .89)
        p.lay(Tone('#7b5a44', '#97755c', '#ae9078'), step(f, .68, .86) * .42, .5)
        p.lay(RUST, m * .95, np.clip(.3 + (p.cloud(3.4, 'tone', octaves=3) - .5) * .6, .02, .95))
        p.lift(-np.clip(m - p.shift(m, .9, .9), 0, 1) * .13 + np.clip(p.shift(m, -.8, -.8) - m, 0, 1) * .1)
        for x, y in at: bolt(p, x, y, 1.5, '#77736a'); weep(p, (x,), y, (12, 30), (2, 5), strength=.6)
        weep(p, (cx - 16, cx + 9, cx + 20), y_(15), (20, 50), (2, 6), strength=.4)
    paint_(full)
    s.box((.5, foot, 12), (47.5, top, 13.4), {'north': None, 'south': 'zinc', 'all': white}, only=('south', 'up', 'down', 'west', 'east'))
    s.box((.5, foot, 12), (47.5, top, 13.4), white, only=('north',), on={'north': part(full, 0, 15.9 - top)}, detail=2, hollow=True, name='pan')
    for lo, hi in (((.5, top - .6, 11.4), (15.4, top, 12)), ((32.6, top - .6, 11.4), (47.5, top, 12)), ((.5, foot, 11.4), (47.5, foot + .6, 12)), ((.5, foot + .6, 11.4), (1.1, top - .6, 12)), ((46.9, foot + .6, 11.4), (47.5, top - .6, 12))):
        s.box(lo, hi, 'browned' if hi[0] - lo[0] < 20 else white, skip=('south',))
    sun = [(24 + 7.6 * math.cos(math.radians(a)), 8 + 7.6 * math.sin(math.radians(a))) for a in np.linspace(0, 180, 13)]
    sun = [(31.6, foot + .7)] + sun + [(16.4, foot + .7)]
    a1 = max(q[0] for q in sun)
    s.plate(sun, 11.1, 11.9, white, 'tin:#94453a', front=part(full, 47.5 - a1, 15.9 - max(q[1] for q in sun)), behind='zinc')
    for y in (2.4, 8.4): s.box((1.4, y, 13.4), (46.6, y + 1.1, 14.5), 'browned')
    for x in (4, 23.4, 43): s.box((x, 1.6, 14.5), (x + 1.2, 10.4, 15.3), 'browned'); s.box((x - .3, 5, 15.3), (x + 1.5, 7, 16), 'browned')
    s.tube([(24, 14, 12), (24, 13.4, 14), (24, 9.6, 15.2)], .35, 'browned')
    k.big('shop_sign_gas', (3, 1, 1), s, shape=[(0, 1, 11, 48, 11, 16), (17, 11, 11, 31, 15, 13)])


def curved(s: Sign, full: Paint, pts, x0: float, x1: float, mat: str, u: float = 0, then=None, name: str = 'curve') -> float:
    """A sheet bent about a level line: through the points (y, z), top first, as they are seen from the front; painted with {@code full}, which lies
    unrolled. Gives how far down the sheet it comes."""
    v = 0.0
    for i, ((ya, za), (yb, zb)) in enumerate(zip(pts, pts[1:])):
        s.quad([(x1, ya, za), (x1, yb, zb), (x0, yb, zb), (x0, ya, za)], mat, on=part(full, u, v, then), detail=2, name=f'{name} {i}')
        v += math.hypot(yb - ya, zb - za)
    return v


@makes('shop_sign_barber')
def shop_sign_barber(k):
    """A barber's: his pole laid down over the door, red, white and blue at both ends, the name in the middle; one end of it is broken open."""
    s = Sign('shop_sign_barber')
    cy, R, zw, deep = 8.2, 6.3, 15.4, 5.6
    ts = np.radians(np.linspace(84, -84, 8))
    arc = lambda r, d: [(cy + r * math.sin(t), zw - d * math.cos(t)) for t in ts]
    pts = arc(R, deep)
    long = sum(math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(pts, pts[1:]))
    X0, X1 = 1.6, 46.4
    full = board('acrylic:#c9c3ad', X1 - X0, long, 'barber')
    ends = 10.6 * K                                                     # how far in the stripes go

    def paint_(p):
        w, h, m = p.w, p.h, p.h / 2
        side = np.minimum(p.x, w - p.x)
        v = (p.x + p.y * 1.15) % 26
        striped = step(side, ends, ends - .6)
        p.lay(tone('#92493f'), step(np.abs(v - 4.5), 4.6, 4.2) * striped * .93, .5)
        p.lay(tone('#465a70'), step(np.abs(v - 17.5), 4.6, 4.2) * striped * .95, .48)
        p.lay(tone('#38466a'), worn(p, letters(p, '理容', w / 2, m - 21, 36, 'm', gap=7, fat=.4), .04, 'a', 7), .42)
        p.lay(tone('#9b4439'), worn(p, letters(p, 'カット・パーマ・顔そり', w / 2, m + 18.6, 9.6, 'g', fit=82), .04, 'b', 5), .42)
        p.lift((1 - np.abs(p.y / h * 2 - .62)).clip(0, 1) * .05 - step(p.y, h * .72, h) * .10)
        bleach(p, .34, 'top')
        p.lay('#5c574a', step(p.y, 9, 0) * (.3 + .5 * p.cloud(12, 'soot', octaves=3)) * .6)      # soot on what faces up
        weep(p, (30, 58, 96, 128, 151), 1, (16, 44), (2, 6), '#5e5a4c', .42)
        split(p, ends + 88, m + 14, (18, 160, 250), 28, 3)
        split(p, w - 40, m - 4, (150, 200, 235), 22, 4)
        gone(p, ((w - 30, m - 13), (w - 22, m - 21), (w - 9, m - 18), (w + 2, m - 24), (w + 2, m + 15), (w - 12, m + 12), (w - 17, m + 17), (w - 27, m + 7), (w - 34, m + 2)))
    paint_(full)
    curved(s, full, pts, X0, X1, 'acrylic:#c9c3ad')
    s.box((X0, cy - R, 15.3), (X1, cy + R, 15.7), 'inside', on={'north': lambda p: p.lift(-.06)})
    lamp(s, (2.6, 9.6, 13.2), (30, 9.6, 13.2)), lamp(s, (2.6, 6.2, 13.4), (12.4, 5.2, 13.2))
    # polished bands: at the ends, and where the stripes stop
    band = arc(R + .45, deep + .45)
    for x0, x1 in ((.4, 1.8), (46.2, 47.6), (11.7, 12.9), (35.1, 36.3)):
        for (ya, za), (yb, zb) in zip(band, band[1:]):
            s.quad([(x1, ya, za), (x1, yb, zb), (x0, yb, zb), (x0, ya, za)], 'trim', name='band', detail=2)
    for x, n in ((.4, -1), (47.6, 1)):                                  # the caps
        poly = [(z, y) for y, z in band]
        s.plate(poly, *((x, x + .25, 'trim') if n < 0 else (x - .25, x, 'inside')), None, behind='inside' if n < 0 else 'trim', axis='x', solid=False)
    for x in (4, 22.8, 42): s.box((x, cy + R - .6, 14.4), (x + 1.8, cy + R + 1, 16), 'browned', on={'north': lambda p: bolt(p, p.w / 2, p.h / 2, .8)}), s.box((x, cy - R - .9, 14.4), (x + 1.8, cy - R + .4, 16), 'browned')
    s.tube([(45.8, 3.4, 15), (46.6, 1.8, 13.4), (46, .4, 12.6), (44.6, 1.2, 13.6), (44.2, 2.4, 14.8)], .2, 'rubber', sides=3, ends=False)
    k.big('shop_sign_barber', (3, 1, 1), s, shape=[(0, 2, 10, 48, 15, 16)])


def _painted(p, mask, colour, key, t=.5, edge: str = '#33302a', worn_: float = .06) -> None:
    """A thing painted on a board by hand: its colour, darker to one side, a thin dark outline."""
    m = worn(p, np.clip(mask, 0, 1), worn_, key, 6)
    p.lay(tone(edge), worn(p, np.clip(grow(mask, .8) - mask, 0, 1), worn_ + .06, key, 6) * .75, .4)
    p.lay(tone(colour), m * .95, np.clip(t + (p.shift(mask, 3, 3) - mask) * -.22 + (p.cloud(5, 'stroke', key, octaves=3) - .5) * .3, 0, 1))


@makes('shop_sign_greengrocer')
def shop_sign_greengrocer(k):
    """A greengrocer's: boards he painted himself with what he sold, three tin shades on bent pipes over them, one hanging by its wire."""
    s = Sign('shop_sign_greengrocer')
    wood = 'plank:#c0b48f'
    full = board(wood, 46, 11.4, 'greengrocer')

    def paint_(p):
        w, h = p.w, p.h
        p.lay(tone('#c6bd9b'), .55, .56)
        green = tone('#3f6a48')
        m = brush(p, letters(p, '青果', 52, 2.2, 39, 'g', gap=5, fat=-.25), 'a', .06)
        p.lay(green, worn(p, m, .06, 'a', 6) * .97, .46)
        p.lay(tone('#a34a38'), worn(p, brush(p, letters(p, 'やさい', 119, 3.6, 14.4, 'k', soft=.8), 'b', .3), .06, 'b', 5) * .95, .5)
        # a white radish, carrots, a tomato, a cabbage
        leaf_ = lambda x, y, r_, *ways: sum(area(p, ((x, y), (x + math.cos(a) * r_ - math.sin(a) * r_ * .26, y + math.sin(a) * r_ * .7 + math.cos(a) * r_ * .26), (x + math.cos(a) * r_ * 1.25, y + math.sin(a) * r_ * 1.25), (x + math.cos(a) * r_ + math.sin(a) * r_ * .26, y + math.sin(a) * r_ * .7 - math.cos(a) * r_ * .26))) for a in ways)
        _painted(p, leaf_(104, 26.6, 7.4, 2.5, 3.1, 3.7), '#4d7348', 'l1')
        _painted(p, area(p, ((104, 22), (110, 21), (128, 25), (137, 31), (141, 35.6), (133, 34.6), (118, 33.4), (106, 31.6), (103, 27))), '#d3d0bd', 'radish', .66)
        _painted(p, leaf_(146, 11, 5.6, 4.2, 4.9, 5.7), '#4d7348', 'l2')
        _painted(p, area(p, ((142, 11), (149, 9.6), (151, 13), (147, 24), (143.4, 34), (141, 24))), '#b5693a', 'carrot', .55)
        _painted(p, np.clip(p.disc(163, 27.6, 8.6, .4) + p.disc(160.4, 27, 7.6, .4), 0, 1), '#a34236', 'tomato', .5)
        _painted(p, leaf_(163, 19.6, 4, 3.6, 4.7, 5.8, .4), '#4d7348', 'l3', worn_=.03)
        p.lay('#d9cfb8', p.disc(159, 24, 1.8, .5) * .5)
        p.lay(green, worn(p, p.box(4, h - 4.8, w - 4, h - 3.2, .2), .16, 'line'), .5)
        for y in (15.2, 30.4): seam(p, 0, y, w, y, 1, .2)
        bare = p.patches(.16, 10, 'bare', edge=.05) * step(p.cloud(3, 'grain', octaves=2, stretch=.2), .2, .5)
        p.lay(Tone('#5c5344', '#7d735f', '#9a8f79'), bare * .45, .55)
        weep(p, (24, 66, 101, 150, 171), 0, (12, 40), (2, 6), '#5d5545', .5); bleach(p, .3)
    paint_(full)
    lost = lambda p: p.cut(area(p, ((p.w - 26, -1), (p.w - 21, 4), (p.w - 25, 7), (p.w - 18, 10), (p.w - 22, p.h + 1), (p.w + 2, p.h + 1), (p.w + 2, -1))))
    for i in range(3):                                                  # three boards; the lowest has lost its end
        y1 = 12 - i * 3.8; x0 = 1 if i < 2 else 7
        s.box((x0 if i < 2 else x0 + .4, y1 - 3.8, 13), (47, y1, 14), wood, skip=('north',), loose=True)
        s.box((1, y1 - 3.8, 13), (47, y1, 14), wood, only=('north',), hollow=True, detail=2, on={'north': part(full, 0, i * 3.8, lost if i == 2 else None)}, name=f'board {i}')
    for x in (5, 25, 43):
        s.box((x, .6, 14), (x + 1.6, 12, 14.9), 'plank:#8a7a5e', skip=('up',)), s.box((x + .2, 2, 14.9), (x + 1.4, 3.4, 16), 'browned'), s.box((x + .2, 9.4, 14.9), (x + 1.4, 10.8, 16), 'browned')
    s.box((.6, 12, 12.4), (47.4, 12.7, 15), 'tin:#5f6f60', on={'north': lambda p: weep(p, (30, 70), 0, (1, 2)), 'up': lambda p: mossy(p, .3, 'left')})
    for i, x in enumerate((40, 24, 8)):                                 # the shades
        bad = i == 2
        s.box((x - .9, 12.7, 15.2), (x + .9, 14.7, 16), 'browned', on={'north': lambda p: bolts(p, .9, r=.5)})
        top = [(x, 13.8, 15.2), (x, 15.2, 13.4), (x, 15.7, 11.4), (x, 15.5, 9.6)]
        s.tube(top, .34, 'browned', sides=4)
        with s.turned(*([('z', 34, (x, 15.2, 9.4)), ('x', 14, (x, 15.2, 9.4))] if bad else [('x', 12, (x, 15.2, 9.4))]), move=(0, -.9 if bad else 0, 0)):
            s.cyl('y', (x, 9.4), .7, 14.2, 15.3, 'iron', sides=6, caps=(False, True))
            s.cyl('y', (x, 9.4), 3.3, 12.2, 14.4, 'enamel:#5b7364', sides=9, r2=.8, caps=(False, False), on=lambda p: p.lay(RUST, step(p.h - p.y + (p.cloud(5, 'rim', octaves=3) - .5) * 4, 2.2, .8) * .8, .4))
            s.cyl('y', (x, 9.4), 3.24, 12.2, 12.3, ('iron', 'plastic:#b9b8a8'), sides=9, caps=(True, False), cap=lambda p: (p.lift(-step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .3, 0) * .2), weep(p, (4, 9), 0, (3, 8))))
            if not bad: s.cyl('y', (x, 9.4), .85, 11.3, 12.2, 'plastic:#c3c3b4', sides=6, r2=.6, caps=(True, False))
        if bad: s.tube([(x, 15.5, 9.6), (x + .5, 14.7, 9.3), (x + .1, 14.1, 9.5)], .16, 'rubber', sides=3, ends=False)
    k.big('shop_sign_greengrocer', (3, 1, 1), s, shape=[(1, 0, 12, 47, 13, 16), (4, 12, 6, 44, 16, 13)])


@makes('shop_sign_ironmonger')
def shop_sign_ironmonger(k):
    """An ironmonger's: two letters painted straight on corrugated sheet, enamel plates screwed on, and a key as long as an arm cut out of plate."""
    s = Sign('shop_sign_ironmonger')
    X0, X1, Y0, Y1 = .6, 47.4, 1.2, 14.8
    wave, half = 2.6, 18                                                # sixteenths a wave; there are eighteen
    xs = np.linspace(X1, X0, half * 2 + 1)
    zs = [11.9 if i % 2 else 12.9 for i in range(len(xs))]
    full = board('zinc', X1 - X0, Y1 - Y0, 'ironmonger')

    def paint_(p):
        w, h = p.w, p.h
        p.lift((p.cloud(26, 'spangle', octaves=3) - .5) * .06)
        p.lay(tone('#8b9290'), .35, .5)
        ink = tone('#8f3c30')
        name = letters(p, '金物', 47, 3.0, 42, 'k', gap=3, fat=.2)
        p.lay(tone('#c4beaa'), worn(p, grow(name, 1.5), .16, 'line', 6) * .85, .55), p.lay(ink, worn(p, name, .06, 'a', 7) * .97, .5)
        f = p.cloud(17, 'rust', octaves=5, rough=.6) * .7 + step(p.y, 12, 0) * .10 + step(p.h - p.y, 9, 0) * .18
        q = np.quantile(f, .80)
        p.lay(Tone('#6d4a36', '#94694d', '#b18a6b'), step(f, q - .12, q) * .30, .5)
        p.lay(RUST, step(f, q, q + .05) * .82, np.clip(.55 - (f - q) + (p.cloud(4, 'rt', octaves=3) - .5) * .5, .1, .9))
        weep(p, (20, 46, 90, 133, 170), 4, (14, 44), (2, 5), strength=.5); bleach(p, .22)
        p.cut(area(p, ((-1, h + 1), (-1, h - 15), (4, h - 11), (6, h - 6), (12, h - 4), (14, h + 1))))        # rusted through at the corner
    paint_(full)
    for i, (a, b) in enumerate(zip(xs, xs[1:])):
        s.quad([(a, Y1, zs[i]), (a, Y0, zs[i]), (b, Y0, zs[i + 1]), (b, Y1, zs[i + 1])], 'zinc', on=part(full, X1 - a, 0), detail=2, name=f'wave {i}')
        s.quad([(b, Y1, zs[i + 1]), (b, Y0, zs[i + 1]), (a, Y0, zs[i]), (a, Y1, zs[i])], 'browned', name=f'wave back {i}')
    s.box((1, 2, 12.9), (47, 14, 13), 'iron', only=())
    for y in (2.6, 11.8): s.box((1, y, 13), (47, y + 1.6, 14.2), 'plank:#7a6d58')
    for x in (3, 23.2, 43.4): s.box((x, 1.6, 14.2), (x + 1.6, 14.6, 15), 'plank:#7a6d58', skip=('north',)), s.box((x + .1, 3, 15), (x + 1.5, 4.6, 16), 'browned'), s.box((x + .1, 11.6, 15), (x + 1.5, 13.2, 16), 'browned')
    s.box((.4, 14.8, 11.3), (47.6, 15.3, 14.6), 'tin:#6c6f6a', on={'up': lambda p: mossy(p, .2, 'right'), 'north': lambda p: None})

    def enamel(words, ground, ink, key, chips=.34, spot=6):
        def on(p):
            w, h = p.w, p.h
            p.lay(tone(ink), np.clip(p.box(1.6, 1.6, w - 1.6, h - 1.6, .2) - p.box(2.8, 2.8, w - 2.8, h - 2.8, .2), 0, 1) * .8, .5)
            p.lay(tone(ink), worn(p, letters(p, words, w / 2, h / 2 - 8.4, 16.8, 'k', fit=w - 10), .03, key), .5)
            flake(p, 5, chips, key, [(4, h / 2, spot), (w - 4, h / 2, spot)], under=Tone('#1f1b19', '#3a302a', '#5b473a'))
            for x in (3.6, w - 3.6): bolt(p, x, h / 2, 1.1, '#77736a')
            weep(p, (3.6, w - 3.6), h / 2, (6, 14), (1, 2.6), strength=.6)
        return on
    s.box((12.2, 7.8, 11.3), (20.4, 13.4, 11.6), {'north': 'enamel:#3f5877', 'all': 'iron'}, on={'north': enamel('合鍵', '#3f5877', '#cfcab4', 'k1')}, detail=2)
    with s.turned(('z', 19, (4.0, 12.8, 11.3)), move=(0, -.2, 0)):       # held by one screw
        s.box((3.2, 8.2, 11.1), (10.4, 13.6, 11.4), {'north': 'enamel:#c4bca2', 'all': 'iron'}, on={'north': enamel('刃物', '#c4bca2', '#8f3c30', 'k2', .12, 2.4)}, detail=2)
    # the key: a ring, its stem and bit, in plate steel; it stands off the sheet on two bolts
    z0, z1 = 9.6, 10.2
    cx, cy = 20.9, 4.3
    def link(poly, name, out=0.0): s.plate(poly, z0 - out, z1 + out, 'keysteel', 'keysteel', behind='browned', solid=False)
    outer, inner = ring(cx, cy, 3.4, 12), ring(cx, cy, 1.9, 12)
    for i in range(12): link([outer[i], outer[(i + 1) % 12], inner[(i + 1) % 12], inner[i]], f'ring {i}')
    link([(cx - 3.36, cy + .75), (cx - 3.36, cy - .75), (2.6, cy - .75), (2.6, cy + .75)], 'stem')
    link([(cx - 4.0, cy + 1.4), (cx - 4.0, cy - 1.4), (cx - 5.2, cy - 1.4), (cx - 5.2, cy + 1.4)], 'collar', .15)
    for a, b, d in ((3.0, 4.8, 3.4), (5.5, 6.9, 2.5), (7.6, 9.4, 3.2)): link([(b, cy - .75), (b, cy - d), (a, cy - d), (a, cy - .75)], 'bit')
    for x in (cx - 2.65, 11.2): s.cyl('z', (x, cy), .45, 9.3, 12.6, 'iron', sides=6, caps=(True, False))
    k.big('shop_sign_ironmonger', (3, 1, 1), s, shape=[(0, 1, 11, 48, 15, 16)])


@makes('shop_sign_clothes')
def shop_sign_clothes(k):
    """A draper's of the sixties: fluted panels gone from wine to dust, brass letters on pins; the last fell off and left its shape behind."""
    s = Sign('shop_sign_clothes')
    X0, X1, Y0, Y1 = .5, 47.5, 1.6, 14.4
    coat = 'tin:#775a62'
    full = board(coat, X1 - X0, Y1 - Y0, 'clothes')
    size, top = 9.6, 13.2                                               # the letters: how big, where their tops are
    xs = [44.6, 33.6, 22.6]                                             # the left edge of each, as it is read
    row = lambda p, x_, ch, **kw: letters(p, ch, (X1 - x_) * K + size * K / 2, (Y1 - top) * K, size * K, 'm', fat=.35, **kw)

    def paint_(p):
        w, h = p.w, p.h
        p.lay('#a69a93', step(p.cloud(44, 'faded', octaves=3), .3, .8) * .45)
        ghost = row(p, xs[2], '店')
        for x_, ch in zip(xs[:2], '洋品'):                              # the letters' shadows; the wall kept its colour behind them
            p.lift(-np.clip(p.shift(row(p, x_, ch), 1.8, 2.8), 0, 1) * .09)
        halo = grow(ghost, 1.0)
        p.lay(tone('#7a4350'), halo * .8, .44)                          # what the letter kept from the sun
        p.lay('#4e463f', np.clip(halo - ghost, 0, 1) * .55)
        g = p.rng('pins')
        for q in range(5):
            x_, y_ = (X1 - xs[2]) * K + 7 + g.random() * 25, (Y1 - top) * K + 7 + g.random() * 26
            p.lay('#1c1816', p.disc(x_, y_, 1.1, .3)), p.lay(RUST, p.runs('pin', q, count=1, xs=[x_], top=[y_], length=(8, 20), width=(1, 2)) * .7, .5)
        small = tone('#d0c5ae')
        p.lay(small, worn(p, letters(p, '婦人服', 158, 4.4, 18.4, 'm', gap=.6, fat=.2), .04, 's1', 5), .6)
        p.lay(small, worn(p, letters(p, '紳士服', 158, 27, 18.4, 'm', gap=.6, fat=.2), .04, 's2', 5), .6)
        p.lay(small, worn(p, p.box(127, 4, 128, h - 5, .2), .2, 'rule'), .5)
        weep(p, (14, 47, 76, 118, 140, 176), 0, (14, 46), (2, 6), '#4d4242', .5); bleach(p, .30)
        flake(p, 7, .30, 'edge', sides=(.6, .9, 1.1, .8))
        seam(p, 94, 0, 94, h, .9, .18)
    paint_(full)
    n = 47                                                              # flutes: a fold every sixteenth, in and out
    e = np.linspace(X1, X0, n + 1)
    z = [12.7 if i % 2 else 13.2 for i in range(n + 1)]
    for i, (a, b) in enumerate(zip(e, e[1:])):
        s.quad([(a, Y1, z[i]), (a, Y0, z[i]), (b, Y0, z[i + 1]), (b, Y1, z[i + 1])], coat, on=part(full, X1 - a, 0, (lambda p, i=i: p.lift(.035 if i % 2 else -.045))), detail=2, name=f'flute {i}')
    s.box((X0, Y0, 13.3), (X1, Y1, 14), 'zinc', only=('south', 'east', 'west', 'up', 'down')), s.box((X0, Y0, 13.3), (X1, Y1, 14), 'iron', only=())
    for y0, y1 in ((.8, 1.9), (14.2, 15.3)): s.box((.2, y0, 12), (47.8, y1, 15), 'trim', detail=2, on={'up': lambda p: mossy(p, .12, 'left'), 'north': lambda p: p.lift(step(np.abs(p.y - p.h * .4), .8, .3) * .09 - step(np.abs(p.y - p.h * .75), .8, .3) * .09)})
    for x in (.2, 47): s.box((x, 1.9, 12.2), (x + .8, 14.2, 15), 'trim', skip=('up', 'down'), detail=2)
    for x in (4, 23, 42): s.box((x, 2.4, 14), (x + 1.8, 4, 16), 'browned'), s.box((x, 12, 14), (x + 1.8, 13.6, 16), 'browned')
    for i, (x_, ch) in enumerate(zip(xs[:2], '洋品')):
        def front(p, ch=ch):
            m = letters(p, ch, p.w / 2, 0, p.h, 'm', fat=.35)
            p.lay('#5c6a58', step(p.cloud(9, 'verdigris', octaves=4), .5, .7) * .5)
            weep(p, (9, 24, 33), 6, (8, 24), (1.4, 4), '#4e5b4c', .5)
            p.lift(-np.clip(m - p.shift(m, -.9, -.9), 0, 1) * .16 + np.clip(m - p.shift(m, .9, .9), 0, 1) * .16)
            p.cut(1 - m)

        def side(p, ch=ch): p.lift(-.20), p.cut(1 - letters(p, ch, p.w / 2, 0, p.h, 'm', fat=.35))
        with s.turned(('z', 0 if i == 0 else -5, (x_ - 1, top - 1, 12))):
            for j, zz in enumerate((11.2, 11.5, 11.8)):
                s.quad([(x_, top, zz), (x_, top - size, zz), (x_ - size, top - size, zz), (x_ - size, top, zz)], 'oldbrass', on=front if j == 0 else side, detail=2, both=j == 2, name=f'{ch} {j}')
    k.big('shop_sign_clothes', (3, 1, 1), s, shape=[(0, 1, 11, 48, 15, 16)])


@makes('shop_sign_butcher')
def shop_sign_butcher(k):
    """A butcher's: white enamel with two fat red letters, a scalloped hem in red and white, round plates for beef, pork and fowl; one is lost."""
    s = Sign('shop_sign_butcher')
    X0, X1, Y0, Y1 = 1, 47, 4.4, 14.8
    white, red = 'enamel:#c9c6b4', '#963a32'
    full = board(white, X1 - X0, Y1 - Y0, 'butcher')
    disc = [18.8, 11.6, 4.4]                                            # the middles of the plates; the board has their hooks

    def paint_(p):
        w, h = p.w, p.h
        p.lay(tone(red), np.clip(p.box(2.6, 2.6, w - 2.6, h - 2.6, .3) - p.box(4.2, 4.2, w - 4.2, h - 4.2, .3), 0, 1) * .85, .5)
        p.lay(tone(red), worn(p, letters(p, '精肉', 51, 1.8, 36, 'k', gap=6, soft=.8, fat=.45), .04, 'a', 8) * .97, .46)
        x_, y_ = (X1 - disc[2]) * K, h / 2                              # where the third plate was
        p.lay(tone('#d8d5c4'), p.disc(x_, y_, 13, .5) * .5, .7)
        p.lay('#6d675a', np.clip(p.disc(x_, y_, 14, .8) - p.disc(x_, y_, 12.8, .5), 0, 1) * .5)
        p.lay('#1c1816', p.disc(x_, y_ - 9, 1.1, .3)), p.lay(RUST, p.runs('hook', count=1, xs=[x_], top=[y_ - 9], length=(18, 22), width=(2, 3)) * .75, .5)
        for x in (4, w * .5, w - 4):
            for y in (4, h - 4): bolt(p, x, y, 1.2, '#77736a')
        weep(p, (4, 38, 92, 126, w - 4), 3, (14, 38), (2, 5), strength=.55); weep(p, (20, 70, 150), 0, (20, 40), (4, 9), '#6d675a', .3)
        flake(p, 9, .34, 'chip', [(4, 4, 7), (w - 4, h - 4, 8), (92, h - 4, 7), (9, 24, 4)], under=Tone('#1f1b19', '#40332b', '#6a4a39'), sides=(1, .8, 1, 1))
        seam(p, w / 2, 0, w / 2, h, .8, .16)
    paint_(full)
    s.box((X0, Y0, 13), (X1, Y1, 13.6), 'iron', skip=('north',)), s.box((X0, Y0, 13), (X1, Y1, 13.6), white, only=('north',), on={'north': part(full)}, detail=2, hollow=True, name='board')
    s.box((.6, 14.8, 11.6), (47.4, 15.5, 16), 'tin:#8a4a42', on={'up': lambda p: (mossy(p, .16, 'right'), flake(p, 5, .4, 'lid')), 'north': lambda p: flake(p, 3, .4, 'lip')})
    for x in (3, 23, 43.4): s.box((x, 5, 13.6), (x + 1.6, 6.4, 16), 'browned'), s.box((x, 12.4, 13.6), (x + 1.6, 13.8, 16), 'browned')

    def hem(p):                                                         # tin tongues, red and white by turns; two are gone, one is bent
        w, h, n = p.w, p.h, 12
        t = w / n
        i = np.floor(p.x / t).astype(int)
        u = p.x - (i + .5) * t
        p.lay(tone(red), (i % 2 == 0) * .95, .48)
        bleach(p, .3), p.lift(-step(p.y, 5, 0) * .12)
        flake(p, 6, .46, 'hem', sides=(.6, 0, .6, 1.2))
        p.lift(-step(t / 2 - np.abs(u), .8, .3) * .14)
        reach = h - 1 - t / 2 + np.sqrt(np.clip((t / 2 - .4) ** 2 - u ** 2, 0, None))
        out = (p.y > reach) | np.isin(i, (4, 9)) & (p.y > 4 + p.cloud(4, 'torn', octaves=3) * 5)
        p.cut(out.astype(float))
    s.quad([(X1, 4.4, 12.6), (X1, .6, 11.4), (X0, .6, 11.4), (X0, 4.4, 12.6)], 'tin:#c3beac', on=hem, both=True, detail=2, name='hem')
    s.box((X0, 4.2, 12.4), (X1, 5, 13), 'tin:#8a4a42', on={'north': lambda p: flake(p, 2, .5, 'rail')})

    def plate_(ch, colour, seed):
        def on(p):
            c = p.w / 2
            p.lay(tone(colour), np.clip(p.disc(c, c, c - 1, .3) - p.disc(c, c, c - 2.6, .3), 0, 1) * .9, .5)
            p.lay(tone(colour), worn(p, letters(p, ch, c, c - 9.6, 19, 'k', soft=.6, fat=.2), .04, seed), .46)
            p.lift(np.clip(1 - np.hypot(p.x - c * .7, p.y - c * .6) / c, 0, 1) * .05)
            flake(p, 5, .34, seed, [(c, 3, 5)], under=Tone('#1f1b19', '#40332b', '#6a4a39'), sides='round')
            weep(p, (c - 3, c + 5), 3, (6, 18), (1.4, 3), strength=.5)
        return on
    for i, (x, ch, colour) in enumerate(zip(disc[:2], '牛豚', ('#963a32', '#a05a50'))):
        tilt = (4, -13)[i]
        with s.turned(('z', tilt, (x, 12.2, 12))):
            s.plate(ring(x, 9.4, 3.3, 14), 12.1, 12.4, white, 'iron', front=plate_(ch, colour, i), behind='iron', solid=False)
            s.box((x - .3, 12.3, 12.2), (x + .3, 13, 13), 'browned')
    k.big('shop_sign_butcher', (3, 1, 1), s, shape=[(1, 1, 11, 47, 15, 16)])


@makes('shop_sign_bath')
def shop_sign_bath(k):
    """A bath house's: a board cut to the shape of a temple gable, indigo, with the one letter everybody reads as hot water; its copper gone green."""
    s = Sign('shop_sign_bath')
    wood = 'plank:#3f4a5c'
    X0, X1, Y0 = 2.2, 45.8, .8

    def top(x):                                                         # the gable's line: a bow in the middle, turned up again at both ends
        t = abs(x - 24) / 24
        return 9.0 + 5.4 * (.5 + .5 * math.cos(min(1, t / .74) * math.pi)) + 1.5 * max(0, t - .66) / .34 * max(0, t - .66) * 3
    full = board(wood, X1 - X0, 16 - Y0, 'bath')

    def paint_(p):
        w, h, cream = p.w, p.h, tone('#cfc6aa')
        mid = w / 2
        p.lay('#5d6a78', step(p.cloud(20, 'bare', octaves=4), .52, .74) * .4)
        p.lay(cream, worn(p, brush(p, letters(p, 'ゆ', mid + 1, 7.4, 48, 'm', fat=.7), 'yu', .7), .05, 'yu', 8) * .97, .6)
        p.lay(cream, worn(p, letters(p, '松の湯', 30, 32, 13, 'm', gap=2, fat=.3), .02, 'house', 5) * .95, .55)
        # hot water: three wisps over a bowl, as on every map
        x, y = w - 25, 51
        bowl = np.clip(p.disc(x, y - 6, 9.4, .3) - p.disc(x, y - 6, 7.4, .3), 0, 1) * step(p.y, y - 9, y - 7.4)
        steam = sum(line(p, [(x + q + 1.5 * math.sin(t * 1.25), y - 7 - t * 2.4) for t in np.arange(0, 5.4 if q == 0 else 4.4, .4)], 1.7) for q in (-4.6, 0, 4.6))
        p.lay(cream, worn(p, np.clip(bowl + steam, 0, 1), .06, 'bowl', 5) * .95, .58)
        # waves along the foot, ring within ring
        r_ = 8.2
        for row in (1, 0):
            for i in range(-1, round(w / r_ / 2) + 2):
                cx, cy = i * r_ * 2 + (r_ if row else 0), h - 1.4 - row * r_ * .52 + 3
                d = np.hypot(p.x - cx, p.y - cy)
                up_ = step(p.y, cy + .2, cy - .2)
                p.lay(tone('#3f4a5c'), step(d, r_, r_ - .4) * up_, .42)
                for q in (r_ - .7, r_ - 3.1, r_ - 5.5): p.lay(tone('#8d9b9f'), step(np.abs(d - q), .75, .3) * up_ * .75, .55)
        for y in (16, 30, 45): seam(p, 0, y, w, y, .9, .18)
        weep(p, (12, 44, 70, 118, 140, 166), 8, (22, 50), (2, 6), '#2d3036', .45); weep(p, (58, 90, 131), 4, (20, 48), (2, 5), '#6f8f7d', .35)
        grey = p.patches(.18, 9, 'grey', edge=.06) * step(p.cloud(3, 'grain', octaves=2, stretch=.2), .25, .5)
        p.lay(Tone('#544e44', '#756e60', '#938b7a'), grey * .62, .55)
        bleach(p, .26)
        p.cut(area(p, ((w - 20, h + 1), (w - 17, h - 6), (w - 11, h - 9), (w - 6, h - 15), (w + 1, h - 18), (w + 1, h + 1))))      # a corner split off
    paint_(full)
    xs = [X1, 42.5, 39, 35.5, 32, 29, 26.4, 24, 21.6, 19, 16, 12.5, 9, 5.5, X0]
    for i, (a, b) in enumerate(zip(xs, xs[1:])):
        ya, yb = top(a), top(b)
        hi = max(ya, yb)

        def face(p, hi=hi, ya=ya, yb=yb, a=a):                          # slices of the one board, sloping at the top
            part(full, X1 - a, 16 - hi)(p)
            edge = (hi - ya) * K + (yb - ya) * -K * (p.x / p.w)
            p.cut(step(p.y, edge - 1.1, edge - 1.4))
        s.quad([(a, hi, 12.6), (a, Y0, 12.6), (b, Y0, 12.6), (b, hi, 12.6)], wood, on=face, detail=2, name=f'slice {i}')
        s.quad([(b, min(ya, yb), 13.8), (b, Y0, 13.8), (a, Y0, 13.8), (a, min(ya, yb), 13.8)], 'plank:#5c5548', name=f'back {i}')
    s.box((X0 + 5, Y0, 12.6), (X1, 9, 13.8), 'plank:#5c5548', only=('down', 'east')), s.box((X0, Y0 + 4.5, 12.6), (X1, 9, 13.8), 'plank:#5c5548', only=('west',))      # not where the corner is off
    # the copper on its edge, a lip in front; a board under it
    copper = 'copperold'
    line_ = [47.6, 45, 42.5, 39, 35.5, 32, 29, 26.4, 24, 21.6, 19, 16, 12.5, 9, 5.5, 3, .4]
    for i, (a, b) in enumerate(zip(line_, line_[1:])):
        ya, yb = top(a), top(b)
        for y0, y1, z0, z1, m, sides in ((.15, 1.0, 10.4, 16, copper, ('top', 'front', 'under')),):
            s.quad([(a, ya + y1, z1), (a, ya + y1, z0), (b, yb + y1, z0), (b, yb + y1, z1)], m, name=f'copper {i}', on=lambda p, i=i: mossy(p, .3, 'top') if i in (2, 3, 4, 11, 12) else None)
            s.quad([(a, ya + y1, z0), (a, ya + y0, z0), (b, yb + y0, z0), (b, yb + y1, z0)], m, name=f'lip {i}', on=lambda p: p.lift(step(np.abs(p.y - .8), .5, .2) * .08))
            s.quad([(a, ya + y0, z0), (a, ya + y0, z1), (b, yb + y0, z1), (b, yb + y0, z0)], 'plank:#4c443a', name=f'under {i}')
    for x, n in ((47.6, 1), (.4, -1)):
        y = top(x)
        q = [(x, y + 1, 10.4), (x, y + .15, 10.4), (x, y + .15, 16), (x, y + 1, 16)]
        s.quad(q[::-1] if n > 0 else q, copper, name='copper end')
    # its drop in the middle, as a gable has: a carved fish-tail
    s.plate([(26.6, top(24) + .3), (25.6, 12.2), (24, 11.2), (22.4, 12.2), (21.4, top(24) + .3)], 11.4, 12.2, 'plank:#5c4a3a', 'plank:#4c3d30', behind='plank:#4c3d30', solid=False, front=lambda p: (p.lay(tone('#8b7a5c'), p.disc(p.w / 2, p.h * .42, 2.6, .4) * .8), p.lift(-p.disc(p.w / 2, p.h * .42, 1.1, .3) * .3)))
    for x in (6, 23, 40): s.box((x, 2.4, 13.8), (x + 1.8, 4, 16), 'browned'), s.box((x, 7.2, 13.8), (x + 1.8, 8.8, 16), 'browned')
    k.big('shop_sign_bath', (3, 1, 1), s, shape=[(1, 1, 12, 47, 10, 16), (10, 9, 10, 38, 16, 16)])


# --- Off the walls ------------------------------------------------------------------------------------------------


def arms(s: Sign, ys, z: float, half: float = .7, stay: float | None = None, reach: float = 4) -> None:
    """What holds a blade sign: square pipes to plates on the wall, a stay from its outer end up to the wall."""
    for y in ys:
        s.box((8 - half, y - half, z), (8 + half, y + half, 15.4), 'browned')
        s.box((6, y - 2, 15.4), (10, y + 2, 16), 'browned', on={'north': lambda p: bolts(p, 1.6, r=.7)})
    if stay:
        s.tube([(8, stay, reach), (8, min(47.4, stay + (15.6 - reach) * .42), 15.8)], .3, 'browned')


def _barber_pole(state: str) -> Sign:
    """The pole itself: a drum with its three colours in a glass, between two caps on brackets. Dark: the glass blind with dust, a crack down it. Broken: most
    of the glass is gone, the drum has slipped in it, its tube flickers."""
    s = Sign(f'barber_pole_{state}')
    on, broken = state == 'on', state == 'broken'
    c, R, r, y0, y1 = (8, 9.0), 2.9, 2.05, 3.9, 12.3

    def stripes_(p, bright: float):
        around = p.around
        v = (p.x / around * 2 + p.y / p.h * 1.3) % 1
        for at_, colour in ((.16, '#9a443a'), (.66, '#42597a')):
            p.lay(tone(colour), step(np.abs((v - at_ + .5) % 1 - .5), .135, .115) * .95, .5 + bright)

    def glass(p):
        stripes_(p, .16 if on else 0)
        x = p.x / p.around * 2 * math.pi                                # the round of it: a gleam on one side, dark at both
        if not on:
            film = np.clip(.30 + (p.cloud(14, 'film', octaves=3) - .5) * .9 + step(p.h - p.y, 12, 0) * .35, 0, .8)
            p.lay(DUST, film, np.clip(.55 + (p.cloud(4, 'dl', octaves=2) - .5) * .5, 0, 1))
            for a in range(4): p.lay('#c9cdc3', step(np.abs(x - a * math.pi / 2 - .5), .10, .03) * step(p.cloud(9, 'gap', a, octaves=2), .3, .42) * .5)
        else: p.lay(DUST, np.clip((p.cloud(14, 'film', octaves=3) - .45) + step(p.h - p.y, 9, 0) * .3, 0, .5) * .7, .7)
        weep(p, (p.around * .2, p.around * .62), 0, (8, 26), (1.4, 3), '#5e5a4c', .35)
        for i, (fx, fy, a) in enumerate(((.12, .1, 78), (.62, .5, 120), (.86, .3, 60))):
            m = p.crack(fx * p.around, fy * p.h, p.h * .62, a, 'cr', i, width=.6, wander=.22, fork=.12)
            p.lift(-m * .22 + np.clip(p.shift(m, .7, .5) - m, 0, 1) * .16)
    if not broken:
        s.cyl('y', c, R, y0, y1, 'acrylic:#c6c2b0', sides=12, caps=(False, False), on=glass, detail=2, lit=12 if on else 0)
    else:
        def teeth(p):                                                   # what stands of it, at the foot and hanging from the top
            glass(p)
            u = p.x / p.around * 12
            cut_ = p.h * (.72 + .16 * np.abs((u * .8) % 2 - 1) - .30 * step(np.abs((u + 5) % 12 - 6), 2.2, 1.2))
            hang = p.h * (.10 + .10 * np.abs((u * 1.3 + .4) % 2 - 1))
            p.lay('#d5dad2', np.maximum(step(np.abs(p.y - cut_), .9, .4), step(np.abs(p.y - hang), .9, .4)) * .7)
            p.cut(step(p.y, hang, hang + .3) * step(p.y, cut_, cut_ - .3))
        s.cyl('y', c, R, y0, y1, 'acrylic:#c6c2b0', sides=12, caps=(False, False), on=teeth, detail=2, hollow=True)
        with s.turned(('z', 7, (8, y0, 9)), ('x', -5, (8, y0, 9)), move=(0, -.5, 0)):
            def drum(p):
                stripes_(p, -.05), p.lay(DUST, p.patches(.4, 12, 'dust', edge=.4) * .4, .5)
                torn = step(p.cloud(8, 'torn', octaves=4), .66, .68)     # the printed film peels off its tin
                p.lay('#8b8c81', torn * .9), p.lift(np.clip(p.shift(torn, .8, .8) - torn, 0, 1) * .12)
            s.cyl('y', c, r, y0 + .4, y1 - 1.6, 'plastic:#c2bfb0', sides=10, on=drum, cap=lambda p: p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .2) * .3), detail=2)
        s.cyl('y', (8.6, 9.4), .42, y1 - 1.9, y1, 'glow:#efe6c8', sides=6, caps=(True, False), lit=13)
    # caps, turned from one piece of bright metal, and what holds them to the wall
    for a, b, q, w in ((3.1, 3.9, R + .45, None), (2.3, 3.1, 1.9, R + .45), (12.3, 13.1, R + .45, None), (13.1, 14.1, R + .45, 1.5)):
        s.cyl('y', c, q, a, b, 'trim', sides=12, r2=w or q, caps=(a == 2.3, b in (13.1, 14.1)), detail=2, on=lambda p: p.lift(step(np.abs(p.y - p.h * .35), 1, .3) * .07))
    s.cyl('y', c, .5, 14.1, 14.6, 'trim', sides=8), s.cyl('y', c, .75, 14.6, 15.2, 'trim', sides=8, r2=1.0, caps=(True, False)), s.cyl('y', c, 1.0, 15.2, 15.9, 'trim', sides=8, r2=.4, caps=(False, True))
    s.cyl('y', c, .9, 1.7, 2.3, 'trim', sides=8, r2=1.2, caps=(True, False))
    s.box((5.9, 1.4, 15.3), (10.1, 14.8, 16), 'tin:#7d8478', on={'north': lambda p: (bolts(p, 2.2, r=1), flake(p, 6, .34, 'plate', [(p.w / 2, 3, 5), (p.w / 2, p.h - 3, 6)]), weep(p, (4, p.w - 4), 3, (12, 30), (1.4, 3), strength=.5))}, detail=2)
    for y in (3.0, 12.2):
        s.box((7.2, y, 12.0), (8.8, y + 1.1, 15.3), 'tin:#7d8478', on={'up': lambda p: p.lay(DUST, .4, .5), 'west': lambda p: flake(p, 3, .3, 'arm'), 'east': lambda p: flake(p, 3, .3, 'arm')})
    s.tube([(9.4, 2.2, 15.4), (9.9, 1.2, 14.4), (9.2, .9, 12.4), (8.4, 1.8, 10)], .18, 'rubber', sides=3, ends=False)
    return s


@makes('barber_pole')
def barber_pole(k):
    poles = {f'state={x}': _barber_pole(x) for x in ('off', 'on', 'broken')}
    k.states('barber_pole', poles, shape=[(5, 1, 6, 11, 16, 12), (6, 1, 12, 10, 15, 16)])


@makes('blade_sign_snack')
def blade_sign_snack(k):
    """A bar's: a mauve lamp box with round ends, white letters; its low outer corner is out."""
    s = Sign('blade_sign_snack')
    z0, z1, y0, y1, R = 1, 13.4, 2, 45.6, 5.2

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            out = side == 'west'                                        # the outer edge is on the left
            p.lay(tone('#83707f'), 1, np.clip(.5 + (p.cloud(30, 'b', octaves=2) - .5) * .3 - .12 * step(p.y, h * .3, 0), 0, 1))
            white = tone('#cfc9c0')
            p.lay(white, worn(p, letters(p, 'スナック', c + 1, 14, 31, soft=.7, down=True, gap=.6, fat=.2), .05, side), .62)
            p.lay(white, p.box(8, 142, w - 8, 143.4, .2) * .8, .5)
            p.lay(tone('#c9a7a0'), worn(p, letters(p, '蘭', c, 145, 20, 'm', fat=.1), .03, side + 'b'), .66)
            bleach(p, .4, 'left' if out else 'right'); dregs(p, 12, .6)
            weep(p, (12, c, w - 9), 0, (30, 80), (2, 6), '#4d4744', .4)
            seam(p, 0, 137, w, 137, .9, .16)
            f = (lambda x: x) if out else (lambda x: w - x)
            if out: split(p, f(16), 128, (300, 350, 25), 40, side); gone(p, ((-2, 121), (9, 126), (12, 137), (20, 143), (15, 152), (24, 161), (22, h + 2), (-2, h + 2)))
            else: split(p, f(8), 96, (10, 70, 130, 200), 34, side)
        return on
    outline = rounded(z0, y0, z1, y1, R, 4)
    s.plate(outline, 5.4, 10.6, 'acrylic:#83707f', 'zinc', front=face('west'), back=face('east'), behind='acrylic:#83707f', axis='x', solid=False)
    def brow(p):                                                        # the narrow front, for who comes across the street
        c = p.w / 2
        bleach(p, .16, 'all'); weep(p, (2, p.w - 2), 0, (24, 70), (2, 3), strength=.35)
        p.lay(tone('#cfcabd'), worn(p, letters(p, 'スナック', c, 9, 13.8, down=True, soft=.3, gap=9, fat=.15), .03, 'brow a'), .64); flake(p, 3, .1, 'brow', sides=(.5, 1, .5, 1.4))
    s.box((6, y0 + R + .4, z0 - .2), (10, y1 - R - .4, z0 + .1), 'tin:#83707f', skip=('south',), on={'north': brow}, detail=2)
    s.plate(rounded(z0 + .1, y0 + .1, z1 - .1, y1 - .1, R, 4), 10.2, 10.5, 'inside', None, behind=None, axis='x', solid=False, detail=1)       # the far face from within
    s.box((7.4, y0 + .5, z0 + 4.6), (8.6, y1 - .5, z1 - 4.6), 'inside', only=('west', 'east', 'north'), on=lambda p: p.lift(-.06))
    s.box((6.2, y0 + 5, z0 + 5), (9.8, y1 - 5, z1 - 1), 'iron', only=())
    lamp(s, (6.6, y0 + 2.6, z0 + 2.2), (6.6, y0 + 18, z0 + 2.2), 'y', .55)
    arms(s, (11, 37), z1 - .3, stay=y1 - 2.4, reach=6)
    k.big('blade_sign_snack', (1, 3, 1), s, shape=[(5, 2, 1, 11, 46, 14)])


@makes('blade_sign_clinic')
def blade_sign_clinic(k):
    """A dentist's: a clean white box with a tooth, and under it a smaller one that has dropped at one end."""
    s = Sign('blade_sign_clinic')
    blue = '#4b7484'

    def tooth(p, x, y, r):
        body = area(p, ((x - r, y - r * .5), (x - r * .75, y - r * .95), (x - r * .3, y - r), (x, y - r * .82), (x + r * .3, y - r), (x + r * .75, y - r * .95), (x + r, y - r * .5), (x + r * .92, y + r * .1), (x + r * .62, y + r * .4),
                        (x + r * .55, y + r), (x + r * .3, y + r * 1.05), (x + r * .12, y + r * .4), (x - r * .12, y + r * .4), (x - r * .3, y + r * 1.05), (x - r * .55, y + r), (x - r * .62, y + r * .4), (x - r * .92, y + r * .1)))
        return step(np.asarray(Image.fromarray((body * 255).astype('uint8')).filter(ImageFilter.GaussianBlur(SS * .9)), float) / 255, .4, .6)

    def big(side):
        def on(p):
            w, h, c, ink = p.w, p.h, p.w / 2, tone(blue)
            p.lay(ink, p.disc(c, 23, 18, .4) * .97, .5)
            p.lay(tone('#d2cebf'), tooth(p, c, 23, 11), .64)
            p.lay(ink, worn(p, letters(p, '歯科', c, 47, 36, soft=.4, down=True, gap=2), .04, side), .4)
            p.lay(ink, p.box(0, h - 9, w, h, .2) * .95, .5)
            bleach(p, .22, 'all'); dregs(p, 10, .5)
            weep(p, (6, c + 4, w - 7), 0, (24, 70), (2, 6), '#5e5e50', .45); weep(p, (3, w - 3), 0, (16, 50), (2, 4), strength=.5)
            if side == 'east': split(p, 12, 104, (280, 330, 40, 160), 40, 3)
        return on

    def small(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            p.lay(tone(blue), 1, .5)
            p.lay(tone('#d2cebf'), worn(p, letters(p, '2F', c - 8, 5, 21, fat=.3), .06, side), .62)
            p.lay(tone('#d2cebf'), area(p, ((c + 14, 6), (c + 21, 15), (c + 16.4, 15), (c + 16.4, 26), (c + 11.6, 26), (c + 11.6, 15), (c + 7, 15))), .6)
            bleach(p, .34, 'left'); dregs(p, 6, .5)
            if side == 'west': gone(p, ((-2, 16), (7, 18), (10, 26), (18, 28), (16, h + 2), (-2, h + 2)))
        return on
    rim = .7
    for y0, y1, z0, z1, on, turn in ((15.6, 46.4, 1.4, 13, big, 0), (4.4, 12.6, 1.4, 13, small, 7)):
        with s.turned(('x', turn, (8, 12.6, 12.4))):
            for lo, hi, skip in (((5.6, y1 - rim, z0), (10.4, y1, z1), ()), ((5.6, y0, z0), (10.4, y0 + rim, z1), ()), ((5.6, y0 + rim, z0), (10.4, y1 - rim, z0 + rim), ('up', 'down')), ((5.6, y0 + rim, z1 - rim), (10.4, y1 - rim, z1), ('up', 'down'))): s.box(lo, hi, 'zinc', skip=skip)
            for side, x in (('west', 5.9), ('east', 9.8)):
                s.box((x, y0 + rim, z0 + rim), (x + .3, y1 - rim, z1 - rim), 'acrylic:#c8c5b4', only=(side,), on={side: on(side)}, detail=2, hollow=True, name=side)
            if turn: s.box((7.6, y0 + rim, z0 + rim), (8.4, y1 - rim, z1 - rim), 'inside', only=('west', 'east')); lamp(s, (6.95, y0 + 2.2, 2.9), (6.95, y0 + 2.2, 11), 'z', .5, .7)
    def brow(p):
        c = p.w / 2
        p.lay(tone(blue), p.box(2, 0, p.w - 2, p.h, .2) * .95, .5)
        p.lay(tone('#d2cebf'), tooth(p, c, 12, 5.6), .62)
        p.lay(tone('#d2cebf'), worn(p, letters(p, '歯科', c, 26, 13, down=True, gap=5), .05, 'brow'), .62)
        p.lay(tone('#d2cebf'), worn(p, letters(p, '予約制', c, 74, 9.6, 'g', down=True, gap=3), .08, 'brow2'), .58)
        bleach(p, .34); weep(p, (3, p.w - 4, c), 0, (24, 70), (2, 4), strength=.35); flake(p, 3, .1, 'brow', sides=(.5, 1, .5, 1.4))
    s.box((6.2, 16.8, 1.2), (9.8, 45.2, 1.5), 'tin:#c8c5b4', skip=('south',), on={'north': brow}, detail=2)
    arms(s, (20, 42), 12.8); arms(s, (11.4,), 11.8)
    s.tube([(8, 15.6, 3), (8.2, 12, 3.4)], .22, 'browned')
    k.big('blade_sign_clinic', (1, 3, 1), s, shape=[(5, 4, 1, 11, 46, 14)])


@makes('blade_sign_hotel')
def blade_sign_hotel(k):
    """An inn's: a tall lantern of paper in a timber frame under a small roof; the paper has let go at its foot."""
    s = Sign('blade_sign_hotel')
    wood = 'plank:#4c3e33'
    z0, z1, x0, x1, y0, y1 = 2, 13, 4.4, 11.6, 4, 42

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            if side != 'north':
                p.lay(INK, worn(p, brush(p, letters(p, '旅館', c, 25, 34, 'm', down=True, gap=8, fat=.35), side, .8), .03, side, 6) * .95, .3)
            else:
                p.lay(INK, worn(p, brush(p, letters(p, 'みなと', c, 34, 17.6, 'm', down=True, gap=5, fat=.3), side, .5), .03, side, 5) * .92, .32)
            p.lay('#8a7349', step(p.cloud(26, 'tea', octaves=3), .5, .95) * .3)
            tide = p.cloud(24, 'tide', octaves=3)
            p.lay('#7b6a48', step(np.abs(p.y - h * .8 + (tide - .5) * 40), 2.4, .4) * .35); p.lay('#6d6147', step(p.y, h * .74, h) * .35)
            weep(p, (8, c + 7), 0, (30, 90), (3, 7), '#6b5d40', .35)
            hole = None
            if side == 'west': hole = area(p, ((-2, 112), (6, 109), (9, 118), (16, 121), (13, 130), (23, 133), (20, h + 2), (-2, h + 2)))
            if side == 'north': hole = area(p, ((w + 2, 116), (w - 6, 112), (w - 9, 122), (w - 15, 126), (w - 11, h + 2), (w + 2, h + 2)))
            if side == 'east': hole = area(p, ((28, 60), (36, 57), (34, 66), (39, 75), (31, 72)))
            p.lift(np.clip(grow(hole, .7) - hole, 0, 1) * .1); p.cut(hole)
        return on
    for x in (x0, x1 - 1.3):
        for z in (z0, z1 - 1.3): s.box((x, y0 - 1.4, z), (x + 1.3, y1, z + 1.3), wood, skip=())
    for y in (y0, y0 + 10.2, y1 - 1.2):
        for lo, hi in (((x0 + .2, y, z0 + 1.3), (x0 + 1.1, y + 1.1, z1 - 1.3)), ((x1 - 1.1, y, z0 + 1.3), (x1 - .2, y + 1.1, z1 - 1.3)), ((x0 + 1.3, y, z0 + .2), (x1 - 1.3, y + 1.1, z0 + 1.1)), ((x0 + 1.3, y, z1 - 1.1), (x1 - 1.3, y + 1.1, z1 - .2))): s.box(lo, hi, wood)
    P = 'washi:#c4b083'
    s.box((x0 + .6, y0 + .4, z0 + .6), (x1 - .6, y1 - .4, z1 - .6), P, only=('west', 'east', 'north', 'south'), on={q: face(q) for q in ('west', 'east', 'north')}, detail=2, hollow=True, name='paper')
    for x, q in ((x0 + .9, 'east'), (x1 - .9, 'west')): s.box((x, y0 + .4, z0 + 1), (x, y0 + 14, z1 - 1), 'washi:#8c7d5c', only=(q,), hollow=True)      # what one sees through the hole
    s.box((x0 + 1.2, y0 + 14, z0 + 1.4), (x1 - 1.2, y1 - .6, z1 - 1.4), 'iron', only=()); s.box((x0 + .4, y0 + .1, z0 + .4), (x1 - .4, y0 + .5, z1 - .4), wood, only=('up', 'down'))
    s.cyl('y', (8, 7.4), .5, y0 + .5, y0 + 5, 'browned', sides=5); s.cyl('y', (8, 7.4), 1.1, y0 + 5, y0 + 7.8, 'plastic:#a9a48f', sides=6, r2=.8)
    s.box((3.4, y1, 1), (12.6, y1 + .9, 14), wood)
    for sx in (-1, 1):
        with s.turned(('z', sx * -27, (8, y1 + 3.6, 7.5))):
            a, b = (8, 14.6) if sx > 0 else (1.4, 8)
            s.box((a, y1 + 3.1, -.2 - .06 * sx), (b, y1 + 3.6, 15 + .06 * sx), 'tin:#5d6a66', skip=() if sx > 0 else (), on={'up': lambda p: (flake(p, 4, .4, 'roof'), mossy(p, .2, 'foot'))})
    s.box((7.2, y1 + 3.2, -.5), (8.8, y1 + 4.3, 15.2), 'tin:#5d6a66')
    for z in (.8, 13.4): s.box((5.6, y1 + .9, z), (10.4, y1 + 2.4, z + .6), wood)
    arms(s, (10, 34), 12.8, .8)
    k.big('blade_sign_hotel', (1, 3, 1), s, shape=[(4, 3, 1, 12, 45, 14)])


@makes('blade_sign_pachinko')
def blade_sign_pachinko(k):
    """A pinball parlour's: loud once. A red arrow of tin with bulbs all round it, a ball on top, most bulbs gone."""
    s = Sign('blade_sign_pachinko')
    z0, z1 = .6, 13.8
    zc = (z0 + z1) / 2
    red, gold = '#8f4a3e', '#998456'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            top = lambda y: (39.6 - y) * K
            rim = np.clip(p.box(0, 0, w, h) - (p.box(8, 8, w - 8, top(9.4), .3) + area(p, ((8, top(9.6)), (w - 8, top(9.6)), (w - 8, top(8)), (c, top(3.4)), (8, top(8))))), 0, 1)
            p.lay(tone(gold), rim * .97, .5)
            p.lift(-np.clip(p.shift(1 - rim, -1, -1) - (1 - rim), 0, 1) * .08)
            m = letters(p, 'パチンコ', c, 11.4, 28.4, down=True, gap=-.5, fat=.6)
            p.lay('#472522', np.clip(grow(m, 1.2) + p.shift(grow(m, 1), 1.6, 1.6), 0, 1) * .85)
            p.lay(tone('#d0c08a'), worn(p, m, .05, side), .6)
            r = p.rng('bulbs', side)
            pts = [(4, y) for y in np.arange(4, top(8.6), 8.05)] + [(w - 4, y) for y in np.arange(4, top(8.6), 8.05)] + [(x, 4) for x in np.linspace(12, w - 12, 5)] + [(c + d * q, top(3.2) + 4.4 - q * .72) for d in (-1, 1) for q in (8, 16)] + [(c, top(2) - 1)]
            for x, y in pts:
                p.lift(-p.disc(x, y, 2.9, .5) * .12)
                if r.random() < .42: p.lay('#d8cda6', p.disc(x, y, 2.2, .5)); p.lift(p.disc(x - .7, y - .7, .9) * .12 - p.disc(x + .9, y + 1, 1) * .1)
                else: p.lay('#2c2623', p.disc(x, y, 1.8, .5) * .9); p.lay('#8a7a55', p.disc(x, y, .7, .4) * .7)
            bleach(p, .36, 'left' if side == 'west' else 'right')
            flake(p, 8, .3, side, [(c, top(20), 8)], sides=(1, 1, 1, 0))
            weep(p, (4, 11, c - 7, c + 9, w - 10, w - 4), 6, (30, 90), (2, 5), strength=.5)
        return on
    outline = [(z0, 39.6), (z0, 6.8), (zc, 1), (z1, 6.8), (z1, 39.6)]
    s.plate(outline, 5.8, 10.2, f'tin:{red}', f'tin:{gold}', front=face('west'), back=face('east'), behind=f'tin:{red}', axis='x')

    def ball(side):
        def on(p):
            c = p.w / 2
            p.lay(tone(gold), 1, .5)
            star = area(p, [(c + (c - 5) * (1 if i % 2 == 0 else .42) * math.sin(i * math.pi / 5), c - (c - 5) * (1 if i % 2 == 0 else .42) * math.cos(i * math.pi / 5)) for i in range(10)])
            p.lay(tone(red), np.clip(p.disc(c, c, c - 1.4) - p.disc(c, c, c - 3), 0, 1), .45); p.lay(tone(red), worn(p, star, .08, side), .48)
            bleach(p, .3); flake(p, 6, .34, side, sides='round'); weep(p, (c - 6, c + 5), 4, (10, 26), (2, 4), strength=.5)
        return on
    def brow(p):
        c = p.w / 2
        r = p.rng('brow')
        p.lay(tone(red), p.box(3, 3, p.w - 3, p.h - 3, .3) * .96, .48)
        for y in np.arange(9, p.h - 6, 9.4):
            if r.random() < .45: p.lay('#d8cda6', p.disc(c, y, 2.4, .5)); p.lift(p.disc(c - .7, y - .7, .9) * .12 - p.disc(c + .9, y + 1, 1) * .1)
            else: p.lay('#2c2623', p.disc(c, y, 2, .5) * .9); p.lay('#8a7a55', p.disc(c, y, .8, .4) * .7)
        bleach(p, .34); flake(p, 6, .42, 'brow'); weep(p, (4, c + 1, p.w - 5), 4, (24, 80), (2, 5), strength=.55)
    s.box((5.9, 7, z0 - .2), (10.1, 39.4, z0 + .1), f'tin:{gold}', skip=('south',), on={'north': brow}, detail=2)
    s.plate(ring(zc, 42.4, 5, 12), 6.6, 9.4, f'tin:{gold}', f'tin:{gold}', front=ball('west'), back=ball('east'), behind=f'tin:{gold}', axis='x')
    arms(s, (12, 33), z1 - .2, .8, stay=38.8, reach=5)
    s.tube([(7, 8, 12.4), (6.4, 5.6, 13.6), (7, 4.4, 15), (7.6, 8, 15.9)], .22, 'rubber', sides=3, ends=False)
    k.big('blade_sign_pachinko', (1, 3, 1), s, shape=[(5, 1, 1, 11, 47, 14)])


# --- By the road --------------------------------------------------------------------------------------------------


def case(s: Sign, colour: str, face, y0: float = 3.2, y1: float = 46, z0: float = 1.2, z1: float = 13.2, rim: float = .7, frame_: str = 'zinc') -> None:
    """A lamp box that stands out from a wall: four rails, a sheet of plastic to either side ({@code face(side)} is its painter), a dead tube on
    the tray between them."""
    for lo, hi, skip in (((5.5, y1 - rim, z0), (10.5, y1, z1), ()), ((5.5, y0, z0), (10.5, y0 + rim, z1), ()), ((5.5, y0 + rim, z0), (10.5, y1 - rim, z0 + rim), ('up', 'down')), ((5.5, y0 + rim, z1 - rim), (10.5, y1 - rim, z1), ('up', 'down'))): s.box(lo, hi, frame_, skip=skip)
    for side, x in (('west', 5.8), ('east', 9.9)):
        s.box((x, y0 + rim, z0 + rim), (x + .3, y1 - rim, z1 - rim), f'acrylic:{colour}', only=(side,), on={side: face(side)}, detail=2, hollow=True, name=side)
    s.box((7.6, y0 + rim, z0 + rim), (8.4, y1 - rim, z1 - rim), 'inside', only=('west', 'east')); lamp(s, (6.8, y0 + 3, 4), (6.8, y0 + 20, 4), 'y', .5, .7)


def _blade(k, id: str, colour: str, says: str, small: str, ink: str = '#d2cebf', frame_: str = 'zinc', band: str | None = None, hurt: str = '', face_: str = 'k', size: float = 34, gap: float = 2) -> None:
    """A plain lamp box off a wall, its trade down both sides, a smaller word under it. {@code hurt}: what became of it: 'low' has
    lost the foot of its plastic, 'split' is cracked across, '' only bleached."""
    s = Sign(id)
    z0, z1, y0, y1 = 1.2, 13.2, 3.2, 46

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            p.lay(tone(colour), 1, np.clip(.5 + (p.cloud(30, 'b', octaves=2) - .5) * .3, 0, 1))
            if band: p.lay(tone(band), p.box(0, h - 38, w, h, .2) * .95, .5)
            p.lay(tone(ink), p.box(3, 3, w - 3, h - 3, .5) - p.box(4.4, 4.4, w - 4.4, h - 4.4, .5), .5)
            p.lay(tone(ink), worn(p, letters(p, says, c, 9, size, face_, soft=.5, down=True, gap=gap, fat=.2), .06, side), .62)
            p.lay(tone(ink), worn(p, letters(p, small, c, h - 33, 13, 'g', down=len(small) < 3, gap=1, fit=w - 8), .06, side + 'b'), .6)
            out = side == 'west'
            bleach(p, .42, 'left' if out else 'right'); dregs(p, 11, .6)
            weep(p, (7, c + 3, w - 8), 0, (30, 80), (2, 6), '#4e4b42', .42)
            f = (lambda x: x) if out else (lambda x: w - x)
            if hurt == 'low' and out: split(p, 15, h - 44, (300, 350, 25), 36, side); gone(p, ((-2, h - 50), (8, h - 45), (12, h - 32), (21, h - 26), (17, h - 15), (26, h - 8), (24, h + 2), (-2, h + 2)))
            elif hurt == 'split': split(p, f(12), h * .42, (10, 60, 130, 200, 320), 46, side)
            elif hurt == 'low': split(p, 30, h - 30, (200, 260, 320), 30, side)
        return on
    case(s, colour, face, frame_=frame_)

    def brow(p):
        p.lay(tone(ink), worn(p, letters(p, says, p.w / 2, 8, 12.4, face_, down=True, gap=max(2, gap)), .05, 'brow'), .62)
        bleach(p, .34); weep(p, (3, p.w - 4), 0, (24, 70), (2, 4), strength=.35); flake(p, 3, .14, 'brow', sides=(.5, 1, .5, 1.4))
    s.box((6.2, y0 + 2, z0 - .2), (9.8, y1 - 2, z0 + .1), f'tin:{colour}', skip=('south',), on={'north': brow}, detail=2)
    arms(s, (12, 38), z1 - .3, stay=y1 - 2.4, reach=6)
    k.big(id, (1, 3, 1), s, shape=[(5, 3, 1, 11, 46, 14)])


@makes('blade_sign_cleaning')
def blade_sign_cleaning(k): _blade(k, 'blade_sign_cleaning', '#5f8a8a', 'クリーニング', '早い', band='#8d5a4c', hurt='split', size=20.5, gap=1)


@makes('blade_sign_izakaya')
def blade_sign_izakaya(k): _blade(k, 'blade_sign_izakaya', '#8f4b40', '居酒屋', 'よし乃', ink='#d8c9a4', frame_='browned', hurt='low', face_='m', size=36, gap=4)


@makes('blade_sign_pharmacy')
def blade_sign_pharmacy(k): _blade(k, 'blade_sign_pharmacy', '#bdbba8', 'くすり', '処方箋', ink='#40715a', hurt='split', size=35, gap=5)


@makes('blade_sign_books')
def blade_sign_books(k): _blade(k, 'blade_sign_books', '#b09a5e', '本・文具', '汐見堂', ink='#3a3f45', hurt='low', size=28, gap=2)


@makes('koban_sign')
def koban_sign(k):
    """The board over a police box: white plastic, 交番 and KOBAN in black, a thin red line under it."""
    s = Sign('koban_sign')

    def face(p):
        w, h = p.w, p.h
        p.lay(INK, worn(p, letters(p, '交番', w * .32, 5, 41, 'k', gap=8), .04, 'a'), .4)
        p.lay(INK, worn(p, letters(p, 'KOBAN', w * .74, 19, 19, 'g', gap=2), .05, 'b'), .4)
        p.lay(tone('#8d4438'), p.box(4, h - 4.6, w - 4, h - 2.4, .2) * .9, .5)
        bleach(p, .22, 'right'); dregs(p, 6, .5); seam(p, w / 2, 0, w / 2, h, .9, .16)
        weep(p, (26, 70, 118, 166), 0, (10, 36), (2, 5), strength=.45)
        split(p, 170, 8, (120, 160, 210), 26, 4)
    lampbox(s, .4, 1.4, 47.6, 15, 11.4, 15.8, face, 'acrylic:#cfcdbf')
    k.big('koban_sign', (3, 1, 1), s, shape=[(0, 1, 11, 48, 15, 16)])


def _advert(k, id: str, wide: int, high: int, paint_, left: float = .7) -> None:
    """Paint on a bare house side: only what is {@code left} of it, so that the wall shows through and round it."""
    p = Paint(wide, high, 'advert', id)
    paint_(p)
    lost = p.cloud(26, 'lost', id, octaves=5, rough=.62) * .75 + p.cloud(5, 'fleck', id, octaves=3) * .3
    q = np.quantile(lost, left)
    p.cut((lost > q) * 1.0)
    k.picture(f'textures/block/{id}.png', p)
    tex, u, v = f'{k.ns}:block/{id}', 16 / wide, 16 / high
    part = lambda x, y: {'elements': [{'from': [0, 0, 15.85], 'to': [16, 16, 15.95], 'faces': {'north': {'uv': [round(n, 4) for n in ((wide - 1 - x) * u, (high - 1 - y) * v, (wide - x) * u, (high - y) * v)], 'texture': '#all'}}}]}
    for x in range(wide):
        for y in range(high): k.json(f'models/block/{id}/part_{x + wide * y}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout_mipped', 'textures': {'particle': tex, 'all': tex}, **part(x, y)})
    k.state(id, {f'part={n}': f'{id}/part_{n}' for n in range(wide * high)})
    k.shape(id, [])
    k.flat_item(id, f'block/{id}')
    k.show(id, *[(f'{id}[facing=north,part={x + wide * y}]', x, y, 0) for x in range(wide) for y in range(high)], *[('town_plaster_white', x, y, 1) for x in range(wide) for y in range(high)])


@makes('wall_advert_soy')
def wall_advert_soy(k):
    """A soy sauce maker's, brown ground, cream letters, as tall as a floor."""
    def paint_(p):
        w, h = p.w, p.h
        p.fill(tone('#6f4a3a'), .5); p.lift((p.cloud(30, 'b', octaves=3) - .5) * .1)
        p.lay(tone('#b7a98a'), p.box(3, 3, w - 3, h - 3, .6) - p.box(5.4, 5.4, w - 5.4, h - 5.4, .6), .5)
        p.lay(tone('#b7a98a'), letters(p, '汐見', w / 2, 9, 40, 'm', gap=4, fit=w - 26), .6)
        p.lay(tone('#b7a98a'), letters(p, '醤油', w / 2, 54, 56, 'k', gap=4, fit=w - 20), .6)
        p.lay(tone('#a55a45'), p.disc(w / 2, h - 27, 17, .5), .5); p.lay(tone('#b7a98a'), letters(p, '○上', w / 2, h - 38, 21, 'm', gap=0, fit=30), .6)
        bleach(p, .5, 'left')
    _advert(k, 'wall_advert_soy', 4, 5, paint_)


@makes('wall_advert_ramune')
def wall_advert_ramune(k):
    """A soft drink's: blue ground, white letters on the slant, a bottle at its left."""
    def paint_(p):
        w, h = p.w, p.h
        p.fill(tone('#5c7f8a'), .5); p.lift((p.cloud(30, 'b', octaves=3) - .5) * .1)
        bottle = area(p, ((18, 12), (24, 12), (24, 24), (29, 34), (29, h - 12), (13, h - 12), (13, 34), (18, 24)))
        p.lay(tone('#b9bba9'), bottle, .6); p.lay(tone('#87a49b'), area(p, ((14.6, 48), (27.4, 48), (27.4, h - 14), (14.6, h - 14))), .5)
        p.lay(tone('#b9bba9'), letters(p, 'ラムネ', w * .6, 14, 44, 'k', lean=.18, fit=w - 54), .6)
        p.lay(tone('#b98a5c'), letters(p, '冷えてます', w * .6, h - 29, 17, 'k', fit=w - 62), .6)
        bleach(p, .5, 'right')
    _advert(k, 'wall_advert_ramune', 5, 3, paint_)


NOBORI = (('#8f4a40', '営業中', '#cfc7b2'), ('#4f6f7d', '大売出し', '#cfcab8'), ('#a8935a', 'ラーメン', '#7c3d33'))


@makes('nobori')
def nobori(k):
    """A banner on a pole in a block of concrete: faded cloth, its foot in rags; three things one could say."""
    k.big('nobori', (1, 2, 1), None, states={f'text={i}': _nobori(i, *n) for i, n in enumerate(NOBORI)}, shape=[])


def _nobori(i: int, colour: str, says: str, ink: str) -> Sign:
    s = Sign('nobori')
    s.box((5.4, 0, 6.4), (10.4, 2, 11.4), 'concrete')
    s.tube([(6.2, 1.6, 8.8), (6.0, 16, 8.9), (5.2 + i * .3, 31, 9.4)], .34, 'plastic:white', sides=5)
    s.tube([(5.3 + i * .3, 30.4, 9.4), (13.6, 30.0 - i * .5, 8.6)], .26, 'plastic:white', sides=4)

    def cloth(p):
        w, h = p.w, p.h
        p.fill(tone(colour), .5); p.lift((p.cloud(16, 'slack', i, octaves=3, stretch=2.4) - .5) * .12)
        for y in (.08, .92): p.lay(tone(ink), p.box(0, h * y - 1, w, h * y + 1, .3) * .7, .5)
        p.lay(tone(ink), worn(p, letters(p, says, w / 2, h * .11, min(24, h * .74 / len(says) - 1), 'k', down=True, gap=1.4), .08, i), .6)
        bleach(p, .5, 'top'); weep(p, (6, w - 7), 0, (30, 80), (2, 5), '#55513f', .4)
        rag = h * (.86 + .04 * i) + (p.cloud(5, 'rag', i, octaves=3) - .5) * h * .3
        p.cut((p.y > rag) * 1.0)
    a, b, d = (13.4, 29.5, 8.6), (13.2, 5.0, 7.2 + i * .5), (6.2, 29.5, 9.2)
    s.quad([a, b, tuple(np.array(b) + d - np.array(a)), d], f'awn:{colour}', on=cloth, both=True, detail=2)
    return s


def post(s: Sign, top: float = 31.4, r: float = .62, seed='post', coat: str = 'zinc') -> None:
    """A sign's pipe in its footing, a cap on it, weeds at its foot."""
    s.cyl('y', (8, 8), 2.6, 0, .7, 'concrete', sides=8, name='footing')
    s.cyl('y', (8, 8), r, .7, top, coat, sides=6, caps=(False, False), name='pipe', on=lambda p: weep(p, (1,), p.h * .12, (10, 30), (1, 2)))
    s.cyl('y', (8, 8), r + .18, top, top + .5, 'rubber', sides=6, caps=(False, True), name='cap')


def clamps(s: Sign, *ys, wide: float = 2.6) -> None:
    for y in ys: s.box((8 - wide, y - .45, 7.05), (8 + wide, y + .45, 7.4), 'zinc', skip=('north',)); s.box((7.1, y - .5, 7.4), (8.9, y + .5, 8.9), 'browned', skip=('north',))


def rear(p):
    """The back of a road sign: bare sheet, a maker's sticker."""
    p.lift((p.cloud(18, 'b', octaves=3) - .5) * .06); weep(p, (p.w * .4, p.w * .56), p.h * .3, (8, 26), (2, 4), strength=.5)
    label(p, p.w * .58, p.h * .56, p.w * .74, p.h * .68, '#a9a890', '#4b4b45', 3)


@makes('road_sign')
def road_sign(k):
    """Signs on a pipe, two blocks high: each has met something else."""
    looks = {}
    Z = (6.7, 7.05)
    white, red, blue = tone('#c9c7ba'), tone('#97453b'), tone('#48657f')

    # stop: a triangle on its point
    s = Sign('road_sign_stop', ground=True); post(s, 31)
    def stop(p):
        w, h = p.w, p.h
        p.lay(white, 1 - area(p, ((6.4, 3.4), (w - 6.4, 3.4), (w / 2 + .6, h - 6), (w / 2 - .6, h - 6))), .58)
        p.lay(white, letters(p, '止まれ', w / 2, 8.6, 13, 'k', fit=33), .64)
        bleach(p, .3); c = w / 2
        flake(p, 4, .2, 'stop', [(c, 6, 8), (c, h * .55, 6)], sides=(.4, 1, .4, 0)); bolt(p, c, 6, 1.4, '#77736a'); bolt(p, c, h * .55, 1.4, '#77736a')
        weep(p, (c, c - 2), 6, (12, 26), (2, 4), strength=.6)
    with s.turned(('y', 5, (8, 0, 8)), ('x', -3, (8, 20, 8))):
        s.plate([(.9, 30.6), (8 - .6, 18.6), (8 + .6, 18.6), (15.1, 30.6), (14.5, 31.2), (1.5, 31.2)][::-1], *Z, 'tin:#97453b', 'zinc', front=stop, back=rear); clamps(s, 29.6, 24.4)
    tufts(s, 9.8, 6.6, 9, 7.4, 15, 'stop')
    looks['kind=stop'] = s

    # speed: thirty; its pipe has been driven into
    s = Sign('road_sign_speed', ground=True)
    with s.turned(('z', 6, (8, 0, 8)), ('x', 3, (8, 0, 8))): post(s, 31.2)
    def speed(p):
        c = p.w / 2
        p.lay(red, p.disc(c, c, c - .8, .4), .5); p.lay(white, p.disc(c, c, c - 6.4, .4), .6)
        p.lay(tone('#3f5872'), letters(p, '30', c, c - 13.6, 27, 'k', squeeze=.96), .42)
        bleach(p, .3); flake(p, 5, .3, 'speed', [(c, 5, 7), (c, p.h - 5, 9), (c - 17, c + 11, 8)], sides='round'); bolt(p, c, 7.4, 1.4, '#77736a'); bolt(p, c, p.h - 7.4, 1.4, '#77736a')
        weep(p, (c, c + 2), 7, (12, 34), (2, 4), strength=.6); dent(p, c + 9, c + 8, 8, .1)
    with s.turned(('z', 6, (8, 0, 8)), ('x', 3, (8, 0, 8))): s.plate(ring(8, 25, 5.8), *Z, 'tin:#c9c7ba', 'zinc', front=speed, back=rear); clamps(s, 28, 22)
    tufts(s, 6.2, 9.4, 9.6, 6.4, 60, 'speed', .3, SEDGE); tufts(s, 10.4, 7, 7, 9, 5, 'speed2', .22, SEDGE)
    looks['kind=speed'] = s

    # no parking, with a plate for from here on
    s = Sign('road_sign_no_parking', ground=True); post(s, 31.2)
    def park(p):
        c = p.w / 2
        p.lay(red, p.disc(c, c, c - .8, .4), .5); p.lay(blue, p.disc(c, c, c - 6, .4), .5)
        p.lay(red, line(p, ((c - 15, c - 15), (c + 15, c + 15)), 4.6) * p.disc(c, c, c - 4), .5)
        bleach(p, .42, 'right'); flake(p, 6, .4, 'park', [(c, 5, 9), (c, p.h - 5, 11), (c + 17, c - 8, 9)], sides='round'); bolt(p, c, 7.4, 1.4, '#77736a'); bolt(p, c, p.h - 7.4, 1.4, '#77736a')
        weep(p, (c - 3, c, c + 15), 7, (14, 36), (2, 5), strength=.65)
    def here(p):
        w, h = p.w, p.h
        p.lay(red, p.box(1.4, 1.4, w - 1.4, h - 1.4, .3) - p.box(2.8, 2.8, w - 2.8, h - 2.8, .3), .5)
        p.lay(red, area(p, ((5, h / 2), (13, 4), (13, h / 2 - 2.2), (w - 13, h / 2 - 2.2), (w - 13, 4), (w - 5, h / 2), (w - 13, h - 4), (w - 13, h / 2 + 2.2), (13, h / 2 + 2.2), (13, h - 4))) * .95, .5)
        bleach(p, .2); flake(p, 5, .3, 'here')
    s.plate(ring(8, 25.2, 5.8), *Z, 'tin:#c9c7ba', 'zinc', front=park, back=rear); clamps(s, 28.2, 22.2)
    with s.turned(('z', -13, (12, 18, 8))): s.box((2.6, 14.6, 6.7), (13.4, 18.4, 7.05), {'north': 'tin:#c9c7ba', 'all': 'zinc'}, on={'north': here}, detail=2)
    clamps(s, 16.6, wide=1.4); climb(s, 8, 8, 13.4, 6, 24, 'park'); tufts(s, 9.8, 9.4, 8, 5.4, 80, 'park')
    looks['kind=no_parking'] = s

    # a crossing: the blue house with somebody walking
    s = Sign('road_sign_crossing', ground=True); post(s, 31.4)
    house = [(8, 31.4), (14.2, 26.6), (14.2, 18.6), (1.8, 18.6), (1.8, 26.6)]
    def walk(p):
        w, h, c = p.w, p.h, p.w / 2
        p.lay(white, area(p, ((c, 7.4), (w - 5.4, h - 6), (5.4, h - 6))), .62)
        ink = lambda m: p.lay('#2e3336', m * .95)
        ink(p.disc(c - .4, 18, 2.7, .4)); ink(area(p, ((c - 2.4, 21), (c + 2.2, 21), (c + 2.4, 31), (c - 2.2, 31))))
        for q in (((c - .6, 30), (c - 3.6, 36), (c - 6.6, 41)), ((c + .8, 30), (c + 4, 35.4), (c + 4.4, 41)), ((c - 1.4, 22.4), (c - 5, 26), (c - 5.4, 30)), ((c + 1.4, 22.4), (c + 4.6, 26.4), (c + 8, 26.6))): ink(line(p, q, 2.4))
        for x in (-11.4, -5.6, .2, 6, 11.6): ink(p.box(c + x - 1.2, h - 9.4, c + x + 1.4, h - 7, .2))
        bleach(p, .3, 'left'); flake(p, 5, .24, 'walk', [(c, 9, 6), (c, h - 4, 8)], sides=(1, 0, .6, 1)); bolt(p, c, 5, 1.4, '#77736a'); bolt(p, c, h - 3.4, 1.4, '#77736a'); weep(p, (c, 9, w - 9), 5, (12, 34), (2, 4), strength=.5)
    s.plate(house, *Z, 'tin:#48657f', 'zinc', front=walk, back=rear); clamps(s, 29, 20.4)
    climb(s, 8, 8, 18.2, 7.4, 40, 'walk'); tufts(s, 6.6, 8.8, 9, 6.4, 30, 'walk')
    looks['kind=crossing'] = s

    # one way: an arrow, hanging from its one good clamp
    s = Sign('road_sign_one_way', ground=True); post(s, 29)
    def one(p):
        w, h = p.w, p.h
        p.lay(white, p.box(1.6, 1.6, w - 1.6, h - 1.6, 1) - p.box(3, 3, w - 3, h - 3, 1), .55)
        p.lay(white, area(p, ((5.4, 6), (w - 17, 6), (w - 17, 4), (w - 5, h / 2), (w - 17, h - 4), (w - 17, h - 6), (5.4, h - 6))), .62)
        p.lay(tone('#3f5872'), letters(p, '一方通行', 25.6, h / 2 - 5.6, 11.4, 'g', fit=37), .3)
        bleach(p, .3, 'right'); flake(p, 6, .3, 'one', [(w / 2, 2, 6), (w / 2, h - 1, 6)]); weep(p, (8, w - 12), 4, (8, 20), (2, 4), strength=.5)
    with s.turned(('z', 9, (8, 26, 7))): s.box((.2, 22.2, 6.7), (15.8, 28.6, 7.05), {'north': 'tin:#48657f', 'south': 'zinc', 'all': 'zinc'}, on={'north': one, 'south': rear}, detail=2)
    clamps(s, 26.6, wide=2); s.box((7.1, 23.6, 7.4), (8.9, 24.4, 8.9), 'browned')
    tufts(s, 8.6, 6.8, 8.4, 6.2, 40, 'one', .5, SEDGE)
    looks['kind=one_way'] = s
    k.states('road_sign', looks, shape=[(7, 0, 7, 9, 16, 9)])


def _notice(p):
    """A sheet of print, sodden and torn off at the foot."""
    for i, y in enumerate(np.arange(2.4, p.h - 4, 2)): p.lay('#5c5b52', p.box(2, y, p.w - 2 - (i * 5) % 4, y + .8, .2) * .5)
    p.lay('#8c7d55', step(p.y + (p.cloud(6, 'tide', octaves=2) - .5) * 7, p.h * .5, p.h * .9) * .45)
    p.cut(area(p, ((-1, p.h + 1), (-1, p.h - 4), (4, p.h - 2), (7, p.h - 5), (p.w - 2, p.h - 1), (p.w + 1, p.h - 4), (p.w + 1, p.h + 1))))


@makes('bus_stop_sign')
def bus_stop_sign(k):
    """A country bus stop: a round plate on a pipe set in a lump of concrete, the timetable under it."""
    s = Sign('bus_stop_sign', ground=True)
    s.cyl('y', (8, 8), 5.4, 0, 1.6, 'concrete', sides=10, r2=4.9, name='foot'); s.cyl('y', (8, 8), 3, 1.6, 2.6, 'concrete', sides=8, r2=1.6, caps=(False, True), name='neck')
    s.cyl('y', (8, 8), .75, 2.6, 31, 'paint:#5f7a72', sides=6, caps=(False, True), name='pipe', on=lambda p: weep(p, (1,), 20, (10, 40), (1, 2)))
    green, white = tone('#4f7468'), tone('#c8c4b2')

    def disc(seed):
        def on(p):
            c = p.w / 2
            p.lay(green, 1, .5); p.lay(white, p.disc(c, c, c - 3.4, .4), .58)
            p.lay(tone('#9a4a3d'), p.box(-9, c - 6.6, p.w + 9, c + 9.4, .3) * .97, .5)
            p.lay(white, letters(p, '日ノ出町', c, c - 5, 13, 'k', fit=43), .64)
            p.lay(green, letters(p, 'バス停', c, 7.4, 10.4, 'k', fit=28), .4)
            p.lay(green, p.box(c - 7, c + 11, c + 7, c + 18.6, 1) + p.disc(c - 4, c + 18.8, 1.7) + p.disc(c + 4, c + 18.8, 1.7), .36)
            p.lay(white, p.box(c - 5.4, c + 12.4, c + 5.4, c + 15, .2), .55)
            bleach(p, .34, 'left'); flake(p, 5, .3, seed, [(c, 1, 7), (c, p.h - 1, 7), (c - 23, c + 12, 7)], sides='round'); weep(p, (c - 21, c + 20), 9, (8, 26), (2, 5), strength=.5)
        return on
    s.plate(ring(8, 25.6, 6.1, 16), 7, 7.35, 'tin:#4f7468', 'zinc', front=disc('a'), solid=False); s.plate(ring(8, 25.6, 6.1, 16), 8.65, 9, 'tin:#4f7468', 'zinc', front=None, back=disc('b'), behind='tin:#4f7468', solid=False)

    def times(p):
        w, h = p.w, p.h
        p.lay(tone('#c6bfa4'), p.box(3, 3, w - 3, h - 3, .3), .6, of='paper')
        p.lay(green, p.box(3, 3, w - 3, 14, .3), .3)
        r = p.rng('times')
        for y in np.arange(15.4, h - 5, 3.6):
            p.lay('#4b4b45', p.box(5, y, 7.4, y + 1.6, .2) * .8); p.lay('#6b6a60', p.box(8.6, y - 1, 9, y + 2.6, .1) * .6)
            for x in np.arange(10.4, 10.4 + (w - 16) * (.25 + .75 * r.random()), 4): p.lay('#6b6a60', p.box(x, y + .1, x + 2.4, y + 1.5, .3) * .65)
        p.lay('#8c7d55', step(p.cloud(16, 'damp', octaves=3), .55, .7) * .4)
        p.lift(step(np.abs(p.x + p.y * .6 - 34), 5, 3) * .05 * step(p.y, 14, 15)); split(p, w * .7, h * .66, (20, 130, 215, 320), 24, 1)
        p.lay(tone('#d2cebd'), letters(p, '時刻表', w / 2, 2.9, 10.6, 'k', fit=33), .66)
        p.lift(-np.clip(p.box(3, 3, w - 3, h - 3, .1) - p.shift(p.box(3, 3, w - 3, h - 3, .1), 1, 1), 0, 1) * .14)
    s.box((2.6, 6.4, 6.6), (13.4, 18, 7.2), {'north': 'zinc', 'all': 'zinc'}, on={'north': times, 'south': rear}, detail=2)
    for y in (8, 15.6): s.box((7, y, 7.2), (9, y + 1, 9), 'browned')
    s.quad([(11.6, 7.4, 6.5), (11.4, 3.6, 5.8), (8.2, 3.8, 6.1), (8.4, 7.4, 6.5)], 'paper', both=True, detail=2, on=_notice)
    tufts(s, 12.2, 5, 8, 6.4, 20, 'bus'); tufts(s, 3.6, 11.4, 7.4, 5, 60, 'bus2', .3)
    k.prop('bus_stop_sign', s, shape=[(3, 0, 3, 13, 2, 13), (7, 2, 7, 9, 16, 9)])


@makes('standing_board')
def standing_board(k):
    """The board a shop puts out: two blackboards hinged at the top, yesterday's lunch still on them in chalk (0); the rain has had the chalk (1);
    painted, for the day the shop stayed shut (2)."""
    k.states('standing_board', {'text=0': _easel(_menu, _open), 'text=1': _easel(_washed('c'), _washed('d')), 'text=2': _easel(_shut, _washed('d'))},
             models={'text=0': 'standing_board'}, shape=[(2, 0, 3, 14, 15, 13)])


def _slate(p, seed):
    p.lift((p.cloud(20, 'wiped' + seed, octaves=3, stretch=.5) - .3) * .08)
    p.lay('#8b8c84', p.runs('rain' + seed, count=9, top=[4, 20, 40], length=(16, 44), width=(2, 6)) * .28)


def _menu(p):                                                        # painted three times as fine
    w, h, c, chalk = p.w, p.h, p.w / 2, tone('#cbc9bd')
    _slate(p, 'a')
    put = lambda m, key, tone_=chalk, t=.58: p.lay(tone_, worn(p, m, .07, key, 5) * (.96 - .3 * p.cloud(2, 'dust' + key, octaves=1)), t)
    put(letters(p, '本日の定食', c, 4, 12, 'g', fit=50), 'a', tone('#cbae6e'))
    put(line(p, ((5, 18.6), (w - 5, 18)), 1), 'line')
    put(letters(p, 'さば味噌煮', c, 21, 11.4, 'g', fit=48), 'b')
    put(letters(p, '650円', w - 6, 34, 11, 'g', anchor='right'), 'c')
    x, y = 15, 54                                                   # a bowl of rice, by a hand that was no artist's
    put(np.clip(line(p, [(x - 10 + 20 * t, y - 1.4 * math.sin(t * 3.14)) for t in np.linspace(0, 1, 8)], 1.1) + line(p, [(x - 10 * math.cos(t), y + 9 * math.sin(t)) for t in np.linspace(0, 3.14, 14)], 1.1)
                + line(p, [(x - 8 * math.cos(t), y - 1 - 7 * math.sin(t)) for t in np.linspace(.1, 3.04, 14)], 1.1) + line(p, ((x + 2, y - 5), (x + 9, y - 14)), 1.1) + line(p, ((x + 5, y - 4), (x + 13, y - 11)), 1.1), 0, 1), 'bowl', t=.5)
    put(letters(p, '有', w - 14, 47, 11, 'g'), 'd', tone('#b9776a')); put(np.clip(p.disc(w - 14, 52.6, 8.4, .4) - p.disc(w - 14, 52.6, 7.2, .4), 0, 1), 'e', tone('#b9776a'))
    p.lay('#38413d', p.runs('wash', count=5, top=2, length=(30, 70), width=(3, 7)) * .5)


def _open(p):
    _slate(p, 'b')
    p.lay(tone('#cbc9bd'), worn(p, letters(p, '営業中', p.w / 2, 8, 16, 'g', down=True, gap=1.5), .14, 'open', 6) * .8, .5)
    p.lay('#38413d', p.runs('wash', count=6, top=2, length=(30, 70), width=(4, 9)) * .6)


def _washed(seed: str):
    """Chalk after so many rains: a grey film that has run down and dried along the foot."""
    def on(p):
        _slate(p, seed)
        w, h = p.w, p.h
        p.lay('#7f8179', step(p.y + (p.cloud(12, 'tide' + seed, octaves=3) - .5) * 26, h * .5, h * .92) * .62)
        p.lay('#94958b', p.runs('chalk' + seed, count=12, top=[8, 16, 26], length=(14, 44), width=(3, 8)) * .42)
        p.lay('#54503f', step(p.y + (p.cloud(7, 'foot' + seed, octaves=3) - .5) * 9, h - 5, h) * .6)
    return on


def _shut(p) -> None:
    """No chalk: paint, that comes off in flakes."""
    w, h, c = p.w, p.h, p.w / 2
    p.lay(tone('#41574c'), 1, np.clip(.5 + (p.cloud(20, 'b', octaves=2) - .5) * .3, 0, 1))
    white = tone('#cdc8b6')
    p.lay(white, worn(p, p.box(3, 3, w - 3, h - 3, .3) - p.box(4.6, 4.6, w - 4.6, h - 4.6, .3), .14, 'line', 6), .55)
    for n, two in enumerate(('本日', '休業')): p.lay(white, worn(p, letters(p, two, c, 9 + n * 25, 23.4, 'k', fit=w - 14), .06, two, 6), .62)
    bare = p.patches(.10, 8, 'bare', edge=.04)
    p.lay(Tone('#4c463c', '#6e6657', '#8b8270', of='wood'), bare * .9, .5)
    bleach(p, .22, 'left'); weep(p, (9, c + 3, w - 8), 0, (20, 50), (2, 5), '#33403a', .4)


def _easel(menu, other) -> Sign:
    s = Sign('standing_board', ground=True)
    wood = 'plank:#7d6448'
    lean, H = 15, 15.6
    for way, face, seed in ((1, menu, 'a'), (-1, other, 'b')):
        z = 7.2 if way > 0 else 8.8
        with s.turned(('x', lean * way, (8, H, 8))):
            f = 'north' if way > 0 else 'south'
            a, b = (z - .6, z + .4) if way > 0 else (z - .4, z + .6)
            for lo, hi, skip in (((2, -.55, a), (3.3, H - .2, b), ()), ((12.7, -.55, a), (14, H - .2, b), ()), ((3.3, H - 1.5, a), (12.7, H - .2, b), ('east', 'west')), ((3.3, 1.9, a), (12.7, 3.1, b), ('east', 'west'))): s.box(lo, hi, wood, skip=skip)
            s.box((3.3, 3.1, z - .1), (12.7, H - 1.5, z + .1), 'tin:#3b4542', only=(f,), on={f: face}, detail=3); s.box((3.3, 3.1, z - .1), (12.7, H - 1.5, z + .1), 'tin:#3b4542', only=('south' if way > 0 else 'north',))
    for x in (3.6, 11.2): s.box((x, H - .5, 7.3), (x + 1.2, H + .2, 8.7), 'browned')
    s.tube([(13.4, 5, 5.4), (13.4, 3.8, 7), (13.4, 3.7, 9), (13.4, 5, 10.6)], .14, 'rust', sides=3, ends=False)
    tufts(s, 3.6, 11.4, 7, 5.4, 10, 'board')
    return s


@makes('lantern_red')
def lantern_red(k):
    """A paper lantern under the eaves: red once, faded on the side the sun had, a rib or two bare. It says where one drinks (0), nothing, only two bands
    of ink (1), or noodles (2)."""
    k.states('lantern_red', {'text=0': _lantern('酒'), 'text=1': _lantern(''), 'text=2': _lantern('ラーメン')}, models={'text=0': 'lantern_red'}, shape=[(3, 2, 3, 13, 14, 13)])


def _lantern(says: str) -> Sign:
    s = Sign('lantern_red')
    N, around = 10, 34.0
    prof = [(2.6, 2.7), (4, 4.2), (6.2, 5), (10, 5), (12.2, 4.2), (13.4, 2.7)]
    lens = [math.dist(a, b) for a, b in zip(prof, prof[1:])]
    full = board('washi:#8b4a3e', around, sum(lens) + .2, 'lantern')

    def paint_(p):
        w, h, c = p.w, p.h, p.w / 2
        if len(says) == 1:
            p.lay(INK, worn(p, brush(p, letters(p, says, c, h / 2 - 15, 30, 'm', fat=.1), 'a', .3), .02, 'a', 6) * .96, .28)
            for d in (-1, 1): p.lay(INK, worn(p, brush(p, letters(p, says, c + d * w / 2, h / 2 - 15, 30, 'm', fat=.1), 'b', .4), .06, 'b', 6) * .9, .33)
        elif says:
            for x, key in ((c, 'a'), (0, 'b'), (w, 'b')): p.lay(INK, worn(p, letters(p, says, x, h / 2 - 24, 12, 'k', down=True, squeeze=1.6, fat=.2, stand=True), .03, key, 6) * .93, .3)
        else:
            for y in (8.6, h - 8.6): p.lay(INK, worn(p, brush(p, p.box(-9, y - 1.7, w + 9, y + 1.7, .3), ('band', y), .25), .08, ('band', y), 6) * .92, .3)
        sun = .5 + .5 * np.cos((p.x / w - .82) * 2 * math.pi)
        p.lay('#b98d78', np.clip(sun - .35 + (p.cloud(20, 'sun', octaves=3) - .5) * .4, 0, 1) * .5)
        pitch = 3.4
        p.lift(np.cos(p.y / pitch * 2 * math.pi) * .035 - p.every(pitch, .7, 'y') * .09)
        p.lay('#5d4a38', step(p.y, h * .8, h) * .3 * p.cloud(12, 'damp', octaves=3)); weep(p, (w * .3, w * .62), 0, (12, 30), (2, 5), '#5b352c', .5)
        hole = area(p, ((w * .68, 14), (w * .74, 11), (w * .78, 17), (w * .84, 15), (w * .85, 28), (w * .79, 34), (w * .73, 29), (w * .69, 31), (w * .7, 22)))
        inside = np.clip(.3 + p.y / h * .5 + (p.cloud(8, 'in', octaves=2) - .5) * .3, 0, 1)
        p.lay(Tone('#2b1a17', '#43261f', '#5f3a2e'), hole, inside)
        p.lift(-np.clip(hole - p.shift(hole, .8, 1), 0, 1) * .08 + np.clip(grow(hole, .7) - hole, 0, 1) * .11)
        p.lay('#8b7450', hole * p.every(pitch, 1, 'y') * .95)
    paint_(full)
    y = sum(lens)
    for (ya, ra), (yb, rb), ln in zip(prof, prof[1:], lens):
        y -= ln
        def on(p, y=y, m=max(ra, rb)):
            i = round(p.left / p.w)
            x = ((i + 1) / N * full.w - p.w / 2) % full.w                     # the side at the middle of the board looks north
            ys = np.clip(np.arange(p.H) + round(y * K * SS), 0, full.H - 1)
            p.lab = full.lab[ys][:, (np.arange(p.W) + round(x * SS)) % full.W].copy()
        s.cyl('y', (8, 8), ra, ya, yb, 'washi:#8b4a3e', sides=N, r2=rb, on=on, caps=(False, False), detail=2, name='paper', phase=.5)
    ink = 'plank:#2f2d2b'
    s.cyl('y', (8, 8), 2.9, 1.7, 2.8, ink, sides=N, caps=(True, False), name='foot'); s.cyl('y', (8, 8), 2.9, 13.2, 14.3, ink, sides=N, caps=(False, True), name='head')
    s.tube([(5.4, 14.2, 8), (6.2, 15, 8), (8, 15.4, 8), (9.8, 15, 8), (10.6, 14.2, 8)], .16, 'browned', sides=3, ends=False)
    s.box((7.8, 15.3, 7.8), (8.2, 16, 8.2), 'browned', skip=('up',))
    s.tube([(8, 14.4, 8.2), (8.4, 15.2, 8.6), (8.3, 16, 8.4)], .14, 'rubber', sides=3, ends=False)
    s.quad([(8.5, 1.8, 8), (8.5, -.8, 8.1), (7.4, -.6, 8), (7.5, 1.8, 8)], 'cloth:#84433a', both=True)
    return s


@makes('noren')
def noren(k):
    """The curtain over a shop's door, indigo gone grey: a pair of cloths to a block on a bamboo rod, no two of
    four alike (0, where one eats); the same without a word, a pale line at the hem (1); a bath house's, a wide cloth to a block, hot water on one
    and whose door it is on the next (2 men, 3 women)."""
    k.states('noren', {'text=0': _noren('#4c5b6a', 'めし'), 'text=1': _noren('#4c5b6a', ''), 'text=2': _noren('#46617a', '男'), 'text=3': _noren('#8d5148', '女')},
             models={'text=0': 'noren'}, shape=[(0, 3, 13, 16, 15, 15)])


def _noren(colour: str, says: str) -> Sign:
    s = Sign('noren', along='x')
    dye = f'cloth:{colour}'
    H = 11.6

    def cloth(kind, seed, torn, W=7.7):
        p = board(dye, W, H, kind, seed)
        w, h, c, white = p.w, p.h, p.w / 2, tone('#c3c0b2')
        if kind == 'crest':
            y = h * .5
            m = np.clip(p.disc(c, y, 12, .4) - p.disc(c, y, 9.8, .4), 0, 1) + sum(p.disc(c + 5 * math.sin(a), y - 5 * math.cos(a), 3.4, .4) for a in np.arange(5) * 2 * math.pi / 5)
            m = np.clip(m - p.disc(c, y, 1.8, .4), 0, 1)
        elif kind == 'hem': m = p.box(-9, h - 9.6, w + 9, h - 6.4, .3)
        elif len(kind) == 1: m = letters(p, kind, c, h * .5 - (19.4 if W > 9 else 15), min(36 if kind == 'ゆ' else 33, w - 3), 'm', fat=.7)
        else: m = letters(p, kind, c, h * .5 - 20, 19, 'm', down=True, gap=2, fat=.45)
        p.lay(white, worn(p, m, .04, seed), .58)
        bleach(p, .34); p.lift(-step(np.abs(p.x - 1.4), .6, .2) * .06 - step(np.abs(p.x - w + 1.4), .6, .2) * .06)
        p.lift((p.cloud(9, 'hang', octaves=2, stretch=5) - .5) * .13)
        p.lay('#4f4a3d', step(p.y + (p.cloud(12, 'hem', octaves=3) - .5) * 14, h - 9, h) * .5)
        r = p.rng('hem')
        rag = [(-2, h + 3)] + [(x, h - 1 - 3.4 * r.random() ** 2 * (1 + torn)) for x in np.linspace(0, w, 12)] + [(w + 2, h + 3)]
        hole = area(p, rag)
        if torn == 1: hole = np.maximum(hole, area(p, ((w * .55, h + 2), (w * .5, h * .74), (w * .62, h * .66), (w * .7, h * .52), (w + 2, h * .44), (w + 2, h + 2))))
        if torn == 2: hole = np.maximum(hole, area(p, ((w * .16, h + 2), (w * .2, h * .8), (w * .15, h * .62), (w * .22, h * .68), (w * .3, h * .82), (w * .36, h + 2))))
        p.cut(hole)
        return p

    def hang(x0, full, seed, swing, W=7.7):
        r = np.random.default_rng(seed_of('noren', seed))
        n = 3 if W < 9 else 5
        z = [13.9 + 1.1 * (r.random() - .5) for _ in range(n + 1)]
        for i in range(n):                                              # three falls of cloth, each a little turned
            a, b = x0 + W - W * i / n, x0 + W - W * (i + 1) / n
            s.quad([(a, 14.4, z[i]), (a, 14.4 - H, z[i] - swing), (b, 14.4 - H, z[i + 1] - swing), (b, 14.4, z[i + 1])], dye, on=part(full, W * i / n), both=True, detail=2, name=f'fall {seed} {i}')
        for x in (x0 + 1.2, x0 + W - 2.2) if n == 3 else (x0 + 1.2, x0 + W / 2 - .5, x0 + W - 2.2): s.box((x, 14.2, 13.5), (x + 1, 15.3, 14.9), dye, skip=('down',))
    if len(says) == 1:                                                  # read from the left: hot water, then whose; both on a curtain of one block
        with s.only(east=False, west=True): hang(.15, cloth('ゆ', says, 0, 15.7), ('ゆ', says), .5, 15.7)
        with s.only(east=True): hang(.15, cloth(says, 1, 2 if says == '男' else 0, 15.7), says, .3, 15.7)
        with s.only(east=False, west=False): hang(8.15, cloth('ゆ', 2, 0), ('ゆ', 2), .5); hang(.15, cloth(says, 3, 0), (says, 3), .3)
    for n, (words, a, b) in enumerate(() if len(says) == 1 else (('めし', 0, 0), ('そば', 2, 0), ('めし', 0, 1), ('そば', 0, 2))):
        with s.only(every=('x', 4, n)):
            hang(8.15, cloth(words if says else 'hem', n, a), (words, n), .6); hang(.15, cloth('crest' if says else 'hem', n if says else n + 4, b), ('crest', n), .2)
    s.cyl('x', (14.7, 14.2), .42, 0, 16, 'timber:#8f8059', sides=6, caps=(False, False), name='rod')
    for x, way in ((-.9, 'west'), (16, 'east')):
        with s.only(**{way: False}):
            s.cyl('x', (14.7, 14.2), .42, x, x + .9, 'timber:#8f8059', sides=6, name='end')
    for x, way in ((.2, 'west'), (15, 'east')):
        with s.only(**{way: False}): s.box((x + .1, 14, 14.8), (x + .7, 14.6, 15.5), 'browned'); s.box((x, 13.6, 15.5), (x + .8, 15.8, 16), 'browned')
    return s


# --- Over the road ------------------------------------------------------------------------------------------------


def _planks(p, pitch: float) -> None:
    """The joints of the aluminium planks a big sign is made of."""
    for y in np.arange(pitch, p.h - 1, pitch): seam(p, 0, y, p.w, y, .8, .11)


def _gantry(k, id: str, colour: str, paints, y1: float, bent, ivy=(), high: bool = False) -> None:
    """The same sign with one text of three."""
    k.big(id, (3, 2, 1), None, states={f'text={i}': _gantry_sign(id, colour, paint_, y1, bent, ivy, high) for i, paint_ in enumerate(paints)}, shape=[(1, 1, 9, 47, 31, 16)])


def _gantry_sign(id: str, colour: str, paint_, y1: float, bent, ivy=(), high: bool = False) -> Sign:
    """A big sign for a gantry: planks on uprights, clamped to what stands behind it; {@code bent}: a corner on the
    right folded over, the low one forward, or with {@code high} the upper one right down over the face; {@code ivy}: from x to x, how far
    down, and how that goes along the way (never over a letter)."""
    s = Sign(id)
    full = board(colour, 47, 30.6, id)
    paint_(full)
    x0, x1, y0 = .5, 47.5, .7
    bx, by = bent                                                       # how far in, how far up or down the corner is folded
    p = full
    flip = (lambda v, h: h - v) if high else (lambda v, h: v)           # the same cut from the foot or from the top
    p.cut(area(p, [(x, flip(y, p.h)) for x, y in ((p.w - bx * K, p.h + 1), (p.w + 1, p.h - by * K), (p.w + 1, p.h + 1))]))
    s.box((x0 + bx, y0, 9.6), (x1, y1, 10), 'zinc', only=('up' if high else 'down', 'east'), hollow=True)
    s.box((x0, y0 if high else y0 + by, 9.6), (x1, y1 - by if high else y1, 10), 'zinc', only=('down' if high else 'up', 'west'), hollow=True)
    s.box((x0, y0, 9.6), (x1, y1, 10), colour, only=('north',), on={'north': part(full)}, detail=2, hollow=True, name='front')
    def back(p):
        for y in np.arange(5.1, 30.6, 5.1): seam(p, 0, y * K, p.w, y * K, 1, .14)
        weep(p, (30, 72, 120, 160), 0, (20, 70), (3, 7), '#5b5a50', .4)
        p.cut(area(p, [(x, flip(y, p.h)) for x, y in ((bx * K, p.h + 1), (-1, p.h - by * K), (-1, p.h + 1))]))
    s.box((x0, y0, 9.6), (x1, y1, 10), 'zinc', only=('south',), on={'south': back}, detail=2, hollow=True, name='back')
    # the corner, folded forward along the line from (bx, foot) to (edge, by)
    yc, yb, fold = (y1, y1 - by, math.radians(152)) if high else (y0, y0 + by, math.radians(58))
    a, b, c = np.array([x0 + bx, yc, 9.6]), np.array([x0, yb, 9.6]), np.array([x0, yc, 9.6])
    along = (b - a) / np.linalg.norm(b - a)
    foot_ = a + along * ((c - a) @ along)
    out = (c - foot_)
    far = foot_ + out * math.cos(fold) + np.array([0, 0, -1.0]) * np.linalg.norm(out) * math.sin(fold)
    n = np.array([0, 0, -1.0]) * math.cos(fold) - out / np.linalg.norm(out) * math.sin(fold)       # the painted side, turned with it
    for nv, stuff in ((n, colour), (-n, 'zinc')):
        s.patches.append(Patch(far, a - far, b - far, nv, stuff, (lambda p: flake(p, 5, .5, 'fold')) if stuff == colour else (lambda p: (weep(p, (6, 20), 2, (10, 26), (2, 5), strength=.6), flake(p, 4, .2, 'fold back'))), poly=[(0, 0), (0, 1), (1, 0)], detail=2, name='fold'))
    for x in (6, 17.4, 29, 40.6): s.box((x, 1.6 if x > bx or high else y0 + by, 10), (x + 1.2, y1 - (3.6 if high and x < bx else .6), 11.4), 'zinc', on={'south': lambda p: weep(p, (1,), 0, (10, 30), (1, 2))}, skip=('north',))
    for y in (8, 23): s.box((3, y, 11.4), (45, y + 1.6, 13), 'browned')
    for x in (10, 35.6):
        for y in (8, 23): s.box((x, y - .6, 13), (x + 2.4, y + 2.2, 16), 'browned', on={'side': lambda p: bolts(p, 1.4, r=.7)})
    for n, (a, b, h, far_) in enumerate(ivy): vine(s, (b, y1 + .2, 9.2), (a, y1 + .2, 9.2), h, n, far_)
    if ivy and ivy[0][1] > 46: vine(s, (47.9, y1 + .2, 13.4), (47.9, y1 + .2, 9), 19, 'side', (.5, 1), roll=False)
    return s


@makes('gantry_sign_green')
def gantry_sign_green(k):
    """An expressway's: the way out, its number, how far."""
    def paint_(number, town, roman, far, p):
        w, h, white = p.w, p.h, tone('#c5c8bb')
        _planks(p, 5.1 * K)
        p.lay(white, p.box(2.4, 2.4, w - 2.4, h - 2.4, 5) - p.box(4.4, 4.4, w - 4.4, h - 4.4, 4), .55)
        p.lay(white, p.box(10, 10, 36, 32, 3), .6); p.lay(tone('#4a6b58'), letters(p, number, 23, 11.6, 19, 'k', squeeze=.92), .35)
        p.lay(white, letters(p, town, 98, 9, 41, 'k', fit=112), .62)
        p.lay(white, letters(p, roman, 98, 51.4, 15.4, 'g', fit=88), .55)
        p.lay(white, p.box(10, 71, w - 10, 72.8, .3), .5)
        p.lay(white, letters(p, '出口', 40, 80, 31, 'k', gap=2), .6); p.lay(white, letters(p, far, 86, 77, 36, 'k'), .6); p.lay(white, letters(p, 'km', 113, 90, 20, 'g'), .6)
        x, y = 160, 97                                                  # up and off to the left
        p.lay(white, area(p, ((x - 16, y - 16), (x + 4, y - 16), (x - 2.4, y - 9.6), (x + 14, y + 8), (x + 14, y + 18), (x + 5, y + 18), (x + 5, y + 11), (x - 9.6, y - 2.4), (x - 16, y + 4))), .6)
        bleach(p, .34, 'left')
        flake(p, 9, .3, 'green', [(24, 41, 8), (162, 41, 9), (70, 122, 9), (162, 61, 7)], sides=(1, .6, 1.2, 1.4))
        weep(p, (24, 70, 116, 162, 140, 50), 0, (30, 90), (3, 7), strength=.42); weep(p, (90, 130, 176), 0, (40, 100), (4, 9), '#4a4c40', .42)
    ways = (('12', '緑ヶ丘', 'Midorigaoka', '1'), ('13', '汐見港', 'Shiomi Port', '2'), ('14', '白波', 'Shiranami', '4'))
    _gantry(k, 'gantry_sign_green', 'tin:#4a6b58', [partial(paint_, *w) for w in ways], 31.3, (17, 9.5), ((-.2, 14.6, 18, (.1, .12, .3, 1, .8)),))


@makes('gantry_sign_blue')
def gantry_sign_blue(k):
    """A town road's: the crossing ahead and where each way goes."""
    def paint_(ahead, left, right, a, b, number, p):
        w, h, white = p.w, p.h, tone('#c3c8c4')
        _planks(p, 5.1 * K)
        p.lay(white, p.box(2.4, 2.4, w - 2.4, h - 2.4, 5) - p.box(4.4, 4.4, w - 4.4, h - 4.4, 4), .55)
        c = 94
        ways = p.box(c - 5.5, 48, c + 5.5, h - 12, .3) + area(p, ((c, 34), (c + 13, 51), (c - 13, 51))) + p.box(34, 78, 156, 87, .3) + area(p, ((22, 82.5), (38, 70.5), (38, 94.5)), ((w - 22, 82.5), (w - 38, 70.5), (w - 38, 94.5)))
        p.lay(white, np.clip(ways, 0, 1), .6)
        for words, x, y, size, fit in ((ahead, c, 8, 24, 96), (left, 39, 41, 26, 54), (right, w - 39, 41, 26, 54)): p.lay(white, letters(p, words, x, y, size, 'k', fit=fit), .62)
        for words, x, y, f in ((a, 39, 99, 58), (b, w - 39, 99, 38 if len(b) < 8 else 58)): p.lay(white, letters(p, words, x, y, 12, 'g', fit=f), .52)
        p.lay(tone('#46617a'), p.disc(c, 82.5, 11.4, .4), .4); p.lay(white, area(p, ((c - 8.4, 74.6), (c + 8.4, 74.6), (c + 7, 85), (c, 92.6), (c - 7, 85))), .6); p.lay(tone('#46617a'), letters(p, number, c, 74.4, 14, 'k', squeeze=1 if len(number) < 2 else .8), .35)
        bleach(p, .36, 'right')
        flake(p, 9, .3, 'blue', [(24, 20, 9), (118, 113, 9), (162, 122, 8), (70, 122, 7)], sides=(1.3, .6, 1, 1.2))
        weep(p, (24, 70, 116, 162, 100, 30), 0, (30, 90), (3, 7), strength=.42); weep(p, (60, 134, 20), 0, (40, 100), (4, 9), '#40464a', .42)
    ways = (('日ノ出町', '港町', '駅前', 'Minatomachi', 'Ekimae', '4'), ('市民病院', '本町', '旧道', 'Honcho', 'Kyudo', '17'), ('中央市場', '団地', '浜通り', 'Danchi', 'Hamadori', '9'))
    _gantry(k, 'gantry_sign_blue', 'tin:#46617a', [partial(paint_, *w) for w in ways], 31.3, (11.4, 9.4), ((36.4, 47.8, 12.4, (.8, 1, .5, .2)),), high=True)


@makes('checkpoint_sign')
def checkpoint_sign(k):
    """What the police hung on the fence: a sheet of tin, lettered in a hurry, wired on at its corners."""
    s = Sign('checkpoint_sign')
    full = board('tin:#c4bda6', 29, 14, 'checkpoint')

    def paint_(p):
        w, h, red = p.w, p.h, tone('#8c3b32')
        p.lay(red, worn(p, letters(p, '検問所', w / 2, 4.6, 28, 'k', fit=94), .05, 'a'), .42)
        p.lay(red, worn(p, letters(p, '立入禁止', w / 2, 36.4, 14.4, 'k', fit=76), .06, 'b'), .42)
        at = [(6, 6), (w - 6, 6), (6, h - 6), (w - 6, h - 6)]
        bleach(p, .22, 'all'); flake(p, 9, .46, 'cp', [(x, y, 10) for x, y in at], sides=(1.2, .7, 1, 1.5))
        for x, y in at: p.lay('#221d1a', p.disc(x, y, 1.6, .5))
        weep(p, (6, w - 6, 40, 74), 6, (14, 44), (2, 6), strength=.6); dent(p, 88, 16, 9, .07)
    paint_(full)
    x0, x1, y0, y1 = 1.5, 30.5, 1, 15
    cut = 5.2                                                           # the low corner on the left has bent forward
    s.box((x0, y0, 13.6), (x1 - cut, y1, 13.8), 'browned', only=('up', 'down', 'west', 'south'))
    s.box((x0, y0, 13.6), (x1 - cut, y1, 13.8), 'tin:#c4bda6', only=('north',), on={'north': part(full, cut)}, detail=2, hollow=True, name='sheet')
    q = [(x1, y1, 13.2), (x1 - .5, y0 + .3, 11.5), (x1 - cut, y0, 13.6), (x1 - cut, y1, 13.6)]
    # the bent end: two triangles, since its corners do not lie in one plane
    for a, b, c, uv in (((x1, y1, 13.2), (x1 - .5, y0 + .3, 11.5), (x1 - cut, y1, 13.6), 0), ((x1 - cut, y0, 13.6), (x1 - cut, y1, 13.6), (x1 - .5, y0 + .3, 11.5), 1)):
        a, b, c = (np.array(v, float) for v in (a, b, c))
        nv = np.cross(b - a, c - a); nv /= np.linalg.norm(nv)
        if nv[2] > 0: nv = -nv
        flip = (lambda p: (part(full)(p), p.mirror(), setattr(p, 'lab', p.lab[::-1].copy()))) if uv else part(full)
        for m_, stuff, on in ((nv, 'tin:#c4bda6', flip), (-nv, 'browned', None)):
            s.patches.append(Patch(a, c - a, b - a, m_, stuff, on if not uv else (lambda p: _far(full, cut, p)) if on else None, poly=[(0, 0), (0, 1), (1, 0)], detail=2, name=f'bent {uv}'))
    for x in (4.6, 26): s.box((x, 0, 13.8), (x + .9, 15.6, 14.7), 'browned')
    for x, y in ((3, 13.5), (29, 13.5), (3, 2.5), (29, 2.5)):
        z = 13.5 if x < 20 else 13.2 if y > 9 else 11.9
        s.tube([(x + .5, y + .2, z + .6), (x, y, z - .15), (x - .3, y - .5, z + .4), (x + .1, y + .4, 16), (x + .3, y, 24)], .13, 'rust', sides=3, ends=False)
    k.big('checkpoint_sign', (2, 1, 1), s, shape=[(1, 0, 13, 31, 16, 16)])


def _far(full: Paint, cut: float, p) -> None:
    """The second triangle of the bent end is laid from its far low corner: the board upside down and the other way round."""
    xs = np.clip(round(cut * K) * SS - 1 - np.arange(p.W), 0, full.W - 1)
    ys = np.clip(full.H - 1 - np.arange(p.H), 0, full.H - 1)
    p.lab, p.alpha = full.lab[ys][:, xs].copy(), full.alpha[ys][:, xs].copy()
