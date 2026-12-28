"""Inventory sprites, pattern selection and display transforms for both batches of handheld weapons.

The long axis runs up the Y axis, edge west. The grip centre stays in the fist at every size.
"""
from __future__ import annotations

import math
from pathlib import Path

from . import palette as P
from . import weapon_models as models
from .few import save
from .icons import INK, RED, art, keys
from .ordnance import ALUMINUM, HANDS_AND_WORLD
from .ordnance_models import build as bake_item
from .palette import ramp
from .px import Canvas, Colour, mix, outline
from .stuff import write as write_maps

WHITE_WOOD = ramp('wpn_white_wood', '#5d4c37', '#7d694d', '#9f8a69', '#bfab87', '#d6c6a4', '#e8dcc0')
BAT_WOOD = ramp('wpn_bat_wood', '#4a3420', '#6b4d2f', '#8b6741', '#a98255', '#c39c6c', '#d8b78a')
DARK_WOOD = ramp('wpn_dark_wood', '#261912', '#3a261a', '#523624', '#6c4931', '#875f41')
TAPE = ramp('wpn_tape', '#1b1a19', '#2a2826', '#3b3835', '#504c47', '#6a655e')
STAMP = ramp('wpn_stamp', '#5a4a52', '#6d5b66')
BRASS = ramp('wpn_brass', '#4e3916', '#745620', '#9c762c', '#c3983d', '#e0b958', '#f0d68a')
CHROME = ramp('wpn_chrome', '#5c646c', '#7b848d', '#9ca5ae', '#bcc5ce', '#d9e1e8', '#f0f5f8')
OLIVE_DRAB = ramp('wpn_olive_drab', '#22281c', '#313a28', '#445036', '#586746', '#6e7e58')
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


_TUBE_VIEW = _held(0.2, 11.4, 0.58, 0.78, 2.68, 9, 1.79, first_yaw=-64, third_tilt=-32)
_UCHI_VIEW = _held(-0.8, 11.8, 0.56, 0.72, 2.46, 8, 1.76, first_yaw=-58, third_tilt=-30)
_THERM_VIEW = _held(-0.8, 11.8, 0.56, 0.72, 2.46, 8, 1.76, first_yaw=-58, third_tilt=-30)

MODELS = {
    'kitchen_knife': (models.kitchen_knife, _held(1.7, 10.2, 0.46, 1.35, 2.4, -7, 1.2)),
    'baseball_bat': (models.baseball_bat, _held(0.8, 8.8, 0.68, 0.95, 0.8, 0, 1.2)),
    'fire_axe': (models.fire_axe, _held(1.5, 10.3, 0.62, 0.8, 0, 6, 1.6)),
    'combat_knife': (models.combat_knife, _held(2.3, 9.5, 0.46, 1.35, 2.4, -8, 1.3)),
    'fluorescent_tube': (models.fluorescent_tube, _TUBE_VIEW),
    'crowbar': (models.crowbar, _held(2.2, 8.5, 0.60, 0.90, 1.72, 1, 1.35, first_yaw=-72, third_tilt=-15)),
    'machete': (models.machete, _held(1.8, 11.2, 0.56, 0.88, 1.85, 2, 1.39, first_yaw=-72, third_tilt=-15)),
    'tactical_baton': (models.tactical_baton, _held(1.6, 9.7, 0.60, 0.92, 1.89, 1, 1.35, first_yaw=-68, third_tilt=-15)),
    'entrenching_shovel': (models.entrenching_shovel, _held(1.8, 9.2, 0.58, 0.88, 1.84, 2, 1.32, first_yaw=-68, third_tilt=-15)),
    'm9_bayonet': (models.m9_bayonet, _held(2.2, 9.7, 0.48, 1.28, 2.35, -4, 1.36, first_yaw=-78, third_tilt=-15)),
    'kukri': (models.kukri, _held(1.6, 10.4, 0.52, 1.10, 1.94, 2, 1.19, first_yaw=-74, third_tilt=-15)),
    'tactical_tomahawk': (models.tactical_tomahawk, _held(0.2, 9.2, 0.60, 0.84, 1.84, 2, 1.32, first_yaw=-68, third_tilt=-15)),
    'red_rebel_icepick': (models.red_rebel_icepick, _held(0.4, 9.2, 0.58, 0.86, 1.84, 2, 1.32, first_yaw=-68, third_tilt=-15)),
    'karambit': (models.karambit, _held(2.8, 6.8, 0.52, 1.4, 2.82, -12, .96, first_yaw=-78, third_tilt=-15)),
    'butterfly_knife': (models.butterfly_knife, _held(2.0, 8.6, 0.45, 1.38, 2.67, -3, 1.29, first_yaw=-78, third_tilt=-15)),
    'reaver_dagger': (models.reaver_dagger, _held(2.2, 9.2, 0.48, 1.26, 2.61, -3, 1.33, first_yaw=-76, third_tilt=-15)),
    'uchigatana': (models.uchigatana, _UCHI_VIEW),
    'thermal_katana': (models.thermal_katana, _THERM_VIEW),
}

# Pattern variants per weapon: exact order written into assets/apoc_gear/patterns/<weapon>.json.
WEAPON_PATTERNS: dict[str, list[str]] = {
    'fluorescent_tube': ['blue', 'green', 'red', 'gold', 'purple'],
    'uchigatana': ['moonveil', 'rivers', 'yamato'],
    'thermal_katana': ['murasama', 'cyber_cyan', 'overdrive'],
}

PATTERN_MODELS = {
    f'{item}_{pattern}': MODELS[item]
    for item, patterns in WEAPON_PATTERNS.items() for pattern in patterns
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
        if 1 <= t <= 4 and -1 <= s <= 1:
            if t == 3.5 and s > 0:
                return saber[3]
            if t == 1 or t == 3:
                return CHROME[3]
            return P.CHARCOAL[4 if s <= 0 else 2]
        if 4 <= t < 5.5 and -2 <= s <= 2:
            return CHROME[4 if s < 0 else 2] if t != 5 else BRASS[3]
        if 5.5 <= t <= 14 and abs(s) <= (2 if t <= 13 else 1):
            return WHITE_CORE if s == 0 else saber[3 if s == -1 else 2 if s == 1 else 1]
        return None
    return _slanted(at)


def fluorescent_tube() -> Canvas:
    return _icon_lightsaber_tube(SABER_WHITE)


def crowbar() -> Canvas:
    return art("""
................
..........434...
.........4b234..
........42..32..
........3...32..
.......G...32...
..........42....
.........42.....
........42......
.......4b.......
......ca........
.....ca.........
....ca..........
...ca...........
..GDB...........
..F.............
""", keys(P.CHARCOAL, P.IRON, RED, b=RED[1], c=P.IRON[4], G=CHROME[4]))


def _grip(t, s, material, trim=BRASS, top=5.5):
    if t < 1 or t >= top or s < -1 or s > 1:
        return None
    if t <= 1.5 or t >= top - .5:
        return trim[4 if s <= 0 else 2]
    if t == 3:
        return trim[3]
    return material[4 if s == -1 else 3 if s == 0 else 1]


def _steel_pixel(t, s, left, right, flat=P.IRON):
    if left <= s <= right:
        if s == left:
            return ALUMINUM[5 if t >= 10 else 4]
        if s == left + 1:
            return ALUMINUM[4 if t < 9 else 3]
        return flat[2 if s == right else 5 if t in (8, 11.5) else 4]
    return None


def machete() -> Canvas:
    def at(t, s):
        if t < 5:
            return _grip(t, s, DARK_WOOD, top=5)
        if t <= 5.5 and -2 <= s <= 2:
            return P.IRON[5 if s <= 0 else 3]
        if 6 <= t <= 13.5:
            return _steel_pixel(t, s, -1 if t < 7.5 else -3 if t < 12 else -2 if t < 13 else 0, 2)
        return None
    return _slanted(at)


def tactical_baton() -> Canvas:
    def at(t, s):
        if 1.5 <= t <= 6 and -1 <= s <= 1:
            return P.CHARCOAL[2 if s == 1 or t == 4 else 5 if s == -1 else 3]
        if 6 <= t <= 7 and -2 <= s <= 2:
            return CHROME[3 if s <= 0 else 1]
        if 7 < t < 13.5 and 0 <= s <= 1:
            if t == 10:
                return CHROME[5]
            return (BLUE_STEEL[5] if t < 10 else CHROME[4]) if s == 0 else P.IRON[3]
        if 13.5 <= t <= 14 and abs(s) <= 1:
            return CHROME[4 if s < 0 else 2]
        return None
    return _slanted(at)


def entrenching_shovel() -> Canvas:
    def at(t, s):
        if 1.5 <= t <= 4.5 and abs(s) <= 2:
            if t == 2:
                return P.IRON[5 if s <= 0 else 3]
            if abs(s) == 2 or t >= 3.5:
                return OLIVE_DRAB[4 if s <= 0 else 2]
        if 4.5 < t < 9 and 0 <= s <= 1:
            return OLIVE_DRAB[4 if s == 0 else 2]
        if 8.5 <= t <= 13.5:
            hw = 2 if t < 9 else 4 if t < 11.5 else 3 if t < 12.5 else 2 if t < 13.5 else 1
            if -hw <= s <= hw:
                if s == -hw or t >= 12.5:
                    return ALUMINUM[4 if s <= 0 else 2]
                if abs(s) <= 1 and t < 11.5:
                    return P.IRON[6 if t == 9 else 2 if s == 1 else 5]
                return BLUE_STEEL[4 if s < 0 else 2]
        return None
    return _slanted(at)


def m9_bayonet() -> Canvas:
    def at(t, s):
        if 5 <= t <= 6.5 and 2 <= s <= 5:
            return P.IRON[5] if s != 3 else P.CHARCOAL[1]
        if t < 5.5:
            return _grip(t, s, OLIVE_DRAB, P.IRON)
        if t < 6.5 and -2 <= s <= 2:
            return CHROME[2 if s < 1 else 0]
        if 6.5 <= t <= 13.5:
            if s == 0 and t == 10:
                return P.CHARCOAL[0]
            if s == 3 and t in (7.5, 9.5):
                return CHROME[2]
            return _steel_pixel(t, s, -2 if t < 12 else -1, 2 if t < 11 else 1 if t < 13 else 0)
        return None
    return _slanted(at)


def kukri() -> Canvas:
    def at(t, s):
        if t < 5:
            return _grip(t, s, DARK_WOOD, top=5)
        if t < 6 and -2 <= s <= 2:
            return BRASS[4 if s <= 0 else 2]
        if 6 <= t < 13.5:
            a = -1 if t < 8 else -3 if t < 9 else -5 if t < 12 else -4
            b = 2 if t < 9.5 else 1 if t < 11.5 else -1 if t < 12.5 else -3
            return _steel_pixel(t, s, a, b)
        return None
    return _slanted(at)


def tactical_tomahawk() -> Canvas:
    def at(t, s):
        if 1.5 <= t < 10 and 0 <= s <= 1:
            return (OLIVE_DRAB if t < 6 else P.IRON)[4 if s == 0 else 2]
        if 8 <= t < 13 and -6 <= s <= -4:
            return CHROME[4 if s == -6 else 2] if s <= -5 else P.IRON[4]
        if 9 <= t <= 12.5 and -3 <= s <= 1:
            if t == 11 and s == 0:
                return BRASS[4]
            return P.IRON[1 if s < -1 and 10 <= t <= 11.5 else 5 if t > 11 else 3]
        if 10 <= t <= 12.5 and 2 <= s <= 5:
            return P.IRON[5 if t > 11 else 3] if s < 4 or t > 11 else None
        return None
    return _slanted(at)


def red_rebel_icepick() -> Canvas:
    def at(t, s):
        if t < 5:
            return _grip(t, s, P.CHARCOAL, RED, 5)
        if 5 <= t < 10.5 and 0 <= s - (1 if 7 <= t < 10 else 0) <= 1:
            return RED[4 if s <= 0 or s == 1 and 7 <= t < 10 else 2]
        if 10 <= t <= 12.5 and -2 <= s <= 4:
            return RED[3] if t == 11 and s == 0 else P.IRON[5 if t >= 11.5 else 3]
        if -6 <= s < -2 and 9.5 <= t - .4 * (s + 5) <= 11.5:
            return ALUMINUM[4 if t > 10.5 or s == -6 else 2]
        return None
    return _slanted(at)


def karambit() -> Canvas:
    return art("""
................
.....45543......
...453b55421....
..42...3b5321...
........23b42...
.........35b2...
........45231...
.......B4331....
......EDEBC.....
.....FCBAC......
...FECAAC.......
..FD.EBB........
.D..ECD.........
.D..EC..........
..EEC...........
................
""", keys(P.CHARCOAL, P.IRON, TIGER_GOLD, b=TIGER_GOLD[0]))


def butterfly_knife() -> Canvas:
    def at(t, s):
        if 1.5 <= t < 6.5 and abs(s) <= 2:
            if s == 0:
                return P.CHARCOAL[1]
            if t == 5.5:
                return BRASS[5]
            return CHROME[4 if s < 0 else 2] if t not in (3, 4.5) else BLUE_STEEL[2]
        if 6.5 <= t <= 13.5:
            half = 2 if t < 11.5 else 1
            if abs(s) <= half:
                if s == -half:
                    return CHROME[5]
                ramp = FADE_GOLD if t < 8.5 else FADE_CRIMSON if t < 11.5 else FADE_VIOLET
                return ramp[4 if s <= 0 else 2]
        return None
    return _slanted(at)


def reaver_dagger() -> Canvas:
    def at(t, s):
        if 1.5 <= t < 6 and abs(s) <= 1:
            return MANA_GLOW[3] if t <= 2 else BLUE_STEEL[4 if s < 0 else 2]
        if 6 <= t <= 7 and abs(s) <= 3:
            return MANA_GLOW[4] if abs(s) <= 1 else BLUE_STEEL[5]
        if 7 < t <= 8.5 and abs(s) == 4:
            return CHROME[3]
        if 7 < t <= 14:
            half = 3 if 9.5 <= t < 11.5 else 2 if t <= 12 else 1
            if abs(s) <= half:
                if s == 0:
                    return MANA_GLOW[3 if t < 11 else 2]
                if s == -half:
                    return CHROME[4]
                return EVA_VIOLET[4 if s < 0 else 1]
        return None
    return _slanted(at)


def _icon_uchigatana(cord: P.Ramp, rayskin: Colour, tsuba: Colour, habaki: Colour, spine: Colour, edge: Colour) -> Canvas:
    def at(t, s):
        if 1.5 <= t < 5 and -1 <= s <= 1:
            if t in (2, 4):
                return rayskin
            return cord[4 if s < 0 else 2]
        if 5 <= t < 6 and -3 <= s <= 3:
            return tsuba if s > -2 else habaki
        if 6 <= t <= 6.5 and -1 <= s <= 2:
            return habaki
        if 6.5 < t <= 14:
            shift = 0 if t < 10 else 1 if t < 12.5 else 2
            if shift - 2 <= s <= shift + 1 and (t < 13.5 or s <= 1):
                if s == shift - 2:
                    return edge
                return mix(edge, spine, .38) if s == shift - 1 else spine if s == shift else mix(spine, INK, .45)
        return None
    return _slanted(at)


def _icon_thermal_katana(hilt: Colour, stripe: Colour, guard: Colour, spine: Colour, edge: Colour) -> Canvas:
    def at(t, s):
        if 1 <= t < 5 and -1 <= s <= 1:
            return stripe if t in (1, 4) else mix(hilt, CHROME[5], .29) if s < 0 else hilt
        if 5 <= t <= 6.5 and -2 <= s <= 3:
            return stripe if (s == 2 or t == 5.5 and s == -1) else guard if s > 0 else CHROME[1]
        if 6.5 < t <= 14:
            shift = 0 if t < 10 else 1 if t < 12 else 2
            if shift - 2 <= s <= shift + 1 and (t < 13.5 or s <= 1):
                if s <= shift - 1:
                    return edge if s == shift - 2 else stripe
                return mix(spine, stripe, .62) if t in (8, 11.5) else spine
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
    'uchigatana_rivers': lambda: _icon_uchigatana(P.CHARCOAL, LACQUER_RED[3], P.IRON[5], BRASS[3], P.CHARCOAL[4], RIVERS_BLOOD[4]),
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
        b = bake_item(name, build)
        m = b.models(f'apoc_gear:item/weapon/{name}', free=True)[0, 0, 0]
        m.pop('parent')
        m['display'] = display
        write(f'models/item/weapon/{name}.json', m)
        sheet = a / 'textures/item/weapon' / f'{name}.png'
        sheet.parent.mkdir(parents=True, exist_ok=True)
        save(b.sheet, sheet)
        out.append(sheet)
        out.extend(write_maps(sheet, b.maps))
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
