"""apoc-raid's 16 placeable Purple (EPIC) & Gold (LEGENDARY) collectibles: 16x16 GUI icons and 3D Block models.

Every block model sits flush on y=0, centered around x=8, z=8, with its front facing north (z=0).
Collectibles in {@code HAS_ACTIVE} provide a second distinct {@code active=True} state (lit flame, opened cover,
glowing rune facelets, active radio dial, awakened orb, etc.).
"""
from __future__ import annotations

import math
from typing import Callable

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import art, ink_outline, keys
from .palette import Ramp, ramp, rgb
from .px import Canvas, Colour, h01, mix

COLLECTIBLE_IDS: tuple[str, ...] = (
    'chrome_lighter',
    'brass_spinner',
    'windup_frog',
    'ivory_dice',
    'storm_glass',
    'golden_pocket_watch',
    'arcane_puzzle_cube',
    'toy_revolver',
    'velvet_music_box',
    'vintage_radio',
    'gold_commemorative_coin',
    'divination_orb',
    'gilded_rooster',
    'silver_samovar',
    'ark_snowglobe',
    'brass_astrolabe',
)

HAS_ACTIVE: set[str] = {
    'chrome_lighter',
    'storm_glass',
    'golden_pocket_watch',
    'arcane_puzzle_cube',
    'velvet_music_box',
    'vintage_radio',
    'divination_orb',
}

# --- Palettes ----------------------------------------------------------------------------------------------------------

CHROME = ramp('chrome', '#262d36', '#434e5c', '#687688', '#93a3b5', '#c0cedc', '#e3ecf5', '#f9fcff')
SILVER = ramp('silver', '#32353d', '#505561', '#767d8b', '#9fa7b5', '#c5ccd8', '#e3e8f0', '#f7f9fc')
GOLD = ramp('gold', '#452a06', '#75490d', '#a86e17', '#d69727', '#f2bd41', '#fce078', '#fff6be')
BRASS = ramp('brass', '#38260f', '#5a4019', '#826127', '#a98439', '#caa453', '#e3c67d', '#f4e5b2')
CRIMSON = ramp('crimson', '#29060d', '#4c0c18', '#761526', '#a42235', '#cc3b4a', '#e66c72')
IVORY = ramp('ivory', '#52493b', '#766b58', '#9c9079', '#c1b59d', '#dfd5be', '#f2ebd9', '#fbf7ec')
TIN_GREEN = ramp('tin_green', '#0e2817', '#1a4526', '#286a38', '#3c914d', '#5eb866', '#8fda8c', '#c6f4bf')
MAHOGANY = ramp('mahogany', '#1b0b09', '#321510', '#4c2118', '#6a3023', '#894331', '#a95d47')
OBSIDIAN = ramp('obsidian', '#0c0913', '#191228', '#2a1e42', '#402e64', '#5f468d', '#8b6ec2', '#c4aaf2')
FROST = ramp('frost', '#315264', '#517a8f', '#79a4b9', '#a6cce0', '#cfe9f7', '#edf8ff', '#ffffff')
FLAME = ramp('flame', '#8c2408', '#cf4e10', '#f2881d', '#ffc83b', '#fff394', '#ffffff')
AMBER = ramp('amber', '#5a2a0a', '#8f4a12', '#cf7a1e', '#f0a534', '#ffcf66', '#fff0b8')


# --- Shared 3D Painters ------------------------------------------------------------------------------------------------

def _face_step(face: str) -> int:
    return {'up': 1, 'north': 0, 'west': 0, 'east': -1, 'south': -1, 'down': -2}[face]


def _metal(r: Ramp, base: int = 4, bevel: bool = True, brushed: bool = False) -> Painter:
    def paint(tx: Tx) -> Colour:
        idx = base + _face_step(tx.face)
        if brushed and tx.face not in ('up', 'down'):
            if tx.j % 2 == 0:
                idx += 1 if (tx.i + tx.j) % 4 == 0 else 0
            else:
                idx -= 1 if tx.i % 3 == 0 else 0
        if bevel and tx.w >= 3 and tx.h >= 3:
            if tx.i == 0 or tx.j == 0:
                idx += 1
            elif tx.i == tx.w - 1 or tx.j == tx.h - 1:
                idx -= 1
        return r[idx]
    return paint


def _wood(r: Ramp, base: int = 3) -> Painter:
    def paint(tx: Tx) -> Colour:
        idx = base + _face_step(tx.face)
        band = int(tx.y * 1.3 + tx.x * 0.4) if tx.face in ('north', 'south') else int(tx.x * 1.1 + tx.z * 0.5)
        if (band % 3) == 0:
            idx -= 1
        elif tx.edge == 0 and tx.w >= 3 and tx.h >= 3 and (tx.i == tx.w - 1 or tx.j == tx.h - 1):
            idx -= 1
        return r[idx]
    return paint


def _velvet(r: Ramp = CRIMSON) -> Painter:
    def paint(tx: Tx) -> Colour:
        idx = 3 + (1 if tx.face == 'up' else 0 if tx.face in ('north', 'west') else -1)
        if tx.edge == 0 and tx.w >= 3 and tx.h >= 3:
            idx -= 1
        elif (tx.i + tx.j) % 2 == 0 and tx.edge >= 1:
            idx += 1
        return r[idx]
    return paint


def _glass(r: Ramp = FROST, alpha: int = 96, rim_alpha: int = 180) -> Painter:
    def paint(tx: Tx) -> Colour:
        is_rim = tx.edge == 0
        is_sheen = (tx.face in ('north', 'west', 'up') and tx.i == 1 and 1 <= tx.j <= max(1, tx.h - 2))
        col = r[6] if is_sheen else r[5] if is_rim else r[4]
        a = min(230, rim_alpha + 20) if is_sheen else rim_alpha if is_rim else alpha
        return (col[0], col[1], col[2], a)
    return paint


def _solid(c: Colour) -> Painter:
    return lambda tx: c


def _path(name: str, active: bool) -> str:
    return f'apoc_raid:block/collectible/{name}_active' if (active and name in HAS_ACTIVE) else f'apoc_raid:block/collectible/{name}'


# =======================================================================================================================
# 16x16 PIXEL-ART GUI ICONS
# =======================================================================================================================

def icon_chrome_lighter() -> Canvas:
    return art("""
................
.......z........
......zyy.......
......zxy.......
.....ggfge......
.....gBgfeg.....
....gfggggfg....
....fedddcb.gg..
....ffeedcb.fg..
....gffeeedbgf..
....gfffeeedbb..
....gffffeedbb..
....gfffffedbb..
....ggffffedbb..
....eedddccbbb..
................
""", keys(CHROME, BRASS, FLAME, x=FLAME[2], y=FLAME[3], z=FLAME[5], B=P.CHARCOAL[1]))


def icon_brass_spinner() -> Canvas:
    return art("""
................
......eeee......
.....efkkfe.....
.....ekddke.....
......fkkf......
......eddc......
....eeeffdde....
...efkfedfkfe...
..efkkfggfkkfe..
..ekddfgffddke..
..efkkfddfkffe..
...effdeedffe...
....cc....cc....
................
................
................
""", keys(BRASS, CHROME, k=P.CHARCOAL[2], d=BRASS[2], e=BRASS[4], f=BRASS[5], g=BRASS[6]))


def icon_windup_frog() -> Canvas:
    return art("""
................
................
....gg...gg.....
...gwwg.gwwg....
...gwkg.gwkg....
..gggggggggg....
..gffeefeffg.BB.
..gfeefefffg.BA.
..gffeeffffgBB..
..gggggggggg.BA.
...gddccddg..BB.
..gddccddcdg....
..gg......gg....
.ggg......ggg...
................
................
""", keys(TIN_GREEN, BRASS, w=P.CALCITE[6], k=P.CHARCOAL[0], A=BRASS[3], B=BRASS[5], c=IVORY[4], d=IVORY[5]))


def icon_ivory_dice() -> Canvas:
    return art("""
................
...ffffff.......
..ffkfffkf......
..ffffffff......
..fffkffff......
..ffkfffkf......
..eeeddddd......
..edkde.kfffff..
..eeddd.ffkfff..
..edkdd.ffffff..
..edddd.fkrfff..
........ffkfff..
........eeeddd..
........edkdkd..
........eddddd..
................
""", keys(IVORY, CRIMSON, k=P.CHARCOAL[1], r=CRIMSON[4]))


def icon_storm_glass() -> Canvas:
    return art("""
................
.......g........
......fgf.......
......fge.......
.....fgfef......
.....fgfge......
....fgfggfe.....
....fgffgge.....
....fgefgfe.....
....feffgfe.....
....eeffgee.....
.....BBBBB......
....ddddddd.....
...ddddccddd....
...ccccccbbb....
................
""", keys(MAHOGANY, BRASS, FROST, e=FROST[3], f=FROST[5], g=FROST[6], B=BRASS[4]))


def icon_golden_pocket_watch() -> Canvas:
    return art("""
................
......eeee......
.....e....e.....
......fggf......
.....effffe.....
....efwwwwfe....
...efwwkwwwfe...
...efwwkwwwfe...
...efwwkkwwfe...
...efwwwwkwfe...
...efwwwwwwfe...
....efwwwwfe....
.....efddfe.....
......eeee......
................
................
""", keys(GOLD, IVORY, w=IVORY[6], k=P.CHARCOAL[1]))


def icon_arcane_puzzle_cube() -> Canvas:
    return art("""
................
......gggg......
....ggmggmgg....
...gmmgmmgmmg...
..ggagggggagg...
..gaagaaagaag...
..gkgkgkgkgkg...
..gmkgaagmkgk...
..gmkgaagmkgk...
..gkgkgkgkgkg...
..gagkmmgagkg...
..gagkmmgagkg...
...gkgkgkgkg....
....ggggggg.....
......ggg.......
................
""", keys(GOLD, P.CHARCOAL, m=P.MANA[5], a=P.AMETHYST[5], g=GOLD[4], k=P.CHARCOAL[1]))


def icon_toy_revolver() -> Canvas:
    return art("""
................
................
................
..g.............
.gggggggggg.....
.ggffffffgfgg...
..eeeffffefggg..
.....ggedeeffg..
.......g.ggddg..
........gg.edd..
..........eddd..
..........eddc..
.........edddc..
.........edcc...
..........gg....
................
""", keys(GOLD, MAHOGANY, c=MAHOGANY[2], d=MAHOGANY[4], e=GOLD[3], f=GOLD[5], g=GOLD[6]))


def icon_velvet_music_box() -> Canvas:
    return art("""
................
...gggggggggg...
..gddddddddddg..
..gdrrrrrrredg..
..gdrrGGGrrrdg..
..gdrGrrGrrrdg..
..gddddddddddg..
..geggggggggeg..
..gddddddddddg..
..gdccccccccdg..
..gdcggddggcdg..
..gdccddddccdg..
..gddddddddddg..
...gg......gg...
................
................
""", keys(MAHOGANY, GOLD, r=CRIMSON[4], g=GOLD[4], G=GOLD[6], e=GOLD[5]))


def icon_vintage_radio() -> Canvas:
    return art("""
................
.............g..
............f...
...........f....
..........f.....
....dddddd......
..dd......dd....
..eeeeeeeeee....
.eeckckAAAAee...
.eeckckAAArAe...
.eeckckAAAAee...
.eeckckfefeef...
.eeckckdededf...
.eeddddddddde...
..cc......cc....
................
""", keys(P.OLIVE, AMBER, c=P.CHARCOAL[1], k=P.CHARCOAL[3], A=AMBER[4], r=CRIMSON[4], f=BRASS[5], g=CHROME[6]))


def icon_gold_commemorative_coin() -> Canvas:
    return art("""
................
.....gggggg.....
...ggffffffgg...
..gfffeeeefffg..
..gffeegggeffg..
.gffeeegfgeeffg.
.gffeegffgeeffg.
.gffeegffgeeffg.
.gffeeggggeeffg.
.gffeeegfgeeffg.
..gffeeeeeffgg..
..gfffeeeefffg..
...ggffddffgg...
.....gggggg.....
................
................
""", keys(GOLD))


def icon_divination_orb() -> Canvas:
    return art("""
................
.....eeeeee.....
....efffeeee....
...effggfeeee...
...efgffeeede...
...effeeedede...
...eedeeeddde...
...BdddddddcB...
....BdddddBB....
.....BBBBBB.....
......BBBB......
.....BBBBBB.....
....BBBBBBBB....
...BAAAAAAAA....
................
................
""", keys(OBSIDIAN, BRASS, A=BRASS[3], B=BRASS[5]))


def icon_gilded_rooster() -> Canvas:
    return art("""
................
.....rr.........
....rrrr........
....fggf....gg..
...efkgf...ggfg.
..eefggf..ggffg.
....rfgf..gffgg.
.....fgffgffgg..
.....ffffffggg..
.....efffeffgg..
......eeffegg...
.......e.e......
......ee.ee.....
....dddddddd....
...dddddddddd...
................
""", keys(GOLD, MAHOGANY, r=CRIMSON[4], k=P.CHARCOAL[1], d=MAHOGANY[3]))


def icon_silver_samovar() -> Canvas:
    return art("""
................
.......gg.......
......effe......
.....efggfe.....
....effffffe....
..ee.ffffff.ee..
.ef..fggggf..fe.
.ef..fBffef..fe.
..ee.ffBBfe.ee..
....effBffee....
.....effffe.....
......effe......
.....effffe.....
....effffffe....
....ee....ee....
................
""", keys(SILVER, BRASS, B=BRASS[4]))


def icon_ark_snowglobe() -> Canvas:
    return art("""
................
.....gggggg.....
...ggffffffgg...
..gfffefeefffg..
..gffwfeefwffg..
.gfffeCCCeeffg..
.gffCCCCCCCffg..
.gffeCCmCCeffg..
.gfffeCCCeeffg..
..gffffwffffg...
..ggwwwwwwwwg...
...dddddddddd...
..ddddggggdddd..
..dddddddddddd..
...cccccccccc...
................
""", keys(MAHOGANY, P.COPPER, FROST, C=P.COPPER[5], m=P.MANA[5], w=FROST[6], f=FROST[4], g=FROST[5], e=FROST[3]))


def icon_brass_astrolabe() -> Canvas:
    return art("""
................
......gggg......
....ggf..fgg....
...gf..ff..fg...
..gf.f.gg.f.fg..
..g.f.gmmg.f.g..
..g.f.gmmg.f.g..
..gf.f.gg.f.fg..
...gf..ff..fg...
....ggf..fgg....
......gggg......
.......ff.......
......ffff......
....ffffffff....
...eeeeeeeeee...
................
""", keys(BRASS, P.MANA, m=P.MANA[5], e=BRASS[3], f=BRASS[4], g=BRASS[6]))


ICONS: dict[str, Callable[[], Canvas]] = {
    'chrome_lighter': icon_chrome_lighter,
    'brass_spinner': icon_brass_spinner,
    'windup_frog': icon_windup_frog,
    'ivory_dice': icon_ivory_dice,
    'storm_glass': icon_storm_glass,
    'golden_pocket_watch': icon_golden_pocket_watch,
    'arcane_puzzle_cube': icon_arcane_puzzle_cube,
    'toy_revolver': icon_toy_revolver,
    'velvet_music_box': icon_velvet_music_box,
    'vintage_radio': icon_vintage_radio,
    'gold_commemorative_coin': icon_gold_commemorative_coin,
    'divination_orb': icon_divination_orb,
    'gilded_rooster': icon_gilded_rooster,
    'silver_samovar': icon_silver_samovar,
    'ark_snowglobe': icon_ark_snowglobe,
    'brass_astrolabe': icon_brass_astrolabe,
}


# =======================================================================================================================
# 3D BLOCK MODELS (flush on y=0, centered around x=8, z=8, front facing north z=0)
# =======================================================================================================================

def block_chrome_lighter(active: bool = False) -> Block:
    b = Block(_path('chrome_lighter', active))

    def chrome_body(tx: Tx) -> Colour:
        idx = 4 + _face_step(tx.face)
        if tx.face in ('north', 'south'):
            if tx.i == 1:
                idx += 2
            elif tx.j == 1:
                idx -= 1
        if tx.edge == 0 and tx.w >= 3 and tx.h >= 3 and (tx.i == tx.w - 1 or tx.j == tx.h - 1):
            idx -= 1
        return CHROME[idx]

    def lid_paint(tx: Tx) -> Colour:
        if active and tx.face == 'down':
            return P.CHARCOAL[1] if tx.edge > 0 else CHROME[3]
        idx = 4 + _face_step(tx.face)
        if tx.face in ('north', 'south') and tx.i == 1:
            idx += 2
        if tx.face in ('north', 'south', 'west', 'east') and tx.j == tx.h - 1:
            idx -= 2
        return CHROME[idx]

    # Lower body flush on y=0
    b.box((5.5, 0, 6.5), (10.5, 6.2, 9.5), chrome_body, skip=() if active else ('up',))
    # Brass hinge knuckle on east side
    b.box((10.5, 5.4, 7.2), (11.0, 6.8, 8.8), _metal(BRASS, 4), skip=('west',))

    if not active:
        b.box((5.5, 6.2, 6.5), (10.5, 9.0, 9.5), lid_paint, skip=('down',))
        b.box((5.9, 9.0, 6.9), (10.1, 9.3, 9.1), _metal(CHROME, 5), skip=('down',))
    else:
        # Perforated wind-guard chimney
        def chimney(tx: Tx) -> Colour:
            if tx.face in ('north', 'south') and tx.i in (1, 2) and tx.j in (0, 1):
                return P.CHARCOAL[1]
            if tx.face == 'up' and tx.edge > 0:
                return P.CHARCOAL[1]
            return CHROME[3 + _face_step(tx.face)]

        b.box((6.2, 6.2, 7.0), (9.8, 8.8, 9.0), chimney, skip=('down',))
        # Knurled flint wheel on west side
        b.box((5.6, 6.8, 7.5), (6.2, 8.2, 8.5), _metal(P.IRON, 2, brushed=True), skip=('east',))
        # Charred wick
        b.box((7.7, 8.8, 7.7), (8.3, 9.4, 8.3), _solid(P.LINEN[2]), skip=('down',))
        # Bright glowing flame
        b.box((7.2, 9.3, 7.2), (8.8, 11.4, 8.8),
              lambda tx: FLAME[4] if tx.j == 0 else FLAME[3] if tx.j == 1 else FLAME[2], lit=True)
        b.box((7.5, 11.4, 7.5), (8.5, 12.6, 8.5), _solid(FLAME[5]), skip=('down',), lit=True)
        # Flipped-open lid via part
        lid = b.part('lid', ('z', -115, (10.5, 6.2, 8.0)))
        b.box((5.5, 6.2, 6.5), (10.5, 9.0, 9.5), lid_paint, part=lid)
        b.box((5.9, 9.0, 6.9), (10.1, 9.3, 9.1), _metal(CHROME, 5), skip=('down',), part=lid)
    return b


def block_brass_spinner(active: bool = False) -> Block:
    b = Block(_path('brass_spinner', False))

    def cap_paint(tx: Tx) -> Colour:
        if tx.face == 'up':
            d = math.hypot(tx.i - (tx.w - 1) / 2, tx.j - (tx.h - 1) / 2)
            return BRASS[6] if d < 0.7 else BRASS[4] if d < 1.3 else BRASS[5]
        return BRASS[4 + _face_step(tx.face)]

    def bearing_paint(tx: Tx) -> Colour:
        if tx.face in ('up', 'down'):
            return P.CHARCOAL[1] if tx.edge > 0 else CHROME[3]
        return CHROME[2]

    # Center thumb caps & hub flush on y=0
    b.box((6.6, 0, 6.6), (9.4, 0.5, 9.4), _metal(BRASS, 3), skip=('up',))
    b.box((6.2, 0.5, 6.2), (9.8, 2.0, 9.8), _metal(BRASS, 4))
    b.box((6.6, 2.0, 6.6), (9.4, 2.5, 9.4), cap_paint, skip=('down',))

    # Three symmetrical precision lobes at 0, 120, 240 deg
    for k in range(3):
        lobe = b.part(f'lobe_{k}', ('y', k * 120, (8.0, 1.25, 8.0)))
        b.box((7.0, 0.65, 3.6), (9.0, 1.85, 6.2), _metal(BRASS, 4), skip=('south',), part=lobe)
        b.box((6.0, 0.55, 1.0), (10.0, 1.95, 3.6), _metal(BRASS, 5), part=lobe)
        b.box((6.6, 0.65, 0.6), (9.4, 1.85, 1.0), _metal(BRASS, 4), skip=('south',), part=lobe)
        # Steel bearing rings top & bottom
        b.box((6.8, 0.45, 1.5), (9.2, 0.55, 3.1), bearing_paint, skip=('up',), part=lobe)
        b.box((6.8, 1.95, 1.5), (9.2, 2.05, 3.1), bearing_paint, skip=('down',), part=lobe)
    return b


def block_windup_frog(active: bool = False) -> Block:
    b = Block(_path('windup_frog', False))

    def tin_shell(tx: Tx) -> Colour:
        idx = 4 + _face_step(tx.face)
        if tx.face == 'north' and tx.j == tx.h - 1 and 1 <= tx.i <= tx.w - 2:
            return CRIMSON[4]  # painted smile
        if tx.face in ('up', 'west', 'east') and (tx.i + tx.j) % 3 == 0 and tx.edge > 0:
            return GOLD[5]  # retro yellow litho dots
        if tx.edge == 0 and tx.w >= 3 and tx.h >= 3 and (tx.i == tx.w - 1 or tx.j == tx.h - 1):
            idx -= 1
        return TIN_GREEN[idx]

    def eye_paint(tx: Tx) -> Colour:
        if tx.face == 'north':
            return P.CHARCOAL[0] if (tx.i == 1 and tx.j == 1) else IVORY[6]
        return TIN_GREEN[4 + _face_step(tx.face)]

    # Feet & folded tin legs flush on y=0
    b.box((4.0, 0, 7.2), (5.6, 2.4, 11.2), _metal(TIN_GREEN, 3))
    b.box((10.4, 0, 7.2), (12.0, 2.4, 11.2), _metal(TIN_GREEN, 3))
    b.box((4.4, 0, 4.2), (5.6, 0.9, 6.6), _metal(TIN_GREEN, 4))
    b.box((10.4, 0, 4.2), (11.6, 0.9, 6.6), _metal(TIN_GREEN, 4))

    # Cream belly & main green tin body
    b.box((5.6, 0.4, 4.8), (10.4, 1.8, 11.2), _metal(IVORY, 5), skip=('up',))
    b.box((5.2, 1.8, 4.4), (10.8, 4.6, 11.6), tin_shell)
    b.box((5.8, 4.6, 6.6), (10.2, 5.5, 10.8), tin_shell, skip=('down',))

    # Big bulging eyes on front-top
    b.box((5.4, 4.6, 4.5), (7.4, 6.6, 6.5), eye_paint, skip=('down',))
    b.box((8.6, 4.6, 4.5), (10.6, 6.6, 6.5), eye_paint, skip=('down',))

    # Brass wind-up key on east side
    b.box((10.8, 2.7, 7.6), (12.4, 3.5, 8.4), _metal(BRASS, 4), skip=('west',))
    b.box((12.4, 1.7, 6.8), (13.0, 4.5, 9.2),
          lambda tx: BRASS[2] if (tx.face in ('east', 'west') and tx.edge > 0) else BRASS[5 + _face_step(tx.face)])
    return b


def block_ivory_dice(active: bool = False) -> Block:
    b = Block(_path('ivory_dice', False))

    # Pip layouts on a 5x5 grid (indices 0..4, edges at 0 and 4, pips at 1/2/3)
    pips_map = {
        1: {(2, 2)},
        2: {(1, 1), (3, 3)},
        3: {(1, 1), (2, 2), (3, 3)},
        4: {(1, 1), (3, 1), (1, 3), (3, 3)},
        5: {(1, 1), (3, 1), (2, 2), (1, 3), (3, 3)},
        6: {(1, 1), (3, 1), (1, 2), (3, 2), (1, 3), (3, 3)},
    }

    def die_painter(face_vals: dict[str, int], red_one: bool = False) -> Painter:
        def paint(tx: Tx) -> Colour:
            val = face_vals[tx.face]
            if (tx.i, tx.j) in pips_map[val]:
                return CRIMSON[4] if (red_one and val == 1) else P.CHARCOAL[1]
            idx = 5 + _face_step(tx.face)
            if tx.edge == 0 and (tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1)):
                idx -= 2
            elif tx.edge == 0:
                idx -= 1 if (tx.i == tx.w - 1 or tx.j == tx.h - 1) else 0
            return IVORY[idx]
        return paint

    # Die 1: straight on left
    f1 = {'up': 6, 'down': 1, 'north': 2, 'south': 5, 'west': 3, 'east': 4}
    b.box((2.8, 0, 5.0), (7.6, 4.8, 9.8), die_painter(f1, red_one=False))

    # Die 2: rotated 22.5 deg on right
    f2 = {'up': 5, 'down': 2, 'north': 1, 'south': 6, 'west': 4, 'east': 3}
    d2 = b.part('die2', ('y', 22.5, (11.2, 2.4, 8.8)))
    b.box((8.8, 0, 6.4), (13.6, 4.8, 11.2), die_painter(f2, red_one=True), part=d2)
    return b


def block_storm_glass(active: bool = False) -> Block:
    b = Block(_path('storm_glass', active))
    glass = b.sheet('glass', layer='minecraft:translucent')

    # Dark mahogany turned base & brass collar flush on y=0
    b.box((4.8, 0, 4.8), (11.2, 1.2, 11.2), _wood(MAHOGANY, 3))
    b.box((5.4, 1.2, 5.4), (10.6, 2.2, 10.6), _wood(MAHOGANY, 4), skip=('down',))
    b.box((5.8, 2.2, 5.8), (10.2, 2.9, 10.2), _metal(BRASS, 4), skip=('down',))

    # Pale frost crystals suspended inside
    crys_ramp = P.MANA if active else FROST
    crys_base = 5 if active else 5
    b.box((6.4, 3.0, 6.4), (9.6, 4.1, 9.6), _metal(FROST, 5, bevel=False), lit=active)
    b.box((7.3, 4.4, 7.3), (8.7, 7.8, 8.7), _metal(crys_ramp, crys_base, bevel=False), lit=active)

    c1 = b.part('crys1', ('z', 22.5, (7.4, 6.0, 7.6)))
    b.box((6.8, 5.0, 7.2), (7.6, 7.2, 8.0), _metal(crys_ramp, 4, bevel=False), lit=active, part=c1)
    c2 = b.part('crys2', ('x', -22.5, (8.4, 7.0, 8.4)))
    b.box((8.0, 6.0, 7.9), (8.8, 8.2, 8.7), _metal(crys_ramp, 5, bevel=False), lit=active, part=c2)
    if active:
        b.box((7.5, 8.5, 7.5), (8.5, 9.6, 8.5), _solid(P.MANA[6]), lit=True)

    # Outer teardrop translucent glass vessel (skip inner horizontal seams!)
    gp = _glass(P.MANA if active else FROST, alpha=88, rim_alpha=175)
    b.box((5.5, 2.9, 5.5), (10.5, 7.5, 10.5), gp, skip=('down',), sheet=glass)
    b.box((6.2, 7.5, 6.2), (9.8, 10.4, 9.8), gp, skip=('down',), sheet=glass)
    b.box((7.0, 10.4, 7.0), (9.0, 12.1, 9.0), gp, skip=('down',), sheet=glass)
    b.box((7.5, 12.1, 7.5), (8.5, 12.9, 8.5), gp, skip=('down',), sheet=glass)
    return b


def block_golden_pocket_watch(active: bool = False) -> Block:
    b = Block(_path('golden_pocket_watch', active))

    # Brass display cradle flush on y=0
    b.box((5.0, 0, 6.2), (11.0, 0.9, 10.6), _metal(BRASS, 3))
    b.box((6.6, 0.9, 9.2), (9.4, 5.8, 10.0), _metal(BRASS, 4), skip=('down',))
    b.box((5.4, 0.9, 6.3), (6.4, 2.1, 7.1), _metal(BRASS, 5), skip=('down',))
    b.box((9.6, 0.9, 6.3), (10.6, 2.1, 7.1), _metal(BRASS, 5), skip=('down',))

    def watch_face(tx: Tx) -> Colour:
        if tx.face == 'north':
            if tx.edge == 0:
                return GOLD[5]
            cx, cy = (tx.w - 1) / 2, (tx.h - 1) / 2
            # Clock hands at ~10:10 and center pin
            if tx.i == round(cx) and tx.j == round(cy):
                return GOLD[3]
            if (tx.i, tx.j) in ((2, 2), (4, 2), (4, 1)):
                return P.CHARCOAL[1]
            # 12/3/6/9 ticks
            if (tx.i == round(cx) and tx.j in (1, tx.h - 2)) or (tx.j == round(cy) and tx.i in (1, tx.w - 2)):
                return P.CHARCOAL[2]
            return IVORY[6]
        return GOLD[4 + _face_step(tx.face)]

    def cover_paint(tx: Tx) -> Colour:
        if tx.face == 'south':
            return GOLD[6] if tx.edge > 0 else GOLD[4]
        if tx.face == 'north':
            cx, cy = (tx.w - 1) / 2, (tx.h - 1) / 2
            d = math.hypot(tx.i - cx, tx.j - cy)
            if d < 1.1:
                return GOLD[6]
            if tx.edge == 0:
                return GOLD[3]
            return GOLD[5] if (tx.i + tx.j) % 2 == 0 else GOLD[4]
        return GOLD[4 + _face_step(tx.face)]

    # Watch body tilted slightly backward on stand
    watch = b.part('watch', ('x', 15, (8.0, 4.5, 8.2)))
    b.box((4.8, 1.8, 7.2), (11.2, 8.2, 9.0), watch_face, part=watch)
    # Rounded bezel flanges (inset in z so zero coplanar conflict)
    b.box((4.3, 2.8, 7.5), (4.8, 7.2, 8.7), _metal(GOLD, 5), skip=('east',), part=watch)
    b.box((11.2, 2.8, 7.5), (11.7, 7.2, 8.7), _metal(GOLD, 4), skip=('west',), part=watch)
    b.box((5.8, 1.3, 7.5), (10.2, 1.8, 8.7), _metal(GOLD, 4), skip=('up',), part=watch)
    b.box((5.8, 8.2, 7.5), (10.2, 8.7, 8.7), _metal(GOLD, 5), skip=('down',), part=watch)
    # Crown & bow ring
    b.box((7.3, 8.7, 7.5), (8.7, 9.8, 8.7), _metal(GOLD, 5), skip=('down',), part=watch)
    b.box((6.6, 10.6, 7.8), (9.4, 11.2, 8.4), _metal(GOLD, 5), part=watch)
    b.box((6.6, 9.5, 7.8), (7.2, 10.6, 8.4), _metal(GOLD, 5), skip=('up',), part=watch)
    b.box((8.8, 9.5, 7.8), (9.4, 10.6, 8.4), _metal(GOLD, 4), skip=('up',), part=watch)

    if not active:
        b.box((5.0, 2.0, 6.6), (11.0, 8.0, 7.2), cover_paint, skip=('south',), part=watch)
    else:
        # Front cover hinged open to the west revealing the clock face!
        cover = b.part('cover', ('x', 15, (8.0, 4.5, 8.2)), ('y', 115, (5.0, 5.0, 7.1)))
        b.box((5.0, 2.0, 6.6), (11.0, 8.0, 7.2), cover_paint, part=cover)
    return b


def block_arcane_puzzle_cube(active: bool = False) -> Block:
    b = Block(_path('arcane_puzzle_cube', active))

    # Matte-black & gold rune pedestal flush on y=0
    b.box((4.8, 0, 4.8), (11.2, 0.8, 11.2), _metal(P.CHARCOAL, 2))
    b.box((5.4, 0.8, 5.4), (10.6, 1.0, 10.6), _solid(P.MANA[5]) if active else _metal(GOLD, 4),
          skip=('down',), lit=active)

    y0 = 1.8 if active else 1.0
    # 7.2x7.2x7.2 matte-black & gold-edged core
    def core_paint(tx: Tx) -> Colour:
        return GOLD[4 + _face_step(tx.face)] if tx.edge == 0 else P.CHARCOAL[1]

    b.box((4.4, y0, 4.4), (11.6, y0 + 7.2, 11.6), core_paint)

    # 3x3 raised arcane rune facelets on each visible face (north, south, west, east, up)
    ramps = (P.MANA, P.AMETHYST, AMBER)
    offsets = (0.6, 2.7, 4.8)  # 3 tiles of width 1.8 inside 7.2 span

    def facelet_paint(r: Ramp) -> Painter:
        return lambda tx: r[5 if active else 3] if (tx.i == 0 and tx.j == 0) else r[4 if active else 2]

    for row in range(3):
        for col in range(3):
            p_n = facelet_paint(ramps[(row + col) % 3])
            p_s = facelet_paint(ramps[(row * 2 + col + 1) % 3])
            p_w = facelet_paint(ramps[(row + col * 2 + 2) % 3])
            p_e = facelet_paint(ramps[(row + col + 2) % 3])
            p_u = facelet_paint(ramps[(row * 2 + col) % 3])

            x_lo, x_hi = 4.4 + offsets[col], 4.4 + offsets[col] + 1.8
            y_lo, y_hi = y0 + offsets[row], y0 + offsets[row] + 1.8
            z_lo, z_hi = 4.4 + offsets[col], 4.4 + offsets[col] + 1.8

            b.box((x_lo, y_lo, 4.15), (x_hi, y_hi, 4.4), p_n, skip=('south',), lit=active)
            b.box((x_lo, y_lo, 11.6), (x_hi, y_hi, 11.85), p_s, skip=('north',), lit=active)
            b.box((4.15, y_lo, z_lo), (4.4, y_hi, z_hi), p_w, skip=('east',), lit=active)
            b.box((11.6, y_lo, z_lo), (11.85, y_hi, z_hi), p_e, skip=('west',), lit=active)
            b.box((4.4 + offsets[col], y0 + 7.2, 4.4 + offsets[row]),
                  (4.4 + offsets[col] + 1.8, y0 + 7.45, 4.4 + offsets[row] + 1.8), p_u, skip=('down',), lit=active)
    return b


def block_toy_revolver(active: bool = False) -> Block:
    b = Block(_path('toy_revolver', False))

    def stand_base(tx: Tx) -> Colour:
        if tx.face == 'north' and 4 <= tx.i <= 6 and tx.j == 0:
            return GOLD[5]  # miniature nameplate
        return _wood(MAHOGANY, 3)(tx)

    def barrel_paint(tx: Tx) -> Colour:
        if tx.face == 'west':
            return P.CHARCOAL[0]
        return GOLD[5 + _face_step(tx.face)]

    def cyl_paint(tx: Tx) -> Colour:
        idx = 5 + _face_step(tx.face)
        if tx.face in ('north', 'south', 'up', 'down') and tx.j % 2 == 1:
            idx -= 2  # fluted cylinder grooves
        return GOLD[idx]

    # Dark mahogany display stand flush on y=0
    b.box((2.5, 0, 5.5), (13.5, 1.2, 10.5), stand_base)
    b.box((4.4, 1.2, 7.2), (5.6, 4.4, 8.8), _wood(MAHOGANY, 3), skip=('down', 'up'))
    b.box((9.4, 1.2, 7.2), (10.6, 3.6, 8.8), _wood(MAHOGANY, 3), skip=('down', 'up'))

    # Gilded revolver body (profile along X, muzzle west)
    b.box((2.0, 5.0, 7.4), (7.4, 6.2, 8.6), barrel_paint)
    b.box((2.6, 4.4, 7.65), (7.4, 5.0, 8.35), _metal(GOLD, 4), skip=('up',))
    b.box((2.3, 6.2, 7.8), (3.1, 6.8, 8.2), _metal(GOLD, 5), skip=('down',))

    # Frame, cylinder, top strap & hammer
    b.box((7.4, 3.6, 7.3), (10.6, 4.6, 8.7), _metal(GOLD, 4))
    b.box((7.4, 6.2, 7.4), (10.4, 6.8, 8.6), _metal(GOLD, 5))
    b.box((9.8, 4.6, 7.2), (11.2, 6.4, 8.8), _metal(GOLD, 4))
    b.box((7.5, 4.6, 7.0), (9.7, 6.2, 9.0), cyl_paint)
    b.box((10.8, 6.4, 7.6), (11.8, 7.4, 8.4), _metal(BRASS, 5), skip=('down',))

    # Open trigger guard & trigger
    b.box((8.4, 2.7, 7.7), (10.2, 3.0, 8.3), _metal(GOLD, 4))
    b.box((8.4, 3.0, 7.7), (8.7, 3.6, 8.3), _metal(GOLD, 4), skip=('down', 'up'))
    b.box((9.3, 3.0, 7.85), (9.6, 3.6, 8.15), _metal(BRASS, 3), skip=('down', 'up'))

    # Angled ivory-inlaid mahogany grip (bottom tilts east/+x away from muzzle)
    grip = b.part('grip', ('z', 22.5, (10.6, 4.8, 8.0)))
    b.box((10.6, 1.6, 7.2), (12.4, 5.2, 8.8),
          lambda tx: IVORY[5] if (tx.face in ('north', 'south') and tx.edge > 0) else MAHOGANY[3 + _face_step(tx.face)],
          part=grip)
    b.box((10.5, 1.2, 7.1), (12.5, 1.6, 8.9), _metal(GOLD, 5), skip=('up',), part=grip)
    return b


def block_velvet_music_box(active: bool = False) -> Block:
    b = Block(_path('velvet_music_box', active))

    def box_outer(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'west', 'east') and (tx.i == 0 or tx.i == tx.w - 1) and (tx.j == 0 or tx.j == tx.h - 1):
            return BRASS[5]  # brass corner mounts
        return _wood(MAHOGANY, 3)(tx)

    def lid_paint(tx: Tx) -> Colour:
        if active and tx.face == 'down':
            return BRASS[4] if tx.edge == 0 else _velvet(CRIMSON)(tx)
        return box_outer(tx)

    def lid_panel(tx: Tx) -> Colour:
        if tx.face == 'up' and tx.edge == 1:
            return GOLD[5]  # gold inlay border
        return _wood(MAHOGANY, 4)(tx)

    # 4 brass ball feet flush on y=0
    for fx in (3.6, 11.4):
        for fz in (4.6, 10.4):
            b.box((fx, 0, fz), (fx + 1.0, 0.7, fz + 1.0), _metal(BRASS, 4), skip=('up',))

    if not active:
        b.box((3.4, 0.7, 4.4), (12.6, 4.6, 11.6), box_outer, skip=('up',))
        b.box((3.2, 4.6, 4.2), (12.8, 6.2, 11.8), lid_paint)
        b.box((4.2, 6.2, 5.2), (11.8, 6.7, 10.8), lid_panel, skip=('down',))
        # Front brass clasp
        b.box((7.1, 3.4, 4.1), (8.9, 4.6, 4.4), _metal(BRASS, 5), skip=('south', 'up'))
        b.box((7.1, 4.6, 3.95), (8.9, 5.4, 4.2), _metal(GOLD, 5), skip=('south',))
    else:
        # Hollow box interior with crimson velvet & brass musical mechanism!
        b.box((3.4, 0.7, 4.4), (12.6, 2.2, 11.6), {'up': _velvet(CRIMSON), 'all': box_outer})
        b.box((3.4, 2.2, 4.4), (12.6, 4.6, 5.2), box_outer, skip=('down',))
        b.box((3.4, 2.2, 10.8), (12.6, 4.6, 11.6), box_outer, skip=('down',))
        b.box((3.4, 2.2, 5.2), (4.2, 4.6, 10.8), box_outer, skip=('down', 'north', 'south'))
        b.box((11.8, 2.2, 5.2), (12.6, 4.6, 10.8), box_outer, skip=('down', 'north', 'south'))
        b.box((7.1, 3.4, 4.1), (8.9, 4.6, 4.4), _metal(BRASS, 5), skip=('south',))

        # Crimson velvet left pillow
        b.box((4.4, 2.2, 5.4), (7.4, 3.2, 10.6), _velvet(CRIMSON), skip=('down',))
        # Gleaming brass musical bedplate, pinned cylinder & comb
        b.box((7.6, 2.2, 5.6), (11.6, 2.8, 10.4), _metal(BRASS, 4), skip=('down',))
        b.box((8.2, 2.8, 6.2), (11.2, 4.1, 7.6),
              lambda tx: GOLD[2] if ((tx.i + tx.j) % 2 == 0 and tx.face in ('up', 'north', 'south')) else GOLD[5],
              skip=('down',))
        b.box((8.0, 2.8, 8.0), (11.4, 3.4, 10.0),
              lambda tx: CHROME[5] if (tx.face == 'up' and tx.i % 2 == 0) else CHROME[3],
              skip=('down',))

        # Lid hinged open at back edge (z=11.6, y=4.6), +105 deg lifts north (-z) up!
        lid = b.part('lid', ('x', 105, (8.0, 4.6, 11.6)))
        b.box((3.2, 4.6, 4.2), (12.8, 6.2, 11.8), lid_paint, part=lid)
        b.box((4.2, 6.2, 5.2), (11.8, 6.7, 10.8), lid_panel, skip=('down',), part=lid)
    return b


def block_vintage_radio(active: bool = False) -> Block:
    b = Block(_path('vintage_radio', active))

    def chassis_paint(tx: Tx) -> Colour:
        if tx.face == 'north':
            # Speaker grille on west (left when facing north -> higher i on north face!)
            # Note: on north face, x = x1 - (i + 0.5), so low x (west) is HIGH i!
            if tx.x < 7.8 and 1.4 <= tx.y <= 7.2:
                return P.CHARCOAL[1] if (int(tx.y * 2) % 2 == 0) else P.CHARCOAL[3]
            if tx.edge == 0:
                return P.OLIVE[2]
        idx = 3 + _face_step(tx.face)
        return P.OLIVE[idx]

    def dial_paint(tx: Tx) -> Colour:
        if tx.face == 'north':
            if tx.i == 2:
                return CRIMSON[4]  # red tuning needle
            if tx.j == 1 and tx.i % 2 == 0:
                return AMBER[1] if active else P.CHARCOAL[2]
            return AMBER[4] if active else AMBER[1]
        return P.CHARCOAL[2]

    # Rubber feet flush on y=0
    for fx in (2.8, 11.8):
        for fz in (5.4, 9.2):
            b.box((fx, 0, fz), (fx + 1.4, 0.5, fz + 1.4), _metal(P.CHARCOAL, 1), skip=('up',))

    # Olive rugged metal chassis
    b.box((2.4, 0.5, 5.0), (13.6, 8.2, 11.0), chassis_paint)

    # Frequency dial window (glows warm amber when active)
    b.box((8.4, 4.8, 4.75), (12.8, 7.2, 5.0), dial_paint, skip=('south',), lit=active)
    # Indicator lamp
    b.box((8.4, 3.8, 4.8), (9.0, 4.4, 5.0), _solid(AMBER[5] if active else P.CHARCOAL[2]), skip=('south',), lit=active)
    # Two brass tuning knobs
    b.box((8.8, 1.8, 4.2), (10.2, 3.2, 5.0), _metal(BRASS, 4), skip=('south',))
    b.box((11.2, 1.8, 4.2), (12.6, 3.2, 5.0), _metal(BRASS, 4), skip=('south',))

    # Top carry handle
    b.box((4.0, 8.2, 7.5), (4.8, 9.4, 8.5), _metal(P.CHARCOAL, 2), skip=('down', 'up'))
    b.box((11.2, 8.2, 7.5), (12.0, 9.4, 8.5), _metal(P.CHARCOAL, 2), skip=('down', 'up'))
    b.box((4.0, 9.4, 7.4), (12.0, 10.2, 8.6), _wood(P.LEATHER, 3))

    # Angled telescopic chrome antenna
    ant = b.part('ant', ('z', -18, (12.6, 8.2, 9.8)))
    b.box((12.1, 8.2, 9.3), (13.1, 9.0, 10.3), _metal(CHROME, 3), skip=('down',), part=ant)
    b.box((12.4, 9.0, 9.6), (12.8, 12.6, 10.0), _metal(CHROME, 5), skip=('down', 'up'), part=ant)
    b.box((12.48, 12.6, 9.68), (12.72, 15.2, 9.92), _metal(CHROME, 6), skip=('down', 'up'), part=ant)
    b.box((12.3, 15.2, 9.5), (12.9, 15.8, 10.1), _metal(CHROME, 6), part=ant)
    return b


def block_gold_commemorative_coin(active: bool = False) -> Block:
    b = Block(_path('gold_commemorative_coin', False))

    def coin_face(tx: Tx) -> Colour:
        if tx.face in ('north', 'south'):
            cx, cy = (tx.w - 1) / 2, (tx.h - 1) / 2
            d = math.hypot(tx.i - cx, tx.j - cy)
            if d < 1.15:
                return GOLD[6]  # raised central emblem
            if 1.15 <= d < 2.2:
                return GOLD[4] if (tx.i + tx.j) % 2 == 0 else GOLD[5]
            if tx.edge == 0:
                return GOLD[6] if (tx.i == 0 or tx.j == 0) else GOLD[3]
            return GOLD[5]
        # Reeded edge
        return GOLD[4 if (tx.i + tx.j) % 2 == 0 else 2]

    # Mahogany & crimson velvet presentation stand flush on y=0
    b.box((4.0, 0, 5.4), (12.0, 1.4, 10.6), _wood(MAHOGANY, 3))
    b.box((4.5, 1.4, 5.9), (11.5, 2.3, 7.2), _velvet(CRIMSON), skip=('down',))
    b.box((4.5, 1.4, 8.8), (11.5, 2.3, 10.1), _velvet(CRIMSON), skip=('down',))
    b.box((4.5, 1.4, 7.2), (11.5, 1.8, 8.8), _velvet(CRIMSON), skip=('down', 'north', 'south'))

    # Thick gleaming pure-gold medallion standing slightly tilted back in slot
    coin = b.part('coin', ('x', 12, (8.0, 2.2, 8.0)))
    b.box((4.8, 2.8, 7.3), (11.2, 9.2, 8.7), coin_face, part=coin)
    b.box((5.8, 9.2, 7.45), (10.2, 10.0, 8.55), _metal(GOLD, 5), skip=('down',), part=coin)
    b.box((5.8, 2.0, 7.45), (10.2, 2.8, 8.55), _metal(GOLD, 4), skip=('up',), part=coin)
    b.box((4.0, 3.8, 7.45), (4.8, 8.2, 8.55), _metal(GOLD, 5), skip=('east',), part=coin)
    b.box((11.2, 3.8, 7.45), (12.0, 8.2, 8.55), _metal(GOLD, 4), skip=('west',), part=coin)
    return b


def block_divination_orb(active: bool = False) -> Block:
    b = Block(_path('divination_orb', active))

    # Ornate brass pedestal flush on y=0
    b.box((4.6, 0, 4.6), (11.4, 1.0, 11.4), _metal(BRASS, 3))
    b.box((6.0, 1.0, 6.0), (10.0, 2.6, 10.0), _metal(BRASS, 4), skip=('down', 'up'))
    b.box((5.2, 2.6, 5.2), (10.8, 3.6, 10.8), _metal(BRASS, 5), skip=('down',))

    # 4 brass claws rotated 45 deg so they cradle the corners cleanly without overlapping sphere caps
    claws = b.part('claws', ('y', 45, (8.0, 5.0, 8.0)))
    b.box((7.4, 3.5, 4.4), (8.6, 6.8, 5.1), _metal(BRASS, 5), part=claws)
    b.box((7.4, 3.5, 10.9), (8.6, 6.8, 11.6), _metal(BRASS, 4), part=claws)
    b.box((4.4, 3.5, 7.4), (5.1, 6.8, 8.6), _metal(BRASS, 5), part=claws)
    b.box((10.9, 3.5, 7.4), (11.6, 6.8, 8.6), _metal(BRASS, 4), part=claws)

    def obsidian_paint(tx: Tx) -> Colour:
        idx = 2 + _face_step(tx.face)
        if tx.face in ('north', 'west', 'up') and tx.i == 1 and tx.j == 1:
            return OBSIDIAN[6]  # specular glint
        if tx.edge == 0 and tx.i == 0:
            idx += 1
        return OBSIDIAN[idx]

    if not active:
        # Solid glossy dark obsidian sphere (polyhedral caps, non-overlapping)
        b.box((5.4, 4.6, 5.4), (10.6, 9.8, 10.6), obsidian_paint)
        b.box((6.2, 9.8, 6.2), (9.8, 10.6, 9.8), obsidian_paint, skip=('down',))
        b.box((6.2, 3.8, 6.2), (9.8, 4.6, 9.8), obsidian_paint, skip=('up',))
        b.box((6.2, 5.4, 4.6), (9.8, 9.0, 5.4), obsidian_paint, skip=('south',))
        b.box((6.2, 5.4, 10.6), (9.8, 9.0, 11.4), obsidian_paint, skip=('north',))
        b.box((4.6, 5.4, 6.2), (5.4, 9.0, 9.8), obsidian_paint, skip=('east',))
        b.box((10.6, 5.4, 6.2), (11.4, 9.0, 9.8), obsidian_paint, skip=('west',))
    else:
        # Glowing swirling amethyst nebula core inside translucent dark-violet obsidian shell!
        def nebula(tx: Tx) -> Colour:
            return P.AMETHYST[7] if (tx.i + tx.j) % 3 == 0 else P.AMETHYST[5] if tx.edge > 0 else P.MANA[4]

        b.box((6.2, 5.4, 6.2), (9.8, 9.0, 9.8), nebula, lit=True)
        orb_glass = b.sheet('orb', layer='minecraft:translucent')
        og = _glass(OBSIDIAN, alpha=145, rim_alpha=210)
        b.box((5.4, 4.6, 5.4), (10.6, 9.8, 10.6), og, sheet=orb_glass)
        b.box((6.2, 9.8, 6.2), (9.8, 10.6, 9.8), og, skip=('down',), sheet=orb_glass)
        b.box((6.2, 3.8, 6.2), (9.8, 4.6, 9.8), og, skip=('up',), sheet=orb_glass)
        b.box((6.2, 5.4, 4.6), (9.8, 9.0, 5.4), og, skip=('south',), sheet=orb_glass)
        b.box((6.2, 5.4, 10.6), (9.8, 9.0, 11.4), og, skip=('north',), sheet=orb_glass)
        b.box((4.6, 5.4, 6.2), (5.4, 9.0, 9.8), og, skip=('east',), sheet=orb_glass)
        b.box((10.6, 5.4, 6.2), (11.4, 9.0, 9.8), og, skip=('west',), sheet=orb_glass)
    return b


def block_gilded_rooster(active: bool = False) -> Block:
    b = Block(_path('gilded_rooster', False))

    def wing_paint(tx: Tx) -> Colour:
        idx = 5 + _face_step(tx.face)
        if tx.face in ('west', 'east') and (tx.i + tx.j) % 2 == 0:
            idx -= 1  # engraved feathers
        return GOLD[idx]

    def head_paint(tx: Tx) -> Colour:
        if tx.face in ('west', 'east') and tx.i == 0 and tx.j == 0:
            return P.CHARCOAL[1]  # dark glint eye
        return GOLD[5 + _face_step(tx.face)]

    # Low dark mahogany plinth with brass trim flush on y=0
    b.box((4.2, 0, 3.8), (11.8, 1.4, 12.2), _wood(MAHOGANY, 3))
    b.box((4.8, 1.4, 4.4), (11.2, 2.0, 11.6), _metal(BRASS, 4), skip=('down',))

    # Gold feet & legs
    b.box((6.4, 2.0, 6.8), (7.4, 2.4, 8.6), _metal(GOLD, 4), skip=('down',))
    b.box((8.6, 2.0, 6.8), (9.6, 2.4, 8.6), _metal(GOLD, 4), skip=('down',))
    b.box((6.6, 2.4, 7.6), (7.2, 4.6, 8.2), _metal(GOLD, 4), skip=('down', 'up'))
    b.box((8.8, 2.4, 7.6), (9.4, 4.6, 8.2), _metal(GOLD, 4), skip=('down', 'up'))

    # Sculpted golden body, puffed chest & side wings
    b.box((5.8, 4.6, 5.6), (10.2, 8.4, 10.6), _metal(GOLD, 5))
    b.box((6.2, 5.2, 4.8), (9.8, 8.2, 5.6), _metal(GOLD, 5), skip=('south',))
    b.box((5.2, 5.2, 6.4), (5.8, 8.0, 10.0), wing_paint, skip=('east',))
    b.box((10.2, 5.2, 6.4), (10.8, 8.0, 10.0), wing_paint, skip=('west',))

    # Proud neck, head, sharp beak, red-gold wattle & 3-crest comb
    b.box((6.8, 8.4, 5.0), (9.2, 10.8, 7.2), _metal(GOLD, 5), skip=('down',))
    b.box((6.9, 10.8, 4.0), (9.1, 12.8, 6.4), head_paint, skip=('down',))
    b.box((7.5, 11.2, 2.8), (8.5, 12.0, 4.0), _metal(GOLD, 6), skip=('south',))
    b.box((7.5, 10.2, 3.6), (8.5, 11.2, 4.2), _metal(CRIMSON, 4))
    b.box((7.6, 12.8, 4.2), (8.4, 13.7, 5.0), _metal(CRIMSON, 4), skip=('down', 'south'))
    b.box((7.6, 12.8, 5.0), (8.4, 14.1, 5.8), _metal(CRIMSON, 4), skip=('down',))
    b.box((7.6, 12.8, 5.8), (8.4, 13.5, 6.4), _metal(CRIMSON, 3), skip=('down', 'north'))

    # Layered arched golden tail plumes sweeping gracefully back (+z)
    t1 = b.part('tail1', ('x', 22.5, (8.0, 8.4, 10.4)))
    b.box((7.4, 8.0, 10.2), (8.6, 12.4, 11.8), _metal(GOLD, 5), part=t1)
    b.box((7.5, 11.4, 11.8), (8.5, 12.6, 13.4), _metal(GOLD, 6), skip=('north',), part=t1)

    t2 = b.part('tail2', ('x', 35, (8.0, 7.6, 10.6)))
    b.box((6.8, 7.4, 10.4), (9.2, 11.2, 11.6), _metal(GOLD, 4), part=t2)
    return b


def block_silver_samovar(active: bool = False) -> Block:
    b = Block(_path('silver_samovar', False))

    def urn_belly(tx: Tx) -> Colour:
        idx = 5 + _face_step(tx.face)
        if tx.face in ('north', 'south', 'west', 'east') and tx.j == 1 and tx.i % 2 == 0:
            idx -= 2  # chased silver filigree band
        elif tx.face in ('north', 'west') and tx.i == 1:
            idx += 1
        return SILVER[idx]

    def gallery_paint(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'west', 'east') and tx.i % 2 == 1:
            return P.CHARCOAL[1]  # crown vent slots
        return SILVER[5 + _face_step(tx.face)]

    # 4 footed base legs & square plinth flush on y=0
    for fx in (4.4, 10.4):
        for fz in (4.4, 10.4):
            b.box((fx, 0, fz), (fx + 1.2, 0.8, fz + 1.2), _metal(SILVER, 4), skip=('up',))
    b.box((4.6, 0.8, 4.6), (11.4, 1.8, 11.4), _metal(SILVER, 4))
    b.box((6.4, 1.8, 6.4), (9.6, 3.6, 9.6), _metal(SILVER, 4), skip=('down', 'up'))

    # Stepped tall silver urn body, crown & finial
    b.box((5.4, 3.6, 5.4), (10.6, 5.4, 10.6), _metal(SILVER, 4), skip=('down', 'up'))
    b.box((4.8, 5.4, 4.8), (11.2, 9.8, 11.2), urn_belly)
    b.box((5.5, 9.8, 5.5), (10.5, 11.2, 10.5), _metal(SILVER, 5), skip=('down',))
    b.box((6.2, 11.2, 6.2), (9.8, 12.4, 9.8), gallery_paint, skip=('down',))
    b.box((6.6, 12.4, 6.6), (9.4, 13.4, 9.4), _metal(SILVER, 5), skip=('down',))
    b.box((7.4, 13.4, 7.4), (8.6, 14.6, 8.6), _metal(SILVER, 6), skip=('down',))

    # Twin curved loop handles (west & east, non-overlapping bars)
    b.box((3.0, 8.8, 7.4), (4.8, 9.5, 8.6), _metal(SILVER, 5), skip=('east',))
    b.box((3.0, 6.2, 7.4), (3.7, 8.8, 8.6), _metal(SILVER, 4), skip=('up', 'down'))
    b.box((3.0, 5.5, 7.4), (4.8, 6.2, 8.6), _metal(SILVER, 4), skip=('east',))

    b.box((11.2, 8.8, 7.4), (13.0, 9.5, 8.6), _metal(SILVER, 4), skip=('west',))
    b.box((12.3, 6.2, 7.4), (13.0, 8.8, 8.6), _metal(SILVER, 4), skip=('up', 'down'))
    b.box((11.2, 5.5, 7.4), (13.0, 6.2, 8.6), _metal(SILVER, 3), skip=('west',))

    # Tiny brass spigot & turn key on north face
    b.box((7.3, 5.6, 4.2), (8.7, 6.8, 4.8), _metal(BRASS, 4), skip=('south',))
    b.box((7.6, 5.8, 3.0), (8.4, 6.4, 4.2), _metal(BRASS, 5), skip=('south',))
    b.box((7.6, 5.0, 3.0), (8.4, 5.8, 3.6), _metal(BRASS, 4), skip=('up',))
    b.box((7.7, 6.4, 3.3), (8.3, 7.1, 3.9), _metal(BRASS, 5), skip=('down', 'up'))
    b.box((6.9, 7.1, 3.4), (9.1, 7.6, 3.8), _metal(GOLD, 5))
    return b


def block_ark_snowglobe(active: bool = False) -> Block:
    b = Block(_path('ark_snowglobe', False))
    glass = b.sheet('glass', layer='minecraft:translucent')

    def base_paint(tx: Tx) -> Colour:
        if tx.face == 'north' and 3 <= tx.i <= 5 and tx.j == 0:
            return GOLD[5]  # gold plaque
        return _wood(MAHOGANY, 3)(tx)

    # Dark mahogany circular-stepped base flush on y=0
    b.box((3.8, 0, 3.8), (12.2, 1.4, 12.2), base_paint)
    b.box((4.4, 1.4, 4.4), (11.6, 2.8, 11.6), _wood(MAHOGANY, 4), skip=('down',))
    # Snow bed inside dome
    b.box((5.0, 2.8, 5.0), (11.0, 3.5, 11.0), _metal(FROST, 6, bevel=False), skip=('down',))

    # Miniature Floating Ark silhouette suspended inside!
    b.box((5.6, 6.2, 7.0), (10.4, 7.3, 9.0), _metal(P.COPPER, 5))
    b.box((4.9, 6.5, 7.3), (5.6, 7.4, 8.7), _metal(P.COPPER, 6), skip=('east',))
    b.box((10.4, 6.5, 7.2), (11.0, 7.6, 8.8), _metal(P.COPPER, 4), skip=('west',))
    b.box((6.4, 7.3, 7.3), (9.6, 8.4, 8.7), _metal(IVORY, 5), skip=('down',))
    b.box((7.4, 8.4, 7.6), (8.6, 9.4, 8.4), _metal(IVORY, 6), skip=('down',))
    # Side thruster wing fins
    b.box((7.0, 6.6, 6.2), (8.8, 7.1, 7.0), _metal(P.COPPER, 5), skip=('south',))
    b.box((7.0, 6.6, 9.0), (8.8, 7.1, 9.8), _metal(P.COPPER, 4), skip=('north',))
    # Glowing mana spell core slung beneath hull
    b.box((7.4, 5.1, 7.4), (8.6, 6.1, 8.6), _solid(P.MANA[5]), lit=True)

    # Suspended snowflakes inside dome
    for sx, sy, sz in ((5.8, 9.2, 6.4), (9.6, 8.8, 9.2), (6.2, 4.4, 9.4), (9.4, 4.8, 6.0)):
        b.box((sx, sy, sz), (sx + 0.45, sy + 0.45, sz + 0.45), _solid(FROST[6]), lit=True)

    # Translucent crystal dome
    gp = _glass(FROST, alpha=86, rim_alpha=178)
    b.box((4.2, 2.8, 4.2), (11.8, 10.6, 11.8), gp, skip=('down',), sheet=glass)
    b.box((5.2, 10.6, 5.2), (10.8, 11.7, 10.8), gp, skip=('down',), sheet=glass)
    return b


def block_brass_astrolabe(active: bool = False) -> Block:
    b = Block(_path('brass_astrolabe', False))

    def ring_paint(tx: Tx) -> Colour:
        idx = 5 + _face_step(tx.face)
        if tx.i % 2 == 0 and tx.w >= 4:
            idx -= 1  # engraved degree graduations
        return BRASS[idx]

    def add_ring(part: str, r: float, thick: float, depth: float, cy: float) -> None:
        z0, z1 = 8.0 - depth / 2, 8.0 + depth / 2
        # Top & bottom full-width bars; left & right fit strictly between them (zero overlap!)
        b.box((8.0 - r, cy + r - thick, z0), (8.0 + r, cy + r, z1), ring_paint, part=part)
        b.box((8.0 - r, cy - r, z0), (8.0 + r, cy - r + thick, z1), ring_paint, part=part)
        b.box((8.0 - r, cy - r + thick, z0), (8.0 - r + thick, cy + r - thick, z1),
              ring_paint, skip=('up', 'down'), part=part)
        b.box((8.0 + r - thick, cy - r + thick, z0), (8.0 + r, cy + r - thick, z1),
              ring_paint, skip=('up', 'down'), part=part)

    # Turned brass stand flush on y=0
    b.box((4.8, 0, 4.8), (11.2, 1.0, 11.2), _metal(BRASS, 3))
    b.box((7.0, 1.0, 7.0), (9.0, 3.2, 9.0), _metal(BRASS, 4), skip=('down', 'up'))
    b.box((6.4, 3.2, 7.4), (9.6, 3.9, 8.6), _metal(BRASS, 5), skip=('down',))

    cy = 8.6
    # Three nested tilted brass celestial rings
    r_out = b.part('ring_outer', ('y', 15, (8.0, cy, 8.0)))
    add_ring(r_out, 4.7, 0.75, 0.75, cy)

    r_mid = b.part('ring_mid', ('y', 65, (8.0, cy, 8.0)), ('x', 28, (8.0, cy, 8.0)))
    add_ring(r_mid, 3.7, 0.65, 0.65, cy)

    r_in = b.part('ring_inner', ('y', -40, (8.0, cy, 8.0)), ('z', 35, (8.0, cy, 8.0)))
    add_ring(r_in, 2.7, 0.55, 0.55, cy)

    # Central sighting alidade pointer & celestial core orb
    ptr = b.part('pointer', ('z', 35, (8.0, cy, 8.0)), ('y', 20, (8.0, cy, 8.0)))
    b.box((7.75, cy + 0.8, 7.75), (8.25, cy + 4.0, 8.25), _metal(GOLD, 5), skip=('down',), part=ptr)
    b.box((7.75, cy - 4.0, 7.75), (8.25, cy - 0.8, 8.25), _metal(GOLD, 5), skip=('up',), part=ptr)
    b.box((7.2, cy - 0.8, 7.2), (8.8, cy + 0.8, 8.8), _metal(GOLD, 6), part=ptr)
    return b


BLOCKS: dict[str, Callable[[bool], Block]] = {
    'chrome_lighter': block_chrome_lighter,
    'brass_spinner': block_brass_spinner,
    'windup_frog': block_windup_frog,
    'ivory_dice': block_ivory_dice,
    'storm_glass': block_storm_glass,
    'golden_pocket_watch': block_golden_pocket_watch,
    'arcane_puzzle_cube': block_arcane_puzzle_cube,
    'toy_revolver': block_toy_revolver,
    'velvet_music_box': block_velvet_music_box,
    'vintage_radio': block_vintage_radio,
    'gold_commemorative_coin': block_gold_commemorative_coin,
    'divination_orb': block_divination_orb,
    'gilded_rooster': block_gilded_rooster,
    'silver_samovar': block_silver_samovar,
    'ark_snowglobe': block_ark_snowglobe,
    'brass_astrolabe': block_brass_astrolabe,
}


# =======================================================================================================================
# SELF TEST
# =======================================================================================================================

def self_test() -> None:
    assert set(ICONS) == set(COLLECTIBLE_IDS), 'ICONS keys mismatch'
    assert set(BLOCKS) == set(COLLECTIBLE_IDS), 'BLOCKS keys mismatch'
    assert HAS_ACTIVE.issubset(set(COLLECTIBLE_IDS)), 'HAS_ACTIVE invalid'

    for name in COLLECTIBLE_IDS:
        # Validate 16x16 icon
        canvas = ICONS[name]()
        assert (canvas.w, canvas.h) == (16, 16), f'{name}: icon size {(canvas.w, canvas.h)}'
        opaque_count = sum(1 for y in range(16) for x in range(16) if canvas.opaque(x, y))
        assert opaque_count >= 40, f'{name}: icon too empty ({opaque_count} opaque px)'

        # Validate inactive (and active if applicable) 3D block models
        states = (False, True) if name in HAS_ACTIVE else (False,)
        for active in states:
            b = BLOCKS[name](active)
            expected_path = _path(name, active)
            assert b.path == expected_path, f'{name}({active}): path {b.path} != {expected_path}'
            model, textures, _ = b.build()
            assert textures, f'{name}({active}): no textures generated'
            for part_name, child in model.get('children', {'': model}).items():
                no_flicker(child['elements'])
            for sh_name, img in textures.items():
                assert img.width <= 128 and img.height <= 128, f'{name}({active}) sheet {sh_name} too large: {img.size}'
