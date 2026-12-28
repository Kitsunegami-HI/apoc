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
DARK_WOOD = ramp('wpn_dark_wood', '#261912', '#3a261a', '#523624', '#6c4931', '#875f41')
TAPE = ramp('wpn_tape', '#1b1a19', '#2a2826', '#3b3835', '#504c47', '#6a655e')
STAMP = ramp('wpn_stamp', '#5a4a52', '#6d5b66')
BRASS = ramp('wpn_brass', '#4e3916', '#745620', '#9c762c', '#c3983d', '#e0b958', '#f0d68a')
CHROME = ramp('wpn_chrome', '#5c646c', '#7b848d', '#9ca5ae', '#bcc5ce', '#d9e1e8', '#f0f5f8')
OLIVE_DRAB = ramp('wpn_olive_drab', '#22281c', '#313a28', '#445036', '#586746', '#6e7e58')
TUBE_GLOW = ramp('wpn_tube_glow', '#98d8e6', '#bdecf4', '#dcf7fa', '#eefdfe', '#fbffff')
THERMAL_GLOW = ramp('wpn_thermal_glow', '#7a190a', '#b83210', '#e85d17', '#ff9429', '#ffc957', '#fff4c4')
TIGER_GOLD = ramp('wpn_tiger_gold', '#3e2709', '#6e4510', '#a66b18', '#d49222', '#f0ba3c', '#ffe07d')
FADE_CRIMSON = ramp('wpn_fade_crimson', '#5c122e', '#8e1b44', '#bf2c52', '#e04f5f', '#f47b74')
FADE_GOLD = ramp('wpn_fade_gold', '#8c5412', '#bd7a1c', '#e0a52c', '#f5cb52', '#ffe58c')
FADE_VIOLET = ramp('wpn_fade_violet', '#2f1958', '#4c2b8a', '#7044bd', '#966be0', '#bfa2f2')
LACQUER_RED = ramp('wpn_lacquer_red', '#3a0d11', '#5a161b', '#7f2226', '#a43033', '#c44a48')
MANA_GLOW = ramp('wpn_mana_glow', '#4b2fa6', '#714ce0', '#9a78ff', '#c5b0ff', '#ede6ff')
BLUE_STEEL = ramp('wpn_blue_steel', '#161b24', '#232b38', '#333f50', '#48566b', '#62738a', '#8295ab')
SABER_WHITE = ramp('wpn_saber_white', '#4a6475', '#8fb6cc', '#c2e2f2', '#e4f5fc', '#f5fcff', '#ffffff')
SABER_BLUE = ramp('wpn_saber_blue', '#0e2d6e', '#1757c9', '#2c8cff', '#66b8ff', '#a8dbff', '#ffffff')
SABER_GREEN = ramp('wpn_saber_green', '#0f5228', '#1c8f42', '#35d160', '#70ee92', '#b8f9c9', '#ffffff')
SABER_RED = ramp('wpn_saber_red', '#660a10', '#ab131d', '#eb262f', '#ff5c5c', '#ffa3a3', '#ffffff')
SABER_GOLD = ramp('wpn_saber_gold', '#6b4708', '#b57b0e', '#f0b11d', '#ffd44d', '#ffe899', '#ffffff')
SABER_PURPLE = ramp('wpn_saber_purple', '#36136b', '#5e23b8', '#9647f5', '#ba7dff', '#dcbfff', '#ffffff')
MOON_GLOW = ramp('wpn_moon_glow', '#143352', '#26699e', '#46a8e8', '#8ad6ff', '#d1f0ff')
RIVERS_BLOOD = ramp('wpn_rivers_blood', '#2b080d', '#541118', '#8a1b24', '#c22933', '#e84a4f')
MURASAMA_GLOW = ramp('wpn_murasama_glow', '#52060c', '#8f0d16', '#cf1925', '#f53b42', '#ff8078', '#ffd4c7')
CYBER_CYAN = ramp('wpn_cyber_cyan', '#09384a', '#0e6d8a', '#18b2d6', '#5ae6ff', '#aef5ff', '#f0fdff')
OVERDRIVE_LIME = ramp('wpn_overdrive_lime', '#1f4d08', '#3c8f11', '#69d91a', '#a2f542', '#d4ff8a', '#f7ffe0')
HAZARD_YELLOW = ramp('wpn_hazard_yellow', '#4a3908', '#87680d', '#c99c18', '#f0c62b', '#ffe066')
EVA_VIOLET = ramp('wpn_eva_violet', '#1d1030', '#2e1a4c', '#452770', '#5e3794', '#7a4db8')
IVORY_WRAP = ramp('wpn_ivory_wrap', '#6e6a60', '#969286', '#beb9ab', '#dedad0', '#f5f2ea')
INDIGO_WRAP = ramp('wpn_indigo_wrap', '#141a33', '#1f2a52', '#2e3e78', '#4256a0', '#5c72c4')
WHITE_CORE = (255, 255, 255, 255)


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


def _held(grip: float, middle: float, size: float, frame: float = 0.8, up: float = 0, lean: float = -20, aside: float = 0,
          first_yaw: float = -90, third_tilt: float = 10) -> dict:
    """Held by the middle of its grip, {@code grip} up the model, where vanilla's {@code item/handheld} has the grip of a sword,
    and as steep; {@code size} is how much of the model's own size it is, {@code up} how much higher one's own hand is held, for a
    short one to be seen whole; a long one leans back less ({@code lean}) and is further in ({@code aside}), or it would run out of
    the picture. Its left hand is vanilla's too: the edge ahead."""
    third = _view((0, -90, third_tilt), 0.85 * size, (8, grip, 8), (0, -1.4, 1.4))
    first = _view((0, first_yaw, lean), 0.68 * size, (8, grip, 8), (1.13 - aside, -1.0 + up, -0.4))
    left = lambda view: {**view, 'rotation': [0, -view['rotation'][1], -view['rotation'][2]]}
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


def _round(b: Block, lo: float, hi: float, wide: float, paint: Painter, top: bool = False, bottom: bool = False, lit: bool = False) -> None:
    """A round piece from {@code lo} to {@code hi} up the weapon: two boxes crossed, so that its corners are off."""
    r, q = wide / 2, wide * 0.33
    skip = tuple(f for f, shown in (('up', top), ('down', bottom)) if not shown)
    b.box((8 - r, lo, 8 - q), (8 + r, hi, 8 + q), paint, skip=skip, lit=lit)
    b.box((8 - q, lo + 0.05, 8 - r), (8 + q, hi - 0.05, 8 + r), paint, skip=skip, lit=lit)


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


def _model_lightsaber_tube(saber: P.Ramp, seed: str):
    """An overdriven T8 tube rigged like a Star Wars lightsaber: Graflex emitter hilt, T-track ribs, side control box, white-core plasma blade."""
    def build(b: Block) -> None:
        cap = _worn(CHROME, 3, f'{seed}_cap', 0.8)
        gun = _worn(P.CHARCOAL, 3, f'{seed}_gun', 0.7)

        def tape(tx: Tx) -> Colour:
            return TAPE[1 if int((tx.y + 40) * 1.5) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

        def ctrl(tx: Tx) -> Colour:
            if tx.face == 'east' and tx.j == 0:
                return RED[4]
            if tx.face == 'east' and tx.j == 1 and tx.i == 0:
                return SABER_GREEN[3]
            return BRASS[3] if tx.face == 'up' else P.CHARCOAL[3]

        def blade(tx: Tx) -> Colour:
            if tx.face == 'up' or tx.y > 27.6:
                return WHITE_CORE if tx.i == tx.w // 2 else saber[4]
            if tx.w >= 3:
                return WHITE_CORE if tx.i == tx.w // 2 else saber[3 if tx.y < 5.0 else 2 if tx.face == 'east' else 3]
            return saber[4 if tx.face in ('north', 'south', 'west') else 3]

        # Pommel brass pins and flared aluminum cap.
        b.box((7.3, -7.7, 7.7), (7.6, -7.1, 8.3), _flat(BRASS[4]), skip=('up',))
        b.box((8.4, -7.7, 7.7), (8.7, -7.1, 8.3), _flat(BRASS[4]), skip=('up',))
        _round(b, -7.1, -5.8, 2.5, cap, top=True, bottom=True)
        # Chrome hilt cylinder with 4 proud Graflex T-track rubber grip fins.
        _round(b, -5.8, -0.4, 2.2, cap, top=True)
        b.box((6.68, -5.5, 7.72), (6.9, -2.7, 8.28), _flat(P.CHARCOAL[1]), skip=('east',))
        b.box((9.1, -5.5, 7.72), (9.32, -2.7, 8.28), _flat(P.CHARCOAL[1]), skip=('west',))
        b.box((7.72, -5.5, 6.68), (8.28, -2.7, 6.9), _flat(P.CHARCOAL[1]), skip=('south',))
        b.box((7.72, -5.5, 9.1), (8.28, -2.7, 9.32), _flat(P.CHARCOAL[1]), skip=('north',))
        # Side activation control box above the rubber grip ribs.
        b.box((9.1, -2.4, 7.55), (9.65, -0.5, 8.45), ctrl, skip=('west',))
        # Electrical-tape wrap & brass choke neck.
        _round(b, -0.4, 0.8, 1.95, tape, bottom=True)
        _round(b, 0.8, 1.6, 1.8, _flat(BRASS[3]), top=True)
        # Flared gunmetal lightsaber emitter shroud + angled Graflex lip.
        _round(b, 1.6, 3.4, 2.65, gun, top=True, bottom=True)
        b.box((6.55, 3.4, 7.45), (6.97, 4.3, 8.55), cap, skip=('down',))
        # Glowing white-core plasma tube blade with tapered rounded tip (no top cap/pins).
        _round(b, 3.4, 27.2, 2.05, blade, lit=True)
        _round(b, 27.2, 28.5, 1.5, blade, top=True, lit=True)
        b.box((7.55, 28.5, 7.55), (8.45, 29.3, 8.45), _flat(WHITE_CORE), lit=True, skip=('down',))
    return build


model_fluorescent_tube = _model_lightsaber_tube(SABER_WHITE, 'saber_white')


def model_crowbar(b: Block) -> None:
    """Half-Life's iconic 'Holy Sword of Physics': matte charcoal-black lower hex shaft, crimson-red upper gooseneck, bare steel claws."""
    red = _worn(RED, 3, 'crow_red', 0.3)
    black = _worn(P.CHARCOAL, 2, 'crow_blk', 0.3)

    def steel(tx: Tx) -> Colour:
        n = h01('crow_chip', tx.face, round(tx.x), round(tx.y))
        if tx.y < 9.5:
            return black(tx) if n < 0.88 else P.IRON[4]
        return red(tx) if n < 0.86 else P.IRON[5]

    def claw(tx: Tx) -> Colour:
        return ALUMINUM[4 if tx.face == 'west' else 3] if tx.x < 6.4 or tx.y < -4.2 else P.IRON[4]

    # Angled chisel pry foot at the bottom.
    b.box((7.2, -5.4, 7.35), (8.8, -4.0, 8.65), claw, skip=('up',))
    b.box((6.2, -6.4, 7.45), (8.2, -5.4, 8.55), claw)
    b.box((5.1, -7.2, 7.55), (6.5, -6.3, 8.45), claw)
    # Two-tone hex shaft (matte black lower half, crimson red upper half).
    b.box((7.15, -4.0, 7.25), (8.85, 19.6, 8.75), steel)
    b.box((7.45, -3.5, 7.05), (8.55, 19.2, 8.95), steel, skip=('up', 'down'))
    # Gooseneck top hook curving forward (west) into a split claw.
    b.box((6.8, 19.6, 7.3), (8.9, 21.8, 8.7), steel, skip=('down',))
    b.box((5.2, 21.8, 7.35), (8.5, 23.4, 8.65), steel)
    b.box((3.2, 21.4, 7.4), (5.2, 23.2, 8.6), claw)
    b.box((2.0, 19.8, 7.42), (3.6, 21.4, 7.82), claw)
    b.box((2.0, 19.8, 8.18), (3.6, 21.4, 8.58), claw)


def model_machete(b: Block) -> None:
    """A riveted walnut-handle Latin machete with a forward-broadening dark forge-scale blade and bright edge."""
    wood = _worn(DARK_WOOD, 2, 'machete_wood', 0.45)

    def grip(tx: Tx) -> Colour:
        if tx.face in ('north', 'south') and abs(tx.x - 8.0) < 0.6 and round(tx.y) in (-2, 1, 4):
            return BRASS[4]
        return wood(tx)

    def blade(edge: float) -> Painter:
        def paint(tx: Tx) -> Colour:
            if tx.face == 'west' or tx.x < edge + 0.95 and tx.face in ('north', 'south'):
                return ALUMINUM[5 if tx.face == 'west' else 4]
            if tx.face == 'east':
                return P.IRON[2]
            n = h01('machete', round(tx.x), round(tx.y))
            return P.CHARCOAL[4 if n > 0.7 else 3] if tx.x > 8.1 else P.IRON[4 if n > 0.5 else 3]
        return paint

    # Rear beak pommel and ergonomic handle.
    b.box((7.3, -4.4, 7.2), (10.2, -2.6, 8.8), grip)
    b.box((6.9, -2.6, 7.15), (9.3, 6.2, 8.85), grip)
    b.box((6.0, 6.2, 7.05), (9.6, 7.2, 8.95), _flat(P.IRON[3]))
    # Long machete blade broadening towards the belly before sweeping into a drop point.
    for edge, back, lo, hi in (
        (6.0, 9.4, 7.2, 11.8),
        (5.6, 9.5, 11.8, 16.0),
        (5.2, 9.6, 16.0, 20.6),
        (5.4, 9.6, 20.6, 22.8),
        (6.1, 9.5, 22.8, 24.4),
        (7.1, 9.3, 24.4, 25.8),
        (8.1, 9.2, 25.8, 26.8),
    ):
        b.box((edge, lo, 7.68), (back, hi, 8.32), blade(edge))


def model_tactical_baton(b: Block) -> None:
    """An ASP telescoping steel baton: textured rubber handle, gunmetal middle shaft, chrome upper shaft, heavy strike ball."""
    def grip(tx: Tx) -> Colour:
        return P.CHARCOAL[1 if int((tx.y + 40) * 1.5) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

    _round(b, -4.2, -3.2, 2.7, _flat(P.IRON[3]), top=True, bottom=True)
    _round(b, -3.2, 6.4, 2.25, grip, top=True)
    _round(b, 6.4, 7.3, 2.5, _flat(P.IRON[4]), top=True, bottom=True)
    _round(b, 7.3, 15.0, 1.55, _worn(BLUE_STEEL, 3, 'baton_mid', 0.4), top=True)
    _round(b, 15.0, 22.0, 1.15, _worn(CHROME, 3, 'baton_top', 0.4), top=True)
    _round(b, 22.0, 23.6, 1.85, _worn(CHROME, 4, 'baton_tip', 0.8), top=True, bottom=True)


def model_entrenching_shovel(b: Block) -> None:
    """An MPL-50 Soviet entrenching shovel: turned birchwood shaft, olive riveted collar, pentagonal blackened-steel spade."""
    wood = _worn(BAT_WOOD, 3, 'mpl_wood', 0.3)
    olive = _worn(OLIVE_DRAB, 2, 'mpl_olive', 0.5)

    def spade(tx: Tx) -> Colour:
        if tx.face in ('west', 'up') or tx.x < 4.9 and tx.face in ('north', 'south') or tx.y > 23.0 and tx.face in ('north', 'south'):
            return ALUMINUM[4 if tx.face in ('west', 'up') else 3]
        n = h01('mpl', round(tx.x), round(tx.y))
        return P.RUST[2] if n > 0.93 else P.CHARCOAL[4 if n > 0.6 else 3]

    _round(b, -6.2, -4.2, 2.8, wood, top=True, bottom=True)
    _round(b, -4.2, 10.6, 1.9, wood)
    _round(b, 10.6, 14.0, 2.45, olive, top=True, bottom=True)
    # Rivet pins on socket.
    b.box((7.6, 11.4, 6.6), (8.4, 12.2, 9.4), _flat(P.IRON[4]), skip=('east', 'west'))
    b.box((7.6, 12.9, 6.6), (8.4, 13.6, 9.4), _flat(P.IRON[4]), skip=('east', 'west'))
    # Pentagonal spade head (flat shoulders at y=14, tapering point at y=24.6).
    b.box((3.7, 14.0, 7.62), (12.3, 21.0, 8.38), spade)
    b.box((4.4, 21.0, 7.64), (11.6, 22.3, 8.36), spade)
    b.box((5.4, 22.3, 7.66), (10.6, 23.5, 8.34), spade)
    b.box((6.7, 23.5, 7.68), (9.3, 24.6, 8.32), spade)
    # Central stiffening ridge on north/south faces.
    b.box((7.1, 14.0, 7.4), (8.9, 20.4, 8.6), olive, skip=('down',))


def model_m9_bayonet(b: Block) -> None:
    """An M9 military bayonet: ribbed olive-drab grip, barrel ring guard, parkerized blade with wire-cutter slot and saw spine."""
    def grip(tx: Tx) -> Colour:
        return OLIVE_DRAB[1 if int((tx.y + 40) * 1.4) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

    def blade(tx: Tx) -> Colour:
        if tx.face == 'west' or tx.x < 7.0 and tx.face in ('north', 'south'):
            return ALUMINUM[4]
        n = h01('m9', round(tx.x), round(tx.y))
        return P.CHARCOAL[5 if tx.face == 'up' else 4 if n > 0.78 else 3]

    # Steel pommel latch and ribbed olive handle.
    b.box((6.4, -3.8, 6.85), (9.6, -2.5, 9.15), _flat(P.IRON[3]))
    _round(b, -2.5, 7.0, 2.55, grip)
    # Crossguard + barrel mounting ring on the east side.
    b.box((5.2, 7.0, 6.85), (10.8, 8.0, 9.15), _flat(P.IRON[2]))
    b.box((10.8, 6.9, 7.2), (12.6, 8.1, 7.55), _flat(P.IRON[3]), skip=('west',))
    b.box((10.8, 6.9, 8.45), (12.6, 8.1, 8.8), _flat(P.IRON[3]), skip=('west',))
    b.box((12.2, 6.9, 7.55), (12.6, 8.1, 8.45), _flat(P.IRON[3]))
    # Blade with split wire-cutter slot (empty gap from y=16.8..18.4, x=7.4..8.4).
    b.box((6.0, 8.0, 7.62), (9.7, 16.8, 8.38), blade)
    b.box((6.0, 16.8, 7.62), (7.4, 18.4, 8.38), blade)
    b.box((8.4, 16.8, 7.62), (9.7, 18.4, 8.38), blade)
    b.box((6.0, 18.4, 7.62), (9.7, 19.6, 8.38), blade)
    # Clip-point tip.
    for back, lo, hi in ((9.0, 19.6, 20.9), (8.1, 20.9, 22.1), (7.2, 22.1, 23.2)):
        b.box((6.0, lo, 7.62), (back, hi, 8.38), blade)
    # Prominent spine sawteeth.
    for tooth in range(5):
        b.box((9.7, 9.4 + tooth * 1.4, 7.72), (10.35, 10.1 + tooth * 1.4, 8.28), _flat(P.CHARCOAL[4]), skip=('west',))


def model_kukri(b: Block) -> None:
    """A Nepalese kukri: flared rosewood grip with brass ring and bolster, Cho notch, and heavy forward-curved recurve blade."""
    wood = _worn(DARK_WOOD, 2, 'kukri_wood', 0.45)

    def blade(edge: float) -> Painter:
        def paint(tx: Tx) -> Colour:
            if tx.face == 'west' or tx.x < edge + 1.05 and tx.face in ('north', 'south'):
                return ALUMINUM[5 if tx.face == 'west' else 4]
            if tx.face == 'east':
                return P.IRON[2]
            n = h01('kukri', round(tx.x), round(tx.y))
            return P.IRON[5 if n > 0.7 else 4 if n > 0.25 else 3]
        return paint

    # Flared brass buttcap, rosewood handle with central brass ridge, brass bolster.
    b.box((6.8, -4.4, 6.85), (10.0, -3.2, 9.15), _flat(BRASS[3]))
    b.box((6.9, -3.2, 7.1), (9.3, 1.0, 8.9), wood)
    b.box((6.7, 1.0, 6.95), (9.5, 1.8, 9.05), _flat(BRASS[4]))
    b.box((6.9, 1.8, 7.1), (9.3, 6.0, 8.9), wood)
    b.box((6.4, 6.0, 6.95), (9.7, 7.4, 9.05), _flat(BRASS[3]))
    # Signature forward-sweeping heavy recurve belly.
    for edge, back, lo, hi in (
        (6.4, 9.4, 7.4, 9.2),
        (5.8, 9.5, 9.2, 11.6),
        (4.8, 9.4, 11.6, 14.0),
        (3.6, 9.0, 14.0, 16.4),
        (2.4, 8.3, 16.4, 18.8),
        (2.0, 7.6, 18.8, 21.0),
        (2.6, 6.9, 21.0, 22.8),
        (3.5, 6.3, 22.8, 24.1),
        (4.4, 5.8, 24.1, 25.1),
    ):
        b.box((edge, lo, 7.62), (back, hi, 8.38), blade(edge))


def model_tactical_tomahawk(b: Block) -> None:
    """A full-tang matte-black tactical tomahawk with olive paracord grip, bearded edge, and sharp rear breach spike."""
    def cord(tx: Tx) -> Colour:
        return OLIVE_DRAB[1 if int((tx.y + 40) * 1.4) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

    def metal(tx: Tx) -> Colour:
        n = h01('hawk', round(tx.x), round(tx.y))
        return P.CHARCOAL[4 if n > 0.72 else 3 if n > 0.2 else 2]

    def edge(tx: Tx) -> Colour:
        return ALUMINUM[5 if tx.face == 'west' else 4] if tx.x < 2.2 or tx.face == 'west' else ALUMINUM[3]

    # Full-tang shaft with paracord grip and hollow skeleton cutout in upper tang.
    b.box((6.9, -7.2, 7.45), (9.1, -5.8, 8.55), metal)
    b.box((6.8, -5.8, 7.15), (9.2, 5.2, 8.85), cord)
    # Upper tang twin rails leaving cutout slots for iconic tactical look.
    b.box((6.95, 5.2, 7.48), (7.6, 19.8, 8.52), metal)
    b.box((8.4, 5.2, 7.48), (9.05, 19.8, 8.52), metal)
    b.box((7.6, 10.6, 7.52), (8.4, 12.2, 8.48), metal)
    b.box((7.6, 16.0, 7.52), (8.4, 17.4, 8.48), metal)
    # Solid head core.
    b.box((6.4, 19.8, 7.0), (9.6, 25.0, 9.0), metal)
    # Bearded forward axe cheek + bright cutting bit.
    b.box((4.0, 19.2, 7.25), (6.4, 24.8, 8.75), metal, skip=('east',))
    b.box((2.2, 18.0, 7.45), (4.0, 25.2, 8.55), metal)
    b.box((1.0, 17.2, 7.62), (2.2, 25.6, 8.38), edge)
    # Rear armor-piercing spike.
    b.box((9.6, 21.4, 7.3), (11.8, 23.8, 8.7), metal, skip=('west',))
    b.box((11.8, 21.9, 7.48), (13.6, 23.3, 8.52), _worn(P.IRON, 4, 'hawk_spk'), skip=('west',))
    b.box((13.6, 22.25, 7.62), (15.0, 22.95, 8.38), _flat(ALUMINUM[4]), skip=('west',))


def model_red_rebel_icepick(b: Block) -> None:
    """The iconic Red Rebel climbing ice pick: crimson curved shaft, black grip, wrist loop, serrated curved pick and adze."""
    red = _worn(RED, 3, 'rebel_red', 0.35)

    def grip(tx: Tx) -> Colour:
        return P.CHARCOAL[1 if int((tx.y + 40) * 1.4) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

    def pick_steel(tx: Tx) -> Colour:
        return ALUMINUM[4 if tx.face in ('west', 'down') else 3] if tx.x < 3.4 else P.IRON[4 if tx.face == 'up' else 3]

    # Bottom spike and wrist-strap loop.
    b.box((7.5, -6.2, 7.65), (8.5, -4.4, 8.35), _flat(ALUMINUM[3]))
    b.box((6.7, -4.4, 7.1), (9.3, 4.8, 8.9), grip)
    b.box((9.3, -3.2, 7.65), (10.2, -2.5, 8.35), _flat(RED[2]), skip=('east',))
    b.box((10.2, -5.2, 7.65), (10.8, -2.5, 8.35), _flat(RED[3]))
    b.box((9.3, -5.2, 7.65), (10.2, -4.5, 8.35), _flat(RED[2]), skip=('east',))
    # Gently swept anodized crimson shaft.
    b.box((7.0, 4.8, 7.35), (8.9, 10.6, 8.65), red)
    b.box((6.6, 10.6, 7.38), (8.5, 16.4, 8.62), red)
    b.box((6.9, 16.4, 7.35), (8.8, 22.0, 8.65), red)
    # Climbing head block.
    b.box((6.2, 22.0, 7.05), (9.4, 24.4, 8.95), _worn(P.IRON, 3, 'rebel_head'))
    # Curved downward-angled serrated pick (west).
    b.box((3.8, 21.8, 7.45), (6.2, 23.6, 8.55), pick_steel, skip=('east',))
    b.box((1.9, 20.7, 7.55), (3.8, 22.6, 8.45), pick_steel)
    b.box((0.4, 19.6, 7.65), (2.0, 21.4, 8.35), pick_steel)
    # Small flat adze on east back.
    b.box((9.4, 22.5, 7.15), (12.2, 23.9, 8.85), _worn(P.IRON, 4, 'rebel_adze'), skip=('west',))
    b.box((12.2, 22.4, 7.25), (13.3, 23.3, 8.75), _flat(ALUMINUM[3]), skip=('west',))


def model_karambit(b: Block) -> None:
    """A Tiger-Tooth karambit: pommel finger ring, grooved black G10 grip, and sweeping golden tiger-stripe claw blade."""
    def grip(tx: Tx) -> Colour:
        return P.CHARCOAL[1 if tx.y in (0.0, 3.0) or int(tx.y + 40) % 2 == 0 else 3 if tx.face == 'west' else 2]

    def tiger(tx: Tx) -> Colour:
        if tx.face == 'west':
            return TIGER_GOLD[5]
        stripe = math.sin((tx.y - tx.x * 0.7) * 1.65)
        if stripe > 0.45:
            return TIGER_GOLD[1]
        if stripe > 0.15:
            return TIGER_GOLD[3]
        return TIGER_GOLD[5 if tx.x < 6.4 or tx.face == 'up' else 4]

    # Hollow finger retention ring at pommel.
    b.box((6.5, -5.0, 7.35), (9.7, -4.1, 8.65), _flat(P.CHARCOAL[3]))
    b.box((6.0, -4.1, 7.35), (6.9, -1.6, 8.65), _flat(P.CHARCOAL[3]))
    b.box((9.3, -4.1, 7.35), (10.2, -1.6, 8.65), _flat(P.CHARCOAL[3]))
    b.box((6.5, -1.6, 7.35), (9.7, -0.7, 8.65), _flat(P.CHARCOAL[3]))
    # Ergonomic curved handle.
    b.box((6.8, -0.7, 7.15), (9.4, 3.2, 8.85), grip)
    b.box((6.4, 3.2, 7.12), (9.1, 6.8, 8.88), grip)
    b.box((5.6, 6.8, 7.05), (9.3, 7.7, 8.95), _flat(P.IRON[3]))
    # Forward-curving hawkbill claw blade.
    for edge, back, lo, hi in (
        (5.8, 8.9, 7.7, 9.8),
        (5.0, 8.5, 9.8, 12.0),
        (3.8, 7.6, 12.0, 14.0),
        (2.4, 6.2, 14.0, 15.6),
        (1.1, 4.4, 15.6, 16.9),
        (0.2, 2.5, 16.9, 17.8),
    ):
        b.box((edge, lo, 7.62), (back, hi, 8.38), tiger)


def model_butterfly_knife(b: Block) -> None:
    """A Fade balisong: twin parallel skeletonized titanium handles with brass pivots and a crimson-gold-violet spear blade."""
    def handle(tx: Tx) -> Colour:
        return CHROME[2 if tx.face in ('east', 'down') else 4 if tx.face == 'west' else 3]

    def fade(tx: Tx) -> Colour:
        t = (tx.y - 7.4) / 13.0
        if t < 0.34:
            return FADE_GOLD[4 if tx.face in ('west', 'east') else 3]
        if t < 0.66:
            return FADE_CRIMSON[4 if tx.face in ('west', 'east') else 3]
        return FADE_VIOLET[4 if tx.face in ('west', 'east') else 3]

    # Bottom T-latch and twin separated handle bars.
    b.box((7.5, -4.4, 7.65), (8.5, -2.8, 8.35), _flat(P.IRON[4]))
    b.box((6.1, -2.8, 7.25), (7.6, 6.6, 8.75), handle)
    b.box((8.4, -2.8, 7.25), (9.9, 6.6, 8.75), handle)
    # Recessed dark skeleton pin holes implied by rivets.
    for ry in (-0.8, 1.4, 3.6):
        b.box((6.45, ry, 7.12), (7.25, ry + 0.85, 8.88), _flat(P.CHARCOAL[2]), skip=('east', 'west'))
        b.box((8.75, ry, 7.12), (9.55, ry + 0.85, 8.88), _flat(P.CHARCOAL[2]), skip=('east', 'west'))
    # Pivot collar and brass pivot pins.
    b.box((5.9, 6.6, 7.1), (10.1, 7.6, 8.9), _flat(P.IRON[3]))
    b.box((6.5, 6.8, 7.0), (7.2, 7.4, 9.0), _flat(BRASS[4]), skip=('east', 'west'))
    b.box((8.8, 6.8, 7.0), (9.5, 7.4, 9.0), _flat(BRASS[4]), skip=('east', 'west'))
    # Double-edged anodized Fade spear-point blade.
    for hw, lo, hi in ((1.65, 7.6, 15.8), (1.3, 15.8, 17.5), (0.95, 17.5, 18.9), (0.6, 18.9, 20.0), (0.3, 20.0, 20.8)):
        b.box((8.0 - hw, lo, 7.64), (8.0 + hw, hi, 8.36), fade)


def model_reaver_dagger(b: Block) -> None:
    """A magitech obsidian-iron dagger with swept crossguard wings and a glowing violet-amethyst mana fuller."""
    def obsidian(tx: Tx) -> Colour:
        if tx.face in ('west', 'east'):
            return CHROME[4]
        if tx.x < 6.8 or tx.x > 9.2:
            return P.IRON[5]
        n = h01('reaver', round(tx.x), round(tx.y))
        return P.CHARCOAL[3 if n > 0.6 else 2]

    def mana(tx: Tx) -> Colour:
        return MANA_GLOW[4 if 11.0 < tx.y < 16.5 else 3]

    # Sharp pommel crystal & grip.
    b.box((7.3, -4.6, 7.55), (8.7, -3.2, 8.45), _flat(MANA_GLOW[3]), lit=True)
    b.box((6.8, -3.2, 7.1), (9.2, -2.0, 8.9), _flat(P.CHARCOAL[3]))
    b.box((7.0, -2.0, 7.25), (9.0, 6.8, 8.75), _worn(P.CHARCOAL, 2, 'reaver_grip', 0.4))
    # Angular swept crossguard wings.
    b.box((6.0, 6.8, 7.05), (10.0, 8.2, 8.95), _flat(P.CHARCOAL[3]))
    b.box((3.8, 7.6, 7.35), (6.0, 9.0, 8.65), _flat(P.IRON[4]), skip=('east',))
    b.box((10.0, 7.6, 7.35), (12.2, 9.0, 8.65), _flat(P.IRON[4]), skip=('west',))
    # Stepped double-bevel dagger blade.
    for hw, lo, hi in ((2.0, 8.2, 16.2), (1.6, 16.2, 18.4), (1.15, 18.4, 20.2), (0.7, 20.2, 21.8), (0.32, 21.8, 22.9)):
        b.box((8.0 - hw, lo, 7.6), (8.0 + hw, hi, 8.4), obsidian)
    # Proud glowing amethyst mana fuller channel (distinct Z plane -> zero z-fighting).
    b.box((7.52, 9.0, 7.46), (8.48, 17.8, 8.54), mana, lit=True)


def _model_uchigatana(cord: P.Ramp, rayskin: Colour, tsuba: P.Ramp, habaki: Colour, spine_ramp: P.Ramp, edge_ramp: P.Ramp,
                      hamon_ramp: P.Ramp, lit_edge: bool = False, seed: str = 'uchi', jagged: bool = False):
    """A traditional two-handed Japanese uchigatana parameterized by hilt wrap, tsuba, spine, and hamon edge."""
    def build(b: Block) -> None:
        def tsuka(tx: Tx) -> Colour:
            if (round(tx.y + 40) + round(tx.x)) % 2 == 0 and tx.face in ('north', 'south'):
                return rayskin
            return cord[2 if tx.face in ('east', 'down') else 3]

        def blade(edge: float) -> Painter:
            def paint(tx: Tx) -> Colour:
                if tx.face == 'west' or tx.x < edge + 0.9 and tx.face in ('north', 'south'):
                    return edge_ramp[5 if len(edge_ramp) > 5 else 4] if tx.face == 'west' else edge_ramp[4 if len(edge_ramp) > 4 else 3]
                if tx.face == 'east':
                    return spine_ramp[2]
                wave = 0.45 * math.sin(tx.y * 1.45) if jagged else 0.25 * math.sin(tx.y * 0.95)
                hamon = edge + 1.05 + wave
                return hamon_ramp[3] if tx.x < hamon else spine_ramp[4 if tx.face == 'north' else 3]
            return paint

        # Kashira buttcap and long two-handed tsuka.
        b.box((7.0, -8.2, 7.15), (9.0, -7.2, 8.85), _flat(tsuba[2]))
        b.box((7.1, -7.2, 7.25), (8.9, 5.6, 8.75), tsuka)
        # Tsuba guard and habaki collar.
        b.box((5.4, 5.6, 6.2), (10.6, 6.4, 9.8), _worn(tsuba, 2, f'{seed}_tsuba'))
        b.box((6.7, 6.4, 7.42), (9.3, 7.9, 8.58), _flat(habaki))
        # Long gently curved blade (sweeps subtly back east as it rises to kissaki tip).
        for edge, back, lo, hi in (
            (6.8, 9.1, 7.9, 13.0),
            (7.0, 9.25, 13.0, 17.6),
            (7.3, 9.45, 17.6, 22.0),
            (7.65, 9.7, 22.0, 26.2),
            (8.05, 9.95, 26.2, 29.0),
            (8.65, 10.1, 29.0, 30.6),
            (9.35, 10.2, 30.6, 31.8),
        ):
            if lit_edge:
                mid = edge + 0.95
                b.box((mid, lo, 7.62), (back, hi, 8.38), lambda tx: spine_ramp[2 if tx.face == 'east' else 3])
                b.box((edge, lo, 7.68), (mid, hi, 8.32), lambda tx: edge_ramp[4 if tx.face == 'west' else 3], lit=True, skip=('east',))
            else:
                b.box((edge, lo, 7.66), (back, hi, 8.34), blade(edge))
    return build


def _model_thermal_katana(hilt: P.Ramp, guard: P.Ramp, accent: P.Ramp, spine_ramp: P.Ramp, glow: P.Ramp,
                          collar: Colour, hilt_stripe: Colour, trigger_guard: bool = False):
    """A high-frequency thermal katana parameterized by cyber hilt, guard accent, titanium spine, and blazing emissive edge."""
    def build(b: Block) -> None:
        def grip(tx: Tx) -> Colour:
            return hilt[1 if int((tx.y + 40) * 1.5) % 2 == 0 else 3 if tx.face in ('west', 'up') else 2]

        def spine(tx: Tx) -> Colour:
            return spine_ramp[2 if tx.face == 'east' else 3] if tx.x > 8.6 else spine_ramp[1]

        def edge_glow(tx: Tx) -> Colour:
            if tx.face == 'west' or tx.y > 29.2:
                return glow[5]
            return glow[4 if int(tx.y * 0.8) % 3 else 5] if tx.face in ('north', 'south') else glow[3]

        # Pommel capacitor, grip, glowing power strip on west side of hilt.
        b.box((6.7, -8.4, 7.05), (9.3, -6.8, 8.95), _flat(guard[3]))
        b.box((7.0, -6.8, 7.22), (9.0, 5.2, 8.78), grip)
        b.box((6.82, -5.0, 7.75), (7.02, 4.0, 8.25), _flat(hilt_stripe), lit=True)
        # Vented industrial heat-sink guard and collar.
        b.box((5.4, 5.2, 6.45), (10.6, 6.5, 9.55), _flat(guard[2]))
        if trigger_guard:
            b.box((5.1, 3.0, 7.65), (5.65, 5.2, 8.35), _flat(accent[4]))
            b.box((5.65, 3.0, 7.65), (7.0, 3.55, 8.35), _flat(accent[3]), skip=('east',))
        b.box((6.5, 6.5, 7.28), (9.5, 8.1, 8.72), _flat(collar))
        b.box((6.35, 6.9, 7.72), (6.52, 7.6, 8.28), _flat(hilt_stripe), lit=True)
        # Curved titanium spine paired edge-to-edge with slightly thinner blazing molten cutting edge (zero z-fighting).
        for edge, mid, back, lo, hi in (
            (6.6, 7.55, 9.25, 8.1, 13.0),
            (6.8, 7.75, 9.4, 13.0, 17.6),
            (7.1, 8.05, 9.6, 17.6, 22.0),
            (7.45, 8.4, 9.85, 22.0, 26.2),
            (7.85, 8.8, 10.1, 26.2, 29.0),
            (8.45, 9.25, 10.25, 29.0, 30.6),
            (9.15, 9.75, 10.35, 30.6, 31.8),
        ):
            b.box((mid, lo, 7.56), (back, hi, 8.44), spine)
            b.box((edge, lo, 7.66), (mid, hi, 8.34), edge_glow, lit=True, skip=('east',))
    return build


model_uchigatana = _model_uchigatana(LACQUER_RED, WHITE_WOOD[4], P.CHARCOAL, BRASS[3], BLUE_STEEL, CHROME, CHROME, seed='uchi')
model_thermal_katana = _model_thermal_katana(P.CHARCOAL, P.CHARCOAL, BRASS, BLUE_STEEL, THERMAL_GLOW, P.IRON[3], THERMAL_GLOW[4])


_TUBE_VIEW = _held(0.2, 11.4, 0.58, 0.78, 0.8, -14, 0.4, first_yaw=-74, third_tilt=40)
_UCHI_VIEW = _held(-0.8, 11.8, 0.56, 0.72, 1.1, -18, 0.1, first_yaw=-66, third_tilt=42)
_THERM_VIEW = _held(-0.8, 11.8, 0.56, 0.72, 1.1, -18, 0.1, first_yaw=-66, third_tilt=42)

MODELS = {
    'kitchen_knife': (model_kitchen_knife, _held(1.7, 10.2, 0.46, 1.35, 2.4)),
    'baseball_bat': (model_baseball_bat, _held(0.8, 8.8, 0.68, 0.95, 0.8, 0, 1.2)),
    'fire_axe': (model_fire_axe, _held(1.5, 10.3, 0.62, 0.8, 0, 6, 1.6)),
    'combat_knife': (model_combat_knife, _held(2.3, 9.5, 0.46, 1.35, 2.4)),
    'fluorescent_tube': (model_fluorescent_tube, _TUBE_VIEW),
    'crowbar': (model_crowbar, _held(2.2, 8.5, 0.60, 0.90, 0.8, -16, 0.4, first_yaw=-72, third_tilt=38)),
    'machete': (model_machete, _held(1.8, 11.2, 0.56, 0.88, 1.0, -16, 0.3, first_yaw=-72, third_tilt=40)),
    'tactical_baton': (model_tactical_baton, _held(1.6, 9.7, 0.60, 0.92, 0.9, -16, 0.4, first_yaw=-74, third_tilt=38)),
    'entrenching_shovel': (model_entrenching_shovel, _held(1.8, 9.2, 0.58, 0.88, 0.8, -14, 0.4, first_yaw=-72, third_tilt=40)),
    'm9_bayonet': (model_m9_bayonet, _held(2.2, 9.7, 0.48, 1.28, 2.2, -20, 0, first_yaw=-78, third_tilt=36)),
    'kukri': (model_kukri, _held(1.6, 10.4, 0.52, 1.10, 1.6, -16, 0.2, first_yaw=-74, third_tilt=38)),
    'tactical_tomahawk': (model_tactical_tomahawk, _held(0.2, 9.2, 0.60, 0.84, 0.8, -14, 0.4, first_yaw=-72, third_tilt=40)),
    'red_rebel_icepick': (model_red_rebel_icepick, _held(0.4, 9.2, 0.58, 0.86, 0.8, -14, 0.4, first_yaw=-72, third_tilt=40)),
    'karambit': (model_karambit, _held(2.8, 6.8, 0.46, 1.40, 2.5, -18, 0.2, first_yaw=-78, third_tilt=34)),
    'butterfly_knife': (model_butterfly_knife, _held(2.0, 8.6, 0.45, 1.38, 2.4, -18, 0.2, first_yaw=-78, third_tilt=34)),
    'reaver_dagger': (model_reaver_dagger, _held(2.2, 9.2, 0.48, 1.26, 2.2, -18, 0.2, first_yaw=-76, third_tilt=36)),
    'uchigatana': (model_uchigatana, _UCHI_VIEW),
    'thermal_katana': (model_thermal_katana, _THERM_VIEW),
}

# Pattern variants per weapon: exact order written into assets/apoc_gear/patterns/<weapon>.json.
WEAPON_PATTERNS: dict[str, list[str]] = {
    'fluorescent_tube': ['blue', 'green', 'red', 'gold', 'purple'],
    'uchigatana': ['moonveil', 'rivers', 'yamato'],
    'thermal_katana': ['murasama', 'cyber_cyan', 'overdrive'],
}

PATTERN_MODELS = {
    'fluorescent_tube_blue': (_model_lightsaber_tube(SABER_BLUE, 'saber_blue'), _TUBE_VIEW),
    'fluorescent_tube_green': (_model_lightsaber_tube(SABER_GREEN, 'saber_green'), _TUBE_VIEW),
    'fluorescent_tube_red': (_model_lightsaber_tube(SABER_RED, 'saber_red'), _TUBE_VIEW),
    'fluorescent_tube_gold': (_model_lightsaber_tube(SABER_GOLD, 'saber_gold'), _TUBE_VIEW),
    'fluorescent_tube_purple': (_model_lightsaber_tube(SABER_PURPLE, 'saber_purple'), _TUBE_VIEW),
    'uchigatana_moonveil': (_model_uchigatana(INDIGO_WRAP, CHROME[4], BRASS, CHROME[4], BLUE_STEEL, MOON_GLOW, MOON_GLOW, lit_edge=True, seed='moonveil'), _UCHI_VIEW),
    'uchigatana_rivers': (_model_uchigatana(P.CHARCOAL, LACQUER_RED[2], P.IRON, P.CHARCOAL[3], P.CHARCOAL, RIVERS_BLOOD, RIVERS_BLOOD, seed='rivers', jagged=True), _UCHI_VIEW),
    'uchigatana_yamato': (_model_uchigatana(IVORY_WRAP, BRASS[4], BRASS, BRASS[4], CHROME, CHROME, CHROME, seed='yamato'), _UCHI_VIEW),
    'thermal_katana_murasama': (_model_thermal_katana(LACQUER_RED, P.CHARCOAL, BRASS, P.CHARCOAL, MURASAMA_GLOW, P.CHARCOAL[3], MURASAMA_GLOW[4], trigger_guard=True), _THERM_VIEW),
    'thermal_katana_cyber_cyan': (_model_thermal_katana(HAZARD_YELLOW, P.CHARCOAL, HAZARD_YELLOW, P.CHARCOAL, CYBER_CYAN, HAZARD_YELLOW[3], CYBER_CYAN[4]), _THERM_VIEW),
    'thermal_katana_overdrive': (_model_thermal_katana(EVA_VIOLET, EVA_VIOLET, OVERDRIVE_LIME, EVA_VIOLET, OVERDRIVE_LIME, OVERDRIVE_LIME[3], OVERDRIVE_LIME[4]), _THERM_VIEW),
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


def _icon_lightsaber_tube(saber: P.Ramp) -> Canvas:
    def at(t, s):
        if t < 1.0 or t > 14.3:
            return None
        if 1.0 <= t < 4.2 and 0 <= s <= 1:
            if 2.4 <= t < 3.2 and s == 1:
                return RED[4]
            return P.CHARCOAL[1] if int(t * 2) % 2 == 0 else CHROME[4 if s == 0 else 3]
        if 4.2 <= t < 5.0 and -1 <= s <= 2:
            return P.CHARCOAL[2] if s in (-1, 2) else BRASS[4]
        if 5.0 <= t <= 14.3 and -1 <= s <= 1:
            if t > 13.7 and s != 0:
                return None
            return WHITE_CORE if s == 0 else saber[3 if t > 13.2 else 2]
        return None
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            c.put(x, y, at((x + 15 - y) / 2, x - (15 - y)))
    outline(c, lambda x, y: saber[0] if (x + 15 - y) / 2 >= 4.8 else mix(c.get(x, y), INK, 0.72))
    return c


def fluorescent_tube() -> Canvas:
    return _icon_lightsaber_tube(SABER_WHITE)


def crowbar() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 2.0 and -3 <= s <= 0:
            return ALUMINUM[4 if s < -1 else 3]
        if 2.0 <= t < 11.5 and 0 <= s <= 1:
            if t < 7.2:
                return P.CHARCOAL[3 if s == 0 else 1]
            return RED[3 if s == 0 else 1]
        if 11.5 <= t < 13.5 and -3 <= s <= 1:
            return RED[2] if s >= -1 else ALUMINUM[4]
        if 10.0 <= t < 11.5 and -4 <= s <= -2:
            return ALUMINUM[4 if s == -4 else 3]
        return None
    return _slanted(at)


def machete() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 4.5 and 0 <= s <= 2:
            if s == 1 and int(t) in (2, 3):
                return BRASS[4]
            return DARK_WOOD[3 if s == 0 else 2]
        if 4.5 <= t < 5.2 and -1 <= s <= 2:
            return P.IRON[3]
        if 5.2 <= t < 13.8:
            edge = -1 if t < 7.5 else -2 if t < 11.5 else -1 if t < 12.8 else 0
            back = 2 if t < 12.5 else 1
            if edge <= s <= back:
                return ALUMINUM[4] if s == edge else P.IRON[3 if s < 1 else 2]
        return None
    return _slanted(at)


def tactical_baton() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 1.8 and -1 <= s <= 2:
            return P.IRON[3]
        if 1.8 <= t < 6.0 and 0 <= s <= 1:
            return P.CHARCOAL[1 if int(t * 2) % 2 == 0 else 3 - s]
        if 6.0 <= t < 6.8 and -1 <= s <= 2:
            return P.IRON[4]
        if 6.8 <= t < 10.5 and 0 <= s <= 1:
            return BLUE_STEEL[4 if s == 0 else 2]
        if 10.5 <= t < 13.0 and s == 0:
            return CHROME[4]
        if 13.0 <= t < 14.0 and -1 <= s <= 1:
            return CHROME[5 if s <= 0 else 3]
        return None
    return _slanted(at)


def entrenching_shovel() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 2.2 and -1 <= s <= 2:
            return BAT_WOOD[3 if s <= 0 else 2]
        if 2.2 <= t < 7.8 and 0 <= s <= 1:
            return BAT_WOOD[4 if s == 0 else 2]
        if 7.8 <= t < 9.2 and -1 <= s <= 2:
            return OLIVE_DRAB[3 if s < 1 else 2]
        if 9.2 <= t < 14.0:
            half = 4 if t < 11.6 else 3 if t < 12.6 else 2 if t < 13.4 else 1
            if -half <= s <= half:
                if s == -half or t >= 12.8:
                    return ALUMINUM[4 if s < 0 else 3]
                return P.CHARCOAL[4 if s < 0 else 3]
        return None
    return _slanted(at)


def m9_bayonet() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 1.8 and -1 <= s <= 2:
            return P.IRON[3]
        if 1.8 <= t < 5.5 and 0 <= s <= 1:
            return OLIVE_DRAB[1 if int(t * 2) % 2 == 0 else 3 - s]
        if 5.5 <= t < 6.4 and -2 <= s <= 4:
            return P.IRON[4 if s < 2 else 3]
        if 6.4 <= t < 13.8:
            back = 2 if t < 11.6 else 1 if t < 12.8 else 0
            if -1 <= s <= back:
                if 9.2 <= t < 10.6 and s == 0:
                    return None
                return ALUMINUM[4] if s == -1 else P.CHARCOAL[5 if s == 0 else 3]
            if s == 3 and 7.0 <= t < 10.8 and int(t) % 2 == 0:
                return P.CHARCOAL[4]
        return None
    return _slanted(at)


def kukri() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 5.0 and 0 <= s <= 1:
            return BRASS[4] if 2.8 <= t < 3.4 else DARK_WOOD[3 if s == 0 else 2]
        if 5.0 <= t < 5.8 and -1 <= s <= 2:
            return BRASS[3]
        if 5.8 <= t < 13.6:
            edge = 0 if t < 7.2 else -2 if t < 9.5 else -4 if t < 12.2 else -3
            back = 1 if t < 8.5 else 0 if t < 11.0 else -1
            if edge <= s <= back:
                return ALUMINUM[4] if s == edge else P.IRON[4 if s == edge + 1 else 3]
        return None
    return _slanted(at)


def tactical_tomahawk() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 5.5 and 0 <= s <= 1:
            return OLIVE_DRAB[1 if int(t * 2) % 2 == 0 else 3 - s]
        if 5.5 <= t < 13.0 and 0 <= s <= 1:
            return P.CHARCOAL[3 if s == 0 else 2]
        if 9.5 <= t < 12.8:
            if -5 <= s <= -4:
                return ALUMINUM[4 if s == -5 else 3]
            if -3 <= s <= 1:
                return P.CHARCOAL[3 if s < 0 else 2]
            if 2 <= s <= 5 and 10.2 <= t < 11.8:
                return P.IRON[4 if s < 4 else 5]
        return None
    return _slanted(at)


def red_rebel_icepick() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 4.5 and 0 <= s <= 1:
            return P.CHARCOAL[2 if int(t * 2) % 2 == 0 else 4 - s]
        if 1.0 <= t < 2.2 and s == 2:
            return RED[3]
        if 4.5 <= t < 12.5 and (0 <= s <= 1 if t < 7 or t > 10 else -1 <= s <= 0):
            return RED[3 if s <= 0 else 1]
        if 11.5 <= t < 13.2 and -5 <= s <= 4:
            if s < -1 and t <= 12.4:
                return ALUMINUM[4]
            if -1 <= s <= 1:
                return P.IRON[4]
            if s >= 2 and 12.0 <= t < 12.8:
                return ALUMINUM[3]
        return None
    return _slanted(at)


def karambit() -> Canvas:
    def at(t, s):
        if 1.2 <= t < 3.6 and -1 <= s <= 2:
            if 2.0 <= t < 2.8 and 0 <= s <= 1:
                return None
            return P.CHARCOAL[3]
        if 3.6 <= t < 7.2 and 0 <= s <= 2:
            return P.CHARCOAL[1 if int(t * 2) % 2 == 0 else 3 - (s == 2)]
        if 7.2 <= t < 13.2:
            edge = -1 if t < 9.0 else -3 if t < 11.0 else -5
            back = 1 if t < 9.0 else -1 if t < 11.0 else -3
            if edge <= s <= back:
                return TIGER_GOLD[1 if int(t * 2 + s) % 3 == 0 else 5 if s == edge else 4]
        return None
    return _slanted(at)


def butterfly_knife() -> Canvas:
    def at(t, s):
        if 1.2 <= t < 6.0 and s in (-1, 1):
            return CHROME[4 if s == -1 else 3]
        if 5.8 <= t < 6.8 and -2 <= s <= 2:
            return BRASS[4] if s in (-1, 1) else P.IRON[3]
        if 6.8 <= t < 13.6:
            hw = 1 if t < 11.8 else 0
            if -hw <= s <= hw:
                if t < 9.0:
                    return FADE_GOLD[4 if s <= 0 else 3]
                if t < 11.4:
                    return FADE_CRIMSON[4 if s <= 0 else 3]
                return FADE_VIOLET[4 if s <= 0 else 3]
        return None
    return _slanted(at)


def reaver_dagger() -> Canvas:
    def at(t, s):
        if 1.0 <= t < 2.0 and s == 0:
            return MANA_GLOW[3]
        if 2.0 <= t < 5.6 and 0 <= s <= 1:
            return P.CHARCOAL[3 - s]
        if 5.6 <= t < 6.8 and -3 <= s <= 3:
            return P.IRON[4 if abs(s) > 1 else 2]
        if 6.8 <= t < 13.8:
            hw = 2 if t < 10.5 else 1 if t < 12.6 else 0
            if -hw <= s <= hw:
                if s == 0 and t < 11.2:
                    return MANA_GLOW[4 if t < 9.5 else 3]
                return CHROME[4] if abs(s) == hw else P.CHARCOAL[3]
        return None
    return _slanted(at)


def _icon_uchigatana(cord: P.Ramp, rayskin: Colour, tsuba: Colour, habaki: Colour, spine: Colour, edge: Colour) -> Canvas:
    def at(t, s):
        if 0.6 <= t < 4.5 and 0 <= s <= 1:
            return rayskin if int(t * 2) % 2 == 0 else cord[3]
        if 4.5 <= t < 5.2 and -2 <= s <= 3:
            return tsuba
        if 5.2 <= t < 5.9 and -1 <= s <= 1:
            return habaki
        if 5.9 <= t < 14.6:
            shift = 0 if t < 9.5 else 1 if t < 12.5 else 2
            if shift - 1 <= s <= shift:
                return edge if s == shift - 1 else spine
        return None
    return _slanted(at)


def _icon_thermal_katana(hilt: Colour, stripe: Colour, guard: Colour, spine: Colour, edge: Colour) -> Canvas:
    def at(t, s):
        if 0.6 <= t < 4.5 and 0 <= s <= 1:
            return stripe if s == 0 and 1.4 <= t < 3.6 else hilt
        if 4.5 <= t < 5.4 and -2 <= s <= 3:
            return guard if abs(s) > 1 else P.IRON[3]
        if 5.4 <= t < 14.6:
            shift = 0 if t < 9.5 else 1 if t < 12.5 else 2
            if shift - 1 <= s <= shift:
                return edge if s == shift - 1 else spine
        return None
    return _slanted(at)


def uchigatana() -> Canvas:
    return _icon_uchigatana(LACQUER_RED, WHITE_WOOD[4], P.CHARCOAL[2], BRASS[4], BLUE_STEEL[4], CHROME[5])


def thermal_katana() -> Canvas:
    return _icon_thermal_katana(P.CHARCOAL[3], THERMAL_GLOW[4], P.CHARCOAL[2], BLUE_STEEL[3], THERMAL_GLOW[5])


ICONS = [
    kitchen_knife, baseball_bat, fire_axe, combat_knife,
    fluorescent_tube, crowbar, machete, tactical_baton, entrenching_shovel,
    m9_bayonet, kukri, tactical_tomahawk, red_rebel_icepick,
    karambit, butterfly_knife, reaver_dagger, uchigatana, thermal_katana,
]

PATTERN_ICONS = {
    'fluorescent_tube_blue': lambda: _icon_lightsaber_tube(SABER_BLUE),
    'fluorescent_tube_green': lambda: _icon_lightsaber_tube(SABER_GREEN),
    'fluorescent_tube_red': lambda: _icon_lightsaber_tube(SABER_RED),
    'fluorescent_tube_gold': lambda: _icon_lightsaber_tube(SABER_GOLD),
    'fluorescent_tube_purple': lambda: _icon_lightsaber_tube(SABER_PURPLE),
    'uchigatana_moonveil': lambda: _icon_uchigatana(INDIGO_WRAP, CHROME[4], BRASS[3], CHROME[4], BLUE_STEEL[3], MOON_GLOW[4]),
    'uchigatana_rivers': lambda: _icon_uchigatana(P.CHARCOAL, LACQUER_RED[2], P.IRON[3], P.CHARCOAL[3], P.CHARCOAL[3], RIVERS_BLOOD[4]),
    'uchigatana_yamato': lambda: _icon_uchigatana(IVORY_WRAP, BRASS[4], BRASS[3], BRASS[4], CHROME[3], CHROME[5]),
    'thermal_katana_murasama': lambda: _icon_thermal_katana(LACQUER_RED[2], MURASAMA_GLOW[4], P.CHARCOAL[2], P.CHARCOAL[3], MURASAMA_GLOW[5]),
    'thermal_katana_cyber_cyan': lambda: _icon_thermal_katana(HAZARD_YELLOW[3], CYBER_CYAN[4], P.CHARCOAL[2], P.CHARCOAL[3], CYBER_CYAN[5]),
    'thermal_katana_overdrive': lambda: _icon_thermal_katana(EVA_VIOLET[2], OVERDRIVE_LIME[4], EVA_VIOLET[1], EVA_VIOLET[2], OVERDRIVE_LIME[5]),
}


def export(root: Path) -> list[Path]:
    from .export import assets, model_json

    a = assets(root, 'gear', 'apoc_gear')
    out: list[Path] = []

    def write(rel: str, obj: dict) -> None:
        p = a / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(model_json(obj), encoding='utf-8')
        out.append(p)

    def write_model(name: str, build, display: dict, overrides: list[dict] | None = None) -> None:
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
        item_model = {
            'parent': 'neoforge:item/default',
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'apoc_gear:item/{name}'},
            'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_gear:item/{name}'}},
            'perspectives': {k: {'parent': f'apoc_gear:item/weapon/{name}'} for k in HANDS_AND_WORLD},
        }
        if overrides:
            item_model['overrides'] = overrides
        write(f'models/item/{name}.json', item_model)

    for draw in ICONS:
        out.append(draw().save(a / 'textures/item' / f'{draw.__name__}.png'))
    for name, draw in PATTERN_ICONS.items():
        out.append(draw().save(a / 'textures/item' / f'{name}.png'))
    for name, (build, display) in MODELS.items():
        pats = WEAPON_PATTERNS.get(name)
        overrides = None
        if pats:
            write(f'patterns/{name}.json', {'patterns': pats})
            overrides = [
                {'predicate': {'apoc_gear:pattern': i + 1}, 'model': f'apoc_gear:item/{name}_{pat}'}
                for i, pat in enumerate(pats)
            ]
        write_model(name, build, display, overrides)
    for name, (build, display) in PATTERN_MODELS.items():
        write_model(name, build, display)
    return out
