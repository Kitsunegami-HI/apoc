"""A part of apoc-medical's body status HUD, as GUI sprites (1 texel = 1 GUI pixel):

- the figure: seven part masks (white, tinted by the code with the part's state colour), a shading overlay that gives
  them form, and a contour; seen from behind, as the HUD draws it (your left arm on the left);
- wound marks (5x5 glyphs in a 7x7 sprite): bleeding, fracture, burn, pain; grey when treated;
- the panel behind the figure (a nine-slice sprite) and the progress bar used while down or getting someone up.

The state colours are the choice: A 常规 (green to red, what the HUD draws now), B 灰烬 (calcite to amber to ember: no
traffic-light colours in an ash world), C 魔力 (pale blue to violet, bleeding in mana blue).
"""
from __future__ import annotations

import math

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
# GUI sprites, 1 texel = 1 GUI pixel, in the sprite atlas (textures/gui/sprites/hud/...). The figure is seen from behind
# (your left arm on the left) on a 32x64 canvas; its seven part masks, the shade and the outline share that canvas and
# origin, and are drawn in that order: masks tinted with HudMath.partColor, the shade over them, the outline last. The
# part bounds and the wound marks' places are fixed in #90 (and in hud/body.json, which the code reads).

FW, FH = 32, 64
DARK: Colour = (12, 12, 16, 235)

# Rows of each part: half-widths either side of the centre line (x 15.5) for the trunk and head, and (inner, outer)
# offsets from it for a limb, on the limb's side. Offsets count from 1 (1 is the column next to the centre line).
_HEAD = {0: 2, 1: 3, 2: 4, 3: 4, 4: 4, 5: 4, 6: 4, 7: 4, 8: 3, 9: 3, 10: 2, 11: 1, 12: 1}
_CHEST = {14: 5, 15: 7, 16: 8, 17: 8, 18: 8, 19: 8, 20: 8, 21: 7, 22: 7, 23: 7, 24: 6, 25: 6, 26: 6}
_ABDOMEN = {28: 5, 29: 5, 30: 5, 31: 5, 32: 6, 33: 6, 34: 6, 35: 6}
_ARM = {15: (10, 12), **{y: (10, 13) for y in range(16, 26)}, 26: (10, 12), 27: (11, 12),
        **{y: (11, 14) for y in range(28, 32)}, **{y: (11, 13) for y in range(32, 37)}, 37: (12, 13),
        **{y: (12, 14) for y in range(38, 42)}, 42: (13, 14)}
_LEG = {**{y: (2, 7) for y in range(37, 43)}, **{y: (2, 6) for y in range(43, 54)}, 54: (3, 6), 55: (3, 6),
        **{y: (3, 5) for y in range(56, 61)}, 61: (2, 6), 62: (2, 6), 63: (2, 6)}

MARKS = {
    'head': [(12, 2)],
    'chest': [(9, 15), (16, 15), (12, 20)],
    'abdomen': [(9, 28), (16, 28)],
    'left_arm': [(1, 16), (1, 24), (2, 32)],
    'right_arm': [(24, 16), (24, 24), (23, 32)],
    'left_leg': [(8, 38), (8, 46), (9, 54)],
    'right_leg': [(17, 38), (17, 46), (16, 54)],
}
"""Where each part's wound marks go: the top-left corner of a 7x7 mark, on the figure's canvas (#90)."""
PADDING = 3
"""How far the panel reaches past the figure on every side (#90)."""


def body_mask(name: str) -> Canvas:
    """A part's mask: white where the part is."""
    c = Canvas(FW, FH)

    def both(y, k):
        c.put(15 - k, y, WHITE)
        c.put(16 + k, y, WHITE)

    def one(y, k, right):
        c.put(16 + k if right else 15 - k, y, WHITE)

    rows = {'head': _HEAD, 'chest': _CHEST, 'abdomen': _ABDOMEN}.get(name)
    if rows:
        for y, r in rows.items():
            for k in range(r):
                both(y, k)
    else:
        right = name.startswith('right')
        for y, (a, b) in (_ARM if name.endswith('arm') else _LEG).items():
            for k in range(a - 1, b):
                one(y, k, right)
    return c


def _union() -> Canvas:
    u = Canvas(FW, FH)
    for p in PARTS:
        u.paste(body_mask(p), 0, 0)
    return u


def body_shade() -> Canvas:
    """The form over the tinted parts: light from the top left, shadow on the bottom right of every part, and the
    anatomy of a back seen from behind (skull and neck, shoulder blades and spine, the small of the back, elbows and
    wrists, the backs of the knees, calves and heels)."""
    lo, hi = (0, 0, 0, 0), (255, 255, 255, 0)

    def a(c, alpha):
        return c[:3] + (alpha,)

    out = Canvas(FW, FH)
    masks = {p: body_mask(p) for p in PARTS}
    for m in masks.values():
        for y in range(FH):
            for x in range(FW):
                if not m.opaque(x, y):
                    continue
                left, up = not m.opaque(x - 1, y), not m.opaque(x, y - 1)
                right, down = not m.opaque(x + 1, y), not m.opaque(x, y + 1)
                if left or up:
                    out.put(x, y, a(hi, 80))
                elif right or down:
                    out.put(x, y, a(lo, 95))
                elif not m.opaque(x + 2, y):
                    out.put(x, y, a(lo, 40))

    def shadow(pts, alpha=70):
        for x, y in pts:
            out.put(x, y, a(lo, alpha))

    def light(pts, alpha=55):
        for x, y in pts:
            out.put(x, y, a(hi, alpha))

    # Head: the back of the skull lit high on the left, the neck in its shadow.
    light([(13, 2), (14, 2), (13, 3), (13, 4)], 70)
    shadow([(14, 10), (15, 10), (16, 10), (17, 10), (15, 11), (16, 11)], 80)
    shadow([(18, 5), (18, 6), (18, 7)], 45)
    # Chest (the upper back): the trapezius sloping to the shoulders, the shoulder blades, the spine.
    light([(11, 15), (12, 15), (10, 16), (11, 16)], 65)
    for y in range(16, 27):
        out.put(15, y, a(lo, 85))
        out.put(16, y, a(lo, 45))
    for x0, s in ((10, 1), (17, 1)):
        light([(x0 + 1, 18), (x0 + 2, 18), (x0 + 3, 18), (x0 + 1, 19)], 50)
        shadow([(x0, 21), (x0 + 1, 22), (x0 + 2, 22), (x0 + 3, 21)], 75)
    shadow([(10, 25), (11, 26), (20, 25), (21, 26)], 50)
    # Abdomen (the small of the back): the spine running on, the hollow above the hips, the waist in shade.
    for y in range(28, 34):
        out.put(15, y, a(lo, 70))
        out.put(16, y, a(lo, 35))
    shadow([(13, 33), (14, 34), (17, 34), (18, 33)], 60)
    light([(11, 29), (12, 29), (11, 30)], 50)
    # Arms: the shoulder cap lit, the elbow's crease, the wrist, the hand a shade darker.
    for right in (False, True):
        def m(x):
            return 31 - x if right else x
        light([(m(5), 16), (m(5), 17), (m(4), 17)], 60)
        shadow([(m(4), 27), (m(5), 27), (m(5), 28)], 80)
        shadow([(m(2), 37), (m(3), 37), (m(4), 37)], 85)
        shadow([(m(3), 40), (m(3), 41)], 45)
    # Legs: the fold under the seat, the backs of the knees, the calves lit, the heels.
    for right in (False, True):
        def m(x):
            return 31 - x if right else x
        shadow([(m(10), 38), (m(11), 38), (m(12), 38), (m(13), 38)], 55)
        shadow([(m(11), 48), (m(12), 48), (m(13), 48)], 85)
        light([(m(10), 50), (m(10), 51), (m(10), 52), (m(11), 50)], 60)
        shadow([(m(12), 59), (m(12), 60)], 55)
        shadow([(m(10), 61), (m(11), 61), (m(12), 61), (m(13), 61)], 70)
    return out


def body_outline() -> Canvas:
    """A dark line round every part, in the gaps between them; where a part meets the canvas's edge (the top of the
    head, the soles), the line takes the part's own edge row."""
    out = Canvas(FW, FH)
    masks = [body_mask(p) for p in PARTS]
    union = _union()
    for y in range(FH):
        for x in range(FW):
            if union.opaque(x, y):
                if y in (0, FH - 1):
                    out.put(x, y, DARK)
                continue
            if any(m.opaque(x + dx, y + dy) for m in masks for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                out.put(x, y, DARK)
    return out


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
    """apoc-medical's body HUD sprites (#90): ``textures/gui/sprites/hud/...`` and ``hud/body.json``."""
    import json
    from .export import assets
    a = assets(root, 'medical', 'apoc_medical')
    s = a / 'textures/gui/sprites/hud'
    out = [body_mask(p).save(s / 'body' / f'{p}.png') for p in PARTS]
    out += [body_shade().save(s / 'body/shade.png'), body_outline().save(s / 'body/outline.png')]
    out += [wound_mark(k).save(s / 'wound' / f'{k}.png') for k in WOUND_GLYPHS]
    out += [panel().save(s / 'panel.png'), bar_background().save(s / 'bar_background.png'),
            bar_progress().save(s / 'bar_progress.png')]
    marks = ',' .join(chr(10) + f'    "{p}": ' + json.dumps([list(xy) for xy in MARKS[p]]) for p in PARTS)
    texts = {s / 'panel.png.mcmeta': json.dumps(PANEL_MCMETA, indent=2),
             a / 'hud/body.json': '{' + chr(10) + f'  "padding": {PADDING},' + chr(10) + '  "marks": {' + marks + chr(10) + '  }' + chr(10) + '}'}
    for path, text in texts.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text + chr(10), encoding='utf-8')
        out.append(path)
    return out
