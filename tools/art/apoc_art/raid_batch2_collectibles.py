"""apoc-raid Batch 2 collectibles (8 pop-culture & heirloom treasures): 16x16 GUI icons and high-detail 3D Block models.

Every collectible sits flush on y = 0, centered around x = 8, z = 8, with its front facing north (z = 0), and ships a
distinct ``_active`` block variant with glowing accents or kinetic transformation:

  the_world_console    "The World" 2009 PSP — piano-black handheld on cradle, 16:9 block-world LCD, silver UMD ring
  pachinko_machine     Neon Japanese Pachinko — tall mahogany/chrome parlor cabinet, 777 display, tulip pocket, steel balls
  heart_of_the_world   "Heart of the World" — carved emerald & agate miniature Grass Block jewel in crystal shell
  divergence_meter     Steins;Gate Nixie Clock — wide perforated gunmetal box topped by 8 glass Nixie tubes (1.048596)
  gilded_mantel_clock  Black Forest Mantel Clock — arched walnut & 24k gold case, Roman cream dial, swinging pendulum
  steel_plate_45       Type-45 Flat Steel Plate — dead-flat gunmetal armor plate, "45" stencil, hazard stripes, scratch
  neuralyzer_pen       MIB Neuralyzer Pen — mirror chrome wand in black cradle; emitter slides up with white-red flash
  bonfire_bonsai       Dark Souls Ash Bonfire — weathered stone tray, pale ash & skull pebbles, coiled iron sword
"""
from __future__ import annotations

import math
from typing import Callable

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import art, keys
from .palette import Ramp, ramp, rgb
from .px import Canvas, Colour, h01, mix

BATCH2_IDS: tuple[str, ...] = (
    'the_world_console',
    'pachinko_machine',
    'heart_of_the_world',
    'divergence_meter',
    'gilded_mantel_clock',
    'steel_plate_45',
    'neuralyzer_pen',
    'bonfire_bonsai',
)

HAS_ACTIVE: set[str] = set(BATCH2_IDS)

MODEL_NS = 'apoc_raid:block/collectible/'

# --- Palettes (dark -> light, hue-shifted) ------------------------------------------------------------------------------

PIANO_BLACK = ramp('piano_black', '#090a0e', '#11131a', '#1b1f29', '#282e3b', '#3a4252', '#525d70', '#77849c')
CHROME = ramp('chrome', '#222831', '#3b4554', '#5c6b7e', '#8697ab', '#b5c5d6', '#dde8f2', '#f8fcff')
GOLD = ramp('gold', '#452b08', '#704910', '#9e6c18', '#cc9424', '#edb938', '#fad868', '#fff0a8', '#fffce0')
BRASS = ramp('brass', '#38260f', '#5a4019', '#826127', '#a98439', '#caa453', '#e3c67d', '#f4e5b2')
MAHOGANY = ramp('mahogany', '#1b0b09', '#311410', '#4a1f18', '#662d22', '#843e2e', '#a45440', '#c27057')
WALNUT = ramp('walnut', '#170f0b', '#281a12', '#3d281c', '#543827', '#6e4b34', '#8a6246', '#a87d5d')
GUNMETAL = ramp('gunmetal', '#12151a', '#1e232b', '#2c333e', '#3d4654', '#525d6e', '#6d798c', '#919eb0')
OBSIDIAN = ramp('obsidian', '#0a0912', '#151224', '#231e3b', '#352e57', '#4d4478', '#6d629e')
CRIMSON = ramp('crimson', '#3d0810', '#70101e', '#a8182a', '#de2238', '#ff2e44', '#ff7885', '#ffd0d5')
NEON_PINK = ramp('neon_pink', '#420a2c', '#781350', '#b51d78', '#e8349e', '#ff64c0', '#ffa8dc', '#ffe0f4')
SKY_BLUE = ramp('sky_blue', '#0c2654', '#16458a', '#216bc2', '#359be8', '#68c8ff', '#aee6ff', '#e8f9ff')
EMERALD = ramp('emerald', '#082913', '#104a22', '#1a7534', '#28a84b', '#44d468', '#84f29c', '#cffcd8')
AGATE = ramp('agate', '#2e1608', '#4d2610', '#733c18', '#9c5624', '#c47838', '#e39e56', '#f7c988')
NIXIE_ORANGE = ramp('nixie_orange', '#4d1504', '#852808', '#c4450e', '#f56e18', '#ffa32e', '#ffd468', '#fff4b8')
HAZARD_YELLOW = ramp('hazard_yellow', '#523c06', '#8a650d', '#c79616', '#f2c424', '#ffe154', '#fff6a8')
CREAM = ramp('cream', '#595040', '#7d725d', '#a3977f', '#c7bca3', '#e3dac4', '#f4eedd', '#fcf9ef')
FLAME = ramp('flame', '#6b1806', '#b0340c', '#eb6212', '#ff9b24', '#ffd84d', '#fff6a8', '#ffffff')
FROST = ramp('frost', '#315264', '#517a8f', '#79a4b9', '#a6cce0', '#cfe9f7', '#edf8ff', '#ffffff')
ASH_PILE = ramp('ash_pile', '#1d1e22', '#32343a', '#4d5058', '#6d717a', '#92969e', '#b8bcc2', '#dcded9')
BONE = ramp('bone', '#575045', '#7a7162', '#9e9482', '#c2b8a5', '#ded6c5', '#f0eadc')


# --- Shared surface painters --------------------------------------------------------------------------------------------

def _model_path(name: str, active: bool) -> str:
    return MODEL_NS + name + ('_active' if active else '')


def _bevel(tx: Tx) -> int:
    """Top-left highlight, bottom-right shadow."""
    if tx.w < 3 and tx.h < 3:
        return 1 if tx.j == 0 and tx.h > 1 else 0
    if tx.j == 0 or tx.i == 0:
        return 1
    if tx.j == tx.h - 1 or tx.i == tx.w - 1:
        return -1
    return 0


def _face_step(face: str) -> int:
    return {'up': 1, 'north': 0, 'west': 0, 'east': -1, 'south': -1, 'down': -2}[face]


def _metal(col: Ramp, base: int, seed: str, noise: float = 0.07, bevel: bool = True, brushed: bool = False) -> Painter:
    def paint(tx: Tx) -> Colour:
        i = base + _face_step(tx.face) + (_bevel(tx) if bevel else 0)
        if brushed and tx.face in ('north', 'south', 'east', 'west'):
            if tx.i % 3 == 0:
                i += 1
            elif tx.i % 3 == 2:
                i -= 1
        q = h01('b2', seed, tx.face, tx.i, tx.j)
        if q < noise * 0.5:
            i += 1
        elif q > 1.0 - noise * 0.5:
            i -= 1
        return col[i]
    return paint


def _wood(col: Ramp, base: int, seed: str) -> Painter:
    def paint(tx: Tx) -> Colour:
        i = base + _face_step(tx.face) + (_bevel(tx) if tx.w >= 3 and tx.h >= 3 else 0)
        band = int(tx.y * 1.4 + tx.x * 0.35) if tx.face in ('north', 'south') else int(tx.x * 1.2 + tx.z * 0.5)
        if band % 3 == 0:
            i -= 1
        elif h01('b2w', seed, tx.face, tx.i // 2, tx.j) < 0.16:
            i += 1
        return col[i]
    return paint


def _gold(base: int = 4, seed: str = 'au', fluted: bool = False) -> Painter:
    def paint(tx: Tx) -> Colour:
        i = base + _bevel(tx)
        if tx.face == 'up':
            i += 1
        elif tx.face == 'down':
            i -= 2
        if fluted and tx.face in ('north', 'south', 'east', 'west') and tx.w >= 3:
            i += 1 if tx.i % 2 == 0 else -1
        q = h01('b2au', seed, tx.face, tx.i, tx.j)
        if q < 0.05:
            i += 1
        elif q > 0.94:
            i -= 1
        return GOLD[i]
    return paint


def _glass(col: Ramp = FROST, alpha: int = 72, rim_alpha: int = 165, sheen: bool = True) -> Painter:
    def paint(tx: Tx) -> Colour:
        is_rim = tx.edge == 0
        is_sheen = sheen and tx.face in ('north', 'west', 'up') and (
            (tx.w >= 4 and (tx.i + tx.j) in (2, 3)) or (tx.w < 4 and tx.i == 0 and tx.j <= max(1, tx.h - 2))
        )
        c = col[6] if is_sheen else col[5] if is_rim else col[4]
        a = min(225, rim_alpha + 20) if is_sheen else rim_alpha if is_rim else alpha
        return (c[0], c[1], c[2], a)
    return paint


def _solid(c: Colour) -> Painter:
    return lambda tx: c


# ========================================================================================================================
# 1. THE WORLD CONSOLE ("The World" 2009 PSP Handheld Console)
# ========================================================================================================================

def icon_the_world_console() -> Canvas:
    """Glossy piano-black 2009 PSP handheld with silver rim, block-world LCD, left D-pad, and colored △○×□ dots."""
    return art("""
................
................
................
..EE..........EE
.EFFGGGGGGGGGGFE
.Eed45555544dtce
.Eda44555544dqcb
.Edc44222344dobb
.Eda22222333dxcb
.Eedaa111333da1e
.Eecbbbbbbbbbbbe
.DCCCCCCCCCCCCCD
....bb....bb....
................
................
................
""", keys(
        PIANO_BLACK, CHROME, SKY_BLUE,
        **{
            '1': EMERALD[4],     # grass / green power LED
            '2': EMERALD[5],     # LCD grass top
            '3': ASH_PILE[4],    # LCD cobblestone
            '4': SKY_BLUE[4],    # LCD sky
            '5': SKY_BLUE[5],    # LCD bright sky / cloud
            't': EMERALD[5],     # △ green
            'o': CRIMSON[4],     # ○ red
            'q': NEON_PINK[4],   # □ pink
            'x': SKY_BLUE[3],    # × blue
        },
    ))


def block_the_world_console(active: bool = False) -> Block:
    b = Block(_model_path('the_world_console', active))
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    # --- Subtle matte-dark desk display cradle (flush on y = 0) ---
    cradle = _metal(PIANO_BLACK, 2, 'psp_cradle', noise=0.05)
    b.box((3.6, 0.0, 6.2), (12.4, 0.7, 10.6), cradle)
    # Front retaining lip & twin rear angled backrest posts
    b.box((4.4, 0.7, 6.2), (11.6, 1.35, 6.8), cradle, skip=('down',))
    b.box((4.5, 0.7, 9.4), (5.7, 3.6, 10.3), cradle, skip=('down',))
    b.box((10.3, 0.7, 9.4), (11.5, 3.6, 10.3), cradle, skip=('down',))

    # --- Tilted PSP console body (leans back +18 deg around X so LCD faces viewer cleanly) ---
    psp = b.part('psp', ('x', 18, (8.0, 1.5, 7.6)))

    def body_north(tx: Tx) -> Colour:
        # Glossy piano-black faceplate with crisp top-left sheen and lower function bar
        if tx.edge == 0:
            return CHROME[5 if tx.j == 0 else 3]  # subtle metallic front lip
        if tx.j == tx.h - 2 and 3 <= tx.i <= tx.w - 4:
            # Tiny HOME / volume / SELECT / START function strip
            return CHROME[4] if tx.i % 2 == 1 else PIANO_BLACK[1]
        # Subtle diagonal piano-lacquer sheen
        if (tx.i + tx.j) in (3, 4):
            return PIANO_BLACK[4]
        return PIANO_BLACK[2 if tx.j < 2 else 1]

    def body_south(tx: Tx) -> Colour:
        # Rear piano-black shell with iconic silver circular UMD ring!
        dx, dy = tx.x - 8.0, tx.y - 4.4
        r = math.hypot(dx, dy)
        if 1.45 <= r <= 2.25:
            return CHROME[6 if dy > 0 else 5 if dx < 0 else 4]
        if r < 1.45:
            if abs(dy) < 0.35 and abs(dx) < 0.9:
                return CHROME[5]  # central UMD logo bar
            return PIANO_BLACK[1 if r < 1.0 else 0]
        if tx.edge == 0:
            return PIANO_BLACK[3 if tx.j == 0 else 1]
        return PIANO_BLACK[2 if abs(tx.x - 8.0) > 4.2 else 1]

    # Central piano-black chassis (x: 1.8..14.2, y: 1.4..7.4, z: 6.8..8.5)
    b.box(
        (1.8, 1.4, 6.8), (14.2, 7.4, 8.5),
        {
            'north': body_north,
            'south': body_south,
            'up': _metal(PIANO_BLACK, 2, 'psp_top'),
            'down': _metal(PIANO_BLACK, 1, 'psp_bot'),
            'west': _metal(PIANO_BLACK, 2, 'psp_w'),
            'east': _metal(PIANO_BLACK, 2, 'psp_e'),
        },
        part=psp,
    )

    # Rounded stepped PSP left & right side grips (zero overlap with main chassis)
    grip = _metal(PIANO_BLACK, 2, 'psp_grip')
    b.box((1.1, 2.0, 6.95), (1.8, 6.8, 8.35), grip, skip=('east',), part=psp)
    b.box((14.2, 2.0, 6.95), (14.9, 6.8, 8.35), grip, skip=('west',), part=psp)

    # Silver metallic trim ring wrapping top, bottom, and curved side edges
    silver_rim = _metal(CHROME, 5, 'psp_trim', bevel=False)
    b.box((1.8, 7.4, 7.25), (14.2, 7.62, 8.05), silver_rim, skip=('down',), part=psp)
    b.box((1.8, 1.18, 7.25), (14.2, 1.4, 8.05), silver_rim, skip=('up',), part=psp)
    b.box((0.92, 2.2, 7.25), (1.1, 6.6, 8.05), silver_rim, skip=('east',), part=psp)
    b.box((14.9, 2.2, 7.25), (15.08, 6.6, 8.05), silver_rim, skip=('west',), part=psp)

    # Clear translucent L/R shoulder triggers on upper-left (east) and upper-right (west)
    trigger_glass = _glass(FROST, alpha=110, rim_alpha=195)
    b.box((1.7, 7.62, 7.05), (4.2, 8.02, 8.15), trigger_glass, skip=('down',), sheet=glass_sh, part=psp)
    b.box((11.8, 7.62, 7.05), (14.3, 8.02, 8.15), trigger_glass, skip=('down',), sheet=glass_sh, part=psp)

    # --- Bright 16:9 widescreen LCD displaying green grass block, grey cobblestone, and cyan-blue sky ---
    # 8 texels wide (i=0..7) x 5 texels tall (j=0..4)
    def lcd_scene(tx: Tx) -> Colour:
        if tx.face != 'north':
            return PIANO_BLACK[1]
        boost = 1 if active else 0
        # Top 2 rows: bright cyan-blue sky with tiny white cloud & warm sun
        if tx.j == 0:
            if tx.i in (1, 2):
                return CHROME[6] if active else CHROME[4]  # fluffy cloud
            if tx.i == 6:
                return GOLD[7 if active else 4]  # tiny pixel sun
            return SKY_BLUE[4 + boost]
        if tx.j == 1:
            if tx.i == 2:
                return CHROME[5 if active else 4]  # lower cloud puff
            return SKY_BLUE[3 + boost]
        # Row 2: miniature green grass block top (left half) + cobblestone horizon (right half)
        if tx.j == 2:
            if 1 <= tx.i <= 4:
                return EMERALD[5 + boost if tx.i in (1, 2) else 4 + boost]
            if tx.i in (5, 6):
                return ASH_PILE[5 if active else 3]
            return SKY_BLUE[2 + boost]
        # Rows 3..4: grassy dirt block fringe + brown dirt + speckled grey cobblestone
        if tx.j == 3:
            if tx.i in (1, 3):
                return EMERALD[4 + boost]
            if tx.i in (2, 4):
                return AGATE[4 + boost]
            if tx.i in (5, 6, 7):
                return ASH_PILE[4 if (tx.i + tx.j) % 2 == 0 else 2]
            return AGATE[3 + boost]
        if tx.i <= 4:
            return AGATE[3 + boost if tx.i % 2 == 0 else 2 + boost]
        return ASH_PILE[3 if tx.i % 2 == 0 else 5]

    b.box((4.0, 2.35, 6.72), (12.0, 6.85, 6.8), lcd_scene, skip=('south',), lit=active, part=psp)

    # --- Viewer's LEFT controls (East side: x = 12.1..14.1): D-pad + analog nub ---
    dpad = _metal(PIANO_BLACK, 3, 'dpad')
    b.box((12.95, 4.35, 6.48), (13.45, 5.95, 6.8), dpad, skip=('south',), part=psp)
    b.box((12.40, 4.90, 6.48), (12.95, 5.40, 6.8), dpad, skip=('south', 'east'), part=psp)
    b.box((13.45, 4.90, 6.48), (14.00, 5.40, 6.8), dpad, skip=('south', 'west'), part=psp)
    # Textured analog nub below D-pad
    b.box((12.80, 2.65, 6.48), (13.65, 3.50, 6.8), _metal(GUNMETAL, 3, 'analog_nub'), skip=('south',), part=psp)

    # --- Viewer's RIGHT controls (West side: x = 1.9..3.9): △ ○ × □ colored action buttons ---
    def _btn(col: Ramp) -> Painter:
        return lambda tx: col[5 if active else 4] if tx.face == 'north' else PIANO_BLACK[3]

    # △ green (top), ○ red (viewer's right = west/small x), × blue (bottom), □ pink (viewer's left = east/larger x)
    b.box((2.58, 5.55, 6.48), (3.12, 6.08, 6.8), _btn(EMERALD), skip=('south',), lit=active, part=psp)
    b.box((1.95, 4.90, 6.48), (2.49, 5.43, 6.8), _btn(CRIMSON), skip=('south',), lit=active, part=psp)
    b.box((2.58, 4.25, 6.48), (3.12, 4.78, 6.8), _btn(SKY_BLUE), skip=('south',), lit=active, part=psp)
    b.box((3.21, 4.90, 6.48), (3.75, 5.43, 6.8), _btn(NEON_PINK), skip=('south',), lit=active, part=psp)

    # Green Power LED indicator on lower-right edge (lights bright emerald when active)
    pwr_led = _solid(EMERALD[6] if active else EMERALD[1])
    b.box((1.95, 2.55, 6.55), (2.42, 3.20, 6.8), pwr_led, skip=('south',), lit=active, part=psp)

    return b


# ========================================================================================================================
# 2. PACHINKO MACHINE (Neon Japanese Pachinko Parlor Cabinet)
# ========================================================================================================================

def icon_pachinko_machine() -> Canvas:
    """Tall mahogany & chrome Japanese pachinko cabinet with neon blue/pink playfield, 777 display, tulip & ball tray."""
    return art("""
................
...GFFFFFFFFG...
..GFppppppppFG..
..Ge44555544eG..
..Ge4p5p5p54eG..
..Ge4r4r4r44eG..
..Ge4y4y4y44eG..
..Ge4p4444p4eG..
..Ge44r33r44eG..
..Ge444rr444eG..
..GeddddddddeG..
..GFFFFFFFFFFG..
..GeFEGFEGkkcG..
..GecdddddKKbG..
...cccccccccb...
................
""", keys(
        MAHOGANY, CHROME, SKY_BLUE,
        p=NEON_PINK[4],
        r=CRIMSON[4],
        y=GOLD[5],
        k=PIANO_BLACK[1],
        K=PIANO_BLACK[3],
    ))


def block_pachinko_machine(active: bool = False) -> Block:
    b = Block(_model_path('pachinko_machine', active))
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    mhg = _wood(MAHOGANY, 3, 'pach_wood')
    chr_m = _metal(CHROME, 4, 'pach_chr', brushed=True)

    # --- Lower mahogany base plinth (x: 2..14, z: 4.5..13.0, y: 0..4.5, flush on y = 0) ---
    b.box((2.2, 0.0, 4.6), (13.8, 4.5, 12.8), mhg)

    # Chrome steel-ball catcher tray (viewer's left to center: x: 4.4..13.2)
    b.box((4.4, 1.3, 4.0), (13.2, 2.4, 4.6), chr_m, skip=('south',))
    # Tiny gleaming silver pachinko steel balls resting inside the tray
    def ball_tray(tx: Tx) -> Colour:
        if tx.face in ('up', 'north'):
            return CHROME[6] if (tx.i + tx.j) % 2 == 0 else CHROME[3]
        return CHROME[2]

    b.box((4.7, 2.4, 4.1), (12.9, 2.85, 4.6), ball_tray, skip=('down', 'south'))

    # Bottom-right black & chrome rotary launch knob (viewer's right = West, small x: 2.5..4.1)
    b.box((2.45, 1.05, 4.25), (4.15, 2.75, 4.6), _metal(CHROME, 5, 'knob_bezel'), skip=('south',))
    b.box((2.75, 1.35, 3.75), (3.85, 2.45, 4.25), _metal(PIANO_BLACK, 2, 'launch_knob'), skip=('south',))
    b.box((3.0, 1.6, 3.60), (3.6, 2.2, 3.75), _metal(CHROME, 6, 'knob_cap'), skip=('south',))

    # --- Rear cabinet housing & vibrant neon blue/pink playfield (y: 4.5..16.5, z: 6.2..12.8) ---
    def playfield_north(tx: Tx) -> Colour:
        # Vibrant radial/striped electric blue & neon pink parlor playfield studded with golden brass pin dots
        cx, cy = 8.0, 10.6
        dx, dy = tx.x - cx, tx.y - cy
        r = math.hypot(dx, dy)
        # Golden brass pachinko nails arranged cleanly on an alternating peg lattice
        if 1 <= tx.i <= tx.w - 2 and 1 <= tx.j <= tx.h - 2:
            if (tx.i % 2 == 1 and tx.j % 2 == 1) and (r > 2.2 or dy < -1.8):
                return GOLD[6 if active else 5]
        # Vibrant diagonal neon pink & sky-blue sunburst stripes
        stripe = int((tx.i * 0.7 + tx.j * 0.5)) % 3
        if stripe == 0:
            return NEON_PINK[4 if active else 3]
        if stripe == 1:
            return SKY_BLUE[4 if active else 3]
        return SKY_BLUE[2 if r > 3.5 else 5]

    b.box(
        (2.2, 4.5, 6.2), (13.8, 16.5, 12.8),
        {'north': playfield_north, 'all': mhg},
        skip=('down', 'up'),
    )

    # --- Mahogany & chrome outer display frame (z: 4.5..6.2, non-overlapping rails) ---
    b.box((12.6, 4.5, 4.5), (13.8, 16.5, 6.2), mhg, skip=('down', 'up', 'south'))  # viewer's left rail
    b.box((2.2, 4.5, 4.5), (3.4, 16.5, 6.2), mhg, skip=('down', 'up', 'south'))   # viewer's right rail
    b.box((3.4, 4.5, 4.5), (12.6, 5.2, 6.2), chr_m, skip=('down', 'south'))       # lower chrome bezel sill

    # Tall arched/stepped top parlor marquee crown (y: 16.5..18.0!)
    b.box((2.0, 16.5, 4.3), (14.0, 17.6, 13.0), mhg)
    b.box((3.2, 17.6, 4.6), (12.8, 18.0, 12.5), chr_m, skip=('down',))

    # --- Central digital "777" LED display inside the playfield ---
    # Chrome/gold ornate bezel frame around the 777 screen
    b.box((3.6, 9.9, 5.82), (12.4, 14.5, 6.2), _gold(5, 'pach_777_frame'), skip=('south',))

    # 8x5 crisp pixel "777" digital readout on pitch-black LED glass (j=0 and j=4 dark margin, j=1..3 glowing "777"!)
    def display_777(tx: Tx) -> Colour:
        if tx.face != 'north':
            return PIANO_BLACK[0]
        is_seven = False
        for col0 in (0, 3, 6):
            if tx.j == 1 and tx.i in (col0, col0 + 1):
                is_seven = True
            elif tx.j == 2 and tx.i == col0 + 1:
                is_seven = True
            elif tx.j == 3 and tx.i == col0:
                is_seven = True
        if is_seven:
            if active:
                return GOLD[7] if tx.j == 1 else CRIMSON[5] if tx.j == 2 else GOLD[6]
            return CRIMSON[4] if tx.j <= 2 else GOLD[4]
        return PIANO_BLACK[0]

    b.box((4.0, 10.2, 5.62), (12.0, 14.3, 5.82), display_777, skip=('south',), lit=active)

    # --- Red tulip pocket ("Chulip") below the 777 display ---
    b.box((7.2, 5.8, 5.65), (8.8, 7.6, 6.2), _metal(PIANO_BLACK, 1, 'tulip_well'), skip=('south',))
    tulip_red = _metal(CRIMSON, 4 if active else 3, 'tulip_petal')
    b.box((6.3, 6.3, 5.45), (7.2, 8.2, 6.2), tulip_red, skip=('south', 'east'), lit=active)
    b.box((8.8, 6.3, 5.45), (9.7, 8.2, 6.2), tulip_red, skip=('south', 'west'), lit=active)
    b.box((7.2, 5.4, 5.50), (8.8, 5.8, 6.2), _gold(5, 'tulip_rim'), skip=('south', 'up'))

    # Brass bumper pins flanking the tulip
    pin_paint = _gold(6, 'pach_pin')
    for px, py in ((4.8, 8.6), (10.8, 8.6), (5.2, 6.6), (10.4, 6.6)):
        b.box((px, py, 5.65), (px + 0.45, py + 0.45, 6.2), pin_paint, skip=('south',))

    # --- Translucent glass front window (cleanly in front of playfield, recessed inside outer rails) ---
    b.box((3.4, 5.2, 4.78), (12.6, 16.5, 5.02), _glass(FROST, alpha=56, rim_alpha=155), skip=('down', 'up'), sheet=glass_sh)

    # --- Neon frame LED strips (flash bright neon magenta & gold when active!) ---
    def side_leds(tx: Tx) -> Colour:
        if not active:
            return NEON_PINK[1] if tx.j % 2 == 0 else GOLD[2]
        return NEON_PINK[5] if tx.j % 2 == 0 else GOLD[6]

    def top_marquee(tx: Tx) -> Colour:
        if tx.face != 'north':
            return CHROME[4]
        if not active:
            return NEON_PINK[2] if tx.i % 2 == 0 else SKY_BLUE[3]
        return GOLD[7] if tx.i % 3 == 0 else NEON_PINK[5] if tx.i % 3 == 1 else CRIMSON[5]

    b.box((2.4, 5.2, 4.36), (3.1, 16.2, 4.5), side_leds, skip=('south',), lit=active)
    b.box((12.9, 5.2, 4.36), (13.6, 16.2, 4.5), side_leds, skip=('south',), lit=active)
    b.box((2.8, 16.7, 4.16), (13.2, 17.45, 4.3), top_marquee, skip=('south',), lit=active)

    return b


# ========================================================================================================================
# 3. HEART OF THE WORLD ("Heart of the World" — Carved Emerald & Agate Miniature Grass Block Jewel)
# ========================================================================================================================

def icon_heart_of_the_world() -> Canvas:
    """Carved vivid emerald & banded amber-agate miniature Grass Block jewel in a crystal shell on an obsidian-gold base."""
    return art("""
................
.......s........
.....g454g......
...g4565445g....
..g455445544g...
..g345434543g...
..g33m33m33mg...
..gmmnMmnMmnmg..
..gnMMmmMMmmng..
..gmmnMmnMmnmg..
..FgmnMmmnMmgF..
...FGGFFFFGF....
....dcddddcb....
...dcFFGGFFcb...
..bbbaaaaaabbb..
................
""", keys(
        OBSIDIAN, GOLD, EMERALD,
        g=FROST[5],
        s=GOLD[7],
        m=AGATE[2],
        n=AGATE[4],
        M=AGATE[5],
        **{'3': EMERALD[3], '4': EMERALD[4], '5': EMERALD[5], '6': EMERALD[6]},
    ))


def block_heart_of_the_world(active: bool = False) -> Block:
    b = Block(_model_path('heart_of_the_world', active))
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    # --- Dark obsidian & 24k gold filigree pedestal (flush on y = 0..2.85) ---
    def obs_base(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'east', 'west'):
            if tx.i in (0, tx.w - 1):
                return GOLD[5 if tx.j == 0 else 4]
            if tx.j == 0:
                return GOLD[4]
        elif tx.face == 'up' and tx.edge == 1:
            return GOLD[5]
        return OBSIDIAN[3 + _bevel(tx)]

    b.box((3.2, 0.0, 3.2), (12.8, 1.0, 12.8), obs_base)
    b.box((4.2, 1.0, 4.2), (11.8, 2.2, 11.8), _metal(OBSIDIAN, 2, 'heart_riser'), skip=('down',))
    b.box((4.6, 2.2, 4.6), (11.4, 2.85, 11.4), _gold(5, 'heart_collar', fluted=True), skip=('down',))

    # Four ornate 24k gold claw prongs rising outside the crystal shell to cradle the jewel
    claw = _gold(5, 'heart_claw')
    for cx in (4.15, 11.30):
        for cz in (4.15, 11.30):
            b.box((cx, 2.35, cz), (cx + 0.55, 5.1, cz + 0.55), claw, skip=('down',))

    # --- Carved miniature Grass Block jewel (x,z in 5..11, y in 3..9 -> crisp 6x6x6 faces) ---
    def grass_jewel_top(tx: Tx) -> Colour:
        boost = 1 if active else 0
        if tx.edge == 0:
            return EMERALD[5 + boost if (tx.i == 0 or tx.j == 0) else 3 + boost]
        # Faceted crystalline emerald grass pattern
        if (tx.i + tx.j) % 2 == 0:
            return EMERALD[5 + boost]
        return EMERALD[4 + boost]

    def grass_jewel_side(tx: Tx) -> Colour:
        boost = 1 if active else 0
        # Classic Minecraft grass overhang: top row full emerald, notched emerald fringe below!
        if tx.j == 0:
            return EMERALD[5 + boost if tx.i % 2 == 0 else 4 + boost]
        if tx.j == 1:
            # Varied per-face notched emerald fringe
            notch = (tx.i + (0 if tx.face in ('north', 'east') else 1)) % 3 != 1
            if notch:
                return EMERALD[4 + boost if tx.i % 2 == 0 else 3 + boost]
        if tx.j == 2:
            if (tx.face in ('north', 'west') and tx.i == 2) or (tx.face in ('south', 'east') and tx.i == 3):
                return EMERALD[3 + boost]
        # Warm banded earthy brown/amber agate core below the emerald grass fringe
        wave = (tx.j + (1 if tx.i in (1, 2, 4) else 0)) % 3
        if active and wave == 1 and tx.j >= 3:
            return AGATE[6]  # golden amber mineral vein catching active emerald radiance
        if wave == 0:
            return AGATE[2 + (1 if active else 0)]
        if wave == 1:
            return AGATE[4 + (1 if active else 0)]
        return AGATE[3]

    b.box(
        (5.0, 3.0, 5.0), (11.0, 9.0, 11.0),
        {
            'up': grass_jewel_top,
            'side': grass_jewel_side,
            'down': _metal(AGATE, 2, 'agate_bot'),
        },
        lit=active,
    )

    # --- Translucent shimmering _glass crystal shell wrapping the miniature Grass Block ---
    def crystal_shell(tx: Tx) -> Colour:
        if active:
            if tx.edge == 0:
                return (EMERALD[6][0], EMERALD[6][1], EMERALD[6][2], 155)
            if (tx.i + tx.j) in (2, 3) and tx.face in ('north', 'west', 'up'):
                return (235, 255, 240, 130)
            return (EMERALD[5][0], EMERALD[5][1], EMERALD[5][2], 52)
        if tx.edge == 0:
            return (FROST[6][0], FROST[6][1], FROST[6][2], 145)
        if (tx.i + tx.j) in (2, 3) and tx.face in ('north', 'west', 'up'):
            return (235, 250, 255, 115)
        return (FROST[4][0], FROST[4][1], FROST[4][2], 44)

    b.box((4.72, 2.85, 4.72), (11.28, 9.28, 11.28), crystal_shell, skip=('down',), sheet=glass_sh, lit=active)
    # Cut gemstone bevel crown on top of crystal shell
    b.box((5.65, 9.28, 5.65), (10.35, 9.72, 10.35), crystal_shell, skip=('down',), sheet=glass_sh, lit=active)

    # --- Radiant golden corner sparkles when active ---
    if active:
        sparkle = lambda tx: GOLD[7 if tx.face == 'up' else 6]
        for sx, sy, sz in (
            (4.05, 9.25, 4.05),
            (11.45, 9.55, 4.10),
            (4.10, 8.95, 11.45),
            (11.40, 9.30, 11.40),
            (7.75, 10.15, 7.75),
        ):
            b.box((sx, sy, sz), (sx + 0.5, sy + 0.5, sz + 0.5), sparkle, lit=True)

    return b


# ========================================================================================================================
# 4. DIVERGENCE METER (Steins;Gate 8-Tube Soviet Nixie Clock)
# ========================================================================================================================

def icon_divergence_meter() -> Canvas:
    """Wide perforated Soviet gunmetal box topped by glowing orange-amber glass Nixie tubes."""
    return art("""
................
................
................
..g..g..g..g..g.
.g4gg4gg4gg4gg4g
.g5gg5gg5gg5gg5g
.g4gg3gg5gg4gg5g
.g3gg4gg3gg5gg4g
.BBBBBBBBBBBBBB.
.eBddddddddddBe.
.dcdc0c0c0c0cdc.
.dcdcccccccccdd.
.cBc0c0c0c0c0Bc.
.bbbbbbbbbbbbbb.
..bb........bb..
................
""", keys(
        GUNMETAL, BRASS, NIXIE_ORANGE,
        g=FROST[5],
        **{'0': PIANO_BLACK[0]},
    ))


def _nixie_digit(b: Block, digit: str, cx: float, cz: float, paint: Painter) -> None:
    """Builds a crisp 3D micro-voxel 7-segment Nixie filament inside a glass bulb (zero overlapping faces).

    Viewed from north (z = 0): viewer's LEFT is +X (larger x), viewer's RIGHT is -X (smaller x).
    """
    z0, z1 = cz - 0.22, cz + 0.22
    xl0, xl1 = cx + 0.18, cx + 0.46   # viewer's left vertical bar
    xr0, xr1 = cx - 0.46, cx - 0.18   # viewer's right vertical bar

    if digit == '1':
        b.box((cx - 0.15, 4.95, z0), (cx + 0.15, 8.20, z1), paint, lit=True)
        return
    if digit == '.':
        b.box((cx - 0.24, 4.95, z0), (cx + 0.24, 5.48, z1), paint, lit=True)
        return

    # 7-segment map: a=top, b=upper-right, c=lower-right, d=bottom, e=lower-left, f=upper-left, g=middle
    segs = {
        '0': ('a', 'b', 'c', 'd', 'e', 'f', 'ml', 'mr'),
        '4': ('f', 'g', 'b', 'c'),
        '5': ('a', 'f', 'g', 'c', 'd'),
        '6': ('a', 'f', 'g', 'e', 'c', 'd'),
        '8': ('a', 'b', 'c', 'd', 'e', 'f', 'g'),
        '9': ('a', 'b', 'c', 'd', 'f', 'g'),
    }[digit]

    if 'a' in segs:
        b.box((xr0, 7.92, z0), (xl1, 8.20, z1), paint, lit=True)
    if 'g' in segs:
        b.box((xr0, 6.44, z0), (xl1, 6.72, z1), paint, lit=True)
    if 'd' in segs:
        b.box((xr0, 4.95, z0), (xl1, 5.23, z1), paint, lit=True)
    if 'f' in segs:
        b.box((xl0, 6.72, z0), (xl1, 7.92, z1), paint, lit=True)
    if 'b' in segs:
        b.box((xr0, 6.72, z0), (xr1, 7.92, z1), paint, lit=True)
    if 'e' in segs:
        b.box((xl0, 5.23, z0), (xl1, 6.44, z1), paint, lit=True)
    if 'c' in segs:
        b.box((xr0, 5.23, z0), (xr1, 6.44, z1), paint, lit=True)
    # Seamless mid-height side connectors for '0' (where 'g' is absent)
    if 'ml' in segs:
        b.box((xl0, 6.44, z0), (xl1, 6.72, z1), paint, lit=True)
    if 'mr' in segs:
        b.box((xr0, 6.44, z0), (xr1, 6.72, z1), paint, lit=True)


def block_divergence_meter(active: bool = False) -> Block:
    b = Block(_model_path('divergence_meter', active))
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    # --- Rubber-steel industrial feet (flush on y = 0..0.4, inside x: 1..15, z: 5..12) ---
    foot = _metal(PIANO_BLACK, 1, 'div_foot')
    for fx in (1.3, 13.4):
        for fz in (5.3, 10.4):
            b.box((fx, 0.0, fz), (fx + 1.3, 0.4, fz + 1.3), foot, skip=('up',))

    # --- Wide dark perforated gunmetal Soviet chassis (x: 1..15, y: 0.4..4.0, z: 5..12) ---
    def chassis_north(tx: Tx) -> Colour:
        # Brass rivets in the 4 corners & along top seam
        if tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1):
            return BRASS[5]
        if tx.j == 0 and tx.i in (4, 9):
            return BRASS[4]
        # Perforated industrial ventilation hole lattice across center
        if tx.j in (1, 2) and 2 <= tx.i <= tx.w - 3 and (tx.i + tx.j) % 2 == 0:
            return PIANO_BLACK[0]
        return GUNMETAL[3 + _bevel(tx)]

    def chassis_up(tx: Tx) -> Colour:
        if tx.edge == 0:
            return GUNMETAL[4 if tx.j == 0 else 2]
        if tx.j in (1, tx.h - 2) and tx.i % 2 == 1:
            return PIANO_BLACK[1]  # top perforated vent slots
        return GUNMETAL[3 if h01('div_up', tx.i, tx.j) > 0.2 else 2]

    b.box(
        (1.0, 0.4, 5.0), (15.0, 4.0, 12.0),
        {
            'north': chassis_north,
            'up': chassis_up,
            'south': _metal(GUNMETAL, 2, 'div_back'),
            'down': _metal(GUNMETAL, 1, 'div_bot'),
            'west': _metal(GUNMETAL, 2, 'div_w'),
            'east': _metal(GUNMETAL, 2, 'div_e'),
        },
    )

    # Front toggle switch (viewer's right = West) & brass calibration knob (viewer's left = East)
    b.box((2.1, 1.5, 4.75), (2.7, 2.3, 5.0), _metal(BRASS, 4, 'div_sw_nut'), skip=('south',))
    b.box((2.28, 1.85 if not active else 2.15, 4.35), (2.52, 2.15 if not active else 2.55, 4.75),
          _metal(CHROME, 5, 'div_toggle'), skip=('south',))
    b.box((13.0, 1.6, 4.72), (13.9, 2.5, 5.0), _metal(BRASS, 4, 'div_knob'), skip=('south',))

    # Side cylindrical capacitors mounted on west & east flanks
    cap_green = _metal(EMERALD, 1, 'cap_body')
    cap_top = _metal(CHROME, 4, 'cap_cap')
    b.box((0.4, 1.1, 6.2), (1.0, 3.3, 7.6), {'up': cap_top, 'all': cap_green}, skip=('east',))
    b.box((0.4, 1.1, 9.2), (1.0, 3.0, 10.6), {'up': cap_top, 'all': _metal(P.COPPER, 3, 'cap_cu')}, skip=('east',))
    b.box((15.0, 1.1, 6.5), (15.6, 3.3, 7.9), {'up': cap_top, 'all': cap_green}, skip=('west',))
    b.box((15.0, 1.2, 9.2), (15.6, 2.8, 10.4), _metal(BRASS, 4, 'cap_br'), skip=('west',))

    # --- 8 Glass Nixie Tube Bulbs spelling "1 . 0 4 8 5 9 6" (viewer's left = +X to viewer's right = -X) ---
    digits = ('1', '.', '0', '4', '8', '5', '9', '6')
    cz = 8.4
    socket_paint = _metal(BRASS, 3, 'nix_sock')

    def nixie_glass(tx: Tx) -> Colour:
        # Keep the middle glass viewing window crystal-clear so the glowing orange-amber Nixie digits shine through!
        is_cap = tx.face == 'up' or tx.j == 0 or tx.j == tx.h - 1
        if active:
            if is_cap:
                return (NIXIE_ORANGE[5][0], NIXIE_ORANGE[5][1], NIXIE_ORANGE[5][2], 98)
            return (NIXIE_ORANGE[4][0], NIXIE_ORANGE[4][1], NIXIE_ORANGE[4][2], 34)
        if is_cap:
            return (FROST[5][0], FROST[5][1], FROST[5][2], 102)
        if tx.face == 'west' and tx.j == 1:
            return (240, 248, 255, 86)
        return (FROST[4][0], FROST[4][1], FROST[4][2], 26)

    for idx, ch in enumerate(digits):
        cx = 13.95 - idx * 1.70  # viewer's left -> right: 13.95 .. 2.05 (pitch 1.70, clean 0.34 gap!)

        # Dark brass bakelite tube socket
        b.box((cx - 0.62, 4.0, cz - 0.62), (cx + 0.62, 4.55, cz + 0.62), socket_paint, skip=('down',))

        # Glowing warm orange-amber filament (intensifies to shifted bright amber-gold surge when active!)
        if active:
            # Shifted glow surge: alternating blazing white-gold & fiery amber-orange waves across the 8 tubes
            hot = idx % 2 == 0
            fil_paint = _solid(NIXIE_ORANGE[6] if hot else NIXIE_ORANGE[5])
        else:
            fil_paint = _solid(NIXIE_ORANGE[4] if idx != 1 else NIXIE_ORANGE[5])

        _nixie_digit(b, ch, cx, cz, fil_paint)

        # Translucent glass cylindrical bulb + domed vacuum seal nipple
        b.box((cx - 0.68, 4.55, cz - 0.68), (cx + 0.68, 8.75, cz + 0.68), nixie_glass, skip=('down',), sheet=glass_sh)
        b.box((cx - 0.42, 8.75, cz - 0.42), (cx + 0.42, 9.10, cz + 0.42), nixie_glass, skip=('down',), sheet=glass_sh)
        b.box((cx - 0.16, 9.10, cz - 0.16), (cx + 0.16, 9.35, cz + 0.16), nixie_glass, skip=('down',), sheet=glass_sh)

    return b


# ========================================================================================================================
# 5. GILDED MANTEL CLOCK (Ornate Black Forest Gilded Mantel Clock)
# ========================================================================================================================

def icon_gilded_mantel_clock() -> Canvas:
    """Tall arched dark-walnut & 24k gold Black Forest mantel clock with cream Roman dial and brass pendulum window."""
    return art("""
................
.......GG.......
.....GFFFFG.....
....eG5555Ge....
...ed5k55k5de...
...ed55kk55de...
...ed5k5555de...
...edG5555Gde...
...GFFFFFFFFG...
...edggGFggde...
...edggEFggde...
...edgGFFGgde...
...edggFFggde...
..edFFFFFFFFde..
..ccbb....bbcc..
................
""", keys(
        WALNUT, GOLD, CREAM,
        k=PIANO_BLACK[0],
        g=FROST[3],
    ))


def block_gilded_mantel_clock(active: bool = False) -> Block:
    b = Block(_model_path('gilded_mantel_clock', active))
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    walnut = _wood(WALNUT, 3, 'clk_wood')
    gold_trim = _gold(5, 'clk_gold')

    # --- Four 24k gold claw/bun feet (flush on y = 0..0.5, x: 3..13, z: 5..11) ---
    for fx in (3.1, 11.6):
        for fz in (5.1, 9.6):
            b.box((fx, 0.0, fz), (fx + 1.3, 0.5, fz + 1.3), gold_trim, skip=('up',))

    # --- Stepped dark walnut & gilded base plinth (y: 0.5..1.5) ---
    b.box((3.0, 0.5, 5.0), (13.0, 1.15, 11.0), walnut)
    b.box((3.3, 1.15, 5.2), (12.7, 1.5, 10.8), gold_trim, skip=('down',))

    # --- Hollow lower pendulum chamber (y: 1.5..6.3) so brass pendulum is clearly visible behind _glass ---
    # Rear dark-walnut/velvet back wall
    b.box((3.5, 1.5, 8.0), (12.5, 6.3, 10.7), walnut, skip=('down', 'up'))
    # Chamber floor
    b.box((4.8, 1.5, 5.4), (11.2, 2.0, 8.0), walnut, skip=('down', 'south'))
    # Left & right fluted walnut columns with gold capitals
    def col_paint(tx: Tx) -> Colour:
        if tx.j == 0 or tx.j == tx.h - 1:
            return GOLD[5]
        return WALNUT[4 if tx.i % 2 == 0 else 2]

    b.box((11.2, 1.5, 5.3), (12.5, 6.3, 8.0), col_paint, skip=('down', 'up', 'south'))
    b.box((3.5, 1.5, 5.3), (4.8, 6.3, 8.0), col_paint, skip=('down', 'up', 'south'))

    # Mid gilded waist cornice (y: 6.3..6.9)
    b.box((3.1, 6.3, 5.0), (12.9, 6.9, 10.9), gold_trim)

    # --- Gleaming brass pendulum inside lower chamber (centered inactive, swung active!) ---
    pend_part = b.part('pendulum', ('z', 20, (8.0, 6.3, 6.9))) if active else ''
    pend_rod = _metal(BRASS, 5, 'pend_rod')
    pend_bob = _gold(6 if active else 5, 'pend_bob')

    b.box((7.82, 3.6, 6.78), (8.18, 6.3, 7.02), pend_rod, skip=('up',), lit=active, part=pend_part)
    b.box((7.05, 2.3, 6.62), (8.95, 3.7, 7.18), pend_bob, lit=active, part=pend_part)
    # Central bright embossed brass reflection boss on the pendulum bob
    b.box((7.45, 2.65, 6.52), (8.55, 3.35, 6.62), _gold(7 if active else 6, 'pend_boss'),
          skip=('south',), lit=active, part=pend_part)

    # --- Translucent _glass lower window pane ---
    def clock_glass(tx: Tx) -> Colour:
        if tx.edge == 0:
            return (GOLD[5][0], GOLD[5][1], GOLD[5][2], 195)  # delicate gold window muntin frame
        if tx.face == 'north' and (tx.i + tx.j) in (2, 3):
            return (240, 248, 255, 110)
        return (FROST[4][0], FROST[4][1], FROST[4][2], 46)

    b.box((4.8, 2.0, 5.45), (11.2, 6.3, 5.65), clock_glass, skip=('down', 'up'), sheet=glass_sh)

    # --- Upper arched walnut & 24k gold clock case (y: 6.9..14.0) ---
    b.box((3.5, 6.9, 5.3), (12.5, 11.7, 10.7), walnut, skip=('down',))
    # Gilded corner pilasters flanking the upper dial
    b.box((3.3, 7.1, 5.15), (3.85, 11.6, 5.75), gold_trim)
    b.box((12.15, 7.1, 5.15), (12.7, 11.6, 5.75), gold_trim)

    # Stepped Black Forest arched crown + golden finials
    b.box((4.4, 11.7, 5.5), (11.6, 12.7, 10.5), walnut, skip=('down',))
    b.box((5.5, 12.7, 5.8), (10.5, 13.4, 10.2), gold_trim, skip=('down',))
    b.box((7.35, 13.4, 7.35), (8.65, 14.0, 8.65), _gold(6, 'clk_finial'), skip=('down',))
    # Tiny side crown finials
    b.box((3.7, 11.7, 7.4), (4.3, 12.4, 8.6), gold_trim, skip=('down',))
    b.box((11.7, 11.7, 7.4), (12.3, 12.4, 8.6), gold_trim, skip=('down',))

    # --- Cream porcelain clock face with Roman-style ticks & crisp black hands ---
    # Gold octagonal bezel around the dial
    b.box((4.65, 7.15, 5.14), (11.35, 12.25, 5.3), gold_trim, skip=('south',))

    # 6x5 cream clock face (x: 5.0..11.0 -> w=6, y: 7.4..12.0 -> h=5)
    def dial_face(tx: Tx) -> Colour:
        if tx.face != 'north':
            return GOLD[4]
        # Rounded gold bezel corners
        if tx.i in (0, 5) and tx.j in (0, 4):
            return GOLD[5]
        # Subtle dark-walnut Roman numeral ticks at 12, 3, 6, 9 o'clock
        if (tx.i in (2, 3) and tx.j in (0, 4)) or (tx.j == 2 and tx.i in (0, 5)):
            return WALNUT[2]
        # Crisp black hands: classic 10:10 inactive, striking 12:00 midnight chime active!
        if active:
            if tx.i == 2 and tx.j in (1, 2):
                return PIANO_BLACK[0]
        else:
            if (tx.i == 1 and tx.j == 1) or (tx.i == 4 and tx.j == 1) or (tx.i == 2 and tx.j == 2):
                return PIANO_BLACK[0]
        # Center gold pin on active chime
        if tx.i == 3 and tx.j == 2:
            return GOLD[5] if active else PIANO_BLACK[0]
        return CREAM[5 if tx.j < 2 else 4]

    b.box((5.0, 7.4, 5.02), (11.0, 12.0, 5.14), dial_face, skip=('south',))

    # --- Golden chime glints when active ---
    if active:
        glint = lambda tx: GOLD[7 if tx.face == 'up' else 6]
        b.box((7.6, 13.7, 5.4), (8.4, 14.3, 6.0), glint, lit=True)
        b.box((5.0, 12.75, 5.25), (5.55, 13.3, 5.75), glint, lit=True)
        b.box((10.45, 12.75, 5.25), (11.0, 13.3, 5.75), glint, lit=True)

    return b


# ========================================================================================================================
# 6. STEEL PLATE 45 (Type-45 Flat Stamped Steel Plate — UMP45 Tribute)
# ========================================================================================================================

def icon_steel_plate_45() -> Canvas:
    """Dead-flat precision gunmetal steel plate with diagonal scratch scar, stamped '45', and lower-right hazard stripes."""
    return art("""
................
...eeeeeeeeed...
...eGddddcddd...
...edGdddcddd...
...eddGddcddd...
...eFdFdFFddd...
...eFdFdFdddd...
...eFFFdFFddd...
...eddFdddFdd...
...eddFdFFy0d...
...eddddy0y0d...
...edddy0y0yd...
...eddy0y0y0d...
...cccccccccc...
....bb....bb....
................
""", keys(
        GUNMETAL, CHROME,
        y=HAZARD_YELLOW[4],
        **{'0': PIANO_BLACK[0]},
    ))


def block_steel_plate_45(active: bool = False) -> Block:
    b = Block(_model_path('steel_plate_45', active))

    # --- Two compact bolted steel display feet (flush on y = 0..1.0, jaws hug z = 7..9 cleanly) ---
    foot_steel = _metal(GUNMETAL, 2, 'p45_foot')

    def clamp_jaw(tx: Tx) -> Colour:
        if tx.face in ('north', 'south') and tx.i in (0, tx.w - 1) and tx.j == 0:
            return CHROME[5]  # hex bolts
        return GUNMETAL[3 + _bevel(tx)]

    # Viewer's left foot (East: x = 9.5..12.3) & viewer's right foot (West: x = 3.7..6.5)
    for fx0, fx1 in ((3.7, 6.5), (9.5, 12.3)):
        b.box((fx0, 0.0, 5.6), (fx1, 1.0, 10.4), foot_steel)
        b.box((fx0 + 0.35, 1.0, 6.35), (fx1 - 0.35, 1.75, 7.0), clamp_jaw, skip=('down', 'south'))
        b.box((fx0 + 0.35, 1.0, 9.0), (fx1 - 0.35, 1.75, 9.65), clamp_jaw, skip=('down', 'north'))

    # --- Dead-flat precision gunmetal steel plate (x: 3..13 -> w=10, y: 1..14 -> h=13, z: 7..9) ---
    # Crisp 3x5 pixel stencils for "4" (cols 2..4) and "5" (cols 6..8) across rows j = 4..8
    num_4 = {(2, 4), (4, 4), (2, 5), (4, 5), (2, 6), (3, 6), (4, 6), (4, 7), (4, 8)}
    num_5 = {(6, 4), (7, 4), (8, 4), (6, 5), (6, 6), (7, 6), (8, 6), (8, 7), (6, 8), (7, 8), (8, 8)}
    stencil_45 = num_4 | num_5

    def plate_north(tx: Tx) -> Colour:
        # Outer machined steel bevel border
        if tx.i == 0 or tx.j == 0:
            return GUNMETAL[5]
        if tx.i == tx.w - 1 or tx.j == tx.h - 1:
            return GUNMETAL[1]
        # Corner countersunk bolts
        if tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2) and not (tx.i == 1 and tx.j == 1):
            return GUNMETAL[1]
        # Single sharp diagonal metallic scratch scar slashing across upper-left (i=1..3, j=1..3)
        if (tx.i, tx.j) in ((1, 1), (2, 2), (3, 3)):
            return CHROME[6]  # razor-bright bare-metal gouge gleam
        if (tx.i, tx.j) in ((1, 2), (2, 3)):
            return PIANO_BLACK[0]  # deep dark scratch shadow edge
        # Lower-right diagonal yellow-and-black hazard warning stripes (j=9..11, i=4..8, diagonal cut)
        if 9 <= tx.j <= 11 and 4 <= tx.i <= 8 and (tx.i + tx.j) >= 14:
            if (tx.i + tx.j) % 2 == 0:
                return HAZARD_YELLOW[4 if tx.j < 11 else 3]
            return PIANO_BLACK[1]
        # Stamped "45" tactical numeral
        if (tx.i, tx.j) in stencil_45:
            return CHROME[5 if tx.j < 7 else 4]
        # Brushed matte precision gunmetal body
        q = h01('p45', tx.i, tx.j)
        return GUNMETAL[4 if q < 0.14 else 2 if q > 0.86 else 3]

    def plate_south(tx: Tx) -> Colour:
        if tx.edge == 0:
            return GUNMETAL[4 if tx.j == 0 else 1]
        if tx.j == 6 and 2 <= tx.i <= 7 and tx.i % 2 == 0:
            return GUNMETAL[4]  # stamped rear serial plate
        return GUNMETAL[2 if (tx.i + tx.j) % 3 == 0 else 3]

    b.box(
        (3.0, 1.0, 7.0), (13.0, 14.0, 9.0),
        {
            'north': plate_north,
            'south': plate_south,
            'up': _metal(GUNMETAL, 4, 'p45_edge'),
            'down': _metal(GUNMETAL, 1, 'p45_bot'),
            'west': _metal(GUNMETAL, 3, 'p45_w'),
            'east': _metal(GUNMETAL, 3, 'p45_e'),
        },
    )

    # --- Active bright white-gold ricochet spark glint on the upper-left scratch ---
    if active:
        core = _solid(FLAME[6])
        gold_ray = _solid(GOLD[6])
        amber_ray = _solid(FLAME[4])
        # Centered around viewer's upper-left scratch impact (east side x ~ 11.2, y ~ 11.8)
        b.box((10.85, 11.45, 6.52), (11.55, 12.15, 7.0), core, skip=('south',), lit=True)
        b.box((10.25, 12.15, 6.64), (10.85, 12.65, 7.0), gold_ray, skip=('south',), lit=True)
        b.box((11.55, 10.95, 6.64), (12.15, 11.45, 7.0), gold_ray, skip=('south',), lit=True)
        b.box((11.55, 12.15, 6.68), (12.05, 12.60, 7.0), amber_ray, skip=('south',), lit=True)
        b.box((10.35, 11.00, 6.68), (10.85, 11.45, 7.0), amber_ray, skip=('south',), lit=True)

    return b


# ========================================================================================================================
# 7. NEURALYZER PEN (Men in Black Chrome Memory-Flash Pen)
# ========================================================================================================================

def icon_neuralyzer_pen() -> Canvas:
    """Sleek mirror-chrome Neuralyzer pen upright in a matte-black desk cradle with blue dial and blazing red-white tip."""
    return art("""
................
.......w........
......wrw.......
......GFG.......
......GFD.......
......GrD.......
......GED.......
......G4C.......
......G5C.......
......GDC.......
......GEC.......
......GFD.......
.....bGECb......
....cbbbbbcc....
....aaaaaaaa....
................
""", keys(
        PIANO_BLACK, CHROME, SKY_BLUE,
        r=CRIMSON[5],
        w=FLAME[6],
    ))


def block_neuralyzer_pen(active: bool = False) -> Block:
    b = Block(_model_path('neuralyzer_pen', active))

    # --- Matte-black weighted desk cradle (x: 6..10, z: 6..10, flush on y = 0..2.3) ---
    cradle_blk = _metal(PIANO_BLACK, 2, 'neu_base')

    def cradle_base(tx: Tx) -> Colour:
        if tx.face == 'up' and tx.edge == 0:
            return CHROME[4]  # crisp silver bevel ring on base
        return cradle_blk(tx)

    b.box((6.0, 0.0, 6.0), (10.0, 0.9, 10.0), cradle_base)
    b.box((6.45, 0.9, 6.45), (9.55, 2.25, 9.55), cradle_blk, skip=('down',))

    # --- Polished mirror-chrome Neuralyzer cylinder (y: 2.25..11.0 inactive, slides to 13.0 active!) ---
    def mirror_chrome(tx: Tx) -> Colour:
        # Mirror-like vertical specular stripes typical of cylindrical polished chrome
        if tx.face == 'up':
            return CHROME[6 if tx.edge == 0 else 5]
        if tx.face == 'down':
            return CHROME[1]
        if tx.i == 0:
            return CHROME[6]
        if tx.i == tx.w - 1:
            return CHROME[2]
        return CHROME[5 if tx.i % 2 == 1 else 4]

    # Lower chrome shaft
    b.box((7.1, 2.25, 7.1), (8.9, 5.2, 8.9), mirror_chrome, skip=('down', 'up'))

    # Ribbed matte-black & silver grip collar
    def grip_band(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'east', 'west'):
            return CHROME[4] if tx.i % 2 == 0 else PIANO_BLACK[1]
        return PIANO_BLACK[2]

    b.box((6.95, 5.2, 6.95), (9.05, 6.2, 9.05), grip_band)

    # Small blue/silver memory-date dial band (y: 6.2..7.7)
    def dial_band(tx: Tx) -> Colour:
        if tx.face == 'north':
            if tx.j == 0:
                return SKY_BLUE[5 if active else 4]
            return SKY_BLUE[4 if active else 3] if tx.i % 2 == 0 else CHROME[5]
        return CHROME[4] if tx.j % 2 == 0 else SKY_BLUE[2]

    b.box((7.15, 6.2, 7.15), (8.85, 7.7, 8.85), dial_band, skip=('down', 'up'), lit=active)

    # Upper chrome sleeve (y: 7.7..10.35)
    b.box((7.05, 7.7, 7.05), (8.95, 10.35, 8.95), mirror_chrome)

    # Front chrome thumb-switch & red indicator LED near the top (north face)
    b.box((7.55, 8.15, 6.88), (8.45, 8.85, 7.05), _metal(CHROME, 5, 'neu_btn'), skip=('south',))
    led_paint = _solid(CRIMSON[5] if active else CRIMSON[3])
    b.box((7.65, 9.25, 6.86), (8.35, 9.85, 7.05), led_paint, skip=('south',), lit=True if active else False)

    if not active:
        # Retracted sleek chrome emitter dome cap (y: 10.35..11.0)
        b.box((7.25, 10.35, 7.25), (8.75, 11.0, 8.75), mirror_chrome, skip=('down',))
        # Dark recessed emitter lens eye on north face
        b.box((7.6, 10.45, 7.12), (8.4, 10.85, 7.25), _solid(CRIMSON[2]), skip=('south',))
    else:
        # Active: upper emitter tube slides up to y = 13.0 with a blazing white-red flash lens at the tip!
        def emitter_stem(tx: Tx) -> Colour:
            if tx.face in ('north', 'south', 'east', 'west') and tx.j == 0:
                return CRIMSON[5]
            return mirror_chrome(tx)

        b.box((7.35, 10.35, 7.35), (8.65, 11.55, 8.65), emitter_stem, skip=('down', 'up'))

        # Blazing white-hot & crimson flash emitter core (y: 11.55..12.65)
        def flash_core(tx: Tx) -> Colour:
            if tx.edge == 0:
                return CRIMSON[6]
            return FLAME[6]  # blinding pure white-hot flash center!

        b.box((7.25, 11.55, 7.25), (8.75, 12.65, 8.75), flash_core, lit=True)
        # Crown chrome cap (y: 12.65..13.0)
        b.box((7.4, 12.65, 7.4), (8.6, 13.0, 8.6), mirror_chrome, skip=('down',))

        # Translucent blazing red-white flash halo around the emitter tip
        glass_sh = b.sheet('glass', layer='minecraft:translucent')

        def flash_halo(tx: Tx) -> Colour:
            if tx.edge == 0:
                return (CRIMSON[5][0], CRIMSON[5][1], CRIMSON[5][2], 145)
            return (255, 225, 225, 110)

        b.box((6.85, 11.4, 6.85), (9.15, 12.8, 9.15), flash_halo, sheet=glass_sh, lit=True)

    return b


# ========================================================================================================================
# 8. BONFIRE BONSAI (Dark Souls Miniature Coiled-Sword Ash Bonfire)
# ========================================================================================================================

def icon_bonfire_bonsai() -> Canvas:
    """Shallow weathered dark stone tray with pale ash mound, tiny ivory skull, glowing embers, and coiled iron sword."""
    return art("""
................
..........dc....
.........dcb....
.......ddcbb....
........ccde....
........cb......
.......bc.......
......bc4.......
.....3c45.......
....34c543......
...e456544e.....
..edd544EFde....
..dccccEFFcd....
..bbbbbbbbbb....
...bb....bb.....
................
""", keys(
        ASH_PILE, BONE, FLAME,
        **{'3': FLAME[2], '4': FLAME[3], '5': FLAME[4], '6': FLAME[5]},
    ))


def block_bonfire_bonsai(active: bool = False) -> Block:
    b = Block(_model_path('bonfire_bonsai', active))

    stone = _metal(GUNMETAL, 2, 'bon_stone', noise=0.14)

    # --- Shallow dark weathered stone bonsai tray (x,z: 3..13, y: 0..2.5, flush on y = 0) ---
    for fx in (3.2, 11.2):
        for fz in (3.2, 11.2):
            b.box((fx, 0.0, fz), (fx + 1.6, 0.45, fz + 1.6), stone, skip=('up',))

    b.box((3.0, 0.45, 3.0), (13.0, 1.35, 13.0), stone)
    # Four stone tray rim walls (zero overlap)
    b.box((3.0, 1.35, 3.0), (13.0, 2.5, 4.0), stone, skip=('down',))
    b.box((3.0, 1.35, 12.0), (13.0, 2.5, 13.0), stone, skip=('down',))
    b.box((3.0, 1.35, 4.0), (4.0, 2.5, 12.0), stone, skip=('down',))
    b.box((12.0, 1.35, 4.0), (13.0, 2.5, 12.0), stone, skip=('down',))

    # --- Pale grey ash mound inside tray (with glowing ember cracks when active) ---
    def ash_paint(tx: Tx) -> Colour:
        q = h01('bon_ash', tx.face, tx.i, tx.j)
        if active and tx.face == 'up':
            d = math.hypot(tx.x - 8.0, tx.z - 8.0)
            if d < 2.1 and q < 0.38:
                return FLAME[3 if d < 1.2 else 2]  # smoldering orange-red ember cracks in ash
        if q < 0.18:
            return ASH_PILE[6]
        if q > 0.80:
            return ASH_PILE[3]
        return ASH_PILE[5 if tx.face == 'up' else 4]

    b.box((4.0, 1.35, 4.0), (12.0, 2.25, 12.0), ash_paint, skip=('down',))
    b.box((5.2, 2.25, 5.2), (10.8, 2.9, 10.8), ash_paint, skip=('down',))
    b.box((6.4, 2.9, 6.4), (9.6, 3.4, 9.6), ash_paint, skip=('down',))

    # --- 3 Tiny ivory bone & weathered skull pebbles half-buried in the ash ---
    def skull_paint(tx: Tx) -> Colour:
        if tx.face == 'north' and tx.j == 0 and tx.i in (0, tx.w - 1):
            return PIANO_BLACK[0]  # tiny dark eye sockets on miniature skull!
        return BONE[5 if tx.face == 'up' else 4 if tx.j == 0 else 3]

    # Miniature ivory skull (front-left)
    b.box((9.7, 2.25, 4.8), (11.0, 3.35, 6.0), skull_paint, skip=('down',))
    # Weathered ivory bone pebble (front-right)
    b.box((4.6, 2.25, 5.3), (6.2, 2.75, 6.1), _metal(BONE, 4, 'bone_1'), skip=('down',))
    # Rear charred bone fragment (sits cleanly on outer ash rim outside tier 1)
    b.box((4.4, 2.25, 9.9), (5.2, 2.82, 11.1), _metal(BONE, 3, 'bone_2'), skip=('down',))

    # --- Dark twisted iron Coiled Sword plunged diagonally into the ash (y up to ~13) ---
    sword = b.part('coiled_sword', ('z', -14, (8.0, 3.0, 8.0)), ('x', 8, (8.0, 3.0, 8.0)))

    def iron_blade(tx: Tx) -> Colour:
        if active and tx.y < 5.6 and tx.edge == 0:
            return FLAME[2]  # subtle heated cherry-orange glow along lower forged iron edge
        q = h01('sw_fe', tx.face, tx.i, tx.j)
        return GUNMETAL[3 if tx.i == 0 else 1 if q > 0.7 else 2]

    # Helical stepped twisted iron blade rising cleanly from ash mound
    b.box((7.65, 2.6, 7.65), (8.35, 4.3, 8.35), iron_blade, part=sword)
    b.box((7.78, 4.3, 7.55), (8.48, 5.7, 8.25), iron_blade, part=sword)
    b.box((7.52, 5.7, 7.75), (8.22, 7.1, 8.45), iron_blade, part=sword)
    b.box((7.70, 7.1, 7.65), (8.40, 8.4, 8.35), iron_blade, part=sword)
    b.box((7.52, 8.4, 7.60), (8.48, 9.25, 8.40), iron_blade, part=sword)

    # Asymmetric twisted forged iron crossguard (Dark Souls Coiled Sword signature!)
    guard = _metal(GUNMETAL, 2, 'sw_guard')
    b.box((7.30, 9.25, 7.45), (8.70, 9.95, 8.55), guard, part=sword)
    b.box((8.70, 9.40, 7.65), (10.45, 9.95, 8.35), guard, skip=('west',), part=sword)
    b.box((9.95, 9.95, 7.70), (10.55, 10.65, 8.30), guard, skip=('down',), part=sword)
    b.box((5.55, 9.30, 7.65), (7.30, 9.85, 8.35), guard, skip=('east',), part=sword)
    b.box((5.45, 8.75, 7.70), (6.05, 9.30, 8.30), guard, skip=('up',), part=sword)

    # Wrapped twisted grip & coiled iron pommel (reaches y ~ 12.8 -> ~13.0 world height)
    def grip_paint(tx: Tx) -> Colour:
        return P.LEATHER[2] if tx.j % 2 == 0 else GUNMETAL[2]

    b.box((7.65, 9.95, 7.65), (8.35, 11.95, 8.35), grip_paint, skip=('down', 'up'), part=sword)
    b.box((7.45, 11.95, 7.50), (8.55, 12.80, 8.50), guard, part=sword)

    # --- Active bright glowing orange-yellow flame & ember blocks flickering around the blade base ---
    if active:
        def flame_core(tx: Tx) -> Colour:
            if tx.j == tx.h - 1:
                return FLAME[5]  # bright white-yellow hot base
            if tx.j == 0:
                return FLAME[3]  # fiery orange tip
            return FLAME[4]

        def flame_tongue(tx: Tx) -> Colour:
            if tx.j == 0:
                return FLAME[2]
            return FLAME[4 if tx.j == tx.h - 1 else 3]

        # Clustered non-overlapping flickering flame tongues surrounding the blade base
        b.box((6.7, 3.4, 6.7), (9.3, 4.9, 9.3), flame_core, skip=('down',), lit=True)
        b.box((7.1, 4.9, 6.5), (8.6, 6.4, 7.8), flame_tongue, skip=('down',), lit=True)
        b.box((6.1, 2.9, 7.1), (7.3, 5.5, 8.6), flame_tongue, skip=('down',), lit=True)
        b.box((8.7, 2.9, 7.4), (9.9, 5.8, 8.9), flame_tongue, skip=('down',), lit=True)
        b.box((7.4, 4.9, 8.2), (8.8, 6.9, 9.4), flame_core, skip=('down',), lit=True)
        # Rising luminous orange-gold bonfire embers
        ember = _solid(FLAME[5])
        for ex, ey, ez in ((6.2, 6.8, 6.6), (9.6, 7.5, 6.9), (7.0, 8.6, 9.4), (9.1, 9.4, 8.8)):
            b.box((ex, ey, ez), (ex + 0.38, ey + 0.38, ez + 0.38), ember, lit=True)

    return b


# --- Public registry & verification -------------------------------------------------------------------------------------

ICONS: dict[str, Callable[[], Canvas]] = {
    'the_world_console': icon_the_world_console,
    'pachinko_machine': icon_pachinko_machine,
    'heart_of_the_world': icon_heart_of_the_world,
    'divergence_meter': icon_divergence_meter,
    'gilded_mantel_clock': icon_gilded_mantel_clock,
    'steel_plate_45': icon_steel_plate_45,
    'neuralyzer_pen': icon_neuralyzer_pen,
    'bonfire_bonsai': icon_bonfire_bonsai,
}

BLOCKS: dict[str, Callable[[bool], Block]] = {
    'the_world_console': block_the_world_console,
    'pachinko_machine': block_pachinko_machine,
    'heart_of_the_world': block_heart_of_the_world,
    'divergence_meter': block_divergence_meter,
    'gilded_mantel_clock': block_gilded_mantel_clock,
    'steel_plate_45': block_steel_plate_45,
    'neuralyzer_pen': block_neuralyzer_pen,
    'bonfire_bonsai': block_bonfire_bonsai,
}


def self_test() -> None:
    assert tuple(ICONS) == BATCH2_IDS
    assert tuple(BLOCKS) == BATCH2_IDS
    assert set(BATCH2_IDS) == HAS_ACTIVE

    for name in BATCH2_IDS:
        icon = ICONS[name]()
        assert (icon.w, icon.h) == (16, 16), f'{name}: icon must be 16x16'
        opaque = sum(1 for y in range(16) for x in range(16) if icon.opaque(x, y))
        assert opaque >= 40, f'{name}: icon has too few opaque pixels ({opaque})'

        for active in (False, True):
            blk = BLOCKS[name](active)
            expected_path = _model_path(name, active)
            assert blk.path == expected_path, f'{name}: unexpected path {blk.path!r}'
            model, textures, _ = blk.build()
            assert textures, f'{name} (active={active}): built no textures'
            for part_name, child in model.get('children', {'': model}).items():
                no_flicker(child['elements'])
            # Verify flush base on y = 0 and valid Minecraft element bounds [-16, 32]
            bounds = [blk._bounds(el, part) for _, el, part in blk.elements]
            min_y = min(el['from'][1] for el in bounds)
            assert abs(min_y) < 1e-4, f'{name} (active={active}): not flush on y=0 (min_y={min_y})'
            for el in bounds:
                for axis in range(3):
                    assert -16.0 <= el['from'][axis] <= 32.0, f'{name}: out of bounds {el}'
                    assert -16.0 <= el['to'][axis] <= 32.0, f'{name}: out of bounds {el}'
