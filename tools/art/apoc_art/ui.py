"""apoc-ui's three skins (#133): per skin, GUI sprites (1 texel = 1 GUI pixel, nine-slice where a piece stretches) and
a style json with the text colours and sizes the widgets lay out with. The format is in apoc-ui/README.md.

- ``copper``, 方舟铜铆, the default: the ark's plating. Dark iron plates, a riveted copper frame, copper buttons; the
  body HUD's panel is the same family (dark glass, iron line, copper brackets).
- ``ledger``, 配给票据, for the medical screen: the ration office's paper. Calcite paper, ink rules, folder tabs, a red
  stamp for what you act on; the same paper and stamp as the scrip (decision 34, C 票据).
- ``arcane``, 魔导终端, for the shelves of the arcane traders: a mana terminal. Smoked glass, thin blue-violet light
  lines, cut corners, segmented gauges; the mana colours of the spell cores and cracks.
"""
from __future__ import annotations

import json
from pathlib import Path

from . import palette as P
from .px import Canvas, Colour, h01, mix

# Every sprite: its size and nine-slice border (None: drawn at its own size). The same set and sizes for every skin,
# so the layout code does not care which one it draws.
SPRITES = {
    'panel': (32, 32, 8),
    'title': (32, 16, 4),
    'close': (11, 11, None), 'close_hover': (11, 11, None), 'close_pressed': (11, 11, None),
    'button': (32, 16, 4), 'button_hover': (32, 16, 4), 'button_pressed': (32, 16, 4), 'button_disabled': (32, 16, 4),
    'tab': (32, 15, 4), 'tab_hover': (32, 15, 4), 'tab_selected': (32, 15, 4),
    'inset': (16, 16, 4),
    'row': (32, 20, 3), 'row_alt': (32, 20, 3), 'row_hover': (32, 20, 3), 'row_selected': (32, 20, 3),
    'row_disabled': (32, 20, 3),
    'scroll_track': (6, 16, 2), 'scroller': (6, 16, 2),
    'slot': (18, 18, None), 'slot_hover': (18, 18, None), 'slot_large': (26, 26, None),
    'progress_track': (16, 7, 3), 'progress_fill': (16, 7, 2),
    'field': (16, 14, 3),
    'tooltip': (16, 16, 4),
}

SPACING = {'frame': 4, 'padding': 8, 'gap': 4, 'title_height': 16, 'tab_height': 15, 'row_height': 20,
           'header_height': 12, 'button_height': 16, 'slot': 18, 'scrollbar': 6, 'close_size': 11, 'field_height': 14,
           'progress_height': 7, 'icon_gap': 4}
"""The sizes apoc-ui lays out with, the same in every skin (they follow the sprites); each adds pressed_dy."""


def a(c: Colour, alpha: int) -> Colour:
    return c[:3] + (alpha,)


def hexc(s: str, alpha: int = 255) -> Colour:
    s = s.lstrip('#')
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), alpha)


def frame(c: Canvas, x0, y0, x1, y1, col, top=True, bottom=True, left=True, right=True) -> None:
    if top:
        c.hline(x0, x1, y0, col)
    if bottom:
        c.hline(x0, x1, y1, col)
    if left:
        c.vline(x0, y0, y1, col)
    if right:
        c.vline(x1, y0, y1, col)


def tint(c: Canvas, x0, y0, x1, y1, col) -> None:
    """Lays a translucent colour over what is drawn (put would replace it, and let the world show through)."""
    t = Canvas(c.w, c.h)
    t.rect(x0, y0, x1, y1, col)
    c.paste(t, 0, 0)


def bevel(c: Canvas, x0, y0, x1, y1, light, dark) -> None:
    """Light on the top and left edge, dark on the bottom and right."""
    c.hline(x0, x1, y0, light)
    c.vline(x0, y0, y1, light)
    c.hline(x0, x1, y1, dark)
    c.vline(x1, y0, y1, dark)


def cut_corners(c: Canvas, k: int = 1) -> None:
    """Clears a k-texel diagonal off each corner."""
    for i in range(k):
        for j in range(k - i):
            for x, y in ((i, j), (c.w - 1 - i, j), (i, c.h - 1 - j), (c.w - 1 - i, c.h - 1 - j)):
                c.put(x, y, (0, 0, 0, 0))
                c.img.putpixel((x, y), (0, 0, 0, 0))


# --- copper 方舟铜铆 ----------------------------------------------------------------------------------------------------

def copper() -> dict[str, Canvas]:
    I, Cu, T = P.IRON, P.COPPER, P.TUFF
    plate = (30, 32, 36, 248)
    s = {}

    c = Canvas(32, 32, plate)
    for y in range(32):
        if y % 2:
            c.hline(0, 31, y, (33, 35, 39, 248))
    frame(c, 0, 0, 31, 31, I[0])
    bevel(c, 1, 1, 30, 30, Cu[5], Cu[2])
    bevel(c, 2, 2, 29, 29, Cu[4], Cu[3])
    frame(c, 3, 3, 28, 28, I[0])
    for rx, ry in ((5, 5), (25, 5), (5, 25), (25, 25)):
        c.put(rx, ry, Cu[6])
        c.put(rx + 1, ry, Cu[4])
        c.put(rx, ry + 1, Cu[4])
        c.put(rx + 1, ry + 1, Cu[2])
        tint(c, rx + 2, ry + 1, rx + 2, ry + 1, a(I[0], 160))
        tint(c, rx + 1, ry + 2, rx + 1, ry + 2, a(I[0], 160))
    s['panel'] = c

    c = Canvas(32, 16, (21, 22, 25, 255))
    c.hline(0, 31, 0, I[2])
    c.hline(0, 31, 14, Cu[3])
    c.hline(0, 31, 15, I[0])
    s['title'] = c

    def close(fill, x_col, light, dark):
        c = Canvas(11, 11, fill)
        frame(c, 0, 0, 10, 10, I[0])
        bevel(c, 1, 1, 9, 9, light, dark)
        for i in range(5):
            c.put(3 + i, 3 + i, x_col)
            c.put(7 - i, 3 + i, x_col)
        cut_corners(c)
        return c
    s['close'] = close(Cu[3], I[0], Cu[5], Cu[1])
    s['close_hover'] = close(Cu[4], (255, 241, 222, 255), Cu[6], Cu[2])
    s['close_pressed'] = close(Cu[2], (255, 241, 222, 255), Cu[1], Cu[3])

    def button(fill, top, left, bottom, right, inner=None):
        c = Canvas(32, 16, fill)
        frame(c, 0, 0, 31, 15, I[0])
        c.hline(1, 30, 1, top)
        c.vline(1, 1, 14, left)
        c.hline(1, 30, 14, bottom)
        c.vline(30, 2, 14, right)
        if inner:
            c.hline(2, 29, 2, inner)
        cut_corners(c)
        return c
    s['button'] = button(Cu[3], Cu[5], Cu[4], Cu[1], Cu[2])
    s['button_hover'] = button(Cu[4], Cu[6], Cu[5], Cu[2], Cu[3], inner=mix(Cu[4], Cu[6], 0.4))
    s['button_pressed'] = button(Cu[2], Cu[1], Cu[1], Cu[3], Cu[3])
    s['button_disabled'] = button(T[2], T[3], T[3], T[1], T[1])

    inset_fill = (22, 23, 26, 255)

    def tab(fill, top, accent=None):
        c = Canvas(32, 15, fill)
        frame(c, 0, 0, 31, 14, I[0], bottom=False)
        c.hline(1, 30, 1, top)
        if accent:
            c.hline(1, 30, 1, accent)
            c.hline(1, 30, 2, mix(accent, fill, 0.5))
        else:
            c.hline(0, 31, 14, I[0])
        cut_corners(c)
        return c
    s['tab'] = tab(I[2], I[3])
    s['tab_hover'] = tab(I[3], I[4])
    s['tab_selected'] = tab(inset_fill, I[2], accent=Cu[4])

    c = Canvas(16, 16, inset_fill)
    bevel(c, 0, 0, 15, 15, I[0], I[3])
    s['inset'] = c

    def row(fill, edge=None, left=None):
        c = Canvas(32, 20, fill)
        c.hline(0, 31, 19, (40, 42, 47, 255))
        if edge:
            frame(c, 0, 0, 31, 19, edge)
        if left:
            c.vline(0, 0, 19, left)
            c.vline(1, 0, 19, a(left, 120))
        return c
    s['row'] = row((0, 0, 0, 0))
    s['row_alt'] = row((255, 255, 255, 7))
    s['row_hover'] = row(a(I[2], 210), left=Cu[4])
    s['row_selected'] = row((58, 40, 28, 235), edge=Cu[4])
    s['row_disabled'] = row((0, 0, 0, 70))

    c = Canvas(6, 16, (16, 17, 20, 255))
    frame(c, 0, 0, 5, 15, I[1])
    s['scroll_track'] = c
    c = Canvas(6, 16, Cu[3])
    bevel(c, 0, 0, 5, 15, Cu[5], Cu[1])
    s['scroller'] = c

    def slot(size, fill, light, dark, ticks=None):
        c = Canvas(size, size, fill)
        bevel(c, 0, 0, size - 1, size - 1, dark, light)
        if ticks:
            for x, y, dx, dy in ((1, 1, 1, 1), (size - 2, 1, -1, 1), (1, size - 2, 1, -1), (size - 2, size - 2, -1, -1)):
                c.put(x, y, ticks)
                c.put(x + dx, y, ticks)
                c.put(x, y + dy, ticks)
        return c
    s['slot'] = slot(18, (27, 28, 32, 255), I[3], I[0])
    s['slot_hover'] = slot(18, (52, 55, 61, 255), Cu[4], I[0])
    s['slot_large'] = slot(26, (27, 28, 32, 255), I[3], I[0], ticks=Cu[4])

    c = Canvas(16, 7, (16, 17, 20, 255))
    frame(c, 0, 0, 15, 6, I[0])
    c.hline(1, 14, 1, (10, 10, 12, 255))
    s['progress_track'] = c
    c = Canvas(16, 7)
    c.rect(1, 1, 14, 5, Cu[5])
    c.hline(1, 14, 1, Cu[6])
    c.hline(1, 14, 5, Cu[3])
    s['progress_fill'] = c

    c = Canvas(16, 14, (16, 17, 20, 255))
    bevel(c, 0, 0, 15, 13, I[0], I[3])
    c.hline(1, 14, 12, Cu[3])
    s['field'] = c

    c = Canvas(16, 16, (18, 19, 22, 255))
    frame(c, 0, 0, 15, 15, Cu[3])
    frame(c, 1, 1, 14, 14, I[0])
    cut_corners(c)
    s['tooltip'] = c
    return s


COPPER = {
    'name': '方舟铜铆',
    'shadow': True,
    'text': {
        'title': '#EFBB8E', 'body': '#E2DCD0', 'muted': '#8E8C86', 'header': '#8E8C86',
        'price': '#F0C060', 'price_short': '#E06050', 'limit': '#9CC0A8', 'limit_out': '#E06050',
        'positive': '#8CD08C', 'negative': '#E07060',
        'button': '#FFF1DE', 'button_hover': '#FFFFFF', 'button_disabled': '#A09C94',
        'tab': '#A8A49C', 'tab_selected': '#FFE8CC', 'tooltip_title': '#EFBB8E',
        'warning': '#E8B34A',
    },
    'lines': {'divider': '#3A3C42', 'strike': '#E06050', 'focus': '#E39A5C'},
    'fills': {'backdrop': '#A00E0F12', 'slot_dim': '#B0121316', 'drop_hint': '#348CD08C', 'drop_ok': '#608CD08C',
              'drop_denied': '#60E07060'},
    'spacing': SPACING | {'pressed_dy': 1},
    'timing': {'transition_ms': 450, 'delta_ms': 1400},
}


# --- ledger 配给票据 ----------------------------------------------------------------------------------------------------

PAPER = hexc('#E2D9C3')
PAPER_LIGHT = hexc('#ECE5D2')
PAPER_DARK = hexc('#CFC4AA')
MANILA = hexc('#D2BE92')
INK = hexc('#2B2622')
INK_FADED = hexc('#A69B88')
STAMP = hexc('#A3322A')
RULE = hexc('#BDB198')
POCKET = hexc('#9A8C74')


def paper(c: Canvas, x0, y0, x1, y1, base: Colour, key: str, amount: float = 5) -> None:
    """Paper with a faint fibre: a repeatable noise on top of the base colour."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            n = (h01(key, x, y) - 0.5) * amount + (h01(key, 'row', y) - 0.5) * amount * 0.6
            c.put(x, y, tuple(max(0, min(255, round(base[i] + n))) for i in range(3)) + (base[3],))


def ledger() -> dict[str, Canvas]:
    s = {}

    c = Canvas(32, 32)
    paper(c, 0, 0, 31, 31, PAPER, 'panel')
    frame(c, 0, 0, 31, 31, INK)
    frame(c, 3, 3, 28, 28, mix(PAPER, INK, 0.8))
    for x, y in ((3, 3), (28, 3), (3, 28), (28, 28)):
        c.put(x, y, (0, 0, 0, 0))
        c.put(x, y, PAPER)
    for cx, cy in ((5, 5), (26, 5), (5, 26), (26, 26)):
        c.put(cx, cy, STAMP)
    s['panel'] = c

    # A form's header: manila with an ink double rule under it (the title and anything beside it are ink, as on paper).
    c = Canvas(32, 16)
    paper(c, 0, 0, 31, 15, MANILA, 'title', 3)
    c.hline(0, 31, 13, INK)
    c.hline(0, 31, 15, INK)
    c.hline(0, 31, 14, mix(MANILA, INK, 0.25))
    s['title'] = c

    def close(fill, x_col, edge):
        c = Canvas(11, 11, fill)
        frame(c, 0, 0, 10, 10, edge)
        for i in range(5):
            c.put(3 + i, 3 + i, x_col)
            c.put(7 - i, 3 + i, x_col)
        return c
    s['close'] = close(PAPER_LIGHT, STAMP, STAMP)
    s['close_hover'] = close(STAMP, PAPER_LIGHT, STAMP)
    s['close_pressed'] = close(hexc('#7E241E'), PAPER_LIGHT, hexc('#7E241E'))

    def button(fill, edge, shadow=True, dashed=False, key='b'):
        c = Canvas(32, 16)
        dx = 0 if shadow else 1
        if shadow:
            c.rect(1, 1, 31, 15, a(INK, 110))
        paper(c, dx, dx, 30 + dx, 14 + dx, fill, key, 3)
        if dashed:
            for x in range(dx, 31 + dx):
                if x % 2 == 0:
                    c.put(x, dx, edge)
                    c.put(x, 14 + dx, edge)
            for y in range(dx, 15 + dx):
                if y % 2 == 0:
                    c.put(dx, y, edge)
                    c.put(30 + dx, y, edge)
        else:
            frame(c, dx, dx, 30 + dx, 14 + dx, edge)
        return c
    s['button'] = button(PAPER_LIGHT, INK)
    s['button_hover'] = button(hexc('#F3E1D6'), STAMP)
    s['button_pressed'] = button(hexc('#E0CDBA'), STAMP, shadow=False)
    s['button_disabled'] = button(hexc('#D8CFBA'), INK_FADED, shadow=False, dashed=True)

    def tab(fill, open_bottom=False):
        c = Canvas(32, 15)
        paper(c, 0, 0, 31, 14, fill, 'tab', 3)
        frame(c, 0, 0, 31, 14, INK, bottom=not open_bottom)
        for x, y in ((0, 0), (31, 0)):
            c.put(x, y, (0, 0, 0, 0))
            c.img.putpixel((x, y), (0, 0, 0, 0))
        c.put(1, 1, INK)
        c.put(30, 1, INK)
        return c
    s['tab'] = tab(MANILA)
    s['tab_hover'] = tab(hexc('#DDCBA2'))
    s['tab_selected'] = tab(PAPER_LIGHT, open_bottom=True)

    c = Canvas(16, 16)
    paper(c, 0, 0, 15, 15, PAPER_LIGHT, 'inset', 3)
    frame(c, 0, 0, 15, 15, INK)
    s['inset'] = c

    def row(fill, edge=None, rule=RULE):
        c = Canvas(32, 20, fill)
        c.hline(0, 31, 19, rule)
        if edge:
            frame(c, 0, 0, 31, 19, edge)
        return c
    s['row'] = row((0, 0, 0, 0))
    s['row_alt'] = row((120, 100, 60, 12))
    s['row_hover'] = row(hexc('#F0DC7A', 150))
    s['row_selected'] = row(a(STAMP, 34), edge=STAMP)
    s['row_disabled'] = row((90, 80, 70, 40))

    c = Canvas(6, 16)
    c.rect(2, 0, 3, 15, RULE)
    s['scroll_track'] = c
    c = Canvas(6, 16, INK)
    c.vline(1, 1, 14, (70, 63, 57, 255))
    s['scroller'] = c

    # A pocket cut in the card, darker than the paper as vanilla's slots are, so white stack counts still read.
    def slot(size, edge, marks=False):
        c = Canvas(size, size)
        paper(c, 0, 0, size - 1, size - 1, POCKET, 'slot', 3)
        tint(c, 1, 1, size - 2, 1, a(INK, 60))
        tint(c, 1, 2, 1, size - 2, a(INK, 60))
        # Cut in: ink above and left, a lit paper lip below and right, so neighbouring slots share one ink line.
        if edge:
            frame(c, 0, 0, size - 1, size - 1, edge)
        else:
            bevel(c, 0, 0, size - 1, size - 1, INK, PAPER_LIGHT)
        if marks:
            for x, y in ((3, 3), (size - 4, 3), (3, size - 4), (size - 4, size - 4)):
                c.put(x, y, STAMP)
        return c
    s['slot'] = slot(18, None)
    s['slot_hover'] = slot(18, STAMP)
    s['slot_large'] = slot(26, INK, marks=True)

    c = Canvas(16, 7)
    paper(c, 0, 0, 15, 6, PAPER_LIGHT, 'track', 3)
    frame(c, 0, 0, 15, 6, INK)
    s['progress_track'] = c
    # Ink, not the stamp: a red bar would read as danger on the medical screen.
    c = Canvas(16, 7)
    c.rect(1, 1, 14, 5, INK)
    c.hline(1, 14, 1, hexc('#4A423A'))
    s['progress_fill'] = c

    c = Canvas(16, 14)
    paper(c, 0, 0, 15, 13, PAPER_LIGHT, 'field', 3)
    c.hline(0, 15, 13, INK)
    c.hline(0, 15, 12, mix(PAPER_LIGHT, INK, 0.24))
    s['field'] = c

    # An ink slip, not paper: item tooltips keep vanilla's white and grey text, which paper would swallow.
    c = Canvas(16, 16)
    paper(c, 0, 0, 15, 15, INK, 'tip', 4)
    frame(c, 0, 0, 15, 15, hexc('#15120F'))
    frame(c, 1, 1, 14, 14, mix(INK, PAPER, 0.22))
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        c.put(x, y, STAMP)
    s['tooltip'] = c
    return s


LEDGER = {
    'name': '配给票据',
    'shadow': False,
    'text': {
        'title': '#2B2622', 'body': '#2B2622', 'muted': '#7B7062', 'header': '#6B6054',
        'price': '#2B2622', 'price_short': '#A3322A', 'limit': '#4E5F3A', 'limit_out': '#A3322A',
        'positive': '#3E6A34', 'negative': '#A3322A',
        'button': '#2B2622', 'button_hover': '#A3322A', 'button_disabled': '#8C8170',
        'tab': '#5A5046', 'tab_selected': '#2B2622', 'tooltip_title': '#F2A08E',
        'warning': '#94600E',
    },
    # Its tooltip is a dark slip, where the paper's inks would vanish: the same text colours, lit.
    'tooltip': {
        'title': '#ECE5D2', 'body': '#ECE5D2', 'muted': '#B3A893', 'header': '#B3A893',
        'price': '#E8D6A0', 'price_short': '#F08A78', 'limit': '#B4CC94', 'limit_out': '#F08A78',
        'positive': '#B4CC94', 'negative': '#F08A78', 'tooltip_title': '#F2A08E', 'warning': '#E8B860',
    },
    'lines': {'divider': '#2B2622', 'strike': '#A3322A', 'focus': '#2F4C8A'},
    'fills': {'backdrop': '#9C14110E', 'slot_dim': '#B4E2D9C3', 'drop_hint': '#303E6A34', 'drop_ok': '#5C3E6A34',
              'drop_denied': '#5CA3322A'},
    'spacing': SPACING | {'pressed_dy': 1},
    'timing': {'transition_ms': 450, 'delta_ms': 1400},
}


# --- arcane 魔导终端 ----------------------------------------------------------------------------------------------------

def arcane() -> dict[str, Canvas]:
    Mn = P.MANA
    glass = (12, 14, 22, 222)
    line = hexc('#3A3F66')
    s = {}

    def chamfer(c: Canvas, k: int, edge: Colour) -> None:
        """Cuts k texels off each corner on the diagonal and lines the cut."""
        w, h = c.w, c.h
        for i in range(k):
            for j in range(k - i):
                for x, y in ((i, j), (w - 1 - i, j), (i, h - 1 - j), (w - 1 - i, h - 1 - j)):
                    c.img.putpixel((x, y), (0, 0, 0, 0))
        for i in range(k + 1):
            for x, y in ((i, k - i), (w - 1 - i, k - i), (i, h - 1 - k + i), (w - 1 - i, h - 1 - k + i)):
                c.put(x, y, edge)

    c = Canvas(32, 32, glass)
    for y in range(0, 32, 2):
        c.hline(1, 30, y, (16, 19, 30, 222))
    frame(c, 0, 0, 31, 31, Mn[2])
    frame(c, 1, 1, 30, 30, (22, 25, 38, 222))
    chamfer(c, 4, Mn[2])
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        x0 = 0 if sx > 0 else 31
        y0 = 0 if sy > 0 else 31
        for k in range(5, 8):
            c.put(x0, y0 + sy * k, Mn[4])
            c.put(x0 + sx * k, y0, Mn[4])
        for i in range(5):
            c.put(x0 + sx * i, y0 + sy * (4 - i), Mn[4])
    s['panel'] = c

    c = Canvas(32, 16, (20, 24, 48, 170))
    c.hline(0, 31, 15, Mn[3])
    tint(c, 0, 14, 31, 14, a(Mn[2], 90))
    s['title'] = c

    def close(fill, x_col, edge):
        c = Canvas(11, 11, fill)
        frame(c, 0, 0, 10, 10, edge)
        chamfer(c, 2, edge)
        for i in range(5):
            c.put(3 + i, 3 + i, x_col)
            c.put(7 - i, 3 + i, x_col)
        return c
    s['close'] = close((0, 0, 0, 0), Mn[4], Mn[3])
    s['close_hover'] = close(a(Mn[2], 170), (238, 242, 255, 255), Mn[5])
    s['close_pressed'] = close(a(Mn[3], 220), (255, 255, 255, 255), Mn[6])

    def button(fill, edge, dotted=False, glow=None):
        c = Canvas(32, 16, fill)
        if dotted:
            for x in range(32):
                if x % 2 == 0:
                    c.put(x, 0, edge)
                    c.put(x, 15, edge)
            for y in range(16):
                if y % 2 == 0:
                    c.put(0, y, edge)
                    c.put(31, y, edge)
        else:
            frame(c, 0, 0, 31, 15, edge)
        if glow:
            tint(c, 1, 1, 30, 1, glow)
        chamfer(c, 2, edge if not dotted else (0, 0, 0, 0))
        return c
    s['button'] = button((20, 26, 58, 200), Mn[3], glow=(255, 255, 255, 18))
    s['button_hover'] = button(a(Mn[2], 150), Mn[5], glow=a(Mn[5], 90))
    s['button_pressed'] = button(a(Mn[3], 215), Mn[6], glow=a(Mn[1], 160))
    s['button_disabled'] = button((16, 18, 26, 180), hexc('#3A3D50'), dotted=True)

    def tab(fill, under, thick=False):
        c = Canvas(32, 15, fill)
        c.hline(0, 31, 14, under)
        if thick:
            c.hline(0, 31, 13, under)
            tint(c, 0, 12, 31, 12, a(under, 70))
        return c
    s['tab'] = tab((0, 0, 0, 0), hexc('#2A2E48'))
    s['tab_hover'] = tab(a(Mn[1], 70), Mn[3])
    s['tab_selected'] = tab(a(Mn[1], 120), Mn[4], thick=True)

    c = Canvas(16, 16, (7, 8, 13, 205))
    frame(c, 0, 0, 15, 15, hexc('#22253A'))
    s['inset'] = c

    def row(fill, bar=None):
        c = Canvas(32, 20, fill)
        c.hline(0, 31, 19, hexc('#1A1D2E'))
        if bar:
            c.vline(0, 0, 18, bar)
            c.vline(1, 0, 18, a(bar, 110))
        return c
    s['row'] = row((0, 0, 0, 0))
    s['row_alt'] = row((255, 255, 255, 6))
    s['row_hover'] = row(a(Mn[2], 55))
    s['row_selected'] = row(a(Mn[2], 100), bar=Mn[5])
    s['row_disabled'] = row((0, 0, 0, 50))

    c = Canvas(6, 16)
    c.vline(2, 0, 15, hexc('#2A2E48'))
    c.vline(3, 0, 15, hexc('#2A2E48'))
    s['scroll_track'] = c
    c = Canvas(6, 16, Mn[3])
    frame(c, 0, 0, 5, 15, Mn[4])
    chamfer(c, 1, Mn[4])
    s['scroller'] = c

    def slot(size, fill, edge, dots):
        c = Canvas(size, size, fill)
        frame(c, 0, 0, size - 1, size - 1, edge)
        chamfer(c, 2, edge)
        for x, y in ((2, 2), (size - 3, 2), (2, size - 3), (size - 3, size - 3)):
            c.put(x, y, dots)
        return c
    s['slot'] = slot(18, (7, 8, 13, 205), line, a(Mn[3], 200))
    s['slot_hover'] = slot(18, a(Mn[1], 150), Mn[4], Mn[5])
    s['slot_large'] = slot(26, (7, 8, 13, 205), Mn[3], Mn[5])

    c = Canvas(16, 7, (7, 8, 13, 220))
    frame(c, 0, 0, 15, 6, hexc('#2A2E48'))
    s['progress_track'] = c
    c = Canvas(16, 7)
    for x in range(1, 15):
        if (x - 1) % 4 != 3:
            c.vline(x, 2, 4, Mn[4])
            c.put(x, 2, Mn[5])
    s['progress_fill'] = c

    c = Canvas(16, 14, (7, 8, 13, 220))
    frame(c, 0, 0, 15, 13, line)
    chamfer(c, 1, line)
    s['field'] = c

    c = Canvas(16, 16, (10, 12, 22, 255))
    frame(c, 0, 0, 15, 15, Mn[3])
    chamfer(c, 2, Mn[3])
    s['tooltip'] = c
    return s


ARCANE = {
    'name': '魔导终端',
    'shadow': False,
    'text': {
        'title': '#C3CEFF', 'body': '#D8DCF0', 'muted': '#7F86A8', 'header': '#7F86A8',
        'price': '#7FE0D0', 'price_short': '#FF6A7A', 'limit': '#A8B0D0', 'limit_out': '#FF6A7A',
        'positive': '#7FE0A0', 'negative': '#FF6A7A',
        'button': '#E8ECFF', 'button_hover': '#FFFFFF', 'button_disabled': '#6C7190',
        'tab': '#7A80A0', 'tab_selected': '#EEF2FF', 'tooltip_title': '#98A3FF',
        'warning': '#FFC86A',
    },
    'lines': {'divider': '#2A2E48', 'strike': '#FF6A7A', 'focus': '#98A3FF'},
    'fills': {'backdrop': '#B0060710', 'slot_dim': '#B807080D', 'drop_hint': '#307FE0A0', 'drop_ok': '#5C7FE0A0',
              'drop_denied': '#5CFF6A7A'},
    'spacing': SPACING | {'pressed_dy': 0},
    'timing': {'transition_ms': 300, 'delta_ms': 1200},
}

SKINS = {'copper': (copper, COPPER), 'ledger': (ledger, LEDGER), 'arcane': (arcane, ARCANE)}


def mcmeta(name: str) -> dict | None:
    w, h, border = SPRITES[name]
    if border is None:
        return None
    return {'gui': {'scaling': {'type': 'nine_slice', 'width': w, 'height': h, 'border': border}}}


def write_skin(skin: str, sprites_dir: Path, json_path: Path) -> list[Path]:
    """The skin's sprites as ``<sprites_dir>/<name>.png`` (+ mcmeta) and its style json."""
    draw, spec = SKINS[skin]
    out = []
    sprites = draw()
    assert set(sprites) == set(SPRITES), set(SPRITES) ^ set(sprites)
    for name, c in sprites.items():
        w, h, _ = SPRITES[name]
        assert (c.w, c.h) == (w, h), (name, c.w, c.h)
        out.append(c.save(sprites_dir / f'{name}.png'))
        meta = mcmeta(name)
        if meta:
            p = sprites_dir / f'{name}.png.mcmeta'
            p.write_text(json.dumps(meta) + '\n', encoding='utf-8')
            out.append(p)
    json_path.parent.mkdir(parents=True, exist_ok=True)
    json_path.write_text(json.dumps(spec, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    out.append(json_path)
    return out


def export(root) -> list:
    """apoc-ui's built-in skins: ``textures/gui/sprites/skin/<skin>/`` and ``apoc_ui/skin/<skin>.json``."""
    from .export import assets
    a = assets(root, 'ui', 'apoc_ui')
    return [f for s in SKINS for f in write_skin(s, a / 'textures/gui/sprites/skin' / s, a / 'apoc_ui/skin' / f'{s}.json')]
