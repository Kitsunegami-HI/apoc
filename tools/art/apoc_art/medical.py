"""apoc-medical's item icons in the chosen style, A 制式 (decision 34): real-world kit, white gauze, black straps, red
labels; the painkiller is a blister pack.

The three items drawn for the samples (bandage, tourniquet, painkiller) come from ``icons``; the other seven follow the
same rules (see ``icons``): light from the top left, an outline in a dark shade of what it outlines, three or four tones
per material, one accent per icon. No red cross anywhere: the labels are red bands.
"""
from __future__ import annotations

import math
from pathlib import Path

from . import palette as P
from .ferry import WHITE_COPPER
from .icons import MEDICAL, RED, bandage, ink_outline, painkiller, tourniquet, write_items
from .palette import ramp
from .px import CLEAR, Canvas, mix

A = MEDICAL['A']

SAFETY = ramp('safety', '#3a1a0c', '#6a2f14', '#9a461d', '#c4622a', '#dd8443', '#efa868')
HERB = ramp('herb', '#16220f', '#233618', '#334d21', '#46682c', '#5f853a', '#7ea24f', '#a3c06e')
TEA = ramp('tea', '#2a140a', '#4a2410', '#6e3a17', '#93531f', '#b5712c', '#cf8f45')
GEL = ramp('gel', '#1f3a3a', '#2f5a57', '#4a807a', '#6fa6a0', '#9ccbc3', '#c8ebe3')
TWINE = ramp('twine', '#3a2c1c', '#5a4630', '#7c6546', '#9c8562', '#b9a37f')


def _pillow(x: int, y: int, x0: int, y0: int, x1: int, y1: int) -> float:
    """How lit a texel of a soft, stuffed shape is: 1 at the top left, 0 at the bottom right, darker towards the edges."""
    u = (x - x0) / max(1, x1 - x0)
    v = (y - y0) / max(1, y1 - y0)
    edge = min(u, 1 - u, v, 1 - v)
    return max(0.0, min(1.0, 0.75 - 0.45 * (u + v) / 2 + (0.15 if edge > 0.18 else -0.1)))


def hemostatic_dressing() -> Canvas:
    """A vacuum-packed pouch of Z-folded gauze: white, crimped seals top and bottom, a red band, a tear notch."""
    w, r = P.CALCITE, RED
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 3, 12, 1, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, w[2 + round(t * 4)])
    # Crimped seals: a zigzag edge and a band of pressed lines.
    for x in range(x0, x1 + 1):
        if x % 2:
            c.put(x, y0, CLEAR)
            c.put(x, y1, CLEAR)
        c.put(x, y0 + 1, w[3] if x % 2 else w[5])
        c.put(x, y1 - 1, w[2] if x % 2 else w[4])
    # The folds of the gauze pressing through the film: soft diagonal ridges.
    for y in range(y0 + 3, y1 - 2):
        for x in range(x0 + 1, x1):
            if (x + 2 * y) % 5 == 0:
                c.put(x, y, mix(c.get(x, y), w[1], 0.35))
    # The red band and the print on it.
    for x in range(x0, x1 + 1):
        c.put(x, 7, r[3])
        c.put(x, 8, r[2])
        c.put(x, 9, r[1])
    for x in (5, 6, 8, 10):
        c.put(x, 8, w[6])
    # Print under the band.
    for x in range(5, 11):
        if x != 8:
            c.put(x, 11, w[1])
    # Tear notch, top right.
    c.put(x1, y0 + 1, CLEAR)
    c.put(x1, y0 + 2, CLEAR)
    c.put(x1 - 1, y0 + 2, w[1])
    # Film sheen.
    for x, y in ((4, 3), (4, 4), (5, 3)):
        c.put(x, y, w[6])
    ink_outline(c)
    return c


def burn_dressing() -> Canvas:
    """A square of burn gel, wet and glossy, its backing peeled back at one corner to show the white paper."""
    g, w, r = GEL, P.CALCITE, RED
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 2, 13, 2, 13
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1)) or x + y > 21:
                continue
            if x >= 8 and y >= 8:
                # The peeled corner: the backing paper, white, folded back over the gel.
                i = 6 if x + y <= 17 else 5 if x + y <= 19 else 4
                col = w[i]
                if x + y == 19:
                    col = r[3]
            else:
                t = _pillow(x, y, x0, y0, x1, y1)
                col = g[2 + round(t * 3)]
                if x % 3 == 0 and y % 3 == 0:
                    col = mix(col, g[1], 0.25)
            c.put(x, y, col)
    # The fold's edge, in shade, where the paper turns over.
    for x in range(8, 14):
        y = 21 - x
        if y >= 8:
            c.put(x, y, w[3])
    # Gloss on the gel.
    for x, y in ((4, 4), (5, 4), (4, 5), (7, 3), (8, 3), (3, 8)):
        c.put(x, y, mix(g[5], w[6], 0.5))
    ink_outline(c)
    return c


def splint(colour=SAFETY) -> Canvas:
    """A padded aluminium splint lying flat, corner to corner, square-ended, two black straps round it."""
    o, s, a = colour, A['strap'], RED
    c = Canvas(16, 16)
    half = 1.7
    STRAPS = (-5.2, 3.4)
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5 - 8, y + 0.5 - 8
            along = (px - py) / math.sqrt(2)
            across = (px + py) / math.sqrt(2)
            if abs(along) > 9.0 or abs(across) > half:
                continue
            # Flat: a lit top edge, one tone for the face, the board's thickness in shade below.
            i = 5 if across < -1.0 else 2 if across > 1.0 else 4
            if i == 4 and abs(along) > 8.2:
                i = 3
            col = o[i]
            for s0 in STRAPS:
                if s0 <= along <= s0 + 1.3:
                    col = s[1 if across > 1.0 else 2]
            c.put(x, y, col)
    # The straps wrap round the edges: a texel past each side.
    for s0 in STRAPS:
        for y in range(16):
            for x in range(16):
                px, py = x + 0.5 - 8, y + 0.5 - 8
                along = (px - py) / math.sqrt(2)
                across = (px + py) / math.sqrt(2)
                if s0 <= along <= s0 + 1.3 and half < abs(across) <= half + 0.8:
                    c.put(x, y, s[3 if across < 0 else 1])
    # The red pull tab on the upper strap.
    for x, y, i in ((12, 7, 3), (13, 7, 2)):
        c.put(x, y, a[i])
    ink_outline(c)
    return c


def field_kit() -> Canvas:
    """An individual first-aid pouch: olive nylon, a zipped flap, webbing loops, a red pull tab."""
    o, a, s = P.OLIVE, RED, A['strap']
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 2, 13, 3, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, o[2 + round(t * 4)])
    # The zip along the top of the flap, and the flap's shadow.
    for x in range(x0 + 1, x1):
        c.put(x, 6, s[3] if x % 2 else s[2])
        c.put(x, 7, o[2])
    # Webbing loops across the front.
    for y in (10, 12):
        for x in range(x0 + 1, x1):
            c.put(x, y, o[3] if (x // 3) % 2 else o[4])
    for x in (4, 8, 11):
        c.put(x, 10, o[1])
        c.put(x, 12, o[1])
    # The pull tab: a red loop off the zip, at the top right.
    for x, y, i in ((11, 1, 3), (12, 1, 3), (11, 2, 2), (13, 2, 2), (12, 3, 1), (12, 2, 4)):
        c.put(x, y, a[i])
    c.put(12, 2, CLEAR)
    # A red patch on the flap (a band, not a cross).
    for x in range(4, 9):
        c.put(x, 4, a[4] if x < 6 else a[3])
        c.put(x, 5, a[2])
    ink_outline(c)
    return c


def surgery_kit() -> Canvas:
    """A hard white case for instruments: a carrying handle, two latches, a red band round it."""
    w, a, m = P.CALCITE, RED, P.IRON
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 1, 14, 5, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            i = 6 if y == y0 else 5 if y < 8 else 4 if y < 12 else 3
            if x == x1 or x == x1 - 1 and y > y0:
                i -= 1
            c.put(x, y, w[i])
    # The lid's seam.
    for x in range(x0, x1 + 1):
        c.put(x, 8, w[2])
    # The red band, down the middle.
    for y in range(y0, y1 + 1):
        c.put(7, y, a[3] if y < 8 else a[2])
        c.put(8, y, a[2] if y < 8 else a[1])
    # Latches either side of the band.
    for x in (3, 12):
        c.put(x, 8, m[5])
        c.put(x, 9, m[3])
    # The handle on top.
    for x in range(5, 11):
        c.put(x, 2, m[5] if x < 8 else m[4])
    for y in (3, 4):
        c.put(5, y, m[4])
        c.put(10, y, m[3])
    ink_outline(c)
    return c


def herbal_dressing() -> Canvas:
    """A linen pad folded over a poultice of crushed leaves, tied with twine; a leaf tip sticking out."""
    l, h, t = P.LINEN, HERB, TWINE
    c = Canvas(16, 16)
    # A leaf poking out at the top right, drawn first so the pad covers its stem.
    for x, y, i in ((10, 1, 5), (11, 1, 6), (9, 2, 4), (10, 2, 5), (11, 2, 4), (12, 2, 3), (9, 3, 3), (10, 3, 4),
                    (11, 3, 3), (12, 1, 4), (13, 1, 3), (13, 0, 2)):
        c.put(x, y, h[i])
    c.put(10, 2, h[2])
    # The pad: a rounded, stuffed square of linen, greened where the poultice soaks through.
    x0, x1, y0, y1 = 2, 13, 4, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            s = _pillow(x, y, x0, y0, x1, y1)
            col = l[2 + round(s * 4)]
            d = math.hypot(x - 8.5, y - 10.0)
            if d < 3.2:
                col = mix(col, h[3], 0.6 if d < 2.2 else 0.35)
            c.put(x, y, col)
    # The fold across the top.
    for x in range(x0 + 1, x1):
        c.put(x, 6, l[2])
        c.put(x, 5, l[6] if x < 7 else l[5])
    # Twine, crossed round it.
    for y in range(y0, y1 + 1):
        c.put(6, y, t[3] if y % 2 else t[2])
    for x in range(x0, x1 + 1):
        c.put(x, 11, t[3] if x % 2 else t[2])
    c.put(6, 11, t[4])
    c.put(7, 12, t[1])
    c.put(5, 12, t[1])
    ink_outline(c)
    return c


def herbal_tea() -> Canvas:
    """A white enamel camp mug with a dark rim, full of amber tea, a leaf floating, steam rising."""
    w, k, tea, h = P.CALCITE, A['strap'], TEA, HERB
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 2, 11, 5, 14
    # The mug's body: a cylinder lit from the left.
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            i = 6 if x == x0 + 1 else 5 if x < x0 + 5 else 4 if x < x1 - 1 else 3
            if y == y1:
                i -= 2
            c.put(x, y, w[i])
    # Chips in the enamel, showing the dark steel.
    for x, y in ((10, 9), (4, 13)):
        c.put(x, y, k[3])
    # The rim and the tea inside it, seen from just above.
    for x in range(x0, x1 + 1):
        c.put(x, y0, k[4])
        c.put(x, y0 - 1, k[5] if x < 7 else k[4])
    for x in range(x0 + 1, x1):
        c.put(x, y0, tea[3] if x < 7 else tea[2])
    c.put(4, y0, tea[5])
    # A leaf floating.
    c.put(8, y0, h[5])
    c.put(9, y0, h[4])
    # The handle.
    for y in range(7, 12):
        c.put(13, y, w[3])
    c.put(12, 7, w[4])
    c.put(12, 11, w[3])
    ink_outline(c)
    # Steam, after the outline so it stays soft.
    for x, y in ((5, 2), (6, 1), (8, 2), (9, 1), (9, 0)):
        c.put(x, y, mix(w[6], (255, 255, 255, 255), 0.3)[:3] + (150,))
    return c


def hemostatic_gel() -> Canvas:
    """A pressurized applicator tube of clotting gel: white barrel, narrow nozzle, plunger rod, red label band."""
    w, m, r, k = P.CALCITE, P.IRON, RED, P.CHARCOAL
    c = Canvas(16, 16)
    # Diagonal applicator tube from bottom-left (plunger) to top-right (nozzle).
    for y in range(16):
        for x in range(16):
            a = x - y          # along axis: negative top-left? Wait: x-y positive is right-up (nozzle at top-right: x=13,y=2 -> a=11; bottom-left x=2,y=13 -> a=-11)
            t = x + y - 15     # across axis: 0 on main anti-diagonal (Wait: nozzle at (13,2) has x+y=15 -> t=0; (2,13) has x+y=15 -> t=0!)
            if abs(t) > 3:
                continue
            tone = 5 if t < -1 else 4 if t < 1 else 3 if t < 2 else 2
            if a >= 9:
                # Narrow nozzle tip
                if abs(t) > 1 or a > 12:
                    continue
                col = r[tone] if a >= 11 else w[min(6, tone)]
            elif a <= -9:
                # Plunger handle at bottom-left
                if abs(t) > 2 and a > -11:
                    continue
                if a <= -11 and abs(t) <= 2:
                    col = k[tone]
                elif abs(t) <= 1 and a >= -11:
                    col = m[tone]
                else:
                    continue
            elif -8 <= a <= 8:
                if abs(t) == 3 and abs(a) == 8:
                    continue
                if -1 <= a <= 3:
                    col = r[min(4, tone - 1)]
                else:
                    col = w[min(6, tone + 1)]
            else:
                continue
            c.put(x, y, col)
    ink_outline(c)
    return c


def suture_kit() -> Canvas:
    """A makeshift linen roll tied with twine, open at one side to show a steel needle and clamp."""
    l, t, m, r = P.LINEN, TWINE, P.IRON, RED
    c = Canvas(16, 16)
    # Steel needle & clamp poking out top-right.
    for x, y, i in ((10, 2, 6), (11, 2, 5), (12, 3, 5), (13, 4, 4), (11, 3, 4), (12, 4, 3), (9, 3, 4)):
        c.put(x, y, m[i])
    x0, x1, y0, y1 = 2, 12, 4, 13
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            s = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, l[2 + round(s * 4)])
    # Flap fold.
    for x in range(x0 + 1, x1):
        c.put(x, 7, l[2])
        c.put(x, 6, l[5])
    # Twine wrap & knot.
    for y in range(y0, y1 + 1):
        c.put(5, y, t[3] if y % 2 else t[2])
    c.put(4, 9, t[2])
    c.put(6, 9, t[2])
    # Small red cloth tab.
    for x in (8, 9, 10):
        c.put(x, 10, r[3])
        c.put(x, 11, r[2])
    ink_outline(c)
    return c


def trauma_kit() -> Canvas:
    """A precision steel-and-white-copper surgical hard case with twin latches and a wide red band."""
    m, k, r = WHITE_COPPER, P.IRON, RED
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 1, 14, 4, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            i = 6 if y == y0 else 5 if y < 8 else 4 if y < 12 else 3
            if x >= x1 - 1 and y > y0:
                i -= 1
            c.put(x, y, m[i])
    # Lid seam and reinforced corner plates.
    for x in range(x0, x1 + 1):
        c.put(x, 8, k[2])
    for x, y in ((x0 + 1, y0), (x1 - 1, y0), (x0 + 1, y1), (x1 - 1, y1)):
        c.put(x, y, k[4])
    # Wide red band.
    for y in range(y0, y1 + 1):
        for x in (7, 8):
            c.put(x, y, r[3] if y < 8 else r[2])
    # Heavy latches.
    for x in (3, 4, 11, 12):
        c.put(x, 8, k[6] if x in (3, 11) else k[4])
        c.put(x, 9, k[3])
    # Handle.
    for x in range(5, 11):
        c.put(x, 1, k[5] if x < 8 else k[4])
    for y in (2, 3):
        c.put(5, y, k[4])
        c.put(10, y, k[3])
    ink_outline(c)
    return c


def civilian_kit() -> Canvas:
    """A small flat white plastic first-aid box with a thin red stripe."""
    w, r, m = P.CALCITE, RED, P.IRON
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 2, 13, 4, 13
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, w[3 + round(t * 3)])
    # Seam & clasp.
    for x in range(x0, x1 + 1):
        c.put(x, 8, w[2])
    c.put(7, 8, m[4])
    c.put(8, 8, m[3])
    # Thin red stripe across the front.
    for x in range(x0 + 1, x1):
        c.put(x, 10, r[3])
    # Small handle slot at top.
    for x in range(6, 10):
        c.put(x, 3, w[4])
    ink_outline(c)
    return c


def tactical_kit() -> Canvas:
    """A compact charcoal nylon rip-away IFAK pouch with webbing and a bright red pull handle."""
    k, l, r = P.CHARCOAL, P.LEATHER, RED
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 3, 12, 3, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, k[2 + round(t * 3)])
    # Tan leather/webbing cross straps.
    for x in range(x0 + 1, x1):
        c.put(x, 7, l[3] if x % 2 else l[2])
        c.put(x, 11, l[3] if x % 2 else l[2])
    # Red rip-away handle loop at top.
    for x in range(6, 10):
        c.put(x, 1, r[4])
    c.put(6, 2, r[3])
    c.put(9, 2, r[2])
    # Red band badge on the front.
    for x in range(5, 11):
        c.put(x, 5, r[3])
        c.put(x, 6, r[2])
    ink_outline(c)
    return c


def medic_bag() -> Canvas:
    """A bulky olive-green medical satchel with two vertical straps and a carry strap."""
    o, s, m, r = P.OLIVE, A['strap'], P.IRON, RED
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 1, 14, 4, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, o[2 + round(t * 4)])
    # Flap shadow.
    for x in range(x0 + 1, x1):
        c.put(x, 8, o[1])
    # Two vertical straps with buckles.
    for x in (4, 11):
        for y in range(y0, y1 + 1):
            c.put(x, y, s[2] if y > 8 else s[3])
        c.put(x, 9, m[5])
        c.put(x, 10, m[3])
    # Red patch in the center.
    for x in range(6, 10):
        c.put(x, 6, r[4])
        c.put(x, 7, r[3])
    # Carry strap arching over the top.
    for x in range(4, 12):
        c.put(x, 2, s[4] if x < 8 else s[3])
    c.put(3, 3, s[3])
    c.put(12, 3, s[2])
    ink_outline(c)
    return c


def first_aid_case() -> Canvas:
    """A large orange-brown engineering trauma case with dark latches and a bold red band."""
    o, k, r, m = SAFETY, P.CHARCOAL, RED, P.IRON
    c = Canvas(16, 16)
    x0, x1, y0, y1 = 1, 14, 4, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if (x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                continue
            t = _pillow(x, y, x0, y0, x1, y1)
            c.put(x, y, o[2 + round(t * 3)])
    # Ribs on the rugged lid.
    for x in range(3, 13, 3):
        for y in range(5, 8):
            c.put(x, y, o[5])
    # Lid seam.
    for x in range(x0, x1 + 1):
        c.put(x, 9, k[2])
    # Heavy charcoal latches.
    for x in (3, 12):
        c.put(x, 8, k[4])
        c.put(x, 9, m[5])
        c.put(x, 10, k[3])
    # Red identification strip.
    for x in range(5, 11):
        c.put(x, 11, r[3])
        c.put(x, 12, r[2])
    # Handle.
    for x in range(5, 11):
        c.put(x, 2, k[4])
    c.put(5, 3, k[3])
    c.put(10, 3, k[2])
    ink_outline(c)
    return c


def wooden_splint() -> Canvas:
    """A rough wooden board splint bound with two twine wraps."""
    w, t = P.WOOD, TWINE
    c = Canvas(16, 16)
    half = 1.7
    STRAPS = (-5.2, 3.4)
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5 - 8, y + 0.5 - 8
            along = (px - py) / math.sqrt(2)
            across = (px + py) / math.sqrt(2)
            if abs(along) > 9.0 or abs(across) > half:
                continue
            i = 5 if across < -1.0 else 2 if across > 1.0 else 4
            if i == 4 and abs(along) > 8.2:
                i = 3
            col = w[i]
            for s0 in STRAPS:
                if s0 <= along <= s0 + 1.4:
                    col = t[2 if across > 1.0 else 3]
            c.put(x, y, col)
    for s0 in STRAPS:
        for y in range(16):
            for x in range(16):
                px, py = x + 0.5 - 8, y + 0.5 - 8
                along = (px - py) / math.sqrt(2)
                across = (px + py) / math.sqrt(2)
                if s0 <= along <= s0 + 1.4 and half < abs(across) <= half + 0.8:
                    c.put(x, y, t[4 if across < 0 else 2])
    ink_outline(c)
    return c


ICONS = (
    ('bandage', '绷带', lambda: bandage(A)),
    ('tourniquet', '止血带', lambda: tourniquet(A)),
    ('painkiller', '止痛片', lambda: painkiller(A)),
    ('hemostatic_dressing', '止血敷料', hemostatic_dressing),
    ('hemostatic_gel', '凝血凝胶', hemostatic_gel),
    ('burn_dressing', '烧伤敷料', burn_dressing),
    ('splint', '夹板', splint),
    ('wooden_splint', '简易木夹板', wooden_splint),
    ('civilian_kit', '民用急救盒', civilian_kit),
    ('tactical_kit', '战术急救包', tactical_kit),
    ('field_kit', '野战急救包', field_kit),
    ('medic_bag', '医务兵医疗袋', medic_bag),
    ('first_aid_case', '全能急救箱', first_aid_case),
    ('suture_kit', '简易缝合包', suture_kit),
    ('surgery_kit', '手术包', surgery_kit),
    ('trauma_kit', '精密外科箱', trauma_kit),
    ('herbal_dressing', '草药敷料', herbal_dressing),
    ('herbal_tea', '草药茶', herbal_tea),
)
"""Every apoc-medical item icon: file name (``textures/item/<name>.png``), Chinese name, how to draw it."""


def export(root: Path) -> list[Path]:
    """apoc-medical's item icons and models."""
    from .export import assets
    return write_items(assets(root, 'medical', 'apoc_medical'), [(name, draw) for name, _, draw in ICONS])
