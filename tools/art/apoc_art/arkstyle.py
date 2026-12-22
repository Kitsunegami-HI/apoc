"""Architecture for the ark. All the cuts, bands and glazing are at sixteen pixels to the block."""
from __future__ import annotations

from pathlib import Path

from .ark_palette import CHAMPAGNE, GRAPHITE, IVORY, JADE, MILK, STONE
from .arkkit import NS, WARN, flat
from .blockmodel import SIDES, Block, Tx, no_flicker
from .blocks import bevel
from .px import Canvas, Colour, mix

# Cooler shadows in carved stone and a greener light than the repair station's screen.
JOINT = mix(STONE[3], GRAPHITE[5], 0.24)
GILT = (4, 4, 5, 6, 5, 4, 4, 3, 3, 4, 5, 5, 4, 4, 3, 4)


def _gold(c: Canvas, y: int, start: int = 0, end: int = 15) -> None:
    for x in range(start, end + 1):
        c.put(x, y, CHAMPAGNE[GILT[x]])


def _wall(joint: int | None = None, height: int = 16) -> Canvas:
    """Long courses. The vertical joint may fall inside a block, or skip it altogether."""
    c = Canvas(16, 16)
    for y in range(16):
        v = y % height
        # A narrow roll of reflected light below the arris, then a broad warm plane.
        if v < 3:
            tone = (IVORY[6], IVORY[5], mix(IVORY[5], IVORY[6], 0.6))[v]
        elif v == height - 2:
            tone = mix(IVORY[4], IVORY[3], 0.22)
        elif v == height - 1:
            tone = mix(IVORY[3], STONE[3], 0.32)
        else:
            tone = mix(IVORY[5], IVORY[4], (v * 5 // height) * 0.16)
        c.hline(0, 15, y, tone)
    if joint is not None:
        for top in range(0, 16, height):
            foot = top + height - 2
            c.vline(joint - 1, top + 1, foot - 1, IVORY[4])
            c.vline(joint, top, foot, mix(STONE[3], IVORY[3], 0.5))
            c.vline(joint + 1, top + 1, foot - 1, IVORY[6])
            for y, dy in ((top, 1), (foot, -1)):
                c.hline(joint - 1, joint + 1, y, IVORY[3])
                c.put(joint, y, JOINT)
                c.put(joint, y + dy, STONE[3])
                for s in (-1, 1):
                    c.put(joint + 2 * s, y, IVORY[4])
                    c.put(joint + s, y + dy, IVORY[4])
                    c.put(joint + 2 * s, y + dy, IVORY[6])
                    c.put(joint + s, y + 2 * dy, IVORY[6])
    return c


def _trimmed() -> Canvas:
    c = _wall()
    # The upper ledge casts a longer shadow. The lower one rolls out towards the viewer.
    for y, index in ((0, 6), (1, 4), (3, 2), (4, 4), (10, 6), (11, 3), (12, 6), (14, 4), (15, 2)):
        c.hline(0, 15, y, IVORY[index])
    _gold(c, 2)
    _gold(c, 13)
    # Two leaves opening around a small lozenge in the moulding.
    for s in (-1, 1):
        x = 8 if s == 1 else 7
        for d, y in ((0, 7), (1, 8), (2, 9), (3, 10), (4, 10)):
            c.put(x + d * s, y - 1, IVORY[6])
            c.put(x + d * s, y, CHAMPAGNE[3 + (d % 3)])
            c.put(x + d * s, y + 1, IVORY[2])
        c.put(x, 9, CHAMPAGNE[5])
        c.put(x, 10, CHAMPAGNE[3])
    return c


def _rune() -> tuple[Canvas, Canvas]:
    c = _wall()
    line = Canvas(16, 16, JADE[4])
    for x in range(16):
        d = min(x, 15 - x)
        # One continuous light, swelling to a cut jewel. Only the core is full bright.
        for dy, colour in ((-2, IVORY[4]), (-1, JADE[1]), (0, JADE[3]), (1, JADE[2]), (2, IVORY[6])):
            c.put(x, 8 + dy, colour)
        line.put(x, 8, JADE[5 if d in (2, 6, 7) else 4])
        if d >= 4:
            for sign in (-1, 1):
                r = d - 3
                c.put(x, 8 + sign * (r + 1), IVORY[6 if sign == 1 else 3])
                c.put(x, 8 + sign * r, CHAMPAGNE[5 if sign == -1 else 3])
                c.put(x, 8 + sign * (r - 1), JADE[0])
        if d >= 6:
            c.vline(x, 7, 9, JADE[2])
        if d == 7:
            c.vline(x, 6, 10, JADE[3])
            c.vline(x, 7, 9, JADE[4])
            line.put(x, 8, JADE[6])
    return c, line


def _stone(cut: int = 0, polished: bool = False) -> Canvas:
    """Broken hairlines in the same pale ground, with no continuous motif in the middle."""
    base = mix(STONE[5], IVORY[5], 0.45 if polished else 0.05)
    c = Canvas(16, 16, base)
    # Only the tips meet: a dark thread across the horizontal joint, a glint across the vertical.
    # The two sets of strokes on each cut follow the grain without outlining each other.
    strokes = (
        (((5, 0, 6, 2), (8, 3, 11, 4), (2, 12, 5, 15)),
         ((0, 10, 2, 11), (5, 3, 7, 4), (11, 7, 12, 8), (14, 9, 15, 10))),
        (((5, 0, 3, 3), (10, 6, 8, 8), (6, 12, 5, 15)),
         ((0, 10, 4, 8), (9, 9, 8, 10), (10, 13, 12, 12), (14, 11, 15, 10))),
        (((5, 0, 5, 1), (2, 5, 6, 5), (9, 4, 13, 3), (5, 15, 6, 14)),
         ((0, 10, 3, 10), (4, 6, 7, 6), (8, 11, 10, 11), (13, 10, 15, 10))),
    )
    dark, glints = strokes[cut]
    for line in dark:
        c.line(*line, mix(base, STONE[4], 0.10))
    for line in glints:
        c.line(*line, mix(base, IVORY[6], 0.14 if polished else 0.10))
    if not polished:
        # Let the bevel disappear between the clipped corners of adjacent pavers.
        for i in range(16):
            edge = min(i, 15 - i)
            shadow = mix(STONE[3], STONE[5], 0.18 + min(edge, 5) * 0.14)
            c.put(i, 15, shadow)
            c.put(15, i, shadow)
            if 0 < i < 15:
                light = mix(STONE[6], STONE[5], min(edge, 5) * 0.11)
                c.put(i, 0, light)
                c.put(0, i, light)
        for x, dx in ((0, 1), (14, -1)):
            for y, dy in ((0, 1), (14, -1)):
                c.put(x, y, STONE[4])
                c.points(((x + dx, y), (x, y + dy)), mix(STONE[4], STONE[5], 0.4))
                c.put(x + dx, y + dy, STONE[6])
    return c


def _inlaid(corner: bool) -> Canvas:
    c = _stone()
    # The fillet sits two pixels in from the outside edge on both pieces.
    path = [(13, y) for y in range(16)]
    if corner:
        path = ([(x, 2) for x in range(9)] + [(9, 3), (10, 3), (11, 4), (12, 5), (12, 6)]
                + [(13, y) for y in range(7, 16)])
    for x, y in path:
        c.points(((x + 1, y), (x, y - 1)), STONE[6])
    for x, y in path:
        c.points(((x - 1, y), (x, y + 1)), CHAMPAGNE[2])
    for i, (x, y) in enumerate(path):
        c.put(x, y, CHAMPAGNE[GILT[i % 16]])
    if corner:
        # A small four-pointed leaf on the inside of the turn.
        for d in range(3):
            c.hline(4 + d, 10 - d, 8 - d, CHAMPAGNE[4 + (d == 1)])
            c.hline(4 + d, 10 - d, 9 + d, STONE[4])
        c.vline(7, 5, 11, CHAMPAGNE[3])
        c.put(7, 8, IVORY[6])
        c.put(6, 8, CHAMPAGNE[6])
    return c


def _frame() -> Canvas:
    c = Canvas(16, 16, GRAPHITE[3])
    bevel(c, GRAPHITE, 0, 0, 15, 15, 5, 1)
    bevel(c, GRAPHITE, 2, 2, 13, 13, 1, 5)
    c.rect(3, 3, 12, 12, GRAPHITE[2])
    for y in range(4, 12):
        d = min(y - 4, 11 - y)
        cut = max(0, 2 - d)
        c.hline(4 + cut, 11 - cut, y, mix(GRAPHITE[3], GRAPHITE[2], (y - 4) * 0.09))
        c.put(4 + cut, y, GRAPHITE[4])
        c.put(11 - cut, y, GRAPHITE[1])
    c.hline(6, 9, 4, GRAPHITE[4])
    c.hline(6, 9, 11, GRAPHITE[1])
    for x, dx in ((1, 1), (14, -1)):
        for y, dy in ((1, 1), (14, -1)):
            c.line(x, y + 2 * dy, x + 2 * dx, y, GRAPHITE[4])
            c.put(x + dx, y + dy, CHAMPAGNE[3])
            c.put(x, y, GRAPHITE[6])
    return c


def _hazard() -> Canvas:
    c = Canvas(16, 16, GRAPHITE[2])
    for y in range(2, 14):
        for x in range(16):
            stripe = (x + y) % 8
            if stripe < 4:
                c.put(x, y, WARN[(4, 3, 3, 2)[stripe] - (y == 2) + (y == 13)])
            else:
                c.put(x, y, GRAPHITE[3 if stripe == 7 else 2])
    for y, index in ((0, 5), (1, 1), (14, 5), (15, 1)):
        c.hline(0, 15, y, GRAPHITE[index])
        c.points(((2, y), (13, y)), GRAPHITE[3 if index == 5 else 4])
    return c


def _pillar(top: bool, bottom: bool) -> Canvas:
    # Model the roundness in the flutes so a wall built against the shaft still seals.
    c = Canvas(16, 16)
    groove = mix(STONE[2], IVORY[3], 0.45)
    for x in range(16):
        d = min(x, 15 - x)
        lip = IVORY[4 if x < 8 else 5]
        tone = (IVORY[2], IVORY[4], lip, groove, IVORY[6], lip, groove, IVORY[6])[d]
        c.vline(x, 0, 15, tone)
        if top:
            c.put(x, 0, IVORY[5 - (d < 2)])
            c.put(x, 1, CHAMPAGNE[GILT[x]])
            c.put(x, 2, IVORY[1 - (d < 2)])
        if bottom:
            c.put(x, 13, IVORY[6 - (d < 2)])
            c.put(x, 14, CHAMPAGNE[GILT[x]])
            c.put(x, 15, IVORY[2 - (d < 2)])
    return c


def _pillar_end() -> Canvas:
    """Keep the original veined inset on the end face, independent of the floor finishes."""
    base = mix(STONE[5], IVORY[5], 0.45)
    end = Canvas(16, 16, base)
    vein = Canvas(16, 16)
    for path in (((6, 0), (6, 2), (8, 4), (12, 5), (14, 8), (15, 9)),
                 ((0, 9), (2, 9), (5, 11), (6, 15))):
        for p, q in zip(path, path[1:]):
            vein.line(*p, *q, STONE[4])
    for x in range(16):
        for y in range(16):
            strength = min(x + 1, y + 1, 16 - x, 16 - y, 4) / 4
            for dx, dy, tone, amount in ((0, 0, STONE[4], 0.39), (1, -1, IVORY[6], 0.5),
                                          (1, -2, IVORY[6], 0.34), (2, -2, IVORY[6], 0.25),
                                          (-1, 1, STONE[4], 0.21), (-1, 2, STONE[4], 0.12)):
                if vein.opaque(x + dx, y + dy):
                    end.put(x, y, mix(base, tone, strength * amount))
                    break
    bevel(end, IVORY, 0, 0, 15, 15, 6, 2)
    bevel(end, IVORY, 2, 2, 13, 13, 3, 6)
    for x in (3, 12):
        for y in (3, 12):
            end.put(x, y, CHAMPAGNE[4])
    return end


def _compass() -> tuple[Canvas, set]:
    """A gilt compass rose, reflected in four quadrants. Only the outer jade ring emits light."""
    c = _stone()
    lit = set()
    quadrant = (
        '......gg',
        '....ggdd',
        '...gddcc',
        '..gdccdp',
        '.gdcdddp',
        '.gdcdrpp',
        'gdcddppp',
        'gdcppppj',
    )
    # Centre on a single pixel, leaving the far row and column for the tile joints.
    for x in range(15):
        for y in range(15):
            u, v = min(x, 14 - x), min(y, 14 - y)
            mark = quadrant[v][u]
            if mark == 'c':
                lit.add((x, y))
            light = (x < 7) != (y < 7)
            colours = {'g': CHAMPAGNE[5 if x + y < 15 else 3], 'd': JADE[0], 'c': JADE[5 if u + v > 8 else 4],
                       'r': CHAMPAGNE[4], 'p': CHAMPAGNE[6 if light else 3], 'j': MILK[6]}
            c.put(x, y, colours.get(mark))
    return c, lit


def _diffuser() -> tuple[Canvas, set]:
    c = _wall()
    bevel(c, IVORY, 0, 0, 15, 15, 6, 3)
    lit = set()
    for x in range(16):
        for y in range(16):
            u, v = abs(2 * x - 15), abs(2 * y - 15)
            radius = u * u + v * v
            if radius > 226:
                continue
            if radius > 180:
                tone = IVORY[2 if x + y < 15 else 6]
            elif radius > 144:
                tone = CHAMPAGNE[3 if y < 8 else 5]
            elif radius > 104:
                tone = CHAMPAGNE[1]
            else:
                lit.add((x, y))
                # Stepped petals on a warm opal lens.
                tone = MILK[2 if radius > 80 else 4 if u == v or radius > 52 else 6]
                if max(u, v) == 1:
                    tone = MILK[3]
            c.put(x, y, tone)
    for x in (1, 14):
        for y in (1, 14):
            c.put(x, y, CHAMPAGNE[4])
    return c, lit


def _lit(el: dict) -> dict:
    el.update(shade=False, neoforge_data={'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False})
    return el


def _lit_top(top: str, body: str, lit: set) -> dict:
    """Tile an opaque top with disjoint quads. The stone stays shaded, even right against a lit pixel."""
    from .facility import block_model, full_cube_el
    base = full_cube_el('body', 'body', 'front', 'body')
    del base['faces']['up']
    elements = [base]
    covered = set()
    for z in range(16):
        for x in range(16):
            if (x, z) in covered:
                continue
            glow = (x, z) in lit

            def matches(i, j):
                return (i, j) not in covered and ((i, j) in lit) == glow

            x1, z1 = x + 1, z + 1
            while x1 < 16 and matches(x1, z):
                x1 += 1
            while z1 < 16 and all(matches(i, z1) for i in range(x, x1)):
                z1 += 1
            covered.update((i, j) for i in range(x, x1) for j in range(z, z1))
            el = {'from': [x, 16, z], 'to': [x1, 16, z1],
                  'faces': {'up': {'texture': '#front', 'uv': [x, z, x1, z1], 'cullface': 'up'}}}
            elements.append(_lit(el) if glow else el)
    no_flicker(elements)
    return block_model({'body': NS + body, 'front': NS + top}, elements)


def _rune_model() -> dict:
    from .facility import block_model, full_cube_el
    # Three solid bands share their boundaries. No alpha test, gaps or second skin to flicker.
    elements = []
    for y0, y1, key in ((0, 7, 'side'), (7, 8, 'line'), (8, 16, 'side')):
        el = full_cube_el(key, key, 'end', 'end')
        el['from'][1], el['to'][1] = y0, y1
        for face in SIDES:
            el['faces'][face]['uv'] = [0, 16 - y1, 16, 16 - y0]
        if y0:
            del el['faces']['down']
        if y1 < 16:
            del el['faces']['up']
        elements.append(_lit(el) if key == 'line' else el)
    return block_model({'end': NS + 'ark_ivory_panel', 'side': NS + 'ark_rune_panel',
                        'line': NS + 'ark_rune_panel_line'}, elements)


def _lamp() -> Block:
    b = Block(NS + 'ark_lamp')
    # A stepped foot and two collars within the standing lamp's original outline.
    b.box((5, 0, 5), (11, 1, 11), {'side': flat(GRAPHITE[3]), 'up': flat(GRAPHITE[5]), 'down': flat(GRAPHITE[2])})
    b.box((6, 1, 6), (10, 2, 10), {'side': lambda t: CHAMPAGNE[3 + t.i % 3], 'up': flat(IVORY[4])})
    b.box((7, 2, 7), (9, 7, 9), lambda t: (IVORY[6 - t.i * 2], IVORY[5 - t.i], IVORY[5 - t.i],
          IVORY[4 - t.i], GRAPHITE[4])[t.j], sheet='stem', only=SIDES)
    b.box((5.5, 7, 5.5), (10.5, 8, 10.5), {'side': lambda t: CHAMPAGNE[GILT[t.i] - 1],
          'up': flat(CHAMPAGNE[4]), 'down': flat(CHAMPAGNE[2])})

    def opal(t: Tx) -> Colour:
        return MILK[(2, 4, 5, 4, 2)[t.j] + (0 < t.i < 3)]

    b.box((6, 8, 6), (10, 13, 10), opal, sheet='diffuser', only=SIDES, lit=True)
    for x in (6, 10):
        for z in (6, 10):
            b.box((x - 0.5, 8, z - 0.5), (x + 0.5, 13, z + 0.5),
                  lambda t: CHAMPAGNE[(2, 4, 5, 4, 3)[t.j]], only=SIDES)
    b.box((5, 13, 5), (11, 14, 11), {'side': lambda t: CHAMPAGNE[GILT[t.i]],
          'up': lambda t: IVORY[4 + t.edge] if t.edge < 2 else CHAMPAGNE[4],
          'down': flat(CHAMPAGNE[2])}, sheet='shade')
    return b


def _glass(pane: bool = False) -> Canvas:
    c = Canvas(16, 16)
    # Keep the view clear. A pair of glints sits close to the clips, out of the sight line.
    for i in range(16):
        c.put(i, 0, CHAMPAGNE[GILT[i]])
        c.put(i, 15, CHAMPAGNE[GILT[i] - 1])
        if pane:
            c.put(7, i, CHAMPAGNE[GILT[i]])
            c.put(8, i, CHAMPAGNE[GILT[i] - 2])
        else:
            c.put(0, i, CHAMPAGNE[GILT[i] - 1])
            c.put(15, i, CHAMPAGNE[GILT[i]])
    for x, dx in ((6, -1), (9, 1)) if pane else ((1, 1), (14, -1)):
        for y, dy in ((1, 1), (14, -1)):
            c.put(x, y, CHAMPAGNE[2])
            c.points(((x + dx, y), (x, y + dy)), CHAMPAGNE[5])
    sheen = mix(JADE[5], IVORY[6], 0.65)
    c.line(2, 5, 5, 2, sheen)
    c.line(11, 13, 13, 11, sheen)
    return c


def _arch(name: str, centre: bool) -> Block:
    """A three-block fanlight. Viewed from the north, the unturned shoulder goes on the left."""
    # Depth to the underside of the arch, in columns across half the opening.
    depth = (16, 16, 15, 12, 10, 9, 8, 7, 6, 6, 5, 5, 4, 4, 4, 3, 3, 3, 3, 3, 3, 3, 3, 3)
    arc = depth + depth[::-1]
    start = 16 if centre else 0
    b = Block(NS + name)

    def masonry(t: Tx) -> Colour:
        # Sample the same arch from both sides, including the little wedge-shaped joints.
        x, y = start + 15 - int(t.x), 15 - int(t.y)
        d = min(x, 47 - x)
        if t.face in ('north', 'south'):
            if d >= 20 and y <= 2:
                return (CHAMPAGNE[4], IVORY[6], CHAMPAGNE[3])[y]
            if y >= depth[d] - 1 or y >= arc[d + 1]:
                return CHAMPAGNE[GILT[d % 16]]
            if y >= depth[d] - 2 or y >= arc[d + 2]:
                return CHAMPAGNE[2]
            if (d, y) in ((1, 7), (2, 8), (3, 8), (7, 0), (8, 1), (8, 2), (9, 3), (16, 0), (16, 1)):
                return IVORY[3]
            return IVORY[6 if y == 0 or y == depth[d] - 3 else 5]
        if t.face == 'up':
            return IVORY[5]
        if t.face == 'down' or 0 < t.x < 16:
            return (CHAMPAGNE[4], IVORY[3], IVORY[5], IVORY[4], IVORY[4], IVORY[5], IVORY[3], CHAMPAGNE[2])[int(min(t.z, 16 - t.z))]
        return IVORY[4]

    # Solid stepped stone from front to back, with a thin window halfway into the reveal.
    x = 0
    while x < 16:
        stop = x + 1
        height = arc[start + x]
        while stop < 16 and arc[start + stop] == height:
            stop += 1
        # Omit the buried faces where adjacent steps touch.
        visible = ['north', 'south', 'up', 'down']
        if x == 0 or arc[start + x - 1] < height:
            visible.append('east')
        if stop == 16 or arc[start + stop] < height:
            visible.append('west')
        b.box((16 - stop, 16 - height, 0), (16 - x, 16, 16), masonry, only=visible)
        x = stop

    fan = Canvas(48, 16)
    for x in (2, 9, 17, 30, 38, 45):
        fan.line(x, 1, 23 if x < 24 else 24, 18, CHAMPAGNE[4])
    fan.hline(0, 47, 15, CHAMPAGNE[3])
    # A pendant at the crown and a half sun where the spokes meet.
    for x in range(48):
        d = min(x, 47 - x)
        if d >= 20:
            fan.vline(x, 3, 3 + d - 20, CHAMPAGNE[4])
            fan.vline(x, 35 - d, 14, CHAMPAGNE[5])
        if d >= 22:
            fan.put(x, 4, JADE[3])
            fan.put(x, 13, IVORY[6])
    b.box((0, 0, 7), (16, 16, 9), lambda t: fan.get(start + 15 - int(t.x), t.j), only=('north', 'south'))
    return b


def _connections(name: str) -> dict:
    parts = [{'apply': {'model': NS + name + '_post'}}]
    for direction, side, turn, cap, cap_turn in (
            ('north', 'side', 0, 'noside', 0), ('east', 'side', 90, 'noside_alt', 0),
            ('south', 'side_alt', 0, 'noside_alt', 90), ('west', 'side_alt', 90, 'noside', 270)):
        for connected, part, y in (('true', side, turn), ('false', cap, cap_turn)):
            model = {'model': f'{NS}{name}_{part}'}
            if y:
                model['y'] = y
            parts.append({'when': {direction: connected}, 'apply': model})
    return {'multipart': parts}


def _railing(part: str) -> Block:
    b = Block(NS + 'ark_railing_' + part)
    lo, hi = (7, 0, 7), (9, 16, 9)
    if part == 'post':
        b.box(lo, hi, {'up': flat(CHAMPAGNE[6]), 'down': flat(GRAPHITE[3])})
        return b
    face = {'side': 'north', 'side_alt': 'south', 'noside': 'north', 'noside_alt': 'east'}[part]

    def upright(t: Tx) -> Colour:
        if t.j >= 14:
            return GRAPHITE[5 - t.i - (t.j == 15)]
        if t.j in (0, 1, 3, 11, 13):
            return CHAMPAGNE[5 - t.i - (t.j in (1, 11))]
        return IVORY[6 - 3 * t.i]

    b.plane(lo, hi, face, upright)
    if part in ('side', 'side_alt'):
        # A scroll bracket below the handrail and a turned foot on the lower bar.
        for y, length, width in ((3, 7, 1), (4, 1, 1), (10, 1, 1), (11, 2, 1), (12, 4, 1), (13, 7, 2)):
            z0, z1 = (7 - length, 7) if face == 'north' else (9, 9 + length)
            b.box((8 - width / 2, y, z0), (8 + width / 2, y + 1, z1),
                  {'up': flat(CHAMPAGNE[6]), 'down': flat(CHAMPAGNE[2]),
                   'side': lambda t: CHAMPAGNE[GILT[int(min(t.z, 16 - t.z))]]},
                  skip=('south' if face == 'north' else 'north',))
    return b


def _rail_icon() -> Canvas:
    c = Canvas(16, 16)
    for x in (1, 7, 13):
        c.vline(x, 1, 14, IVORY[5])
        c.vline(x + 1, 1, 14, IVORY[3])
        c.hline(x, x + 1, 0, CHAMPAGNE[5])
        c.hline(x, x + 1, 15, GRAPHITE[4])
        c.hline(x - 2, x + 3, 3, CHAMPAGNE[3])
        c.hline(x - 1, x + 2, 4, CHAMPAGNE[4])
        c.hline(x, x + 1, 13, CHAMPAGNE[3])
    _gold(c, 2)
    _gold(c, 12)
    return c


def _turns(name: str) -> dict:
    return {f'facing={f}': {'model': NS + name, 'y': y}
            for f, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}


def _export_stairs(write_json, name: str, tex_map: dict[str, str]) -> None:
    from .facility import item_block
    for suffix, parent in (('', 'minecraft:block/stairs'),
                           ('_inner', 'minecraft:block/inner_stairs'),
                           ('_outer', 'minecraft:block/outer_stairs')):
        write_json(f'models/block/{name}{suffix}.json', {'parent': parent, 'textures': tex_map})

    def stair_variant(facing: str, half: str, shape: str) -> dict:
        base_y = {'east': 0, 'south': 90, 'west': 180, 'north': 270}[facing]
        if shape == 'straight':
            sub, y = '', base_y
        elif shape in ('inner_left', 'outer_left'):
            sub = '_inner' if shape == 'inner_left' else '_outer'
            y = (base_y + (270 if half == 'bottom' else 0)) % 360
        else:
            sub = '_inner' if shape == 'inner_right' else '_outer'
            y = (base_y + (0 if half == 'bottom' else 90)) % 360
        entry = {'model': f'{NS}{name}{sub}'}
        if half == 'top':
            entry['x'] = 180
        if y:
            entry['y'] = y
        if half == 'top' or y:
            entry['uvlock'] = True
        return entry

    write_json(f'blockstates/{name}.json', {
        'variants': {
            f'facing={f},half={h},shape={sh}': stair_variant(f, h, sh)
            for f in ('east', 'west', 'south', 'north')
            for h in ('bottom', 'top')
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right')
        }
    })
    write_json(f'models/item/{name}.json', item_block(f'{NS}{name}'))


def _export_slab(write_json, name: str, full_model: str, tex_map: dict[str, str]) -> None:
    from .facility import item_block
    write_json(f'models/block/{name}.json', {'parent': 'minecraft:block/slab', 'textures': tex_map})
    write_json(f'models/block/{name}_top.json', {'parent': 'minecraft:block/slab_top', 'textures': tex_map})
    write_json(f'blockstates/{name}.json', {
        'variants': {
            'type=bottom': {'model': f'{NS}{name}'},
            'type=double': {'model': f'{NS}{full_model}'},
            'type=top': {'model': f'{NS}{name}_top'},
        }
    })
    write_json(f'models/item/{name}.json', item_block(f'{NS}{name}'))


def export(root: Path) -> list[Path]:
    from .export import assets, model_json
    from .facility import item_block, item_generated
    a = assets(root, 'ark', 'apoc_ark')
    written = []

    def write_json(rel, obj):
        path = a / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(obj), encoding='utf-8')
        written.append(path)

    def write_tex(name, c):
        written.append(c.save(a / 'textures/block' / (name + '.png')))

    def state(name, variants=None):
        write_json(f'blockstates/{name}.json', {'variants': variants or {'': {'model': NS + name}}})

    def block(name, model, variants=None):
        write_json(f'models/block/{name}.json', model)
        write_json(f'models/item/{name}.json', item_block(NS + name))
        state(name, variants)

    def column(side, end):
        return {'parent': 'minecraft:block/cube_column', 'textures': {'side': NS + side, 'end': NS + end}}

    def courses(base, cuts):
        choices = []
        for suffix, c in zip(('', '_b', '_c'), cuts, strict=True):
            name = base + suffix
            write_tex(name, c)
            write_json(f'models/block/{name}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + name}})
            choices.append({'model': NS + name})
        write_json(f'models/item/{base}.json', item_block(NS + base))
        state(base, {'': choices})

    wall, tiles, polished = 'ark_ivory_panel', 'ark_stone_tiles', 'ark_polished_stone'
    courses(wall, [_wall(4), _wall(11), _wall()])
    courses(tiles, [_stone(i) for i in range(3)])
    courses(polished, [_stone(i, polished=True) for i in range(3)])

    name = 'ark_ivory_panel_trimmed'
    write_tex(name, _trimmed())
    block(name, column(name, wall))
    skin, line = _rune()
    write_tex('ark_rune_panel', skin)
    write_tex('ark_rune_panel_line', line)
    block('ark_rune_panel', _rune_model())

    for base in (wall, tiles, polished):
        # Both halves of the side texture have a finished edge at half height.
        side = base + '_step'
        c = _wall(7, height=8) if base == wall else _stone(polished=base == polished)
        if base != wall:
            for y in (0, 8):
                c.hline(0, 15, y, STONE[6])
                c.hline(0, 15, y + 6, STONE[4])
                c.hline(0, 15, y + 7, STONE[3])
        write_tex(side, c)
        textures = {'top': NS + base, 'bottom': NS + base, 'side': NS + side}
        _export_slab(write_json, base + '_slab', base, textures)
        if base != polished:
            _export_stairs(write_json, base + '_stairs', textures)

    for name in ('ark_stone_tiles_inlaid', 'ark_stone_tiles_corner'):
        write_tex(name, _inlaid(name.endswith('_corner')))
        block(name, column(tiles, name), _turns(name))

    name = 'ark_compass_tiles'
    c, lit = _compass()
    write_tex(name, c)
    block(name, _lit_top(name, tiles, lit))

    name = 'ark_graphite_frame'
    write_tex(name, _frame())
    block(name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + name}})

    write_tex('ark_pillar_end', _pillar_end())
    variants = {}
    for suffix, top, bottom in (('', True, True), ('_top', True, False), ('_bottom', False, True), ('_middle', False, False)):
        name = 'ark_pillar' + suffix
        write_tex(name, _pillar(top, bottom))
        write_json(f'models/block/{name}.json', column(name, 'ark_pillar_end'))
        # The local top points up, north or east after the original column rotations.
        for axis, turn in (('y', {}), ('z', {'x': 90}), ('x', {'x': 90, 'y': 90})):
            negative, positive = (top, bottom) if axis == 'z' else (bottom, top)
            key = f'axis={axis},negative_end={negative},positive_end={positive}'.lower()
            variants[key] = {'model': NS + name, **turn}
    state('ark_pillar', variants)
    write_json('models/item/ark_pillar.json', item_block(NS + 'ark_pillar'))

    name = 'ark_glass'
    write_tex(name, _glass())
    block(name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + name}, 'render_type': 'minecraft:cutout'})
    for name in ('ark_arch_shoulder', 'ark_arch_keystone'):
        written.extend(_arch(name, name.endswith('_keystone')).write(a, name, item=name))
        state(name, _turns(name))

    pane, rail = 'ark_glass_pane', 'ark_railing'
    write_tex(pane, _glass(pane=True))
    edge = Canvas(16, 16)
    for y in range(16):
        _gold(edge, y)
    write_tex(pane + '_edge', edge)
    for part in ('post', 'side', 'side_alt', 'noside', 'noside_alt'):
        write_json(f'models/block/{pane}_{part}.json', {
            'parent': 'minecraft:block/template_glass_pane_' + part, 'render_type': 'minecraft:cutout',
            'textures': {'pane': NS + pane, 'edge': NS + pane + '_edge'}})
        written.extend(_railing(part).write(a, rail + '_' + part))
    write_tex(rail, _rail_icon())
    for name in (pane, rail):
        write_json(f'blockstates/{name}.json', _connections(name))
        write_json(f'models/item/{name}.json', item_generated(NS + name))

    name = 'ark_light_panel'
    c, lit = _diffuser()
    write_tex(name, c)
    block(name, _lit_top(name, wall, lit), {
        f'facing={f}': {'model': NS + name, 'x': x, 'y': y}
        for f, x, y in (('up', 0, 0), ('down', 180, 0), ('north', 90, 0), ('east', 90, 90),
                        ('south', 90, 180), ('west', 90, 270))})
    name = 'ark_lamp'
    written.extend(_lamp().write(a, name, item=name))
    state(name)

    write_tex('ark_hazard_floor', _hazard())
    block('ark_hazard_floor', {'parent': 'minecraft:block/cube_bottom_top',
                               'textures': {'top': NS + 'ark_hazard_floor', 'side': NS + 'ark_graphite_frame',
                                            'bottom': NS + 'ark_graphite_frame'}})
    return written
