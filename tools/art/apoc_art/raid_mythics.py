"""apoc-raid's six MYTHIC (Red / 大红) collectibles: 16x16 GUI icons and high-detail 3D display block models.

Each mythic treasure sits flush on y = 0, centered around x = 8, z = 8, with its front facing north (z = 0), so it
displays cleanly on tables, shelves and showcases. Every mythic also ships an ``_active`` block variant with glowing
accents or kinetic transformation (e.g. the Fabergé egg blossoming open to reveal its golden songbird).

  btx_pro_9000        BTX PRO 9000 BLACKOUT — triple-slot matte-black CNC workstation GPU brick with gold trim
  golden_phonograph   黄金微缩留声匣 — mahogany & ivory plinth, vinyl platter, brass crank, flared pure-gold horn
  golden_lion_statue  纯金狮首像 — sculpted 24k gold lion bust on veined dark slate marble, glowing amber eyes
  arcane_orrery       奥术浑天仪 — brass tripod, nested tilted gimbal rings, orbiting moons, mana-blue crystal core
  jeweled_music_egg   皇家镶钻音乐彩蛋 — sapphire & gold filigree Fabergé egg; opens when active to reveal a songbird
  amber_reliquary     初代原株琥珀圣匣 — heavy lead & brass frame, translucent crystal chamber, glowing arcane blossom
"""
from __future__ import annotations

import math
from typing import Callable

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import art, keys
from .merchants import BRASS
from .palette import Ramp, ramp, rgb
from .px import Canvas, Colour, h01, mix

MYTHIC_IDS = (
    'btx_pro_9000',
    'golden_phonograph',
    'golden_lion_statue',
    'arcane_orrery',
    'jeweled_music_egg',
    'amber_reliquary',
)

HAS_ACTIVE = {
    'btx_pro_9000',
    'jeweled_music_egg',
    'golden_lion_statue',
    'arcane_orrery',
    'amber_reliquary',
    'golden_phonograph',
}

MODEL_NS = 'apoc_raid:block/collectible/'

# --- Palettes -----------------------------------------------------------------------------------------------------------

GOLD = ramp('gold', '#452b08', '#704910', '#9e6c18', '#cc9424', '#edb938', '#fad868', '#fff0a8', '#fffce0')
OBSIDIAN = ramp('obsidian', '#0b0c0f', '#13151a', '#1c1f26', '#272b34', '#353a46', '#484e5c', '#636a7a')
MAHOGANY = ramp('mahogany', '#1b0b09', '#2f1410', '#471e17', '#622b20', '#7e3b2b', '#9c503c', '#bc6c53')
CRIMSON = ramp('crimson', '#3d0810', '#70101e', '#a8182a', '#de2238', '#ff2a3c', '#ff707c', '#ffc6cc')
ROYAL_BLUE = ramp('royal_blue', '#0b1536', '#13255e', '#1c398a', '#2951b8', '#4070de', '#6c9af2', '#acc7ff')
DIAMOND = ramp('diamond', '#667588', '#8ea0b5', '#b8cae0', '#dce9f7', '#f2f8ff', '#ffffff')
SLATE = ramp('slate', '#12151a', '#1d222a', '#2b323d', '#3b4452', '#505a6b', '#6c778a')
ARCANE_CYAN = ramp('arcane_cyan', '#0c2442', '#144270', '#1e6aa8', '#309ee0', '#5ed0ff', '#a8ecff', '#e8fbff')
LEAD = ramp('lead', '#131518', '#202429', '#30353d', '#434a54', '#59616e', '#757e8c')
AMBER_GLOW = ramp('amber_glow', '#5c2806', '#94440a', '#cc6b12', '#f59824', '#ffc64a', '#ffea9e')


# --- Shared surface painters --------------------------------------------------------------------------------------------

def _bevel(tx: Tx) -> int:
    """Top-left light edge highlight, bottom-right shadow."""
    if tx.w < 3 and tx.h < 3:
        return 1 if tx.j == 0 and tx.h > 1 else 0
    if tx.j == 0 or tx.i == 0:
        return 1
    if tx.j == tx.h - 1 or tx.i == tx.w - 1:
        return -1
    return 0


def _metal(col: Ramp, base: int, seed: str, noise: float = 0.08, bevel: bool = True) -> Painter:
    def paint(tx: Tx) -> Colour:
        i = base + (_bevel(tx) if bevel else 0)
        if tx.face == 'up':
            i += 1
        elif tx.face == 'down':
            i -= 1
        q = h01('mythic', seed, tx.face, tx.i, tx.j)
        if q < noise * 0.5:
            i += 1
        elif q > 1.0 - noise * 0.5:
            i -= 1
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
            if tx.i % 2 == 0:
                i += 1
            else:
                i -= 1
        q = h01('mythic', seed, tx.face, tx.i, tx.j)
        if q < 0.05:
            i += 1
        elif q > 0.94:
            i -= 1
        return GOLD[i]
    return paint


def _brass(base: int = 4, seed: str = 'br', ticks: bool = False) -> Painter:
    def paint(tx: Tx) -> Colour:
        i = base + _bevel(tx)
        if tx.face == 'up':
            i += 1
        elif tx.face == 'down':
            i -= 1
        if ticks and max(tx.w, tx.h) >= 4:
            along = tx.i if tx.w >= tx.h else tx.j
            if along % 2 == 1:
                i -= 1
        if h01('mythic', seed, tx.face, tx.i, tx.j) < 0.06:
            i -= 1
        return BRASS[i]
    return paint


def _model_path(name: str, active: bool) -> str:
    return MODEL_NS + name + ('_active' if active else '')


# ========================================================================================================================
# 1. BTX PRO 9000 BLACKOUT (旗舰工作站显卡)
# ========================================================================================================================

def icon_btx_pro_9000() -> Canvas:
    """Sleek triple-fan matte-black CNC workstation GPU brick with gold PCIe teeth, gold trim, and crimson LED."""
    return art("""
................
................
..........HGG...
..GGGGGGGGGGFE..
.feRrrdddddcccb.
.edddddccccbbbb.
.ecbacdbacdbacb.
.ebafabafabaeab.
.ebaaabaaabaaab.
.edcccbbbbbbbab.
.dGFFFFEEEEEDDc.
.cbbbbbbbbbbbaa.
...GFGFG.GFGF...
................
................
................
""", keys(OBSIDIAN, GOLD, r=CRIMSON[4], R=CRIMSON[5]))


def block_btx_pro_9000(active: bool = False) -> Block:
    b = Block(_model_path('btx_pro_9000', active))

    # --- Anodized dark-gunmetal display stand (y = 0..1.5) ---
    b.box((2.5, 0.0, 5.2), (13.5, 0.7, 10.8), _metal(OBSIDIAN, 3, 'gpu_base'))
    b.box((3.5, 0.7, 6.2), (5.3, 1.5, 9.8), _metal(OBSIDIAN, 2, 'gpu_leg_l'), skip=('down', 'up'))
    b.box((10.7, 0.7, 6.2), (12.5, 1.5, 9.8), _metal(OBSIDIAN, 2, 'gpu_leg_r'), skip=('down', 'up'))

    # Gold PCIe connector finger blade suspended between the cradles
    def pcie_fingers(tx: Tx) -> Colour:
        if tx.face in ('north', 'south'):
            if tx.i == 3:
                return OBSIDIAN[1]  # key notch
            return GOLD[5 if tx.i % 2 == 0 else 3] if tx.j == 0 else GOLD[4 if tx.i % 2 == 0 else 2]
        return OBSIDIAN[2] if tx.face != 'down' else GOLD[4]

    b.box((5.5, 0.85, 7.6), (10.5, 1.5, 8.4), pcie_fingers, skip=('up',))

    # --- Massive matte-black CNC shroud (x: 1.5..14.5, y: 1.5..7.5, z: 4.5..11.5) ---
    def shroud_north(tx: Tx) -> Colour:
        # Three stealth circular fan wells centered at x = 4.0, 8.0, 12.0, y = 4.2
        if tx.edge == 0:
            return OBSIDIAN[4 if tx.j == 0 or tx.i == 0 else 1]
        for fcx in (4.0, 8.0, 12.0):
            dx, dy = tx.x - fcx, tx.y - 4.2
            r = math.hypot(dx, dy)
            if r <= 0.65:
                return CRIMSON[4] if active else OBSIDIAN[5]
            if r <= 1.72:
                # Recessed fan shroud & stealth angled blades
                if r > 1.38:
                    return OBSIDIAN[0]
                angle = math.atan2(dy, dx)
                blade = int((angle + math.pi) / (math.pi / 3.0)) % 2
                return OBSIDIAN[3 if blade else 1]
        # Subtle machined horizontal groove on shroud face
        if tx.j == 1:
            return OBSIDIAN[3]
        return OBSIDIAN[2 if (tx.i + tx.j) % 3 else 1]

    def shroud_south(tx: Tx) -> Colour:
        # Rear heatsink exhaust array inside a solid matte-black CNC perimeter frame
        if tx.edge == 0:
            return OBSIDIAN[3 if tx.j == 0 else 1]
        if tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2):
            return GOLD[4]  # gold machined corner Torx bolts
        # Dense gunmetal & dark-copper fins
        if tx.i % 2 == 0:
            return OBSIDIAN[4 if tx.j == 1 else 3]
        return P.COPPER[2 if tx.j % 2 == 0 else 1]

    def shroud_up(tx: Tx) -> Colour:
        # Matte-black anodized CNC backplate with thin engraved gold pinstripe
        if tx.edge == 0:
            return OBSIDIAN[4 if tx.j == 0 or tx.i == 0 else 2]
        if tx.edge == 1 and (tx.i % 3 != 0):
            return GOLD[3]
        return OBSIDIAN[2 if h01('gpu_top', tx.i, tx.j) > 0.12 else 3]

    def shroud_side(tx: Tx) -> Colour:
        if tx.edge == 0:
            return OBSIDIAN[4 if tx.j == 0 else 1]
        return OBSIDIAN[2]

    b.box(
        (1.5, 1.5, 4.5), (14.5, 7.5, 11.5),
        {
            'north': shroud_north,
            'south': shroud_south,
            'up': shroud_up,
            'down': _metal(OBSIDIAN, 1, 'gpu_bot'),
            'west': shroud_side,
            'east': shroud_side,
        },
    )

    # Exposed dense gunmetal & dark-copper top heatsink fin block
    def heatsink_fins(tx: Tx) -> Colour:
        if tx.face == 'up':
            return OBSIDIAN[4] if tx.i % 2 == 0 else P.COPPER[3]
        if tx.face in ('north', 'south'):
            return OBSIDIAN[5] if tx.i % 2 == 0 else P.COPPER[2]
        return OBSIDIAN[3]

    b.box((2.8, 7.5, 6.2), (11.0, 8.0, 10.6), heatsink_fins, skip=('down',))

    # Gold 16-pin (12VHPWR) power connector on top-right
    def power_16pin(tx: Tx) -> Colour:
        if tx.face == 'up':
            if tx.edge == 0:
                return GOLD[5]
            return GOLD[6] if (tx.i + tx.j) % 2 == 0 else OBSIDIAN[0]
        return GOLD[4] if tx.j == 0 else OBSIDIAN[2]

    b.box((11.6, 7.5, 5.6), (13.8, 8.2, 7.4), power_16pin, skip=('down',))

    # Upper front gold branding strip ("BLACKOUT") & west gold accent plate
    def blackout_strip(tx: Tx) -> Colour:
        if tx.face == 'north' and tx.i % 2 == 1 and 2 <= tx.i <= tx.w - 3:
            return OBSIDIAN[1]  # subtle engraved lettering rhythm
        return GOLD[6 if tx.face == 'up' else 5 if tx.j == 0 else 4]

    b.box((2.2, 6.75, 4.35), (13.8, 7.2, 4.5), blackout_strip, skip=('south',))
    b.box((1.35, 3.6, 5.4), (1.5, 5.3, 10.6), _gold(5, 'gpu_west_trim'), skip=('east',))

    # Brushed dark-steel PCIe IO bracket on the east side
    def io_bracket(tx: Tx) -> Colour:
        if tx.face == 'east' and tx.j in (2, 4) and 1 <= tx.i <= tx.w - 2:
            return OBSIDIAN[0]  # DisplayPort / HDMI vents
        return P.IRON[4 if tx.j == 0 else 3 if tx.face == 'east' else 2]

    b.box((14.5, 1.3, 4.8), (14.85, 7.6, 11.2), io_bracket, skip=('west',))

    # Crimson/amber LED status bar along top-front edge (lit=True vibrant #FF2A3C when active)
    def led_bar(tx: Tx) -> Colour:
        if active:
            return CRIMSON[6 if tx.face == 'up' and 2 <= tx.i <= tx.w - 3 else 4]
        return CRIMSON[2 if tx.face == 'up' else 1]

    b.box((2.4, 7.5, 4.6), (10.4, 7.9, 5.2), led_bar, skip=('down',), lit=active)

    # Subtle crimson fan-hub LED accents & lower edge accent strip when active
    if active:
        hub_paint = lambda tx: CRIMSON[5 if tx.edge == 0 else 6]
        for fcx in (4.0, 8.0, 12.0):
            b.box((fcx - 0.35, 3.85, 4.38), (fcx + 0.35, 4.55, 4.5), hub_paint, skip=('south',), lit=True)
        b.box((2.8, 1.75, 4.38), (13.2, 2.05, 4.5), lambda tx: CRIMSON[4], skip=('south',), lit=True)

    return b


# ========================================================================================================================
# 2. GOLDEN PHONOGRAPH (黄金微缩留声匣)
# ========================================================================================================================

def icon_golden_phonograph() -> Canvas:
    """Miniature gramophone with dark mahogany & ivory plinth, vinyl platter, brass crank, and flared pure-gold horn."""
    return art("""
................
...GGGGF........
..GFECBBF.......
.GFEDABBEF......
.FEDABBCFFG.....
.EDABBCDEFFG....
..DCBCDDEEFG....
...CCCCDEFGG....
......CCEFFG....
.........EFG....
...kKFFkkEF.....
..efffffffeed...
..dIIIIIIIddGF..
..cddccdddc..E..
..bcbbbbbbc.....
................
""", keys(MAHOGANY, GOLD, I=P.CALCITE[5], k=OBSIDIAN[1], K=OBSIDIAN[4]))


def block_golden_phonograph(active: bool = False) -> Block:
    b = Block(_model_path('golden_phonograph', active))

    # --- Four small brass bun feet (y = 0..0.5) ---
    foot_paint = _brass(4, 'phono_foot')
    for fx in (3.2, 11.6):
        for fz in (3.2, 11.6):
            b.box((fx, 0.0, fz), (fx + 1.2, 0.5, fz + 1.2), foot_paint, skip=('up',))

    # --- Dark mahogany & ivory stepped plinth (y = 0.5..4.0) ---
    def mahogany_body(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'east', 'west'):
            if tx.edge == 0:
                return MAHOGANY[4 if tx.j == 0 else 1]
            # Ivory decorative rectangular frame inlay on cabinet faces
            if tx.edge == 1 and tx.w >= 6:
                return P.CALCITE[5 if tx.j == 1 else 4]
            if tx.face == 'north' and tx.w // 2 - 1 <= tx.i <= tx.w // 2 and tx.j == tx.h // 2:
                return GOLD[5]  # brass front escutcheon
        grain = 1 if h01('mhg', tx.face, tx.i // 2, tx.j) < 0.25 else 0
        return MAHOGANY[3 - grain]

    def plinth_trim(tx: Tx) -> Colour:
        if tx.face == 'up' and tx.edge == 1:
            return P.CALCITE[5]  # ivory top pinstripe
        return MAHOGANY[4 if tx.face == 'up' else 2 if tx.j > 0 else 3]

    b.box((3.0, 0.5, 3.0), (13.0, 1.2, 13.0), plinth_trim)
    b.box((3.4, 1.2, 3.4), (12.6, 3.4, 12.6), mahogany_body, skip=('down', 'up'))
    b.box((3.0, 3.4, 3.0), (13.0, 4.0, 13.0), plinth_trim)

    # --- Black vinyl platter & brass spindle (y = 4.0..5.2) ---
    b.box((4.2, 4.0, 4.2), (10.8, 4.25, 10.8), _brass(5, 'platter_rim'), skip=('down',))

    def vinyl_top(tx: Tx) -> Colour:
        dx, dz = tx.x - 7.5, tx.z - 7.5
        r = math.hypot(dx, dz)
        if r < 1.15:
            return CRIMSON[3] if r > 0.55 else GOLD[5]  # crimson-and-gold center label
        if r > 3.1:
            return OBSIDIAN[3]
        # Concentric microgrooves + subtle diagonal sheen
        groove = int(r * 2.2) % 2
        sheen = abs(dx + dz) < 0.75
        return OBSIDIAN[3 if sheen else (2 if groove else 0)]

    b.box(
        (4.5, 4.25, 4.5), (10.5, 4.55, 10.5),
        {'up': vinyl_top, 'side': _metal(OBSIDIAN, 1, 'vinyl_edge')},
        skip=('down',),
    )
    b.box((7.25, 4.55, 7.25), (7.75, 5.2, 7.75), _gold(5, 'spindle'), skip=('down',))

    # --- Brass hand crank on the east side ---
    b.box((12.6, 1.9, 7.4), (12.9, 2.7, 8.6), _brass(5, 'crank_plate'), skip=('west',))
    b.box((12.9, 2.15, 7.85), (14.2, 2.45, 8.15), _brass(4, 'crank_shaft'), skip=('west',))
    b.box((13.9, 1.1, 7.85), (14.2, 2.15, 8.15), _brass(4, 'crank_arm'), skip=('up',))
    b.box((14.2, 1.1, 7.8), (15.1, 1.5, 8.2), _metal(MAHOGANY, 4, 'crank_knob'), skip=('west',))

    # --- Rear-right tonearm bracket & angled tonearm ---
    b.box((10.5, 4.0, 10.5), (12.1, 5.8, 12.1), _brass(4, 'horn_base'), skip=('down',))
    arm = b.part('tonearm', ('y', 28, (11.3, 5.1, 11.3)))
    b.box((11.0, 4.9, 7.3), (11.6, 5.35, 11.3), _brass(5, 'arm_tube'), part=arm)
    b.box((10.65, 4.65, 6.6), (11.95, 5.45, 7.3), _gold(5, 'reproducer'), skip=('south',), part=arm)
    b.box((11.2, 4.35, 6.85), (11.4, 4.65, 7.05), _metal(P.IRON, 5, 'needle'), skip=('up',), part=arm)

    # --- Multi-segment flared pure-gold gramophone horn (angled forward-left via b.part) ---
    # Negative X tilts +Y toward north (-Z); positive Y rotates -Z toward west (-X).
    horn = b.part('horn', ('x', -46, (11.3, 6.2, 11.3)), ('y', 26, (11.3, 6.2, 11.3)))

    horn_gold = _gold(5, 'horn_outer', fluted=True)
    horn_inside = _gold(2, 'horn_inner')

    b.box((10.7, 5.6, 10.7), (11.9, 7.2, 11.9), horn_gold, skip=('up',), part=horn)
    b.box((10.3, 7.2, 10.3), (12.3, 8.9, 12.3), horn_gold, skip=('down', 'up'), part=horn)
    b.box((9.6, 8.9, 9.6), (13.0, 10.6, 13.0), horn_gold, skip=('down', 'up'), part=horn)
    # Upper flare: its 'up' face forms the deep shadowed bell throat visible inside the hollow mouth
    b.box(
        (8.7, 10.6, 8.7), (13.9, 12.1, 13.9),
        {'up': _gold(1, 'horn_throat'), 'all': horn_gold},
        skip=('down',), part=horn,
    )

    # Hollow morning-glory bell mouth: 4 thick fluted golden rim petals (zero overlap)
    b.box((8.0, 12.1, 8.0), (14.6, 13.3, 8.7), {'south': horn_inside, 'all': horn_gold}, part=horn)
    b.box((8.0, 12.1, 13.9), (14.6, 13.3, 14.6), {'north': horn_inside, 'all': horn_gold}, part=horn)
    b.box((8.0, 12.1, 8.7), (8.7, 13.3, 13.9), {'east': horn_inside, 'all': horn_gold}, part=horn)
    b.box((13.9, 12.1, 8.7), (14.6, 13.3, 13.9), {'west': horn_inside, 'all': horn_gold}, part=horn)

    if active:
        # Subtle lit golden glint jewels catching the light on the horn rim
        glint = lambda tx: GOLD[7 if tx.face == 'up' else 6]
        for gx, gz in ((8.05, 8.05), (13.9, 8.05), (8.05, 13.9), (13.9, 13.9)):
            b.box((gx, 13.3, gz), (gx + 0.65, 13.65, gz + 0.65), glint, skip=('down',), lit=True, part=horn)

    return b


# ========================================================================================================================
# 3. GOLDEN LION STATUE (纯金狮首像)
# ========================================================================================================================

def icon_golden_lion_statue() -> Canvas:
    """Regal sculpted pure-gold lion bust on a dark slate stepped pedestal with glowing amber eyes."""
    return art("""
................
.....GFFFFE.....
....GFGGGGFE....
...GFEGFGGFED...
..GFEGFFFFGEDC..
..FEDE0FF0EDCB..
..FEDCFFFFDDCB..
..EDCCEAACDDCA..
...DDCFEEFDCA...
...CCDDFFDDCA...
....BCCCCCCB....
....GGGGFFFE....
...ddddcccbba...
..dcdeccbbbaaa..
..bbbbbaaaaaaa..
................
""", keys(SLATE, GOLD, AMBER_GLOW, **{'0': AMBER_GLOW[4]}))


def block_golden_lion_statue(active: bool = False) -> Block:
    b = Block(_model_path('golden_lion_statue', active))

    # --- Veined dark slate marble stepped pedestal (y = 0..2.5) ---
    def slate_marble(tx: Tx) -> Colour:
        i = 2 + _bevel(tx) + (1 if tx.face == 'up' else 0)
        # Subtle pale calcite mineral vein cutting diagonally
        vein = abs((tx.x * 0.7 + tx.y * 1.4 - tx.z * 0.5) % 6.0 - 3.0)
        if vein < 0.35 and h01('sl_v', tx.face, tx.i, tx.j) < 0.7:
            return SLATE[min(5, i + 2)]
        return SLATE[i]

    b.box((3.0, 0.0, 3.5), (13.0, 1.0, 12.5), slate_marble)
    b.box((3.8, 1.0, 4.3), (12.2, 2.0, 11.7), slate_marble, skip=('down',))

    def plaque_collar(tx: Tx) -> Colour:
        if tx.face == 'north' and 2 <= tx.i <= tx.w - 3:
            return GOLD[6 if tx.i % 2 == 0 else 5]
        return GOLD[4 if tx.face == 'up' else 3]

    b.box((4.3, 2.0, 4.8), (11.7, 2.5, 11.2), plaque_collar, skip=('down',))

    # --- Sculpted heavy pure-gold lion bust (y = 2.5..13.0) ---
    def mane_paint(tx: Tx) -> Colour:
        # Layered sculpted golden mane locks radiating around the head
        i = 4 + _bevel(tx)
        if tx.face == 'up':
            i += 1
        elif tx.face == 'down':
            i -= 2
        if tx.face in ('north', 'south'):
            dx, dy = tx.x - 8.0, tx.y - 8.2
            ang = math.atan2(dy, dx)
            lock = int((ang + math.pi) / (math.pi / 6.0)) % 2
            i += 1 if lock else -1
        elif tx.face in ('west', 'east'):
            if (tx.i + tx.j) % 2 == 0:
                i += 1
            else:
                i -= 1
        return GOLD[i]

    # Neck & chest rise
    b.box((4.8, 2.5, 5.5), (11.2, 5.2, 11.0), mane_paint, skip=('down', 'up'))
    # Lower chest mane ruff cascading forward under the chin
    b.box((4.6, 3.6, 4.5), (11.4, 5.6, 5.5), mane_paint, skip=('south',))
    # Grand outer mane halo
    b.box((2.8, 5.2, 6.4), (13.2, 11.8, 11.2), mane_paint)
    # Upper crown mane crest
    b.box((4.0, 11.8, 6.8), (12.0, 13.0, 10.8), mane_paint, skip=('down',))
    # Rear mane volume
    b.box((3.8, 4.6, 11.2), (12.2, 11.2, 12.4), mane_paint, skip=('north',))
    # Cheek mane ruffs framing both sides of the face
    b.box((3.3, 5.6, 5.2), (4.9, 10.8, 6.4), mane_paint, skip=('south',))
    b.box((11.1, 5.6, 5.2), (12.7, 10.8, 6.4), mane_paint, skip=('south',))

    # Main cranium & noble face
    def face_paint(tx: Tx) -> Colour:
        i = 5 + _bevel(tx)
        if tx.face == 'north':
            # Recessed dark eye sockets around x = 5.75 and 10.25, y = 8.6
            if 7.9 <= tx.y <= 9.2 and (5.0 <= tx.x <= 6.5 or 9.5 <= tx.x <= 11.0):
                return GOLD[1]
            # Cheekbone gleam
            if 6.2 <= tx.y <= 7.8:
                i += 1
        return GOLD[i]

    b.box((4.9, 5.6, 4.4), (11.1, 10.8, 6.4), face_paint, skip=('south',))

    # Fierce overhanging brow ridge
    def brow_paint(tx: Tx) -> Colour:
        if tx.face == 'north' and abs(tx.x - 8.0) < 0.6:
            return GOLD[2]  # noble furrowed center brow
        return GOLD[6 if tx.face == 'up' else 5 if tx.j == 0 else 4]

    b.box((4.7, 9.2, 3.7), (11.3, 10.4, 4.4), brow_paint, skip=('south',))

    # Sculpted ears peeking through the crown mane
    b.box((4.2, 10.8, 5.4), (5.6, 12.2, 6.4), _gold(5, 'ear_w'), skip=('down', 'south'))
    b.box((10.4, 10.8, 5.4), (11.8, 12.2, 6.4), _gold(5, 'ear_e'), skip=('down', 'south'))

    # Nose bridge, broad muzzle with dark lion nose & whisker dimples, lower jaw
    b.box((6.6, 7.6, 3.1), (9.4, 9.2, 4.4), _gold(5, 'nose_bridge'), skip=('south', 'up'))

    def muzzle_paint(tx: Tx) -> Colour:
        if tx.face == 'north':
            if tx.j == 0 and abs(tx.x - 8.0) <= 0.9:
                return GOLD[0]  # dark sculpted lion nose tip
            if tx.j == 1 and abs(tx.x - 8.0) < 0.45:
                return GOLD[1]  # philtrum split
            if tx.j == 1 and tx.i in (1, tx.w - 2):
                return GOLD[2]  # whisker dimples
        return GOLD[5 + _bevel(tx)]

    b.box((5.7, 5.8, 2.7), (10.3, 7.6, 4.4), muzzle_paint, skip=('south',))
    b.box((6.3, 4.9, 3.4), (9.7, 5.8, 4.4), _gold(4, 'jaw'), skip=('up', 'south'))

    # Amber eyes (lit=True glowing amber when active)
    eye_paint = (
        (lambda tx: AMBER_GLOW[5 if tx.i == 0 and tx.j == 0 else 4])
        if active else
        (lambda tx: AMBER_GLOW[3 if tx.j == 0 else 1])
    )
    b.box((5.2, 8.2, 4.15), (6.3, 9.0, 4.4), eye_paint, skip=('south',), lit=active)
    b.box((9.7, 8.2, 4.15), (10.8, 9.0, 4.4), eye_paint, skip=('south',), lit=active)

    return b


# ========================================================================================================================
# 4. ARCANE ORRERY (奥术浑天仪)
# ========================================================================================================================

def icon_arcane_orrery() -> Canvas:
    """Nested golden-brass celestial gimbal rings cradling a glowing cyan-blue arcane crystal core."""
    return art("""
................
.......GF.......
....GFFGGFFG....
...F..FEED..E...
..GF.DE56E.aGE..
..F.ED4664D..E..
..E.E456653E.D..
..E.D345534D.D..
..D..D3434E..C..
..CG..DEE..B.C..
...C..DEED..B...
....CCDDDDCC....
.......ED.......
.....FEEDDC.....
....ED....CB....
................
""", keys(P.AMETHYST, GOLD, ARCANE_CYAN, a=P.AMETHYST[6]))


def _brass_ring(b: Block, part: str, cx: float, cy: float, cz: float,
                radius: float, thick: float, height: float, paint: Painter) -> None:
    """Four non-overlapping bars forming a hollow horizontal brass gimbal ring centered at (cx, cy, cz)."""
    y0, y1 = cy - height / 2, cy + height / 2
    b.box((cx - radius, y0, cz - radius), (cx + radius, y1, cz - radius + thick), paint, part=part)
    b.box((cx - radius, y0, cz + radius - thick), (cx + radius, y1, cz + radius), paint, part=part)
    b.box((cx - radius, y0, cz - radius + thick), (cx - radius + thick, y1, cz + radius - thick), paint, part=part)
    b.box((cx + radius - thick, y0, cz - radius + thick), (cx + radius, y1, cz + radius - thick), paint, part=part)


def block_arcane_orrery(active: bool = False) -> Block:
    b = Block(_model_path('arcane_orrery', active))
    cy = 8.6

    # --- Ornate 3-legged brass tripod pedestal (y = 0..3.0) ---
    b.box((6.8, 0.6, 6.8), (9.2, 2.4, 9.2), _brass(4, 'orr_hub'))
    b.box((6.2, 2.4, 6.2), (9.8, 3.0, 9.8), _gold(5, 'orr_collar'))

    leg_paint = _brass(4, 'orr_leg')
    for idx, deg in enumerate((0, 120, 240)):
        leg = b.part(f'leg_{idx}', ('y', deg, (8.0, 0.0, 8.0)))
        b.box((7.35, 0.0, 3.5), (8.65, 0.7, 5.1), leg_paint, part=leg)
        b.box((7.5, 0.7, 4.5), (8.5, 2.1, 6.9), leg_paint, skip=('down',), part=leg)

    # Lower & upper central meridian spindle + stationary outer meridian cradle ring
    b.box((7.65, 3.0, 7.65), (8.35, 3.4, 8.35), _gold(5, 'spindle_lo'), skip=('down', 'up'))
    b.box((7.65, 13.8, 7.65), (8.35, 14.9, 8.35), _gold(6, 'finial'), skip=('down',))

    meridian = _brass(5, 'meridian', ticks=True)
    # Outer vertical meridian ring in X-Y plane (x: 2.8..13.2, y: 3.4..13.8, z: 7.65..8.35)
    b.box((2.8, 3.4, 7.65), (13.2, 4.0, 8.35), meridian)
    b.box((2.8, 13.2, 7.65), (13.2, 13.8, 8.35), meridian)
    b.box((2.8, 4.0, 7.65), (3.4, 13.2, 8.35), meridian, skip=('down', 'up'))
    b.box((12.6, 4.0, 7.65), (13.2, 13.2, 8.35), meridian, skip=('down', 'up'))

    # --- Nested tilted brass gimbal rings via b.part ---
    g1 = b.part('gimbal_1', ('z', 25, (8.0, cy, 8.0)), ('x', 14, (8.0, cy, 8.0)))
    _brass_ring(b, g1, 8.0, cy, 8.0, radius=4.4, thick=0.6, height=0.7, paint=_brass(5, 'g1_ring', ticks=True))
    # Orbiting polished brass moon on Gimbal 1
    b.box((12.4, cy - 0.15, 7.85), (13.1, cy + 0.15, 8.15), _gold(5, 'm1_arm'), skip=('west',), part=g1)
    b.box((13.1, cy - 0.5, 7.5), (14.1, cy + 0.5, 8.5), _gold(6, 'moon_brass'), part=g1)

    g2 = b.part('gimbal_2', ('z', -30, (8.0, cy, 8.0)), ('x', -22, (8.0, cy, 8.0)))
    _brass_ring(b, g2, 8.0, cy, 8.0, radius=3.2, thick=0.5, height=0.6, paint=_gold(5, 'g2_ring'))
    # Orbiting amethyst moon on Gimbal 2 (glows subtly when active)
    amethyst_moon = (
        (lambda tx: P.AMETHYST[6 if tx.face == 'up' else 5])
        if active else
        _metal(P.AMETHYST, 4, 'moon_ame')
    )
    b.box((4.1, cy - 0.15, 7.85), (4.8, cy + 0.15, 8.15), _gold(5, 'm2_arm'), skip=('east',), part=g2)
    b.box((3.2, cy - 0.45, 7.55), (4.1, cy + 0.45, 8.45), amethyst_moon, lit=active, part=g2)

    # --- Floating central glowing mana-blue faceted crystal sphere ---
    core = b.part('mana_core', ('y', 45, (8.0, cy, 8.0)), ('x', 32, (8.0, cy, 8.0)))

    def core_paint(tx: Tx) -> Colour:
        ramp_c = ARCANE_CYAN if active else P.MANA
        top = len(ramp_c) - 1
        if tx.edge == 0:
            return ramp_c[top - (1 if active else 2)]
        return ramp_c[top if active else top - 1]

    # Faceted 3D crystal polyhedron (center cube + 6 raised bevel caps, zero overlap)
    b.box((6.9, cy - 1.1, 6.9), (9.1, cy + 1.1, 9.1), core_paint, lit=True, part=core)
    b.box((7.35, cy + 1.1, 7.35), (8.65, cy + 1.5, 8.65), core_paint, skip=('down',), lit=True, part=core)
    b.box((7.35, cy - 1.5, 7.35), (8.65, cy - 1.1, 8.65), core_paint, skip=('up',), lit=True, part=core)
    b.box((7.35, cy - 0.65, 6.5), (8.65, cy + 0.65, 6.9), core_paint, skip=('south',), lit=True, part=core)
    b.box((7.35, cy - 0.65, 9.1), (8.65, cy + 0.65, 9.5), core_paint, skip=('north',), lit=True, part=core)
    b.box((6.5, cy - 0.65, 7.35), (6.9, cy + 0.65, 8.65), core_paint, skip=('east',), lit=True, part=core)
    b.box((9.1, cy - 0.65, 7.35), (9.5, cy + 0.65, 8.65), core_paint, skip=('west',), lit=True, part=core)

    if active:
        # Glowing arcane rune pips at the 4 cardinal points of Gimbal 1
        pip = lambda tx: ARCANE_CYAN[5]
        b.box((7.7, cy - 0.35, 3.45), (8.3, cy + 0.35, 3.6), pip, skip=('south',), lit=True, part=g1)
        b.box((7.7, cy - 0.35, 12.4), (8.3, cy + 0.35, 12.55), pip, skip=('north',), lit=True, part=g1)

    return b


# ========================================================================================================================
# 5. JEWELED MUSIC EGG (皇家镶钻音乐彩蛋)
# ========================================================================================================================

def icon_jeweled_music_egg() -> Canvas:
    """Imperial sapphire-blue & 24k gold filigree Fabergé egg studded with diamonds on a golden stand."""
    return art("""
................
.......GF.......
......GFFG......
.....feFGdc.....
....f0eFEd0b....
....eefFEdcb....
....GF0GG0FE....
....edEFD0cb....
....d0cEDbba....
.....ccEDaa.....
......CFFB......
.......ED.......
.....GFEEFD.....
....FE.ED.DC....
....DC....CB....
................
""", keys(ROYAL_BLUE, GOLD, **{'0': DIAMOND[5]}))


def block_jeweled_music_egg(active: bool = False) -> Block:
    b = Block(_model_path('jeweled_music_egg', active))

    # --- Golden tripod stand (y = 0..2.2) ---
    b.box((5.2, 0.0, 5.2), (10.8, 0.55, 10.8), _gold(4, 'egg_ring'))
    b.box((6.4, 1.5, 6.4), (9.6, 2.2, 9.6), _gold(5, 'egg_cup'))

    leg_gold = _gold(5, 'egg_leg')
    for idx, deg in enumerate((0, 120, 240)):
        leg = b.part(f'tripod_{idx}', ('y', deg, (8.0, 0.0, 8.0)))
        b.box((7.45, 0.0, 4.4), (8.55, 0.6, 5.6), leg_gold, part=leg)
        b.box((7.55, 0.6, 5.0), (8.45, 2.0, 6.4), leg_gold, skip=('down',), part=leg)

    # --- Royal-blue enamel & gold filigree painter with pale diamond glints ---
    def enamel_filigree(tx: Tx) -> Colour:
        if tx.face == 'up':
            return GOLD[5] if tx.edge == 0 else ROYAL_BLUE[4]
        if tx.face == 'down':
            return ROYAL_BLUE[1]
        # Gold vertical seam ribs & diagonal filigree diamond lattice
        if tx.i == 0 or tx.i == tx.w - 1:
            return GOLD[5 if tx.i == 0 else 3]
        if tx.j == 0 or tx.j == tx.h - 1:
            return GOLD[5 if tx.j == 0 else 3]
        if (tx.i + tx.j) % 3 == 0:
            return DIAMOND[5] if (tx.i * 3 + tx.j) % 2 == 0 else GOLD[5]
        return ROYAL_BLUE[4 if tx.i < tx.w // 2 else 3 if tx.j < tx.h // 2 else 2]

    def jewel_band(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'west', 'east') and tx.i % 2 == 1:
            return DIAMOND[5 if tx.j == 0 else 3]
        return GOLD[6 if tx.face == 'up' else 5 if tx.j == 0 else 3]

    # Lower half of the Fabergé egg (y = 2.2..6.8)
    b.box((5.6, 2.2, 5.6), (10.4, 3.4, 10.4), enamel_filigree, skip=('down', 'up'))
    b.box((4.7, 3.4, 4.7), (11.3, 5.8, 11.3), enamel_filigree, skip=('down', 'up'))
    b.box((4.5, 5.8, 4.5), (11.5, 6.8, 11.5), jewel_band)

    # --- Upper egg dome: 4 hinged golden-blue petals that tilt outward when active ---
    inner_gold = _gold(6, 'petal_lining')
    if active:
        p_n = b.part('petal_n', ('x', -48, (8.0, 6.8, 4.7)))
        p_s = b.part('petal_s', ('x', 48, (8.0, 6.8, 11.3)))
        p_w = b.part('petal_w', ('z', 48, (4.7, 6.8, 8.0)))
        p_e = b.part('petal_e', ('z', -48, (11.3, 6.8, 8.0)))
    else:
        p_n = p_s = p_w = p_e = ''

    # North petal (3 stepped tiers)
    b.box((4.7, 6.8, 4.7), (11.3, 8.8, 5.5), {'south': inner_gold, 'all': enamel_filigree}, part=p_n)
    b.box((5.5, 8.8, 5.5), (10.5, 10.3, 6.3), {'south': inner_gold, 'all': enamel_filigree}, part=p_n)
    b.box((6.4, 10.3, 6.4), (9.6, 11.0, 7.2), {'south': inner_gold, 'all': jewel_band}, part=p_n)

    # South petal
    b.box((4.7, 6.8, 10.5), (11.3, 8.8, 11.3), {'north': inner_gold, 'all': enamel_filigree}, part=p_s)
    b.box((5.5, 8.8, 9.7), (10.5, 10.3, 10.5), {'north': inner_gold, 'all': enamel_filigree}, part=p_s)
    b.box((6.4, 10.3, 8.8), (9.6, 11.0, 9.6), {'north': inner_gold, 'all': jewel_band}, part=p_s)

    # West petal (fits cleanly between N & S with zero overlap when closed)
    b.box((4.7, 6.8, 5.5), (5.5, 8.8, 10.5), {'east': inner_gold, 'all': enamel_filigree}, part=p_w)
    b.box((5.5, 8.8, 6.3), (6.3, 10.3, 9.7), {'east': inner_gold, 'all': enamel_filigree}, part=p_w)
    b.box((6.4, 10.3, 7.2), (7.2, 11.0, 8.8), {'east': inner_gold, 'all': jewel_band}, part=p_w)

    # East petal
    b.box((10.5, 6.8, 5.5), (11.3, 8.8, 10.5), {'west': inner_gold, 'all': enamel_filigree}, part=p_e)
    b.box((9.7, 8.8, 6.3), (10.5, 10.3, 9.7), {'west': inner_gold, 'all': enamel_filigree}, part=p_e)
    b.box((8.8, 10.3, 7.2), (9.6, 11.0, 8.8), {'west': inner_gold, 'all': jewel_band}, part=p_e)

    if not active:
        # Imperial gold & diamond crown finial plugging the closed apex
        b.box((7.2, 10.3, 7.2), (8.8, 11.2, 8.8), _gold(5, 'finial_base'))
        b.box((7.55, 11.2, 7.55), (8.45, 12.1, 8.45), lambda tx: DIAMOND[5] if tx.face == 'up' else GOLD[6], skip=('down',))
    else:
        # Inner velvet & gold music-box stage + glowing golden songbird perched inside!
        b.box((6.2, 6.8, 6.2), (9.8, 7.35, 9.8), _gold(5, 'bird_stage'), skip=('down',))
        b.box((7.75, 7.35, 7.75), (8.25, 7.8, 8.25), _gold(4, 'bird_perch'), skip=('down', 'up'))

        bird_glow = lambda tx: GOLD[7 if tx.face == 'up' else 6 if tx.j == 0 else 5]
        # Plump songbird body
        b.box((7.1, 7.8, 7.0), (8.9, 9.1, 9.2), bird_glow, lit=True)
        # Raised head with dark jewel eyes
        def bird_head(tx: Tx) -> Colour:
            if tx.face in ('west', 'east') and tx.i == 0 and tx.j == 0:
                return OBSIDIAN[0]
            return GOLD[7 if tx.face == 'up' else 6]

        b.box((7.4, 9.1, 6.6), (8.6, 10.1, 7.8), bird_head, skip=('down',), lit=True)
        # Tiny sparkling diamond-gold beak pointing north
        b.box((7.75, 9.3, 6.0), (8.25, 9.7, 6.6), lambda tx: DIAMOND[5], skip=('south',), lit=True)
        # Upturned golden tail feather
        b.box((7.5, 8.6, 9.2), (8.5, 9.7, 10.2), bird_glow, skip=('north',), lit=True)

        # Two spread singing wings angled upward via b.part
        ww = b.part('wing_w', ('z', 28, (7.1, 8.8, 8.1)))
        we = b.part('wing_e', ('z', -28, (8.9, 8.8, 8.1)))
        b.box((5.6, 8.5, 7.3), (7.1, 9.0, 9.0), bird_glow, skip=('east',), lit=True, part=ww)
        b.box((8.9, 8.5, 7.3), (10.4, 9.0, 9.0), bird_glow, skip=('west',), lit=True, part=we)

    return b


# ========================================================================================================================
# 6. AMBER RELIQUARY (初代原株琥珀圣匣)
# ========================================================================================================================

def icon_amber_reliquary() -> Canvas:
    """Heavy lead & brass framed crystal reliquary glowing with a suspended deep-blue crystalline blossom inside."""
    return art("""
................
......EFFE......
....dEddddEd....
...dEccccccEd...
...cgggggggcc...
...cgg545gggc...
...Eg35653gEc...
...cg45654ggc...
...cgg242gggc...
...Eg.121.gEc...
...cggg2ggggc...
...cggggggggc...
...dEccccccEd...
..dEEddddddEEd..
..bbbbbbbbbbbb..
................
""", keys(LEAD, BRASS, P.MANA, g=mix(ARCANE_CYAN[4], LEAD[2], 0.55)))


def block_amber_reliquary(active: bool = False) -> Block:
    b = Block(_model_path('amber_reliquary', active))

    # --- Heavy dark-lead & brass reinforced frame (y = 0..12.6, open windows) ---
    def lead_brass_cap(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'west', 'east'):
            if tx.i in (0, tx.w - 1):
                return BRASS[5 if tx.j == 0 else 4]
            if tx.j == 0:
                return BRASS[4]
        elif tx.face == 'up' and tx.edge == 1:
            return BRASS[4]
        return LEAD[3 + _bevel(tx)]

    def pillar_paint(tx: Tx) -> Colour:
        # Dark forged lead pillar with brass clamp bands at intervals
        if tx.j in (1, 4, 6):
            return BRASS[5 if tx.i == 0 else 4]
        return LEAD[3 if tx.i == 0 else 2]

    # Stepped base plinth & containment floor
    b.box((2.6, 0.0, 2.6), (13.4, 1.1, 13.4), lead_brass_cap)
    b.box((3.4, 1.1, 3.4), (12.6, 1.8, 12.6), _brass(4, 'rel_stage'), skip=('down',))

    # Four stout corner pillars framing wide open viewing windows
    for px in (3.0, 11.6):
        for pz in (3.0, 11.6):
            b.box((px, 1.8, pz), (px + 1.4, 9.6, pz + 1.4), pillar_paint, skip=('down', 'up'))

    # Heavy reinforced upper cap, seal collar & carry bail handle
    b.box((2.8, 9.6, 2.8), (13.2, 10.6, 13.2), lead_brass_cap)
    b.box((4.6, 10.6, 4.6), (11.4, 11.3, 11.4), _brass(4, 'rel_crown'), skip=('down',))
    b.box((6.0, 11.3, 7.5), (6.7, 12.1, 8.5), _brass(5, 'bail_l'), skip=('down', 'up'))
    b.box((9.3, 11.3, 7.5), (10.0, 12.1, 8.5), _brass(5, 'bail_r'), skip=('down', 'up'))
    b.box((6.0, 12.1, 7.5), (10.0, 12.7, 8.5), _brass(5, 'bail_top'))

    # Small brass containment emitters pointing toward the suspended blossom
    b.box((7.4, 1.8, 7.4), (8.6, 2.4, 8.6), _brass(5, 'emit_lo'), skip=('down',))
    b.box((7.4, 9.0, 7.4), (8.6, 9.6, 8.6), _brass(5, 'emit_hi'), skip=('up',))

    # --- Translucent crystal containment chamber ---
    glass_sh = b.sheet('glass', layer='minecraft:translucent')

    def crystal_glass(tx: Tx) -> Colour:
        tint = ARCANE_CYAN[5] if active else ARCANE_CYAN[4]
        if tx.edge == 0:
            return (tint[0], tint[1], tint[2], 135)
        # Diagonal crystal sheen streak across the pane
        if (tx.i + tx.j) in (3, 4) and tx.face in ('north', 'south', 'west', 'east'):
            return (225, 245, 255, 110)
        return (tint[0], tint[1], tint[2], 46)

    b.box((4.4, 1.85, 4.4), (11.6, 9.55, 11.6), crystal_glass, skip=('down', 'up'), sheet=glass_sh)

    # --- Suspended glowing deep-blue/violet crystalline arcane flower (lit=True) ---
    def stem_paint(tx: Tx) -> Colour:
        return P.CRYSTAL[5 if active else 3] if tx.j % 2 == 0 else P.MANA[4 if active else 2]

    def core_paint(tx: Tx) -> Colour:
        if active:
            return ARCANE_CYAN[6] if tx.edge > 0 else P.MANA[5]
        return P.MANA[5] if tx.edge > 0 else P.MANA[3]

    def petal_paint(tx: Tx) -> Colour:
        if active:
            return ARCANE_CYAN[5] if tx.j == 0 else P.MANA[5 if tx.j == 1 else 4]
        return P.MANA[4] if tx.j == 0 else P.AMETHYST[5 if tx.j == 1 else 4]

    # Floating stem & glowing blossom heart
    b.box((7.65, 3.6, 7.65), (8.35, 5.5, 8.35), stem_paint, skip=('up',), lit=True)
    b.box((7.2, 5.5, 7.2), (8.8, 6.8, 8.8), core_paint, lit=True)

    # 4 tilted crystalline blossom petals blooming outward around the heart
    fp_n = b.part('flower_n', ('x', -38, (8.0, 5.8, 7.4)))
    fp_s = b.part('flower_s', ('x', 38, (8.0, 5.8, 8.6)))
    fp_w = b.part('flower_w', ('z', 38, (7.4, 5.8, 8.0)))
    fp_e = b.part('flower_e', ('z', -38, (8.6, 5.8, 8.0)))

    b.box((7.2, 5.7, 6.8), (8.8, 8.2, 7.4), petal_paint, lit=True, part=fp_n)
    b.box((7.2, 5.7, 8.6), (8.8, 8.2, 9.2), petal_paint, lit=True, part=fp_s)
    b.box((6.8, 5.7, 7.2), (7.4, 8.2, 8.8), petal_paint, lit=True, part=fp_w)
    b.box((8.6, 5.7, 7.2), (9.2, 8.2, 8.8), petal_paint, lit=True, part=fp_e)

    # Two slender crystalline leaves angled off the floating stem
    leaf_l = b.part('leaf_l', ('y', 45, (8.0, 4.4, 8.0)), ('z', 46, (7.6, 4.4, 8.0)))
    leaf_r = b.part('leaf_r', ('y', 45, (8.0, 4.4, 8.0)), ('z', -46, (8.4, 4.4, 8.0)))
    b.box((6.3, 4.2, 7.65), (7.65, 4.65, 8.35), stem_paint, lit=True, part=leaf_l)
    b.box((8.35, 4.2, 7.65), (9.7, 4.65, 8.35), stem_paint, lit=True, part=leaf_r)

    if active:
        # Floating luminous arcane pollen motes suspended inside the crystal chamber
        mote = lambda tx: ARCANE_CYAN[6]
        for mx, my, mz in ((5.8, 7.4, 5.9), (10.0, 6.6, 6.0), (6.0, 4.8, 9.9), (9.8, 7.9, 9.8)):
            b.box((mx, my, mz), (mx + 0.45, my + 0.45, mz + 0.45), mote, lit=True)

    return b


# --- Public registry & verification -------------------------------------------------------------------------------------

ICONS: dict[str, Callable[[], Canvas]] = {
    'btx_pro_9000': icon_btx_pro_9000,
    'golden_phonograph': icon_golden_phonograph,
    'golden_lion_statue': icon_golden_lion_statue,
    'arcane_orrery': icon_arcane_orrery,
    'jeweled_music_egg': icon_jeweled_music_egg,
    'amber_reliquary': icon_amber_reliquary,
}

BLOCKS: dict[str, Callable[[bool], Block]] = {
    'btx_pro_9000': block_btx_pro_9000,
    'golden_phonograph': block_golden_phonograph,
    'golden_lion_statue': block_golden_lion_statue,
    'arcane_orrery': block_arcane_orrery,
    'jeweled_music_egg': block_jeweled_music_egg,
    'amber_reliquary': block_amber_reliquary,
}


def self_test() -> None:
    assert tuple(ICONS) == MYTHIC_IDS
    assert tuple(BLOCKS) == MYTHIC_IDS
    assert set(MYTHIC_IDS) == HAS_ACTIVE

    for name in MYTHIC_IDS:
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
            # Verify flush base on y = 0 and compact fit within the 1-block showcase footprint
            bounds = [blk._bounds(el, part) for _, el, part in blk.elements]
            min_y = min(el['from'][1] for el in bounds)
            assert abs(min_y) < 1e-4, f'{name} (active={active}): not flush on y=0 (min_y={min_y})'
            max_y = max(el['to'][1] for el in bounds)
            assert max_y <= 16.0, f'{name} (active={active}): taller than 16 ({max_y})'
