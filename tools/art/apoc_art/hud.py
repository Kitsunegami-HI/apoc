"""A part of apoc-medical's body status HUD, as GUI sprites (1 texel = 1 GUI pixel):

- the figure: seven part masks (white, tinted by the code with the part's state colour), a shading overlay that gives
  them form, and a contour; a block person seen from the front and mirrored, so your left arm is on the left (#131,
  blockfig.py);
- wound marks (5x5 glyphs in a 7x7 sprite): bleeding, fracture, burn, pain; grey when treated;
- the panel behind the figure (a nine-slice sprite) and the progress bar used while down or getting someone up.

The state colours are the choice: A 常规 (green to red, what the HUD draws now), B 灰烬 (calcite to amber to ember: no
traffic-light colours in an ash world), C 魔力 (pale blue to violet, bleeding in mana blue).
"""
from __future__ import annotations

import math

from . import blockfig
from . import palette as P
from .palette import rgb
from .px import Canvas, Colour, mix

W, H = 20, 40
WHITE: Colour = (255, 255, 255, 255)

# Parts in the HUD's order (apoc-medical Part.ALL): head, chest, abdomen, left arm, right arm, left leg, right leg.
PARTS = ('head', 'chest', 'abdomen', 'left_arm', 'right_arm', 'left_leg', 'right_leg')


def part_mask(name: str) -> Canvas:
    c = Canvas(W, H)
    if name == 'head':
        for y in range(0, 8):
            for x in range(W):
                if ((x + 0.5 - 10) / 3.5) ** 2 + ((y + 0.5 - 4) / 4.0) ** 2 <= 1:
                    c.put(x, y, WHITE)
    elif name == 'chest':
        for y in range(9, 16):
            inset = 0 if y < 11 else (y - 11) // 2 + 1
            c.rect(5 + inset, y, 14 - inset, y, WHITE)
        c.rect(6, 9, 13, 9, WHITE)
        c.put(5, 9, None)
    elif name == 'abdomen':
        for y in range(17, 22):
            c.rect(7, y, 12, y, WHITE)
    elif name in ('left_arm', 'right_arm'):
        pts = []
        for y in range(10, 24):
            x = 3 if y < 17 else 2
            pts += [(x, y), (x - 1, y)] if y < 17 else [(x, y), (x + 1, y)] if y < 22 else [(x, y), (x + 1, y)]
        if name == 'right_arm':
            pts = [(W - 1 - x, y) for x, y in pts]
        c.points(pts, WHITE)
    elif name in ('left_leg', 'right_leg'):
        for y in range(23, 40):
            x0 = 6 if y < 32 else 7
            x1 = 9 if y < 32 else 9
            if y >= 38:
                x0, x1 = 6, 9  # the foot
            if name == 'right_leg':
                x0, x1 = W - 1 - x1, W - 1 - x0
            c.rect(x0, y, x1, y, WHITE)
    return c


def shading() -> Canvas:
    """Laid over the tinted parts: light on each part's top-left edge, shadow on its bottom-right edge."""
    union = Canvas(W, H)
    masks = [part_mask(p) for p in PARTS]
    out = Canvas(W, H)
    for m in masks:
        for y in range(H):
            for x in range(W):
                if not m.opaque(x, y):
                    continue
                if not m.opaque(x - 1, y) or not m.opaque(x, y - 1):
                    out.put(x, y, (255, 255, 255, 70))
                elif not m.opaque(x + 1, y) or not m.opaque(x, y + 1):
                    out.put(x, y, (0, 0, 0, 80))
    return out


def contour() -> Canvas:
    """A dark line round every part (drawn under them, so the gaps between parts read)."""
    c = Canvas(W + 2, H + 2)
    masks = [part_mask(p) for p in PARTS]
    for m in masks:
        for y in range(H):
            for x in range(W):
                if m.opaque(x, y):
                    for dx in (-1, 0, 1):
                        for dy in (-1, 0, 1):
                            c.put(x + 1 + dx, y + 1 + dy, (8, 8, 12, 210))
    return c


GLYPHS = {
    'bleed': ['..X..', '.XX..', 'XXXX.', 'XXXXX', '.XXX.'],
    'fracture': ['...XX', '..XX.', '.XXX.', '.XX..', 'XX...'],
    'burn': ['..X..', '.XX.X', '.XXXX', 'XXXXX', '.XXX.'],
    'pain': ['X.X.X', '.XXX.', 'XXXXX', '.XXX.', 'X.X.X'],
}


def glyph(kind: str, col: Colour) -> Canvas:
    """A 5x5 mark in a 7x7 sprite with a dark ring, lit on its top left."""
    c = Canvas(7, 7)
    rows = GLYPHS[kind]
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == 'X':
                c.put(x + 1, y + 1, col)
    hi = mix(col, WHITE, 0.45)
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == 'X' and (x == 0 or row[x - 1] != 'X') and (y == 0 or rows[y - 1][x] != 'X'):
                c.put(x + 1, y + 1, hi)
    ring = Canvas(7, 7)
    for y in range(7):
        for x in range(7):
            if c.opaque(x, y):
                continue
            if any(c.opaque(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                ring.put(x, y, (10, 9, 14, 230))
    ring.paste(c, 0, 0)
    return ring


def panel() -> Canvas:
    """A nine-slice panel, 16x16 with 4-texel borders: dark glass, an iron line, copper corner brackets."""
    c = Canvas(16, 16, (13, 14, 18, 190))
    for i in range(16):
        for x, y in ((i, 0), (i, 15), (0, i), (15, i)):
            c.put(x, y, P.IRON[2])
    for i in range(1, 15):
        c.put(i, 1, (255, 255, 255, 18))
    for cx, cy, sx, sy in ((0, 0, 1, 1), (15, 0, -1, 1), (0, 15, 1, -1), (15, 15, -1, -1)):
        for k in range(4):
            c.put(cx + sx * k, cy, P.COPPER[5 if k < 2 else 4])
            c.put(cx, cy + sy * k, P.COPPER[4 if k < 2 else 3])
    return c


def bar(progress: float, fill: Colour) -> Canvas:
    """82x5: a frame with copper end caps round an 80x3 track, filled to {@code progress}."""
    c = Canvas(82, 5)
    c.rect(1, 0, 80, 4, (10, 10, 14, 220))
    c.rect(1, 1, 80, 3, (32, 34, 40, 255))
    n = round(80 * progress)
    if n:
        c.rect(1, 1, n, 3, fill)
        c.rect(1, 1, n, 1, mix(fill, WHITE, 0.35))
        c.rect(1, 3, n, 3, mix(fill, (0, 0, 0, 255), 0.3))
    for x in (0, 81):
        c.rect(x, 0, x, 4, P.COPPER[4])
        c.put(x, 0, P.COPPER[6])
    return c


# --- Colours -------------------------------------------------------------------------------------------------------------

WOUND_COLOURS = {
    'A': {'bleed': '#c0352c', 'heavy_bleed': '#8a1410', 'fracture': '#ecebe0', 'burn': '#ef8a2c', 'pain': '#b479e2'},
    'B': {'bleed': '#a8988a', 'heavy_bleed': '#5d524c', 'fracture': '#ecebe0', 'burn': '#d9703a', 'pain': '#c9b28a'},
    'C': {'bleed': '#5f86f0', 'heavy_bleed': '#3445b8', 'fracture': '#ecebe0', 'burn': '#e98a4a', 'pain': '#c08af2'},
}


def state_colour(scheme: str, f: float, heavy: bool, disabled: bool = False, lethal: bool = False) -> Colour:
    """Like HudMath.partColor: heavily hurt parts run from worst to the middle of the ramp, lightly hurt ones from the
    middle to the best."""
    s = P.HEALTH_SCHEMES[scheme]
    if lethal:
        return rgb(s['lethal'])
    if disabled:
        return rgb(s['disabled'])
    r = [rgb(h) for h in s['ramp']]
    t = (f / 0.5) * 0.5 if heavy else 0.5 + (f - 0.5)
    t = max(0.0, min(1.0, t)) * (len(r) - 1)
    i = min(len(r) - 2, int(t))
    return mix(r[i], r[i + 1], t - i)


# An example body for the samples: (fraction of max, heavy, disabled, lethal, wounds).
EXAMPLE = {
    'head': (1.0, False, False, False, []),
    'chest': (0.62, False, False, False, ['pain']),
    'abdomen': (0.35, True, False, False, ['bleed']),
    'left_arm': (0.45, True, False, False, ['fracture']),
    'right_arm': (0.9, False, False, False, []),
    'left_leg': (0.0, True, True, False, ['bleed', 'burn']),
    'right_leg': (0.75, False, False, False, []),
}


def figure(scheme: str, state=None) -> Canvas:
    """The figure as the HUD would draw it: contour, tinted parts, shading, wound marks."""
    state = state or EXAMPLE
    c = Canvas(W + 2, H + 2)
    c.paste(contour(), 0, 0)
    for name in PARTS:
        f, heavy, disabled, lethal, _ = state[name]
        col = state_colour(scheme, f, heavy, disabled, lethal)
        m = part_mask(name)
        for y in range(H):
            for x in range(W):
                if m.opaque(x, y):
                    c.put(x + 1, y + 1, col)
    c.paste(shading(), 1, 1)
    return c


def nine_slice(p: Canvas, w: int, h: int, border: int = 4) -> Canvas:
    c = Canvas(w, h)
    mid = p.w - 2 * border
    for y in range(h):
        for x in range(w):
            sx = x if x < border else p.w - (w - x) if x >= w - border else border + (x - border) % mid
            sy = y if y < border else p.h - (h - y) if y >= h - border else border + (y - border) % mid
            c.put(x, y, p.get(sx, sy))
    return c


# Where a wound's pip sits on each part (figure coordinates), as BodyHud lays them: side by side in a wide part, one
# under another in a narrow one.
PIP_AT = {'head': (8, 2), 'chest': (7, 10), 'abdomen': (8, 18), 'left_arm': (1, 12), 'right_arm': (16, 12),
          'left_leg': (6, 25), 'right_leg': (10, 25)}


def mock(scheme: str) -> Canvas:
    """Panel and figure with a pip per wound, as in the HUD's top-left corner. The wound list beside it is text in the
    game's font, so the sample sheet draws it separately."""
    c = nine_slice(panel(), 28, 50)
    c.paste(figure(scheme), 3, 4)
    colours = WOUND_COLOURS[scheme]
    for name, (px, py) in PIP_AT.items():
        wide = name in ('head', 'chest', 'abdomen')
        for k, kind in enumerate(EXAMPLE[name][4]):
            x, y = 4 + px + (k * 3 if wide else 0), 5 + py + (0 if wide else k * 3)
            col = rgb(colours[kind])
            c.rect(x, y, x + 1, y + 1, col)
            c.put(x, y, mix(col, WHITE, 0.4))
    return c


# --- The body HUD's sprites, as apoc-medical draws them (decision 34: A 常规, larger and more detailed; #90) -----------
#
# GUI sprites, 1 texel = 1 GUI pixel, in the sprite atlas (textures/gui/sprites/hud/...). The figure is the block person
# of #131 (blockfig.py): seven part masks, the shade and the outline on one 34x66 canvas, drawn in that order. Where the
# wound marks go (hud/body.json) is apoc-medical's, laid out to match the figure.


WOUND_GLYPHS = {
    'light_bleed': ['..X..', '.XX..', 'XXXX.', 'XXXXX', '.XXX.'],
    'heavy_bleed': ['..X..', '.XXX.', '.XXX.', '.....', 'XXXXX'],
    'fracture': ['...XX', '..XX.', '.XXX.', '.XX..', 'XX...'],
    'burn': ['..X..', '.XX.X', '.XXXX', 'XXXXX', '.XXX.'],
    'pain': ['X.X.X', '.XXX.', 'XXXXX', '.XXX.', 'X.X.X'],
    'unknown': ['.XXX.', 'X...X', '..XX.', '.....', '..X..'],
}
"""The wound marks, 5x5 inside the 7x7 sprite (apoc-medical's five injuries, and one for any injury a pack adds)."""


def wound_mark(kind: str) -> Canvas:
    """A 7x7 mark for the code to tint: light grey, white on its top-left edges, a dark ring that tinting keeps dark."""
    rows = WOUND_GLYPHS[kind]
    body, top = (214, 214, 214, 255), WHITE
    c = Canvas(7, 7)
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != 'X':
                continue
            lit = (x == 0 or row[x - 1] != 'X') or (y == 0 or rows[y - 1][x] != 'X')
            c.put(x + 1, y + 1, top if lit else body)
    ring = Canvas(7, 7)
    for y in range(7):
        for x in range(7):
            if not c.opaque(x, y) and any(c.opaque(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                ring.put(x, y, (10, 9, 14, 235))
    ring.paste(c, 0, 0)
    return ring


def bar_background() -> Canvas:
    """82x5: the track a progress bar runs in, with copper end caps."""
    c = Canvas(82, 5)
    c.rect(1, 0, 80, 4, (10, 10, 14, 225))
    c.rect(1, 1, 80, 3, (32, 34, 40, 255))
    c.rect(1, 1, 80, 1, (40, 42, 49, 255))
    for x in (0, 81):
        c.rect(x, 0, x, 4, P.COPPER[4])
        c.put(x, 0, P.COPPER[6])
        c.put(x, 4, P.COPPER[2])
    return c


def bar_progress() -> Canvas:
    """82x5, the same place as the background: the fill, white for the code to tint, only inside the track (the code
    shows its left part, so it has no end caps)."""
    c = Canvas(82, 5)
    c.rect(1, 1, 80, 1, WHITE)
    c.rect(1, 2, 80, 2, (222, 222, 222, 255))
    c.rect(1, 3, 80, 3, (170, 170, 170, 255))
    return c


PANEL_MCMETA = {'gui': {'scaling': {'type': 'nine_slice', 'width': 16, 'height': 16, 'border': 4}}}


def export(root) -> list:
    """apoc-medical's body HUD sprites (#90, #131): ``textures/gui/sprites/hud/...``."""
    import json
    from .export import assets
    s = assets(root, 'medical', 'apoc_medical') / 'textures/gui/sprites/hud'
    out = [blockfig.mask(p).save(s / 'body' / f'{p}.png') for p in blockfig.PARTS]
    out += [blockfig.shade().save(s / 'body/shade.png'), blockfig.outline().save(s / 'body/outline.png')]
    out += [wound_mark(k).save(s / 'wound' / f'{k}.png') for k in WOUND_GLYPHS]
    out += [panel().save(s / 'panel.png'), bar_background().save(s / 'bar_background.png'),
            bar_progress().save(s / 'bar_progress.png')]
    mcmeta = s / 'panel.png.mcmeta'
    mcmeta.write_text(json.dumps(PANEL_MCMETA, indent=2) + chr(10), encoding='utf-8')
    out.append(mcmeta)
    return out
