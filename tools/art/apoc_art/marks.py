"""What goes on a face before it is worn: seams, bolts, vents, stripes, lettering, panes. Each takes the face's Paint and
places in texels from its top left (a face is 32 texels to a block, times its {@code detail}; {@code p.w}, {@code p.h} are
its size). Use them in a shape's {@code on}: {@code on={'north': lambda p: (vent(p, 4, 4, 20, 14), bolts(p))}}."""
from __future__ import annotations

from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from .materials import RUST, STEEL, mat, tone
from .surface import SS, Paint, Tone, step

GLYPHS = Path(__file__).parent / 'glyphs'
FONT = 'C:/Windows/Fonts/NotoSansSC-VF.ttf'


def _t(colour) -> Tone:
    return colour if isinstance(colour, Tone) else tone(colour)


def seam(p: Paint, x0: float, y0: float, x1: float, y1: float, width: float = 0.8, depth: float = 0.15) -> None:
    """A gap between two panels, with a lit lip below or to the right of it."""
    if x0 == x1:
        p.lift(-p.box(x0 - width / 2, y0, x0 + width / 2, y1, 0.3) * depth)
        p.lift(p.box(x0 + width / 2, y0, x0 + width / 2 + .7, y1, 0.3) * depth * 0.4)
    else:
        p.lift(-p.box(x0, y0 - width / 2, x1, y0 + width / 2, 0.3) * depth)
        p.lift(p.box(x0, y0 + width / 2, x1, y0 + width / 2 + .7, 0.3) * depth * 0.4)


def frame(p: Paint, x0, y0, x1, y1, width: float = 0.8, depth: float = 0.15) -> None:
    """A seam all round: a door, a hatch, a drawer."""
    seam(p, x0, y0, x1, y0, width, depth)
    seam(p, x0, y1, x1, y1, width, depth)
    seam(p, x0, y0, x0, y1, width, depth)
    seam(p, x1, y0, x1, y1, width, depth)


def panel(p: Paint, x0, y0, x1, y1, colour=None, up: float = 0.09, lift: float = 0.0, t: float = 0.5, soft: float = 0.2) -> None:
    """A plate standing out of the face (up above 0) or sunk in it (below 0), in its own colour if said."""
    m = p.box(x0, y0, x1, y1, soft)
    if colour:
        p.lay(_t(colour), m, t)
    if lift:
        p.lift(m * lift)
    if up > 0:
        p.emboss(m, up, up * 1.3)
    elif up < 0:
        p.lift(np.clip(m - p.shift(m, .9, .9), 0, 1) * up * 1.4)
        p.lift(np.clip(m - p.shift(m, -.7, -.7), 0, 1) * -up * 0.7)


def paint_in(p: Paint, x0, y0, x1, y1, material: str, up: float = 0.0) -> None:
    """Another material in part of the face."""
    m = p.box(x0, y0, x1, y1, 0.1)[..., None]
    q = mat(material).paint().crop(x0 * 3 + 11, y0 * 3 + 5, p.w, p.h)
    p.lab = p.lab * (1 - m) + q.lab * m
    if up:
        panel(p, x0, y0, x1, y1, up=up)


def bolt(p: Paint, x: float, y: float, r: float = 0.9, colour=None) -> None:
    m = p.disc(x, y, r, 0.4)
    if colour:
        p.lay(_t(colour), m, 0.5)
    p.lift(-np.clip(p.shift(m, .5, .6) - m, 0, 1) * 0.16)
    p.lift(np.clip(m - p.shift(m, .6, .6), 0, 1) * 0.12)


def bolts(p: Paint, inset: float = 2.5, every: float = 0, r: float = 0.9, colour=None, box=None) -> None:
    """Bolts in the corners, and along the edges {@code every} so many texels."""
    x0, y0, x1, y1 = box or (0, 0, p.w, p.h)
    a, b, c, d = x0 + inset, y0 + inset, x1 - inset, y1 - inset
    n, m = (max(1, round((c - a) / every)), max(1, round((d - b) / every))) if every else (1, 1)
    at = {(a + (c - a) * i / n, y) for i in range(n + 1) for y in (b, d)} | {(x, b + (d - b) * j / m) for j in range(m + 1) for x in (a, c)}
    for x, y in sorted(at):
        bolt(p, x, y, r, colour)


def vent(p: Paint, x0, y0, x1, y1, pitch: float = 3.0, across: str = 'y', depth: float = 0.22) -> None:
    """Louvres: dark slots with a lit lip under each."""
    m = p.box(x0, y0, x1, y1, 0.1)
    at = y0 + pitch / 2 if across == 'y' else x0 + pitch / 2
    p.lift(-m * p.every(pitch, pitch * 0.42, across, at) * depth)
    p.lift(m * p.every(pitch, 0.7, across, at + pitch * 0.42) * 0.07)


def grille(p: Paint, x0, y0, x1, y1, pitch: float = 3.0, bar: float = 1.0, dark: float = 0.26) -> None:
    """A mesh over a dark hole."""
    m = p.box(x0, y0, x1, y1, 0.1)
    bars = np.maximum(p.every(pitch, bar, 'x', x0), p.every(pitch, bar, 'y', y0))
    p.lift(-m * (1 - bars) * dark)


def ribs(p: Paint, pitch: float = 6, width: float = 2.2, axis: str = 'x', box=None, high: float = 0.09) -> None:
    """Pressed ribs, standing out."""
    m = p.box(*(box or (0, 0, p.w, p.h)), 0.1)
    r = p.every(pitch, width, axis, pitch / 2) * m
    p.emboss(r, high, high * 1.3)


def stripes(p: Paint, x0, y0, x1, y1, a='yellow', b='black', pitch: float = 9, lean: float = 1.0, worn: float = 0.3) -> None:
    """Hazard stripes, rubbed off here and there."""
    m = p.box(x0, y0, x1, y1, 0.15)
    k = ((p.x - x0 + (p.y - y0) * lean) % pitch) / pitch
    w = 1 - step(p.cloud(7, 'worn', x0, y0, octaves=3), 1 - worn, 1 - worn + 0.12) * 0.8
    p.lay(_t(a), m * w, 0.5)
    p.lay(_t(b), m * w * step(k, .5 - .03, .5 + .03) * step(k, 1, .97), 0.45)


def chevrons(p: Paint, x0, y0, x1, y1, a='red', b='white', pitch: float = 16, worn: float = 0.3) -> None:
    """Arrow stripes that point to the right."""
    m = p.box(x0, y0, x1, y1, 0.15)
    mid = (y0 + y1) / 2
    k = ((p.x - x0 + np.abs(p.y - mid)) % pitch) / pitch
    w = 1 - step(p.cloud(8, 'worn', x0, y0, octaves=3), 1 - worn, 1 - worn + 0.12) * 0.85
    p.lay(_t(b), m * w, 0.55)
    p.lay(_t(a), m * w * step(k, .5 - .03, .5 + .03) * step(k, 1, .97), 0.5)


def band(p: Paint, y0: float, y1: float, colour, worn: float = 0.15, t: float = 0.5) -> None:
    """A painted band across the face."""
    w = 1 - step(p.cloud(7, 'worn', y0, octaves=3), 1 - worn, 1 - worn + 0.1) * 0.85
    p.lay(_t(colour), p.box(-9, y0, p.w + 9, y1, 0.2) * w, t)


def patch(p: Paint, x0, y0, x1, y1, colour, worn: float = 0.12, t: float = 0.5) -> None:
    """A painted or stuck-on rectangle, flat."""
    w = 1 - step(p.cloud(6, 'worn', x0, y0, octaves=3), 1 - worn, 1 - worn + 0.1) * 0.85
    p.lay(_t(colour), p.box(x0, y0, x1, y1, 0.2) * w, t)


def runs(p: Paint, xs, y: float = 0, length=(5, 16), width=(0.8, 2), colour=RUST, strength: float = 0.5) -> None:
    """Rust (or whatever) that weeps down from these columns at a height."""
    p.lay(_t(colour), p.runs('weep', tuple(xs), y, xs=list(xs), top=y, length=length, width=width) * strength, 0.5)


def pane(p: Paint, x0, y0, x1, y1, broken: float = 0.0, rim: float = 0.0, seed=0) -> None:
    """A window: glass, set in; {@code broken}: how much of it is gone, black behind."""
    m = p.box(x0, y0, x1, y1, 0.1)[..., None]
    q = mat('glass').paint().crop(seed * 23 + 7, seed * 11 + 3, p.w, p.h)
    p.lab = p.lab * (1 - m) + q.lab * m
    m = m[..., 0]
    if broken:
        r = p.rng('broken', x0, y0, seed)
        cx, cy = x0 + (x1 - x0) * (.3 + .4 * r.random()), y0 + (y1 - y0) * (.3 + .4 * r.random())
        n = 11
        a = np.sort(r.random(n)) * 2 * np.pi
        rad = np.hypot(x1 - x0, y1 - y0) / 2 * broken * 1.5 * (0.55 + 0.75 * r.random(n))
        pts = [(cx + np.cos(t) * k, cy + np.sin(t) * k) for t, k in zip(a, rad)]
        hole = p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255)) * m
        cr = p.draw(lambda d, at: [d.line([at(*q), at(cx + (q[0] - cx) * 2.4, cy + (q[1] - cy) * 2.4)], fill=255, width=2) for q in pts[::2]]) * m * (1 - hole)
        p.lift(cr * 0.12)
        p.lay('#11171a', hole)
        p.lift(np.clip(p.shift(hole, -.7, -.7) - hole, 0, 1) * m * 0.14)
    p.lift(-np.clip(m - p.shift(m, 1.0, 1.0), 0, 1) * 0.12)
    if rim:
        e = np.clip(p.box(x0 - rim, y0 - rim, x1 + rim, y1 + rim, 0.1) - m, 0, 1)
        p.emboss(e, 0.07, 0.09)


def screen(p: Paint, x0, y0, x1, y1, colour='#1d2a2c', lit=None) -> None:
    """A monitor's glass: a soft light across it, or lines of text if {@code lit} (their colour)."""
    m = p.box(x0, y0, x1, y1, 0.3)
    p.lay(colour, m)
    p.lift(m * np.clip(1 - np.hypot((p.x - x0) / (x1 - x0), (p.y - y0) / (y1 - y0)), 0, 1) * 0.12)
    p.lift(-np.clip(m - p.shift(m, .9, .9), 0, 1) * 0.08)
    if lit:
        r = p.rng('lines', x0, y0)
        for y in np.arange(y0 + 2, y1 - 1.5, 2.2):
            n = (x1 - x0 - 4) * (0.3 + 0.65 * r.random())
            p.lay(lit, p.box(x0 + 2, y - .4, x0 + 2 + n, y + .4, 0.2) * 0.8)


def dent(p: Paint, x: float, y: float, r: float = 4, deep: float = 0.09) -> None:
    d = np.hypot(p.x - x, (p.y - y) * 1.15) / r
    m = step(d, 1, 0.2)
    p.lift(-m * deep * step((p.x - x) + (p.y - y), r * .7, -r * .7) + m * deep * 0.8 * step((p.x - x) + (p.y - y), -r * .3, r * .8))


def scratch(p: Paint, x0, y0, x1, y1, colour=STEEL, width: float = 0.6, strength: float = 0.7) -> None:
    p.lay(_t(colour), p.draw(lambda d, at: d.line([at(x0, y0), at(x1, y1)], fill=255, width=max(1, round(width * SS))), 0.1) * strength, 0.7)


def leaves(p: Paint, amount: float, frm: str = 'top', cell: float = 7) -> None:
    """Ivy over part of the face, from its top, foot, left, right, or anywhere ('all'); its edge ragged."""
    n = p.cloud(cell, 'ivy', frm, octaves=4)
    g = {'top': 1 - p.y / p.h, 'foot': p.y / p.h, 'left': 1 - p.x / p.w, 'right': p.x / p.w, 'all': np.full_like(p.x, .5)}[frm]
    f = n * 0.55 + g * 0.75
    q = np.quantile(f, 1 - amount)
    m = step(f, q, q + 0.02)
    leaf = mat('leaf').paint().crop(p.w * 5, p.h * 3, p.w, p.h)
    p.lift(-np.clip(p.shift(m, .9, 1.6) - m, 0, 1) * 0.13)
    p.lab = p.lab * (1 - m[..., None]) + leaf.lab * m[..., None]


# --- Lettering -----------------------------------------------------------------------------------------------------


def glyph(ch: str, bold: bool = True) -> Image.Image:
    """A character as a 64 high mask (Noto Sans, SIL Open Font License). Those used are kept in {@code glyphs/}, so drawing
    them again needs no font on the machine."""
    key = ('b' if bold else 'r') + format(ord(ch), '04x')
    f = GLYPHS / f'{key}.png'
    if f.exists():
        return Image.open(f).convert('L')
    font = ImageFont.truetype(FONT, 56)
    font.set_variation_by_axes([800 if bold else 500])
    w = max(8, round(font.getlength(ch)))
    im = Image.new('L', (w, 64), 0)
    ImageDraw.Draw(im).text((0, 50), ch, font=font, fill=255, anchor='ls')
    GLYPHS.mkdir(exist_ok=True)
    im.quantize(16).save(f, optimize=True)
    return Image.open(f).convert('L')                                   # as it is kept, or the first drawing would differ from the next


def text(p: Paint, words: str, x: float, y: float, size: float, colour='white', down: bool = False, bold: bool = True, anchor: str = 'left', worn: float = 0.18,
         gap: float = 0.0, squeeze: float = 1.0, t: float = 0.5, strength: float = 1.0) -> float:
    """Letters {@code size} texels high with their top left at (x, y) ({@code anchor}: left, middle or right of x). {@code
    down}: one under another. Returns how long the line came out. Under 10 texels Chinese characters stop being readable."""
    k = size * SS / 64
    gl = [glyph(c, bold) for c in words]
    long = sum((size if down else g.width * k / SS * squeeze) + gap for g in gl) - gap
    at = 0.0
    if not down:
        x -= {'left': 0, 'middle': long / 2, 'right': long}[anchor]
    canvas = Image.new('L', (p.W, p.H), 0)
    for g in gl:
        w, h = max(1, round(g.width * k * squeeze)), max(1, round(size * SS))
        im = g.resize((w, h), Image.LANCZOS)
        gx, gy = (x * SS + (size * SS - w) / 2, (y + at) * SS) if down else ((x + at) * SS, y * SS)
        canvas.paste(255, (round(gx), round(gy)), im)
        at += (size if down else w / SS) + gap
    m = np.asarray(canvas, float) / 255
    if worn:
        m = m * (1 - step(p.cloud(5, 'letters', words, octaves=3), 1 - worn, 1 - worn + 0.12) * 0.85)
    p.lay(_t(colour), m * strength, t)
    return long


def label(p: Paint, x0, y0, x1, y1, colour='cream', ink='dark', lines: int = 3, head=None) -> None:
    """A stuck-on notice: a sheet with lines of small print, a coloured head if {@code head}."""
    patch(p, x0, y0, x1, y1, colour, worn=0.06, t=0.6)
    p.lift(-np.clip(p.box(x0 + .5, y0 + .5, x1 + .5, y1 + .5, .1) - p.box(x0, y0, x1, y1, .1), 0, 1) * 0.08)
    top = y0 + 1.2
    if head:
        p.lay(_t(head), p.box(x0, y0, x1, y0 + max(1.6, (y1 - y0) * .28), .2) * .9, .5)
        top = y0 + max(1.6, (y1 - y0) * .28) + 1
    r = p.rng('print', x0, y0)
    for k in range(lines):
        y = top + (y1 - .8 - top) * (k + .5) / lines
        p.lay(_t(ink), p.box(x0 + 1, y - .35, x0 + 1 + (x1 - x0 - 2) * (.5 + .5 * r.random()), y + .35, .2) * .65, .4)
