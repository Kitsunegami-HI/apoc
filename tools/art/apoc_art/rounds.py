"""apoc-guns' rounds: the cutaway of one in the reloading bench's screen (子弹剖面), which lights up a part with each pull of the
lever; that lever; and the marks of the special rounds (特种弹) on their ammunition.

The cutaway lies with its point to the right. Each part is a picture of its own the size of the whole, laid over the one that
shows them all dark. There are five: a rifle's round, a pistol's, a shotgun's shell, a grenade and a rocket. A special round is
told by its bullet: a colour and a shape of its own, the same in the cutaway and on the ammunition.
"""
from __future__ import annotations

import math

from . import palette as P
from .ferry import AMBER
from .icons import RED
from .merchants import BRASS
from .palette import Ramp, ramp
from .px import Canvas, Colour, h01, outline

W, H = 120, 36
PARTS = ('case', 'primer', 'powder', 'bullet')

KINDS: dict[str, tuple[str, Ramp]] = {
    'ordinary': ('普通弹', P.COPPER),
    'overpressure': ('强装弹', ramp('r_red', '#3f0a0d', '#6d1218', '#a01f24', '#d23438', '#f0595a', '#ff9a94')),
    'armor_piercing': ('穿甲弹', ramp('r_blue', '#0b2038', '#123a5e', '#1c5c8f', '#2f8ac6', '#63bdea', '#b5e6fb')),
    'hollow_point': ('空尖弹', ramp('r_green', '#0d2a12', '#15461d', '#22692c', '#369a41', '#66c968', '#b5efb0')),
    'subsonic': ('亚音速弹', ramp('r_slate', '#191e28', '#2b3343', '#414b5f', '#5d6a80', '#7f8fa6', '#c3cbd8')),
    'incendiary': ('燃烧弹', ramp('r_orange', '#42180a', '#742d0f', '#ad4a14', '#e0701c', '#f99a3c', '#ffd08a')),
    'explosive': ('高爆弹', ramp('r_yellow', '#453408', '#75590c', '#ab8612', '#e0b81e', '#f7dc4e', '#fff3a8')),
    'slug': ('独头弹', ramp('r_white', '#3d4043', '#63676b', '#8d9296', '#b9bec1', '#dfe3e5', '#ffffff')),
    'core_breaker': ('破核弹', ramp('r_violet', '#220d40', '#3b1a6b', '#5c2da1', '#8449d6', '#b27cf2', '#e2c6ff')),
}
"""Each round: its name, its bullet's colours, dark to light."""

TIPS = {
    'ordinary': ('..4..', '.354.', '.354.', '33542', '33542', 'bbbbb', '32221'),
    'overpressure': ('..5..', '.354.', '33542', '3w542', 'w3w42', 'bbbbb', '32221'),
    'armor_piercing': ('..5..', '..5..', '..4..', '.354.', '.354.', 'bbbbb', '33221'),
    'hollow_point': ('45.43', '45.43', '35042', '33542', '33542', 'bbbbb', '32221'),
    'subsonic': ('.454.', '34542', '34431', '21111', '34431', 'bbbbb', '32221'),
    'incendiary': ('.5...', '.54.5', '.5545', '45w54', '3www2', 'bbbbb', '32221'),
    'explosive': ('.kkk.', '.kkk.', '33542', '33542', 'kkkkk', 'bbbbb', '32221'),
    'slug': ('.444.', '45543', '45542', '41413', '41413', '41413', 'bbbbb'),
    'core_breaker': ('..5..', '.w54.', 'w5543', '.543.', '..4..', 'bbbbb', 'bbbbb'),
}
"""The top of each round, point up, 5 wide: a digit is a tone of its colour, b brass, w white, k black."""


def _tip(c: Canvas, kind: str, x0: int, y0: int) -> None:
    tones = KINDS[kind][1]
    for y, row in enumerate(TIPS[kind]):
        for x, ch in enumerate(row):
            if ch != '.':
                c.put(x0 + x, y0 + y, tones[int(ch)] if ch.isdigit() else {'b': BRASS[5 - x // 2], 'w': (255, 255, 255, 255), 'k': P.CHARCOAL[1]}[ch])


def mark(kind: str) -> Canvas:
    """The mark: 7 by 9, dark-edged, to be read beside the crosshair or over an item."""
    c = Canvas(7, 9)
    _tip(c, kind, 1, 1)
    outline(c, lambda x, y: (12, 12, 16, 255), diagonal=False)
    return c


# --- The cutaway --------------------------------------------------------------------------------------------------------------

CY = (H - 1) / 2


def _ogive(x: float, start: float, end: float) -> float:
    """1 up to {@code start}, rounding off to 0 at {@code end}."""
    return 1 if x <= start else math.sqrt(max(0.0, 1 - ((x - start) / (end - start)) ** 2))


def _primed(x: int, r: float) -> tuple[str, float] | None:
    """The primer, and the hole through the base."""
    if 1 <= x <= 8 and r <= 5:
        return 'primer', min(5 - r, x - 1, 8 - x)
    if 9 <= x <= 15 and r <= 1:
        return 'powder', 0
    return None


def _cartridge(outer, wall: float, room: tuple[int, int], end: int, bullet, seat: int, tip: int):
    """A brass cartridge: its radius at each x, how thick its wall is, where its powder is, where it ends; the bullet's
    radius at each x, from where it is seated to its tip."""
    def at(x: int, y: int) -> tuple[str, float] | None:
        r = abs(y - CY)
        if seat <= x <= tip and r <= bullet(x):
            return 'bullet', bullet(x) - r
        if x > end or r > outer(x):
            return None
        if hit := _primed(x, r):
            return hit
        if room[0] <= x <= room[1] and r <= outer(x) - wall:
            return 'powder', outer(x) - wall - r
        return 'case', min(outer(x) - r, x)
    return at


def _necked(x: int) -> float:
    if x <= 2:
        return 14
    if x <= 6:
        return 10.5
    if x <= 56:
        return 14 - (x - 7) / 49
    return 13 - (x - 56) / 9 * 3.5 if x <= 65 else 9.5


def _hull(radius: float, powder: int, end: int, load: int, tip: int, nose: int, flare: float = 1):
    """A shell in a straight case, what it throws filling it: a shotgun's, a grenade."""
    inner = radius - 2.5

    def at(x: int, y: int) -> tuple[str, float] | None:
        r = abs(y - CY)
        out = radius + (flare if x <= 2 else 0)
        if hit := _primed(x, r):
            return hit
        if 14 <= x <= powder and r <= inner:
            return 'powder', inner - r
        reach = inner * _ogive(x, nose, tip + 1)
        if load <= x <= tip and r <= reach:
            return 'bullet', reach - r
        return ('case', min(out - r, x)) if x <= end and r <= out else None
    return at


def _rocket(x: int, y: int) -> tuple[str, float] | None:
    """A rocket: fins and a tube, its motor, a fat head on the end."""
    r = abs(y - CY)
    head = 13 * (math.sin(math.pi / 2 * max(0.0, min(1.0, (x - 60) / 16))) if x < 78 else _ogive(x, 78, 116))
    if 62 <= x <= 115 and r <= max(5.0 if x < 70 else 0, head):
        return 'bullet', max(5.0, head) - r if x < 70 else head - r
    if 2 <= x <= 9 and r <= 3.5:
        return 'primer', min(3.5 - r, x - 2, 9 - x)
    if 10 <= x <= 58 and r <= 4:
        return 'powder', 4 - r
    if x <= 61 and r <= 6.5:
        return 'case', 6.5 - r
    if x <= 20 and r <= 6.5 + (20 - x) * 0.45:
        return 'case', 1
    return None


FORMS = {
    'rifle': _cartridge(_necked, 3.5, (16, 63), 77, lambda x: 7.5 * _ogive(x, 84, 118), 64, 117),
    'pistol': _cartridge(lambda x: 14 if x <= 2 else 11 if x <= 6 else 13.5, 3.5, (16, 47), 66, lambda x: 10 * _ogive(x, 74, 100), 48, 99),
    'shell': _hull(13, 46, 106, 47, 103, 120),
    'grenade': _hull(14, 30, 64, 31, 112, 78),
    'rocket': _rocket,
}
"""The five, each by what part of it a texel is, and how far in from that part's edge."""

ROUNDS_OF = {'rifle': [k for k in KINDS if k != 'slug'], 'pistol': [k for k in KINDS if k != 'slug'], 'shell': [k for k in KINDS if k != 'subsonic']}
"""The special rounds there are of each; of the others, the ordinary one alone. A shell is never subsonic."""


def _form(form: str, kind: str):
    return _hull(13, 46, 106, 47, 112, 92) if (form, kind) == ('shell', 'slug') else FORMS[form]


def _colour(form: str, kind: str, part: str, x: int, y: int, depth: float) -> Colour:
    d = y - CY
    tones = KINDS[kind][1]
    if part == 'case':
        if form == 'shell' and x > 24:                                  # the plastic
            return P.OLIVE[5 if d < 0 and depth < 1 else 2 if depth < 1 else 3 + (x + y) % 2]
        if form == 'rocket':
            return P.OLIVE[6 if d < 0 and depth < 1 else 2 if depth < 1 else 4 if (x + y) % 4 else 3]
        if depth < 1:
            return BRASS[6 if d < 0 else 3]
        return BRASS[4 if (x + y) % 4 else 3]                           # cut metal, hatched
    if part == 'primer':
        return P.COPPER[6] if depth < 1 else AMBER[4] if depth < 2 else AMBER[5]
    if part == 'powder':
        g = h01('rounds', 'grain', x // 2, (y + x // 2 % 2) // 2)
        if form == 'rocket':                                            # a stick of it
            return P.CHARCOAL[5] if (x - 10) % 8 == 0 else P.CHARCOAL[3 + (g > 0.6)]
        return P.CHARCOAL[6] if g > 0.8 else P.CHARCOAL[2] if g < 0.35 else P.CHARCOAL[4]
    if form == 'shell':
        if x <= 66:                                                     # the wad
            return P.LINEN[5 if d < 0 else 4] if (x - 47) % 5 else P.LINEN[2]
        if kind == 'slug':
            return tones[1] if abs(d) % 4 < 1 and x < 92 else tones[5 if d < -4 else 4 if d < 2 else 3]
        cx, cy = (x - 67) % 7 - 3, (d + 10.5) % 7 - 3                   # shot, in rows
        shot = KINDS['slug'][1] if kind == 'ordinary' else tones       # lead
        r = math.hypot(cx, cy)
        return P.CHARCOAL[1] if r > 3.3 else shot[5 if cx in (-1, 0) and cy in (-2, -1) else 2 if cx + cy > 2 or r > 3 else 4 if cx + cy < 1 else 3]
    if form in ('grenade', 'rocket'):
        skin = P.OLIVE if form == 'rocket' else AMBER
        if depth < 2.2:
            return skin[5 if d < -2 else 4 if d < 2 else 2]
        if x > (104 if form == 'rocket' else 98):                       # the fuze
            return P.IRON[6 if d < -1 else 4]
        if form == 'rocket' and x < 74:
            return P.IRON[5 if d < 0 else 3]
        if abs(d) < (x - (66 if form == 'rocket' else 60)) * 0.34 and x > 74:
            return P.CHARCOAL[1]                                        # the hollow of its charge
        return P.LINEN[5 if (x // 3 + y // 3) % 2 else 4]
    if depth < 2.2:
        return tones[5 if d < -2 else 4 if d < 1 else 2]                # the jacket
    tip, seat = (117, 64) if form == 'rifle' else (99, 48)
    on = (x - seat) / (tip - seat)
    core = P.IRON[5 if d < -1 else 4]
    if kind == 'armor_piercing':
        core = P.IRON[6 if d < -1 else 1] if abs(d) < 4 else core
    elif kind == 'hollow_point' and on > 0.6:
        core = P.CHARCOAL[0]
    elif kind == 'incendiary' and on > 0.3:
        core = AMBER[5 if h01('rounds', 'wp', x // 2, y // 2) > 0.5 else 3]
    elif kind == 'explosive':
        core = P.CHARCOAL[1] if on > 0.68 else tones[3 + (x // 3 + y // 3) % 2] if on > 0.15 else core
    elif kind == 'core_breaker':
        core = (255, 255, 255, 255) if abs(d) < 1.4 and on > 0.2 else tones[5 if abs(d) < 3 and on > 0.12 else 3]
    elif kind == 'overpressure':
        core = tones[1] if on < 0.2 else core
    return core


def cutaway(form: str, part: str, kind: str = 'ordinary') -> Canvas:
    """One part of the cutaway, lit; or 'dark', the whole of it unlit."""
    c = Canvas(W, H)
    shape = _form(form, kind)
    for y in range(H):
        for x in range(W):
            at = shape(x, y)
            if at is None:
                continue
            if part == 'dark':
                near = [shape(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))]
                edge = any(n is None or n[0] != at[0] for n in near)
                c.put(x, y, (112, 124, 138, 255) if edge else (40, 45, 52, 255) if (x + y) % 4 else (52, 58, 66, 255))
            elif at[0] == part:
                c.put(x, y, _colour(form, kind, part, x, y, at[1]))
    if part == 'bullet' and kind == 'hollow_point' and form != 'shell':  # its point is open
        for y in range(H):
            for x in range(108 if form == 'rifle' else 92, W):
                if abs(y - CY) < 3.2:
                    c.put(x, y, (0, 0, 0, 0))
    return c


def lever(stage: int) -> Canvas:
    """The screen's lever: 0 up, 1 on its way, 2 drawn down, towards whoever draws it."""
    c, steel = Canvas(34, 74), P.IRON
    c.rect(13, 8, 20, 66, steel[0])                                     # the slot it runs in
    c.vline(13, 8, 66, P.CHARCOAL[0])
    c.vline(20, 8, 66, steel[2])
    c.hline(13, 20, 66, steel[3])
    for y in range(12, 66, 6):
        c.hline(14, 15, y, steel[2])
    for cx, cy, r, col in ((17, 62, 7, steel[2]), (17, 62, 5.4, steel[4]), (16.4, 61.4, 2, steel[6])):
        c.disc(cx, cy, r, col)
    ball, r = ((13, 7.4), (36, 8.4), (58, 9.4))[stage]
    if stage < 2:
        w = 2 + stage
        for y in range(ball, 61):
            for x in range(17 - w, 17 + w):
                c.put(x, y, steel[6 if x == 17 - w else 5 if x < 17 else 3])
    for y in range(c.h):
        for x in range(c.w):
            dx, dy = x + 0.5 - 17, y + 0.5 - ball
            if (d := math.hypot(dx, dy)) <= r:
                t = math.hypot(dx + r * 0.35, dy + r * 0.4) / r
                c.put(x, y, (255, 220, 210, 255) if t < 0.22 else RED[4] if t < 0.55 else RED[3] if t < 0.95 else RED[2] if d < r - 0.9 else RED[0])
    return c


def export(root) -> list:
    from .export import assets
    a = assets(root, 'guns', 'apoc_guns') / 'textures/gui/sprites'
    out = [mark(k).save(a / 'round' / f'{k}.png') for k in KINDS if k != 'ordinary']
    out += [lever(i).save(a / 'reloading' / f'lever_{n}.png') for i, n in enumerate(('up', 'half', 'down'))]
    for form in FORMS:
        for part in ('dark', *PARTS):
            out.append(cutaway(form, part).save(a / 'cutaway' / form / f'{part}.png'))
        for kind in ROUNDS_OF.get(form, ()):
            if kind != 'ordinary':
                out.append(cutaway(form, 'bullet', kind).save(a / 'cutaway' / form / f'bullet_{kind}.png'))
    return out
