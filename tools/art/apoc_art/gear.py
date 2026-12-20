"""apoc-gear's worn gear (decision 80): chest rigs and backpacks, masks and goggles; 16x16 icons and 2x fine 3D models on
128x128 sheets, and the ghosts its empty slots show. A piece may come in patterns: the same model, another sheet and icon
(``PATTERNS``); the mod reads which there are from ``assets/apoc_gear/patterns/<item>.json``, written here.

Each chest rig and backpack is built in four snug fits from parameterised builders: ``<item>`` over the bare body
(clearing the outer jacket layer), ``<item>_over`` snug over vanilla chestplates and light/medium vests,
``<item>_heavy`` over heavy ballistic plate armours (6B45, IOTV, 6B43), and ``<item>_bulky`` over ghillie jackets and
bulky camouflage coats. Units as in ``armour``: 1 = half a vanilla pixel; ``Cube.net`` requires integer X widths and
Z depths.
"""
from __future__ import annotations

import math

from . import palette as P
from .armour import (
    ALTYN_GLASS, BLACK, BRASS, COYOTE, DESERT, EMR, FORTRESS, KHAKI, KITSUNE_RED, KITSUNE_WHITE,
    MC_TAN, MODEL_SIZE, OFFWHITE, SHEARLING, WORK_TAN, _box, _java_body, fabric, fur_paint, legend, metal_trim,
)
from .icons import RED, art, write_items
from .palette import Ramp, ramp
from .partmodel import FACES, Lit, Model, Part, Texel
from .px import Canvas, Colour, h01

BARE = {
    'zf': 5.0, 'df': 1, 'zb': 5.0, 'db': 1, 'side_x': 8.65, 'side_w': 1,
    'bx': 9.5, 'sz': (-5.5, 5.5), 'vest_widen': 0, 'top_lo': 0.6, 'top_hi': 1.6,
}
OVER = {
    'zf': 5.88, 'df': 1, 'zb': 6.12, 'db': 1, 'side_x': 10.12, 'side_w': 1,
    'bx': 10.5, 'sz': (-6.4, 6.6), 'vest_widen': 2, 'top_lo': 1.15, 'top_hi': 2.50,
}
HEAVY = {
    'zf': 7.2, 'df': 2, 'zb': 6.8, 'db': 1, 'side_x': 10.16, 'side_w': 1,
    'bx': 10.5, 'sz': (-8.6, 7.4), 'vest_widen': 2, 'top_lo': 1.62, 'top_hi': 2.72,
}
BULKY = {
    'zf': 7.3, 'df': 2, 'zb': 8.7, 'db': 1, 'side_x': 11.24, 'side_w': 1,
    'bx': 11.5, 'sz': (-8.7, 9.3), 'vest_widen': 3, 'top_lo': 2.44, 'top_hi': 3.44,
}
FITS = {'': BARE, '_over': OVER, '_heavy': HEAVY, '_bulky': BULKY}

STRAP = P.CHARCOAL
IDEA_BLUE = ramp('idea_blue', '#0a2259', '#103485', '#1849b3', '#2462db', '#3b7ef2', '#649df7', '#99c2fc')
IDEA_YELLOW = ramp('idea_yellow', '#594300', '#826300', '#ad8505', '#d6a811', '#f2c629', '#ffe052', '#fff099')
HIVIS_LIME = ramp('hivis_lime', '#3d4d08', '#566b0c', '#718c10', '#8eb016', '#abd41c', '#c5ed26', '#dcf748')
REFLECT_SILVER = ramp('reflect_silver', '#565e66', '#6e7780', '#88929c', '#a3adb8', '#bfc8d1', '#dae1e8', '#f0f5fa')
SCAV_MOSS = ramp('scav_moss', '#1d2418', '#2b3523', '#3b4830', '#4d5c3f', '#627351', '#798b66', '#93a47f')
FADED_CANVAS = ramp('faded_canvas', '#3b3526', '#524a36', '#6b6047', '#85785a', '#9e906f', '#b8aa88', '#cfc2a3')
RANDOSERU_RED = ramp('randoseru_red', '#4a090d', '#6e0e14', '#94141c', '#bc1c26', '#d92b36', '#ed4c57', '#fa7a83')
SAKURA_PINK = ramp('sakura_pink', '#663448', '#8a4862', '#b06180', '#d480a0', '#eba3be', '#f7c5d8', '#ffe3ee')
SKY_RANDOSERU = ramp('sky_randoseru', '#15446b', '#1e5f94', '#2a7ec2', '#3ea0eb', '#66bcf7', '#94d3fc', '#c7e9ff')
SAFETY_YELLOW = ramp('safety_yellow', '#6b5300', '#967500', '#c49b00', '#ebbf09', '#fad628', '#ffe75e', '#fff49e')
PILGRIM_BLUE = ramp('pilgrim_blue', '#0a2066', '#113399', '#1949cc', '#2666f0', '#4888fa', '#78adff', '#b0d0ff')
PILGRIM_PLUM = ramp('pilgrim_plum', '#380a36', '#541252', '#751c72', '#992895', '#bd40b8', '#db66d6', '#f299ee')
PLUSH_BEAR = ramp('plush_bear', '#3b200d', '#573115', '#75441f', '#965a2b', '#b5723c', '#cf8d55', '#e6ad7a')
CAMPER_TAN = ramp('camper_tan', '#42311b', '#5e4728', '#7d6038', '#9c7a4b', '#b89462', '#d1b080', '#e6cba1')
ENAMEL_SKY = ramp('enamel_sky', '#1d4f63', '#2a6f8a', '#3b92b3', '#54b4d6', '#7ad0ed', '#a8e3f7', '#d6f3fc')

NO_SOUTH = tuple(f for f in FACES if f != 'SOUTH')
NO_NORTH = tuple(f for f in FACES if f != 'NORTH')
NO_DOWN = tuple(f for f in FACES if f != 'DOWN')
NO_UP = tuple(f for f in FACES if f != 'UP')
NO_CAPS = tuple(f for f in FACES if f not in ('DOWN', 'UP'))
NO_SIDES = tuple(f for f in FACES if f not in ('WEST', 'EAST'))
NO_EAST = tuple(f for f in FACES if f != 'EAST')
NO_WEST = tuple(f for f in FACES if f != 'WEST')


# --- Icons (16x16) ----------------------------------------------------------------------------------------------------

def type56_rig() -> Canvas:
    return art("""
................
...ss......ss...
...ss......ss...
...ss......ss...
..bbbbbbbbbbbb..
..bccccccccccb..
.bbdddbdddbdddbb
.bbeeebeeebeeebb
.bbeeebeeebeeebb
.bbeeebeeebeeebb
..bbbbbbbbbbbb..
.ssssssssssssss.
................
................
................
................
""", legend(KHAKI, s=STRAP[2]))


def idea_rig() -> Canvas:
    return art("""
................
...yy......yy...
...yy......yy...
...yy......yy...
..yyyyyyyyyyyy..
..cdddddddddddc.
.cdeebdeebdeebdc
.cdeebdeebdeebdc
.cyyyyyyyyyyyyc.
.cdddddddddddc..
..bccccccccccb..
.yyyyyyyyyyyyyy.
................
................
................
................
""", legend(IDEA_BLUE, y=IDEA_YELLOW[4]))


def bank_robber_rig() -> Canvas:
    return art("""
................
...aa......aa...
...aa......aa...
....a......a....
...mm.mm.mm.mm..
..mddmddmddmddm.
..cddecddecddec.
..cddecddecddec.
..bccccccccccccb
..abbbbbbbbbbbba
...aaaaaaaaaaaa.
................
................
................
................
................
""", legend(BLACK, m=P.IRON[3]))


def high_vis_vest() -> Canvas:
    return art("""
................
..bb........bb..
..bSb......bSb..
..bSbb....bbSb..
..cdcck..kccdc..
..cddck..kcddc..
.bSSSSk..kSSSSb.
.bcddck..kcddcb.
.bSSSSk..kSSSSb.
.bcddcckkccddcb.
.bdddfckkcfdddb.
.bddddckkcddddb.
..bbbb....bbbb..
................
................
................
""", legend(HIVIS_LIME, S=REFLECT_SILVER[6], k=BLACK[1]))


def scav_vest() -> Canvas:
    return art("""
................
..yy........yy..
..yy........yy..
..ybb......bby..
..ycdf....fdcy..
..bddb....bddb..
..bcccmmmmcccb..
..bdddc..cdddb..
.bbdddc..cdddbb.
.bceeeb..beeecb.
.bceccb..bccecb.
.bbbbbb..bbbbbb.
................
................
................
................
""", legend(SCAV_MOSS, y=P.DENIM[4], m=BLACK[2]))


def lifchik_rig() -> Canvas:
    return art("""
................
...ss......ss...
...ss......ss...
..ccddddddddcc..
.bbdddbdddbddbb.
.bdeeedeeedeeeb.
.bdeeedeeedeeeb.
.bbcccddddcccbb.
.ssddbddbddbdss.
.ssccbccbccbcss.
..sbbbbbbbbbbss.
..ssssssssssss..
................
................
................
................
""", legend(FADED_CANVAS, s=FADED_CANVAS[1]))


def police_rig() -> Canvas:
    return art("""
................
..kk........kk..
..kR........kk..
..kRb......bck..
..kccww..wccck..
..bcddk..kddcb..
.bcdcck..kccdcb.
.bdddkk..kkdddb.
.beedbdccdbdeeb.
.beedbeeedbdeeb.
.bcccbbbbbbcccb.
..bbbbbbbbbbbb..
................
................
................
................
""", legend(P.NAVY, k=BLACK[1], w=OFFWHITE[5], R=BLACK[2]))


def d3crm_rig() -> Canvas:
    return art("""
................
...ss......ss...
...ss......ss...
..mm.mm..mm.mm..
.bddbddbbddbddb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.bccccccccccccb.
ssssssssssssssss
.dd..........dd.
.dd..........dd.
................
................
................
""", legend(COYOTE, s=STRAP[2], m=P.IRON[2]))


def tarzan_rig() -> Canvas:
    return art("""
................
..kk........kk..
..kkb......bkk..
..bcc......ccb..
..bddk....kddb..
.bcddk....kddcb.
.bdeekm..mkdeeb.
.bdddk....kdddb.
.bcddk....kddcb.
.beeekm..mkeeeb.
.bbbbbk..kbbbbb.
................
................
................
................
................
""", legend(FORTRESS, k=BLACK[1], m=P.IRON[3]))


def rrv_rig() -> Canvas:
    return art("""
................
...cc......cc...
...cc......cc...
....cdddddddc...
...cddddddddc...
..bbccccccccbb..
.rRbcddbddbdccd.
.rRbeedeeedeecd.
.ccbeedeeedeecb.
.bbbccccccccbbb.
..ssssssssssss..
................
................
................
................
................
""", legend(DESERT, s=COYOTE[2], r=RED[2], R=RED[4]))


def _6sh117_rig() -> Canvas:
    return art("""
................
..cc........cc..
..ccb......bcc..
..bddd....dddb..
..bdcb....bcdb..
.bcddbc..cbddcb.
.bdeeeb..beeedb.
.bdeeedccdeeebd.
.bddddeeedddddb.
.bccbbccccbbccb.
..bb........bb..
................
................
................
................
................
""", legend(EMR))


def lbt1961_rig() -> Canvas:
    return art("""
................
...cc......cc...
...cc......cc...
..mbb......bbm..
.cddddddddddddc.
.cddeeddddeeddc.
.cdcccdbbdcccdc.
.cdffddeeddfddc.
.bdddccccccdddb.
..bbbbbbbbbbbb..
..ssssssssssss..
................
................
................
................
................
""", legend(COYOTE, s=COYOTE[1], m=P.IRON[3]))


def smersh_rig() -> Canvas:
    return art("""
................
..dd........dd..
..dd........dd..
..ddbb....bbdd..
..dd........dd..
..dd..dddd..dd..
..dddd....dddd..
.bbcccddddcccbb.
cdeeddddddddeedc
ceeebccccccbeeec
cdddbccccccbdddc
bbbbb......bbbbb
................
................
................
................
""", legend(P.OLIVE))


def alpha_rig() -> Canvas:
    return art("""
................
...cc......cc...
...cc......cc...
..bccddddddcccb.
.cddddddddddddc.
ccdeebdeebdeebdc
cddeebdeebdeebdc
cdeeedeeedeeeedc
cdcccdcccdcccdcc
ccddddddddddddcc
.bbbbbbbbbbbbbb.
.ssssssssssssss.
................
................
................
................
""", legend(P.OLIVE, s=BLACK[1]))


def _make_icon(fn, name: str):
    fn.__name__ = name
    return fn


def daypack() -> Canvas:
    return art("""
................
.....bbbbbb.....
....bccccccb....
...bcddddddcb...
..sbcccccccccbs.
..sbceeeeeeecbs.
..sbcefffffecbs.
..sbcefffffecbs.
..sbceeeeeeecbs.
..sbcccccccccbs.
..sbcccccccccbs.
...bbbbbbbbbbb..
................
................
................
................
""", legend(COYOTE, s=STRAP[2]))


def hiking_pack() -> Canvas:
    return art("""
....rrrrrrrr....
...rqqqqqqqqr...
...rrrrrrrrrr...
...bccccccccb...
..sbcddddddcbs..
..sbccccccccbs..
.tsbceeeeeecbst.
.tsbceffffecbst.
.tsbceffffecbst.
.tsbceeeeeecbst.
..sbccccccccbs..
..sbccccccccbs..
..sbccccccccbs..
...bbbbbbbbbb...
................
................
""", legend(EMR, s=STRAP[2], r=BRASS[2], q=BRASS[4], t=KHAKI[3]))


def veshmeshok_pack() -> Canvas:
    return art("""
................
......cccc......
.....cddddc.....
......kkkk......
....bcddddcb....
...bcddddddcb...
..bcddddddddcb..
..bcddccccddcb..
..bcddeeeeddcb..
..bcddeeeeddcb..
..bcccddddcccb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
""", legend(FADED_CANVAS, k=STRAP[2]))


def sling_pack() -> Canvas:
    return art("""
................
........kkkk....
.......kkbckk...
......kkbccck...
.....kkbddddb...
....kkbddddddb..
...kkbckkkcddb..
..kkbcdddddcbb..
..kbccdeeedccb..
...bcdeeeedcb...
...bccccccccb...
....bbbbbbbb....
................
................
................
................
""", legend(BLACK, k=COYOTE[4]))


def plush_bear_pack() -> Canvas:
    return art("""
................
...bb......bb...
..bWWb....bWWb..
..bbbbccccbbbb..
...bcddddddcb...
..bcddkWWkddcb..
..bcddWWWWddcb..
.bbccddkkddccbb.
.bWbcddddddcbWb.
..bbcdeeeedcbb..
...bcdeeeedcb...
...bcddddddcb...
...bbb....bbb...
...bWb....bWb...
................
................
""", legend(PLUSH_BEAR, W=SHEARLING[5], k=BLACK[0]))


def mbss_pack() -> Canvas:
    return art("""
..........kk....
.........kbbk...
....bccccb..k...
...bcddddcb.B...
...bckkkkcb.....
...bcddddcb.....
...bcdeedcb.....
...bcdeedcb.....
...bccccccb.....
...bcddddcb.....
...bcdeedcb.....
...bcddddcb.....
....bbbbbb......
................
................
................
""", legend(COYOTE, k=BLACK[1], B=SKY_RANDOSERU[4]))


def _ita_bag_icon(body: Ramp, lace: Colour, bow: Colour):
    def draw() -> Canvas:
        return art("""
................
.....bbbbbb.....
....bccccccb....
...bWWrrrrWWb...
..bcWrrrrrrWcb..
..bcWGGGGGGWcb..
..bcWGpGCGGWcb..
..bcWGGGGGGWcb..
..bcWGyGGMGWcb..
..bcWGGGGGGWcb..
..bcWWWWWWWWcb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
""", legend(body, W=lace, r=bow, G=OFFWHITE[5], p=SAKURA_PINK[4], C=SKY_RANDOSERU[4], y=SAFETY_YELLOW[4], M=HIVIS_LIME[4]))
    return draw


def _randoseru_icon(body: Ramp, *, cover: Ramp | None = None):
    flap = cover or body

    def draw() -> Canvas:
        return art("""
................
....bbbbbbbb....
...bccccccccb...
..bcFFFFFFFFcb..
..bcFFFFFFFFcb..
..bcFFFFFFFFcb..
..bcFFFYYFFFcb..
..bcFFFFFFFFcb..
..bcFFFFFFFFcb..
..bcFFFFFFFFcb..
..bcFFsFFsFFcbY.
..bccccMMccccbY.
...bbbbMMbbbb...
................
................
................
""", legend(body, F=flap[4], Y=SAFETY_YELLOW[5] if cover else flap[4], s=REFLECT_SILVER[5], M=P.IRON[4]))
    return draw


def med_assault_pack() -> Canvas:
    return art("""
................
......RRRR......
...bccccccccb...
..bcddddddddcb..
..bcdWWWWWWdcb..
..bcdWWRRWWdcb..
..bcdWRRRRWidth.
""".replace("Width.", "Wdcb..") + """..bcdWWRRWWdcb..
..bcdWWWWWWdcb..
..bccccccccccb..
..bcddddddddcb..
..bcdeeeeeedcb..
...bbbbbbbbbb...
................
................
................
""", legend(FORTRESS, R=KITSUNE_RED[4], W=KITSUNE_WHITE[6]))


def _trizip_icon(body: Ramp, accent: Colour):
    def draw() -> Canvas:
        return art("""
................
.....bbbbbb.....
....bccccccb....
...bcddddddcb...
..bkddddddddkb..
..bdkdddddckdb..
..bddkddddkddb..
..bdddkddkdddb..
..bddddkkddddb..
..bddddkkddddb..
..bcccckkccccb..
..bddddkkddddb..
...bbbckkcbbb...
....bbbbbbbb....
................
................
""", legend(body, k=accent))
    return draw


def _delivery_icon(body: Ramp):
    def draw() -> Canvas:
        return art("""
................
..kkkkkkkkkkkk..
..kcccccccccck..
..kssssssssssk..
..kcddddddddck..
..kcdeeeeeedck..
..kcdeWWWWedck..
..kcdeWWWWedck..
..kcdeeeeeedck..
..kcddddddddck..
..kssssssssssk..
..kcccccccccck..
..kkkkkkkkkkkk..
................
................
................
""", legend(body, k=BLACK[1], s=REFLECT_SILVER[5], W=OFFWHITE[6]))
    return draw


def camper_pack() -> Canvas:
    return art("""
...rrrrrrrrrr...
..rqqrqqrqqrqr..
...rrrrrrrrrr...
..bccccccccccb..
..bcLddddddLcb..
..bcLddddddLcb..
..bcMddddddMcb..
..bcLccccccLcbE.
..bcddddddddcbEE
..bcdeeeeeedcbE.
..bcdeeeeeedcb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
""", legend(CAMPER_TAN, L=P.LEATHER[2], M=BRASS[5], r=KITSUNE_RED[3], q=OFFWHITE[5], E=ENAMEL_SKY[4]))


def pilgrim_pack() -> Canvas:
    return art("""
....pppppppp....
...pPPPPPPPPp...
..bcPPPPPPPPcb..
..bcddddddddcb..
..bcddppppddcb..
.kbcddPPPPddcbk.
.kbcddPPPPddcbk.
.kbcddppppddcbk.
.kbcddPPPPddcbk.
.kbcddddddddcbk.
..bcddddddddcb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
""", legend(PILGRIM_BLUE, p=PILGRIM_PLUM[2], P=PILGRIM_PLUM[4], k=BLACK[2]))


def raid_pack() -> Canvas:
    return art("""
...bccccccccb...
..bcddddddddcb..
..bccccccccccb..
.bbcddeeeeddcbb.
.bcddeeeeeeddcb.
.bcddccccccddcb.
.bcddddddddddcb.
.bcddccccccddcb.
.bcddeeeeeeddcb.
.bcddddddddddcb.
.bbccccccccccbb.
..bbbbbbbbbbbb..
...oooooooooo...
...oOOOOOOOOo...
................
................
""", legend(EMR, o=FORTRESS[1], O=FORTRESS[3]))


def face_cloth() -> Canvas:
    return _cloth_icon(KHAKI, None)


def face_cloth_skull() -> Canvas:
    return _cloth_icon(P.CHARCOAL, P.CALCITE)


def face_cloth_olive() -> Canvas:
    return _cloth_icon(P.OLIVE, None)


def face_cloth_camo() -> Canvas:
    return _cloth_icon(FORTRESS, P.OLIVE)


def _cloth_icon(cloth, bone) -> Canvas:
    rows = """
................
................
................
................
...bbbbbbbbbb...
..bccccccccccb..
..bcwcwcwcwccb..
..bcwwwwwwwwcb..
..bcwcwcwcwccb..
..bccwwwwwwccb..
...bccccccccb...
...bddddddddb...
....bbbbbbbb....
................
................
................
"""
    if bone is None:
        rows = rows.replace("w", "c")
    elif bone is P.OLIVE:
        return art(rows.replace("w", "g"), legend(cloth, g=P.OLIVE[4]))
    return art(rows, legend(cloth, w=(bone or cloth)[5] if bone else cloth[3]))


def balaclava() -> Canvas:
    return _balaclava_icon(P.CHARCOAL)


def balaclava_olive() -> Canvas:
    return _balaclava_icon(P.OLIVE)


def balaclava_snow() -> Canvas:
    return _balaclava_icon(OFFWHITE)


def balaclava_ghost() -> Canvas:
    return art("""
................
.....bbbbbb.....
....bccccccb....
...bccccccccb...
..bccbbbbbbccb..
..bcb......bcb..
..bcb..bb..bcb..
..bccwwbbwwccb..
..bcwwwwwwwwcb..
..bcwcwcwcwccb..
...bcwcwcwccb...
...bcwwwwwwcb...
....bccccccb....
....bddddddb....
.....bbbbbb.....
................
""", legend(BLACK, w=P.CALCITE[5]))


def balaclava_scav() -> Canvas:
    return art("""
................
.....bbbbbb.....
....bccccccb....
...bccccccccb...
..brrrrrrrrrrb..
..brbbrbbrbbrb..
..br..rbbr..rb..
..brrrrrrrrrrb..
..bddddddaaaddb.
..bcdddbbbdddcb.
...bccccccccb...
...baaaaaaaab...
....bdddddddb...
....bbbbbbbbb...
................
................
""", legend(P.ASH_WARM, r=RED[1], a=P.AMETHYST[1]))


def _balaclava_icon(hood: Ramp) -> Canvas:
    return art("""
................
.....bbbbbb.....
....bccccccb....
...bccccccccb...
..bccbbbbbbccb..
..bcb......bcb..
..bcb......bcb..
..bccbbbbbbccb..
..bcddddddddcb..
..bcddddddddcb..
...bccccccccb...
...bddddddddb...
....bccccccb....
....bddddddb....
.....bbbbbb.....
................
""", legend(hood))


def shemagh() -> Canvas:
    return _shemagh_icon(DESERT, P.CHARCOAL[2])


def shemagh_olive() -> Canvas:
    return _shemagh_icon(P.OLIVE, BLACK[1])


def _shemagh_icon(cloth: Ramp, check: Colour) -> Canvas:
    return art("""
................
................
...bbbbbbbbbb...
..bcxcxcxcxcxb..
..bxcxcxcxcxcb..
..bcxcddddcxcb..
...bcddddddcb...
....bcxcxcxb....
....bxddddxb....
.....bcxcxb.....
......bddb......
.......bb.......
................
................
................
................
""", legend(cloth, x=check))


def neoprene_mask() -> Canvas:
    return art("""
................
................
................
................
................
s..............s
.s...bbbbbb...s.
..sbbccccccbbs..
..bcddddddddcb..
..bcdcddddcdcb..
...bcddddddcb...
....bccccccb....
.....bbbbbb.....
................
................
................
""", legend(BLACK, s=P.CHARCOAL[3]))


def tactical_respirator() -> Canvas:
    return art("""
................
................
................
................
s..............s
.s..bbbbbbbb..s.
..sbccccccccbs..
..bcddkkkkddcb..
..bcdkllllkdcb..
..bcdkkkkkkdcb..
...bckllllkcb...
....bckkkkcb....
.....bbbbbb.....
................
................
................
""", legend(BLACK, s=P.CHARCOAL[2], k=P.IRON[2], l=P.IRON[4]))


def hockey_mask() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bcrccccccrcb..
..bcbbccccbbcb..
..bcb.bccb.bcb..
..bcbbccccbbcb..
..bccccccccccb..
..bccbccccbccb..
...bccbccbccb...
...bcrccccrcb...
....bccbbccb....
.....bbbbbb.....
................
................
................
""", legend(P.LINEN, r=RED[3]))


def hockey_mask_rust() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bciccccccicb..
..bcbbccccbbcb..
..bcb.bccb.bcb..
..bcbbccccbbcb..
..bccddddccccb..
..bccbccccbccb..
...bccbccbccb...
...bciccccicb...
....bccbbccb....
.....bbbbbb.....
................
................
................
""", legend(P.RUST, i=P.IRON[4]))


def gp5_gas_mask() -> Canvas:
    return _gp5_icon(P.LINEN)


def gp5_gas_mask_black() -> Canvas:
    return _gp5_icon(BLACK)


def _gp5_icon(rubber: Ramp) -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bccccccccccb..
..bclllccclllcb.
..bclmmccclmmcb.
..bclllccclllcb.
..bccccccccccb..
...bccciicccb...
....bciiiicb....
....bckkkkcb....
.....bkjjjkb....
.....bkjjjkb....
.....bkkkkkb....
......bbbbb.....
................
""", legend(rubber, l=P.IRON[4], m=ALTYN_GLASS[5], i=P.IRON[3], k=P.OLIVE[3], j=P.OLIVE[5]))


def m50_gas_mask() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bcllllllllcb..
..bclmmmmmmlcb..
..bcllllllllcb..
..bccccccccccb..
.kkbccciicccbkk.
kjjbcddddddcbjjk
kjjbcddddddcbjjk
.kkbccccccccbkk.
....bccccccb....
.....bbbbbb.....
................
................
................
""", legend(BLACK, l=P.IRON[2], m=ALTYN_GLASS[4], i=P.IRON[4], k=P.CHARCOAL[3], j=P.OLIVE[4]))


def half_respirator() -> Canvas:
    return art("""
................
................
................
................
s..............s
.s............s.
..sbbbbbbbbbbs..
.ffbccccccccbff.
fggbcddddddcbggf
fggbcdccccdcbggf
fggbcddddddcbggf
.ffbccccccccbff.
....bbbbbbbb....
................
................
................
""", legend(P.CHARCOAL, s=P.CHARCOAL[2], f=P.OLIVE[2], g=P.OLIVE[4]))


def gas_mask() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bccccccccccb..
..bclllccclllcb.
..bclmmccclmmcb.
..bclllccclllcb.
..bccccccccccb..
..bcccccccccccb.
...bcccbbbcccb..
....bcbkkkbcb...
.....bkjjjkb....
.....bkjjjkb....
.....bkkkkkb....
......bbbbb.....
................
""", legend(GAS, l=P.IRON[3], m=ALTYN_GLASS[5], k=P.OLIVE[3], j=P.OLIVE[5]))


def tactical_goggles() -> Canvas:
    return _goggles_icon(AMBER)


def tactical_goggles_smoke() -> Canvas:
    return _goggles_icon(ALTYN_GLASS)


def tactical_goggles_clear() -> Canvas:
    return _goggles_icon(REFLECT_SILVER)


def _goggles_icon(lens: Ramp) -> Canvas:
    return art("""
................
................
................
................
................
ssssssssssssssss
.bbbbbbbbbbbbbb.
.bllllllbllllllb
.blmmmllbllmmmlb
.bllllllbllllllb
.bbbbbbbbbbbbbb.
ssssssssssssssss
................
................
................
................
""", legend(P.CHARCOAL, s=P.CHARCOAL[2], l=lens[4], m=lens[6]))


def welding_goggles() -> Canvas:
    return art("""
................
................
................
................
ssssssssssssssss
.bbbbb....bbbbb.
.bqqqbbkkbbqqqb.
.bqllqbkkbqlqqb.
.bqmmqb..bqllqb.
.bqqqqb..bqqqqb.
.bbbbb....bbbbb.
ssssssssssssssss
................
................
................
................
""", legend(P.CHARCOAL, s=P.LEATHER[3], q=BRASS[4], k=BRASS[3], l=P.VERDIGRIS[3], m=P.VERDIGRIS[5]))


def shooting_glasses() -> Canvas:
    return art("""
................
................
................
................
................
................
b..............b
.bbbbbbbbbbbbbb.
.bllllb..bllllb.
.blmllb..bllmlb.
..bbbb....bbbb..
................
................
................
................
................
""", legend(P.CHARCOAL, l=AMBER[4], m=AMBER[6]))


def ballistic_sunglasses() -> Canvas:
    return _ballistic_glasses_icon(BLACK)


def ballistic_sunglasses_tan() -> Canvas:
    return _ballistic_glasses_icon(COYOTE)


def _ballistic_glasses_icon(frame: Ramp) -> Canvas:
    return art("""
................
................
................
................
................
.bbbbbbbbbbbbbb.
bccccccccccccccb
.bllllllbllllllb
.blmllllbllmmllb
..bbbb....bbbb..
................
................
................
................
................
................
""", legend(frame, l=ALTYN_GLASS[1], m=ALTYN_GLASS[3]))


def aviator_glasses() -> Canvas:
    return art("""
................
................
................
................
................
..bbbbbbbbbbbb..
.bqqqqqqqqqqqqb.
.brlllb..blllrb.
.brkglb..blkgrb.
..brrb....brrb..
...bb......bb...
................
................
................
................
................
""", legend(BRASS, q=BRASS[5], r=BRASS[2], l=GAS[1], k=BLACK[1], g=GAS[3]))


def round_glasses() -> Canvas:
    return art("""
................
................
................
................
................
...bbb....bbb...
..biiibbbbiiib..
.bikkkb..bkkkb..
.bikmkb..bkmmb..
..biiib..biiib..
...bbb....bbb...
................
................
................
................
................
""", legend(P.IRON, i=P.IRON[3], k=BLACK[0], m=P.IRON[4]))


def _filter() -> Canvas:
    """A screw-on filter canister: olive, two ribs round it, a threaded neck on top."""
    o, i = P.OLIVE, P.IRON
    return art("""
................
................
......hIIh......
......iIIi......
....bbbbbbbb....
...bLjjjjjJkb...
...bLjjjjjJkb...
...bkkkkkkkkb...
...bLjjjjjJkb...
...bLjjjjjJkb...
...bLjjjjjJkb...
...bkkkkkkkkb...
...bLjjjjjJkb...
....bbbbbbbb....
................
................
""", {'b': o[1], 'L': o[6], 'j': o[5], 'J': o[4], 'k': o[2], 'i': i[3], 'I': i[5], 'h': i[2]})


GAS = ramp('gas_rubber', '#1e2420', '#2a322c', '#37413a', '#46524a', '#57655c', '#6b7a70', '#839288')
AMBER = ramp('amber_lens', '#4a2a06', '#6e3f0a', '#94580f', '#b97416', '#d99424', '#f0b53e', '#fbd26a')

ICONS = (
    type56_rig, idea_rig, bank_robber_rig, high_vis_vest, scav_vest, lifchik_rig, police_rig,
    d3crm_rig, tarzan_rig, rrv_rig, _make_icon(_6sh117_rig, '6sh117_rig'), lbt1961_rig, smersh_rig, alpha_rig,
    daypack, hiking_pack,
    veshmeshok_pack, sling_pack, plush_bear_pack, mbss_pack,
    _make_icon(_ita_bag_icon(BLACK, OFFWHITE[6], KITSUNE_RED[4]), 'ita_bag'),
    _make_icon(_ita_bag_icon(SAKURA_PINK, OFFWHITE[6], SAKURA_PINK[5]), 'ita_bag_pink'),
    _make_icon(_randoseru_icon(RANDOSERU_RED), 'randoseru_pack'),
    _make_icon(_randoseru_icon(BLACK), 'randoseru_pack_black'),
    _make_icon(_randoseru_icon(SAKURA_PINK), 'randoseru_pack_pink'),
    _make_icon(_randoseru_icon(SKY_RANDOSERU), 'randoseru_pack_sky'),
    _make_icon(_randoseru_icon(RANDOSERU_RED, cover=SAFETY_YELLOW), 'randoseru_pack_yellow_cover'),
    med_assault_pack,
    _make_icon(_trizip_icon(COYOTE, BLACK[1]), 'trizip_pack'),
    _make_icon(_trizip_icon(BLACK, P.IRON[3]), 'trizip_pack_black'),
    _make_icon(_trizip_icon(FORTRESS, BLACK[1]), 'trizip_pack_camo'),
    _make_icon(_delivery_icon(SAFETY_YELLOW), 'delivery_pack'),
    _make_icon(_delivery_icon(IDEA_BLUE), 'delivery_pack_blue'),
    camper_pack, pilgrim_pack, raid_pack,
    face_cloth, face_cloth_skull, face_cloth_olive, face_cloth_camo,
    balaclava, balaclava_olive, balaclava_snow, balaclava_ghost, balaclava_scav,
    shemagh, shemagh_olive, neoprene_mask,
    half_respirator, tactical_respirator,
    hockey_mask, hockey_mask_rust,
    gas_mask, gp5_gas_mask, gp5_gas_mask_black, m50_gas_mask,
    tactical_goggles, tactical_goggles_smoke, tactical_goggles_clear,
    welding_goggles, shooting_glasses,
    ballistic_sunglasses, ballistic_sunglasses_tan,
    aviator_glasses, round_glasses,
    _make_icon(_filter, 'filter'),
)
"""Every icon, by item name; an icon named ``<item>_<pattern>`` is that pattern's."""


def _slot(rows: str) -> Canvas:
    """An empty slot's ghost: grey, half seen, as vanilla's are."""
    ghost: Colour = (139, 139, 139, 150)
    return art(rows, {'#': ghost}, outlined=False)


SLOT_ICONS = {
    'eyes': _slot("""
................
................
................
................
................
.##############.
.#####....#####.
###..##..##..###
###..######..###
.#####....#####.
.###........###.
................
................
................
................
................
"""),
    'face': _slot("""
................
................
................
................
................
#..............#
.##..........##.
...##########...
..############..
..####....####..
..############..
...##########...
....###..###....
.....######.....
................
................
"""),
    'rig': _slot("""
................
...##......##...
...##......##...
...##......##...
..############..
..#.##.##.##.#..
..############..
..############..
..############..
..############..
################
................
................
................
................
................
"""),
    'backpack': _slot("""
................
.....######.....
....##....##....
...##########...
...##########...
..############..
..##.######.##..
..##.#....#.##..
..##.######.##..
..############..
..############..
..############..
...##########...
................
................
................
"""),
}


# --- 3D models --------------------------------------------------------------------------------------------------------

def _fit_dims(fit: dict) -> tuple[float, float, float, float, float, int, float]:
    zf, zf_out = fit['zf'], fit['zf'] + fit['df']
    zb, zb_out = fit['zb'], fit['zb'] + fit['db']
    sx, sw = fit['side_x'], fit['side_w']
    return zf, zf_out, zb, zb_out, sx, sw, sx + sw


def _harness(m: Model, body: Part, fit: dict, strap, *, strap_x: tuple[float, float], panel_top: float,
             belt: tuple[float, float] | None, back_bottom: float, front_panel_x: float = 0.0) -> None:
    """Shoulder straps up the chest, across the full z depth over shoulders, down the back, and 4-wall hollow belt."""
    _, zf_out, zb, zb_out, sx, sw, _ = _fit_dims(fit)
    bx, (sz_f, sz_b) = fit['bx'], fit['sz']
    top_lo, top_hi = fit['top_lo'], fit['top_hi']
    x0, x1 = strap_x
    # Front and back vertical straps end cleanly between panel_top/back_lo (UP) and top_lo shoulder bridge (DOWN)
    m.box(body, (x0, x1), (panel_top, top_lo), (-zf_out, -zf_out + 1), strap, faces=NO_CAPS, both=True)
    m.box(body, (x0, x1), (top_lo, top_hi), (-zf_out, zb_out), strap, both=True)
    back_lo = max(back_bottom, belt[1]) if belt is not None and back_bottom <= belt[1] else back_bottom
    m.box(body, (x0, x1), (back_lo, top_lo), (zb, zb_out), strap,
          faces=NO_CAPS if belt is not None and back_lo == belt[1] else NO_DOWN, both=True)
    if belt is not None:
        m.box(body, (-bx, bx), belt, (zb, zb_out), strap)
        if front_panel_x > 0.0:
            m.box(body, (-bx, -front_panel_x), belt, (-zf_out, -zf_out + 1), strap, faces=NO_EAST, both=True)
        else:
            m.box(body, (-bx, bx), belt, (-zf_out, -zf_out + 1), strap)
        m.box(body, (sx, sx + sw), (belt[0] + 0.04, belt[1] - 0.04), (sz_f, sz_b), strap, both=True)


def _vest_body(m: Model, body: Part, fit: dict, shell_p, strap_p, *,
               x_in: float = 3.5, x_out: float = 8.5, vneck_up: float = -4.5, bot_up: float = -19.5,
               back_flank: bool = True) -> None:
    """Open-chest or V-neck tactical vest shell with split front panels, shoulder straps, full back, and side flanks."""
    zf, zf_out, zb, zb_out, sx, sw, _ = _fit_dims(fit)
    x_w = x_out + fit['vest_widen']
    sz_f, sz_b = fit['sz']
    top_lo, top_hi = fit['top_lo'], fit['top_hi']
    m.box(body, (x_in, x_w), (bot_up, vneck_up), (-zf_out, -zf), shell_p, both=True)
    m.box(body, (x_in + 0.5, x_out - 0.5), (vneck_up, top_lo), (-zf_out, -zf_out + 1), strap_p, faces=NO_CAPS, both=True)
    m.box(body, (x_in + 0.5, x_out - 0.5), (top_lo, top_hi), (-zf_out, zb_out), strap_p, both=True)
    m.box(body, (-x_w, x_w), (bot_up, -2.0), (zb, zb_out), shell_p)
    m.box(body, (x_in + 0.5, x_out - 0.5), (-2.0, top_lo), (zb, zb_out), strap_p, faces=NO_CAPS, both=True)
    if back_flank:
        flank_top = min(vneck_up, -5.0) - 0.5
        m.box(body, (sx, sx + sw), (bot_up + 0.5, flank_top), (sz_f, sz_b), shell_p, both=True)


# --- The 14 Chest Rigs ------------------------------------------------------------------------------------------------

def _type56(fit: dict) -> Model:
    """Classic khaki canvas Type 56 rig: 3 tall buttoned AK pouches, 2 small side pockets, cotton harness & waist tie."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)
    canvas = fabric(KHAKI, 't56', 3)

    def pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j < 2:
            return KHAKI[2]
        if tx.face == 'NORTH' and tx.j == 2:
            return KHAKI[1]
        return fabric(KHAKI, 't56_p', 4)(tx)

    m.box(body, (-7, 7), (-15.0, -5.0), (-zf_out, -zf), canvas)
    for x0 in (-4.75, -1.5, 1.75):
        m.box(body, (x0, x0 + 3), (-14.5, -6.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
    m.box(body, (5, 7), (-13.5, -8.5), (-zf_out - 2, -zf_out), pouch, faces=NO_SOUTH, both=True)
    _harness(m, body, fit, fabric(KHAKI, 't56_s', 2), strap_x=(4, 6), panel_top=-5.0, belt=(-17.5, -15.5), back_bottom=-15.5)
    return m


def _idea_rig(fit: dict) -> Model:
    """Meme DIY blue woven shopping-bag chest rig held together with bright yellow handle straps."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)

    def blue_bag(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j < 2:
            return IDEA_YELLOW[4]
        return fabric(IDEA_BLUE, 'idea_bg', 3)(tx)

    def yellow_strap(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH') and tx.i in (0, tx.w - 1) and tx.w >= 2:
            return IDEA_BLUE[2]
        return fabric(IDEA_YELLOW, 'idea_ys', 4)(tx)

    def cell(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == tx.h // 2:
            return IDEA_YELLOW[4]
        return fabric(IDEA_BLUE, 'idea_pc', 4)(tx)

    m.box(body, (-7.5, 7.5), (-14.5, -4.5), (-zf_out, -zf), blue_bag)
    for i in range(4):
        x0 = -6.75 + i * 3.5
        m.box(body, (x0, x0 + 3), (-13.5, -6.5), (-zf_out - 3, -zf_out), cell, faces=NO_SOUTH)
    _harness(m, body, fit, yellow_strap, strap_x=(4, 6), panel_top=-4.5, belt=(-17.0, -15.0), back_bottom=-15.0)
    return m


def _bank_robber(fit: dict) -> Model:
    """Low-profile matte-black 4-cell elastic chest rig with metal rifle mags poking out above."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, zb, zb_out, _, _, _ = _fit_dims(fit)
    band = fabric(BLACK, 'br_bd', 3)
    cell_p = fabric(BLACK, 'br_cl', 2)
    m.box(body, (-7.5, 7.5), (-13.5, -6.0), (-zf_out, -zf), band)
    for i in range(4):
        x0 = -6.75 + i * 3.5
        m.box(body, (x0, x0 + 3), (-13.0, -7.0), (-zf_out - 2, -zf_out), cell_p, faces=NO_SOUTH)
        m.box(body, (x0 + 0.5, x0 + 2.5), (-7.0, -5.0), (-zf_out - 1.5, -zf_out - 0.5),
              metal_trim(P.IRON, 3), faces=NO_UP)
    _harness(m, body, fit, fabric(BLACK, 'br_st', 2), strap_x=(4, 6), panel_top=-6.0,
             belt=(-13.2, -12.0), back_bottom=-12.0, front_panel_x=7.5)
    m.box(body, (-4, 4), (-7.0, -5.0), (zb, zb_out), band, faces=NO_SIDES)
    return m


def _high_vis_vest(fit: dict) -> Model:
    """Fluorescent yellow-green safety vest with dual emissive silver retro-reflective stripes (glows in the dark)."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)

    def lime_body(tx: Texel):
        # Black zipper edge down inner seam & dark lower hem trim stay unlit; neon mesh & silver stripes glow via Lit
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and (tx.j == 0 or tx.j == tx.h - 1):
            return BLACK[2]
        if tx.face == 'NORTH' and (abs(tx.x) < 2.2) and -16.0 <= tx.up <= -4.5:
            return BLACK[1]
        is_stripe = tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and (
            (-11.2 <= tx.up <= -9.0) or (-16.2 <= tx.up <= -14.0)
        )
        if is_stripe:
            n = h01('refl', tx.face, tx.i, tx.j)
            base_c = REFLECT_SILVER[5 if n < 0.7 else 6]
            glow_c = REFLECT_SILVER[3 if n < 0.7 else 4]
            return Lit(base_c, glow_c)
        c = fabric(HIVIS_LIME, 'hv_f', 4)(tx)
        glow_lime = (max(0, c[0] // 3), max(0, c[1] // 3), max(0, c[2] // 4), 255)
        return Lit(c, glow_lime)

    def lime_strap(tx: Texel):
        if tx.face in ('NORTH', 'SOUTH', 'DOWN') and (4.2 <= abs(tx.x) <= 6.2):
            return Lit(REFLECT_SILVER[5], REFLECT_SILVER[3])
        c = fabric(HIVIS_LIME, 'hv_s', 4)(tx)
        glow_lime = (max(0, c[0] // 3), max(0, c[1] // 3), max(0, c[2] // 4), 255)
        return Lit(c, glow_lime)

    _vest_body(m, body, fit, lime_body, lime_strap, x_in=1.5, x_out=8.5, vneck_up=-4.5, bot_up=-20.0)
    m.box(body, (-1.5, 1.5), (-20.0, -10.5), (-zf_out, -zf), lime_body, faces=NO_SIDES)
    pocket_p = fabric(BLACK, 'hv_pk', 2)
    m.box(body, (2.2, 7.2), (-18.8, -14.8), (-zf_out - 2, -zf_out), pocket_p, faces=NO_SOUTH, both=True)
    return m


def _scav_vest(fit: dict) -> Model:
    """Tarkov iconic open-front moss fishing vest: weathered slate-grey leather shoulder yokes, buckle & flashlight."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)
    moss = fabric(SCAV_MOSS, 'scav', 3, camo=KHAKI)
    yoke = fabric(P.DENIM, 'scav_y', 4)

    def zip_pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == 1:
            return BLACK[2]
        return fabric(SCAV_MOSS, 'scav_p', 4, camo=KHAKI)(tx)

    _vest_body(m, body, fit, moss, yoke, x_in=1.5, x_out=8.5, vneck_up=-5.2, bot_up=-20.5)
    m.box(body, (-1.5, 1.5), (-14.8, -12.8), (-zf_out, -zf), fabric(BLACK, 'scav_bk', 2), faces=NO_SIDES)
    m.box(body, (-1.0, 1.0), (-14.8, -12.8), (-zf_out - 1, -zf_out), metal_trim(P.IRON, 2), faces=NO_SOUTH)
    m.box(body, (2.4, 6.4), (-11.0, -6.2), (-zf_out - 2, -zf_out), zip_pouch, faces=NO_SOUTH, both=True)
    m.box(body, (2.0, 8.0), (-19.5, -14.2), (-zf_out - 3, -zf_out), zip_pouch, faces=NO_SOUTH, both=True)
    m.box(body, (4.8, 5.8), (-6.2, -3.6), (-zf_out - 1.5, -zf_out - 0.5), metal_trim(BLACK, 2), faces=NO_UP)
    return m


def _lifchik_rig(fit: dict) -> Model:
    """Soviet faded-canvas Lifchik: 3 upper rifle pouches, 3 lower grenade pouches, and twin side flare tubes."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)
    canvas = fabric(FADED_CANVAS, 'lif', 3)
    pouch_p = fabric(FADED_CANVAS, 'lif_p', 4)
    m.box(body, (-7.5, 7.5), (-17.5, -5.0), (-zf_out, -zf), canvas)
    for i, x0 in enumerate((-5.25, -1.75, 1.75)):
        m.box(body, (x0, x0 + 3), (-11.5, -5.5), (-zf_out - 3, -zf_out), pouch_p, faces=NO_SOUTH)
        m.box(body, (x0 + 0.5, x0 + 2.5), (-16.8, -12.8), (-zf_out - 2, -zf_out), pouch_p, faces=NO_SOUTH)
    m.box(body, (5.5, 7.5), (-15.5, -7.0), (-zf_out - 2, -zf_out), fabric(P.LEATHER, 'lif_t', 3),
          faces=NO_SOUTH, both=True)
    _harness(m, body, fit, fabric(FADED_CANVAS, 'lif_s', 2), strap_x=(4, 6), panel_top=-5.0,
             belt=(-19.5, -17.8), back_bottom=-17.8)
    return m


def _police_rig(fit: dict) -> Model:
    """Dark navy law-enforcement duty vest with shoulder walkie-talkie, chest Velcro patch, and mag/cuff pouches."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)
    navy = fabric(P.NAVY, 'polr', 3, molle=True)
    pouch = fabric(P.NAVY, 'polr_p', 4)

    def center_zip(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and abs(tx.x) < 0.7:
            return BLACK[1]
        return navy(tx)

    _vest_body(m, body, fit, navy, fabric(BLACK, 'polr_s', 2), x_in=1.5, x_out=8.5, vneck_up=-4.5, bot_up=-20.0)
    m.box(body, (-1.5, 1.5), (-19.5, -7.5), (-zf_out, -zf), center_zip, faces=NO_SIDES)
    m.box(body, (-6.5, -2.5), (-10.0, -7.8), (-zf_out - 1, -zf_out), fabric(OFFWHITE, 'polr_tag', 4), faces=NO_SOUTH)
    m.box(body, (3.2, 5.2), (-9.2, -5.2), (-zf_out - 2, -zf_out), fabric(BLACK, 'polr_rad', 2), faces=NO_SOUTH)
    m.box(body, (4.2, 5.2), (-5.2, -1.8), (-zf_out - 1.5, -zf_out - 0.5), metal_trim(BLACK, 1), faces=NO_UP)
    for x0 in (-7.25, -3.75, 0.75, 4.25):
        m.box(body, (x0, x0 + 3), (-19.0, -12.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
    return m


def _d3crm(fit: dict) -> Model:
    """Modern modular Coyote MOLLE micro rig: 4 open-top rifle magazines, padded H-harness & side pistol mag pouches."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, zb, zb_out, _, _, side_out = _fit_dims(fit)
    panel = fabric(COYOTE, 'd3', 3, molle=True)

    def pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == 0:
            return COYOTE[1]
        return fabric(COYOTE, 'd3_p', 4)(tx)

    m.box(body, (-7.5, 7.5), (-14.0, -4.5), (-zf_out, -zf), panel)
    width, gap = 3, 0.5
    left = -(4 * width + 3 * gap) / 2
    for i in range(4):
        x0 = left + i * (width + gap)
        m.box(body, (x0, x0 + width), (-13.5, -7.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
        m.box(body, (x0 + 0.5, x0 + width - 0.5), (-7.0, -5.5), (-zf_out - 2.5, -zf_out - 0.5),
              metal_trim(P.IRON, 2), faces=NO_UP)
    _harness(m, body, fit, fabric(STRAP, 'd3_s', 3), strap_x=(3.5, 6.5), panel_top=-4.5,
             belt=(-13.0, -11.5), back_bottom=-11.5, front_panel_x=7.5)
    m.box(body, (-3.5, 3.5), (-6.0, -4.5), (zb, zb_out), fabric(STRAP, 'd3_x', 3), faces=NO_SIDES)
    m.box(body, (-side_out - 1.0, -side_out), (-15.5, -11.5), (-2.0, 1.0), fabric(COYOTE, 'd3_pm', 4),
          faces=NO_EAST, both=True)
    return m


def _tarzan(fit: dict) -> Model:
    """Russian M22 Tarzan split-front woodland tactical vest: front buckles, 4 vertical AK cells & shooting pad."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, _, _, _, _ = _fit_dims(fit)
    fg = fabric(FORTRESS, 'tarz', 3, camo=P.OLIVE)
    pouch = fabric(FORTRESS, 'tarz_p', 4, camo=P.OLIVE)
    _vest_body(m, body, fit, fg, fg, x_in=1.5, x_out=8.5, vneck_up=-4.0, bot_up=-20.5)
    m.box(body, (-7.5, -4.5), (-4.0, fit['top_lo']), (-zf_out - 1, -zf_out), fabric(BLACK, 'tarz_pad', 2),
          faces=('DOWN', 'WEST', 'NORTH', 'EAST'))
    for y0 in (-10.0, -17.0):
        m.box(body, (-1.5, 1.5), (y0, y0 + 2.0), (-zf_out, -zf), fabric(BLACK, 'tarz_bk', 2), faces=NO_SIDES)
    for x0 in (-8.0, -4.75, 1.75, 5.0):
        m.box(body, (x0, x0 + 3), (-19.5, -11.5), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
        m.box(body, (x0, x0 + 3), (-10.5, -5.5), (-zf_out - 2, -zf_out), pouch, faces=NO_SOUTH)
    return m


def _rrv(fit: dict) -> Model:
    """Rhodesian Recon Vest (RRV): multi-terrain tan chest bib + admin pouch, wide MOLLE base, triple mags & IFAK."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, zb, zb_out, _, _, _ = _fit_dims(fit)
    tan = fabric(DESERT, 'rrv', 3, molle=True, camo=MC_TAN)
    pouch = fabric(MC_TAN, 'rrv_p', 4)

    def ifak_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and (tx.i in (3, 4) and 3 <= tx.j <= 6 or tx.j in (4, 5) and 2 <= tx.i <= 5):
            return RED[3]
        return pouch(tx)

    m.box(body, (-8.0, 8.0), (-16.5, -8.0), (-zf_out, -zf), tan)
    m.box(body, (-6.5, 6.5), (-8.0, -3.5), (-zf_out, -zf), tan, faces=NO_UP)
    m.box(body, (-3.5, 3.5), (-7.2, -3.8), (-zf_out - 2, -zf_out), pouch, faces=NO_SOUTH)
    for x0 in (-4.75, -1.5, 1.75):
        m.box(body, (x0, x0 + 3), (-15.5, -8.5), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
    m.box(body, (5.2, 8.2), (-15.5, -9.0), (-zf_out - 3, -zf_out), ifak_p, faces=NO_SOUTH)
    m.box(body, (-8.2, -5.2), (-15.0, -9.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
    _harness(m, body, fit, fabric(COYOTE, 'rrv_s', 3), strap_x=(3.5, 6.5), panel_top=-3.5,
             belt=(-18.2, -16.8), back_bottom=-16.8)
    m.box(body, (-3.5, 3.5), (-5.5, -3.5), (zb, zb_out), tan, faces=NO_SIDES)
    return m


def _6sh117(fit: dict) -> Model:
    """Russian Ratnik 6Sh117 EMR digital camo LBV: double AK cells, grenade pouches, side pouch & rear buttpack."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, _, zb_out, _, _, side_out = _fit_dims(fit)
    emr = fabric(EMR, '6sh', 3, molle=True, camo=P.OLIVE)
    pouch = fabric(EMR, '6sh_p', 4, camo=P.OLIVE)
    _vest_body(m, body, fit, emr, emr, x_in=1.5, x_out=8.5, vneck_up=-4.5, bot_up=-21.0)
    m.box(body, (-1.5, 1.5), (-13.5, -11.5), (-zf_out, -zf), fabric(BLACK, '6sh_bk', 2), faces=NO_SIDES)
    for x0 in (-8.25, -4.75, 1.75, 5.25):
        m.box(body, (x0, x0 + 3), (-20.0, -12.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
        m.box(body, (x0, x0 + 3), (-11.0, -6.5), (-zf_out - 2, -zf_out), pouch, faces=NO_SOUTH)
    m.box(body, (-side_out - 2, -side_out), (-18.5, -11.0), (-2.0, 2.0), pouch, faces=NO_EAST)
    m.box(body, (-6.5, 6.5), (-21.0, -13.0), (zb_out, zb_out + 3), pouch, faces=NO_NORTH)
    return m


def _lbt1961(fit: dict) -> Model:
    """SEAL Team LBT-1961A split-front rig: double-stacked chest cells & huge twin side radio/NVG pouches."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, zb, zb_out, sx, _, _ = _fit_dims(fit)
    coy = fabric(COYOTE, 'lbt', 3, molle=True)
    pouch = fabric(COYOTE, 'lbt_p', 4)

    def tall_radio(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == 1:
            return BLACK[2]
        return pouch(tx)

    m.box(body, (-8.5, 8.5), (-17.5, -5.0), (-zf_out, -zf), coy)
    for x0 in (-7.25, -3.75, 0.75, 4.25):
        m.box(body, (x0, x0 + 3), (-16.5, -7.0), (-zf_out - 3, -zf_out), pouch, faces=NO_SOUTH)
        m.box(body, (x0, x0 + 3), (-16.0, -10.5), (-zf_out - 4, -zf_out - 3), fabric(COYOTE, 'lbt_t', 5), faces=NO_SOUTH)
    m.box(body, (sx, sx + 2.0), (-16.5, -6.5), (-2.5, 2.5), tall_radio, both=True)
    m.box(body, (sx + 1.0, sx + 2.0), (-6.5, -0.5), (-1.5, -0.5), metal_trim(BLACK, 1), faces=NO_UP)
    _harness(m, body, fit, fabric(COYOTE, 'lbt_s', 2), strap_x=(4, 7), panel_top=-5.0,
             belt=(-19.2, -17.8), back_bottom=-17.8)
    m.box(body, (-4.0, 4.0), (-6.8, -5.0), (zb, zb_out), coy, faces=NO_SIDES)
    return m


def _smersh(fit: dict) -> Model:
    """Iconic SSO Smersh heavy LBE: open upper chest + wide padded H-harness, massive quad hip ammo packs & huge buttpack."""
    m = Model()
    body = m.group('body_shell')
    _, zf_out, zb, zb_out, _, _, side_out = _fit_dims(fit)
    ol = fabric(P.OLIVE, 'sm', 3, molle=True)
    pouch = fabric(P.OLIVE, 'sm_p', 4)
    trim = fabric(FADED_CANVAS, 'sm_st', 4)
    _harness(m, body, fit, ol, strap_x=(4, 7), panel_top=-14.5, belt=(-21.5, -14.5), back_bottom=-14.5)
    m.box(body, (-4.0, 4.0), (-9.0, -7.2), (-zf_out, -zf_out + 1), trim, faces=NO_SIDES)
    m.box(body, (-4.0, 4.0), (-6.5, -4.5), (zb, zb_out), ol, faces=NO_SIDES)
    m.box(body, (-7.5, -4.5), (-12.5, -7.5), (-zf_out - 2, -zf_out), fabric(FORTRESS, 'sm_rad', 3), faces=NO_SOUTH)
    m.box(body, (-side_out - 2.0, -side_out), (-21.8, -13.5), (-6.0, 3.0), pouch, faces=NO_EAST, both=True)
    def buttpack(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'DOWN', 'UP') and tx.i in (3, 4, tx.w - 5, tx.w - 4):
            return trim(tx)
        return pouch(tx)
    m.box(body, (-7.5, 7.5), (-22.0, -13.0), (zb_out, zb_out + 4.0), buttpack, faces=NO_NORTH)
    return m


def _alpha_rig(fit: dict) -> Model:
    """ANA Alpha full-capacity heavy assault chest rig: 4 extra-tall double-stack pouches & oversized side GP pods."""
    m = Model()
    body = m.group('body_shell')
    zf, zf_out, zb, zb_out, _, _, side_out = _fit_dims(fit)
    ol = fabric(P.OLIVE, 'alp', 3, molle=True)
    pouch = fabric(FORTRESS, 'alp_p', 4)

    def hood_pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.i == 1:
            return BLACK[2]
        return pouch(tx)

    m.box(body, (-8.5, 8.5), (-18.0, -4.5), (-zf_out, -zf), ol)
    for x0 in (-7.25, -3.75, 0.75, 4.25):
        m.box(body, (x0, x0 + 3), (-17.5, -5.5), (-zf_out - 4, -zf_out), hood_pouch, faces=NO_SOUTH)
    m.box(body, (-side_out - 2.0, -side_out), (-18.5, -9.0), (-3.0, 3.0), pouch, faces=NO_EAST, both=True)
    _harness(m, body, fit, fabric(P.OLIVE, 'alp_s', 2), strap_x=(4, 7), panel_top=-4.5,
             belt=(-19.5, -18.2), back_bottom=-18.2)
    m.box(body, (-4.0, 4.0), (-6.5, -4.5), (zb, zb_out), ol, faces=NO_SIDES)
    return m


RIGS = {
    'type56_rig': _type56,
    'idea_rig': _idea_rig,
    'bank_robber_rig': _bank_robber,
    'high_vis_vest': _high_vis_vest,
    'scav_vest': _scav_vest,
    'lifchik_rig': _lifchik_rig,
    'police_rig': _police_rig,
    'd3crm_rig': _d3crm,
    'tarzan_rig': _tarzan,
    'rrv_rig': _rrv,
    '6sh117_rig': _6sh117,
    'lbt1961_rig': _lbt1961,
    'smersh_rig': _smersh,
    'alpha_rig': _alpha_rig,
}


# --- Backpacks: on the back, past the rig's back straps and belt -------------------------------------------------------

PACK_FITS = {
    '': {'z': 6.08, 'front': 5.92, 'top': 0.72},
    '_over': {'z': 7.20, 'front': 6.80, 'top': 1.62},
    '_heavy': {'z': 7.90, 'front': 9.10, 'top': 1.84},
    '_bulky': {'z': 9.80, 'front': 9.20, 'top': 2.56},
}


def _pack_straps(m: Model, body: Part, fit: dict, strap, *, strap_x: tuple[float, float] = (1.2, 3.2)) -> None:
    """Straps over the shoulders, clearing every rig strap and chest armour layer across all four fits.

    Sliced into unit shared segments so every fit uses identical UV coordinates for both the backpack body and straps
    (ensuring companion ArmourFits renders patterned packs over any chest armour without UV drift).
    """
    z, f, top = fit['z'], fit['front'], fit['top']
    v_total = top + 3.2
    v_slices = math.ceil(v_total)
    v_step = v_total / v_slices
    for k in range(v_slices):
        h0 = -3.2 + k * v_step
        h1 = top if k == v_slices - 1 else -3.2 + (k + 1) * v_step
        if v_slices == 1:
            faces = FACES
        elif k == 0:
            faces = NO_DOWN
        elif k == v_slices - 1:
            faces = NO_UP
        else:
            faces = ('WEST', 'NORTH', 'EAST', 'SOUTH')
        m.box(body, strap_x, (h0, h1), (-f - 1, -f), strap, faces=faces, share='pack_strap_front', both=True)
    h_slices = int(round(z + f))
    for k in range(h_slices):
        z0 = -f + k
        z1 = z if k == h_slices - 1 else -f + k + 1
        if h_slices == 1:
            faces = FACES
        elif k == 0:
            faces = NO_SOUTH
        elif k == h_slices - 1:
            faces = NO_NORTH
        else:
            faces = ('DOWN', 'UP', 'WEST', 'EAST')
        m.box(body, strap_x, (top, top + 1), (z0, z1), strap, faces=faces, share='pack_strap_top', both=True)


def _daypack(fit: dict, pattern: str = '') -> Model:
    """A small coyote daypack: one compartment, a lid, a pocket outside."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    pack = fabric(COYOTE, 'day', 3, molle=True)
    m.box(body, (-6, 6), (-17, -3), (z, z + 5), pack, faces=NO_DOWN)
    m.box(body, (-6, 6), (-3, -2), (z, z + 5), fabric(COYOTE, 'day_lid', 2), faces=NO_UP)
    m.box(body, (-4, 4), (-14, -7), (z + 5, z + 6), fabric(COYOTE, 'day_pk', 4), faces=NO_NORTH)
    _pack_straps(m, body, fit, fabric(STRAP, 'day_s', 3))
    return m


def _hiking_pack(fit: dict, pattern: str = '') -> Model:
    """A big green hiking pack: tall body, a lid, a bedroll on top, bottle pockets either side."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    m.box(body, (-7, 7), (-22.4, -2), (z, z + 7), fabric(EMR, 'hike', 3), faces=NO_DOWN)
    m.box(body, (-7, 7), (-2, 0), (z, z + 7), fabric(EMR, 'hike_lid', 2), faces=NO_UP)
    _box(m, body, (-8, 8), (0.06, 3.0), (z + 1.5, z + 5.5), fabric(BRASS, 'hike_roll', 3), grow=0.04)
    m.box(body, (7, 8), (-20, -14), (z + 2, z + 5), fabric(KHAKI, 'hike_bt', 3), faces=NO_WEST, both=True)
    _pack_straps(m, body, fit, fabric(STRAP, 'hike_s', 3))
    return m


def _veshmeshok_pack(fit: dict, pattern: str = '') -> Model:
    """Cheap Soviet drawstring canvas haversack: bulging lower sack, gathered throat, tied top knot & pocket."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    canvas = fabric(FADED_CANVAS, 'vsh', 3)
    cord = fabric(STRAP, 'vsh_c', 3)
    m.box(body, (-6, 6), (-18.5, -8.5), (z, z + 5), canvas)
    m.box(body, (-4, 4), (-8.5, -4.5), (z + 0.5, z + 4.5), fabric(FADED_CANVAS, 'vsh_t', 2), faces=NO_UP)
    m.box(body, (-3, 3), (-4.5, -2.5), (z + 1.0, z + 4.0), canvas, faces=NO_UP)
    m.box(body, (-4, 4), (-16.5, -11.5), (z + 5, z + 6), fabric(FADED_CANVAS, 'vsh_p', 4), faces=NO_NORTH)
    _pack_straps(m, body, fit, cord, strap_x=(1.6, 2.6))
    return m


def _sling_pack(fit: dict, pattern: str = '') -> Model:
    """Compact tactical single-strap crossbody sling bag with angled MOLLE pouches and quick-release buckle."""
    m = Model()
    body = m.group('body_shell')
    z, f, top = fit['z'], fit['front'], fit['top']
    shell = fabric(BLACK, 'slg', 3, molle=True)
    coy = fabric(COYOTE, 'slg_c', 3)

    def strap_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and abs(tx.j - tx.h // 2) <= 1:
            return P.IRON[4] if tx.j == tx.h // 2 else BLACK[1]
        return coy(tx)

    m.box(body, (-5, 6), (-17.5, -4.5), (z, z + 4), shell)
    m.box(body, (-4, 5), (-16.8, -9.5), (z + 4, z + 5), fabric(BLACK, 'slg_p1', 4, molle=True), faces=NO_NORTH)
    m.box(body, (-3, 4), (-8.8, -5.2), (z + 4, z + 5), coy, faces=NO_NORTH)
    # Single diagonal crossbody strap from left shoulder to right hip
    m.box(body, (1.2, 3.2), (top, top + 1), (-f, z), coy)
    m.beam(body, (2.2, top + 0.2, -f - 0.5), (-6.8, -15.8, -f - 0.5), 2, 1, strap_p, ends=True)
    m.box(body, (-7.8, -5.8), (-16.8, -14.8), (-f, z), coy)
    return m


def _plush_bear_pack(fit: dict, pattern: str = '') -> Model:
    """Adorable 3D stuffed teddy-bear backpack with cream belly patch, red bow-tie, button eyes & paws."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    bear = fur_paint(PLUSH_BEAR, 'pb_fur', 4)
    cream = fur_paint(SHEARLING, 'pb_cr', 5)

    def torso_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            # Cute red ribbon bow-tie under the chin
            if -7.7 <= tx.up <= -6.6 and abs(tx.x) <= 2.4:
                return RED[2] if abs(tx.x) <= 0.6 else RED[4]
            # Soft rounded cream tummy patch
            if -15.6 <= tx.up <= -8.8 and abs(tx.x) <= 2.6:
                if not ((tx.up > -9.6 or tx.up < -14.8) and abs(tx.x) > 1.8):
                    return cream(tx)
        return bear(tx)

    def head_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            if 1.3 <= abs(tx.x) <= 2.3 and -2.4 <= tx.up <= -1.2:
                return BLACK[0]
            if 2.4 <= abs(tx.x) <= 3.3 and -4.2 <= tx.up <= -3.2:
                return SAKURA_PINK[4]
        return bear(tx)

    def ear_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and 0.5 <= tx.i <= tx.w - 1.5 and 0.5 <= tx.j <= tx.h - 1.5:
            return SAKURA_PINK[3]
        return bear(tx)

    def muzzle_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and abs(tx.x) <= 0.9 and -3.6 <= tx.up <= -2.7:
            return BLACK[0]
        return cream(tx)

    def paw_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and 0.4 <= tx.i <= tx.w - 1.4 and 0.4 <= tx.j <= tx.h - 1.4:
            return cream(tx)
        return bear(tx)

    m.box(body, (-5, 5), (-17.5, -6.5), (z, z + 5), torso_p)
    m.box(body, (-4, 4), (-6.3, 0.5), (z + 0.5, z + 5.5), head_p)
    m.box(body, (-2, 2), (-5.0, -2.6), (z + 5.5, z + 6.5), muzzle_p, faces=NO_NORTH)
    m.box(body, (2.2, 4.2), (0.5, 2.5), (z + 2.0, z + 4.0), ear_p, faces=NO_UP, both=True)
    m.box(body, (4.6, 6.6), (-11.0, -8.0), (z + 0.8, z + 3.8), paw_p, both=True)
    m.box(body, (2.0, 4.0), (-19.8, -17.5), (z + 1.5, z + 4.5), paw_p, faces=NO_DOWN, both=True)
    _pack_straps(m, body, fit, fabric(PLUSH_BEAR, 'pb_st', 3))
    return m


def _mbss_pack(fit: dict, pattern: str = '') -> Model:
    """Flat MBSS plate-carrier hydration assault pack with MOLLE webbing & shoulder drinking hose."""
    m = Model()
    body = m.group('body_shell')
    z, f, top = fit['z'], fit['front'], fit['top']
    coy = fabric(COYOTE, 'mbss', 3, molle=True)
    m.box(body, (-5, 5), (-17.5, -2.5), (z, z + 3), coy)
    m.box(body, (-4, 4), (-16.8, -10.5), (z + 3, z + 4), fabric(COYOTE, 'mbss_p', 4, molle=True), faces=NO_NORTH)

    def upper_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and 1 <= tx.i <= tx.w - 2 and 1 <= tx.j <= 3:
            return BLACK[2]
        return fabric(COYOTE, 'mbss_u', 4)(tx)

    m.box(body, (-4, 4), (-9.8, -3.5), (z + 3, z + 4), upper_p, faces=NO_NORTH)
    _pack_straps(m, body, fit, fabric(COYOTE, 'mbss_s', 2))

    # Black tactical hydration drinking tube arching over right shoulder with blue bite-valve tip
    def hose_front(tx: Texel) -> Colour:
        if tx.j >= tx.h - 2:
            return SKY_RANDOSERU[4]
        return metal_trim(BLACK, 2)(tx)

    m.box(body, (-4.8, -3.8), (top + 0.14, top + 1.14), (-f, z), metal_trim(BLACK, 2))
    m.box(body, (-4.8, -3.8), (-4.2, top + 0.14), (-f - 1, -f), hose_front)
    return m


def _ita_bag(fit: dict, pattern: str = '') -> Model:
    """Anime clear-window ita-bag lined with 6 colorful pin badges, frilled lace border & 3D ribbon bow."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    is_pink = pattern == 'pink'
    body_r = SAKURA_PINK if is_pink else BLACK
    bow_r = SAKURA_PINK if is_pink else KITSUNE_RED
    shell = fabric(body_r, 'ita_' + pattern, 3)
    m.box(body, (-6, 6), (-17.5, -3.5), (z, z + 4), shell, faces=NO_DOWN)
    m.box(body, (-5, 5), (-3.5, -2.0), (z, z + 4), shell, faces=NO_UP)

    badge_cols = (
        SAKURA_PINK[4], SKY_RANDOSERU[4], SAFETY_YELLOW[4],
        PILGRIM_PLUM[5], KITSUNE_RED[4], HIVIS_LIME[4],
    )

    def window_p(tx: Texel) -> Colour:
        if tx.face != 'SOUTH':
            return shell(tx)
        if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
            return OFFWHITE[6] if (tx.i + tx.j) % 2 == 0 else body_r[2]
        # 3x2 grid of colorful round character pin badges inside the glossy clear PVC window
        col_idx = (tx.i - 1) // 3
        row_idx = (tx.j - 1) // 4
        lx = (tx.i - 1) % 3
        ly = (tx.j - 1) % 4
        if 0 <= col_idx < 3 and 0 <= row_idx < 2 and lx in (0, 1) and ly in (1, 2):
            return badge_cols[row_idx * 3 + col_idx]
        if (tx.i + tx.j) == 5 or (tx.i + tx.j) == 11:
            return OFFWHITE[6]
        return OFFWHITE[4] if is_pink else BLACK[2]

    m.box(body, (-5, 5), (-16.5, -6.5), (z + 4, z + 5), window_p, faces=NO_NORTH)
    # Sculpted 3D ribbon bow above the display window + dangling star charm
    bow_p = fabric(bow_r, 'ita_bw_' + pattern, 4)
    m.box(body, (-3, 3), (-6.2, -4.4), (z + 4.1, z + 5.1), bow_p)
    m.box(body, (6, 7), (-13.8, -11.2), (z + 1.5, z + 2.5), metal_trim(SAFETY_YELLOW, 4), faces=NO_WEST)
    _pack_straps(m, body, fit, fabric(body_r, 'ita_s_' + pattern, 2))
    return m


def _randoseru_pack(fit: dict, pattern: str = '') -> Model:
    """Japanese hard-leather elementary Randoseru: boxy shell, full-length curved Kabuse flap, silver clasp & buzzer."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    if pattern == 'black':
        leather, flap_r, seed = BLACK, BLACK, 'r_blk'
    elif pattern == 'pink':
        leather, flap_r, seed = SAKURA_PINK, SAKURA_PINK, 'r_pnk'
    elif pattern == 'sky':
        leather, flap_r, seed = SKY_RANDOSERU, SKY_RANDOSERU, 'r_sky'
    elif pattern == 'yellow_cover':
        leather, flap_r, seed = RANDOSERU_RED, SAFETY_YELLOW, 'r_yel'
    else:
        leather, flap_r, seed = RANDOSERU_RED, RANDOSERU_RED, 'r_red'

    def box_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            return fabric(KITSUNE_WHITE, seed + '_bk', 4)(tx)
        if tx.face in ('WEST', 'EAST') and (tx.i == 1 or tx.j == 1):
            return leather[max(0, 1)]
        return fabric(leather, seed + '_bd', 3)(tx)

    def flap_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
                return flap_r[2]
            if tx.j == tx.h - 2 and tx.i in (2, tx.w - 3):
                return REFLECT_SILVER[6]
            if pattern == 'yellow_cover' and 4 <= tx.i <= tx.w - 5 and 5 <= tx.j <= 9:
                if tx.i in (4, tx.w - 5) or tx.j in (5, 9):
                    return FORTRESS[3]
                return KITSUNE_WHITE[6] if (tx.i + tx.j) % 2 == 0 else RANDOSERU_RED[4]
        return fabric(flap_r, seed + '_fl', 4)(tx)

    # Boxy leather body + curved crown hinge + full-length glossy Kabuse flap + silver bottom lock & safety buzzer
    m.box(body, (-6, 6), (-17.8, -2.8), (z, z + 5), box_p, faces=NO_DOWN)
    m.box(body, (-6, 6), (-2.8, -1.5), (z, z + 5), fabric(flap_r, seed + '_cr', 4), faces=NO_UP)
    m.box(body, (-6, 6), (-17.2, -2.2), (z + 5, z + 6), flap_p, faces=NO_NORTH)
    m.box(body, (-2, 2), (-18.6, -17.8), (z + 4.0, z + 5.0), metal_trim(P.IRON, 5), faces=NO_DOWN)
    m.box(body, (6, 7), (-12.5, -9.5), (z + 2, z + 3), metal_trim(SAFETY_YELLOW, 4), faces=NO_WEST)
    _pack_straps(m, body, fit, fabric(leather, seed + '_st', 3))
    return m


def _med_assault_pack(fit: dict, pattern: str = '') -> Model:
    """Wide clamshell combat medic trauma pack with red grab handle, bold Red Cross patch & side IV pouches."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    base = fabric(FORTRESS, 'medp', 3, molle=True)
    m.box(body, (-7, 7), (-18.5, -2.5), (z, z + 4), base)
    m.box(body, (-2, 2), (-2.5, -1.2), (z + 1, z + 3), fabric(KITSUNE_RED, 'medp_h', 4), faces=NO_UP)

    def cross_pocket(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            cx, cy = tx.i - tx.w // 2, tx.j - tx.h // 2
            if -3 <= cx <= 2 and -3 <= cy <= 2:
                if (-1 <= cx <= 0 and -2 <= cy <= 1) or (-2 <= cx <= 1 and -1 <= cy <= 0):
                    return KITSUNE_RED[4]
                return KITSUNE_WHITE[6]
        return fabric(FORTRESS, 'medp_p', 4)(tx)

    m.box(body, (-5, 5), (-13.5, -4.5), (z + 4, z + 5), cross_pocket, faces=NO_NORTH)
    m.box(body, (-6, 6), (-17.8, -14.2), (z + 4, z + 5), fabric(BLACK, 'medp_lo', 2, molle=True), faces=NO_NORTH)
    m.box(body, (7, 8), (-17.5, -9.5), (z + 1, z + 3), fabric(FORTRESS, 'medp_sd', 3), faces=NO_WEST, both=True)
    _pack_straps(m, body, fit, fabric(STRAP, 'medp_s', 3))
    return m


def _trizip_pack(fit: dict, pattern: str = '') -> Model:
    """Mystery Ranch Tri-Zip 3-day assault pack with signature black Y-shaped 3-way front zipper."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    if pattern == 'black':
        r, camo, zip_c, seed = BLACK, None, P.IRON[3], 'tz_blk'
    elif pattern == 'camo':
        r, camo, zip_c, seed = FORTRESS, P.OLIVE, BLACK[0], 'tz_cm'
    else:
        r, camo, zip_c, seed = COYOTE, None, BLACK[0], 'tz_coy'

    shell = fabric(r, seed, 3, molle=True, camo=camo)

    def y_zip_panel(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            cx = abs(tx.i - (tx.w - 1) / 2.0)
            # Upper V branches meeting at row 5, then single vertical zipper down the center spine
            if (tx.j <= 5 and abs(cx - (5.5 - tx.j)) <= 0.8) or (tx.j >= 5 and cx <= 0.7):
                return zip_c
            if tx.j in (3, 11) and tx.i in (0, 1, tx.w - 2, tx.w - 1):
                return BLACK[1]
        return fabric(r, seed + '_p', 4, camo=camo)(tx)

    m.box(body, (-7, 7), (-19.5, -2.2), (z, z + 6), shell)
    m.box(body, (-6, 6), (-2.2, -0.6), (z + 0.5, z + 5.5), fabric(r, seed + '_l', 3, camo=camo), faces=NO_UP)
    m.box(body, (-6, 6), (-18.8, -3.0), (z + 6, z + 7), y_zip_panel, faces=NO_NORTH)
    _pack_straps(m, body, fit, fabric(r, seed + '_s', 2))
    return m


def _delivery_pack(fit: dict, pattern: str = '') -> Model:
    """Rigid square insulated food-delivery courier cube with silver reflective trim & receipt window."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    is_blue = pattern == 'blue'
    box_r = IDEA_BLUE if is_blue else SAFETY_YELLOW
    seed = 'del_bl' if is_blue else 'del_yl'

    def cube_p(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST'):
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
                return BLACK[1]
            if tx.j in (2, tx.h - 3):
                return REFLECT_SILVER[5 if (tx.i + tx.j) % 2 == 0 else 6]
            if tx.face == 'SOUTH' and 5 <= tx.i <= tx.w - 6 and 6 <= tx.j <= 10:
                return OFFWHITE[6] if tx.j % 2 == 0 else OFFWHITE[4]
        return fabric(box_r, seed, 4)(tx)

    m.box(body, (-8, 8), (-19.5, -1.5), (z, z + 8), cube_p)
    m.box(body, (8, 9), (-18.5, -11.5), (z + 2, z + 6), fabric(BLACK, seed + '_m', 2), faces=NO_WEST, both=True)
    _pack_straps(m, body, fit, fabric(BLACK, seed + '_s', 2))
    return m


def _camper_pack(fit: dict, pattern: str = '') -> Model:
    """Retro cozy tan canvas outdoor rucksack with twin leather buckle straps, top plaid blanket & enamel mug."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    canvas = fabric(CAMPER_TAN, 'cmp', 3)

    def flap_p(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and tx.i in (2, 3, tx.w - 4, tx.w - 3):
            return BRASS[5] if tx.j == tx.h - 3 else P.LEATHER[2]
        return fabric(CAMPER_TAN, 'cmp_fl', 4)(tx)

    def plaid_blanket(tx: Texel) -> Colour:
        if tx.i % 4 == 0 or tx.j % 4 == 0:
            return OFFWHITE[5]
        if tx.i % 2 == 0 and tx.j % 2 == 0:
            return BLACK[2]
        return fabric(KITSUNE_RED, 'cmp_bl', 3)(tx)

    def mug_p(tx: Texel) -> Colour:
        if tx.face == 'DOWN':
            return BLACK[1]
        if tx.j == 0:
            return P.IRON[5]
        return fabric(ENAMEL_SKY, 'cmp_mg', 4)(tx)

    m.box(body, (-7, 7), (-20.5, -2.5), (z, z + 6), canvas, faces=NO_DOWN)
    m.box(body, (-7, 7), (-2.5, -1.0), (z, z + 6), fabric(CAMPER_TAN, 'cmp_tp', 3), faces=NO_UP)
    m.box(body, (-6, 6), (-10.5, -2.2), (z + 6, z + 7), flap_p, faces=NO_NORTH)
    m.box(body, (-6, 6), (-19.8, -12.0), (z + 6, z + 7), fabric(CAMPER_TAN, 'cmp_lo', 4), faces=NO_NORTH)
    _box(m, body, (-8, 8), (-0.8, 2.2), (z + 1, z + 5), plaid_blanket, grow=0.04)
    m.box(body, (-9, -7), (-14.5, -11.0), (z + 2, z + 4), mug_p, faces=NO_EAST)
    _pack_straps(m, body, fit, fabric(P.LEATHER, 'cmp_s', 3))
    return m


def _pilgrim_pack(fit: dict, pattern: str = '') -> Model:
    """Towering vivid royal-blue & plum Pilgrim tourist trekking backpack (high capacity, zero stealth)."""
    m = Model()
    body = m.group('body_shell')
    zp = fit['z'] + 0.1
    blue = fabric(PILGRIM_BLUE, 'plg_b', 4)
    plum = fabric(PILGRIM_PLUM, 'plg_p', 4)
    m.box(body, (-7, 7), (-22.5, -1.5), (zp, zp + 7), blue, faces=NO_DOWN)
    m.box(body, (-7, 7), (-1.5, 2.2), (zp, zp + 7), plum, faces=NO_UP)

    def front_zip(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and tx.j in (3, 10):
            return BLACK[1]
        return plum(tx)

    m.box(body, (-5, 5), (-21.5, -5.5), (zp + 7, zp + 8), front_zip, faces=NO_NORTH)
    m.box(body, (7, 8), (-21.5, -13.5), (zp + 1, zp + 6), fabric(BLACK, 'plg_m', 3), faces=NO_WEST, both=True)
    _pack_straps(m, body, fit, fabric(PILGRIM_BLUE, 'plg_s', 2))
    return m


def _raid_pack(fit: dict, pattern: str = '') -> Model:
    """Colossal 6Sh118 'Green Couch' heavy field pack: towering hood, twin sustainment pods & bottom sleeping mat."""
    m = Model()
    body = m.group('body_shell')
    zp = fit['z'] + 0.1
    emr = fabric(EMR, 'rdp', 3, molle=True, camo=P.OLIVE)
    pod = fabric(EMR, 'rdp_pd', 4, molle=True, camo=FORTRESS)
    m.box(body, (-8, 8), (-23.2, 1.5), (zp, zp + 8), emr, faces=NO_DOWN)
    m.box(body, (-8, 8), (1.5, 4.2), (zp, zp + 8), fabric(EMR, 'rdp_hd', 2, camo=P.OLIVE), faces=NO_UP)
    m.box(body, (8, 10), (-21.5, -2.5), (zp + 1, zp + 7), pod, faces=NO_WEST, both=True)
    m.box(body, (-6, 6), (-11.5, -3.5), (zp + 8, zp + 9), pod, faces=NO_NORTH)
    m.box(body, (-6, 6), (-22.2, -13.5), (zp + 8, zp + 9), pod, faces=NO_NORTH)
    m.box(body, (-7, 7), (-25.6, -23.3), (zp + 1, zp + 7), fabric(FORTRESS, 'rdp_mt', 3))
    _pack_straps(m, body, fit, fabric(EMR, 'rdp_s', 2))
    return m


PACKS = {
    'veshmeshok_pack': _veshmeshok_pack,
    'sling_pack': _sling_pack,
    'daypack': _daypack,
    'plush_bear_pack': _plush_bear_pack,
    'mbss_pack': _mbss_pack,
    'ita_bag': _ita_bag,
    'randoseru_pack': _randoseru_pack,
    'med_assault_pack': _med_assault_pack,
    'trizip_pack': _trizip_pack,
    'delivery_pack': _delivery_pack,
    'camper_pack': _camper_pack,
    'hiking_pack': _hiking_pack,
    'pilgrim_pack': _pilgrim_pack,
    'raid_pack': _raid_pack,
}


# --- On the head: the face and the eyes (head up from the neck 0-16, 8 to the front; hat layer at 9; helmets' shells
# and ear cups at 10-10.06, down to 3-5 at the sides) ----------------------------------------------------------------------

SKULL = (
    '...................',
    '....##.......##....',
    '...#############...',
    '...#.#.#.#.#.#.#...',
    '...#.#.#.#.#.#.#...',
    '...#############...',
    '.....#########.....',
)


def _face_cloth(pattern: str = '') -> Model:
    """A neck gaiter pulled up over the mouth and nose: a ring of cloth between the hat layer and a helmet's ear cups."""
    m = Model()
    head = m.group('head_shell')
    if pattern == 'skull':
        cloth = fabric(P.CHARCOAL, 'cloth_skull', 3)
    elif pattern == 'olive':
        cloth = fabric(P.OLIVE, 'cloth_olive', 3)
    elif pattern == 'camo':
        cloth = fabric(FORTRESS, 'cloth_camo', 3, camo=P.OLIVE)
    else:
        cloth = fabric(KHAKI, 'cloth_' + pattern, 3)

    def paint(tx: Texel) -> Colour:
        if pattern == 'skull' and tx.face == 'NORTH' and SKULL[tx.j][tx.i] == '#':
            return P.CALCITE[5]
        return cloth(tx)
    m.box(head, (-9.5, 9.5), (0, 7), (-9.5, 9.5), paint)
    return m


GHOST_SKULL = (
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '..................',
    '...swwwnnnnwwws...',
    '...wwwwnnnnwwww...',
    '...w#b#b##b#b#w...',
    '...w#b#b##b#b#w...',
    '....bbbbbbbbbb....',
    '....sbsbssbsbs....',
    '......ssssss......',
    '..................',
)


def _balaclava(pattern: str = '') -> Model:
    """Full-head knit balaclava clearing vanilla outer hair and fitting cleanly inside any helmet."""
    m = Model()
    head = m.group('head_shell')
    if pattern == 'olive':
        base = fabric(P.OLIVE, 'bala_olive', 3)
        seam = P.OLIVE[1]
    elif pattern == 'snow':
        base = fabric(OFFWHITE, 'bala_snow', 4)
        seam = P.ASH[5]
    elif pattern == 'ghost':
        base = fabric(BLACK, 'bala_ghost', 2)
        seam = BLACK[0]
    elif pattern == 'scav':
        base = fabric(P.ASH_WARM, 'bala_scav', 3)
        seam = P.ASH_WARM[1]
    else:
        base = fabric(P.CHARCOAL, 'bala_plain', 3)
        seam = BLACK[1]

    def paint(tx: Texel) -> Colour | None:
        if tx.face == 'NORTH':
            if pattern == 'scav':
                if 7.2 <= tx.up <= 10.2 and 1.4 <= abs(tx.x) <= 5.6:
                    return None
                if 2.0 <= tx.up <= 3.4 and abs(tx.x) < 2.2:
                    return None
                if (6.6 <= tx.up <= 10.8 and 0.9 <= abs(tx.x) <= 6.1) or (1.5 <= tx.up <= 3.9 and abs(tx.x) < 2.7):
                    return seam
                if tx.j in (3, 4):
                    return RED[1]
                if tx.j in (14, 15):
                    return P.AMETHYST[1]
                if tx.j == tx.h - 2:
                    return RED[1]
            else:
                if 7.2 <= tx.up <= 10.2 and abs(tx.x) < 5.8:
                    return None
                if 6.5 <= tx.up <= 10.9 and abs(tx.x) < 6.5:
                    return seam
                if pattern == 'ghost':
                    ch = GHOST_SKULL[tx.j][tx.i]
                    if ch == '#':
                        return P.CALCITE[5]
                    if ch == 'w':
                        return P.CALCITE[4]
                    if ch == 's':
                        return P.CALCITE[3]
                    if ch == 'p':
                        return P.CALCITE[3]
                    if ch == 'n':
                        return BLACK[0]
                    if ch == 'b':
                        return BLACK[1]
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j >= tx.h - 2:
            return seam
        return base(tx)

    _box(m, head, (-9, 9), (-0.8, 17.2), (-9, 9), paint, grow=(0.35, 0.15, 0.35))
    return m


def _shemagh(pattern: str = '') -> Model:
    """Woven checkered tactical shemagh wrapped over neck and nose with a triangular front drape."""
    m = Model()
    head = m.group('head_shell')
    cloth_ramp, check_col, dark_col = (P.OLIVE, BLACK[1], P.OLIVE[2]) if pattern == 'olive' else (
        DESERT, P.CHARCOAL[2], DESERT[2]
    )
    base = fabric(cloth_ramp, 'shem_' + pattern, 4)

    def check_paint(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST'):
            if (tx.i % 4 == 0 and tx.j % 2 == 0) or (tx.j % 4 == 0 and tx.i % 2 == 0):
                return check_col
            if tx.i % 4 == 2 and tx.j % 4 == 2:
                return dark_col
        return base(tx)

    def drape_paint(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH'):
            taper = max(0, tx.j - 1) * 1.15
            if abs(tx.x) > 6.5 - taper:
                return None
            if tx.j >= tx.h - 1 and abs(tx.x) < 2.2:
                return dark_col
        return check_paint(tx)

    _box(m, head, (-9, 9), (-0.5, 7.0), (-9, 9), check_paint, grow=(0.42, 0.15, 0.42))
    m.box(head, (-6.5, 6.5), (-2.2, 3.8), (-10.18, -9.18), drape_paint)
    return m


def _neoprene_mask(pattern: str = '') -> Model:
    """Contoured cold-weather neoprene lower-face mask with perforated mouth panel."""
    m = Model()
    head = m.group('head_shell')
    neo = fabric(BLACK, 'neo_band', 2)
    panel = fabric(P.CHARCOAL, 'neo_front', 3)

    def bridge_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 2.2 <= tx.up <= 4.8 and abs(tx.x) < 2.4 and (tx.i + tx.j) % 2 == 0:
            return BLACK[0]
        if tx.face == 'NORTH' and tx.j == 0:
            return BLACK[1]
        return panel(tx)

    _box(m, head, (-9, 9), (0.0, 6.2), (-9, 9), neo, grow=(0.38, 0.10, 0.38))
    m.box(head, (-3.5, 3.5), (1.2, 6.9), (-10.05, -9.05), bridge_paint)
    return m


def _half_respirator(pattern: str = '') -> Model:
    """A rubber half mask with a filter either side, on a strap round the head."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-4.5, 4.5), (1, 7), (-11.75, -9.75), fabric(P.CHARCOAL, 'resp', 3))
    m.box(head, (4.5, 7.5), (1.5, 5.5), (-12.25, -10.25), fabric(P.OLIVE, 'resp_f', 4), faces=NO_WEST, both=True)
    m.box(head, (-9.5, 9.5), (5, 6), (-9.5, 9.5), fabric(P.CHARCOAL, 'resp_s', 2))
    return m


def _tactical_respirator(pattern: str = '') -> Model:
    """Compact matte-black spec-ops half respirator with front louvered HEPA cartridge below eyepro height."""
    m = Model()
    head = m.group('head_shell')
    cup = fabric(BLACK, 'tresp_cup', 3)
    strap = fabric(P.CHARCOAL, 'tresp_str', 2)
    base_grille = fabric(BLACK, 'tresp_gr', 2)

    def grille_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 1 <= tx.i <= tx.w - 2 and tx.j % 2 == 1:
            return P.IRON[4]
        if tx.face in ('WEST', 'EAST') and tx.j in (1, 2):
            return P.OLIVE[3]
        return base_grille(tx)

    m.box(head, (-4.0, 4.0), (0.5, 6.4), (-11.2, -9.2), cup)
    m.box(head, (-3.0, 3.0), (1.2, 5.6), (-13.2, -11.2), grille_paint, faces=NO_SOUTH)
    m.box(head, (-9.5, 9.5), (2.0, 3.0), (-9.5, 9.5), strap)
    m.box(head, (-9.5, 9.5), (4.6, 5.6), (-9.5, 9.5), strap)
    return m


def _hockey_mask(pattern: str = '') -> Model:
    """Scav fibreglass or scrap-iron goalie mask sitting cleanly in front of thin glasses."""
    m = Model()
    head = m.group('head_shell')
    if pattern == 'rust':
        base = fabric(P.RUST, 'hm_rust', 3)
        wing_p = fabric(P.RUST, 'hm_rw', 2)
        strap_p = fabric(P.LEATHER, 'hm_rs', 2)
    else:
        base = fabric(P.LINEN, 'hm_plain', 4)
        wing_p = fabric(P.LINEN, 'hm_pw', 3)
        strap_p = fabric(P.CHARCOAL, 'hm_ps', 2)

    def face_paint(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and 7.4 <= tx.up <= 9.8 and 1.4 <= abs(tx.x) <= 5.2:
            return None
        if tx.face == 'NORTH':
            if 6.8 <= tx.up <= 10.4 and 1.0 <= abs(tx.x) <= 5.6:
                return BLACK[0]
            if 2.2 <= tx.up <= 5.2 and abs(tx.x) < 3.4 and (tx.i + tx.j) % 2 == 0:
                return BLACK[1]
            if pattern == 'rust':
                if tx.i in (1, tx.w - 2) and tx.j in (2, 6, 10):
                    return P.IRON[5]
                if tx.j == 6 and tx.i % 3 == 0:
                    return P.IRON[3]
            else:
                if (9.8 <= tx.up <= 12.2 and 0.6 <= abs(tx.x) <= 2.2) or (3.6 <= tx.up <= 6.2 and 3.6 <= abs(tx.x) <= 5.8):
                    return RED[3]
        return base(tx)

    m.box(head, (-7.0, 7.0), (0.6, 13.4), (-11.85, -10.85), face_paint)
    m.box(head, (6.5, 8.5), (1.4, 12.6), (-11.7, -9.7), wing_p, both=True)
    _box(m, head, (-9, 9), (5.2, 6.4), (-9, 9), strap_p, grow=(0.34, 0.0, 0.34))
    m.box(head, (-1.5, 1.5), (12.8, 17.38), (-11.5, 9.5), strap_p)
    return m


def _gas_mask(pattern: str = '') -> Model:
    """A full-face rubber gas mask: two eye pieces, a canister at the mouth, the harness round the head."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-9.5, 9.5), (0, 13), (-11.5, -10.5), fabric(GAS, 'gas', 3))

    def lens(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 0 < tx.i < tx.w - 1 and 0 < tx.j < tx.h - 1:
            return ALTYN_GLASS[5 if (tx.i + tx.j) % 5 == 0 else 3]
        return P.IRON[3]
    m.box(head, (-6.5, -2.5), (8, 11.5), (-12.5, -11.5), lens, faces=NO_SOUTH, both=True)
    m.box(head, (-2.5, 2.5), (0.5, 5.5), (-15.5, -11.5), fabric(P.OLIVE, 'gas_can', 4), faces=NO_SOUTH)
    m.box(head, (-9.5, 9.5), (9, 10), (-10.5, 9.5), fabric(GAS, 'gas_s', 2))
    return m


def _gp5_gas_mask(pattern: str = '') -> Model:
    """Soviet GP-5 / ShMP full-hood gas mask with tapered snout, octagonal eyepieces, and vertical olive canister."""
    m = Model()
    head = m.group('head_shell')
    ramp_col = BLACK if pattern == 'black' else P.LINEN
    hood = fabric(ramp_col, 'gp5_h_' + pattern, 3 if pattern == 'black' else 4)
    face = fabric(ramp_col, 'gp5_f_' + pattern, 3 if pattern == 'black' else 4)

    def eyepiece(tx: Texel) -> Colour | None:
        if tx.face == 'NORTH' and tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1):
            return None
        if tx.face in ('DOWN', 'UP') and tx.i in (0, tx.w - 1):
            return None
        if tx.face in ('WEST', 'EAST') and tx.j in (0, tx.h - 1):
            return None
        if tx.face == 'NORTH' and 0 < tx.i < tx.w - 1 and 0 < tx.j < tx.h - 1:
            return ALTYN_GLASS[5 if (tx.i + tx.j) % 4 == 1 else 2]
        return metal_trim(P.IRON, 4)(tx)

    def drum(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j in (1, 3):
            return P.OLIVE[2]
        return fabric(P.OLIVE, 'gp5_can', 4)(tx)

    _box(m, head, (-9, 9), (-0.6, 17.4), (-9, 9), hood, grow=(0.36, 0.05, 0.36))
    m.box(head, (-6.5, 6.5), (5.2, 12.2), (-10.85, -8.85), face)
    m.box(head, (-4.5, 4.5), (0.4, 5.8), (-11.3, -9.3), face)
    m.box(head, (1.2, 6.2), (6.8, 11.8), (-11.85, -10.85), eyepiece, faces=NO_SOUTH, both=True)
    m.box(head, (-2.0, 2.0), (1.0, 5.0), (-13.3, -11.3), metal_trim(P.IRON, 3), faces=NO_SOUTH)
    m.box(head, (-2.5, 2.5), (-3.4, 1.4), (-14.0, -10.0), drum)
    return m


def _m50_gas_mask(pattern: str = '') -> Model:
    """Modern spec-ops M50 gas mask with panoramic smoked visor and twin conformal cheek filters."""
    m = Model()
    head = m.group('head_shell')
    mask = fabric(BLACK, 'm50_m', 2)
    strap = fabric(P.CHARCOAL, 'm50_s', 2)

    def visor(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1):
                return BLACK[1]
            if (tx.i - tx.j * 2) in (3, 4):
                return ALTYN_GLASS[5]
            return ALTYN_GLASS[2 if tx.j <= 1 else 3]
        return BLACK[2]

    def cheek_filter(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'WEST', 'EAST') and tx.j == 2:
            return P.OLIVE[4]
        return fabric(P.CHARCOAL, 'm50_cf', 3)(tx)

    m.box(head, (-8.5, 8.5), (0.2, 12.6), (-11.3, -9.3), mask)
    m.box(head, (-7.5, 7.5), (6.8, 11.4), (-12.3, -11.3), visor, faces=NO_SOUTH)
    m.box(head, (-2.0, 2.0), (1.6, 5.6), (-12.6, -11.6), metal_trim(P.IRON, 2))
    m.box(head, (2.5, 7.5), (0.4, 5.2), (-13.1, -10.1), cheek_filter, both=True)
    _box(m, head, (-9, 9), (10.4, 11.4), (-9, 9), strap, grow=(0.34, 0.0, 0.34))
    _box(m, head, (-9, 9), (2.2, 3.2), (-9, 9), strap, grow=(0.34, 0.0, 0.34))
    return m


def _tactical_goggles(pattern: str = '') -> Model:
    """Ballistic goggles: a black frame with amber, smoked, or clear lenses on an elastic outer band."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-10.5, 10.5), (7, 9), (-10.5, 10.5), fabric(P.CHARCOAL, 'gog_b', 2))
    lens_ramp, lo_idx, hi_idx = {
        'smoke': (ALTYN_GLASS, 1, 4),
        'clear': (REFLECT_SILVER, 4, 6),
    }.get(pattern, (AMBER, 4, 6))

    def frame(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 0 < tx.j < tx.h - 1 and tx.i not in (0, tx.w // 2 - 1, tx.w // 2, tx.w - 1):
            return lens_ramp[hi_idx if (tx.i + tx.j) % 6 == 0 else lo_idx]
        return P.CHARCOAL[3]
    m.box(head, (-8, 8), (6, 10.5), (-11.5, -10.5), frame, faces=NO_SOUTH)
    return m


def _welding_goggles(pattern: str = '') -> Model:
    """Heavy dark-leather welding goggles with octagonal antique brass eyecups and deep green glass."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-10.5, 10.5), (7.2, 9.0), (-10.5, 10.5), fabric(P.LEATHER, 'wg_s', 2))
    m.box(head, (-7.5, 7.5), (6.6, 10.0), (-11.4, -10.4), fabric(P.LEATHER, 'wg_g', 1))

    def eyecup(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1):
            return None
        if tx.face in ('DOWN', 'UP') and tx.i in (0, tx.w - 1):
            return None
        if tx.face in ('WEST', 'EAST') and tx.j in (0, tx.h - 1):
            return None
        if tx.face == 'NORTH' and 0 < tx.i < tx.w - 1 and 0 < tx.j < tx.h - 1:
            return P.VERDIGRIS[4 if (tx.i + tx.j) == 3 else 1]
        return metal_trim(BRASS, 3)(tx)

    m.box(head, (1.5, 6.5), (6.4, 10.4), (-12.8, -10.8), eyecup, both=True)
    m.box(head, (-2.0, 2.0), (8.0, 8.8), (-12.2, -11.2), metal_trim(BRASS, 3))
    return m


def _shooting_glasses(pattern: str = '') -> Model:
    """Thin shooting glasses: amber lenses and arms back over the ears; thin enough to go under a visor."""
    m = Model()
    head = m.group('head_shell')

    def lens(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j > 0 and tx.i not in (0, tx.w // 2, tx.w - 1):
            return AMBER[6 if tx.i % 5 == 1 else 4]
        return P.CHARCOAL[3]
    m.box(head, (-7.5, 7.5), (7, 9), (-10.5, -9.5), lens)
    m.box(head, (7.5, 10.5), (7.5, 8.5), (-10.5, -9.5), fabric(P.CHARCOAL, 'gl_h', 3), faces=NO_WEST, both=True)
    m.box(head, (9.5, 10.5), (7.5, 8.5), (-9.5, 1.5), fabric(P.CHARCOAL, 'gl_a', 3), faces=NO_NORTH, both=True)
    return m


def _ballistic_sunglasses(pattern: str = '') -> Model:
    """Wrap-around ballistic shades (Crossbow/Oakley silhouette) in matte black or Coyote tan frame."""
    m = Model()
    head = m.group('head_shell')
    frame_r = COYOTE if pattern == 'tan' else BLACK
    frame_p = fabric(frame_r, 'bsun_f_' + pattern, 3)

    def shield(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and abs(tx.x) < 1.2 and tx.up < 8.1:
            return None
        if tx.face == 'NORTH':
            if tx.i % 6 == 1 and tx.j == 0:
                return ALTYN_GLASS[4]
            return ALTYN_GLASS[2 if tx.j > 0 else 1]
        return frame_p(tx)

    m.box(head, (-8.0, 8.0), (8.8, 9.9), (-10.8, -9.8), frame_p)
    m.box(head, (-7.5, 7.5), (6.8, 9.1), (-10.6, -9.6), shield)
    m.box(head, (7.8, 9.8), (8.1, 9.3), (-10.55, -9.55), frame_p, both=True)
    m.box(head, (9.45, 10.45), (8.0, 9.0), (-9.8, 1.2), frame_p, both=True)
    return m


def _aviator_glasses(pattern: str = '') -> Model:
    """Thin brass wire double-bridge aviator sunglasses with dark smoked green-charcoal lenses."""
    m = Model()
    head = m.group('head_shell')
    wire = metal_trim(BRASS, 5)

    def lens(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and tx.i == 0 and tx.j == tx.h - 1:
            return None
        if tx.face in ('NORTH', 'SOUTH'):
            if tx.face == 'NORTH' and tx.i == 2 and tx.j == 1:
                return GAS[3]
            if tx.i == tx.w - 1 or tx.j == tx.h - 1:
                return BRASS[2]
            return GAS[1] if tx.j == 1 else BLACK[1]
        return BRASS[2]

    m.box(head, (-7.5, 7.5), (8.9, 9.6), (-10.55, -9.55), wire)
    m.box(head, (1.0, 7.0), (6.3, 9.1), (-10.42, -9.42), lens, both=True)
    m.box(head, (6.8, 9.8), (8.3, 8.95), (-10.50, -9.50), wire, both=True)
    m.box(head, (9.48, 10.48), (8.35, 8.90), (-9.65, 1.35), wire, both=True)
    return m


def _round_glasses(pattern: str = '') -> Model:
    """Thin silver wire-rimmed octagonal-round pitch-black sunglasses."""
    m = Model()
    head = m.group('head_shell')
    wire = metal_trim(P.IRON, 5)

    def lens(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1):
            return None
        if tx.face in ('DOWN', 'UP') and tx.i in (0, tx.w - 1):
            return None
        if tx.face in ('WEST', 'EAST') and tx.j in (0, tx.h - 1):
            return None
        if tx.face in ('NORTH', 'SOUTH') and 0 < tx.i < tx.w - 1 and 0 < tx.j < tx.h - 1:
            if tx.face == 'NORTH' and tx.i == 1 and tx.j == 1:
                return P.IRON[3]
            return BLACK[0]
        if tx.face in ('NORTH', 'SOUTH'):
            return BLACK[1]
        return P.IRON[3]

    m.box(head, (1.1, 6.1), (6.6, 10.4), (-10.42, -9.42), lens, both=True)
    m.box(head, (-2.0, 2.0), (8.2, 8.8), (-10.52, -9.52), wire)
    m.box(head, (5.3, 10.3), (8.25, 8.75), (-10.50, -9.50), wire, both=True)
    m.box(head, (9.52, 10.52), (8.30, 8.70), (-9.65, 1.35), wire, both=True)
    return m


HEADS = {
    'face_cloth': _face_cloth,
    'balaclava': _balaclava,
    'shemagh': _shemagh,
    'neoprene_mask': _neoprene_mask,
    'half_respirator': _half_respirator,
    'tactical_respirator': _tactical_respirator,
    'hockey_mask': _hockey_mask,
    'gas_mask': _gas_mask,
    'gp5_gas_mask': _gp5_gas_mask,
    'm50_gas_mask': _m50_gas_mask,
    'tactical_goggles': _tactical_goggles,
    'welding_goggles': _welding_goggles,
    'shooting_glasses': _shooting_glasses,
    'ballistic_sunglasses': _ballistic_sunglasses,
    'aviator_glasses': _aviator_glasses,
    'round_glasses': _round_glasses,
}

PATTERNS = {
    'ita_bag': ('pink',),
    'randoseru_pack': ('black', 'pink', 'sky', 'yellow_cover'),
    'trizip_pack': ('black', 'camo'),
    'delivery_pack': ('blue',),
    'face_cloth': ('skull', 'olive', 'camo'),
    'balaclava': ('olive', 'snow', 'ghost', 'scav'),
    'shemagh': ('olive',),
    'hockey_mask': ('rust',),
    'gp5_gas_mask': ('black',),
    'tactical_goggles': ('smoke', 'clear'),
    'ballistic_sunglasses': ('tan',),
}
"""The patterns each piece comes in besides its plain one: the same model, another sheet (``<item>[<fit>]__<pattern>.png``)
and icon (``<item>_<pattern>``). Their order is the index the item model's overrides use."""


def models() -> dict[str, Model]:
    """Every model by layer name: rigs and backpacks in four fits (bare, ``_over``, ``_heavy``, ``_bulky``); head pieces
    ``<item>``."""
    out = {name + suffix: build(fit) for name, build in RIGS.items() for suffix, fit in FITS.items()}
    out |= {name + suffix: build(fit) for name, build in PACKS.items() for suffix, fit in PACK_FITS.items()}
    out |= {name: build() for name, build in HEADS.items()}
    return out


def sheets() -> dict[str, Model]:
    """Every sheet to paint, by file name: each model's, and each pattern's (``<item>[<fit>]__<pattern>``)."""
    out = dict(models())
    for name, patterns in PATTERNS.items():
        for pattern in patterns:
            if name in PACKS:
                for suffix, fit in PACK_FITS.items():
                    out[f'{name}{suffix}__{pattern}'] = PACKS[name](fit, pattern)
            else:
                out[f'{name}__{pattern}'] = HEADS[name](pattern)
    return out


# --- Java -------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.gear.client;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * Generated by {@code tools/art/apoc_art/gear.py}: the worn gear, 2x fine. Rigs and backpacks in four snug fits:
 * {@code <item>} bare, {@code <item>_over} over standard armour, {@code <item>_heavy} over heavy plate armour, and
 * {@code <item>_bulky} over ghillie jackets; their cubes hang on the body's {@code shell} child. Face and eye pieces
 * hang on the head's {@code shell}. Drawn at half scale.
 */
public final class GearModels {
    /** Every layer, by name; a pattern is another sheet on the same layer. */
    public static final Set<String> LAYERS = Set.of(@NAMES@);
    /** Sheets with an emissive {@code _glow.png} full-bright mask overlay. */
    public static final Set<String> GLOWS = Set.of(@GLOWS@);
    public static final int SIZE = @SIZE@;

    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> BACK = EnumSet.of(Direction.SOUTH);

    private GearModels() {}

    public static LayerDefinition createLayer(String name) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        switch (name) {
@CASES@
            default -> throw new IllegalArgumentException("Unknown gear model: " + name);
        }
        return LayerDefinition.create(mesh, SIZE, SIZE);
    }

@BUILDERS@
}
'''


def _method_name(name: str) -> str:
    return 'build_' + name


def generate_java(built: dict[str, Model], glows: list[str]) -> str:
    names = ', '.join(f'"{name}"' for name in built)
    glow_names = ', '.join(f'"{name}"' for name in glows)
    cases = '\n'.join(f'            case "{name}" -> {_method_name(name)}(head, body);' for name in built)
    builders = []
    for name, m in built.items():
        lines = '\n'.join('        ' + line for line in _java_body(m))
        builders.append(f'    private static void {_method_name(name)}(PartDefinition head, PartDefinition body) {{\n{lines}\n    }}')
    return (JAVA.replace('@NAMES@', names)
            .replace('@GLOWS@', glow_names)
            .replace('@CASES@', cases)
            .replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def export(root) -> list:
    from .export import assets
    a = assets(root, 'gear', 'apoc_gear')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    for name, icon in SLOT_ICONS.items():
        out.append(icon.save(a / 'textures/item/slot' / f'{name}.png'))
    painted = sheets()
    glows: list[str] = []
    for name, m in painted.items():
        tex, glow = m.paint(MODEL_SIZE)
        out.append(tex.save(a / 'textures/models/gear' / f'{name}.png'))
        if any(glow.opaque(x, y) for y in range(glow.h) for x in range(glow.w)):
            glows.append(name)
            out.append(glow.save(a / 'textures/models/gear' / f'{name}_glow.png'))
    # The models' code from the painted ones: painting is what lays out their texture offsets.
    built = {name: painted[name] for name in models()}
    for name, patterns in PATTERNS.items():
        bases = [name + s for s in PACK_FITS] if name in PACKS else [name]
        for base in bases:
            base_uvs = [(c.uv, c.size) for _, c in built[base].cubes()]
            for pattern in patterns:
                pm = painted[f'{base}__{pattern}']
                assert [(c.uv, c.size) for _, c in pm.cubes()] == base_uvs, f'{base}__{pattern} UV layout mismatch'
        if name in PACKS:
            bare_main = [(c.uv, tuple(round(v, 4) for v in c.size)) for _, c in built[name].cubes() if c.share is None and c.twin is None]
            bare_shared = {c.share: c.uv for _, c in built[name].cubes() if c.share is not None}
            for s in PACK_FITS:
                if not s:
                    continue
                fit_m = built[name + s]
                fit_main = [(c.uv, tuple(round(v, 4) for v in c.size)) for _, c in fit_m.cubes() if c.share is None and c.twin is None]
                fit_shared = {c.share: c.uv for _, c in fit_m.cubes() if c.share is not None}
                assert fit_main == bare_main, f'{name}{s} main UV layout diverged from bare fit'
                assert fit_shared == bare_shared, f'{name}{s} shared strap UVs diverged from bare fit'
    out += _patterns(a)
    java = root / 'apoc-gear/src/main/java/dev/apoc/gear/client/GearModels.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    java.write_text(generate_java(built, glows), encoding='utf-8', newline='\n')
    out.append(java)
    return out


def _patterns(a) -> list:
    """Each patterned piece's list of patterns, and its item model, which shows the pattern's icon by the index the mod
    gives it (the item property {@code apoc_gear:pattern}: 0 plain, then these in order)."""
    import json
    from .export import model_json
    out = []
    for name, patterns in PATTERNS.items():
        listing = a / 'patterns' / f'{name}.json'
        listing.parent.mkdir(parents=True, exist_ok=True)
        listing.write_text(json.dumps({'patterns': list(patterns)}, indent=2) + '\n', encoding='utf-8')
        out.append(listing)
        overrides = [{'predicate': {'apoc_gear:pattern': i + 1}, 'model': f'apoc_gear:item/{name}_{p}'} for i, p in enumerate(patterns)]
        model = a / 'models/item' / f'{name}.json'
        model.write_text(model_json({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_gear:item/{name}'},
                                     'overrides': overrides}), encoding='utf-8')
        out.append(model)
    return out
