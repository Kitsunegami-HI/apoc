"""apoc-guns' armour (M3.5): thirteen ballistic helmets and twelve body armors across classes 2 to 5
(16x16 icons + 2x fine 3D HumanoidModels on 128x128 sheets).

Every worn model is authored in ``partmodel.Model`` at 2x player resolution (1 unit = 0.5 vanilla pixel = 1/32 block)
so helmets clear the player's outer hair layer and apoc-optics NVG straps while SAPI/Granit plates, cummerbunds,
collars, pauldrons, visors, headsets and face shields read with crisp silhouette and zero coplanar z-fighting.
"""
from __future__ import annotations

from . import palette as P
from .icons import RED, art, write_items
from .palette import Ramp, ramp
from .partmodel import FACES, Model, Part, Texel
from .px import Canvas, Colour, h01, mix

COYOTE = ramp('coyote', '#2b2418', '#3f3524', '#574a33', '#726145', '#8d7a58', '#a8946e', '#c2ae88')
DESERT = ramp('desert', '#403828', '#594e3a', '#74674f', '#908266', '#ab9d7f', '#c4b698', '#dad0b6')
MC_TAN = ramp('mc_tan', '#322b1e', '#483f2d', '#62573f', '#7e7153', '#998b69', '#b4a682', '#ccc09d')
KHAKI = ramp('khaki', '#2a281a', '#3d3a26', '#524e35', '#696446', '#827c59', '#9c9670', '#b5af8a')
EMR = ramp('emr', '#131b13', '#1c281c', '#283827', '#364b34', '#466043', '#5a7756', '#72906c')
FORTRESS = ramp('fortress', '#141a13', '#1f281c', '#2c3827', '#3c4b34', '#4e6043', '#637655', '#7b8f6c')
PRESS_BLUE = ramp('press_blue', '#0e2242', '#173768', '#225091', '#316cb8', '#4a89d6', '#72abeb', '#a6cdf7')
OFFWHITE = ramp('offwhite', '#525457', '#6c6f73', '#888b90', '#a4a7ac', '#bebfc3', '#d5d6d9', '#e8e9eb')
BLACK = ramp('armour_black', '#0a0b0d', '#121418', '#1c1f24', '#282c33', '#363b43', '#474d56', '#5d646e')
STRAP = P.CHARCOAL
WHITE = P.CALCITE


def legend(body: Ramp, **extra: Colour) -> dict[str, Colour]:
    """Letters a... for the body's ramp, darkest first; the rest as given."""
    out = {chr(ord('a') + i): body[i] for i in range(len(body.hexes))}
    return out | extra


# --- Icons (16x16) ----------------------------------------------------------------------------------------------------

def bump_helmet() -> Canvas:
    return art("""
................
................
................
.....cdMMdc.....
...cddeMMeddc...
..cddeffffeedc..
..ddeeffffeedd..
.cdSSSSSSSSSSdc.
.cdde..dd..eedc.
..cdddddddddddc.
...k........k...
....k......k....
.....kkkkkk.....
................
................
................
""", legend(BLACK, M=P.IRON[4], S=P.IRON[3], k=BLACK[2]))


def riot_helmet() -> Canvas:
    return art("""
................
................
......gggg......
....cdddddddc...
...cdeeeeeeedc..
..cddeffffeeddc.
..cdGGGGGGGGddc.
..cdGffffffGdcc.
..cdGGGGGGGGdcc.
..bcddddddddccb.
..bbccccccccbbb.
..kkbbbbbbbbkk..
....k......k....
.....kkkkkk.....
................
................
""", legend(OFFWHITE, g=BLACK[3], G=PRESS_BLUE[4], k=BLACK[2]))


def steel_helmet() -> Canvas:
    return art("""
................
................
................
.....cddddc.....
...cdeeeeeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cdeeeeeeeeeedc.
.cdeeeeeeeeeedc.
bbcccccccccccccb
abbbbbbbbbbbbbba
...k........k...
....k......k....
.....kkkkkk.....
................
................
""", legend(P.OLIVE, k=P.LEATHER[2]))


def kevlar_helmet() -> Canvas:
    return art("""
................
................
................
.....cddddc.....
...cdeeeeeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cGGGGGGGGGGGGc.
.cGGkkGGGGkkGGc.
.cddddddddddddc.
.bddddbccbddddb.
..bdb......bdb..
...k........k...
....kkkkkkkk....
................
................
""", legend(P.NAVY, G=P.IRON[4], k=BLACK[1]))


def press_helmet() -> Canvas:
    return art("""
................
................
................
.....cddddc.....
...cdeeeeeedc...
..cWWWWWWWWWWc..
..cWkWWkWkWkWc..
..cWWWWWWWWWWc..
.cdeeeeeeeeeedc.
.bddddbccbddddb.
.bddddb..bddddb.
..bdb......bdb..
...k........k...
....kkkkkkkk....
................
................
""", legend(PRESS_BLUE, W=WHITE[6], k=BLACK[2]))


def _6b47_helmet() -> Canvas:
    return art("""
................
................
......mMMm......
....cdMMMMdc....
...cddeMMeedc...
..cdEefffeEedc..
..ddeeefffeeedd.
.cSSdeeeeeedSSc.
.cddeEddddEeedc.
.bddddb..bddddb.
..bdb......bdb..
...k........k...
....kkkkkkkk....
................
................
................
""", legend(EMR, E=P.OLIVE[3], M=P.OLIVE[2], m=P.OLIVE[1], S=P.IRON[3], k=EMR[0]))


def combat_helmet() -> Canvas:
    return art("""
................
................
.......mm.......
.....cdMMdc.....
...cdeeMMeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cSssssssssssSc.
.cdddccccccdddc.
.bdddCCCCCCdddb.
.bdddCCCCCCdddb.
..k..........k..
...k........k...
....kkkkkkkk....
................
................
""", legend(P.CHARCOAL, M=P.IRON[4], m=P.IRON[2], S=P.IRON[5], s=P.IRON[3], C=BLACK[3], k=STRAP[1]))


def exfil_helmet() -> Canvas:
    return art("""
................
................
......kmmk......
....cdMMMMdc....
...cddeMMeddc...
..cdeeffffeedc..
..ddeeffffeedd..
.ckkkkkkkkkkkkc.
.cddeCCCCCCeedc.
.bddeCCCCCCeedb.
..kk........kk..
...k........k...
....kkkkkkkk....
................
................
................
""", legend(MC_TAN, M=BLACK[3], m=BLACK[2], k=BLACK[2], C=COYOTE[2]))


def mich_helmet() -> Canvas:
    return art("""
................
................
.......mm.......
.....cdMMdc.....
...cdeeeeeedc...
..cdeeffeeeedc..
..cKKKKKKKKKKc..
.cdeeeeeeeeeedc.
.cddddddddddddc.
.bddddbccbddddb.
..bdb......bdb..
...k........k...
....kkkkkkkk....
................
................
................
""", legend(COYOTE, M=BLACK[3], m=BLACK[2], K=P.OLIVE[2], k=STRAP[2]))


def zsh_helmet() -> Canvas:
    return art("""
................
................
.....cccccc.....
...cddddddddc...
..cdeeeeeeeedc..
..cdGGGGGGGGdc..
.cdGGggggggGGdc.
.cdGGGGGGGGGGdc.
.bSSddddddddSSb.
.bdddb....bdddb.
..kddb....bddk..
...k........k...
....kkkkkkkk....
................
................
................
""", legend(FORTRESS, G=P.IRON[5], g=PRESS_BLUE[2], S=P.IRON[4], k=BLACK[2]))


def bastion_helmet() -> Canvas:
    return art("""
................
.....cccccc.....
....cCCCCCCc....
...cCMMMMMMCc...
..cdCMMMMMMCdc..
..ddeffffffedd..
.cSSddddddddSSc.
.cdddCCCCCCdddc.
.bdddCCCCCCdddb.
..k..........k..
...k........k...
....kkkkkkkk....
................
................
................
................
""", legend(DESERT, C=COYOTE[1], M=BLACK[3], S=P.IRON[4], k=COYOTE[2]))


def altyn_helmet() -> Canvas:
    return art("""
................
.....cccccc.....
...cddddddddc...
..cdeeeeeeeedc..
..cdccccccccdc..
.ccddccccccddcc.
.bbddGGGGGGddbb.
.KbddGGggGGddb..
.Kbdccccccccdb..
.Kbdccccccccdb..
..bdccccccccdb..
...bccddddccb...
....bbbbbbbb....
................
................
................
""", legend(P.OLIVE, G=BLACK[1], g=PRESS_BLUE[1], K=BLACK[2]))


def maska_helmet() -> Canvas:
    return art("""
................
.....cccccc.....
...cddddddddc...
..cdeeeeeeeedc..
..cdccccccccdc..
.ccddddddddddcc.
.bbddccccccddbb.
.bbdcGGGGGGcdbb.
.bbcddddddddcbb.
.bbcddddddddcbb.
..bcddddddddcb..
...bccccccccb...
....bbbbbbbb....
................
................
................
""", legend(FORTRESS, G=BLACK[0]))


def soft_vest() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cddbccbddc...
..ccdddddddddc..
..cdddffffdddc..
..cddfeffefddc..
..cddffffffddc..
..cdddddddddddc.
..kdddddddddkk..
..kddccccccddk..
..cdddddddddddc.
...ccccccccccc..
................
................
................
""", legend(BLACK, k=P.IRON[3]))


def module_3m() -> Canvas:
    return art("""
................
....bb....bb....
...bOOb..bOOb...
...bddb..bddb...
..ccdddddddddc..
..cddeeeeeeddc..
..cddeffffeedc..
..kddffffffddk..
..kddddddddddk..
..bbccccccccbb..
................
................
................
................
................
................
""", legend(OFFWHITE, O=RED[3], k=BLACK[2]))


def _6b2_vest() -> Canvas:
    return art("""
................
...bbb....bbb...
..bcddbccbddcb..
..bcddddddddcb..
..bcdeeffeedcb..
..kddccccccddk..
..kddfdeedfdck..
..kddccccccddk..
..kddfdeedfdck..
..bcddddddddcb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
................
""", legend(KHAKI, k=P.OLIVE[1]))


def police_vest() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cddbccbddc...
..ccdddddddddc..
..cWWWWWWWWWWc..
..cWkWkWkkWkWc..
..cWWWWWWWWWWc..
..cdddddddddddc.
..kddccccccdddk.
..kdddddddddddk.
..cdddddddddddc.
...ccccccccccc..
................
................
................
""", legend(P.NAVY, W=WHITE[6], k=P.NAVY[1]))


def press_vest() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cddbccbddc...
..ccdddddddddc..
..cWWWWWWWWWWc..
..cWkWWkWkWkWc..
..cWWWWWWWWWWc..
..ccdeeeeeedcc..
..kddccccccdddk.
..kdddddddddddk.
..cdddddddddddc.
...bbbbbbbbbbb..
................
................
................
""", legend(PRESS_BLUE, W=WHITE[6], k=BLACK[2]))


def _6b23_armor() -> Canvas:
    return art("""
................
...kbb....bbk...
..kcddbccbddck..
..kcdeeeeeedck..
..bdeeffffeedb..
..bddeffffeedb..
..bcddccccddcb..
..kddccccccddk..
..kddeeeeeeddk..
..bcddddddddcb..
..bccccccccccb..
....dddddddd....
....cccccccc....
................
................
................
""", legend(P.OLIVE, k=P.OLIVE[1]))


def jpc_carrier() -> Canvas:
    return art("""
................
....kk....kk....
...kbbk..kbbk...
...bddbccbddb...
..ccddddddddcc..
..cdeeeeeeeedc..
..cdeeffffeedc..
.kkdccccccccdkk.
..ccddddddddcc..
.kkdccccccccdkk.
..bbcddddddcbb..
................
................
................
................
................
""", legend(MC_TAN, k=BLACK[2]))


def plate_carrier() -> Canvas:
    return art("""
................
....bb....bb....
...bddb..bddb...
...bddbccbddb...
..bbddddddddbb..
..bdeeeeeeeedb..
..bdcccccccccb..
..bdeeeeeeeedb..
..bdcccccccccb..
..bdeeeeeeeedb..
..bfffbfffbfffb.
..bfggbfggbfggb.
..bfffbfffbfffb.
..bbbbbbbbbbbbb.
................
................
""", legend(COYOTE))


def _6b45_armor() -> Canvas:
    return art("""
................
...kbb....bbk...
..kcddbccbddck..
..bcddddddddcb..
..bdeeffffeedb..
..bdeeeeeeeedb..
..bdccccccccdb..
..keeeeeeeeeek..
..kddddddddddk..
..kcddddddddck..
..bccccccccccb..
....dddddddd....
....dddddddd....
.....cccccc.....
................
................
""", legend(EMR, k=EMR[0]))


def slick_carrier() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cddbccbddc...
..ccdddddddddc..
..cddddddddddc..
..cddffffffddc..
..cddffffffddc..
..ccdeeeeeedcc..
..kkddddddddkk..
..kkcccccccckk..
...bbbbbbbbbb...
................
................
................
................
""", legend(BLACK, k=P.IRON[2]))


def iotv_armor() -> Canvas:
    return art("""
................
...kbc....cbk...
..kcddbccbddck..
.ccddddddddddcc.
cdddeeeeeeeedddc
cdd.eeeeeeee.ddc
cdd.eccccccd.ddc
.c..eeeeeeee..c.
....dddddddd....
....dccccccd....
....dddddddd....
....dddddddd....
.....dddddd.....
......dddd......
................
................
""", legend(DESERT, k=DESERT[1]))


def heavy_armor() -> Canvas:
    return art("""
................
...kcccccccck...
.ccdgggggggdcc..
cddcdddddddcddc.
cdddeeeeeeeedddc
cdd.eeeeeeee.ddc
cdd.eSSSSSSd.ddc
.c..eeeeeeee..c.
....eSSSSSSd....
....eeeeeeee....
....dddddddd....
....dddddddd....
.....dddddd.....
.....deeeed.....
......dddd......
................
""", legend(FORTRESS, S=FORTRESS[2], k=FORTRESS[0]))


def _make_icon(fn, name: str):
    fn.__name__ = name
    return fn


ICONS = (
    bump_helmet,
    riot_helmet,
    steel_helmet,
    kevlar_helmet,
    press_helmet,
    _make_icon(_6b47_helmet, '6b47_helmet'),
    combat_helmet,
    exfil_helmet,
    mich_helmet,
    zsh_helmet,
    bastion_helmet,
    altyn_helmet,
    maska_helmet,
    soft_vest,
    _make_icon(module_3m, 'module_3m'),
    _make_icon(_6b2_vest, '6b2_vest'),
    police_vest,
    press_vest,
    _make_icon(_6b23_armor, '6b23_armor'),
    jpc_carrier,
    plate_carrier,
    _make_icon(_6b45_armor, '6b45_armor'),
    slick_carrier,
    iotv_armor,
    heavy_armor,
)


# --- 3D Body Armour Surfaces (2x fine texel space) -------------------------------------------------------------------

MODEL_SIZE = 128


def fabric(r: Ramp, seed: str, base: int = 3, *, molle: bool = False, camo: Ramp | None = None,
           velcro: tuple[int, int, int, int] | None = None):
    """Tactical Cordura/nylon fabric with edge bevels, optional MOLLE rows, optional camo blotches, optional Velcro."""
    def paint(tx: Texel) -> Colour:
        n = h01('armour3d', seed, tx.face, tx.i, tx.j)
        idx = base
        if tx.face == 'DOWN':
            idx += 1
        elif tx.face == 'UP':
            idx -= 1
        elif tx.face == 'SOUTH':
            idx -= 1
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST'):
            if tx.j == 0:
                idx += 1
            elif tx.j == tx.h - 1:
                idx -= 1
            if tx.i in (0, tx.w - 1) and tx.w >= 4:
                idx -= 1
        if camo is not None:
            patch = h01('camo', seed, round(tx.x // 2), round(tx.up // 2), round(tx.z // 2))
            if patch < 0.24:
                return camo[max(0, min(len(camo.hexes) - 1, idx - 1))]
            if patch > 0.80:
                return camo[max(0, min(len(camo.hexes) - 1, idx + 1))]
        if velcro and tx.face in ('NORTH', 'SOUTH'):
            x0, x1, y0, y1 = velcro
            if x0 <= tx.x <= x1 and y0 <= tx.up <= y1:
                return r[max(0, base - 2)]
        if molle and tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.h >= 6:
            row = tx.j % 3
            if row == 1 and 1 <= tx.i <= tx.w - 2:
                return r[max(0, idx - 1 - (tx.i % 3 == 0))]
        idx += (n > 0.92) - (n < 0.08)
        return r[max(0, min(len(r.hexes) - 1, idx))]
    return paint


def plate_face(r: Ramp, seed: str, base: int = 4, *, trim: Colour | None = None,
               molle: bool = False, camo: Ramp | None = None,
               edge_top: bool = True, edge_bot: bool = True, step_shoulders: int = 0):
    """Front/back ballistic plate carrier pocket face with edge seam and optional unified shooter's-cut outline."""
    base_paint = fabric(r, seed + '_p', base, molle=molle, camo=camo)

    def paint(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH'):
            top_edge = (tx.j == 0 and (
                edge_top if step_shoulders == 0 else (tx.i < step_shoulders or tx.i >= tx.w - step_shoulders)
            ))
            bot_edge = tx.j == tx.h - 1 and edge_bot
            side_edge = tx.i in (0, tx.w - 1)
            if trim is not None and (side_edge or top_edge or bot_edge):
                return trim
        return base_paint(tx)
    return paint


def sapi_painters(r: Ramp, seed: str, base: int = 4, *, trim: Colour | None = None,
                  molle: bool = False, camo: Ramp | None = None,
                  top_hw: int = 5, main_hw: int = 7):
    """Paired (upper_bib, main_plate) painters so a shooter's-cut plate has one continuous perimeter outline."""
    top_p = plate_face(r, seed, base, trim=trim, molle=molle, camo=camo, edge_top=True, edge_bot=False)
    main_p = plate_face(r, seed, base, trim=trim, molle=molle, camo=camo,
                        edge_top=True, edge_bot=True, step_shoulders=main_hw - top_hw)
    return top_p, main_p


def metal_trim(r: Ramp = P.IRON, base: int = 3):
    def paint(tx: Texel) -> Colour:
        idx = base + (tx.face == 'DOWN') - (tx.face == 'UP') - (tx.i == 0 and tx.face in ('NORTH', 'WEST'))
        return r[max(0, min(len(r.hexes) - 1, idx))]
    return paint


def placard_face(bg: Colour, ink: Colour, rows: tuple[str, ...]):
    """1:1 texel-indexed lettering (e.g. POLICE / PRESS) on a dedicated 4x-resolution chest/back placard."""
    h = len(rows)
    w = len(rows[0])
    assert all(len(row) == w for row in rows)

    def draw(tx: Texel) -> Colour:
        return ink if rows[tx.j][tx.i] == '#' else bg
    return draw


POLICE_ROWS = (
    '.......................',
    '.###.###.#...#.###.###.',
    '.#.#.#.#.#...#.#...#...',
    '.###.#.#.#...#.#...###.',
    '.#...#.#.#...#.#...#...',
    '.#...###.###.#.###.###.',
    '.......................',
)

PRESS_ROWS = (
    '.....................',
    '.###.###.###.###.###.',
    '.#.#.#.#.#...#...#...',
    '.###.##..###.###.###.',
    '.#...#.#.#.....#...#.',
    '.#...#.#.###.###.###.',
    '.....................',
)


def _box(m: Model, part: Part, x: tuple, h: tuple, z: tuple, painter, *, faces=FACES, share: str | None = None,
         both: bool = False, grow: float | tuple[float, float, float] | None = None) -> None:
    """Adds a box and optionally attaches CubeDeformation radii so adjacent layers clear each other without UV bleed."""
    m.box(part, x, h, z, painter, faces=faces, share=share, both=both)
    if grow is not None:
        assert set(faces) == set(FACES), 'CubeDeformation requires all 6 faces'
        delta = (grow, grow, grow) if isinstance(grow, (int, float)) else grow
        for cube in part.cubes[-2 if both else -1:]:
            cube.grow = delta


def _placard(m: Model, body: Part, bg: Colour, ink: Colour, rows: tuple[str, ...], *,
             front_up: float = -11.5, back_up: float = -10.5, z_plate: float = 6.0) -> None:
    """Adds a crisp 4x-resolution placard slightly proud of both front and back ballistic plates."""
    placard = m.group('placard', parent=body)
    w, h = len(rows[0]), len(rows)
    half_w = w / 2.0
    painter = placard_face(bg, ink, rows)
    m.box(placard, (-half_w, half_w), (2 * front_up, 2 * front_up + h), (-2 * z_plate - 0.12, -2 * z_plate + 0.88),
          painter, faces=('NORTH',), share='placard')
    m.box(placard, (-half_w, half_w), (2 * back_up, 2 * back_up + h), (2 * z_plate - 0.88, 2 * z_plate + 0.12),
          painter, faces=('SOUTH',), share='placard')


# --- Shared 3D Body Armour Building Blocks (2x fine space) -----------------------------------------------------------

def _shoulders(m: Model, body: Part, r: Ramp, seed: str, x_in: int = 4, x_out: int = 8,
               up_lo: float = 0, up_hi: float = 1, z_span: int = 5, *,
               padded: bool = False, buckle: Colour | None = None) -> None:
    def strap(tx: Texel) -> Colour:
        if buckle and tx.face == 'NORTH' and tx.j == 0:
            return buckle
        if padded and tx.face == 'DOWN' and tx.i in (0, tx.w - 1):
            return r[2]
        return fabric(r, seed + '_str', 4 if padded else 3)(tx)

    _box(m, body, (x_in, x_out), (up_lo, up_hi), (-z_span, z_span), strap, both=True, grow=0.04)


def _sapi_plates(m: Model, body: Part, top_paint, main_paint, *,
                 up_top: float = -2, up_split: float = -6, up_bot: float = -21,
                 top_hw: int = 5, main_hw: int = 7, z_in: int = 5, z_out: int = 6,
                 flush_torso: bool = True) -> None:
    """Shooter's-cut beveled ballistic plates on front (-z) and back (+z), omitting buried seam and inner faces."""
    front_top = ('DOWN', 'WEST', 'NORTH', 'EAST') + (() if flush_torso else ('SOUTH',))
    front_main = ('DOWN', 'UP', 'WEST', 'NORTH', 'EAST') + (() if flush_torso else ('SOUTH',))
    back_top = ('DOWN', 'WEST', 'EAST', 'SOUTH') + (() if flush_torso else ('NORTH',))
    back_main = ('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH') + (() if flush_torso else ('NORTH',))
    for z0, z1, f_top, f_main in (
        (-z_out, -z_in, front_top, front_main),
        (z_in, z_out, back_top, back_main),
    ):
        m.box(body, (-top_hw, top_hw), (up_split, up_top), (z0, z1), top_paint, faces=f_top)
        m.box(body, (-main_hw, main_hw), (up_bot, up_split), (z0, z1), main_paint, faces=f_main)


def _collar(m: Model, body: Part, paint, *, back_hi: float = 3.5, side_hi: float = 2.5,
            front_hi: float | None = None, wide: bool = False) -> None:
    """Neck & collarbone armour pads positioned cleanly outside the player's head and hat layer."""
    sx0, sx1 = (9, 11) if wide else (8, 10)
    # Rear neck guard behind z = 8 (angled outward so head never clips)
    rear = m.child(body, (0, 0, 5.5), (-0.28, 0, 0))
    m.box(rear, (-6.5, 6.5), (-1, back_hi), (5.5, 7.5), paint)
    # Left & right side neck guards angled slightly outward from shoulder seam
    for sign, x0, x1 in ((1, sx0, sx1), (-1, -sx1, -sx0)):
        side = m.child(body, (sign * 8.5, 0, 1.5), (0, 0, sign * 0.22))
        m.box(side, (x0, x1), (-1, side_hi), (-2.1, 5.9), paint)
    # Optional low front throat/collarbone guard tilted forward away from chin
    if front_hi is not None:
        front = m.child(body, (0, 2, -5.5), (0.34, 0, 0))
        m.box(front, (-4.5, 4.5), (-2.5, front_hi), (-7.5, -5.5), paint)


def _groin(m: Model, body: Part, tiers: list[tuple[int, float, float]], paint, *,
           z_front: int = -6, z_back: int = -5, tilt: float = -0.15) -> None:
    """Forward-pitched groin apron hanging proud of the thighs without leg clipping."""
    flap = m.child(body, (0, 23, z_back), (tilt, 0, 0))
    for idx, (hw, up_lo, up_hi) in enumerate(tiers):
        faces = FACES if idx == 0 else ('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH')
        m.box(flap, (-hw, hw), (up_lo, up_hi), (z_front, z_back), paint, faces=faces)


# --- Shared 3D Helmet Building Blocks & 13 Iconic Helmets (2x fine space) ---------------------------------------------

def _helmet_shell(m: Model, head: Part, paint, *, up_brow: float = 11.5, up_nape: float = 3.0, up_ear: float = 5.0,
                  ear_d: int = 11, crown_paint=None, crown_h: float = 1.0, flare_ear: bool = False) -> None:
    """Open-face ballistic helmet dome, nape guard, and ear cut clearing both outer hair and NVG headstraps."""
    _box(m, head, (-10, 10), (up_brow, 17.5), (-10, 10), paint, grow=0.06)
    m.box(head, (-9, 9), (17.56, 17.56 + crown_h), (-9, 9), crown_paint or paint,
          faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    top_seam = round(up_brow - 0.06, 4)
    m.box(head, (-10, 10), (up_nape, top_seam), (9.06, 10.06), paint, faces=('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(head, (9.06, 10.06), (up_ear, top_seam), (9.06 - ear_d, 9.06), paint,
          faces=('UP', 'WEST', 'NORTH', 'EAST'), both=True)
    if flare_ear:
        ear_top = min(round(top_seam - 0.5, 4), 10.0)
        m.box(head, (10.06, 11.06), (up_ear + 0.5, ear_top), (9.06 - ear_d + 1, 8.06), paint,
              faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)


def _shroud(m: Model, head: Part, paint, *, up_lo: float = 12.2, up_hi: float = 15.4, z_back: float = -10.06) -> None:
    m.box(head, (-2, 2), (up_lo, up_hi), (z_back - 1.0, z_back), paint, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))


def _arc_rails(m: Model, head: Part, paint, *, up_lo: float = 12.2, up_hi: float = 14.6,
               z0: float = -7.94, z1: float = 3.06) -> None:
    m.box(head, (10.06, 11.06), (up_lo, up_hi), (z0, z1), paint,
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)


def _chinstrap(m: Model, head: Part, paint, *, up_lo: float = -0.5, up_hi: float = 4.0) -> None:
    m.box(head, (9.08, 10.08), (up_lo, up_hi), (-6.0, -4.0), paint, both=True)


def _ear_cups(m: Model, head: Part, paint, mic_paint=None) -> None:
    """ComTac-style tactical headset cups recessed inside a high-cut ear cutout."""
    m.box(head, (9.08, 11.08), (3.2, 8.0), (-3.5, 1.5), paint, both=True)
    if mic_paint is not None:
        mic = m.child(head, (10.2, -3.5, -2.5), (0.18, -0.35, 0))
        m.box(mic, (9.5, 10.5), (2.5, 3.5), (-8.5, -2.5), mic_paint)


def model_bump_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    sh = fabric(BLACK, 'bump', 3)
    def vented(tx: Texel) -> Colour:
        if tx.face == 'DOWN' and tx.i in (5, 12) and tx.j % 4 == 1:
            return BLACK[0]
        return sh(tx)
    _helmet_shell(m, head, sh, up_brow=12.0, up_nape=4.5, up_ear=8.5, ear_d=7, crown_paint=vented)
    _arc_rails(m, head, fabric(BLACK, 'bump_r', 4))
    _shroud(m, head, metal_trim(P.IRON, 3))
    _chinstrap(m, head, fabric(BLACK, 'bump_ch', 2), up_hi=8.5)
    return m


def model_riot_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    def shell(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j == tx.h - 1 and tx.up < 6:
            return BLACK[1]
        return fabric(OFFWHITE, 'riot', 4)(tx)
    _helmet_shell(m, head, shell, up_brow=11.5, up_nape=2.8, up_ear=3.0, ear_d=13)
    # Tilted nape neck curtain + raised clear polycarbonate riot visor above brow
    curtain = m.child(head, (0, -2.8, 9.8), (0.24, 0, 0))
    m.box(curtain, (-8, 8), (-2.0, 2.8), (9.3, 10.3), fabric(BLACK, 'riot_c', 2))
    def visor_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
                return BLACK[2]
            if (tx.i + tx.j) % 7 == 0:
                return PRESS_BLUE[6]
            return PRESS_BLUE[4]
        return fabric(BLACK, 'riot_vf', 2)(tx)
    visor = m.child(head, (0, -11.5, -10.3), (-0.34, 0, 0))
    m.box(visor, (-10, 10), (10.5, 15.0), (-11.4, -10.4), visor_paint)
    return m


def model_steel_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    sh = fabric(P.OLIVE, 'ssh68', 3)
    _helmet_shell(m, head, sh, up_brow=11.0, up_nape=3.0, up_ear=4.0, ear_d=12, crown_h=1.44)
    # Signature SSh-68 flared lower steel rim + leather chinstrap under chin
    m.box(head, (-10, 10), (2.5, 8.0), (10.06, 11.06), sh, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(head, (10.06, 11.06), (3.0, 8.0), (-2.94, 10.06), sh, faces=('DOWN', 'UP', 'NORTH', 'EAST'), both=True)
    strap_p = fabric(P.LEATHER, 'ssh_ch', 2)
    _chinstrap(m, head, strap_p, up_hi=3.6)
    m.box(head, (-5, 5), (-2.2, -1.2), (-6.0, -4.0), strap_p)
    return m


def model_kevlar_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    nv = fabric(P.NAVY, 'kh', 3)
    _helmet_shell(m, head, nv, up_brow=11.2, up_nape=2.5, up_ear=3.0, ear_d=13, flare_ear=True)
    # PASGT front brow peak + elastic-mounted tactical brow goggles
    m.box(head, (-9, 9), (11.14, 12.14), (-11.06, -10.06), nv, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    _box(m, head, (-10, 10), (12.4, 14.0), (-10, 10), fabric(BLACK, 'kh_gb', 2), grow=0.14)
    def goggle_face(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1) or abs(tx.x) < 1.2:
                return BLACK[1]
            if tx.i == tx.j + 2:
                return P.IRON[6]
            return P.IRON[4]
        return BLACK[2]
    m.box(head, (-7, 7), (12.2, 15.2), (-11.3, -10.3), goggle_face)
    _chinstrap(m, head, fabric(P.NAVY, 'kh_ch', 2), up_hi=3.0)
    return m


def model_press_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    pb = fabric(PRESS_BLUE, 'press_h', 4)
    _helmet_shell(m, head, pb, up_brow=11.2, up_nape=2.5, up_ear=3.2, ear_d=13, flare_ear=True)
    _chinstrap(m, head, fabric(BLACK, 'press_h_ch', 2), up_hi=3.2)
    placard = m.group('placard', parent=head)
    half_w = len(PRESS_ROWS[0]) / 2.0
    painter = placard_face(WHITE[6], BLACK[1], PRESS_ROWS)
    m.box(placard, (-half_w, half_w), (24.0, 31.0), (-20.28, -19.28), painter, faces=('NORTH',), share='placard')
    m.box(placard, (-half_w, half_w), (21.0, 28.0), (19.28, 20.28), painter, faces=('SOUTH',), share='placard')
    return m


def model_6b47_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    emr = fabric(EMR, '6b47', 3, camo=P.OLIVE)
    _helmet_shell(m, head, emr, up_brow=11.5, up_nape=3.0, up_ear=4.5, ear_d=11, flare_ear=True)
    _shroud(m, head, metal_trim(P.OLIVE, 2))
    _arc_rails(m, head, metal_trim(P.IRON, 3), up_lo=12.0, up_hi=14.2, z0=-7.94, z1=2.06)
    _chinstrap(m, head, fabric(EMR, '6b47_ch', 2), up_hi=4.2)
    return m


def model_combat_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    ch = fabric(P.CHARCOAL, 'comb', 3, velcro=(-4, 4, 18, 19))
    _helmet_shell(m, head, ch, up_brow=12.0, up_nape=4.5, up_ear=8.5, ear_d=7)
    _arc_rails(m, head, metal_trim(P.IRON, 4))
    _shroud(m, head, metal_trim(P.IRON, 3))
    m.box(head, (-4, 4), (6.5, 10.5), (10.06, 11.06), fabric(BLACK, 'comb_cw', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    _ear_cups(m, head, fabric(BLACK, 'comb_ec', 3), fabric(BLACK, 'comb_m', 2))
    return m


def model_exfil_helmet() -> Model:
    """Team Wendy EXFIL high-cut helmet with signature crown vents, dark Wendy 3.0 rails, counterweight & headset."""
    m = Model()
    head = m.group('head_shell')
    tan = fabric(MC_TAN, 'exfil', 4, camo=COYOTE)
    _helmet_shell(m, head, tan, up_brow=12.0, up_nape=4.5, up_ear=8.5, ear_d=7)
    m.box(head, (-5, 5), (18.56, 19.26), (-7, 7), fabric(COYOTE, 'exfil_c', 2),
          faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    def wendy_rail(tx: Texel) -> Colour:
        if tx.face in ('WEST', 'EAST') and tx.j == 1 and 2 <= tx.i <= tx.w - 3:
            return MC_TAN[5]
        return fabric(BLACK, 'exfil_r', 3)(tx)
    _arc_rails(m, head, wendy_rail)
    _shroud(m, head, fabric(BLACK, 'exfil_s', 3))
    m.box(head, (-4, 4), (6.0, 9.5), (10.06, 11.06), fabric(BLACK, 'exfil_cw', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    _ear_cups(m, head, fabric(COYOTE, 'exfil_ec', 3), fabric(BLACK, 'exfil_m', 2))
    return m


def model_mich_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    coy = fabric(COYOTE, 'mich', 3)
    _helmet_shell(m, head, coy, up_brow=11.5, up_nape=2.8, up_ear=4.0, ear_d=12, flare_ear=True)
    def cat_eye_band(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and tx.i in (6, 7, tx.w - 8, tx.w - 7):
            return MC_TAN[6]
        return fabric(P.OLIVE, 'mich_b', 2)(tx)
    _box(m, head, (-10, 10), (12.0, 13.4), (-10, 10), cat_eye_band, grow=0.14)
    _shroud(m, head, fabric(BLACK, 'mich_s', 2), z_back=-10.2)
    m.box(head, (-4, 4), (5.5, 9.5), (10.06, 11.06), fabric(COYOTE, 'mich_cw', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    _chinstrap(m, head, fabric(COYOTE, 'mich_ch', 2), up_hi=4.0)
    return m


def model_zsh_helmet() -> Model:
    m = Model()
    head = m.group('head_shell')
    sh = fabric(FORTRESS, 'zsh', 3)
    _helmet_shell(m, head, sh, up_brow=11.2, up_nape=2.2, up_ear=2.5, ear_d=13, flare_ear=True)
    m.box(head, (11.06, 12.06), (7.0, 9.5), (-1.5, 1.5), metal_trim(P.IRON, 4),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    def visor_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
                return BLACK[1]
            if tx.i == tx.j + 2:
                return P.IRON[6]
            return P.IRON[4]
        return BLACK[2]
    visor = m.child(head, (0, -11.8, -10.3), (-0.32, 0, 0))
    m.box(visor, (-10, 10), (10.2, 15.0), (-11.4, -10.4), visor_paint)
    _chinstrap(m, head, fabric(BLACK, 'zsh_ch', 2), up_hi=2.5)
    return m


def model_bastion_helmet() -> Model:
    """Bastion UHMWPE shell up-armored with thick boron-carbide ceramic SLAAP brow/crown plates + NVG shroud."""
    m = Model()
    head = m.group('head_shell')
    des = fabric(DESERT, 'bast', 4, camo=COYOTE)
    slaap = fabric(COYOTE, 'bast_sl', 2)
    _helmet_shell(m, head, des, up_brow=12.0, up_nape=4.5, up_ear=8.5, ear_d=7)
    # Thick ceramic SLAAP armor slab over front & upper crown + NVG shroud mounted outside SLAAP
    m.box(head, (-9, 9), (11.94, 17.8), (-11.12, -10.12), slaap)
    m.box(head, (-8, 8), (18.56, 19.36), (-9, 1), slaap, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    _shroud(m, head, metal_trim(P.IRON, 4), up_lo=12.6, up_hi=15.6, z_back=-11.12)
    _arc_rails(m, head, metal_trim(P.IRON, 4))
    m.box(head, (-4, 4), (6.5, 10.5), (10.06, 11.06), fabric(DESERT, 'bast_cw', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    _ear_cups(m, head, fabric(DESERT, 'bast_ec', 3), fabric(BLACK, 'bast_m', 2))
    return m


def _armored_visor_helmet(m: Model, head: Part, shell_paint, shield_paint, wing_paint, hinge_paint, *,
                          slit_lo: float, slit_hi: float, bezel: Colour | None = None,
                          left_radio_paint=None) -> None:
    """Heavy assault helmet with extended cheek rim, wrap-around face-shield cheek wings, and an open eye slit."""
    _helmet_shell(m, head, shell_paint, up_brow=11.5, up_nape=2.0, up_ear=2.0, ear_d=16, flare_ear=True)
    # Stepped wrap-around face-shield cheek wings sealing the side gap back past the extended helmet cheek rim
    m.box(head, (9.12, 10.12), (0.34, 11.4), (-10.8, -4.8), wing_paint, both=True)
    m.box(head, (10.16, 11.16), (10.3, 12.2), (-10.8, -2.8), hinge_paint, both=True)
    if left_radio_paint is not None:
        m.box(head, (11.06, 12.06), (4.5, 8.5), (0.5, 4.5), left_radio_paint,
              faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))

    def upper(tx: Texel) -> Colour:
        if bezel and tx.face == 'NORTH' and tx.j == tx.h - 1 and 5 <= tx.i <= tx.w - 6:
            return bezel
        return shield_paint(tx)

    def lower(tx: Texel) -> Colour:
        if bezel and tx.face == 'NORTH' and tx.j == 0 and 5 <= tx.i <= tx.w - 6:
            return bezel
        return shield_paint(tx)

    m.box(head, (-10, 10), (slit_hi, 13.4), (-11.3, -10.3), upper)
    m.box(head, (-10, 10), (0.3, slit_lo), (-11.3, -10.3), lower)
    m.box(head, (5, 10), (slit_lo, slit_hi), (-11.3, -10.3), shield_paint,
          faces=('WEST', 'NORTH', 'EAST', 'SOUTH'), both=True)


def model_altyn_helmet() -> Model:
    """Altyn titanium assault helmet: rounded olive shell, left comms box, armored viewport face shield."""
    m = Model()
    head = m.group('head_shell')
    sh = fabric(P.OLIVE, 'altyn', 3)
    shield = plate_face(P.OLIVE, 'altyn_fs', 4, trim=FORTRESS[1])
    wing = plate_face(P.OLIVE, 'altyn_cw', 4, trim=FORTRESS[1])
    _armored_visor_helmet(m, head, sh, shield, wing, metal_trim(P.IRON, 2),
                          slit_lo=6.2, slit_hi=8.8, bezel=BLACK[1],
                          left_radio_paint=fabric(BLACK, 'altyn_rad', 2))
    return m


def model_maska_helmet() -> Model:
    """Maska-1Sch military/police steel assault helmet: monolithic matte fortress steel shield & narrow viewing slit."""
    m = Model()
    head = m.group('head_shell')
    sh = fabric(FORTRESS, 'maska', 3)
    shield = plate_face(FORTRESS, 'maska_fs', 4, trim=FORTRESS[0])
    wing = plate_face(FORTRESS, 'maska_cw', 4, trim=FORTRESS[0])
    _armored_visor_helmet(m, head, sh, shield, wing, metal_trim(BLACK, 2), slit_lo=6.8, slit_hi=8.0, bezel=BLACK[0])
    return m


# --- The 12 3D Body Armors -------------------------------------------------------------------------------------------

def model_soft_vest() -> Model:
    m = Model()
    body = m.group('body_shell')
    p = fabric(BLACK, 'soft', 3, velcro=(-4, 4, -8, -4))
    m.box(body, (-9, 9), (-23, 0), (-5, 5), p)
    _shoulders(m, body, BLACK, 'soft', x_in=5, x_out=8, up_lo=0, up_hi=1)
    # Slim internal Kevlar panels front & back (0.5 vanilla px proud)
    top_p, main_p = sapi_painters(BLACK, 'soft_pl', 3, trim=BLACK[1], top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-3, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=6)
    return m


def model_module_3m() -> Model:
    m = Model()
    body = m.group('body_shell')
    white_p = fabric(OFFWHITE, '3m', 4)
    white_top, white_main = sapi_painters(OFFWHITE, '3m_pl', 4, top_hw=5, main_hw=7)
    strap_p = fabric(BLACK, '3m_str', 3)
    # Chest-only high crop: lower abdomen [-24, -17] stays visibly bare; stops at -15 to avoid coplanar overlap with band
    m.box(body, (-9, 9), (-15, 0), (-5, 5), white_p)
    _shoulders(m, body, OFFWHITE, '3m', x_in=5, x_out=8, up_lo=0, up_hi=1, buckle=RED[3])
    _sapi_plates(m, body, white_top, white_main, up_top=-3, up_split=-6, up_bot=-14.5,
                 top_hw=5, main_hw=7, z_in=5, z_out=6)
    # Lower cinch band & buckles (inflated slightly to wrap cleanly without overlapping torso)
    _box(m, body, (-9, 9), (-17, -15), (-5, 5), strap_p, grow=0.04)
    return m


def model_6b2_vest() -> Model:
    m = Model()
    body = m.group('body_shell')
    kh = fabric(KHAKI, '6b2', 4)
    trim = P.OLIVE[1]
    m.box(body, (-9, 9), (-24, 0), (-5, 5), kh)
    _shoulders(m, body, KHAKI, '6b2', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    # Segmented titanium pocket rows front & back (inner flush faces omitted)
    def pockets(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH'):
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1) or tx.i % 4 == 0:
                return trim
        return fabric(KHAKI, '6b2_pk', 5)(tx)

    for z0, z1, faces in (
        (-6, -5, ('DOWN', 'UP', 'WEST', 'NORTH', 'EAST')),
        (5, 6, ('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH')),
    ):
        m.box(body, (-7, 7), (-11, -4), (z0, z1), pockets, faces=faces)
        m.box(body, (-8, 8), (-22, -13), (z0, z1), pockets, faces=faces)
    # Waist belt strap
    _box(m, body, (-10, 10), (-23, -21), (-5, 5), fabric(P.OLIVE, '6b2_b', 2), grow=0.04)
    _collar(m, body, fabric(KHAKI, '6b2_c', 3), back_hi=2.0, side_hi=1.5)
    return m


def model_police_vest() -> Model:
    m = Model()
    body = m.group('body_shell')
    nv = fabric(P.NAVY, 'pol', 3)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), nv)
    _shoulders(m, body, P.NAVY, 'pol', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(P.NAVY, 'pol_pl', 4, trim=P.NAVY[1], top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-3, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=6)
    _placard(m, body, WHITE[6], P.NAVY[1], POLICE_ROWS, front_up=-11.5, back_up=-10.5, z_plate=6.0)
    _box(m, body, (-10, 10), (-23, -15), (-5, 5), fabric(P.NAVY, 'pol_cb', 2), grow=0.04)
    _collar(m, body, fabric(P.NAVY, 'pol_col', 3), back_hi=3.0, side_hi=2.0)
    return m


def model_press_vest() -> Model:
    m = Model()
    body = m.group('body_shell')
    pb = fabric(PRESS_BLUE, 'press', 4)
    m.box(body, (-9, 9), (-23, 0), (-5, 5), pb)
    _shoulders(m, body, BLACK, 'press', x_in=4, x_out=8, up_lo=0, up_hi=1)
    top_p, main_p = sapi_painters(PRESS_BLUE, 'press_pl', 5, trim=BLACK[1], top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-3, up_split=-6, up_bot=-21, top_hw=5, main_hw=7, z_in=5, z_out=6)
    _placard(m, body, WHITE[6], BLACK[1], PRESS_ROWS, front_up=-11.5, back_up=-10.5, z_plate=6.0)
    _box(m, body, (-10, 10), (-22, -16), (-5, 5), fabric(BLACK, 'press_b', 2), grow=0.04)
    return m


def model_6b23_armor() -> Model:
    m = Model()
    body = m.group('body_shell')
    camo_fn = fabric(P.OLIVE, '6b23', 3, camo=FORTRESS)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), camo_fn)
    _shoulders(m, body, P.OLIVE, '6b23', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(P.OLIVE, '6b23_pl', 4, trim=P.OLIVE[1], camo=FORTRESS, top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-7, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=6)
    _box(m, body, (-10, 10), (-23, -15), (-5, 5), fabric(P.OLIVE, '6b23_cb', 2, molle=True, camo=FORTRESS), grow=0.04)
    _collar(m, body, fabric(P.OLIVE, '6b23_c', 3, camo=FORTRESS), back_hi=3.5, side_hi=2.5, front_hi=0.5)
    _groin(m, body, [(5, -26.5, -23)], fabric(P.OLIVE, '6b23_g', 3, camo=FORTRESS))
    return m


def model_jpc_carrier() -> Model:
    """Minimalist chest-only plate carrier with true 3D open skeletal 3-bar cummerbund."""
    m = Model()
    body = m.group('body_shell')
    top_p, main_p = sapi_painters(MC_TAN, 'jpc_pl', 4, trim=MC_TAN[1], molle=True, camo=COYOTE, top_hw=5, main_hw=7)
    # Front & back SAPI plate bags only (chest-only: belly [-24, -16] completely exposed)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-16,
                 top_hw=5, main_hw=7, z_in=4, z_out=6, flush_torso=False)
    # Minimal Hypalon black A-frame shoulder straps
    _shoulders(m, body, BLACK, 'jpc', x_in=4, x_out=7, up_lo=-3, up_hi=1, z_span=5)
    # 3 separate skeletal side bars with real air gaps between them!
    bar_paint = fabric(MC_TAN, 'jpc_bar', 3)
    for y0, y1 in ((-15.5, -14.5), (-12.5, -11.5), (-9.5, -8.5)):
        m.box(body, (6, 9), (y0, y1), (-5, 5), bar_paint, both=True)
    return m


def model_plate_carrier() -> Model:
    m = Model()
    body = m.group('body_shell')
    cb = fabric(COYOTE, 'pc', 3, molle=True)
    m.box(body, (-9, 9), (-23, -1), (-5, 5), cb)
    _shoulders(m, body, COYOTE, 'pc', x_in=4, x_out=8, up_lo=-1, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(COYOTE, 'pc_pl', 4, trim=COYOTE[1], molle=True, top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=6)
    # Side cummerbund pods + rear drag handle (inner touching faces omitted)
    m.box(body, (9, 10), (-22, -14), (-4, 4), fabric(COYOTE, 'pc_side', 3, molle=True),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    m.box(body, (-3, 3), (-5, -3), (6, 7), fabric(COYOTE, 'pc_drag', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    return m


def model_6b45_armor() -> Model:
    m = Model()
    body = m.group('body_shell')
    emr = fabric(EMR, '6b45', 3, molle=True, camo=P.OLIVE)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), emr)
    _shoulders(m, body, EMR, '6b45', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(EMR, '6b45_pl', 4, trim=EMR[0], molle=True, camo=P.OLIVE, top_hw=5, main_hw=7)
    # Thick 2-unit Granit ceramic plate housing
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=7)
    _box(m, body, (-10, 10), (-23, -14), (-5, 5), fabric(EMR, '6b45_cb', 2, molle=True, camo=P.OLIVE), grow=0.04)
    _collar(m, body, fabric(EMR, '6b45_col', 3, camo=P.OLIVE), back_hi=3.5, side_hi=2.5, front_hi=0.5)
    _groin(m, body, [(5, -27.5, -23)], fabric(EMR, '6b45_g', 3, molle=True, camo=P.OLIVE))
    return m


def model_slick_carrier() -> Model:
    m = Model()
    body = m.group('body_shell')
    # Elastic chest-only waistband + smooth covert heavy UHMWPE plate bag (non-coplanar with plate bottom -16)
    m.box(body, (-9, 9), (-15.5, -9), (-5, 5), fabric(BLACK, 'slk_b', 2))
    _shoulders(m, body, BLACK, 'slk', x_in=4, x_out=7, up_lo=-9, up_hi=1, z_span=5)
    top_p, main_p = sapi_painters(BLACK, 'slk_pl', 4, trim=P.IRON[2], top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-16,
                 top_hw=5, main_hw=7, z_in=4, z_out=6, flush_torso=False)
    return m


def model_iotv_armor() -> Model:
    m = Model()
    body = m.group('body_shell')
    des = fabric(DESERT, 'iotv', 3, molle=True, camo=COYOTE)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), des)
    _shoulders(m, body, DESERT, 'iotv', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(DESERT, 'iotv_pl', 4, trim=DESERT[1], molle=True, camo=COYOTE, top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=7)
    m.box(body, (9, 10), (-23, -13), (-4, 4), fabric(DESERT, 'iotv_s', 3, molle=True),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    _collar(m, body, fabric(DESERT, 'iotv_col', 4, camo=COYOTE), back_hi=4.0, side_hi=3.0, front_hi=1.0, wide=True)
    _groin(m, body, [(6, -27, -23), (4, -30, -27)], fabric(DESERT, 'iotv_g', 3, molle=True, camo=COYOTE), z_front=-7, z_back=-5)

    # Squared DAPS shoulder pauldrons on left_arm (mirrored to right_arm), spaced to clear torso & cuff
    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-6, 5), (-5, 5), fabric(DESERT, 'iotv_ac', 3, camo=COYOTE), grow=0.02)
    def daps(tx: Texel) -> Colour:
        if tx.face == 'EAST' and -2.5 <= tx.up <= -0.5:
            return fabric(BLACK, 'iotv_dstr', 2)(tx)
        return fabric(DESERT, 'iotv_daps', 4, molle=True, camo=COYOTE)(tx)
    _box(m, la, (7.10, 8.10), (-7, 4), (-5, 5), daps, grow=0.04)
    m.mirrored(la, lambda _: 'right_arm_shell')
    return m


def model_heavy_armor() -> Model:
    """6B43 Zabralo fortress armor: high gorget, double-thick Granit slab, two-tier bell pauldrons, heavy groin apron."""
    m = Model()
    body = m.group('body_shell')
    fg = fabric(FORTRESS, 'hvy', 3, molle=True, camo=EMR)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), fg)
    _shoulders(m, body, FORTRESS, 'hvy', x_in=4, x_out=9, up_lo=0, up_hi=2, padded=True)
    top_p, main_p = sapi_painters(FORTRESS, 'hvy_pl', 4, trim=FORTRESS[0], molle=True, camo=EMR, top_hw=6, main_hw=8)
    _sapi_plates(m, body, top_p, main_p, up_top=-1.5, up_split=-6, up_bot=-23, top_hw=6, main_hw=8, z_in=5, z_out=7)
    # Extra lower belly ballistic pad + heavy side plate flanks (buried inner faces omitted / offset)
    m.box(body, (-6.5, 6.5), (-22.5, -14), (-8, -7), fabric(FORTRESS, 'hvy_bel', 3, molle=True),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    _box(m, body, (9.04, 10.04), (-23, -12), (-5, 5), fabric(FORTRESS, 'hvy_s', 2, molle=True),
         both=True, grow=(0.0, 0.0, 0.04))
    _collar(m, body, fabric(FORTRESS, 'hvy_col', 4, camo=EMR), back_hi=4.5, side_hi=3.5, front_hi=1.5, wide=True)
    _groin(m, body, [(7, -28, -23), (5, -32, -28)], fabric(FORTRESS, 'hvy_g', 3, molle=True, camo=EMR),
           z_front=-7, z_back=-5, tilt=-0.18)

    # Two-tier bell shoulder pauldrons on left_arm (mirrored to right_arm), stair-stepped to eliminate overlaps
    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-7, 5), (-5, 5), fabric(FORTRESS, 'hvy_ac', 3, camo=EMR), grow=0.02)
    _box(m, la, (6, 8), (-1, 4.5), (-5, 5), fabric(FORTRESS, 'hvy_cap', 5, camo=EMR), grow=0.06)
    m.box(la, (7.08, 9.08), (-8, 0), (-4, 4), fabric(FORTRESS, 'hvy_sh', 4, molle=True, camo=EMR))
    m.mirrored(la, lambda _: 'right_arm_shell')
    return m


MODELS_3D: dict[str, callable] = {
    'bump_helmet': model_bump_helmet,
    'riot_helmet': model_riot_helmet,
    'steel_helmet': model_steel_helmet,
    'kevlar_helmet': model_kevlar_helmet,
    'press_helmet': model_press_helmet,
    '6b47_helmet': model_6b47_helmet,
    'combat_helmet': model_combat_helmet,
    'exfil_helmet': model_exfil_helmet,
    'mich_helmet': model_mich_helmet,
    'zsh_helmet': model_zsh_helmet,
    'bastion_helmet': model_bastion_helmet,
    'altyn_helmet': model_altyn_helmet,
    'maska_helmet': model_maska_helmet,
    'soft_vest': model_soft_vest,
    'module_3m': model_module_3m,
    '6b2_vest': model_6b2_vest,
    'police_vest': model_police_vest,
    'press_vest': model_press_vest,
    '6b23_armor': model_6b23_armor,
    'jpc_carrier': model_jpc_carrier,
    'plate_carrier': model_plate_carrier,
    '6b45_armor': model_6b45_armor,
    'slick_carrier': model_slick_carrier,
    'iotv_armor': model_iotv_armor,
    'heavy_armor': model_heavy_armor,
}


# --- Generated Java Client Class --------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.guns.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.guns.ApocGuns;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * Generated by {@code tools/art/apoc_art/armour.py}: 2x fine 3D HumanoidModels for ballistic helmets and body armour,
 * scaled by 0.5 on each limb's {@code shell} child so plates, collars, cummerbunds, pauldrons, visors and shields clear
 * the player's outer skin.
 */
public final class ArmourModels {
    public static final Set<String> THREE_D = Set.of(@NAMES@);

    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> BACK = EnumSet.of(Direction.SOUTH);
    private static final Map<String, WornModel> CACHE = new HashMap<>();

    private ArmourModels() {}

    public static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ApocGuns.id("armor_" + name), "main");
    }

    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        for (String name : THREE_D) event.registerLayerDefinition(layer(name), () -> createLayer(name));
    }

    public static void registerExtensions(RegisterClientExtensionsEvent event) {
        Item[] items = ApocGuns.ARMOUR.stream()
                .map(holder -> (Item) holder.get())
                .filter(item -> THREE_D.contains(BuiltInRegistries.ITEM.getKey(item).getPath()))
                .toArray(Item[]::new);
        event.registerItem(new IClientItemExtensions() {
            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
                String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                WornModel model = CACHE.computeIfAbsent(path, key -> new WornModel(Minecraft.getInstance().getEntityModels().bakeLayer(layer(key))));
                copyPose(original, model);
                model.setAllVisible(false);
                if (slot == EquipmentSlot.HEAD) {
                    model.head.visible = true;
                } else {
                    model.body.visible = true;
                    model.rightArm.visible = true;
                    model.leftArm.visible = true;
                }
                return model;
            }
        }, items);
    }

    @SuppressWarnings("unchecked")
    private static <T extends LivingEntity> void copyPose(HumanoidModel<T> from, HumanoidModel<?> to) {
        from.copyPropertiesTo((HumanoidModel<T>) to);
    }

    public static LayerDefinition createLayer(String name) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition rightArm = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        PartDefinition leftArm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        switch (name) {
@CASES@
            default -> throw new IllegalArgumentException("Unknown 3D armour model: " + name);
        }
        return LayerDefinition.create(mesh, @SIZE@, @SIZE@);
    }

@BUILDERS@

    public static final class WornModel extends HumanoidModel<LivingEntity> {
        private final ModelPart headShell;
        private final ModelPart headPlacard;
        private final ModelPart bodyShell;
        private final ModelPart bodyPlacard;
        private final ModelPart leftShell;
        private final ModelPart rightShell;

        public WornModel(ModelPart root) {
            super(root);
            this.headShell = this.head.hasChild("shell") ? this.head.getChild("shell") : null;
            this.headPlacard = this.headShell != null && this.headShell.hasChild("placard") ? this.headShell.getChild("placard") : null;
            this.bodyShell = this.body.hasChild("shell") ? this.body.getChild("shell") : null;
            this.bodyPlacard = this.bodyShell != null && this.bodyShell.hasChild("placard") ? this.bodyShell.getChild("placard") : null;
            this.leftShell = this.leftArm.hasChild("shell") ? this.leftArm.getChild("shell") : null;
            this.rightShell = this.rightArm.hasChild("shell") ? this.rightArm.getChild("shell") : null;
            scaleShells();
        }

        private void scaleShells() {
            if (this.headShell != null) scaleHalf(this.headShell);
            if (this.headPlacard != null) scaleHalf(this.headPlacard);
            if (this.bodyShell != null) scaleHalf(this.bodyShell);
            if (this.bodyPlacard != null) scaleHalf(this.bodyPlacard);
            if (this.leftShell != null) scaleHalf(this.leftShell);
            if (this.rightShell != null) scaleHalf(this.rightShell);
        }

        private static void scaleHalf(ModelPart part) {
            part.xScale = 0.5F;
            part.yScale = 0.5F;
            part.zScale = 0.5F;
        }

        @Override
        public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
            scaleShells();
            super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
        }
    }
}
'''


def _java_body(m: Model) -> list[str]:
    from .partmodel import camel, face_set
    out: list[str] = []

    def num(v: float) -> str:
        v = round(v, 4) + 0.0
        return f'{v:.4f}'.rstrip('0').rstrip('.') + 'F'

    def grow_arg(c) -> str | None:
        g = getattr(c, 'grow', None) or (getattr(c.twin, 'grow', None) if c.twin else None)
        if not g:
            return None
        gx, gy, gz = g
        if abs(gx - gy) < 1e-6 and abs(gy - gz) < 1e-6:
            return f'new CubeDeformation({num(gx)})'
        return f'new CubeDeformation({", ".join(num(v) for v in (gx, gy, gz))})'

    def visit(part: Part, var: str) -> None:
        for k in part.children:
            cubes = 'CubeListBuilder.create()'
            uv = None
            for c in k.cubes:
                if c.mirror:
                    cubes += '.mirror()'
                if c.uv != uv:
                    cubes += f'.texOffs({c.uv[0]}, {c.uv[1]})'
                    uv = c.uv
                coords = ', '.join(num(v) for v in (*c.lo, *c.size))
                deform = grow_arg(c)
                if deform is not None:
                    cubes += f'.addBox({coords}, {deform})'
                elif set(c.faces) != set(FACES):
                    cubes += f'.addBox({coords}, {face_set(c.faces)})'
                else:
                    cubes += f'.addBox({coords})'
                if c.mirror:
                    cubes += '.mirror(false)'
            pose = 'PartPose.ZERO'
            if any(abs(r) > 1e-6 for r in k.rot):
                pose = f'PartPose.offsetAndRotation({", ".join(num(v) for v in (*k.pivot, *k.rot))})'
            elif any(abs(v) > 1e-6 for v in k.pivot):
                pose = f'PartPose.offset({", ".join(num(v) for v in k.pivot)})'
            target_var, target_name = {
                'head_shell': ('head', 'shell'),
                'body_shell': ('body', 'shell'),
                'left_arm_shell': ('leftArm', 'shell'),
                'right_arm_shell': ('rightArm', 'shell'),
            }.get(k.name, (var, k.name))
            call = f'{target_var}.addOrReplaceChild("{target_name}", {cubes}, {pose});'
            if k.children:
                child_var = camel(k.name)
                out.append(f'PartDefinition {child_var} = {call}')
                visit(k, child_var)
            else:
                out.append(call)

    visit(m.root, 'root')
    return out


def _method_name(name: str) -> str:
    return 'build_' + name


def generate_java(built: dict[str, Model]) -> str:
    names = ', '.join(f'"{name}"' for name in MODELS_3D)
    cases = '\n'.join(f'            case "{name}" -> {_method_name(name)}(head, body, leftArm, rightArm);' for name in MODELS_3D)
    builders = []
    for name, m in built.items():
        body_lines = '\n'.join('        ' + l for l in _java_body(m))
        builders.append(f'    private static void {_method_name(name)}(PartDefinition head, PartDefinition body, PartDefinition leftArm, PartDefinition rightArm) {{\n{body_lines}\n    }}')
    return (JAVA
            .replace('@NAMES@', names)
            .replace('@CASES@', cases)
            .replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def export(root) -> list:
    from .export import assets
    a = assets(root, 'guns', 'apoc_guns')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    built: dict[str, Model] = {}
    for name, fn in MODELS_3D.items():
        m = fn()
        tex, _ = m.paint(MODEL_SIZE)
        built[name] = m
        out.append(tex.save(a / 'textures/models/armor' / f'{name}.png'))
    java_path = root / 'apoc-guns/src/main/java/dev/apoc/guns/client/ArmourModels.java'
    java_path.parent.mkdir(parents=True, exist_ok=True)
    java_path.write_text(generate_java(built), encoding='utf-8', newline='\n')
    out.append(java_path)
    return out
