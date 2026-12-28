"""apoc-gear's weapons for the hand: a deba out of a kitchen, a wooden bat, a fire axe, an army knife.

Each is drawn as the ordnance is (ordnance.py): a 16x16 icon in the bag, and boxes in the hand, on the ground and in a frame.
In the model the weapon stands on its end, its grip below, its edge to the west (as vanilla's axes have theirs once drawn
upright); it is held where vanilla's tools are held and at their slant ({@link _held}), whatever its size.
"""
from __future__ import annotations

import math
from pathlib import Path

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import INK, RED
from .ordnance import ALUMINUM, HANDS_AND_WORLD
from .palette import ramp
from .px import Canvas, Colour, h01, mix, outline

WHITE_WOOD = ramp('wpn_white_wood', '#5d4c37', '#7d694d', '#9f8a69', '#bfab87', '#d6c6a4', '#e8dcc0')
BAT_WOOD = ramp('wpn_bat_wood', '#4a3420', '#6b4d2f', '#8b6741', '#a98255', '#c39c6c', '#d8b78a')
TAPE = ramp('wpn_tape', '#1b1a19', '#2a2826', '#3b3835', '#504c47', '#6a655e')
STAMP = ramp('wpn_stamp', '#5a4a52', '#6d5b66')


# --- how they are held ----------------------------------------------------------------------------------------------------

def _turn(rotation, v):
    """{@code v} turned as an item's display turns it: about z, then y, then x."""
    x, y, z = v
    a, b, c = (math.radians(d) for d in rotation)
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return x, y, z


def _view(rotation, scale: float, point, to) -> dict:
    """The transform that turns and shrinks the model so and brings its {@code point} to {@code to}, both in sixteenths."""
    at = _turn(rotation, [(p - 8) * scale for p in point])
    return {'rotation': list(rotation), 'translation': [round(t - p, 2) + 0.0 for t, p in zip(to, at)], 'scale': [round(scale, 3)] * 3}


def _held(grip: float, middle: float, size: float, frame: float = 0.8, up: float = 0, lean: float = -20, aside: float = 0) -> dict:
    """Held by the middle of its grip, {@code grip} up the model, where vanilla's {@code item/handheld} has the grip of a sword,
    and as steep; {@code size} is how much of the model's own size it is, {@code up} how much higher one's own hand is held, for a
    short one to be seen whole; a long one leans back less ({@code lean}) and is further in ({@code aside}), or it would run out of
    the picture. Its left hand is vanilla's too: the edge ahead."""
    third = _view((0, -90, 10), 0.85 * size, (8, grip, 8), (0, -1.4, 1.4))
    first = _view((0, -90, lean), 0.68 * size, (8, grip, 8), (1.13 - aside, -1.0 + up, -0.4))
    left = lambda view: {**view, 'rotation': [0, 90, -view['rotation'][2]]}
    return {
        'thirdperson_righthand': third, 'thirdperson_lefthand': left(third),
        'firstperson_righthand': first, 'firstperson_lefthand': left(first),
        'ground': _view((0, 0, -45), 0.62 * size, (8, middle, 8), (0, 2.5, 0)),
        'fixed': _view((0, 180, -45), frame * size, (8, middle, 8), (0, 0, 0)),
    }


# --- painters ---------------------------------------------------------------------------------------------------------------

def _worn(shades, base: int, seed: str, along: float = 0.5) -> Painter:
    """A material with a little life in it: streaked along the weapon, lit from above, darker to the back."""
    def paint(tx: Tx) -> Colour:
        n = h01(seed, tx.face, round(tx.x * 2), round(tx.y * along), round(tx.z * 2))
        k = base + (1 if tx.face in ('up', 'west') else -1 if tx.face in ('down', 'east') else 0)
        k += 1 if n > 0.84 else -1 if n < 0.18 else 0
        return shades[max(0, min(len(shades.hexes) - 1, k))]
    return paint


def _flat(c: Colour) -> Painter:
    return lambda _tx: c


def _round(b: Block, lo: float, hi: float, wide: float, paint: Painter, top: bool = False, bottom: bool = False) -> None:
    """A round piece from {@code lo} to {@code hi} up the weapon: two boxes crossed, so that its corners are off."""
    r, q = wide / 2, wide * 0.33
    skip = tuple(f for f, shown in (('up', top), ('down', bottom)) if not shown)
    b.box((8 - r, lo, 8 - q), (8 + r, hi, 8 + q), paint, skip=skip)
    b.box((8 - q, lo + 0.05, 8 - r), (8 + q, hi - 0.05, 8 + r), paint, skip=skip)


# --- the models -------------------------------------------------------------------------------------------------------------

def model_kitchen_knife(b: Block) -> None:
    """A deba: a thick plain handle of white wood with a dark collar, a broad blade, black from the forge at the back, ground
    bright towards the edge; spots of rust, and a chip out of the edge."""
    wood = _worn(WHITE_WOOD, 3, 'deba_wood', 0.4)
    b.box((6.6, -3.0, 7.0), (9.4, 6.4, 9.0), wood)
    b.box((6.9, -2.9, 6.8), (9.1, 6.3, 9.2), wood, skip=('up', 'down'))
    b.box((6.4, 6.4, 6.7), (9.6, 8.2, 9.3), _flat(P.CHARCOAL[3]))
    b.box((7.2, 8.2, 7.5), (9.2, 9.4, 8.5), _flat(P.IRON[3]), skip=('down',))

    def blade(edge: float) -> Painter:
        def paint(tx: Tx) -> Colour:
            if tx.face in ('west', 'up') or tx.x < edge + 1.05 and tx.face != 'down':
                return ALUMINUM[5 if tx.face == 'west' else 4]
            if tx.face == 'east':
                return P.IRON[2]
            n = h01('deba', round(tx.x), round(tx.y))
            if n > 0.93:
                return P.RUST[3]
            across = 9.4 - tx.x                          # from the back to the edge
            if across < 1.9:
                return P.IRON[2 if n < 0.3 else 3]
            return P.IRON[5] if across < 2.9 else ALUMINUM[2] if n < 0.25 else ALUMINUM[3]
        return paint

    # From the heel to the point: the back runs straight, the edge comes in to it.
    for edge, lo, hi in ((3.4, 9.4, 13.0), (3.9, 13.0, 13.9), (3.4, 13.9, 16.4), (4.0, 16.4, 18.4), (4.9, 18.4, 20.0), (6.0, 20.0, 21.4), (7.3, 21.4, 22.6), (8.4, 22.6, 23.5)):
        b.box((edge, lo, 7.65), (9.4, hi, 8.35), blade(edge))


def model_baseball_bat(b: Block) -> None:
    """A school's wooden bat, its grip bound in tape that was white once; dents in the barrel, and what is left of a stamp."""
    wood = _worn(BAT_WOOD, 3, 'bat', 0.35)

    def tape(tx: Tx) -> Colour:
        n = h01('tape', tx.face, round(tx.x), round(tx.y), round(tx.z))
        if n > 0.9:
            return TAPE[4]
        return TAPE[1 if int(tx.y + (tx.x + tx.z) * 0.5) % 3 == 0 else 2 if n > 0.35 else 3]

    def barrel(tx: Tx) -> Colour:
        n = h01('dent', tx.face, round(tx.x), round(tx.y))
        if tx.face in ('north', 'south') and 15 < tx.y < 19 and abs(tx.x - 8) < 1.1 and n > 0.25:
            return STAMP[1 if n > 0.6 else 0]
        return BAT_WOOD[1] if n > 0.94 else wood(tx)

    _round(b, -5.0, -3.6, 3.4, wood, top=True, bottom=True)
    _round(b, -3.6, 5.8, 2.1, tape)
    _round(b, 5.8, 9.4, 2.3, wood, bottom=True)
    _round(b, 9.4, 12.2, 2.9, wood, bottom=True)
    _round(b, 12.2, 14.6, 3.5, wood, bottom=True)
    _round(b, 14.6, 21.6, 4.1, barrel, bottom=True)
    _round(b, 21.6, 22.6, 3.3, barrel, top=True)


def model_fire_axe(b: Block) -> None:
    """The axe out of a red locker on a ship or in a works: a long red shaft in a rubber grip, a red head ground bright at the
    edge, and a pick on its back."""
    red = _worn(RED, 2, 'axe_red', 0.3)

    def shaft(tx: Tx) -> Colour:
        # Worn to the wood where the other hand goes.
        n = h01('shaft', tx.face, round(tx.x), round(tx.y), round(tx.z))
        if 6 < tx.y < 13 and n > 0.62 or n > 0.95:
            return BAT_WOOD[2 if n < 0.8 else 3]
        return red(tx)

    def rubber(tx: Tx) -> Colour:
        return P.CHARCOAL[1 if int(tx.y + 40) % 3 == 0 else 3 if tx.face in ('west', 'up') else 2]

    def head(tx: Tx) -> Colour:
        n = h01('head', tx.face, round(tx.x), round(tx.y))
        return P.IRON[4] if n > 0.94 else red(tx)

    def edge(tx: Tx) -> Colour:
        if tx.face in ('north', 'south'):
            return ALUMINUM[4] if tx.x < 0.6 else ALUMINUM[2 + (h01('edge', round(tx.y)) > 0.4)]
        return ALUMINUM[5 if tx.face == 'west' else 3]

    b.box((6.5, -10.0, 6.9), (9.5, -8.2, 9.1), rubber)
    b.box((6.8, -8.2, 7.1), (9.2, 3.0, 8.9), rubber)
    b.box((7.0, 3.0, 7.25), (9.0, 30.6, 8.75), shaft)
    # The head, round the shaft.
    b.box((6.2, 23.4, 6.6), (9.8, 29.4, 9.4), head)
    b.box((3.6, 23.8, 7.0), (6.2, 28.9, 9.0), head, skip=('east',))
    b.box((1.6, 22.8, 7.3), (3.6, 29.6, 8.7), head)
    b.box((0.2, 21.8, 7.6), (1.6, 30.2, 8.4), edge)
    b.box((9.8, 24.8, 7.0), (12.4, 28.0, 9.0), head, skip=('west',))
    b.box((12.4, 25.3, 7.3), (14.8, 27.4, 8.7), _worn(P.IRON, 4, 'pick'), skip=('west',))
    b.box((14.8, 25.7, 7.6), (16.6, 26.9, 8.4), _flat(ALUMINUM[3]), skip=('west',))


def model_combat_knife(b: Block) -> None:
    """An army's knife: rubber grip, short guard, a black blade with a bright edge, and teeth on its back."""
    def rubber(tx: Tx) -> Colour:
        return P.CHARCOAL[1 if int(tx.y + 40) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

    def blade(tx: Tx) -> Colour:
        if tx.face == 'west' or tx.x < 7.2 and tx.face in ('north', 'south'):
            return ALUMINUM[4]
        n = h01('combat', round(tx.x), round(tx.y))
        return P.CHARCOAL[5 if tx.face == 'up' else 4 if n > 0.8 else 3]

    b.box((6.5, -3.6, 6.9), (9.5, -2.4, 9.1), _flat(P.IRON[3]))
    b.box((6.7, -2.4, 7.0), (9.3, 7.0, 9.0), rubber)
    b.box((7.0, -2.3, 6.8), (9.0, 6.9, 9.2), rubber, skip=('up', 'down'))
    b.box((5.4, 7.0, 6.9), (10.8, 8.0, 9.1), _flat(P.IRON[2]))
    # The edge runs straight, the back comes down to it at the point.
    for back, lo, hi in ((9.6, 8.0, 17.4), (9.0, 17.4, 18.8), (8.2, 18.8, 20.2), (7.4, 20.2, 21.6), (6.8, 21.6, 22.6)):
        b.box((6.2, lo, 7.6), (back, hi, 8.4), blade)
    for tooth in range(4):
        b.box((9.6, 10.0 + tooth * 1.8, 7.7), (10.2, 10.9 + tooth * 1.8, 8.3), _flat(P.CHARCOAL[4]), skip=('west',))


MODELS = {
    'kitchen_knife': (model_kitchen_knife, _held(1.7, 10.2, 0.46, 1.35, 2.4)),
    'baseball_bat': (model_baseball_bat, _held(0.8, 8.8, 0.68, 0.95, 0.8, 0, 1.2)),
    'fire_axe': (model_fire_axe, _held(1.5, 10.3, 0.62, 0.8, 0, 6, 1.6)),
    'combat_knife': (model_combat_knife, _held(2.3, 9.5, 0.46, 1.35, 2.4)),
}


# --- the icons --------------------------------------------------------------------------------------------------------------

def _slanted(at) -> Canvas:
    """An icon of something that lies from the bottom left to the top right: {@code at(t, s)} is the colour {@code t} texels up
    along it and {@code s} across, the edge's side (the upper left) below zero."""
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            c.put(x, y, at((x + 15 - y) / 2, x - (15 - y)))
    outline(c, lambda x, y: mix(c.get(x, y), INK, 0.72))
    return c


def kitchen_knife() -> Canvas:
    def at(t, s):
        if 1.5 <= t < 5.5 and 0 <= s <= 1:
            return WHITE_WOOD[4 if s == 0 else 3] if int(t * 2) % 5 else WHITE_WOOD[2]
        if 5.5 <= t < 6.5 and -1 <= s <= 2:
            return P.CHARCOAL[3 if s < 1 else 2]
        width = 5 if t < 10 else 4 if t < 11 else 3 if t < 12 else 1 if t < 13 else 0
        if 6.5 <= t < 13.5 and 1 - width <= s <= 1:
            if t == 9.5 and s == -4:
                return None
            return P.IRON[2 if s == 1 else 3 if s == 0 else 5] if s >= -1 else ALUMINUM[4 if s == 1 - width else 3]
        return None
    return _slanted(at)


def baseball_bat() -> Canvas:
    def at(t, s):
        if t < 1.5 or t > 13.5:
            return None
        if t < 2.5:
            return BAT_WOOD[3 if s <= 0 else 2] if -2 <= s <= 2 else None
        if t < 6.5:
            return (TAPE[1] if int(t * 2) % 3 == 0 else TAPE[3 if s <= 0 else 2]) if 0 <= s <= 1 else None
        half = 1 if t < 8 else 2 if t < 9.5 else 3
        if t > 13:
            half = 2
        if not -half <= s <= half:
            return None
        if 10.5 <= t <= 12 and s in (0, 1):
            return STAMP[1]
        return BAT_WOOD[5 if s == -half else 4 if s < 0 else 3 if s < half else 2]
    return _slanted(at)


def fire_axe() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 5 and 0 <= s <= 1:
            return P.CHARCOAL[2 if int(t * 2) % 3 == 0 else 4 - s]
        if 9.5 <= t < 12.5:
            if -6 <= s <= -5:
                return ALUMINUM[4 if s == -6 else 3]
            if -4 <= s <= 2:
                return RED[3 if s < -1 else 2] if 10 <= t or s < -2 else RED[1]
            if 3 <= s <= 5 and 10 <= t < 12:
                return P.IRON[5 if s < 5 else 4]
            if s == 6 and 10.5 <= t < 11.5:
                return P.IRON[4]
        if 5 <= t < 13.5 and 0 <= s <= 1:
            return RED[3 if s == 0 else 1]
        return None
    return _slanted(at)


def combat_knife() -> Canvas:
    def at(t, s):
        if 1.5 <= t < 5.5 and 0 <= s <= 1:
            return P.CHARCOAL[2 if int(t * 2) % 2 == 0 else 5 - s]
        if 5.5 <= t < 6.5 and -2 <= s <= 3:
            return P.IRON[4 if s < 1 else 3]
        if 6.5 <= t < 13.5 and -1 <= s <= (1 if t < 12 else 0 if t < 13 else -1):
            return ALUMINUM[4] if s == -1 else P.CHARCOAL[5 if s == 0 else 3]
        if s == 2 and 7.5 <= t < 10.5 and int(t) % 2 == 0:
            return P.CHARCOAL[3]
        return None
    return _slanted(at)


ICONS = [kitchen_knife, baseball_bat, fire_axe, combat_knife]


def export(root: Path) -> list[Path]:
    from .export import assets, model_json

    a = assets(root, 'gear', 'apoc_gear')
    out: list[Path] = []

    def write(rel: str, obj: dict) -> None:
        p = a / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(model_json(obj), encoding='utf-8')
        out.append(p)

    for draw in ICONS:
        out.append(draw().save(a / 'textures/item' / f'{draw.__name__}.png'))
    for name, (build, display) in MODELS.items():
        b = Block(f'apoc_gear:item/weapon/{name}')
        build(b)
        m, textures, _ = b.build()
        no_flicker(m['elements'])
        m.pop('parent', None)
        m['display'] = display
        write(f'models/item/weapon/{name}.json', m)
        sheet = a / 'textures/item/weapon' / f'{name}.png'
        sheet.parent.mkdir(parents=True, exist_ok=True)
        textures[''].save(sheet)
        out.append(sheet)
        write(f'models/item/{name}.json', {
            'parent': 'neoforge:item/default',
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'apoc_gear:item/{name}'},
            'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_gear:item/{name}'}},
            'perspectives': {k: {'parent': f'apoc_gear:item/weapon/{name}'} for k in HANDS_AND_WORLD},
        })
    return out
