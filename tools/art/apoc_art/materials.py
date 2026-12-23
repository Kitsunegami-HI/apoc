"""The materials things are built of (surface.py paints them, solid.py puts them on shapes, sheets of them face the walls).

{@link mat} knows them by name. Painted ones take a colour: {@code paint:olive}, {@code plastic:white}, {@code cloth:#6b6f58}.
The colours are those of a town left standing in the rain: greyed, with rust and moss for accents.
"""
from __future__ import annotations

import sys
from functools import lru_cache

import numpy as np

from . import stuff
from .solid import Mat
from .surface import Paint, Tone, from_lab, hexes, step, to_lab

CONCRETE = Tone('#4c5150', '#686d69', '#858983', '#9fa198', '#b8b7ab')
PLASTER = Tone('#6d6a5f', '#8f8b7c', '#aea995', '#c6c0aa', '#d9d3bf')
ASPHALT = Tone('#262a2d', '#363b3d', '#484d4c', '#5b5f5b', '#73756e')
STEEL = Tone('#262b2f', '#3c4448', '#596164', '#7c8483', '#a5aba4')
IRON = Tone('#191c1f', '#292d30', '#3a3f41', '#50565a', '#6d7372')
RUST = Tone('#2f1d17', '#523022', '#76462e', '#966342', '#b08563')
MOSS = Tone('#2c3a22', '#435529', '#5f7434', '#7f9145', '#a2ac62')
GRIME = Tone('#2b2c29', '#3f3f38', '#58564a')
DUST = Tone('#6b665a', '#8b8576', '#aaa390')

COLOURS = {
    'white': '#c9c7ba', 'cream': '#c9bd9c', 'grey': '#8b8f8b', 'dark': '#3d4244', 'black': '#26292b', 'olive': '#5b6045', 'green': '#4d6752', 'mint': '#8fa899',
    'sand': '#a5946f', 'khaki': '#8b8263', 'brown': '#6a4f3b', 'red': '#8f3f35', 'maroon': '#673432', 'orange': '#b0683a', 'yellow': '#bf9b45', 'blue': '#47677c', 'navy': '#33455a',
    'sky': '#7c9aa3', 'teal': '#3f6d6c', 'pink': '#b58884', 'silver': '#a0a5a3',
}


def tone(colour: str, contrast: float = 1.0) -> Tone:
    """A colour's shades: from a cooler dark, through the colour itself in the middle, to a warmer light."""
    lab = to_lab(hexes(COLOURS.get(colour, colour)))[0]
    out = Tone('#000000', '#000000')
    steps = [(-.20, -.006, -.016, .86), (-.095, -.003, -.007, .95), (0, 0, 0, 1), (.075, .001, .005, .95), (.14, .002, .009, .84)]
    out.lab = np.array([[min(.985, max(.05, lab[0] + d * contrast)), lab[1] * k + a, lab[2] * k + b] for d, a, b, k in steps])
    return out


def soil(p: Paint, amount: float = 0.5) -> Paint:
    """Years of dirt: broad darker and lighter regions, no speckle."""
    p.lift((p.cloud(44, 'broad', octaves=2) - 0.5) * 0.07 * amount * 2)
    p.lift((p.cloud(12, 'mid', octaves=3) - 0.5) * 0.045 * amount * 2)
    return p


# --- Big sheets: walls, floors, roads ------------------------------------------------------------------------------


def concrete(bw=4, bh=4, *key, form=(2, 1), age: float = 0.5, base: float = 0.62) -> Paint:
    """Cast concrete: panels {@code form} blocks in size with a joint between, tie holes, water marks."""
    p = Paint(bw, bh, 'concrete', *key)
    p.fill(CONCRETE, base)
    soil(p, 0.5 + age * 0.5)
    r = p.res
    if form:
        fw, fh = form[0] * r, form[1] * r
        joint = np.maximum(p.every(fw, 0.9, 'x', .5), p.every(fh, 0.9, 'y', .5))
        p.joint(joint, 0.1)
        p.lift(np.maximum(p.every(fw, 0.8, 'x', 1.5), p.every(fh, 0.8, 'y', 1.5)) * (1 - joint) * 0.045, flat=True)
        cell = np.random.default_rng(7).random((int(np.ceil(p.h / fh)), int(np.ceil(p.w / fw))))
        p.lift((cell[(p.y // fh).astype(int), (p.x // fw).astype(int)] - 0.5) * 0.045)
        tie = np.zeros_like(p.x)
        for ty in np.arange(fh / 2, p.h, fh):
            for tx in np.arange(fw / 4, p.w, fw / 2):
                tie = np.maximum(tie, p.disc(tx, ty, 1.15))
        p.lift(-tie * 0.13)
        p.lift(np.clip(p.shift(tie, 0.7, 0.7) - tie, 0, 1) * 0.06)
        p.lay(GRIME, p.runs('joint', count=int(9 * bw), top=[k * fh for k in range(int(np.ceil(p.h / fh)))], length=(8, 34), width=(1.0, 4.5)) * 0.42 * (0.4 + age), 0.7)
    p.lay(GRIME, p.runs('any', count=int(4 * bw * age * 2), length=(14, 60), width=(2, 7), soft=1.2) * 0.3, 0.8)
    p.lift(-p.spots('pits', count=int(9 * bw * bh), size=(0.3, 0.7)) * 0.09)
    return p


def plaster(bw=4, bh=4, *key, colour: Tone = PLASTER, peel: float = 0.06, age: float = 0.5) -> Paint:
    """Painted render over concrete: it stains, crazes and falls off in sheets."""
    p = Paint(bw, bh, 'plaster', *key)
    p.fill(colour, 0.62)
    soil(p, 0.45 + age * 0.5)
    p.lay(GRIME, p.runs('drip', count=int(6 * bw), length=(18, 70), width=(1.2, 6), soft=0.9) * 0.36 * (0.4 + age), 0.8)
    for k in range(int(bw * bh * age * 0.7)):
        g = p.rng('cr', k)
        c = p.crack(g.random() * p.w, g.random() * p.h, 14 + g.random() * 34, g.choice([80, 100, 20, 160, 60]), k, width=0.5, wander=0.42, fork=0.08)
        p.lift(-c * 0.16)
        p.lift(np.clip(p.shift(c, 0.6, 0.6) - c, 0, 1) * 0.045)
    if peel:
        off = p.patches(peel, 26, 'peel', edge=0.02)
        under = Paint(bw, bh, 'plaster-under', *key)
        under.fill(CONCRETE, 0.42)
        soil(under, 0.8)
        p.lab = p.lab * (1 - off[..., None]) + under.lab * off[..., None]
        p.lift(-np.clip(off - p.shift(off, 1.1, 1.1), 0, 1) * 0.16)      # the coat's shadow on what is bared
        p.lift(np.clip(p.shift(off, -0.8, -0.8) - off, 0, 1) * 0.07)
    return p


def asphalt(bw=4, bh=4, *key, age: float = 0.6) -> Paint:
    p = Paint(bw, bh, 'asphalt', *key)
    p.fill(ASPHALT, 0.55)
    soil(p, 0.8)
    p.lift((p.cloud(1.6, 'grit', octaves=2) - 0.5) * 0.05)
    p.lift(p.spots('stone', count=int(26 * bw * bh), size=(0.3, 0.6)) * 0.06)
    for k in range(int(bw * bh * age * 0.45)):
        g = p.rng('cr', k)
        c = p.crack(g.random() * p.w, g.random() * p.h, 30 + g.random() * 60, g.random() * 360, k, width=0.8, wander=0.5, fork=0.09)
        p.lift(-c * 0.15)
        p.lift(np.clip(p.shift(c, 0.8, 0.8) - c, 0, 1) * 0.06)
    return p


def corrugated(bw=2, bh=2, *key, colour: Tone = STEEL, pitch: float = 4.0, rust: float = 0.25, across: str = 'x') -> Paint:
    """Corrugated sheet: a rib every {@code pitch} texels, sheets lapped each two blocks, rust from the laps and screws."""
    p = Paint(bw, bh, 'corrugated', *key)
    p.fill(colour, 0.6)
    soil(p, 0.7)
    turn = (p.x if across == 'x' else p.y) / pitch * 2 * np.pi
    wave = np.cos(turn)
    p.lift(wave * 0.05 + np.clip(np.cos(turn + 1.0) - 0.75, 0, 1) * 0.12)
    lap = p.h / max(1, round(bh / 2))
    seam = p.every(lap, 1.0, 'y')
    p.lift(-seam * 0.16)
    p.lift(p.every(lap, 0.8, 'y', 1.2) * 0.05)
    if rust:
        fall = 1 - ((p.y % lap) / lap)
        n = p.cloud(11, 'rust', octaves=4, stretch=2.4)
        f = n + fall * 0.45
        lim = np.quantile(f, 1 - rust)
        # A stain round each patch, then the patch.
        p.lay(RUST, step(f, lim - 0.2, lim + 0.02) * 0.32, 0.7)
        p.lay(RUST, step(f, lim - 0.03, lim + 0.12) * 0.82, np.clip(0.5 + (p.cloud(5, 'rt', octaves=3) - 0.5) * 0.6 + wave * 0.09, 0, 1))
        p.lay(RUST, p.runs('rr', count=int(7 * bw), length=(8, 36), width=(0.8, 2.6)) * 0.45, 0.6)
    for sy in np.arange(3.0, p.h, lap):
        for sx in np.arange(pitch, p.w, pitch * 2):
            p.lift(-p.disc(sx, sy, 0.8, 0.4) * 0.1)
    return p


def tile(bw=2, bh=2, *key, size: float = 8, colour: Tone = PLASTER, base: float = 0.72, grout: float = -0.14, lost: float = 0.03, age: float = 0.5) -> Paint:
    """Wall or floor tiles {@code size} texels wide with a glazed edge; some gone, some cracked."""
    p = Paint(bw, bh, 'tile', *key)
    p.fill(colour, base)
    nx, ny = int(p.w / size), int(p.h / size)
    g = p.rng('tint')
    tint, gone, tilt = g.random((ny, nx)), g.random((ny, nx)), g.random((ny, nx))
    ix, iy = np.minimum((p.x / size).astype(int), nx - 1), np.minimum((p.y / size).astype(int), ny - 1)
    p.lift((tint[iy, ix] - 0.5) * 0.05)
    p.lift(((p.x % size) / size - 0.5) * (tilt[iy, ix] - 0.5) * 0.06 - ((p.y % size) / size - 0.5) * 0.025)
    soil(p, 0.6 * age)
    line = np.maximum(p.every(size, 0.8, 'x', .5), p.every(size, 0.8, 'y', .5))
    p.lift(np.maximum(p.every(size, 0.7, 'x', 1.5), p.every(size, 0.7, 'y', 1.5)) * (1 - line) * 0.05, flat=True)
    p.joint(line, -grout * .75, .4 if size < 8 else .65)
    out = (gone[iy, ix] < lost) * (1 - line * 0.5)
    p.lay(CONCRETE, out, np.clip(0.3 + (p.cloud(4, 'mortar', octaves=3) - 0.5) * 0.4, 0, 1))
    p.lay(GRIME, p.runs('drip', count=int(5 * bw), length=(8, 40), width=(1, 4)) * 0.4 * age * 2, 0.7)
    return p


def overgrow(p: Paint, amount: float, *key, foot: bool = True) -> Paint:
    """Moss that gathers in the low corner of the sheet, or anywhere if not {@code foot}."""
    n = p.cloud(16, 'moss', *key, octaves=5, rough=0.6)
    if foot:
        n = n * 0.6 + (p.y / p.h) ** 2 * 0.75
    q = np.quantile(n, 1 - amount)
    m = step(n, q, q + 0.06)
    p.lay(MOSS, m * 0.9, np.clip(0.4 + (p.cloud(3.2, 'ml', *key, octaves=3) - 0.5) * 0.8, 0, 1))
    p.lift(-np.clip(p.shift(m, 0.8, 1.2) - m, 0, 1) * 0.08)
    return p


# --- What things are made of ---------------------------------------------------------------------------------------


def _paint(colour: Tone, key: str, rust: float = 0.035) -> Paint:
    """Painted sheet metal: a faint fall, rubbed places, scratches, blisters of rust."""
    p = Paint(2, 2, 'paint', key).fill(colour, 0.5)
    p.lift((p.cloud(30, 'broad', octaves=2) - 0.5) * 0.06)
    p.lift((p.cloud(7, 'rub', octaves=3, stretch=1.8) - 0.5) * 0.035)
    r = p.rng('scratch')
    lines = [(r.random() * p.w, r.random() * p.h, r.normal(0, .5), 2 + r.random() * 9) for _ in range(16)]

    def fn(d, at):
        for x, y, a, n in lines:
            d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=1)
    p.lift(p.draw(fn, 0.1) * 0.07)
    if rust:
        b = p.patches(rust, 6, 'blister', edge=0.03)
        p.lay(RUST, p.patches(rust * 2.6, 6, 'blister', edge=0.12) * 0.3, 0.7)
        p.lay(RUST, b * 0.9, 0.35 + p.cloud(3, 'bt', octaves=2) * 0.4)
        p.lay(RUST, p.runs('weep', count=7, length=(4, 16), width=(0.6, 1.4)) * 0.3, 0.6)
    return p


def _steel(colour: Tone, key: str, base: float = 0.55, rust: float = 0.05) -> Paint:
    p = Paint(2, 2, 'steel', key).fill(colour, base)
    p.lift((p.cloud(26, 'broad', octaves=2) - 0.5) * 0.08)
    p.lift((p.cloud(3, 'brush', octaves=2, stretch=9) - 0.5) * 0.03)
    if rust:
        p.lay(RUST, p.patches(rust * 3, 9, 'r', edge=0.2) * 0.35, 0.55)
        p.lay(RUST, p.patches(rust, 9, 'r', edge=0.05) * 0.8, 0.3 + p.cloud(3, 'bt', octaves=2) * 0.5)
    return p


def _rust(key: str) -> Paint:
    p = Paint(2, 2, 'rust', key).fill(RUST, 0.2 + 0.55 * Paint(2, 2, 'rust', key, 'n').cloud(10, 'n', octaves=5, rough=0.6))
    p.lay(IRON, p.patches(0.16, 8, 'dark', edge=0.12) * 0.55, 0.5)
    p.lift(p.spots('flake', count=40, size=(0.4, 1.0)) * 0.05)
    return p


def _rubber(key: str) -> Paint:
    p = Paint(2, 2, 'rubber', key).fill(Tone('#17191a', '#25282a', '#36393a', '#4a4c4a'), 0.4)
    p.lift((p.cloud(12, 'b', octaves=3) - 0.5) * 0.06)
    p.lay(DUST, p.patches(0.3, 14, 'dust', edge=0.4) * 0.16, 0.4)
    return p


def _plastic(colour: Tone, key: str) -> Paint:
    p = Paint(2, 2, 'plastic', key).fill(colour, 0.52)
    p.lift((p.cloud(28, 'b', octaves=2) - 0.5) * 0.05)
    p.lift(p.spots('nick', count=9, size=(0.3, 0.8)) * -0.05)
    p.lay('#b7a77c', p.patches(0.35, 22, 'yellowed', edge=0.5) * 0.16)
    return p


def _wood(colour: Tone, key: str, along: str = 'x', board: float = 8) -> Paint:
    """Boards: grain along them, a gap between, each its own shade."""
    p = Paint(2, 2, 'wood', key, along)
    x, y = (p.x, p.y) if along == 'x' else (p.y, p.x)
    g = p.rng('boards').random((3, int(p.h / board) + 1))
    k = (y // board).astype(int)
    bend = p.cloud(20, 'bend', octaves=2) * 5
    wave = np.sin((y + bend + g[1][k] * 40) * 1.9) * 0.5 + np.sin((y + bend * 1.7 + g[1][k] * 90) * 0.8) * 0.5
    fine = p.cloud(2.2, 'grain', octaves=2, stretch=1)
    p.fill(colour, np.clip(0.5 + (g[0][k] - 0.5) * 0.34 + wave * 0.1 + (fine - 0.5) * 0.08, 0, 1))
    edge = np.abs((y + board / 2) % board - board / 2)
    p.lift(-step(edge, 0.7, 0.25) * 0.16)
    p.lift(step(np.abs(y % board - 1), 0.7, 0.2) * 0.035)
    p.lift(-p.spots('knot', count=5, size=(0.6, 1.2)) * 0.1)
    p.lay('#8f8f85', p.patches(0.4, 20, 'grey', edge=0.5) * 0.25)
    return p


def _cloth(colour: Tone, key: str, weave: float = 0.02, fold: float = 0.06) -> Paint:
    p = Paint(2, 2, 'cloth', key).fill(colour, 0.5)
    p.lift((p.cloud(12, 'fold', octaves=3, stretch=2.2) - 0.5) * fold * 2)
    p.lift((np.sin(p.x * np.pi) * np.sin(p.y * np.pi)) * weave)
    p.lay(GRIME, p.patches(0.2, 16, 'stain', edge=0.35) * 0.3, 0.9)
    return p


def _card(key: str) -> Paint:
    p = Paint(2, 2, 'card', key).fill(Tone('#5b4a34', '#7d6747', '#9b8258', '#b39a6e', '#c6b189'), 0.6)
    p.lift((p.cloud(22, 'b', octaves=3) - 0.5) * 0.09)
    p.lift(p.every(2, 0.5, 'x') * -0.012)
    p.lay(GRIME, p.patches(0.15, 14, 'damp', edge=0.2) * 0.3, 0.9)
    return p


def _paper(key: str) -> Paint:
    p = Paint(2, 2, 'paper', key).fill(Tone('#8b8672', '#aba58d', '#c6c0a8', '#d8d3bd'), 0.7)
    p.lift((p.cloud(14, 'b', octaves=3) - 0.5) * 0.06)
    return p


def _glass(key: str) -> Paint:
    """A window from outside: dark within, sky on it in slanting bands, dust from the corners."""
    p = Paint(2, 2, 'glass', key).fill(Tone('#1b262b', '#2a3a40', '#3f545a', '#5f777b', '#8ea3a3'), 0.32)
    p.lift((p.cloud(26, 'in', octaves=2) - 0.5) * 0.08)
    d = (p.x + p.y * 0.55) % 64
    p.lay('#8ea6a8', (step(d, 8, 10) * step(d, 22, 20) + step(d, 25, 26) * step(d, 30, 29) + step(d, 44, 46) * step(d, 53, 51) * 0.7) * 0.26)
    p.lay(DUST, p.patches(0.45, 18, 'dust', edge=0.6) * 0.22, 0.5)
    return p


def _leaf(key: str) -> Paint:
    p = Paint(2, 2, 'leaf', key).fill(MOSS, np.clip(0.15 + Paint(2, 2, 'leaf', key, 1).cloud(4, 'n', octaves=3) * 0.8, 0, 1))
    r = p.rng('blades')
    for shade, count in ((-0.09, 90), (0.0, 80), (0.07, 60)):
        at = [(r.random() * p.w, r.random() * p.h, r.random() * np.pi, 1.6 + r.random() * 1.8) for _ in range(count)]

        def fn(d, to, at=at):
            for x, y, a, n in at:
                c, s = np.cos(a), np.sin(a)
                d.polygon([to(x - c * n, y - s * n), to(x - s * n * .45, y + c * n * .45), to(x + c * n, y + s * n), to(x + s * n * .45, y - c * n * .45)], fill=255)
        m = p.draw(fn)
        p.lift(-np.clip(p.shift(m, 0.5, 0.7) - m, 0, 1) * 0.1)
        p.lay(MOSS, m, np.clip(0.45 + shade * 4, 0, 1))
    return p


def _soil(key: str) -> Paint:
    p = Paint(2, 2, 'soil', key).fill(Tone('#2c261f', '#43392d', '#5d503d', '#786a52'), 0.45)
    p.lift((p.cloud(9, 'b', octaves=5, rough=0.65) - 0.5) * 0.16)
    p.lift(p.spots('stone', count=26, size=(0.5, 1.3)) * 0.09)
    return p


def _fixed(sheet, **kw):
    return lambda: Mat(sheet, **kw)


PLAIN = {
    'concrete': _fixed(lambda: concrete(3, 3, 'thing', form=None, age=0.6), edge=0.075, grime=0.55),
    'plaster': _fixed(lambda: plaster(3, 3, 'thing', peel=0.03), edge=0.05, chip=CONCRETE, chips=0.3),
    'asphalt': _fixed(lambda: asphalt(3, 3, 'thing', age=0.3), edge=0.04, grime=0.3),
    'steel': _fixed(lambda: _steel(STEEL, 'steel'), edge=0.10, grime=0.45),
    'iron': _fixed(lambda: _steel(IRON, 'iron', rust=0.03), edge=0.11, grime=0.35),
    'zinc': _fixed(lambda: _steel(Tone('#4a5152', '#697071', '#898f8c', '#a5a9a3', '#bfc1b8'), 'zinc', 0.55, 0.03), edge=0.07, grime=0.5),
    'chrome': _fixed(lambda: _steel(Tone('#3d474c', '#66737a', '#94a1a5', '#bfc8c8', '#dfe3df'), 'chrome', 0.6, 0.012), edge=0.08, grime=0.3),
    'brass': _fixed(lambda: _steel(Tone('#3b2f1a', '#635027', '#8d7539', '#b49a55', '#d2bf83'), 'brass', 0.55, 0.0), edge=0.09, grime=0.4),
    'copper': _fixed(lambda: _steel(Tone('#3a2219', '#65392a', '#94573f', '#b87c5e', '#d3a389'), 'copper', 0.55, 0.0), edge=0.08, grime=0.4),
    'rust': _fixed(lambda: _rust('rust'), edge=0.07, grime=0.25),
    'rubber': _fixed(lambda: _rubber('rubber'), edge=0.05, grime=0.35, dirt=DUST),
    'card': _fixed(lambda: _card('card'), edge=0.05, grime=0.4),
    'paper': _fixed(lambda: _paper('paper'), edge=0.02, grime=0.25),
    'glass': _fixed(lambda: _glass('glass'), edge=0.04, grime=0.5, ao=0.4),
    'leaf': _fixed(lambda: _leaf('leaf'), edge=0.0, grime=0.0, ao=0.6),
    'soil': _fixed(lambda: _soil('soil'), edge=0.03, grime=0.0),
    'wood': _fixed(lambda: _wood(Tone('#3a2d21', '#584532', '#776148', '#937c5f', '#ac977a'), 'wood'), edge=0.07, grime=0.45),
    'wood_up': _fixed(lambda: _wood(Tone('#3a2d21', '#584532', '#776148', '#937c5f', '#ac977a'), 'wood', 'y'), edge=0.07, grime=0.45),
    'ply': _fixed(lambda: _wood(Tone('#6a5236', '#8a6e49', '#a68a60', '#bba278', '#ccb68f'), 'ply', board=32), edge=0.05, grime=0.4),
    'foam': _fixed(lambda: _cloth(tone('#a89a6e'), 'foam', 0.0, 0.03), edge=0.03, grime=0.5),
    'canvas': _fixed(lambda: _cloth(tone('#77735a'), 'canvas', 0.02, 0.05), edge=0.05, grime=0.5),
    'sack': _fixed(lambda: _cloth(Tone('#4f4835', '#6e654b', '#8c8263', '#a59b7a', '#bab191'), 'sack', 0.035, 0.05), edge=0.05, grime=0.6),
}
FAMILIES = {
    'paint': lambda c: Mat(lambda: _paint(tone(c), c), edge=0.085, chip=RUST, chips=0.34, grime=0.5),
    'enamel': lambda c: Mat(lambda: _paint(tone(c), c + 'e', rust=0.008), edge=0.06, chip=IRON, chips=0.16, grime=0.45),
    'plastic': lambda c: Mat(lambda: _plastic(tone(c), c), edge=0.05, grime=0.45),
    'cloth': lambda c: Mat(lambda: _cloth(tone(c), c), edge=0.04, grime=0.5),
    'vinyl': lambda c: Mat(lambda: _cloth(tone(c), c + 'v', 0.0, 0.035), edge=0.06, grime=0.4),
    'timber': lambda c: Mat(lambda: _wood(tone(c, 1.1), c), edge=0.08, grime=0.45),
    'timber_up': lambda c: Mat(lambda: _wood(tone(c, 1.1), c, 'y'), edge=0.08, grime=0.45),
    'corrugated': lambda c: Mat(lambda: corrugated(2, 2, c, colour=tone(c), rust=0.2), edge=0.05, grime=0.4),
    'glow': lambda c: Mat(lambda: Paint(1, 1, 'glow', c).fill(tone(c, 0.6), 0.7), edge=0, grime=0, ao=0.25, lit=True),
    'flat': lambda c: Mat(lambda: Paint(1, 1, 'flat', c).fill(tone(c), 0.5), edge=0.05, grime=0.35),
}


@lru_cache(None)
def mat(name: str) -> Mat:
    """A material by name; {@code family:colour} for those that come in colours."""
    family, _, colour = name.partition(':')
    if name not in PLAIN and (family not in FAMILIES or not colour):
        raise KeyError(f'no material {name}: {", ".join(PLAIN)}, or one of {", ".join(FAMILIES)} with :colour')
    out = PLAIN[name]() if name in PLAIN else FAMILIES[family](colour)
    out.of = out.of or stuff.of_mat(name)
    return out


SHEETS = {
    'concrete': lambda: concrete(4, 4), 'concrete_old': lambda: overgrow(concrete(4, 4, 'old', age=0.95), 0.14),
    'plaster': lambda: plaster(4, 4), 'plaster_old': lambda: plaster(4, 4, 'old', peel=0.2, age=1.0),
    'plaster_green': lambda: plaster(4, 4, 'g', colour=tone('mint'), peel=0.1, age=0.7),
    'asphalt': lambda: asphalt(4, 4), 'corrugated': lambda: corrugated(4, 4),
    'corrugated_blue': lambda: corrugated(4, 4, 'b', colour=tone('blue'), rust=0.3),
    'tile': lambda: tile(4, 4), 'tile_small': lambda: tile(4, 4, 's', size=4, colour=tone('mint'), lost=0.04, age=0.8),
}

stuff.name_tones(sys.modules[__name__])
