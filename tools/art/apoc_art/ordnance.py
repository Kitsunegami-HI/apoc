"""apoc-gear tactical ordnance (Batch 1): grenades, incendiary, breaching charges, detonator, claymore, and tripwire.

Each of the 12 items exports:
  - a 16x16 pixel icon (``textures/item/<id>.png``) shown in GUIs,
  - a true 3D box model (``models/item/ordnance/<id>.json`` + packed sheet ``textures/item/ordnance/<id>.png``) shown in
    first/third person, on the ground, when thrown, and on fixed display mounts, wired via ``neoforge:separate_transforms``,
  - and placed 3D block models + blockstates for ``c2_charge``, ``c4_charge``, ``claymore``, and ``tripwire_trap``.
"""
from __future__ import annotations

import json
import math
from pathlib import Path

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import RED, art, ink_outline, keys
from .merchants import HAZARD
from .palette import ramp
from .px import Canvas, Colour, h01

OLIVE_LIGHT = ramp('ord_olive_light', '#242e1b', '#354428', '#495d36', '#617748', '#7d9260', '#9ab07c')
OLIVE_DARK = ramp('ord_olive_dark', '#141a10', '#1e2817', '#2b3922', '#3a4c2e', '#4d623d', '#627950')
RGN_MINT = ramp('ord_rgn_mint', '#2b3a2e', '#3d5141', '#536c57', '#6c8770', '#87a18a', '#a3bca5')
C4_PUTTY = ramp('ord_c4_putty', '#3a3b34', '#52534a', '#6d6e62', '#898a7c', '#a6a797', '#c2c3b3')
VIOLET = ramp('ord_violet', '#2f133b', '#521d68', '#7a2c99', '#a443c4', '#cb69e3')
FLAME = ramp('ord_flame', '#8e2408', '#c6460c', '#eb7414', '#f7aa24', '#ffe169')
AMBER_GLASS = ramp('ord_amber', '#2b1908', '#462a0d', '#664015', '#8a591e', '#b0782b', '#d49d46')
THERMITE_SLATE = ramp('ord_thermite', '#1e2126', '#2e333b', '#414752', '#575e6b', '#717987', '#8e96a3')
LED_ON = (255, 62, 48, 255)
LED_OFF = (118, 28, 24, 255)

HANDS_AND_WORLD = ('thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand', 'ground', 'fixed')

HELD_GRENADE = {
    'thirdperson_righthand': {'rotation': [15, 25, 0], 'translation': [0, 1.5, 1.2], 'scale': [0.42, 0.42, 0.42]},
    'thirdperson_lefthand': {'rotation': [15, -25, 0], 'translation': [0, 1.5, 1.2], 'scale': [0.42, 0.42, 0.42]},
    'firstperson_righthand': {'rotation': [6, 30, -6], 'translation': [1.0, 2.2, 0.4], 'scale': [0.46, 0.46, 0.46]},
    'firstperson_lefthand': {'rotation': [6, -30, 6], 'translation': [1.0, 2.2, 0.4], 'scale': [0.46, 0.46, 0.46]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2.0, 0], 'scale': [0.45, 0.45, 0.45]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.7, 0.7, 0.7]},
}

HELD_CHARGE = {
    'thirdperson_righthand': {'rotation': [45, 20, 0], 'translation': [0, 2.0, 1.2], 'scale': [0.42, 0.42, 0.42]},
    'thirdperson_lefthand': {'rotation': [45, -20, 0], 'translation': [0, 2.0, 1.2], 'scale': [0.42, 0.42, 0.42]},
    'firstperson_righthand': {'rotation': [12, 24, -8], 'translation': [1.2, 1.8, 0.5], 'scale': [0.42, 0.42, 0.42]},
    'firstperson_lefthand': {'rotation': [12, -24, 8], 'translation': [1.2, 1.8, 0.5], 'scale': [0.42, 0.42, 0.42]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 1.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.65, 0.65, 0.65]},
}


def _flat(c: Colour) -> Painter:
    return lambda _tx: c


def _speckle(ramp_val, base: int = 2, seed: str = 's') -> Painter:
    def paint(tx: Tx) -> Colour:
        n = h01(seed, tx.face, round(tx.x * 2), round(tx.y * 2), round(tx.z * 2))
        idx = base + (1 if tx.face == 'up' else -1 if tx.face == 'down' else 0)
        if n > 0.78:
            idx += 1
        elif n < 0.22:
            idx -= 1
        return ramp_val[idx]
    return paint


# --- 16x16 Icons ----------------------------------------------------------------------------------------------------------

def m67_grenade() -> Canvas:
    return art("""
................
.....DDdd.......
....D..EEf......
...D..eeddEE....
......d554dE....
.....d55543dE...
....d4554322dE..
...d34443221dE..
...d34432211dD..
...c33322110cD..
...c22221100c...
....c221100c....
.....cc10cc.....
.......cc.......
................
................
""", keys(OLIVE_LIGHT, P.IRON, OLIVE_LIGHT, d=P.IRON[3], D=P.IRON[4], E=P.IRON[5], f=P.IRON[6], c=OLIVE_LIGHT[1]))


def f1_grenade() -> Canvas:
    return art("""
................
......EE........
.....EeeD.......
.....DddDdf.....
.....e543df.....
....d54532df....
...d5353212d....
...d3532312d....
...d4323212d....
...d2421310d....
...d3231201d....
....d21210d.....
....c10100c.....
.....c000c......
......ccc.......
................
""", keys(OLIVE_DARK, P.IRON, OLIVE_DARK, d=OLIVE_DARK[2], D=P.IRON[3], E=P.IRON[5], f=P.COPPER[5], c=OLIVE_DARK[0]))


def rgd5_grenade() -> Canvas:
    return art("""
................
......FE........
.....EdDC.......
....D.dCCc......
......455dD.....
.....35543dD....
....2454321d....
....2343211d....
...E55443322E...
....1222110d....
....1211000d....
.....01000c.....
.....c000c......
......ccc.......
................
................
""", keys(OLIVE_LIGHT, P.IRON, OLIVE_LIGHT, c=P.CHARCOAL[3], C=P.IRON[2], d=OLIVE_LIGHT[1], D=OLIVE_LIGHT[3], E=P.IRON[5], F=P.IRON[6]))


def rgn_grenade() -> Canvas:
    return art("""
................
......aaaa......
.....aBBBBa.....
....aBbbbbBa....
....aDbbbbDD....
.....d4554dE....
....d455432dE...
...d34443211d...
...d34432211d...
...d23322110d...
....d221100c....
.....cc10cc.....
.......cc.......
................
................
................
""", keys(RGN_MINT, P.CHARCOAL, RGN_MINT, b=P.CHARCOAL[2], B=P.CHARCOAL[4], D=P.IRON[3], d=RGN_MINT[1], E=P.IRON[5], c=RGN_MINT[0]))


def vog25_grenade() -> Canvas:
    return art("""
................
......FE........
.....EdDc.......
.....dCCcd......
.....d454d......
....d45432d.....
....d34321d.....
....rRRRRRr.....
....d34321d.....
....d34221d.....
....d23210d.....
....c22110c.....
.....c100c......
......ccc.......
................
................
""", keys(P.CHARCOAL, P.IRON, P.CHARCOAL, d=P.IRON[3], D=P.IRON[4], E=P.IRON[5], F=P.IRON[6], r=P.COPPER[3], R=P.COPPER[5], c=P.CHARCOAL[1]))


def molotov() -> Canvas:
    return art("""
.......YY.......
......yYYo......
......yoOo......
......WwwW......
......dwwd......
......d34d......
.....d3443d.....
....d234432d....
....d2ggg32d....
...d1gGGGG21d...
...d1GGGGg21d...
...d0GGGGg10d...
...d0ggggg00d...
....d000000d....
.....dddddd.....
................
""", keys(AMBER_GLASS, P.IRON, AMBER_GLASS, W=P.CALCITE[5], w=P.LINEN[3], y=FLAME[4], Y=FLAME[3], o=FLAME[2], O=FLAME[1], g=HAZARD[3], G=HAZARD[4], d=AMBER_GLASS[1]))


def an_m14_thermite() -> Canvas:
    return art("""
................
......FEED......
.....E.dDc......
....d45543d.....
....d45543dE....
....vVVVVVdE....
....rRRRRRdE....
....d34432dE....
....d34432dD....
....d23321d.....
....d23321d.....
....c12210c.....
....c11100c.....
.....ccccc......
................
................
""", keys(THERMITE_SLATE, P.IRON, THERMITE_SLATE, d=THERMITE_SLATE[1], D=P.IRON[4], E=P.IRON[5], F=P.IRON[6], v=VIOLET[2], V=VIOLET[3], r=RED[2], R=RED[3], c=THERMITE_SLATE[0]))


def c2_charge() -> Canvas:
    return art("""
................
.......YYYY.....
......y....Y....
....aac34c..y...
...a0ac34c..r...
...a0ac34c.R....
...a0ac23c......
...a0ac23c......
...a0ac23c......
...a0ac12c......
...a0ac12c......
...a0ac12c......
...a0ac01c......
....aac00c......
................
................
""", keys(P.CHARCOAL, OLIVE_LIGHT, OLIVE_LIGHT, y=HAZARD[3], Y=HAZARD[4], r=RED[2], R=RED[3], c=OLIVE_LIGHT[1]))


def c4_charge() -> Canvas:
    return art("""
..........E.....
..........E.....
.....aAAa.E.....
....abBBbaR.....
...d45aa43d.....
..d454aa321d....
..d343aa210d....
..d343aa210d....
..d232aa100d....
..d232aa100d....
..d121aa00cd....
...d11aa0cd.....
....cccccc......
................
................
................
""", keys(P.CHARCOAL, OLIVE_LIGHT, C4_PUTTY, a=OLIVE_DARK[2], A=OLIVE_DARK[4], b=P.CHARCOAL[3], B=P.CHARCOAL[4], d=C4_PUTTY[1], c=C4_PUTTY[0], E=P.IRON[5], R=LED_ON))


def m57_detonator() -> Canvas:
    return art("""
................
......EE........
.....E..E.......
.....aBBa.......
.....aBBA.......
....c3443E......
....c3443dE.....
....c2332dD.....
....c2332dc.....
....c1221dc.....
....c1221c......
....c0110c......
.....cccc.......
................
................
................
""", keys(P.CHARCOAL, OLIVE_DARK, OLIVE_LIGHT, a=P.CHARCOAL[3], B=P.CHARCOAL[4], A=P.IRON[4], E=P.IRON[5], d=OLIVE_LIGHT[1], D=OLIVE_LIGHT[3], c=OLIVE_LIGHT[0]))


def claymore() -> Canvas:
    return art("""
................
.....FF..FF.....
...cc455554cc...
..c3455555543c..
..c3cWWWWWWc3c..
..c2344444432c..
..c2cWWWWWWc2c..
..c1222222221c..
...cc111111cc...
....D......D....
...D........D...
..D..........D..
..E..........E..
................
................
................
""", keys(OLIVE_DARK, P.IRON, OLIVE_LIGHT, c=OLIVE_DARK[1], D=P.IRON[4], E=P.IRON[5], F=P.IRON[6], W=P.CALCITE[5]))


def tripwire_trap() -> Canvas:
    return art("""
................
................
......DD........
.....D..D.......
....DE..d.......
....D...d....E..
....d...d...dD..
...Dd......dD...
...dD.FFFF.d....
..dD......dD....
..d.......d.....
..d.......d.....
..c.......c.....
................
................
................
""", keys(OLIVE_DARK, P.IRON, OLIVE_LIGHT, d=P.IRON[3], D=P.IRON[5], E=P.IRON[6], F=P.CALCITE[4], c=P.CHARCOAL[2]))


ICON_FUNCS = [
    m67_grenade, f1_grenade, rgd5_grenade, rgn_grenade, vog25_grenade,
    molotov, an_m14_thermite, c2_charge, c4_charge, m57_detonator, claymore, tripwire_trap,
]


# --- 3D Held / Thrown Models ------------------------------------------------------------------------------------------------

def _uzrgm_fuze(b: Block, top_y: float, collar_ramp=P.IRON, spoon_ramp=OLIVE_DARK) -> None:
    """Standard threaded fuze collar, lever spoon hanging down the right (+X) flank, and pull ring (-X)."""
    b.box((6.7, top_y, 6.7), (9.3, top_y + 1.2, 9.3), _speckle(collar_ramp, 3, 'fuze'))
    b.box((7.1, top_y + 1.2, 7.1), (8.9, top_y + 2.5, 8.9), _speckle(collar_ramp, 4, 'cap'))
    b.box((8.85, top_y + 1.5, 7.2), (10.35, top_y + 2.35, 8.8), _flat(spoon_ramp[3]))
    # Angled safety spoon down the right side.
    b.box((10.0, top_y - 3.6, 7.3), (10.75, top_y + 1.9, 8.7), _flat(spoon_ramp[2]),
          turn=('z', -22.5, (10.2, top_y + 1.8, 8.0)))
    # Pull ring on the left side.
    b.box((5.2, top_y + 1.1, 7.6), (7.1, top_y + 2.1, 8.4), _flat(P.IRON[5]), skip=('east',))
    b.box((5.2, top_y + 0.1, 7.6), (5.8, top_y + 1.1, 8.4), _flat(P.IRON[5]))


def model_m67(b: Block) -> None:
    p = _speckle(OLIVE_LIGHT, 2, 'm67')
    b.box((5.0, 2.2, 5.0), (11.0, 8.4, 11.0), p)
    b.box((5.8, 1.6, 5.8), (10.2, 2.2, 10.2), p, skip=('up',))
    b.box((5.8, 8.4, 5.8), (10.2, 9.0, 10.2), p, skip=('down',))
    b.box((4.4, 3.0, 5.8), (5.0, 7.6, 10.2), p, skip=('east',))
    b.box((11.0, 3.0, 5.8), (11.6, 7.6, 10.2), p, skip=('west',))
    b.box((5.8, 3.0, 4.4), (10.2, 7.6, 5.0), p, skip=('south',))
    b.box((5.8, 3.0, 11.0), (10.2, 7.6, 11.6), p, skip=('north',))
    _uzrgm_fuze(b, 9.0, P.IRON, OLIVE_DARK)


def model_f1(b: Block) -> None:
    def f1_paint(tx: Tx) -> Colour:
        ridge = (round(tx.x * 1.4) % 2 == 0) ^ (round(tx.y * 1.4) % 2 == 0)
        return OLIVE_DARK[(3 if ridge else 1) + (tx.face == 'up')]

    b.box((5.3, 2.2, 5.3), (10.7, 9.2, 10.7), f1_paint)
    b.box((6.0, 1.3, 6.0), (10.0, 2.2, 10.0), f1_paint, skip=('up',))
    b.box((6.0, 9.2, 6.0), (10.0, 10.1, 10.0), f1_paint, skip=('down',))
    # Horizontal & vertical fragmentation bands offset slightly proud for crisp silhouette.
    for yy in (3.6, 5.5, 7.4):
        b.box((5.0, yy, 5.0), (11.0, yy + 0.7, 11.0), _flat(OLIVE_DARK[3]))
    _uzrgm_fuze(b, 10.1, P.IRON, OLIVE_DARK)


def model_rgd5(b: Block) -> None:
    p = _speckle(OLIVE_LIGHT, 2, 'rgd5')
    b.box((5.2, 2.2, 5.2), (10.8, 8.8, 10.8), p)
    b.box((6.0, 1.4, 6.0), (10.0, 2.2, 10.0), p, skip=('up',))
    b.box((6.0, 8.8, 6.0), (10.0, 9.6, 10.0), p, skip=('down',))
    # Characteristic crimped horizontal waist seam.
    b.box((4.8, 5.2, 4.8), (11.2, 5.9, 11.2), _flat(OLIVE_LIGHT[4]))
    _uzrgm_fuze(b, 9.6, P.IRON, OLIVE_DARK)


def model_rgn(b: Block) -> None:
    p = _speckle(RGN_MINT, 2, 'rgn')
    b.box((5.2, 2.2, 5.2), (10.8, 8.0, 10.8), p)
    b.box((6.0, 1.6, 6.0), (10.0, 2.2, 10.0), p, skip=('up',))
    b.box((4.7, 3.0, 6.0), (5.2, 7.2, 10.0), p, skip=('east',))
    b.box((10.8, 3.0, 6.0), (11.3, 7.2, 10.0), p, skip=('west',))
    b.box((6.0, 3.0, 4.7), (10.0, 7.2, 5.2), p, skip=('south',))
    b.box((6.0, 3.0, 10.8), (10.0, 7.2, 11.3), p, skip=('north',))
    # Wide dark-charcoal RGN impact fuze cap dome.
    cap = _speckle(P.CHARCOAL, 2, 'rgn_cap')
    b.box((5.5, 8.0, 5.5), (10.5, 10.1, 10.5), cap)
    b.box((6.3, 10.1, 6.3), (9.7, 11.1, 9.7), cap, skip=('down',))
    b.box((10.4, 5.4, 7.2), (11.4, 9.6, 8.8), _flat(P.CHARCOAL[3]))
    b.box((4.7, 9.2, 7.6), (5.6, 10.0, 8.4), _flat(P.IRON[5]), skip=('east',))


def model_vog25(b: Block) -> None:
    body = _speckle(P.CHARCOAL, 2, 'vog')
    b.box((5.7, 1.4, 5.7), (10.3, 9.6, 10.3), body)
    b.box((6.3, 0.8, 6.3), (9.7, 1.4, 9.7), body, skip=('up',))
    # Copper rifled driving band.
    b.box((5.5, 4.3, 5.5), (10.5, 5.3, 10.5), _speckle(P.COPPER, 3, 'band'))
    _uzrgm_fuze(b, 9.6, P.IRON, P.CHARCOAL)


def model_molotov(b: Block) -> None:
    glass = _speckle(AMBER_GLASS, 2, 'glass')
    # Bottle lower body + upper taper + neck.
    b.box((5.4, 0.8, 5.4), (10.6, 7.4, 10.6), glass)
    # Visible golden fuel band wrap inside mid-section (no coplanar face with body).
    b.box((5.35, 2.0, 5.35), (10.65, 5.2, 10.65), _speckle(HAZARD, 2, 'fuel'))
    b.box((6.1, 7.4, 6.1), (9.9, 9.6, 9.9), glass, skip=('down',))
    b.box((6.8, 9.6, 6.8), (9.2, 12.2, 9.2), glass, skip=('down',))
    b.box((6.5, 11.7, 6.5), (9.5, 12.3, 9.5), glass)
    # Soaked rag stuffed in neck + glowing flame tip.
    b.box((7.1, 12.3, 7.1), (8.9, 13.8, 8.9), _speckle(P.LINEN, 3, 'rag'), skip=('down',))
    b.box((7.3, 13.8, 7.3), (8.7, 15.2, 8.7), _flat(FLAME[3]), skip=('down',), lit=True)
    b.box((7.6, 15.2, 7.6), (8.4, 15.9, 8.4), _flat(FLAME[4]), skip=('down',), lit=True)


def model_thermite(b: Block) -> None:
    body = _speckle(THERMITE_SLATE, 2, 'therm')
    b.box((5.3, 1.0, 5.3), (10.7, 10.6, 10.7), body)
    # Distinct violet + red thermite hazard bands.
    b.box((5.2, 7.2, 5.2), (10.8, 8.8, 10.8), _flat(VIOLET[3]))
    b.box((5.2, 5.8, 5.2), (10.8, 6.8, 10.8), _flat(RED[3]))
    b.box((6.0, 10.6, 6.0), (10.0, 11.4, 10.0), _flat(P.IRON[4]), skip=('down',))
    _uzrgm_fuze(b, 11.4, P.IRON, P.CHARCOAL)


def model_c2_item(b: Block) -> None:
    b.box((5.2, 2.0, 6.8), (10.8, 14.0, 8.2), _speckle(OLIVE_LIGHT, 2, 'c2'))
    b.box((5.4, 2.2, 8.2), (10.6, 13.8, 9.1), _flat(P.CHARCOAL[2]), skip=('north',))
    # Yellow shock-tube cord + red cap.
    b.box((8.8, 10.6, 6.1), (10.2, 12.8, 6.8), _flat(HAZARD[3]), skip=('south',))
    b.box((8.9, 12.4, 5.9), (10.1, 13.6, 6.8), _flat(RED[3]), lit=True)


def model_c4_item(b: Block) -> None:
    putty = _speckle(C4_PUTTY, 3, 'c4')
    b.box((4.0, 5.2, 5.2), (12.0, 8.8, 10.8), putty)
    for xx in (5.0, 10.0):
        b.box((xx, 5.1, 5.1), (xx + 1.0, 8.9, 10.9), _flat(OLIVE_DARK[2]))
    b.box((6.4, 8.8, 6.4), (9.6, 10.3, 9.6), _flat(P.CHARCOAL[2]), skip=('down',))
    b.box((8.6, 10.3, 6.8), (9.2, 10.8, 7.4), _flat(LED_ON), skip=('down',), lit=True)
    b.box((6.8, 10.3, 8.6), (7.3, 14.2, 9.1), _flat(P.IRON[5]), skip=('down',))


def model_m57(b: Block) -> None:
    body = _speckle(OLIVE_LIGHT, 2, 'm57')
    b.box((5.8, 2.0, 6.2), (10.2, 10.0, 9.8), body)
    b.box((6.3, 10.0, 6.7), (9.7, 11.4, 9.3), _flat(P.CHARCOAL[2]), skip=('down',))
    # Squeeze clacker handle + wire bail.
    b.box((6.2, 4.2, 5.1), (9.8, 11.0, 6.2), _flat(OLIVE_DARK[3]), turn=('x', -22.5, (8.0, 4.2, 6.2)))
    b.box((6.8, 11.4, 7.6), (9.2, 13.4, 8.4), _flat(P.IRON[5]), skip=('down',))


def model_claymore_item(b: Block) -> None:
    def paint(tx: Tx) -> Colour:
        if tx.face == 'north' and 2 <= tx.j <= 3 and 1 <= tx.i <= tx.w - 2 and tx.i % 2 == 1:
            return P.CALCITE[5]
        return OLIVE_DARK[3 if tx.face == 'up' else 2]

    b.box((3.2, 4.0, 7.0), (12.8, 10.4, 9.2), paint)
    b.box((4.4, 10.4, 7.4), (5.8, 11.3, 8.8), _flat(OLIVE_DARK[3]), skip=('down',))
    b.box((10.2, 10.4, 7.4), (11.6, 11.3, 8.8), _flat(OLIVE_DARK[3]), skip=('down',))
    # Twin splayed steel scissor legs.
    for x0 in (4.5, 10.5):
        b.box((x0, 0.8, 6.4), (x0 + 1.0, 4.2, 7.4), _flat(P.IRON[4]), turn=('x', 22.5, (x0 + 0.5, 4.0, 7.6)))
        b.box((x0 + 0.04, 0.8, 8.6), (x0 + 0.96, 4.2, 9.6), _flat(P.IRON[4]), turn=('x', -22.5, (x0 + 0.5, 4.0, 8.4)))


def model_tripwire_item(b: Block) -> None:
    # Two steel stakes crossed slightly + taut wire coil between them.
    b.box((4.0, 2.0, 7.4), (5.2, 13.0, 8.6), _speckle(OLIVE_DARK, 2, 's1'), turn=('z', 22.5, (4.6, 7.5, 8.0)))
    b.box((10.8, 2.0, 7.45), (12.0, 13.0, 8.55), _speckle(P.IRON, 3, 's2'), turn=('z', -22.5, (11.4, 7.5, 8.0)))
    b.box((4.6, 7.4, 7.7), (11.4, 8.1, 8.3), _flat(P.CALCITE[4]))
    b.box((7.2, 6.8, 6.8), (8.8, 9.2, 9.2), _flat(P.IRON[5]))


HELD_MODELS = {
    'm67_grenade': (model_m67, HELD_GRENADE),
    'f1_grenade': (model_f1, HELD_GRENADE),
    'rgd5_grenade': (model_rgd5, HELD_GRENADE),
    'rgn_grenade': (model_rgn, HELD_GRENADE),
    'vog25_grenade': (model_vog25, HELD_GRENADE),
    'molotov': (model_molotov, HELD_GRENADE),
    'an_m14_thermite': (model_thermite, HELD_GRENADE),
    'c2_charge': (model_c2_item, HELD_CHARGE),
    'c4_charge': (model_c4_item, HELD_CHARGE),
    'm57_detonator': (model_m57, HELD_GRENADE),
    'claymore': (model_claymore_item, HELD_CHARGE),
    'tripwire_trap': (model_tripwire_item, HELD_CHARGE),
}


# --- Placed 3D Block Models -------------------------------------------------------------------------------------------------

def _block_c2(armed: bool) -> Block:
    b = Block('apoc_gear:block/c2_charge_armed' if armed else 'apoc_gear:block/c2_charge')
    # Facing=north: hugs the door face on south edge (z=16), front faces north (-Z).
    b.box((5.2, 2.0, 14.3), (10.8, 14.2, 15.2), _speckle(OLIVE_LIGHT, 2, 'c2_blk'))
    b.box((5.4, 2.2, 15.2), (10.6, 14.0, 16.0), _flat(P.CHARCOAL[2]), skip=('north',))
    b.box((8.6, 10.2, 13.7), (10.2, 12.6, 14.3), _flat(HAZARD[3]), skip=('south',))
    b.box((8.8, 12.2, 13.5), (10.0, 13.4, 14.3), _flat(LED_ON if armed else RED[2]), skip=('south',), lit=armed)
    return b


def _block_c4(armed: bool) -> Block:
    b = Block('apoc_gear:block/c4_charge_armed' if armed else 'apoc_gear:block/c4_charge')
    # Facing=up base: sits flush at y=0 against floor/clicked face.
    b.box((3.8, 0.04, 5.0), (12.2, 3.2, 11.0), _speckle(C4_PUTTY, 3, 'c4_blk'))
    for xx in (4.8, 10.2):
        b.box((xx, 0.0, 4.9), (xx + 1.0, 3.3, 11.1), _flat(OLIVE_DARK[2]))
    b.box((6.2, 3.2, 6.2), (9.8, 4.7, 9.8), _flat(P.CHARCOAL[2]), skip=('down',))
    b.box((8.5, 4.7, 6.6), (9.2, 5.3, 7.3), _flat(LED_ON if armed else LED_OFF), skip=('down',), lit=armed)
    b.box((6.6, 4.7, 8.6), (7.1, 8.6, 9.1), _flat(P.IRON[5]), skip=('down',))
    return b


def _block_claymore() -> Block:
    b = Block('apoc_gear:block/claymore')
    # Facing=north: convex front faces -Z ("FRONT TOWARD ENEMY" lettering band on north face).
    def paint_center(tx: Tx) -> Colour:
        if tx.face == 'north' and tx.j in (2, 5) and 1 <= tx.i <= tx.w - 2 and tx.i % 2 == 1:
            return P.CALCITE[5]
        return OLIVE_DARK[3 if tx.face == 'up' else 2]

    def paint_wing(tx: Tx) -> Colour:
        if tx.face == 'north' and tx.j in (2, 5) and tx.i % 2 == 1:
            return P.CALCITE[4]
        return OLIVE_DARK[3 if tx.face == 'up' else 2]

    # Center convex panel slightly forward of flanking angled wings.
    b.box((5.2, 3.4, 6.4), (10.8, 9.6, 8.4), paint_center)
    b.box((2.4, 3.4, 6.8), (5.2, 9.6, 8.8), paint_wing, skip=('east',))
    b.box((10.8, 3.4, 6.8), (13.6, 9.6, 8.8), paint_wing, skip=('west',))
    # Detonator wells + peep sight on top.
    b.box((4.0, 9.6, 7.1), (5.4, 10.6, 8.4), _flat(OLIVE_DARK[4]), skip=('down',))
    b.box((10.6, 9.6, 7.1), (12.0, 10.6, 8.4), _flat(OLIVE_DARK[4]), skip=('down',))
    b.box((7.3, 9.6, 6.9), (8.7, 10.4, 7.9), _flat(OLIVE_DARK[4]), skip=('down',))
    # Twin splayed steel scissor legs grounded at y=0.
    for x0 in (4.0, 11.0):
        b.box((x0, 0.0, 5.8), (x0 + 1.0, 3.6, 6.8), _flat(P.IRON[4]), turn=('x', 22.5, (x0 + 0.5, 3.4, 7.2)))
        b.box((x0 + 0.04, 0.0, 8.4), (x0 + 0.96, 3.6, 9.4), _flat(P.IRON[4]), turn=('x', -22.5, (x0 + 0.5, 3.4, 8.2)))
    return b


def _block_tripwire_wire() -> Block:
    b = Block('apoc_gear:block/tripwire_wire')
    b.box((7.75, 2.4, 0.0), (8.25, 2.85, 16.0), _flat(P.CALCITE[4]), shade=False)
    return b


def _block_tripwire_stake_neg() -> Block:
    b = Block('apoc_gear:block/tripwire_stake_neg')
    b.box((7.4, 0.0, 0.4), (8.6, 5.2, 1.6), _speckle(OLIVE_DARK, 2, 'stake_n'))
    b.box((7.2, 2.2, 1.6), (8.8, 3.2, 2.2), _flat(P.IRON[5]), skip=('north',))
    return b


def _block_tripwire_stake_pos() -> Block:
    b = Block('apoc_gear:block/tripwire_stake_pos')
    b.box((7.4, 0.0, 14.4), (8.6, 5.2, 15.6), _speckle(OLIVE_DARK, 2, 'stake_p'))
    b.box((7.2, 2.2, 13.8), (8.8, 3.2, 14.4), _flat(P.IRON[5]), skip=('south',))
    return b


def _block_tripwire_mount() -> Block:
    b = Block('apoc_gear:block/tripwire_mount')
    # Side anchor stake + pin clip cradling mounted throwable at center.
    b.box((9.6, 0.0, 7.3), (10.8, 4.4, 8.7), _speckle(P.IRON, 3, 'mount'))
    b.box((8.3, 2.2, 7.6), (9.6, 3.0, 8.4), _flat(P.IRON[5]), skip=('east',))
    return b


def _blockstate_horiz(model_base: str, with_armed: bool = False) -> dict:
    rots = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    variants = {}
    for facing, y in rots.items():
        if with_armed:
            for armed in (False, True):
                suffix = '_armed' if armed else ''
                variants[f'facing={facing},armed={str(armed).lower()}'] = {'model': f'apoc_gear:block/{model_base}{suffix}', 'y': y}
        else:
            variants[f'facing={facing}'] = {'model': f'apoc_gear:block/{model_base}', 'y': y}
    return {'variants': variants}


def _blockstate_six_way(model_base: str) -> dict:
    rots = {
        'up': (0, 0),
        'down': (180, 0),
        'north': (90, 0),
        'east': (90, 90),
        'south': (90, 180),
        'west': (90, 270),
    }
    variants = {}
    for facing, (x, y) in rots.items():
        for armed in (False, True):
            suffix = '_armed' if armed else ''
            entry: dict = {'model': f'apoc_gear:block/{model_base}{suffix}'}
            if x:
                entry['x'] = x
            if y:
                entry['y'] = y
            variants[f'facing={facing},armed={str(armed).lower()}'] = entry
    return {'variants': variants}


def _blockstate_tripwire() -> dict:
    return {
        'multipart': [
            {'when': {'axis': 'z'}, 'apply': {'model': 'apoc_gear:block/tripwire_wire'}},
            {'when': {'axis': 'x'}, 'apply': {'model': 'apoc_gear:block/tripwire_wire', 'y': 90}},
            {'when': {'axis': 'z', 'neg': 'false'}, 'apply': {'model': 'apoc_gear:block/tripwire_stake_neg'}},
            {'when': {'axis': 'x', 'neg': 'false'}, 'apply': {'model': 'apoc_gear:block/tripwire_stake_neg', 'y': 270}},
            {'when': {'axis': 'z', 'pos': 'false'}, 'apply': {'model': 'apoc_gear:block/tripwire_stake_pos'}},
            {'when': {'axis': 'x', 'pos': 'false'}, 'apply': {'model': 'apoc_gear:block/tripwire_stake_pos', 'y': 270}},
            {'when': {'axis': 'z', 'loaded': 'true'}, 'apply': {'model': 'apoc_gear:block/tripwire_mount'}},
            {'when': {'axis': 'x', 'loaded': 'true'}, 'apply': {'model': 'apoc_gear:block/tripwire_mount', 'y': 90}},
        ]
    }


def export(root: Path) -> list[Path]:
    from .export import assets, model_json

    a = assets(root, 'gear', 'apoc_gear')
    out: list[Path] = []

    def write_json(rel: str, obj: dict) -> None:
        p = a / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(model_json(obj), encoding='utf-8')
        out.append(p)

    # 1. 16x16 icons
    for draw in ICON_FUNCS:
        out.append(draw().save(a / 'textures/item' / f'{draw.__name__}.png'))

    # 2. 3D held/thrown item models & separate_transforms item wrappers
    for name, (build_fn, display) in HELD_MODELS.items():
        b = Block(f'apoc_gear:item/ordnance/{name}')
        build_fn(b)
        m, textures, _ = b.build()
        for part in m.get('children', {'': m}).values():
            no_flicker(part['elements'])
        m.pop('parent', None)
        m['display'] = display
        write_json(f'models/item/ordnance/{name}.json', m)

        tex_path = a / 'textures/item/ordnance' / f'{name}.png'
        tex_path.parent.mkdir(parents=True, exist_ok=True)
        textures[''].save(tex_path)
        out.append(tex_path)

        wrapper = {
            'parent': 'neoforge:item/default',
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'apoc_gear:item/{name}'},
            'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_gear:item/{name}'}},
            'perspectives': {k: {'parent': f'apoc_gear:item/ordnance/{name}'} for k in HANDS_AND_WORLD},
        }
        write_json(f'models/item/{name}.json', wrapper)

    # 3. Placed 3D block models & blockstates
    out += _block_c2(False).write(a, 'c2_charge')
    out += _block_c2(True).write(a, 'c2_charge_armed')
    out += _block_c4(False).write(a, 'c4_charge')
    out += _block_c4(True).write(a, 'c4_charge_armed')
    out += _block_claymore().write(a, 'claymore')
    out += _block_tripwire_wire().write(a, 'tripwire_wire')
    out += _block_tripwire_stake_neg().write(a, 'tripwire_stake_neg')
    out += _block_tripwire_stake_pos().write(a, 'tripwire_stake_pos')
    out += _block_tripwire_mount().write(a, 'tripwire_mount')

    write_json('blockstates/c2_charge.json', _blockstate_horiz('c2_charge', with_armed=True))
    write_json('blockstates/c4_charge.json', _blockstate_six_way('c4_charge'))
    write_json('blockstates/claymore.json', _blockstate_horiz('claymore', with_armed=False))
    write_json('blockstates/tripwire_trap.json', _blockstate_tripwire())

    return out
