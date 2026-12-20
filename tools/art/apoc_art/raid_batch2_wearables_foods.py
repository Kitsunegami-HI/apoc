"""Batch 2 apoc-raid wearables & gag-food pixel art and 3D voxel block models.

Exports:
  FOOD_ICONS        4 crisp 16x16 food/gag-consumable icons:
                      - 'explosive_dish'         ornate white-and-gold glowing fried-rice dish
                      - 'doctor_kettle'          glossy sky-blue electric kettle with white triangle emblem
                      - 'doctor_kettle_noodles'  crispy golden-yellow wavy dry instant-noodle brick
                      - 'doctor_kettle_pouring'  tilted blue kettle pouring hot water arc with steam puffs
  BOWL_ICON         16x16 ceramic blue-and-white striped rice bowl icon
  BOWL_BLOCK        3D hollow porcelain rice bowl Block(active) (x,z in 4..12, y in 0..6, flush on y=0)
  MANGO_BOX_ICON    16x16 kraft cardboard ripe-mango fruit-carton icon
  MANGO_BOX_LOWER   lower half of the 2-block-tall high-DPI (px=4) cardboard mango box (y=0..16)
  MANGO_BOX_UPPER   upper half of the 2-block-tall high-DPI (px=4) cardboard mango box with「完熟芒果」+ peephole
"""
from __future__ import annotations

import math
from typing import Callable

from PIL import Image

from .blockmodel import FACES, SIDES, Block, Painter, Sheet, Tx, _num, no_flicker
from .icons import art, ink_outline, keys
from .palette import Ramp, ramp, rgb
from .px import CLEAR, Canvas, Colour, h01, mix

MODEL_NS = 'apoc_raid:block/collectible/'

# --- Palettes (dark -> light, hue-shifted) ------------------------------------------------------------------------------

GOLD = ramp('b2_gold', '#4a2b07', '#7a4b0e', '#ad7216', '#de9d22', '#f7c53b', '#ffe478', '#fff7bd', '#ffffeb')
PORCELAIN = ramp('b2_porcelain', '#6b778c', '#98a7bd', '#c2cfde', '#dde6f0', '#eef3f9', '#f4f7fb', '#ffffff')
SKY_BLUE = ramp('b2_sky_blue', '#112c5c', '#1b478f', '#2665bf', '#3a86e8', '#68aff7', '#a6d4ff', '#dff0ff')
KETTLE_BLACK = ramp('b2_kettle_black', '#0e1014', '#1a1e26', '#2a303b', '#414a59', '#616c7d')
CHROME = ramp('b2_chrome', '#323a45', '#556170', '#8391a3', '#b3c0cf', '#dce6f0', '#f5f9fc')
NOODLE = ramp('b2_noodle', '#5c3108', '#8c4f12', '#bf781c', '#e6a32c', '#facc52', '#ffea8a', '#fff8c4')
WATER = ramp('b2_water', '#1e7ba3', '#3db4db', '#7ce2fa', '#c4f6ff', '#f0fdff')
STEAM = ramp('b2_steam', '#a8b8c8', '#cfdce8', '#e8f1f8', '#ffffff')

KRAFT = ramp('b2_kraft', '#5c3c1e', '#754f2a', '#8f6537', '#a87b47', '#c4955c', '#d4aa72', '#e3c18f')
TAPE = ramp('b2_tape', '#96764c', '#b39162', '#cca978', '#dfc092', '#eed5ab')
CARTON_GREEN = ramp('b2_carton_green', '#0f3619', '#195426', '#247536', '#339948', '#54bd66', '#8ae096')
CARTON_RED = ramp('b2_carton_red', '#520d10', '#821519', '#b51e22', '#db2e2c', '#f55442', '#ff8a70')
MANGO_GOLD = ramp('b2_mango_gold', '#7a3b08', '#b85c0e', '#e88215', '#faaf23', '#ffd53d', '#fff08a')
SCALLION = ramp('b2_scallion', '#1c5c26', '#35943f', '#66cc5e')


# --- High-DPI Block & Sheet (for crisp 56x64 mango-box faces) -----------------------------------------------------------

class _HiResSheet(Sheet):
    """Sheet supporting up to 512x512 atlases so high-DPI block faces pack on a single texture."""

    def pack(self) -> tuple[int, list[Image.Image]]:
        unique: dict[bytes, list] = {}
        for spec, dims, images in self.tiles:
            key = b''.join(im.tobytes() for im in images) + repr(images[0].size).encode()
            unique.setdefault(key, [images, []])[1].append((spec, dims))
        todo = sorted(unique.values(), key=lambda t: (-t[0][0].height, -t[0][0].width))
        for size in (16, 32, 64, 128, 256, 512):
            places = self._shelves([t[0][0].size for t in todo], size)
            if places:
                break
        else:
            raise ValueError(f'{self.name}: too much for a 512 sheet')
        ground = self._ground(todo)
        if self.layer:
            first = todo[0][0][0]
            ground = (*first.convert('RGB').resize((1, 1), Image.BOX).getpixel((0, 0)), 1)
            for images, _ in todo:
                for im in images:
                    im.putalpha(im.getchannel('A').point(lambda a: max(1, a)))
        frames = [Image.new('RGBA', (size, size), ground) for _ in range(self.frames)]
        for (images, uses), (x, y) in zip(todo, places):
            for frame, im in zip(frames, images):
                for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
                    frame.paste(im, (x + dx, y + dy))
            for spec, (dw, dh) in uses:
                k = 16 / size
                spec['uv'] = [_num(x * k), _num(y * k), _num((x + dw) * k), _num((y + dh) * k)]
        return size, frames


class _HiResBlock(Block):
    """Block painting each face at ``px`` texels per Minecraft unit (e.g. px=4 -> 56x64 on a 14x16 face)."""

    def __init__(self, path: str, px: int = 4):
        super().__init__(path)
        self.px = px

    def sheet(self, name: str, frames: int = 1, ticks: int = 1, blend: bool = False, layer: str = '') -> str:
        self.sheets[name] = _HiResSheet(name, frames, ticks, blend, layer)
        return name

    def box(self, lo, hi, paint: Painter | dict, only=FACES, skip=(), lit: bool = False, turn=None, sheet: str = '',
            shade: bool = True, part: str = '') -> None:
        if sheet not in self.sheets:
            self.sheet(sheet)
        sh = self.sheets[sheet]
        faces = {}
        for face in FACES:
            if face not in only or face in skip:
                continue
            p = paint
            if isinstance(paint, dict):
                p = paint.get(face) or (paint.get('side') if face in SIDES else None) or paint.get('all')
                if p is None:
                    continue
            dims = self._dims(face, lo, hi)
            sdims = (dims[0] * self.px, dims[1] * self.px)
            w, h = (max(1, math.ceil(d - 1e-6)) for d in sdims)
            images = [self._tile_hi(face, lo, hi, w, h, p, f, self.px) for f in range(sh.frames)]
            spec = {'uv': None, 'texture': '#' + (sheet or 'all')}
            if turn is None and not part and self._on_edge(face, lo, hi):
                spec['cullface'] = face
            sh.tiles.append((spec, sdims, images))
            faces[face] = spec
        el = {'from': [_num(v) for v in lo], 'to': [_num(v) for v in hi]}
        if turn:
            axis, angle, origin = turn
            el['rotation'] = {'origin': [_num(v) for v in origin], 'axis': axis, 'angle': angle}
        if lit or not shade:
            el['shade'] = False
        if lit:
            el['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
        elif part or min(lo) < 0 or max(hi) > 16:
            el['neoforge_data'] = {'ambient_occlusion': False}
        el['faces'] = faces
        self.elements.append((sheet, el, part))

    @staticmethod
    def _tile_hi(face, lo, hi, w, h, paint: Painter, frame: int, px: int) -> Image.Image:
        im = Image.new('RGBA', (w, h))
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        for j in range(h):
            for i in range(w):
                a, b = (i + 0.5) / px, (j + 0.5) / px
                x, y, z = {'north': (x1 - a, y1 - b, z0), 'south': (x0 + a, y1 - b, z1),
                           'west': (x0, y1 - b, z0 + a), 'east': (x1, y1 - b, z1 - a),
                           'up': (x0 + a, y1, z0 + b), 'down': (x0 + a, y0, z1 - b)}[face]
                c = paint(Tx(face, i, j, w, h, x, y, z, frame))
                if c is not None:
                    im.putpixel((i, j), c)
        return im


# ========================================================================================================================
# 1. FOOD_ICONS (4 crisp 16x16 icons)
# ========================================================================================================================

def icon_explosive_dish() -> Canvas:
    """Ornate white-and-gold dish heaped with golden-glowing fried rice and bright golden sparkle rays rising off top."""
    # Base dish + heaped fried rice mound (outlined cleanly with ink_outline)
    c = art("""
................
................
................
................
................
......gfhg......
....gfgghfeg....
...fgsfggfrfe...
..efgfhffgsfde..
.GfeedeedeedefG.
.EFFGfeefeeGFFE.
..DFFFeFFeEEED..
...BDDDDCCCCB...
.....CDeeCC.....
......BBBB......
................
""", keys(GOLD, PORCELAIN, s=SCALLION[2], r=CARTON_RED[4]))

    # Overlay radiant golden-white light rays and floating sparkles rising off the hot glowing dish
    glow_hi = GOLD[7]
    glow_mid = GOLD[6]
    glow_warm = GOLD[5]
    glow_soft = (*GOLD[5][:3], 185)

    # Central upward burst & diagonal golden rays
    for x, y, col in (
        # Center vertical beam
        (7, 1, glow_mid), (8, 1, glow_mid),
        (7, 2, glow_hi), (8, 2, glow_hi),
        (7, 3, glow_hi), (8, 3, glow_mid),
        (7, 4, glow_warm), (8, 4, glow_hi),
        # Left diagonal ray
        (3, 1, glow_soft), (4, 2, glow_mid), (5, 3, glow_hi), (5, 4, glow_warm),
        # Right diagonal ray
        (12, 1, glow_soft), (11, 2, glow_mid), (10, 3, glow_hi), (10, 4, glow_warm),
        # Crisp 4-point sparkle stars flanking the rays
        (2, 4, glow_mid), (1, 5, glow_soft), (2, 5, glow_hi), (3, 5, glow_soft), (2, 6, glow_mid),
        (13, 3, glow_mid), (12, 4, glow_soft), (13, 4, glow_hi), (14, 4, glow_soft), (13, 5, glow_mid),
        # Warm rim halo right on top of the rice peak
        (6, 4, glow_soft), (9, 4, glow_soft),
    ):
        c.put(x, y, col)
    return c


def icon_doctor_kettle() -> Canvas:
    """Glossy sky-blue electric kettle: chrome lid & black knob, black spout & handle, power base, white triangle."""
    # Lowercase = SKY_BLUE (a..g), Uppercase = KETTLE_BLACK (A..E), Digits = CHROME (0..5), W = white triangle emblem
    return art("""
................
......EDC.......
....3555432.....
.DC.1222110BEEE.
.CD.gfddcccB..D.
..C.gfddcccB..C.
....gfddcccB..C.
....gfedccbB..C.
....gfWdccbB..C.
...gfWWWccbB..C.
...gWWWWWbbB.DC.
...efedccbbBBB..
...DCCCCCCCBBA..
...CCBBBBBBBBA..
....BBBBBBBB....
................
""", keys(SKY_BLUE, KETTLE_BLACK, CHROME, W=PORCELAIN[6]))


def icon_doctor_kettle_noodles() -> Canvas:
    """Crispy golden-yellow wavy dry instant-noodle brick (phase 1 dry ramen)."""
    return art("""
................
................
................
...deffefedc....
..dfcbefgfbec...
..gfdebcdfgfed..
..bdgfecbdgfed..
..efcbdgfgcbdc..
..dfgfbcbdgfec..
..bdcfggfcbdcb..
..dfcbdfcbdgbc..
..cefgfcbdcfbc..
...cbddccbbbc...
..............e.
................
................
""", keys(NOODLE))


def icon_doctor_kettle_pouring() -> Canvas:
    """Tilted glossy blue electric kettle pouring a bright hot water arc with white steam puffs rising from the spout."""
    # Draw tilted kettle + water stream first (outlined)
    c = art("""
................
................
..........ED....
.........4543...
.......ef3210C..
......gfedccB.E.
.....CgfWdcBB.D.
....DCgWWWcB..C.
...34.efedcc.DC.
..24...ddccBBB..
..34....ccBB....
.13......B......
.24.............
.13.3...........
..2.............
................
""", keys(SKY_BLUE, KETTLE_BLACK, WATER, W=PORCELAIN[6], **{'0': CHROME[0], '1': CHROME[1], '2': CHROME[2], '3': CHROME[3], '4': CHROME[4], '5': CHROME[5]}))

    # Re-paint the pouring water arc cleanly in luminous water blues/whites so it sparkles brightly
    for x, y, col in (
        (4, 7, WATER[3]), (3, 8, WATER[4]), (4, 8, WATER[2]),
        (2, 9, WATER[4]), (3, 9, WATER[2]),
        (2, 10, WATER[3]), (3, 10, WATER[1]),
        (1, 11, WATER[4]), (2, 11, WATER[2]),
        (1, 12, WATER[3]), (2, 12, WATER[1]),
        (1, 13, WATER[2]), (2, 13, WATER[4]), (4, 13, WATER[3]),
        (2, 14, WATER[1]),
    ):
        c.put(x, y, col)

    # Clean curling white steam puffs rising above the spout and hot stream (no stray dark outline specks inside)
    s_hi = STEAM[3]
    s_mid = STEAM[2]
    s_soft = (*STEAM[1][:3], 195)
    for x, y, col in (
        (3, 1, s_soft), (4, 1, s_mid),
        (2, 2, s_mid), (3, 2, s_hi), (4, 2, s_mid), (5, 2, s_soft),
        (2, 3, s_soft), (3, 3, s_hi), (4, 3, s_hi), (5, 3, s_mid),
        (3, 4, s_mid), (4, 4, s_hi), (5, 4, s_soft),
        (2, 5, s_soft), (3, 5, s_mid),
    ):
        c.put(x, y, col)
    return c


FOOD_ICONS: dict[str, Callable[[], Canvas]] = {
    'explosive_dish': icon_explosive_dish,
    'doctor_kettle': icon_doctor_kettle,
    'doctor_kettle_noodles': icon_doctor_kettle_noodles,
    'doctor_kettle_pouring': icon_doctor_kettle_pouring,
}


# ========================================================================================================================
# 2. BLUE_WHITE_BOWL (蓝白碗: 16x16 icon + hollow striped 3D Block)
# ========================================================================================================================

def BOWL_ICON() -> Canvas:
    """Classic ceramic rice bowl painted with crisp alternating horizontal sky-blue and glossy porcelain-white stripes."""
    # Lowercase = SKY_BLUE (a..g), Uppercase = PORCELAIN (A..G)
    return art("""
................
................
................
................
...GGGGGGGGGG...
..GFFEDDDCCCFG..
..fedddccccbba..
..GFFFFEEEEDDC..
..fedddccccbba..
...GFFFEEEDDC...
...feddcccbaa...
....GFFEDDCC....
.....DCCBBB.....
.....BBBBAA.....
................
................
""", keys(SKY_BLUE, PORCELAIN))


def _bowl_exterior_painter(tx: Tx) -> Colour:
    """Alternating horizontal sky-blue (#3a86e8) and glossy porcelain-white (#f4f7fb) stripes wrapping all 4 sides."""
    # Use world Y band so stripes align seamlessly across all 4 walls and the lower curve box (y=1..6):
    # y in 5..6 -> blue, 4..5 -> white, 3..4 -> blue, 2..3 -> white, 1..2 -> blue
    band = int(math.floor(tx.y))
    is_blue = (band % 2) == 1
    face_shift = {'north': 0, 'west': 0, 'east': -1, 'south': -1, 'up': 1, 'down': -2}[tx.face]
    # Subtle glossy specular glint near left edge of each outer face
    glint = 1 if (tx.w >= 4 and tx.i == 1) else 0
    if is_blue:
        return SKY_BLUE[3 + face_shift + glint]
    return PORCELAIN[5 + face_shift + (1 if glint else 0)]


def _bowl_interior_painter(tx: Tx) -> Colour:
    """Glossy porcelain-white hollow interior with gentle ambient-occlusion darkening toward the bottom."""
    if tx.face == 'up':
        # Recessed bottom of the hollow cavity (y=2)
        dist = max(abs(tx.x - 8.0), abs(tx.z - 8.0))
        return PORCELAIN[4 if dist > 2.0 else 5]
    # Inner vertical wall: brighter near the top rim (y=6), softer cool ceramic shadow near the floor (y=2)
    depth = max(0, min(3, int(6.0 - tx.y)))
    face_shift = 0 if tx.face in ('south', 'east') else -1
    return PORCELAIN[5 - (depth // 2) + face_shift]


def _bowl_rim_painter(tx: Tx) -> Colour:
    """Glossy porcelain-white top rim lip with a crisp sky-blue outer accent on the outermost corners."""
    edge_out = abs(tx.x - 8.0) > 3.5 or abs(tx.z - 8.0) > 3.5
    return PORCELAIN[6 if edge_out else 5]


def _bowl_foot_painter(tx: Tx) -> Colour:
    """Porcelain ceramic base foot ring sitting flush on y=0."""
    if tx.face == 'down':
        dist = max(abs(tx.x - 8.0), abs(tx.z - 8.0))
        return PORCELAIN[2 if dist < 1.8 else 4]
    face_shift = {'north': 0, 'west': 0, 'east': -1, 'south': -1, 'up': 1}[tx.face]
    return PORCELAIN[4 + face_shift]


def BOWL_BLOCK(active: bool = False) -> Block:
    """Hollow blue-and-white striped ceramic rice bowl (x,z in 4..12, y in 0..6, flush on y=0)."""
    path = MODEL_NS + ('blue_white_bowl_active' if active else 'blue_white_bowl')
    b = Block(path)

    # 1. Base foot ring (y = 0..1, centered x,z in 5..11) — sits flush on y = 0
    b.box((5, 0, 5), (11, 1, 11), _bowl_foot_painter, skip=('up',))

    # 2. Bowl bottom floor (y = 1..2, x,z in 4..12)
    #    - 'up' face is the glossy white interior floor; sides carry the bottom sky-blue stripe; 'down' is porcelain glaze
    b.box((4, 1, 4), (12, 2, 12), {
        'up': _bowl_interior_painter,
        'down': lambda tx: PORCELAIN[3],
        'side': _bowl_exterior_painter,
    })

    # 3. Four thick porcelain rim walls (y = 2..6) creating a true hollow 6x6x4 interior cavity (x,z in 5..11)
    #    North & South walls span full x=4..12; West & East walls span z=5..11 -> zero overlap / zero z-fighting!
    b.box((4, 2, 4), (12, 6, 5), {
        'north': _bowl_exterior_painter,
        'west': _bowl_exterior_painter,
        'east': _bowl_exterior_painter,
        'south': _bowl_interior_painter,
        'up': _bowl_rim_painter,
    }, skip=('down',))

    b.box((4, 2, 11), (12, 6, 12), {
        'south': _bowl_exterior_painter,
        'west': _bowl_exterior_painter,
        'east': _bowl_exterior_painter,
        'north': _bowl_interior_painter,
        'up': _bowl_rim_painter,
    }, skip=('down',))

    b.box((4, 2, 5), (5, 6, 11), {
        'west': _bowl_exterior_painter,
        'east': _bowl_interior_painter,
        'up': _bowl_rim_painter,
    }, skip=('north', 'south', 'down'))

    b.box((11, 2, 5), (12, 6, 11), {
        'east': _bowl_exterior_painter,
        'west': _bowl_interior_painter,
        'up': _bowl_rim_painter,
    }, skip=('north', 'south', 'down'))

    if active:
        # Subtle luminous porcelain-blue gleam motes hovering above the rim when active
        gleam_w = lambda tx: PORCELAIN[6]
        gleam_b = lambda tx: SKY_BLUE[5]
        b.box((5.4, 6.4, 5.6), (5.9, 6.9, 6.1), gleam_w, lit=True)
        b.box((10.1, 6.7, 9.8), (10.6, 7.2, 10.3), gleam_b, lit=True)

    return b


# ========================================================================================================================
# 3. RIPE_MANGO_BOX (完熟芒果纸箱: 16x16 icon + 2-block-tall px=4 HiResBlock LOWER & UPPER)
# ========================================================================================================================

def MANGO_BOX_ICON() -> Canvas:
    """Corrugated warm kraft-brown cardboard box with a red-gold ripe mango badge and green/red fruit-carton band."""
    # Lowercase = KRAFT (a..g), Uppercase = CARTON_RED (A..F), Digits = MANGO_GOLD (0..5)
    # Extra: g_leaf (G->green), tape (T)
    return art("""
................
................
..ffffTTffffff..
..edeeTTeeeedc..
..edddGGGGddcb..
..eddEED34ddcb..
..edEFF4543dcb..
..edDE45542dcb..
..eddd3432ddcb..
..edddddddddcb..
..ecddddddddcb..
..gGGGGGGGGGGh..
..BBBBBBBBBBBA..
..cbbaaaaaaabA..
................
................
""", keys(
        KRAFT,
        CARTON_RED,
        MANGO_GOLD,
        G=CARTON_GREEN[3],
        h=CARTON_GREEN[1],
        T=TAPE[3],
    ))


# --- Shared corrugated cardboard texture helper (56x64 faces at px=4) ---------------------------------------------------

def _kraft_bg(tx: Tx, seed: str = 'mango') -> Colour:
    """Warm corrugated kraft cardboard (#c4955c..#8f6537) with horizontal flute grain, paper fibers, and subtle bevel."""
    face_bias = {'up': 1, 'north': 0, 'west': 0, 'east': -1, 'south': -1, 'down': -2}[tx.face]
    base = 4 + face_bias
    # Subtle horizontal corrugation ribs every 4 texels
    rib = 1 if (tx.j % 4 == 0) else (-1 if (tx.j % 4 == 3) else 0)
    # Subtle paper fiber speckle
    q = h01('kraft', seed, tx.face, tx.i, tx.j)
    # Edge crease darkening near the outer 2px border of each cardboard panel
    edge_dark = -1 if tx.edge == 0 else 0
    if tx.edge == 1 and (tx.i >= tx.w - 2 or tx.j >= tx.h - 2):
        edge_dark = -1
    idx = base + edge_dark
    c0 = KRAFT[max(0, min(len(KRAFT) - 1, idx))]
    c1 = KRAFT[max(0, min(len(KRAFT) - 1, idx + rib))]
    c = mix(c0, c1, 0.28)
    if q < 0.08:
        c = mix(c, KRAFT[max(0, idx - 1)], 0.35)
    elif q > 0.93:
        c = mix(c, KRAFT[min(len(KRAFT) - 1, idx + 1)], 0.30)
    return c


def _tape_colour(tx: Tx, edge_fade: bool = True) -> Colour:
    """Semi-gloss beige/tan packing tape strip with subtle sheen."""
    q = h01('tape', tx.face, tx.i, tx.j)
    idx = 3 if tx.face == 'up' else 2
    if edge_fade and tx.j in (0, tx.h - 1):
        idx = max(0, idx - 1)
    c = TAPE[idx]
    if (tx.i + tx.j) % 7 == 0:
        c = mix(c, TAPE[min(len(TAPE) - 1, idx + 1)], 0.25)
    if q < 0.12:
        c = mix(c, TAPE[max(0, idx - 1)], 0.22)
    return c


def _bottom_carton_band(j: int, i: int) -> Colour | None:
    """Japanese fruit-carton green-and-red stripe band near the bottom of LOWER (j=50..60)."""
    if j in (50, 51):
        return CARTON_GREEN[1]
    if 52 <= j <= 54:
        return CARTON_GREEN[3 if j == 52 else 2]
    if j == 55:
        return rgb('#f0e2c2')
    if 56 <= j <= 58:
        return CARTON_RED[3 if j == 56 else 2]
    if j in (59, 60):
        return CARTON_RED[1]
    return None


# --- Procedural ripe mango illustration (drawn on 56x64 front & back of LOWER) ------------------------------------------

def _paint_mango_graphic(i: int, j: int) -> Colour | None:
    """Vibrant red-gold ripe mango with lush green leaves inside a crisp fruit-carton label panel (i=4..51, j=4..47)."""
    # 1. Crisp double-lined green-and-cream fruit carton frame (i=4..51, j=4..47)
    if 4 <= i <= 51 and 4 <= j <= 47:
        on_outer = i in (4, 5, 50, 51) or j in (4, 5, 46, 47)
        if on_outer:
            # Corner cutout accent
            if (i in (4, 51) and j in (4, 47)):
                return None
            return CARTON_GREEN[2] if (i in (4, 51) or j in (4, 47)) else CARTON_GREEN[3]
        if i in (6, 49) or j in (6, 45):
            return rgb('#f2e4c4')
        if i in (7, 48) or j in (7, 44):
            return CARTON_RED[2]

    if not (8 <= i <= 47 and 8 <= j <= 43):
        return None

    # Soft warm cream-parchment label background inside the frame
    bg = rgb('#ebd7b0') if ((i + j) % 2 == 0) else rgb('#e6cfa4')

    # Decorative Japanese red hanko seal stamp in bottom-right corner (i=39..45, j=35..41)
    if 39 <= i <= 45 and 35 <= j <= 41:
        if i in (39, 45) or j in (35, 41):
            return CARTON_RED[2]
        # Mini stylized '秀' / seal inner bars
        if (i, j) in (
            (42, 36), (41, 37), (42, 37), (43, 37),
            (40, 38), (42, 38), (44, 38),
            (41, 39), (42, 39), (43, 39),
            (41, 40), (43, 40),
        ):
            return CARTON_RED[2]
        return bg

    # Small golden freshness sparkles near upper-left & lower-left of the mango
    for sx, sy in ((13, 14), (42, 20), (14, 38)):
        if (i == sx and abs(j - sy) <= 1) or (j == sy and abs(i - sx) <= 1):
            return MANGO_GOLD[5] if (i == sx and j == sy) else MANGO_GOLD[3]

    # 2. Woody brown stem sprouting at top of mango (i=26..28, j=9..14)
    if 26 <= i <= 28 and 9 <= j <= 13:
        if i == 27 or (i == 26 and j <= 11) or (i == 28 and j >= 12):
            return KRAFT[0] if i == 28 else KRAFT[1]

    # 3. Twin emerald-green mango leaves fanning out from the stem
    # Right main leaf: elongated ellipse tilted slightly downward to right
    lx1, ly1 = i - 34.5, j - 13.0
    u1 = lx1 * 0.94 + ly1 * 0.34
    v1 = -lx1 * 0.34 + ly1 * 0.94
    leaf1 = (u1 / 8.5) ** 2 + (v1 / 3.2) ** 2
    if leaf1 <= 1.0:
        if leaf1 > 0.72:
            return CARTON_GREEN[1]
        if abs(v1) < 0.75:
            return CARTON_GREEN[5]  # central leaf vein
        return CARTON_GREEN[4 if v1 < 0 else 3]

    # Left smaller leaf: tilted upward to left
    lx2, ly2 = i - 21.0, j - 13.5
    u2 = lx2 * 0.92 - ly2 * 0.39
    v2 = lx2 * 0.39 + ly2 * 0.92
    leaf2 = (u2 / 6.2) ** 2 + (v2 / 2.6) ** 2
    if leaf2 <= 1.0:
        if leaf2 > 0.70:
            return CARTON_GREEN[1]
        if abs(v2) < 0.7:
            return CARTON_GREEN[5]
        return CARTON_GREEN[4 if v2 < 0 else 3]

    # 4. Asymmetric plump ripe mango body (tilted teardrop/kidney silhouette)
    # Center around (27.5, 27.5), tilted slightly so upper-left cheek is plump and lower-right nose curves gently
    dx = i - 27.5
    dy = j - 27.5
    # Rotate by -20 degrees into mango axis
    rx = dx * 0.94 - dy * 0.34
    ry = dx * 0.34 + dy * 0.94
    # Slight kidney bend: upper lobe wider, lower nose tapers and curves right (+x)
    t = max(-1.0, min(1.0, ry / 13.5))
    bend = 2.2 * (t * t)
    width_scale = 11.4 - 2.6 * max(0.0, t)
    d = ((rx - bend * 0.45) / width_scale) ** 2 + (ry / 13.2) ** 2

    if d <= 1.18:
        if d > 0.96:
            return CARTON_RED[0]  # crisp dark ruby ink outline

        # Mouthwatering ripe mango blush gradient:
        # Deep ruby-red at upper-left cheek -> vivid sunset orange mid -> warm ripe golden yellow at lower tip
        grad = (ry + 13.0) / 26.0 * 0.70 + (rx + 11.0) / 22.0 * 0.30
        if grad < 0.30:
            col = CARTON_RED[3]
        elif grad < 0.48:
            col = mix(CARTON_RED[4], MANGO_GOLD[2], (grad - 0.30) / 0.18)
        elif grad < 0.68:
            col = mix(MANGO_GOLD[2], MANGO_GOLD[4], (grad - 0.48) / 0.20)
        else:
            col = MANGO_GOLD[4]

        # 3D spherical shading: darken bottom-right rim, lift upper-left cheek
        shade_v = (rx / 11.0) * 0.45 + (ry / 13.0) * 0.55
        if shade_v > 0.45:
            col = mix(col, CARTON_RED[1], min(0.45, (shade_v - 0.45) * 0.85))
        elif shade_v < -0.25:
            col = mix(col, MANGO_GOLD[5], min(0.30, (-0.25 - shade_v) * 0.55))

        # Crisp glossy curved highlight on upper-left cheek
        hx = (rx + 5.2) / 2.2
        hy = (ry + 5.0) / 4.2
        if hx * hx + hy * hy <= 1.0:
            col = mix(col, rgb('#fff9e0'), 0.78)
        elif ((rx + 6.4) / 1.4) ** 2 + ((ry - 0.5) / 1.4) ** 2 <= 1.0:
            col = mix(col, rgb('#fff6d1'), 0.55)

        return col

    return bg


# --- Side handling icons for LOWER & UPPER ('↑↑' This Side Up, carry cutout, shipping stamp) ---------------------------

_ARROW_UP_BMP = (
    '....##....',
    '...####...',
    '..######..',
    '.########.',
    '###.##.###',
    '#...##...#',
    '....##....',
    '....##....',
    '....##....',
    '....##....',
    '....##....',
)


def _paint_side_handling_lower(i: int, j: int) -> Colour | None:
    """Cardboard handling symbols on west/east sides of LOWER: carry slot, '↑↑' arrows, barcode/shipping marks."""
    ink = KRAFT[0]
    # Punched hand-hold slot near top of lower side (i=20..35, j=6..10)
    if 20 <= i <= 35 and 6 <= j <= 10:
        if (i in (20, 35) and j in (6, 10)):
            return None
        if j == 6:
            return KRAFT[0]
        if j == 10:
            return KRAFT[5]
        return rgb('#29190c')

    # Classic double '↑ ↑' ("THIS SIDE UP") printed in dark brown carton ink (j=17..30)
    for ox in (15, 31):
        li, lj = i - ox, j - 17
        if 0 <= lj < len(_ARROW_UP_BMP) and 0 <= li < len(_ARROW_UP_BMP[0]):
            if _ARROW_UP_BMP[lj][li] == '#':
                return ink
    # Underline bar beneath the two arrows
    if 14 <= i <= 41 and 30 <= j <= 31:
        return ink

    # Neat printed carton shipping barcode / weight stamp block (i=12..43, j=37..45)
    if 12 <= i <= 43 and 37 <= j <= 45:
        if i in (12, 43) or j in (37, 45):
            return ink
        if 39 <= j <= 43 and 15 <= i <= 40:
            # Deterministic barcode stripes
            if (i % 3 == 0) or (i % 7 == 1):
                return ink
    return None


def _paint_side_handling_upper(i: int, j: int) -> Colour | None:
    """Side carton detail on UPPER: upper fruit-carton green stripe, carry handle slot, and quality seal."""
    # Upper green & red corner stripe accent (j=6..10)
    if j in (6, 7):
        return CARTON_GREEN[2]
    if j == 8:
        return rgb('#f0e2c2')
    if j in (9, 10):
        return CARTON_RED[2]

    # Punched hand-hold carry cutout centered on upper side (i=19..36, j=26..31)
    if 19 <= i <= 36 and 26 <= j <= 31:
        if (i in (19, 36) and j in (26, 31)):
            return None
        if j == 26:
            return KRAFT[0]
        if j == 31:
            return KRAFT[5]
        return rgb('#24160a')

    # Printed fruit grade diamond emblem below handle (i=20..35, j=40..55)
    dx, dy = abs(i - 27.5), abs(j - 47.5)
    d = dx + dy
    if 7.0 <= d <= 8.5:
        return CARTON_GREEN[2]
    if d <= 3.5:
        return CARTON_RED[2]
    return None


# --- Bold, crystal-clear pixel-art Chinese glyphs「完」「熟」「芒」「果」(17x15 each) -------------------------------------

_GLYPH_WAN = (  # 完 (17x15)
    '.......###.......',
    '.......###.......',
    '.###############.',
    '.##...........##.',
    '.##...........##.',
    '....#########....',
    '....#########....',
    '.................',
    '..#############..',
    '..#############..',
    '.....##...##.....',
    '....##....##..##.',
    '...##.....##..##.',
    '..##......######.',
    '.###.......#####.',
)

_GLYPH_SHU = (  # 熟 (17x15)
    '...##.......##...',
    '#########...##...',
    '............##...',
    '.#######..######.',
    '.#.....#...##..#.',
    '.#######...##..#.',
    '..#####....###.#.',
    '.....#....##.#.#.',
    '########..##...#.',
    '....##....#....##',
    '..###....##....##',
    '.................',
    '..#...##..##..##.',
    '.##...##..##...##',
    '.##...##..##...##',
)

_GLYPH_MANG = (  # 芒 (17x15)
    '....##.....##....',
    '....##.....##....',
    '.###############.',
    '.###############.',
    '....##.....##....',
    '.......###.......',
    '.......###.......',
    '.###############.',
    '.###############.',
    '...##............',
    '...##............',
    '...##............',
    '...##............',
    '...############..',
    '...############..',
)

_GLYPH_GUO = (  # 果 (16x15, centered in 17px slot)
    '..############...',
    '..##...##...##...',
    '..##...##...##...',
    '..############...',
    '..##...##...##...',
    '..##...##...##...',
    '..############...',
    '.......##........',
    '################.',
    '################.',
    '.....######......',
    '....###..###.....',
    '..###..##..###...',
    '.###...##...###..',
    '.##....##....##..',
)

_MANGO_GLYPHS = (
    # (origin_i, origin_j, bitmap) — 2x2 poster layout inside green-bordered label frame (i=4..51, j=7..45)
    (9, 11, _GLYPH_WAN),
    (30, 11, _GLYPH_SHU),
    (9, 28, _GLYPH_MANG),
    (30, 28, _GLYPH_GUO),
)


def _paint_upper_front_back(tx: Tx, has_peephole: bool) -> Colour:
    """Upper front ('north') & back ('south') face: tape tab, green-framed「完熟芒果」label, and north eye-slit peephole."""
    i, j = tx.i, tx.j

    # 1. Packing tape folded down over the top center seam (i=22..33, j=0..5)
    if 22 <= i <= 33 and 0 <= j <= 5:
        if j == 5:
            return KRAFT[1]
        return _tape_colour(tx, edge_fade=False)

    # 2. Crisp green-bordered label frame (i=4..51, j=7..45)
    if 4 <= i <= 51 and 7 <= j <= 45:
        if i in (4, 5, 50, 51) or j in (7, 8, 44, 45):
            if i in (4, 51) and j in (7, 45):
                return _kraft_bg(tx, 'upper')
            return CARTON_GREEN[2] if (i in (4, 51) or j in (7, 45)) else CARTON_GREEN[3]
        if i in (6, 49) or j in (9, 43):
            return rgb('#f4e8ca')

        # Warm cream fruit-carton banner interior for crisp contrast behind crimson ink
        bg = rgb('#efe0be') if ((i + j) % 2 == 0) else rgb('#ead8b2')

        # Subtle vertical divider dot between columns? No — keep clean whitespace for maximum legibility!
        # Draw bold crimson/dark-red Chinese characters「完熟芒果」
        for gx, gy, bmp in _MANGO_GLYPHS:
            li, lj = i - gx, j - gy
            if 0 <= lj < len(bmp) and 0 <= li < len(bmp[0]):
                if bmp[lj][li] == '#':
                    # Rich fruit-carton crimson ink with subtle top-highlight / bottom-depth
                    return CARTON_RED[2] if lj < 12 else CARTON_RED[1]
        return bg

    # 3. Thin dark horizontal eye-slit peephole strip on the front ('north') face right below the text!
    #    Opening is 2px tall (j=50..51) framed by 1px cardboard thickness shadow/highlight (j=49 and j=52)
    if has_peephole and 11 <= i <= 44 and 49 <= j <= 52:
        if j in (50, 51):
            if i in (11, 44):
                return KRAFT[0]  # torn cardboard edge corners
            # Deep dark interior peephole cavity with subtle center eye-glint shadow
            return rgb('#0f0b0b') if 13 <= i <= 42 else rgb('#241812')
        if j == 49:
            return KRAFT[1]  # upper recessed shadow bevel
        return KRAFT[5]  # lower light-catching cut cardboard edge

    # 4. Subtle vertical center carton fold crease below the label
    if i in (27, 28) and j >= 55:
        return KRAFT[1]

    return _kraft_bg(tx, 'upper')


def _paint_upper_top(tx: Tx) -> Colour:
    """Sealed top cardboard flaps with center seam and wide beige packing tape stripe across the top."""
    i, j = tx.i, tx.j
    # Wide beige packing tape stripe running down the center seam (i=22..33)
    if 22 <= i <= 33:
        if i in (22, 33):
            return TAPE[1]
        return _tape_colour(tx, edge_fade=False)

    # Outer flap crease seams near left/right edges
    if i in (2, 53) or j in (2, 53):
        return KRAFT[1]

    return _kraft_bg(tx, 'upper_top')


def MANGO_BOX_LOWER() -> Block:
    """Lower half of the 2-block-tall ripe-mango cardboard box (x,z in 1..15, y in 0..16, flush on y=0, px=4)."""
    b = _HiResBlock(MODEL_NS + 'ripe_mango_box_lower', px=4)

    def paint_front_back(tx: Tx) -> Colour:
        # Bottom tape tab folded up slightly from the bottom seam
        if 22 <= tx.i <= 33 and tx.j >= 61:
            return _tape_colour(tx, edge_fade=False)
        band = _bottom_carton_band(tx.j, tx.i)
        if band is not None:
            return band
        mango = _paint_mango_graphic(tx.i, tx.j)
        if mango is not None:
            return mango
        # Subtle vertical center seam above/below frame
        if tx.i in (27, 28) and tx.j < 4:
            return KRAFT[1]
        return _kraft_bg(tx, 'lower')

    def paint_side(tx: Tx) -> Colour:
        band = _bottom_carton_band(tx.j, tx.i)
        if band is not None:
            return band
        sym = _paint_side_handling_lower(tx.i, tx.j)
        if sym is not None:
            return sym
        return _kraft_bg(tx, 'lower')

    def paint_cap(tx: Tx) -> Colour:
        if tx.face == 'down' and 22 <= tx.i <= 33:
            return _tape_colour(tx, edge_fade=False)
        return _kraft_bg(tx, 'lower_cap')

    b.box((1, 0, 1), (15, 16, 15), {
        'north': paint_front_back,
        'south': paint_front_back,
        'west': paint_side,
        'east': paint_side,
        'up': paint_cap,
        'down': paint_cap,
    })
    return b


def MANGO_BOX_UPPER() -> Block:
    """Upper half of the 2-block-tall ripe-mango cardboard box (x,z in 1..15, y in 0..16, px=4).

    Features sealed top flaps & beige packing tape, bold red 「完熟芒果」 in a green-bordered label frame on
    north & south faces, and a thin dark horizontal eye-slit peephole strip on the front (north) face.
    """
    b = _HiResBlock(MODEL_NS + 'ripe_mango_box_upper', px=4)

    def paint_side(tx: Tx) -> Colour:
        sym = _paint_side_handling_upper(tx.i, tx.j)
        if sym is not None:
            return sym
        return _kraft_bg(tx, 'upper')

    b.box((1, 0, 1), (15, 16, 15), {
        'north': lambda tx: _paint_upper_front_back(tx, has_peephole=True),
        'south': lambda tx: _paint_upper_front_back(tx, has_peephole=False),
        'west': paint_side,
        'east': paint_side,
        'up': _paint_upper_top,
        'down': lambda tx: _kraft_bg(tx, 'upper_down'),
    })
    return b


# --- Self-test ----------------------------------------------------------------------------------------------------------

def self_test() -> None:
    for name, fn in FOOD_ICONS.items():
        c = fn()
        assert (c.w, c.h) == (16, 16), f'{name}: expected 16x16, got {(c.w, c.h)}'
        assert sum(1 for y in range(16) for x in range(16) if c.opaque(x, y)) >= 40

    for name, fn in (('blue_white_bowl', BOWL_ICON), ('ripe_mango_box', MANGO_BOX_ICON)):
        c = fn()
        assert (c.w, c.h) == (16, 16), f'{name}: expected 16x16, got {(c.w, c.h)}'
        assert sum(1 for y in range(16) for x in range(16) if c.opaque(x, y)) >= 40

    for label, blk in (
        ('bowl_idle', BOWL_BLOCK(False)),
        ('bowl_active', BOWL_BLOCK(True)),
        ('mango_lower', MANGO_BOX_LOWER()),
        ('mango_upper', MANGO_BOX_UPPER()),
    ):
        model, textures, _ = blk.build()
        assert textures, f'{label}: built no textures'
        for child in model.get('children', {'': model}).values():
            no_flicker(child['elements'])
        bounds = [blk._bounds(el, part) for _, el, part in blk.elements]
        assert abs(min(el['from'][1] for el in bounds)) < 1e-4, f'{label}: not flush on y=0'
        assert max(el['to'][1] for el in bounds) <= 16.0, f'{label}: taller than 16'
