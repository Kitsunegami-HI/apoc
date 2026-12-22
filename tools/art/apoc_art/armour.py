"""apoc-guns' armour (M3.5): thirteen ballistic helmets and twelve body armors across classes 2 to 5
(16x16 icons + 2x fine 3D HumanoidModels on 128x128 sheets).

Every worn model is authored in ``partmodel.Model`` at 2x player resolution (1 unit = 0.5 vanilla pixel = 1/32 block)
so helmets clear the player's outer hair layer and apoc-optics NVG straps while SAPI/Granit plates, cummerbunds,
collars, pauldrons, visors, headsets and face shields read with crisp silhouette and zero coplanar z-fighting.
"""
from __future__ import annotations

import math

from . import palette as P
from .icons import RED, art, write_items
from .palette import Ramp, ramp
from .partmodel import FACES, Model, Part, Texel, net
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
USHANKA_CROWN = ramp('ushanka_crown', '#141210', '#211d1a', '#302a25', '#423932', '#564b42', '#6d6055', '#87786b')
SHEARLING = ramp('shearling', '#443e35', '#5a5347', '#736a5c', '#8d8272', '#a89d8b', '#c2b8a6', '#dad2c2')
VDV_BLUE = ramp('vdv_blue', '#16385e', '#1f4f85', '#2b69ad', '#3e85cf', '#5da4e8', '#85c0f5', '#b4d9fc')
BERET_RED = ramp('beret_red', '#360a10', '#501018', '#6e1722', '#8f202e', '#b02d3e', '#cc4758', '#e66c7b')
BRASS = ramp('brass', '#4d3b10', '#705818', '#967822', '#bd9b30', '#deb944', '#f2d366', '#fce797')
ALTYN_GLASS = ramp('altyn_glass', '#111820', '#1a2430', '#253342', '#354759', '#4c6278', '#6e869c', '#9eb4c7')
GH_WOOD_A = ramp('gh_wood_a', '#0f1c0f', '#182c16', '#24401f', '#33562b', '#456d37', '#5c8649', '#78a061')
GH_WOOD_B = ramp('gh_wood_b', '#262115', '#3a3220', '#50452d', '#695b3c', '#82724d', '#9c8b63', '#b6a67d')
GH_WOOD_C = ramp('gh_wood_c', '#0b140b', '#122012', '#1b2e1b', '#263e24', '#335030', '#44643f', '#5a7c53')
GH_SNOW_A = ramp('gh_snow_a', '#a8b0b8', '#bcc4cc', '#cfd6dc', '#e0e5ea', '#eef2f5', '#f6f8fa', '#ffffff')
GH_SNOW_B = ramp('gh_snow_b', '#52565c', '#696e75', '#82878f', '#9ba0a8', '#b4b9c0', '#cdd1d6', '#e3e6ea')
GH_SNOW_C = ramp('gh_snow_c', '#74818e', '#8c99a6', '#a4b1bd', '#bcc8d2', '#d2dce3', '#e6edf2', '#f5f8fa')
GH_DES_A = ramp('gh_des_a', '#473c26', '#635437', '#806d49', '#9c865d', '#b7a074', '#ceb98f', '#e2d1ae')
GH_DES_B = ramp('gh_des_b', '#362819', '#4f3b25', '#694f33', '#846442', '#9e7b54', '#b8946b', '#cfad85')
GH_DES_C = ramp('gh_des_c', '#333626', '#484d36', '#606648', '#78805c', '#919a72', '#abb48b', '#c4cca6')
DENIM = ramp('denim', '#131d2e', '#1c2b42', '#273c59', '#355073', '#486890', '#6083ad', '#80a2c9')
WORK_TAN = ramp('work_tan', '#382210', '#543419', '#734822', '#94602e', '#b37940', '#cc9458', '#e0af78')
CARBON_BLACK = ramp('carbon_black', '#07080a', '#0f1217', '#191e26', '#252c38', '#343e4e', '#465366', '#5c6b82')
SUKUSUI_NAVY = ramp('sukusui_navy', '#090e1c', '#101830', '#182447', '#223361', '#2f457d', '#425d9e', '#5e7cc2')
KITSUNE_WHITE = ramp('kitsune_white', '#7d7870', '#99938a', '#b5afa6', '#cfc9c0', '#e3ded6', '#f2eee6', '#faf7f2')
KITSUNE_RED = ramp('kitsune_red', '#420c0c', '#691313', '#941b19', '#bf2622', '#e03830', '#f25749', '#ff8070')
SCORCH_CAMO = ramp('scorch_camo', '#1a1410', '#292019', '#3b2e24', '#503e30', '#68513f', '#826751', '#9e8068')
SCORCH_LEAF = ramp('scorch_leaf', '#241812', '#38241b', '#4f3225', '#694231', '#85553f', '#a16a50', '#bd8266')
AI2_ORANGE = ramp('ai2_orange', '#5c2206', '#85330a', '#b3470e', '#db5d14', '#f2781d', '#ff9638', '#ffb86b')
BOILER_STEEL = ramp('boiler_steel', '#16181c', '#24272e', '#353a42', '#494f59', '#606773', '#7a828f', '#98a0ad')
RUST_IRON = ramp('rust_iron', '#26140c', '#3d2013', '#572e1b', '#733e24', '#8f5030', '#ab6541', '#c47e58')
HL_MOSS = ramp('hl_moss', '#1a2418', '#283624', '#394b33', '#4d6345', '#647d5a', '#7e9973', '#9bb590')
HL_PEAT = ramp('hl_peat', '#241e18', '#362d24', '#4a3e32', '#615243', '#7a6856', '#94816d', '#afa08c')
HL_FROST = ramp('hl_frost', '#5a6168', '#707880', '#879099', '#9ea8b2', '#b6c0ca', '#ced7e0', '#e5ecf2')
WOLF_FUR = ramp('wolf_fur', '#1f2226', '#31353b', '#464b54', '#5f6570', '#7b828f', '#9ba3b0', '#c2c8d1')
TIMBER_FUR = ramp('timber_fur', '#1c1713', '#2e251e', '#42362c', '#59493b', '#735f4e', '#8f7864', '#ad9680')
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
.ccGGGGGGGGGGcc.
.bbGggssggggGbb.
.KbGggggggggGb..
.KbGGGGGGGGGGb..
.Kbdccccccccdb..
..bdccccccccdb..
...bccddddccb...
....bbbbbbbb....
................
................
................
""", legend(P.OLIVE, G=BLACK[1], g=ALTYN_GLASS[3], s=ALTYN_GLASS[6], K=BLACK[2]))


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


def ushanka_hat() -> Canvas:
    return art("""
................
................
....bccccccb....
...cddddddddc...
..cFFffeeffFFc..
..FFffeeeeffFF..
..FFfeeeeeffFF..
..FFfddddddffF..
..FFc......cFF..
..FFc......cFF..
..FFf......fFF..
.FFff......ffFF.
.FFf........fFF.
..bb........bb..
................
................
""", legend(USHANKA_CROWN, F=SHEARLING[3], f=SHEARLING[5], e=SHEARLING[6]))


def tactical_cap() -> Canvas:
    return art("""
................
................
................
................
....cccccc......
..cddeeeeddc....
.cdeeePPeeedc...
.cddddPPddddc...
.cddddddddddccc.
.bbccccccccccccb
....bbbbbbbbbbbb
................
................
................
................
................
""", legend(BLACK, P=P.CHARCOAL[4]))


def backwards_cap() -> Canvas:
    return art("""
................
................
................
................
......cccccc....
....cddeeeeddc..
...cdeeekkeeddc.
...cdddkbbkdddc.
.cccddddddddddcc
bccccccccccccbb.
bbbbbbbbbbbb....
................
................
................
................
................
""", legend(P.OLIVE, k=COYOTE[3], b=COYOTE[1]))


def _beret_icon(wool: Ramp, badge: Colour):
    def draw() -> Canvas:
        return art("""
................
................
................
................
......cccccc....
....cdeeeeeedc..
...cdeeefffeedc.
..cddeBdeeeeeedc
..cddBBdddddccbb
..kdddddddddk...
..kkkkkkkkkkk...
................
................
................
................
................
""", legend(wool, k=BLACK[1], B=badge))
    return draw


def _ghillie_hood_icon(a: Ramp, b: Ramp, c: Ramp):
    def draw() -> Canvas:
        return art("""
................
.....cAdAc......
...cAdBfBdAc....
..cBAdedefABc...
..AdBeffffeBAd..
..AdBdc..cdBAd..
..AdBc....cBAd..
..BAd......dAB..
..cAd......dAc..
..cBc......cBc..
...c........c...
................
................
................
................
................
""", legend(a, A=a[4], B=b[3], c=c[2], d=a[2], e=a[5], f=b[5]))
    return draw


def _ghillie_jacket_icon(a: Ramp, b: Ramp, c: Ramp):
    def draw() -> Canvas:
        return art("""
................
...cAd..dAc.....
..cBAddddABc....
.cAdBefffeBAd...
.BAdBefefeBAdB..
.AdB.efefe.BAd..
.cB..dBeBd..Bc..
.c...efefe...c..
.....dBeBd......
....cAdBdAc.....
....BAd.dAB.....
....cA...Ac.....
.....c...c......
................
................
................
""", legend(a, A=a[4], B=b[3], c=c[2], d=a[2], e=a[5], f=b[5]))
    return draw


def _ghillie_pants_icon(a: Ramp, b: Ramp, c: Ramp):
    def draw() -> Canvas:
        return art("""
................
................
....cAdBdAc.....
....BAdedAB.....
....AdBefAd.....
....BAd.dAB.....
....AdB.BAd.....
....BAd.dAB.....
....cAd.dAc.....
....BAd.dAB.....
....cBc.cBc.....
.....c...c......
................
................
................
................
""", legend(a, A=a[4], B=b[3], c=c[2], d=a[2], e=a[5], f=b[5]))
    return draw


def _ghillie_boots_icon(a: Ramp, b: Ramp, c: Ramp):
    def draw() -> Canvas:
        return art("""
................
................
................
................
................
...cAc....cAc...
...BAd....dAB...
...AdB....BAd...
..cAdB....BAd c.
..BAdB....BAdB..
.cBddd....dddBc.
.kdddd....ddddk.
.kkkkk....kkkkk.
................
................
................
""".replace('d c.', 'dc..'), legend(a, A=a[4], B=b[3], c=c[2], d=a[2], k=BLACK[1]))
    return draw


def _armor_repair_kit() -> Canvas:
    """A coyote pouch rolled open: a ballistic patch, a tube of resin and pliers on it."""
    c, k, w = COYOTE, P.IRON, P.CALCITE
    return art("""
................
................
................
..aaaaaaaaaaaa..
.abcccccccccccba
.bccPPPPccRRRcbb
.bccPQQPcRWWRcbb
.bccPQQPccRRccbb
.bccPPPPccRRccbb
.bccccccccccccbb
.bcckkkkkkkkccbb
.bcclllllllkccbb
.bccccccccccccbb
.abbbbbbbbbbbbba
..aaaaaaaaaaaa..
................
""", {'a': c[0], 'b': c[2], 'c': c[4], 'P': BLACK[3], 'Q': BLACK[5], 'R': RED[3], 'W': w[6], 'k': k[2], 'l': k[5]})


def _tactical_pants_icon(body: Ramp, belt: Ramp, pad: Ramp, pocket: Ramp):
    def draw() -> Canvas:
        return art("""
................
...kkkkkkkkkk...
...kddddddddk...
...cddceecddc...
...cddbccbddc...
..BcddddddddcB..
..Bccdd..ddccB..
..Bccdd..ddccB..
...cdPp..pPdc...
...cPPP..PPPc...
...cddd..dddc...
...cddd..dddc...
...cbbb..bbbc...
...abbb..bbba...
................
................
""", legend(body, k=belt[2], B=pocket[4], P=pad[3], p=pad[5]))
    return draw


def _gorka_pants_icon() -> Canvas:
    return art("""
................
...bbbbbbbbbb...
...bddddddddb...
...cddddddddc...
...cddbccbddc...
..Pccdd..ddcPP..
..Pccdd..ddccP..
...ccdd..ddcc...
...PPPP..PPPP...
...PQQP..PQQP...
...PPPP..PPPP...
...cddd..dddc...
...PPPP..PPPP...
...aaaa..aaaa...
................
................
""", legend(KHAKI, P=P.OLIVE[2], Q=P.OLIVE[4]))


def _tactical_jeans_icon() -> Canvas:
    return art("""
................
...kkkkkkkkkk...
...kdddMMdddk...
...cddceecddc...
...cdddccdddc...
...cddd..dddc...
...cddd..dddc...
...cddd..dddc...
...kkkk..kkkk...
...kPPk..kPPk...
...cddd..dddc...
...cddd..dddc...
...cbbb..bbbc...
...abbb..bbba...
................
................
""", legend(DENIM, k=BLACK[2], M=BRASS[4], P=BLACK[4]))


def _tracksuit_pants_icon() -> Canvas:
    return art("""
................
...bbbbwWbbbb...
...bddddddddb...
...WddbccbddW...
...WddbccbddW...
...Wddd..dddW...
...wddd..dddw...
...Wddd..dddW...
...Wddd..dddW...
...wddd..dddw...
...Wddd..dddW...
...Wbbb..bbbW...
...wbbb..bbbw...
...abbb..bbba...
................
................
""", legend(BLACK, w=OFFWHITE[4], W=OFFWHITE[6]))


def _tall_boot_icon(upper: Ramp, vamp: Ramp, sole: Ramp):
    def draw() -> Canvas:
        return art("""
................
....bccc........
....bllcc.......
....bccc........
....bllcc.......
....bcccc.......
....bllcc.......
....bccdd.......
....bcddddc.....
....bdddddddc...
...bVVVVVVVVVc..
...bVVVVVVVVVc..
...ssssssssss...
...skkskkskks...
................
................
""", legend(upper, l=P.IRON[4], V=vamp[3], s=sole[1], k=sole[0]))
    return draw


def _mid_boot_icon(upper: Ramp, rib: Ramp, sole: Ramp):
    def draw() -> Canvas:
        return art("""
................
................
................
....bcccc.......
....bllcc.......
....bRcRc.......
....bllcdc......
....bRRdddc.....
....bcdddddddc..
...bddVVVVVVVc..
...bddddVVVVVc..
...ssssssssss...
...skkskkskks...
................
................
................
""", legend(upper, l=upper[5], R=rib[2], V=upper[4], s=sole[1], k=sole[0]))
    return draw


def _sneaker_icon() -> Canvas:
    return art("""
................
................
................
................
................
....bb..........
...bccbb..c.....
...bddllbcdc....
...bdwddldddcc..
...bddwdddddddc.
...bdddwddddddW.
...WWWWWWWWWWWw.
...wkkwkkwkkwkk.
................
................
................
""", legend(BLACK, l=OFFWHITE[5], w=OFFWHITE[4], W=OFFWHITE[6], k=BLACK[2]))


def _black_fox_helmet_icon() -> Canvas:
    return art("""
................
................
.....cccccc.....
...cddGGGGddc...
..cdGGGGGGGGdc..
..cGGGGGGGGGGc..
.Rcbbbbbbbbbbdc.
.bcbbbbkkbbdddc.
.bcbbbbbbccddcb.
..bcddddddccdb..
...kb......bk...
....k......k....
.....kkkkkk.....
................
................
................
""", legend(BLACK, G=CARBON_BLACK[4], R=KITSUNE_RED[4], k=CARBON_BLACK[2]))


def _black_fox_armor_icon() -> Canvas:
    return art("""
................
..bbb......bbb..
.bbGGb....bGGbb.
.bGGGGbbbbGGGGb.
bbGGGccccccGGGbb
bGGGcdddddddcGGb
bGGbcddMMdddcGGb
.bbbcdddddddcbb.
...bcdddddddc...
...bcddccdddc...
...bcdddddddc...
....bcccccccb...
.....bbbbbbb....
......bbbbb.....
.......bbb......
................
""", legend(BLACK, G=CARBON_BLACK[4], M=P.IRON[4]))


def _kirara_helmet_icon() -> Canvas:
    return art("""
................
.....cccccc.....
...cddddddddc...
..cdeeeeeeeedc..
..cdccccccccdc..
.ccddddddddddcc.
.bbddccccccddbb.
.bbdcGGGGGGcdbb.
.bbWWddWWddWWbb.
.bbcdddWWdddcbb.
..bWWdWddWdWWb..
...bccccccccb...
....bbbbbbbb....
................
................
................
""", legend(BLACK, G=BLACK[0], W=OFFWHITE[6]))


def _kirara_armor_icon() -> Canvas:
    return art("""
................
...bb......bb...
...bcc....ccb...
..bbccbbbbccbb..
..bcddddddddcb..
..bcddWWWWddcb..
..bcddWkkWddcb..
..bcddddddddcb..
...bcddddddcb...
...bcddccddcb...
...bcddddddcb...
....bccccccb....
.....bbbbbb.....
................
................
................
""", legend(DESERT, c=COYOTE[3], W=OFFWHITE[5], k=BLACK[1]))


def _red_phosphorus_6b23_icon() -> Canvas:
    return art("""
................
...bb......bb...
..bcbb....bbcb..
..bcccbbbbcccb..
..bcdddRRAAdcb..
..bddRRdRAAdcb..
..bdRRddddddcb..
..bRRdddddddcb..
..bccddddddccb..
...bcddddddcb...
...bcddddddcb...
....bccccccb....
.....bbbbbb.....
................
................
................
""", legend(SCORCH_CAMO, R=KITSUNE_RED[4], A=AI2_ORANGE[5]))


def _juggernaut_plate_helmet_icon() -> Canvas:
    return art("""
.......rr.......
......rMMr......
....cccccccc....
...cGGGGGGGGc...
...cGkkkkkkGc...
..bcGGffffGGcb..
..bcGGGGGGGGcb..
..bckkkkckkkkb..
..bckkkkckkkkb..
..bcddddddddcb..
..bccccccccccb..
...bbbbbbbbbb...
................
................
................
................
""", legend(BOILER_STEEL, G=FORTRESS[3], r=RUST_IRON[4], M=BOILER_STEEL[5], k=BLACK[0]))


def _juggernaut_plate_armor_icon() -> Canvas:
    return art("""
......rMMr......
..bbb.r..r.bbb..
.brrbbccccbbrrb.
.bGGbcAAAAcbGGb.
bbGGbcGGGGcbGGbb
bGGbbcGGGGcbbGGb
bMMbbcAAAAcbbMMb
bAAbbcMMMMcbbAAb
brrbbcMMMMcbbrrb
.bb..cAAAAc..bb.
.....crrrrc.....
.....bbbbbb.....
.....brrrrb.....
......bbbb......
................
................
""", legend(BOILER_STEEL, G=FORTRESS[3], A=AI2_ORANGE[4], r=RUST_IRON[3], M=COYOTE[4]))


def _juggernaut_plate_pants_icon() -> Canvas:
    return art("""
................
...bbbbbbbbbb...
...bAAAAAAAAb...
...bccbccbccb...
...bcdd..ddcb...
..Mbcdd..ddcbM..
..MbcGG..GGcbM..
...bcGG..GGcb...
...bcAA..AAcb...
...bccc..cccb...
...bccc..cccb...
...brrr..rrrb...
...abbb..bbba...
................
................
................
""", legend(BOILER_STEEL, A=AI2_ORANGE[4], G=FORTRESS[3], M=BOILER_STEEL[5], r=RUST_IRON[3]))


def _juggernaut_plate_boots_icon() -> Canvas:
    return art("""
................
....bccc........
....bAAcc.......
....bccc........
....bAAcc.......
....bcccc.......
....bcccc.......
....bccdd.......
....bcrrrrdc....
....bccccccdc...
...brrrrrrrrc...
...brrrrrrrrc...
...kkkkkkkkkk...
...kbbkbbkbbk...
................
................
""", legend(BOILER_STEEL, A=AI2_ORANGE[4], r=RUST_IRON[3], k=BLACK[1]))


SNIPER_BIOMES = {
    None: (GH_WOOD_A, GH_WOOD_B, GH_WOOD_C, HL_PEAT, FORTRESS, TIMBER_FUR, P.LEATHER, GH_WOOD_B[5], 'snw'),
    'desert': (GH_DES_A, GH_DES_B, GH_DES_C, COYOTE, DESERT, SHEARLING, WORK_TAN, GH_DES_C[5], 'snd'),
    'snow': (GH_SNOW_A, GH_SNOW_B, GH_SNOW_C, HL_FROST, WOLF_FUR, WOLF_FUR, P.LEATHER, GH_SNOW_A[6], 'sns'),
}


def _sniper_hood_icon(pattern: str | None = None):
    a, b, _, _, _, _, _, accent, _ = SNIPER_BIOMES[pattern]
    body = b if pattern == 'snow' else a

    def draw() -> Canvas:
        return art("""
................
.....cWWdcc.....
...cdWddddWWc...
..cdWdddddWddc..
..cdddddddddddc.
.WcdWAAAAAAWddc.
.bcddAAkkAAddcb.
.bcddddddddddcb.
..bcdd....ddcb..
...bc......cb...
...bW......Wb...
................
................
................
................
................
""", legend(body, W=accent, A=AI2_ORANGE[5], k=BLACK[1]))
    return draw


def _sniper_cloak_icon(pattern: str | None = None):
    _, _, _, vest_r, _, fur_r, _, accent, _ = SNIPER_BIOMES[pattern]

    def draw() -> Canvas:
        return art("""
................
..FFF......ccc..
.FFFFb....bccWc.
.FFFbbccccbWcWc.
bFFWbdRddRdcWWcb
bFFWbdddRdddcWcb
.FFbcdRddRddcbb.
.bWbcdddddddcWb.
...bcdddddddc...
...Wcdddddddc...
...Wcddccdddc...
....WccccccW....
.....bbbbbb.....
................
................
................
""", legend(vest_r, F=fur_r[4], W=accent, R=KITSUNE_RED[4]))
    return draw


def _sniper_pants_icon(pattern: str | None = None):
    a, b, _, _, _, _, leather_r, accent, _ = SNIPER_BIOMES[pattern]
    pants_r = b if pattern == 'snow' else a

    def draw() -> Canvas:
        return art("""
................
...llllllllll...
...lWddMMddWl...
...cddceecddc...
...cdddccdddc...
..Wcddd..dddcW..
..Wcddd..dddcW..
...cddd..dddc...
...llll..llll...
...lMll..llMl...
...llll..llll...
...llll..llll...
...kllk..kllk...
...akkk..kkka...
................
................
""", legend(pants_r, W=accent, l=leather_r[3], k=leather_r[1], M=BRASS[4]))
    return draw


def _nikita_skull_mask_icon() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bcWWWWWWWWcb..
..bWWWWWWWWWWb..
..bWWkkWWkkWWb..
..bWWkkWWkkWWb..
..bWWWWkkWWWWb..
...bWWWWWWWWb...
...bWkWkWkWkb...
...bWWWWWWWWb...
....bWWkkWWb....
....bccccccb....
................
................
................
""", legend(CARBON_BLACK, W=KITSUNE_WHITE[5], k=CARBON_BLACK[0]))


def _nikita_assault_carrier_icon() -> Canvas:
    return art("""
.............k..
...yy......yyk..
...yy......yyk..
..byyccccccyyb..
..bybWWWWWWbyb..
..bbcWkWWkWcbb..
..bbcWWWWWWcbb..
..bbcddddddcbb..
..ybcddddddcb...
..ybcbbbbbbcb...
...bccccccccb...
....bbbbbbbb....
................
................
................
................
""", legend(CARBON_BLACK, y=COYOTE[4], W=KITSUNE_WHITE[5], k=BLACK[2]))


def _vyacheslav_bandana_icon() -> Canvas:
    return art("""
................
................
...cccccccccb...
..cddddddddddcb.
..cdbbbbbbbdccb.
..ccddddddccbbk.
..bbbbbbbbbb..k.
................
......kkkk......
....kkppppppA...
...kpppppppAA...
....pppppppp....
................
................
................
................
""", legend(FORTRESS, p=RUST_IRON[4], A=AI2_ORANGE[5], k=BLACK[1]))


def _vyacheslav_grenadier_armor_icon() -> Canvas:
    return art("""
................
..bbbb....bbbb..
.bbcccbbbbcccbb.
bbbccddddddccbb.
bbcccdGGGGdcccbb
bbcccGGGGGGcccbb
..cccGGGGGGccc..
..cccddddddccc..
..cccGGGGGGccc..
..bbccGGGGccbb..
...bbbbddbbbb...
....bbbbbbbb....
....bccccccb....
.....bbbbbb.....
................
................
""", legend(FORTRESS, G=BRASS[5]))


def _anton_recon_boonie_icon() -> Canvas:
    return art("""
................
................
.....cddddc.....
....cdeeeedc....
...ccddddddcM...
...cbbbbbbbbc...
.bbbccccccccbbb.
beeeccccccccceeb
.bbbb..kk..bbbb.
.......kk.......
........kk......
................
................
................
................
................
""", legend(MC_TAN, k=BLACK[2], M=HL_MOSS[4]))


def _anton_recon_carrier_icon() -> Canvas:
    return art("""
..k..........k..
..k..........k..
..k.bb....bb.k..
..kMMcbbbbckMM..
..MMddddddddMM..
..bddddddSSddb..
..bddddddSSddb..
..bddddddSSddb..
..bccccccccccb..
...bbbbbbbbbb...
...bccccccccb...
....bbbbbbbb....
................
................
................
................
""", legend(MC_TAN, M=HL_MOSS[4], S=BLACK[3], k=BLACK[1]))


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
    ushanka_hat,
    tactical_cap,
    backwards_cap,
    _make_icon(_beret_icon(VDV_BLUE, BRASS[5]), 'blue_beret'),
    _make_icon(_beret_icon(BERET_RED, BRASS[5]), 'red_beret'),
    _make_icon(_ghillie_hood_icon(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C), 'ghillie_hood'),
    _make_icon(_ghillie_hood_icon(GH_DES_A, GH_DES_B, GH_DES_C), 'ghillie_hood_desert'),
    _make_icon(_ghillie_hood_icon(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C), 'ghillie_hood_snow'),
    _make_icon(_ghillie_jacket_icon(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C), 'ghillie_jacket'),
    _make_icon(_ghillie_jacket_icon(GH_DES_A, GH_DES_B, GH_DES_C), 'ghillie_jacket_desert'),
    _make_icon(_ghillie_jacket_icon(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C), 'ghillie_jacket_snow'),
    _make_icon(_ghillie_pants_icon(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C), 'ghillie_pants'),
    _make_icon(_ghillie_pants_icon(GH_DES_A, GH_DES_B, GH_DES_C), 'ghillie_pants_desert'),
    _make_icon(_ghillie_pants_icon(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C), 'ghillie_pants_snow'),
    _make_icon(_ghillie_boots_icon(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C), 'ghillie_boots'),
    _make_icon(_ghillie_boots_icon(GH_DES_A, GH_DES_B, GH_DES_C), 'ghillie_boots_desert'),
    _make_icon(_ghillie_boots_icon(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C), 'ghillie_boots_snow'),
    _make_icon(_armor_repair_kit, 'armor_repair_kit'),
    _make_icon(_tactical_pants_icon(BLACK, BLACK, BLACK, BLACK), 'combat_pants_black'),
    _make_icon(_tactical_pants_icon(MC_TAN, COYOTE, COYOTE, MC_TAN), 'combat_pants_tan'),
    _make_icon(_tactical_pants_icon(EMR, BLACK, FORTRESS, EMR), 'combat_pants_emr'),
    _make_icon(_tactical_pants_icon(P.NAVY, BLACK, BLACK, P.NAVY), 'police_pants_navy'),
    _make_icon(_gorka_pants_icon, 'gorka_pants'),
    _make_icon(_tactical_jeans_icon, 'tactical_jeans'),
    _make_icon(_tracksuit_pants_icon, 'tracksuit_pants'),
    _make_icon(_tall_boot_icon(BLACK, BLACK, BLACK), 'combat_boots_black'),
    _make_icon(_mid_boot_icon(COYOTE, DESERT, BLACK), 'combat_boots_tan'),
    _make_icon(_tall_boot_icon(P.OLIVE, BLACK, BLACK), 'jungle_boots'),
    _make_icon(_mid_boot_icon(WORK_TAN, P.LEATHER, P.LEATHER), 'work_boots'),
    _make_icon(_sneaker_icon, 'tactical_sneakers'),
    _make_icon(_black_fox_helmet_icon, 'black_fox_helmet'),
    _make_icon(_black_fox_armor_icon, 'black_fox_armor'),
    _make_icon(_kirara_helmet_icon, 'kirara_helmet'),
    _make_icon(_kirara_armor_icon, 'kirara_armor'),
    _make_icon(_red_phosphorus_6b23_icon, 'red_phosphorus_6b23'),
    _make_icon(_juggernaut_plate_helmet_icon, 'juggernaut_plate_helmet'),
    _make_icon(_juggernaut_plate_armor_icon, 'juggernaut_plate_armor'),
    _make_icon(_sniper_hood_icon(), 'sniper_hood'),
    _make_icon(_sniper_hood_icon('desert'), 'sniper_hood_desert'),
    _make_icon(_sniper_hood_icon('snow'), 'sniper_hood_snow'),
    _make_icon(_sniper_cloak_icon(), 'sniper_cloak'),
    _make_icon(_sniper_cloak_icon('desert'), 'sniper_cloak_desert'),
    _make_icon(_sniper_cloak_icon('snow'), 'sniper_cloak_snow'),
    _make_icon(_juggernaut_plate_pants_icon, 'juggernaut_plate_pants'),
    _make_icon(_juggernaut_plate_boots_icon, 'juggernaut_plate_boots'),
    _make_icon(_sniper_pants_icon(), 'sniper_pants'),
    _make_icon(_sniper_pants_icon('desert'), 'sniper_pants_desert'),
    _make_icon(_sniper_pants_icon('snow'), 'sniper_pants_snow'),
    _make_icon(_nikita_skull_mask_icon, 'nikita_skull_mask'),
    _make_icon(_nikita_assault_carrier_icon, 'nikita_assault_carrier'),
    _make_icon(_vyacheslav_bandana_icon, 'vyacheslav_bandana'),
    _make_icon(_vyacheslav_grenadier_armor_icon, 'vyacheslav_grenadier_armor'),
    _make_icon(_anton_recon_boonie_icon, 'anton_recon_boonie'),
    _make_icon(_anton_recon_carrier_icon, 'anton_recon_carrier'),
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


def fur_paint(r: Ramp, seed: str, base: int = 4):
    """Dense mottled shearling fleece texture for Ushanka flaps."""
    def paint(tx: Texel) -> Colour:
        n1 = h01('fur', seed, tx.face, tx.i, tx.j)
        n2 = h01('fur2', seed, tx.face, tx.i // 2, tx.j // 2)
        idx = base + (tx.face == 'DOWN') - (tx.face == 'UP')
        if n1 < 0.22:
            idx -= 2
        elif n1 < 0.45:
            idx -= 1
        elif n1 > 0.80:
            idx += 1
        if n2 > 0.72:
            idx += 1
        elif n2 < 0.25:
            idx -= 1
        return r[max(0, min(len(r.hexes) - 1, idx))]
    return paint


def ghillie_paint(a: Ramp, b: Ramp, c: Ramp, seed: str, *, fringe_bottom: int = 0):
    """Layered shaggy ghillie foliage/burlap strands with optional ragged cutout grass fringe at bottom."""
    def paint(tx: Texel) -> Colour | None:
        if fringe_bottom > 0 and tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST'):
            dist_bot = tx.h - 1 - tx.j
            if dist_bot < fringe_bottom:
                strand = h01('fringe', seed, tx.face, tx.i, round(tx.x), round(tx.z))
                cut = (fringe_bottom - dist_bot) / (fringe_bottom + 0.65)
                if strand < cut:
                    return None
        elif fringe_bottom > 0 and tx.face == 'UP':
            return None
        col = h01('gcol', seed, tx.face, tx.i, int(tx.up // 3))
        fine = h01('gfine', seed, tx.face, tx.i, tx.j)
        clump = h01('gclump', seed, int(tx.x // 2), int(tx.up // 2), int(tx.z // 2))
        if clump < 0.30 or col < 0.24:
            r = b
        elif clump > 0.72 or col > 0.76:
            r = c
        else:
            r = a
        idx = 3 + (tx.face == 'DOWN') - (tx.face == 'UP')
        if fine < 0.24:
            idx -= 2
        elif fine < 0.48:
            idx -= 1
        elif fine > 0.82:
            idx += 2
        elif fine > 0.62:
            idx += 1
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

KIRARA_ROWS = (
    '.................',
    '..####....#####..',
    '...#.............',
    '.######..#######.',
    '....#.........#..',
    '....#........#...',
    '.....#.....##....',
    '.................',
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
             front_up: float = -11.5, back_up: float = -10.5, z_plate: float = 6.0,
             back: bool = True) -> None:
    """Adds a crisp 4x-resolution placard slightly proud of front (and optionally back) ballistic plates."""
    placard = m.group('placard', parent=body)
    w, h = len(rows[0]), len(rows)
    half_w = w / 2.0
    painter = placard_face(bg, ink, rows)
    m.box(placard, (-half_w, half_w), (2 * front_up, 2 * front_up + h), (-2 * z_plate - 0.6, -2 * z_plate + 0.4),
          painter, faces=('NORTH',), share='placard')
    if back:
        m.box(placard, (-half_w, half_w), (2 * back_up, 2 * back_up + h), (2 * z_plate - 0.4, 2 * z_plate + 0.6),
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

    # A little wider than the straps of the rigs worn over it, or their sides would lie in one plane.
    _box(m, body, (x_in, x_out), (up_lo, up_hi), (-z_span, z_span), strap, both=True, grow=(0.3, 0.04, 0.04))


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
    m.box(placard, (-half_w, half_w), (24.0, 31.0), (-20.7, -19.7), painter, faces=('NORTH',), share='placard')
    m.box(placard, (-half_w, half_w), (21.0, 28.0), (19.7, 20.7), painter, faces=('SOUTH',), share='placard')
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
    m.box(head, (9.12, 10.12), (0.6, 11.4), (-10.8, -4.8), wing_paint, both=True)
    m.box(head, (10.16, 11.16), (10.3, 12.2), (-11.06, -3.06), hinge_paint, both=True)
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
    """Altyn titanium assault helmet: rounded olive shell, wrap-around shield, left comms box & protruding armoured glass block."""
    m = Model()
    head = m.group('head_shell')
    sh = fabric(P.OLIVE, 'altyn', 3)
    shield = plate_face(P.OLIVE, 'altyn_fs', 4, trim=FORTRESS[1])
    wing = plate_face(P.OLIVE, 'altyn_cw', 4, trim=FORTRESS[1])
    _helmet_shell(m, head, sh, up_brow=11.5, up_nape=2.0, up_ear=2.0, ear_d=16, flare_ear=True)
    # Extended wrap-around cheek wings, hinges, and left comms box
    m.box(head, (9.12, 10.12), (0.6, 11.4), (-10.8, -4.8), wing, both=True)
    m.box(head, (10.16, 11.16), (10.3, 12.2), (-11.06, -3.06), metal_trim(P.IRON, 2), both=True)
    m.box(head, (11.06, 12.06), (4.5, 8.5), (0.5, 4.5), fabric(BLACK, 'altyn_rad', 2),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))
    # Continuous olive titanium face shield base
    m.box(head, (-10, 10), (0.3, 13.4), (-11.3, -10.3), shield)
    # Signature thick protruding matte-black armoured glass housing (+2 fine units = 1 vanilla px proud of shield)
    bezel_p = fabric(BLACK, 'altyn_bz', 2)
    m.box(head, (-8, 8), (9.0, 10.2), (-13.3, -11.3), bezel_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(head, (-8, 8), (4.6, 5.8), (-13.3, -11.3), bezel_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(head, (7, 8), (5.8, 9.0), (-13.3, -11.3), bezel_p, faces=('WEST', 'NORTH', 'EAST'), both=True)

    # Thick smoked polycarbonate armoured glass pane recessed inside the protruding bezel with specular glare
    def glass_paint(tx: Texel) -> Colour:
        if tx.j == 0:
            return ALTYN_GLASS[0]
        if tx.i in (0, tx.w - 1):
            return ALTYN_GLASS[1]
        diag = tx.i - tx.j * 2
        if diag in (3, 4):
            return ALTYN_GLASS[6]
        if diag in (2, 5, 9):
            return ALTYN_GLASS[5]
        if tx.j == tx.h - 1:
            return ALTYN_GLASS[4]
        return ALTYN_GLASS[2 if tx.j == 1 else 3]

    m.box(head, (-7, 7), (5.8, 9.0), (-12.7, -11.7), glass_paint, faces=('NORTH',))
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
    _box(m, body, (-9, 9), (-17, -15), (-5, 5), strap_p, grow=(0.24, 0.2, 0.24))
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
    m.box(body, (-3, 3), (-5, -3), (5.7, 6.7), fabric(COYOTE, 'pc_drag', 2),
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


# --- Tactical & Tribute Headwear (5 models, zero ballistic protection) ------------------------------------------------

def model_ushanka_hat() -> Model:
    """Soviet-style Ushanka earflap winter hat: dark leather crown, thick shearling brow flap, flared hanging earflaps."""
    m = Model()
    head = m.group('head_shell')
    fur = fur_paint(SHEARLING, 'ush_f', 4)

    def crown_p(tx: Texel) -> Colour:
        if tx.face == 'DOWN' and (abs(tx.x) < 0.6 or abs(tx.z) < 0.6):
            return USHANKA_CROWN[1]
        return fabric(USHANKA_CROWN, 'ush_c', 3)(tx)

    # Leather crown clearing player outer hair (+0.06 beyond 10)
    _box(m, head, (-10, 10), (11.2, 17.6), (-10, 10), crown_p, grow=0.06)
    m.box(head, (-9, 9), (17.66, 18.8), (-9, 9), crown_p, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    # Small stitched leather side buttons on crown
    m.box(head, (10.06, 11.06), (13.6, 15.0), (-1, 1), fabric(USHANKA_CROWN, 'ush_bt', 1),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    # Thick upturned shearling front visor flap
    m.box(head, (-10, 10), (10.8, 17.0), (-12.2, -10.2), fur)
    # Rear nape shearling collar
    m.box(head, (-10, 10), (6.2, 11.14), (9.06, 11.06), fur, faces=('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH'))

    # Upper hanging earflaps with dark leather outer patch + shearling trim & lining
    def ear_upper(tx: Texel) -> Colour:
        if tx.face in ('WEST', 'EAST') and 3 <= tx.i <= tx.w - 3 and 1 <= tx.j <= tx.h - 3:
            return fabric(USHANKA_CROWN, 'ush_ep', 2)(tx)
        return fur(tx)

    m.box(head, (9.06, 11.06), (5.5, 11.14), (-3.5, 8.5), ear_upper,
          faces=('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH'), both=True)
    # Flared lower earflap tips hanging past the jaw like the classic Ushanka silhouette
    for sign, x0, x1 in ((1, 9.2, 11.2), (-1, -11.2, -9.2)):
        flap = m.child(head, (sign * 10.2, -5.8, 2.0), (0, 0, -sign * 0.30))
        m.box(flap, (x0, x1), (-1.8, 5.8), (-3.3, 6.7), fur)
    return m


def _baseball_cap(crown_ramp: Ramp, brim_ramp: Ramp, patch_ramp: Ramp, seed: str, *, backwards: bool) -> Model:
    m = Model()
    head = m.group('head_shell')

    def crown_p(tx: Texel) -> Colour | None:
        if backwards and tx.face == 'NORTH' and abs(tx.x) < 3.0 and tx.up < 14.8:
            return None
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and abs(tx.x) < 0.6:
            return crown_ramp[1]
        return fabric(crown_ramp, seed + '_c', 3)(tx)

    _box(m, head, (-10, 10), (12.2, 17.4), (-10, 10), crown_p, grow=0.06)
    m.box(head, (-8, 8), (17.46, 18.46), (-8, 8), crown_p, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(head, (-1, 1), (18.46, 19.0), (-1, 1), fabric(brim_ramp, seed + '_btn', 2),
          faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))

    brim_p = fabric(brim_ramp, seed + '_br', 3)
    patch_p = fabric(patch_ramp, seed + '_pt', 3)
    strap_p = fabric(brim_ramp, seed + '_st', 2)

    if not backwards:
        # Forward morale Velcro patch + slightly downward-pitched front curved bill + rear strap buckle
        m.box(head, (-3, 3), (13.6, 16.2), (-11.06, -10.06), patch_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
        m.box(head, (-4, 4), (12.4, 13.8), (10.06, 11.06), strap_p, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
        brim = m.child(head, (0, -12.4, -10.0), (0.12, 0, 0))
        m.box(brim, (-9, 9), (11.6, 12.6), (-16.2, -10.2), brim_p)
        m.box(brim, (-7, 7), (11.6, 12.6), (-17.2, -16.2), brim_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    else:
        # Backwards: snapback cutout arch + adjustment strap over brow, Velcro patch on left temple, curved bill over nape
        m.box(head, (-4, 4), (12.2, 13.4), (-11.06, -10.06), strap_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
        m.box(head, (10.06, 11.06), (13.6, 16.0), (-2, 2), patch_p, faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))
        brim = m.child(head, (0, -12.4, 10.0), (-0.14, 0, 0))
        m.box(brim, (-9, 9), (11.6, 12.6), (10.2, 16.2), brim_p)
        m.box(brim, (-7, 7), (11.6, 12.6), (16.2, 17.2), brim_p, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    return m


def model_tactical_cap() -> Model:
    return _baseball_cap(BLACK, BLACK, P.CHARCOAL, 'cap_f', backwards=False)


def model_backwards_cap() -> Model:
    return _baseball_cap(P.OLIVE, COYOTE, BLACK, 'cap_b', backwards=True)


def _beret_model(wool: Ramp, seed: str, badge_ramp: Ramp) -> Model:
    """Military wool beret with leather sweatband, rear tie ribbons, asymmetrically slouched crown & left-brow crest."""
    m = Model()
    head = m.group('head_shell')
    band = fabric(BLACK, seed + '_bd', 2)
    cloth = fabric(wool, seed + '_wl', 4)
    _box(m, head, (-10, 10), (12.0, 13.4), (-10, 10), band, grow=0.06)

    def ribbons(tx: Texel) -> Colour | None:
        if tx.face in ('NORTH', 'SOUTH') and tx.i in (1, 2):
            return None
        return band(tx)

    m.box(head, (-2, 2), (10.0, 11.94), (10.06, 11.06), ribbons, faces=('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    # Sculpted asymmetrically slouched beret crown overhanging the wearer's right side (-x) with stiffened left brow (+x)
    top = m.child(head, (0, -13.8, 0), (-0.06, 0, 0.22))
    _box(m, top, (-11, 8), (13.6, 17.0), (-10, 10), cloth, grow=(0, 0, 0.4))      # it hangs over the band all round
    m.box(top, (-10, 6), (17.0, 18.6), (-9, 9), cloth, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(top, (-12, -11), (10.6, 16.4), (-8, 8), cloth, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'SOUTH'))
    # Metallic flash / cockade badge on left front brow
    m.box(top, (2, 6), (14.2, 16.4), (-11.0, -10.0), metal_trim(badge_ramp, 5),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    return m


def model_blue_beret() -> Model:
    return _beret_model(VDV_BLUE, 'bber', BRASS)


def model_red_beret() -> Model:
    return _beret_model(BERET_RED, 'rber', BRASS)


# --- Full 4-Piece Ghillie Suits (Woodland / Snow / Desert, walking-bush silhouette) -----------------------------------

def _ghillie_hood(a: Ramp, b: Ramp, c: Ramp, seed: str) -> Model:
    m = Model()
    head = m.group('head_shell')
    solid = ghillie_paint(a, b, c, seed + '_hb')
    fringe2 = ghillie_paint(a, b, c, seed + '_hf2', fringe_bottom=2)
    fringe3 = ghillie_paint(a, b, c, seed + '_hf3', fringe_bottom=3)
    # Inner burlap hood clearing player outer hair layer
    _box(m, head, (-10, 10), (10.8, 18.0), (-10, 10), solid, grow=0.06)
    m.box(head, (-10, 10), (1.0, 10.74), (9.06, 10.06), solid, faces=('UP', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(head, (9.06, 10.06), (2.2, 10.74), (-5.94, 9.06), solid, faces=('UP', 'WEST', 'NORTH', 'EAST'), both=True)
    # Ragged sniper brow overhang framing the eyes + asymmetrical stacked moss mounds breaking up the cube silhouette
    m.box(head, (-10, 10), (8.4, 13.8), (-11.6, -10.6), fringe3)
    m.box(head, (-3, 8), (18.06, 20.6), (-5, 7), solid, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(head, (-9, 2), (18.06, 19.8), (-8, 4), solid, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(head, (-5, 4), (20.66, 22.0), (-3, 5), solid)
    # Asymmetrical bushy side foliage clusters
    m.box(head, (10.12, 12.12), (4.2, 15.8), (-5, 8), fringe2)
    m.box(head, (-12.12, -10.12), (3.4, 15.2), (-6, 7), fringe2)
    # Rear draped sniper foliage capelet flowing smoothly toward jacket shoulders (clears both ±10 cowl and ±9 outer hair)
    drape = m.child(head, (0, -6.0, 10.2), (0.20, 0, 0))
    m.box(drape, (-8, 8), (-1.5, 12.5), (10.2, 12.2), fringe3)
    return m


def _ghillie_jacket(a: Ramp, b: Ramp, c: Ramp, seed: str) -> Model:
    m = Model()
    body = m.group('body_shell')
    solid = ghillie_paint(a, b, c, seed + '_jb')
    fringe2 = ghillie_paint(a, b, c, seed + '_jf2', fringe_bottom=2)
    fringe3 = ghillie_paint(a, b, c, seed + '_jf3', fringe_bottom=3)
    # Base burlap tunic (ends at -22 so pants waist skirt layers cleanly without overlap)
    m.box(body, (-9, 9), (-22.0, 0.0), (-5, 5), solid)
    # Hunched sniper shoulder yoke & multi-tier back bush hump (grow=0.14 clears hood inner x=±9.06)
    _box(m, body, (-9, 9), (-4.0, 2.2), (-6, 6), solid, grow=0.14)
    m.box(body, (-9, 9), (-15.0, 2.0), (6.20, 9.20), fringe2, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(body, (-8, 8), (-23.5, -11.5), (5.20, 7.20), fringe3)
    # Staggered ragged chest foliage clusters + side ribcage tufts
    m.box(body, (1, 9), (-18.5, -3.5), (-7.16, -5.16), fringe3)
    m.box(body, (-9, -1), (-19.8, -4.5), (-7.16, -5.16), fringe3)
    m.box(body, (-5, 5), (-14.5, -4.2), (-8.22, -7.22), fringe2)
    m.box(body, (9.12, 11.12), (-20.0, -5.0), (-4, 4), fringe2, both=True)
    # Full shaggy bush sleeves on left_arm (mirrored to right_arm), offset cleanly from torso planes
    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-17.6, 4.5), (-5, 5), fringe2, grow=0.06)
    _box(m, la, (-2, 8), (0.2, 6.4), (-6, 6), fringe2, grow=0.22)
    m.box(la, (7.16, 9.16), (-11.0, 1.0), (-4, 4), fringe3)
    m.box(la, (6.16, 8.16), (-17.5, -8.5), (-3.8, 4.2), fringe3)
    m.box(la, (-0.5, 6.5), (-16.0, -2.0), (5.18, 7.18), fringe2)
    m.mirrored(la, lambda _: 'right_arm_shell')
    return m


def _ghillie_pants(a: Ramp, b: Ramp, c: Ramp, seed: str) -> Model:
    m = Model()
    body = m.group('body_shell')
    solid = ghillie_paint(a, b, c, seed + '_pb')
    fringe3 = ghillie_paint(a, b, c, seed + '_pf3', fringe_bottom=3)
    # Ragged waist & hip grass skirt bridging jacket hem to thighs
    _box(m, body, (-10, 10), (-25.5, -19.0), (-6, 6), fringe3, grow=0.10)
    # Shaggy leg wraps + chunky knee/thigh/calf bush tufts (inner x=-3.7 leaves 0.10 vanilla gap between legs)
    ll = m.group('left_leg_shell')
    _box(m, ll, (-3.7, 5.3), (-18.5, 0.0), (-5, 5), solid, grow=(0.0, 0.04, 0.04))
    m.box(ll, (5.40, 7.40), (-12.5, -1.5), (-4, 4), fringe3)
    m.box(ll, (-3.6, 4.4), (-16.5, -6.5), (-7.12, -5.12), fringe3)
    m.box(ll, (-3.6, 4.4), (-18.0, -4.0), (5.12, 7.12), fringe3)
    m.mirrored(ll, lambda _: 'right_leg_shell')
    return m


def _ghillie_boots(a: Ramp, b: Ramp, c: Ramp, seed: str) -> Model:
    m = Model()
    ll = m.group('left_leg_shell')
    fringe2 = ghillie_paint(a, b, c, seed + '_bf2', fringe_bottom=2)

    def boot_base(tx: Texel) -> Colour | None:
        if tx.face == 'UP' or (tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j >= tx.h - 2):
            return fabric(BLACK, seed + '_sole', 2)(tx)
        return ghillie_paint(a, b, c, seed + '_bb')(tx)

    # Boot shell proud of pants (+0.14 vs +0.04 on y/z, x offset to clear both opposite boot and pants tufts)
    _box(m, ll, (-3.7, 5.3), (-24.5, -15.5), (-5, 5), boot_base, grow=(0.02, 0.14, 0.14))
    m.box(ll, (-3.4, 4.6), (-22.5, -14.0), (-7.24, -5.24), fringe2)
    m.box(ll, (5.50, 7.50), (-23.0, -14.5), (-4, 4), fringe2)
    m.box(ll, (-3.4, 4.6), (-23.0, -15.0), (5.24, 7.24), fringe2)
    m.mirrored(ll, lambda _: 'right_leg_shell')
    return m


# --- Tactical & Civilian Pants / Boots (12 models, no ballistic protection) ------------------------------------------

def _pants(main_r: Ramp, seed: str, belt_r: Ramp, *, base: int = 3,
           buckle_c: Colour | None = P.IRON[4], pad_r: Ramp | None = None,
           pad_outer_r: Ramp | None = None, camo: Ramp | None = None,
           reinf_r: Ramp | None = None, pocket: bool = True,
           strapped_knee: bool = False, stripes: bool = False,
           stitch_c: Colour | None = None) -> Model:
    """3D trousers with waistband belt/drawstring, cargo thigh pockets, knee pads, or triple athletic stripes."""
    m = Model()
    body = m.group('body_shell')
    main_p = fabric(main_r, seed + '_m', base, camo=camo)
    belt_p = fabric(belt_r, seed + '_blt', 2)
    reinf_p = fabric(reinf_r, seed + '_rf', 3) if reinf_r is not None else None

    def waist_paint(tx: Texel) -> Colour:
        if tx.up >= -22.9 and tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST'):
            if not stripes and tx.face in ('NORTH', 'SOUTH') and tx.i % 4 == 2:
                return belt_r[min(len(belt_r.hexes) - 1, 4)]
            return belt_p(tx)
        if stripes and tx.face in ('WEST', 'EAST'):
            mid = tx.w // 2
            if tx.i in (mid - 2, mid, mid + 2):
                return OFFWHITE[6]
        if stripes and tx.face == 'NORTH' and tx.up < -22.9:
            mid = tx.w // 2
            if tx.i in (mid - 1, mid + 1):
                return OFFWHITE[5]
        if reinf_p is not None and tx.face == 'SOUTH':
            return reinf_p(tx)
        return main_p(tx)

    def leg_paint(tx: Texel) -> Colour:
        if stripes and tx.face == 'EAST':
            mid = tx.w // 2
            if tx.i in (mid - 2, mid, mid + 2):
                return OFFWHITE[6]
        if reinf_p is not None:
            if tx.up <= -17.0 or (tx.face == 'SOUTH' and (tx.up >= -5.0 or tx.up <= -12.0)):
                return reinf_p(tx)
        if stitch_c is not None:
            if tx.face == 'EAST' and tx.i == tx.w // 2:
                return stitch_c
            if tx.face == 'NORTH' and 2 <= tx.i <= tx.w - 3 and -16.0 <= tx.up <= -3.0:
                return main_r[min(len(main_r.hexes) - 1, base + 1)]
        return main_p(tx)

    def pocket_paint(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'EAST', 'SOUTH') and tx.j == 2:
            return (reinf_r or main_r)[1]
        return (reinf_p or main_p)(tx)

    def pad_paint(tx: Texel) -> Colour:
        assert pad_r is not None
        outer = pad_outer_r or pad_r
        if tx.face == 'NORTH' and pad_outer_r is not None:
            if 1 <= tx.i <= tx.w - 2 and 1 <= tx.j <= tx.h - 2:
                return pad_r[4 if (tx.j > 1) else 5]
            return outer[2]
        return pad_r[3 if tx.face == 'DOWN' else 2 if tx.face in ('WEST', 'EAST') else 4](tx) if callable(pad_r) else pad_r[
            min(len(pad_r.hexes) - 1, 3 + (tx.face == 'DOWN') - (tx.face in ('UP', 'WEST', 'EAST')))]

    # Pelvis / waistband sitting inside chestplate hems and clear of player outer jacket
    _box(m, body, (-8.5, 8.5), (-24.60, -21.60), (-4.5, 4.5), waist_paint, grow=(0.28, 0.04, 0.31))
    if buckle_c is not None:
        m.box(body, (-1.5, 1.5), (-24.2, -22.2), (-5.78, -4.78),
              lambda tx: buckle_c if (tx.face == 'NORTH' and 1 <= tx.i <= tx.w - 2) else belt_p(tx),
              faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))

    ll = m.group('left_leg_shell')
    _box(m, ll, (-3.5, 4.5), (-22.2, 0.2), (-4.5, 4.5), leg_paint, grow=(0.12, 0.0, 0.12))
    if pocket:
        m.box(ll, (4.62, 5.62), (-10.0, -3.0), (-3.0, 3.0), pocket_paint,
              faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))
    if pad_r is not None:
        if strapped_knee:
            _box(m, ll, (-3.5, 4.5), (-13.2, -9.0), (-4.5, 4.5), fabric(BLACK, seed + '_kst', 1), grow=(0.28, 0.0, 0.24))
            m.box(ll, (-2.5, 3.5), (-13.6, -8.6), (-5.74, -4.74), pad_paint,
                  faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
        else:
            m.box(ll, (-2.5, 3.5), (-13.6, -8.6), (-5.62, -4.62), pad_paint,
                  faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))

    m.mirrored(ll, lambda _: 'right_leg_shell')
    return m


def _footwear(upper_r: Ramp, seed: str, top_up: float, *, base: int = 3,
              toe_r: Ramp | None = None, sole_r: Ramp = BLACK,
              rib_r: Ramp | None = None, lace_c: Colour | None = P.IRON[4],
              sneaker: bool = False) -> Model:
    """3D footwear with upper shaft, proud toe box, and lugged outsole clearing pant cuffs."""
    m = Model()
    ll = m.group('left_leg_shell')
    upper_p = fabric(upper_r, seed + '_u', base)
    toe_p = fabric(toe_r or upper_r, seed + '_t', base + (0 if toe_r is None else 0))
    sole_p = fabric(sole_r, seed + '_s', 1)

    def shaft_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            mid = tx.w // 2
            if abs(tx.i - mid) <= 1 and tx.j >= 1:
                if lace_c is not None and tx.j % 2 == 1:
                    return lace_c
                return upper_r[max(0, base - 2)]
        if sneaker and tx.face in ('EAST', 'WEST'):
            # Diagonal athletic side stripe across black sneaker upper
            if tx.j >= 2 and abs((tx.w - 1 - tx.i if tx.face == 'WEST' else tx.i) - (tx.j + 1)) <= 1:
                return OFFWHITE[6]
            if tx.j == 1 and tx.face == 'SOUTH':
                return OFFWHITE[4]
        if rib_r is not None and tx.face in ('EAST', 'WEST'):
            if tx.j >= tx.h - 2 or (tx.face == 'EAST' and tx.i >= tx.w - 3) or (tx.face == 'WEST' and tx.i <= 2):
                return fabric(rib_r, seed + '_rib', 2)(tx)
        if rib_r is not None and tx.face == 'SOUTH' and tx.j >= tx.h - 3:
            return fabric(rib_r, seed + '_heel', 2)(tx)
        return upper_p(tx)

    def toe_paint(tx: Texel) -> Colour:
        if sneaker and tx.j == tx.h - 1:
            return OFFWHITE[5]
        return toe_p(tx)

    def outsole_paint(tx: Texel) -> Colour:
        if sneaker:
            if tx.face == 'UP' or tx.j == tx.h - 1:
                return sole_p(tx)
            return OFFWHITE[6 if tx.face in ('NORTH', 'EAST', 'WEST') else 5]
        return sole_p(tx)

    # Upper shaft + protruding toe box + wraparound outsole (non-coplanar with pants and opposite boot)
    m.box(ll, (-3.64, 5.36), (-23.4, top_up), (-4.90, 5.10), shaft_paint,
          faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    m.box(ll, (-3.64, 5.36), (-23.4, -20.2 if sneaker else -19.8), (-5.90, -4.90), toe_paint,
          faces=('DOWN', 'WEST', 'NORTH', 'EAST'))
    _box(m, ll, (-3.64, 5.36), (-24.68, -23.4), (-5.90, 5.10), outsole_paint, grow=(0.14, 0.0, 0.26))

    m.mirrored(ll, lambda _: 'right_leg_shell')
    return m


# --- Boss & Elite Unique Armors (12 models) ---------------------------------------------------------------------------

def model_black_fox_helmet() -> Model:
    """Black Fox shadow-ops high-cut helmet: carbon shell, SLAAP brow slab, blackout comms headset & crimson IFF strobe."""
    m = Model()
    head = m.group('head_shell')

    def carbon(tx: Texel) -> Colour:
        idx = 2 + (tx.face == 'DOWN') - (tx.face in ('UP', 'SOUTH'))
        if (tx.i + tx.j) % 2 == 0:
            idx += 1
        return CARBON_BLACK[max(0, min(6, idx))]

    sh = fabric(BLACK, 'bfox_h', 2)
    _helmet_shell(m, head, sh, up_brow=12.0, up_nape=4.5, up_ear=8.5, ear_d=7, crown_paint=carbon)
    # Gloss carbon SLAAP forehead & crown plates
    m.box(head, (-9, 9), (11.94, 17.8), (-11.12, -10.12), carbon)
    m.box(head, (-8, 8), (18.56, 19.36), (-9, 1), carbon, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    _shroud(m, head, metal_trim(CARBON_BLACK, 3), up_lo=12.6, up_hi=15.6, z_back=-11.12)
    _arc_rails(m, head, metal_trim(CARBON_BLACK, 3))

    def strobe(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'EAST') and tx.i == 1 and tx.j == 0:
            return KITSUNE_RED[5]
        return CARBON_BLACK[2]

    m.box(head, (11.06, 12.06), (12.4, 14.0), (-6.5, -1.5), strobe, faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))

    def battery(tx: Texel) -> Colour:
        if tx.face == 'SOUTH' and tx.j == 1 and tx.i == tx.w - 2:
            return KITSUNE_RED[5]
        return fabric(BLACK, 'bfox_cw', 2)(tx)

    m.box(head, (-4, 4), (6.5, 10.5), (10.06, 11.06), battery, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    _ear_cups(m, head, fabric(CARBON_BLACK, 'bfox_ec', 2), fabric(BLACK, 'bfox_m', 1))
    return m


def model_black_fox_armor() -> Model:
    """Black Fox shadow-ops heavy modular carrier: matte/carbon contrast plates, crimson PTT & angular deltoid pauldrons."""
    m = Model()
    body = m.group('body_shell')
    base_p = fabric(BLACK, 'bfox_b', 2, molle=True)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), base_p)
    _shoulders(m, body, CARBON_BLACK, 'bfox_s', x_in=4, x_out=8, up_lo=0, up_hi=1.6, padded=True, buckle=P.IRON[4])

    def carbon_top(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.i in (1, 2) and tx.j == tx.h - 2:
            return KITSUNE_RED[4]
        return plate_face(CARBON_BLACK, 'bfox_pt', 3, trim=CARBON_BLACK[5], molle=True, edge_bot=False)(tx)

    main_p = plate_face(CARBON_BLACK, 'bfox_pm', 3, trim=CARBON_BLACK[5], molle=True, step_shoulders=2)
    _sapi_plates(m, body, carbon_top, main_p, up_top=-1.5, up_split=-6, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=7)
    m.box(body, (9, 10), (-22.5, -13), (-4, 4), fabric(CARBON_BLACK, 'bfox_sd', 2, molle=True),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    _collar(m, body, fabric(CARBON_BLACK, 'bfox_c', 2), back_hi=3.2, side_hi=2.2)
    _groin(m, body, [(5, -27.5, -23)], fabric(BLACK, 'bfox_g', 3, molle=True), z_front=-7, z_back=-5)

    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-6, 5), (-5, 5), fabric(BLACK, 'bfox_ac', 2), grow=0.02)
    _box(m, la, (6, 8), (-0.5, 4.6), (-5, 5), fabric(CARBON_BLACK, 'bfox_cap', 3), grow=0.06)

    def pauldron(tx: Texel) -> Colour:
        if tx.face == 'EAST' and tx.j == 1 and 1 <= tx.i <= tx.w - 2:
            return KITSUNE_RED[4]
        return plate_face(CARBON_BLACK, 'bfox_pdr', 3, trim=CARBON_BLACK[5])(tx)

    m.box(la, (7.08, 9.08), (-7.5, -0.5), (-4, 4), pauldron)
    m.mirrored(la, lambda _: 'right_arm_shell')
    return m


def model_kirara_helmet() -> Model:
    """Kirara Maska heavy helmet: matte-black ballistic steel shell & visor with painted white cat mouth & whiskers."""
    m = Model()
    head = m.group('head_shell')
    sh = fabric(BLACK, 'kir_h', 2)
    fs = fabric(BLACK, 'kir_fs', 2)
    cw = fabric(BLACK, 'kir_cw', 2)

    whisker_pixels = frozenset({
        # Left cheek: three fanned cat whiskers
        (2, 0), (3, 0), (4, 0), (5, 1), (6, 1),
        (2, 3), (3, 3), (4, 3), (5, 3), (6, 3),
        (2, 5), (3, 5), (4, 5), (5, 4), (6, 4),
        # Right cheek: mirror (19 - i)
        (17, 0), (16, 0), (15, 0), (14, 1), (13, 1),
        (17, 3), (16, 3), (15, 3), (14, 3), (13, 3),
        (17, 5), (16, 5), (15, 5), (14, 4), (13, 4),
    })

    def shield_paint(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.up < 6.7 and (tx.i, tx.j) in whisker_pixels:
            return OFFWHITE[6]
        return fs(tx)

    def wing_paint(tx: Texel) -> Colour:
        if tx.face in ('WEST', 'EAST') and tx.z <= -8.8 and (
                4.8 <= tx.up <= 5.7 or 2.9 <= tx.up <= 3.8 or 1.0 <= tx.up <= 1.9):
            return OFFWHITE[6]
        return cw(tx)

    _armored_visor_helmet(m, head, sh, shield_paint, wing_paint, metal_trim(BLACK, 2),
                          slit_lo=6.8, slit_hi=8.0, bezel=BLACK[0])

    cat_mouth_rows = (
        '...####...',
        '....##....',
        '....##....',
        '....##....',
        '...####...',
        '..##..##..',
        '.##....##.',
        '##......##',
    )

    def cat_mouth_paint(tx: Texel) -> Colour | None:
        return OFFWHITE[6] if cat_mouth_rows[tx.j][tx.i] == '#' else None

    placard = m.group('placard', parent=head)
    m.box(placard, (-5, 5), (2.6, 10.6), (-23.2, -22.2),
          cat_mouth_paint, faces=('NORTH',), share='placard')
    return m


def model_kirara_armor() -> Model:
    """Kirara Custom 6B13 M: sand-tan assault body armor with stitched white 'キラ' chest name tag."""
    m = Model()
    body = m.group('body_shell')
    sand = fabric(DESERT, 'kir_b', 3)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), sand)
    _box(m, body, (4, 8), (0, 1.4), (-5, 5), fabric(COYOTE, 'kir_str', 3), both=True, grow=0.04)
    top_p, main_p = sapi_painters(DESERT, 'kir_pl', 4, trim=COYOTE[2], top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6.5, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=7)
    _placard(m, body, OFFWHITE[5], BLACK[1], KIRARA_ROWS, front_up=-9.5, z_plate=7.0, back=False)
    _box(m, body, (-10, 10), (-23, -14), (-5, 5), fabric(COYOTE, 'kir_cb', 3, molle=True), grow=0.04)
    _collar(m, body, fabric(DESERT, 'kir_col', 3), back_hi=3.5, side_hi=2.5, front_hi=0.5)
    _groin(m, body, [(5, -27.0, -23)], fabric(DESERT, 'kir_g', 3), z_front=-7, z_back=-5)
    return m


def model_red_phosphorus_6b23() -> Model:
    """Red Phosphorus Custom 6B23-2: scorched camo plates slashed crimson, orange AI-2 medkit & twin M84 flashbangs."""
    m = Model()
    body = m.group('body_shell')
    sc = fabric(SCORCH_CAMO, 'rp_b', 3, camo=SCORCH_LEAF)
    m.box(body, (-9, 9), (-24, 0), (-5, 5), sc)
    _shoulders(m, body, SCORCH_CAMO, 'rp', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)

    def slash_plate(seed: str, *, edge_bot: bool, step_shoulders: int = 0):
        base_pf = plate_face(SCORCH_CAMO, seed, 4, trim=BLACK[1], camo=SCORCH_LEAF,
                             edge_top=True, edge_bot=edge_bot, step_shoulders=step_shoulders)

        def paint(tx: Texel) -> Colour:
            if tx.face in ('NORTH', 'SOUTH') and 1 <= tx.i <= tx.w - 2 and tx.j >= 1:
                if (tx.i + tx.j) % 7 in (2, 3):
                    return KITSUNE_RED[4 if tx.face == 'NORTH' else 3]
            return base_pf(tx)
        return paint

    _sapi_plates(m, body, slash_plate('rp_pt', edge_bot=False), slash_plate('rp_pm', edge_bot=True, step_shoulders=2),
                 up_top=-2, up_split=-7, up_bot=-22, top_hw=5, main_hw=7, z_in=5, z_out=6)
    _box(m, body, (-10, 10), (-23, -15), (-5, 5), fabric(SCORCH_CAMO, 'rp_cb', 2, molle=True, camo=SCORCH_LEAF), grow=0.04)
    _collar(m, body, fabric(SCORCH_CAMO, 'rp_col', 3, camo=SCORCH_LEAF), back_hi=3.5, side_hi=2.5, front_hi=0.5)
    _groin(m, body, [(5, -26.5, -23)], fabric(SCORCH_CAMO, 'rp_g', 3, camo=SCORCH_LEAF))

    # Bright orange AI-2 "cheese" medkit on upper-left chest
    def ai2(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == 1:
            return BLACK[2]
        return fabric(AI2_ORANGE, 'rp_ai2', 4)(tx)

    m.box(body, (2.3, 5.3), (-6.5, -3.0), (-7.2, -5.2), ai2, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))

    # Twin silver M84 flashbangs clipped on upper-right chest
    def flashbang(tx: Texel) -> Colour:
        if tx.j == 0:
            return BLACK[2]
        if tx.j == 2:
            return VDV_BLUE[5]
        return metal_trim(P.IRON, 4)(tx)

    for x0, x1 in ((-6.3, -5.3), (-4, -3)):
        m.box(body, (x0, x1), (-7.5, -3.5), (-7.2, -5.2), flashbang, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))

    # Brown leather SVT/AVT magazine pouch on right hip, slim enough to lie under a rig's side panel
    m.box(body, (-10.74, -9.74), (-22.0, -15.5), (-3, 3), fabric(P.LEATHER, 'rp_svt', 3),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'SOUTH'))
    return m


def model_juggernaut_plate_helmet() -> Model:
    """Bunker Juggernaut welded boiler-steel drum helmet with bolted forehead armor plate, cross slit & lifting lug."""
    m = Model()
    head = m.group('head_shell')

    def riveted(r: Ramp, seed: str):
        base_f = fabric(r, seed, 3)

        def paint(tx: Texel) -> Colour:
            if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.i in (0, tx.w - 1) and tx.j in (0, tx.h - 1):
                return BOILER_STEEL[6]
            if tx.face == 'SOUTH' and tx.j == 0:
                return RUST_IRON[3]
            return base_f(tx)
        return paint

    steel = riveted(BOILER_STEEL, 'jug_h')
    _armored_visor_helmet(m, head, steel, steel, steel, fabric(RUST_IRON, 'jug_hg', 3),
                          slit_lo=6.8, slit_hi=7.9, bezel=RUST_IRON[2])
    # Center welded vertical bar splitting the viewing slot into twin narrow slits
    m.box(head, (-1, 1), (6.8, 7.9), (-11.3, -10.3), steel, faces=('WEST', 'NORTH', 'EAST', 'SOUTH'))

    # Crookedly bolted olive ballistic plate over upper forehead
    def brow_plate(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2):
                return BOILER_STEEL[6]
            if tx.j == 0:
                return AI2_ORANGE[4]
        return plate_face(FORTRESS, 'jug_bp', 3, trim=RUST_IRON[2])(tx)

    brow = m.child(head, (0, -13.0, -11.9), (0, 0, 0.11))
    m.box(brow, (-7, 7), (9.5, 15.5), (-12.6, -11.6), brow_plate)
    # Welded top iron crane lifting lug
    m.box(head, (-1, 1), (18.56, 21.0), (-2, 2), fabric(RUST_IRON, 'jug_lug', 3),
          faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    return m


def model_juggernaut_plate_armor() -> Model:
    """Bunker Juggernaut rail-hung bolted plate armor: layered scavenged plates, orange ratchet straps & ceiling hoist gantry."""
    m = Model()
    body = m.group('body_shell')

    def strapped_base(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j in (5, 12, 18):
            return AI2_ORANGE[4]
        return fabric(BOILER_STEEL, 'jug_b', 2)(tx)

    m.box(body, (-9, 9), (-24, 0), (-5, 5), strapped_base)
    _shoulders(m, body, RUST_IRON, 'jug_s', x_in=4, x_out=9, up_lo=0, up_hi=2.2, padded=True, buckle=AI2_ORANGE[4])
    main_steel = plate_face(BOILER_STEEL, 'jug_m', 3, trim=RUST_IRON[2])
    m.box(body, (-8, 8), (-22.5, -1.5), (-7, -5), main_steel, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (-8, 8), (-22.5, -1.5), (5, 7), main_steel, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))

    def bolted(r: Ramp, seed: str):
        pf = plate_face(r, seed, 3, trim=RUST_IRON[2])

        def paint(tx: Texel) -> Colour:
            if tx.face == 'NORTH':
                if tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2):
                    return BOILER_STEEL[6]
                if tx.j == tx.h // 2:
                    return AI2_ORANGE[4]
            return pf(tx)
        return paint

    # Overlapping scavenged green & coyote ballistic plates bolted front & sides
    m.box(body, (-7, 2), (-12.5, -2.5), (-8, -7), bolted(FORTRESS, 'jug_p1'), faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (-2, 7), (-22.0, -13.5), (-8, -7), bolted(COYOTE, 'jug_p2'), faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (9, 11), (-23, -11), (-4, 4), fabric(BOILER_STEEL, 'jug_fl', 3),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    _collar(m, body, fabric(RUST_IRON, 'jug_col', 3), back_hi=4.2, side_hi=3.2, front_hi=1.2, wide=True)
    _groin(m, body, [(7, -28, -23), (5, -32, -28)], fabric(BOILER_STEEL, 'jug_g', 3), z_front=-7, z_back=-5, tilt=-0.18)

    # Welded rear gantry boom + overhead ceiling-rail trolley & steel hook clearing helmet nape
    # (its sides clear of the straps and packs worn over it, whose sides are at 4 and 6)
    rust_beam = fabric(RUST_IRON, 'jug_rm', 3)
    m.box(body, (3.76, 5.76), (-14.0, 2.0), (7.0, 9.0), rust_beam, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'), both=True)
    m.box(body, (-5.5, 5.5), (-4.3, -2.3), (8.3, 13.3), rust_beam, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(body, (3, 5), (-2.0, 17.5), (10.2, 12.2), rust_beam, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'), both=True)
    m.box(body, (-3, 3), (15.5, 17.5), (10.2, 12.2), rust_beam, faces=('DOWN', 'UP', 'NORTH', 'SOUTH'))

    def hook_paint(tx: Texel) -> Colour:
        if tx.face in ('WEST', 'EAST') and tx.j <= 2:
            return BOILER_STEEL[5]
        return metal_trim(BOILER_STEEL, 4)(tx)

    m.box(body, (-1, 1), (17.5, 23.0), (10.2, 13.2), hook_paint, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))

    # Heavy cylindrical welded iron arm armor + full-hand armoured gauntlets
    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-14.0, 5.0), (-5, 5), strapped_base, grow=0.02)
    _box(m, la, (6, 8), (-1.0, 4.8), (-5, 5), fabric(BOILER_STEEL, 'jug_ac', 4), grow=0.06)
    m.box(la, (7.08, 9.08), (-10.5, -0.5), (-4, 4), bolted(FORTRESS, 'jug_ap'))

    def gauntlet_paint(tx: Texel) -> Colour:
        if tx.face in ('NORTH', 'SOUTH', 'WEST', 'EAST') and tx.j == 1:
            return AI2_ORANGE[4]
        if tx.face in ('WEST', 'UP'):
            return fabric(STRAP, 'jug_glv', 1)(tx)
        return fabric(RUST_IRON, 'jug_gnt', 3)(tx)

    _box(m, la, (-3, 7), (-21.0, -13.5), (-5, 5), gauntlet_paint, grow=0.08)
    m.box(la, (7.14, 8.14), (-20.4, -12.0), (-4, 4), bolted(COYOTE, 'jug_gp'))
    m.mirrored(la, lambda _: 'right_arm_shell')
    return m


def model_juggernaut_plate_pants() -> Model:
    """Heavy canvas trousers bolted with steel shin/thigh plates, angle-iron knee guards and orange ratchet straps."""
    m = _pants(STRAP, 'jgp', RUST_IRON, base=2, buckle_c=BOILER_STEEL[5], pad_r=None, pocket=False)
    m.root.children = [c for c in m.root.children if c.name != 'right_leg_shell']
    ll = next(c for c in m.root.children if c.name == 'left_leg_shell')

    def leg_plate(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.up >= -8.0:
                return plate_face(FORTRESS, 'jgp_t', 3, trim=RUST_IRON[2])(tx)
            if -9.2 <= tx.up <= -8.0:
                return AI2_ORANGE[4]
        return plate_face(BOILER_STEEL, 'jgp_k', 4, trim=RUST_IRON[2])(tx)

    m.box(ll, (4.62, 5.62), (-11.0, -2.0), (-3.0, 3.0), plate_face(BOILER_STEEL, 'jgp_s', 3, trim=RUST_IRON[2]),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'))
    m.box(ll, (-2.5, 3.5), (-13.6, -3.0), (-5.62, -4.62), leg_plate,
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.mirrored(ll, lambda _: 'right_leg_shell')
    return m


def _sniper_hood(pattern: str | None = None) -> Model:
    """Camouflage sniper hood fitted with a dark-amber laser rangefinder monocular, painted by biome."""
    a, b, c, _, _, _, _, _, seed = SNIPER_BIOMES[pattern]
    m = _ghillie_hood(a, b, c, seed + 'h')
    head = next(ch for ch in m.root.children if ch.name == 'head_shell')

    def optic(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.i == 1 and tx.j == 1:
            return AI2_ORANGE[5]
        return metal_trim(BLACK, 2)(tx)

    m.box(head, (-6.5, -3.5), (5.6, 8.2), (-11.4, -9.4), optic)
    return m


def _sniper_cloak(pattern: str | None = None) -> Model:
    """Sniper chest carrier with red 12g shotgun shells, biome ghillie back mantle & pelt left shoulder."""
    a, b, c, vest_r, moss_r, fur_r, leather_r, _, seed = SNIPER_BIOMES[pattern]
    m = Model()
    body = m.group('body_shell')
    base_p = fabric(vest_r, seed + '_b', 3, molle=True)
    m.box(body, (-9, 9), (-23, 0), (-5, 5), base_p)
    _shoulders(m, body, leather_r, seed + '_str', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)

    def carrier_front(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j in (3, 4) and 2 <= tx.i <= tx.w - 3 and tx.i % 3 in (0, 1):
            return BRASS[5] if tx.j == 3 else KITSUNE_RED[4]
        return plate_face(moss_r, seed + '_pf', 3, trim=leather_r[2], molle=True)(tx)

    m.box(body, (-6, 6), (-21.5, -2.5), (-6, -5), carrier_front, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    # Biome ghillie cape over shoulders & back
    solid = ghillie_paint(a, b, c, seed + '_sb')
    fringe2 = ghillie_paint(a, b, c, seed + '_f2', fringe_bottom=2)
    fringe3 = ghillie_paint(a, b, c, seed + '_f3', fringe_bottom=3)
    _box(m, body, (-9, 9), (-4.0, 2.2), (-6, 6), solid, grow=0.14)
    m.box(body, (-9, 9), (-15.0, 2.0), (6.20, 9.20), fringe2, faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(body, (-8, 8), (-23.5, -11.5), (5.20, 7.20), fringe3)

    # Asymmetric shoulders: thick fur pelt on left arm, ragged ghillie brush sleeve on right arm
    la = m.group('left_arm_shell')
    pelt = fur_paint(fur_r, seed + '_wf', 4)

    def pelt_pad(tx: Texel) -> Colour:
        if tx.face in ('EAST', 'NORTH', 'SOUTH') and tx.j == tx.h - 2:
            return leather_r[2]
        return pelt(tx)

    _box(m, la, (-3, 7), (-7.0, 5.2), (-5, 5), pelt, grow=0.08)
    m.box(la, (7.12, 9.12), (-6.0, 4.5), (-4, 4), pelt_pad)

    ra = m.group('right_arm_shell')
    _box(m, ra, (-7, 3), (-15.0, 4.8), (-5, 5), fringe2, grow=0.06)
    m.box(ra, (-9.12, -7.12), (-11.0, 1.5), (-4, 4), fringe3)
    return m


def _sniper_pants(pattern: str | None = None) -> Model:
    """Camouflage hunting trousers with thigh pockets and thick leather shin gaiters, painted by biome."""
    _, _, _, vest_r, moss_r, _, leather_r, _, seed = SNIPER_BIOMES[pattern]
    return _pants(vest_r, seed + '_p', leather_r, buckle_c=BRASS[4], camo=moss_r, pad_r=leather_r, reinf_r=leather_r)


def model_nikita_skull_mask() -> Model:
    """Nikita ballistic skull mask: matte-black hood framing a sculpted bone-white skull cranium, cheekbones & jaw."""
    m = Model()
    head = m.group('head_shell')
    hood_base = fabric(CARBON_BLACK, 'nik_hd', 2)

    def hood_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and -7.5 <= tx.x <= 7.5 and 3.0 <= tx.up <= 10.5:
            return CARBON_BLACK[0]
        return hood_base(tx)

    _box(m, head, (-10, 10), (-0.4, 17.6), (-10, 10), hood_p, grow=0.06)
    m.box(head, (-9, 9), (17.66, 18.5), (-9, 9), hood_p, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))

    bone_base = fabric(KITSUNE_WHITE, 'nik_sk', 4)

    def skull_brow(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.j >= tx.h - 2 and 2 <= tx.i <= tx.w - 3 and abs(tx.x) > 1.2:
                return CARBON_BLACK[0]
            if tx.i in (0, tx.w - 1) or tx.j == 0:
                return KITSUNE_WHITE[2]
        return bone_base(tx)

    def maxilla_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.j <= 2 and abs(tx.x) <= 1.2:
                return CARBON_BLACK[0]
            if tx.j >= tx.h - 2:
                return CARBON_BLACK[1] if tx.i % 2 == 0 else KITSUNE_WHITE[6]
        return bone_base(tx)

    def mandible_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH':
            if tx.j <= 1:
                return CARBON_BLACK[1] if tx.i % 2 == 0 else KITSUNE_WHITE[6]
            if tx.j == tx.h - 1:
                return KITSUNE_WHITE[2]
        return bone_base(tx)

    # Sculpted bone-white forehead/brow plate, cheekbone pillars, nasal bridge, maxilla & hinged mandible
    m.box(head, (-8, 8), (9.2, 14.8), (-11.3, -10.3), skull_brow, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(head, (6, 9), (6.2, 9.2), (-11.3, -10.3), bone_base, faces=('UP', 'WEST', 'NORTH', 'EAST'), both=True)
    m.box(head, (-1, 1), (6.2, 9.2), (-11.3, -10.3), bone_base, faces=('UP', 'WEST', 'NORTH', 'EAST'))
    m.box(head, (-7, 7), (3.2, 6.4), (-11.8, -10.8), maxilla_p)
    m.box(head, (-5, 5), (-0.2, 3.0), (-11.6, -10.6), mandible_p)
    m.box(head, (10.10, 11.10), (2.2, 7.2), (-10.3, -2.3), fabric(COYOTE, 'nik_st', 3), both=True)
    return m


def model_nikita_assault_carrier() -> Model:
    """Nikita commander assault carrier: matte-black & coyote modular vest, skull chest patch & shoulder antenna."""
    m = Model()
    body = m.group('body_shell')
    m.box(body, (-9, 9), (-23, 0), (-5, 5), fabric(CARBON_BLACK, 'nik_b', 2))
    _shoulders(m, body, COYOTE, 'nik_s', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    top_p, main_p = sapi_painters(CARBON_BLACK, 'nik_pl', 3, trim=COYOTE[2], molle=True, top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-21.5, top_hw=5, main_hw=7, z_in=5, z_out=6)
    _box(m, body, (-10, 10), (-21.0, -14.0), (-5, 5), fabric(COYOTE, 'nik_cb', 3, molle=True), grow=0.04)

    def admin_p(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 2 <= tx.i <= tx.w - 3:
            if (tx.j == 0 and 2 <= tx.i <= 5) or (tx.j == 1 and tx.i in (2, 5)) or (tx.j == 2 and 3 <= tx.i <= 4):
                return KITSUNE_WHITE[6]
            if tx.j == 1 and tx.i in (3, 4):
                return CARBON_BLACK[0]
        return fabric(COYOTE, 'nik_ad', 3)(tx)

    def mag_shingle(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.i in (3, 4, 8):
            return COYOTE[2]
        return fabric(CARBON_BLACK, 'nik_mg', 3, molle=True)(tx)

    m.box(body, (-4, 4), (-7.4, -3.4), (-7.0, -6.0), admin_p, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (-6, 6), (-19.5, -11.5), (-7.0, -6.0), mag_shingle, faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    # Side pouches, slim enough to lie under a rig's side panels
    m.box(body, (9.78, 10.78), (-19.7, -13.7), (-3, 3), fabric(CARBON_BLACK, 'nik_sd', 2), both=True)
    # Shoulder PRC radio antenna rising from left back shoulder
    m.box(body, (5.8, 6.8), (-5.8, 5.8), (5.2, 6.2), metal_trim(BLACK, 2))
    return m


def model_vyacheslav_bandana() -> Model:
    """Vyacheslav tactical pirate bandana with rear cloth tails and a glowing briarwood tobacco pipe at mouth corner."""
    m = Model()
    head = m.group('head_shell')
    band_p = fabric(FORTRESS, 'vya_bn', 2, camo=P.CHARCOAL)
    fold_p = fabric(FORTRESS, 'vya_fd', 3, camo=P.CHARCOAL)
    _box(m, head, (-10, 10), (10.6, 17.4), (-10, 10), band_p, grow=0.06)
    m.box(head, (-9, 9), (17.46, 18.2), (-9, 9), band_p, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    _box(m, head, (-10, 10), (10.2, 12.2), (-10, 10), fold_p, grow=0.14)
    # Rear bandana knot and twin trailing tails
    m.box(head, (-2, 2), (9.4, 12.0), (10.2, 11.2), band_p)
    m.turned(head, (-1.8, 7.6, 10.7), (2, 5, 1), (0.14, 0, -0.25), band_p)
    m.turned(head, (1.8, 7.6, 10.9), (2, 5, 1), (0.14, 0, 0.25), band_p)

    # 3D tobacco pipe extending forward from the right corner of the mouth (clear of outerHat and sunglasses)
    def bowl_p(tx: Texel) -> Colour:
        if tx.face == 'DOWN':
            return AI2_ORANGE[5] if 1 <= tx.i <= tx.w - 2 and tx.j == 0 else RUST_IRON[2]
        return fabric(RUST_IRON, 'vya_bw', 3)(tx)

    m.box(head, (-4.0, -3.0), (2.2, 3.0), (-12.3, -9.3), metal_trim(BLACK, 1),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(head, (-4.6, -2.6), (1.8, 2.8), (-13.2, -12.2), fabric(RUST_IRON, 'vya_sh', 2),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(head, (-5.5, -2.5), (1.6, 5.2), (-15.1, -13.1), bowl_p)
    return m


def model_vyacheslav_grenadier_armor() -> Model:
    """Vyacheslav heavy grenadier armor: twin rows of gold-tipped 40mm grenades, blast pauldron & rear steel rasp."""
    m = Model()
    body = m.group('body_shell')
    m.box(body, (-9, 9), (-24, 0), (-5, 5), fabric(P.CHARCOAL, 'vya_b', 2))
    _shoulders(m, body, FORTRESS, 'vya_s', x_in=4, x_out=9, up_lo=0, up_hi=2.0, padded=True)
    top_p, main_p = sapi_painters(FORTRESS, 'vya_pl', 3, trim=BLACK[0], molle=True, camo=P.CHARCOAL, top_hw=6, main_hw=8)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-22.5, top_hw=6, main_hw=8, z_in=5, z_out=6)
    _collar(m, body, fabric(FORTRESS, 'vya_col', 3), back_hi=4.0, side_hi=3.0, front_hi=1.0, wide=True)
    _groin(m, body, [(6, -28, -23)], fabric(FORTRESS, 'vya_gr', 3), z_front=-7, z_back=-5, tilt=-0.16)

    def grenade_40mm(tx: Texel) -> Colour:
        if tx.face in ('DOWN', 'WEST', 'NORTH', 'EAST') and tx.j <= 1:
            return BRASS[5 if tx.face == 'NORTH' else 4]
        if tx.j == tx.h - 1:
            return BRASS[2]
        return fabric(P.OLIVE, 'vya_g40', 3)(tx)

    # 12 individual 40mm gold-ogive grenades in two chest/belly rows
    for up0, up1 in ((-11.2, -6.8), (-18.6, -14.2)):
        for x0, x1 in ((0.5, 1.5), (2.5, 3.5), (4.5, 5.5)):
            m.box(body, (x0, x1), (up0, up1), (-7.1, -6.1), grenade_40mm,
                  faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'), share='vya_g40', both=True)

    _box(m, body, (9.04, 10.04), (-22.5, -13.5), (-4, 4), fabric(P.CHARCOAL, 'vya_sd', 2, molle=True),
         both=True, grow=(0, 0, 0.04))

    # Rear steel 'balancing rasp / file' strapped diagonally at the lower back
    m.box(body, (-2, 2), (-19.8, -16.2), (6.1, 7.1), fabric(P.LEATHER, 'vya_fstr', 2),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))

    def rasp_blade(tx: Texel) -> Colour:
        if tx.face == 'SOUTH':
            if tx.j == 0:
                return BOILER_STEEL[6]
            return BOILER_STEEL[4 if (tx.i + tx.j) % 2 == 0 else 2]
        return metal_trim(BOILER_STEEL, 4)(tx)

    def rasp_handle(tx: Texel) -> Colour:
        if tx.i == 0:
            return BRASS[5]
        return fabric(RUST_IRON, 'vya_fh', 4)(tx)

    m.turned(body, (-1.0, -18.0, 7.8), (11, 2, 1), (0, 0, -0.22), rasp_blade)
    m.turned(body, (5.5, -16.5, 8.0), (4, 3, 1), (0, 0, -0.22), rasp_handle)

    # Asymmetric arms: heavy left blast pauldron + right padded tactical brassard with 12g/flare shells
    la = m.group('left_arm_shell')
    _box(m, la, (-3, 7), (-7.0, 5.0), (-5, 5), fabric(FORTRESS, 'vya_ac', 3), grow=0.02)
    _box(m, la, (6, 8), (-1.0, 4.5), (-5, 5), fabric(P.CHARCOAL, 'vya_cap', 3), grow=0.06)
    m.box(la, (7.10, 9.10), (-9.0, 0.5), (-4, 4), plate_face(FORTRESS, 'vya_pa', 4, trim=BLACK[0], molle=True))

    ra = m.group('right_arm_shell')
    _box(m, ra, (-7, 3), (-6.0, 5.0), (-5, 5), fabric(FORTRESS, 'vya_rc', 3), grow=0.02)

    def arm_shells(tx: Texel) -> Colour:
        if tx.face == 'WEST' and 2 <= tx.j <= tx.h - 3 and tx.i % 2 == 0:
            return KITSUNE_RED[4] if tx.j <= 3 else BRASS[4]
        return fabric(P.CHARCOAL, 'vya_rb', 3)(tx)

    m.box(ra, (-8.10, -7.10), (-5.5, 3.0), (-4, 4), arm_shells)
    return m


def model_anton_recon_boonie() -> Model:
    """Anton recon ballistic boonie: wide-brim multi-terrain camouflage hat with foliage loops & single-cup headset."""
    m = Model()
    head = m.group('head_shell')
    crown_p = fabric(MC_TAN, 'ant_bn', 3, camo=HL_MOSS)
    loop_p = ghillie_paint(GH_WOOD_A, HL_MOSS, GH_DES_A, 'ant_lp')
    _box(m, head, (-10, 10), (10.8, 17.1), (-10, 10), crown_p, grow=0.06)
    m.box(head, (-9, 9), (17.16, 18.0), (-9, 9), crown_p, faces=('DOWN', 'WEST', 'NORTH', 'EAST', 'SOUTH'))
    _box(m, head, (-10, 10), (11.2, 12.6), (-10, 10), loop_p, grow=0.14)
    # Wide recon brim keeping rear z <= 9.5 so twin back antennas sweep cleanly past without clipping
    brim_p = fabric(MC_TAN, 'ant_br', 3, camo=HL_MOSS)
    m.box(head, (-10, 10), (9.6, 10.64), (-13.5, 9.5), brim_p)
    m.box(head, (10.04, 13.04), (10.0, 11.0), (-11.0, 8.0), brim_p, both=True)
    # Left-ear tactical comms headset + mic
    m.box(head, (10.12, 11.12), (3.6, 8.6), (-2.5, 2.5), fabric(BLACK, 'ant_hs', 3), both=False)
    m.box(head, (7.5, 10.5), (2.2, 3.0), (-10.5, -9.5), metal_trim(BLACK, 2))
    return m


def model_anton_recon_carrier() -> Model:
    """Anton ghost recon carrier: lightweight camo vest, suppressor pouch & rear radio pack with twin whip antennas."""
    m = Model()
    body = m.group('body_shell')
    m.box(body, (-9, 9), (-22, 0), (-5, 5), fabric(MC_TAN, 'ant_b', 3, camo=HL_MOSS))
    _shoulders(m, body, HL_MOSS, 'ant_s', x_in=4, x_out=8, up_lo=0, up_hi=1.5, padded=True)
    foliage = ghillie_paint(GH_WOOD_A, HL_MOSS, GH_DES_A, 'ant_fg', fringe_bottom=1)
    _box(m, body, (4, 8), (-4.0, 1.8), (-6, 6), foliage, both=True, grow=0.08)
    top_p, main_p = sapi_painters(MC_TAN, 'ant_pl', 3, trim=HL_MOSS[2], molle=True, camo=HL_MOSS, top_hw=5, main_hw=7)
    _sapi_plates(m, body, top_p, main_p, up_top=-2, up_split=-6, up_bot=-20.5, top_hw=5, main_hw=7, z_in=5, z_out=6)
    # Front suppressor sleeve + DMR magazine pouches
    m.box(body, (2, 5), (-11.0, -3.5), (-7.1, -6.1), fabric(BLACK, 'ant_sp', 3),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (-6, 1), (-19.5, -12.0), (-7.1, -6.1), fabric(MC_TAN, 'ant_mg', 3, molle=True, camo=HL_MOSS),
          faces=('DOWN', 'UP', 'WEST', 'NORTH', 'EAST'))
    m.box(body, (9.04, 10.04), (-19.5, -13.5), (-4, 4), fabric(HL_MOSS, 'ant_cb', 3, molle=True),
          faces=('DOWN', 'UP', 'NORTH', 'EAST', 'SOUTH'), both=True)
    # Rear tactical comms radio pack + twin tall backward-sweeping whip antennas clearing the boonie brim
    m.box(body, (-6, 6), (-18.0, -2.5), (6.10, 7.10), fabric(MC_TAN, 'ant_rk', 3, camo=HL_MOSS),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(body, (-5, 5), (-16.0, -4.5), (7.12, 8.12), fabric(BLACK, 'ant_rd', 2, molle=True),
          faces=('DOWN', 'UP', 'WEST', 'EAST', 'SOUTH'))
    m.box(body, (3.5, 5.5), (-3.5, -0.5), (7.16, 8.16), metal_trim(BLACK, 2), both=True)
    whip_p = metal_trim(BLACK, 2)
    m.beam(body, (4.5, -0.4, 7.8), (10.5, 22.0, 14.8), 1, 1, whip_p, both=True, ends=True)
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
    'ushanka_hat': model_ushanka_hat,
    'tactical_cap': model_tactical_cap,
    'backwards_cap': model_backwards_cap,
    'blue_beret': model_blue_beret,
    'red_beret': model_red_beret,
    'ghillie_hood': lambda: _ghillie_hood(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C, 'ghw'),
    'ghillie_jacket': lambda: _ghillie_jacket(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C, 'ghw'),
    'ghillie_pants': lambda: _ghillie_pants(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C, 'ghw'),
    'ghillie_boots': lambda: _ghillie_boots(GH_WOOD_A, GH_WOOD_B, GH_WOOD_C, 'ghw'),
    'combat_pants_black': lambda: _pants(BLACK, 'cpb', BLACK, pad_r=BLACK, pad_outer_r=STRAP),
    'combat_pants_tan': lambda: _pants(MC_TAN, 'cpt', COYOTE, camo=DESERT, pad_r=COYOTE, pad_outer_r=DESERT),
    'combat_pants_emr': lambda: _pants(EMR, 'cpe', BLACK, camo=FORTRESS, pad_r=FORTRESS),
    'police_pants_navy': lambda: _pants(P.NAVY, 'ppn', BLACK, pad_r=BLACK, strapped_knee=True),
    'gorka_pants': lambda: _pants(KHAKI, 'grk', KHAKI, buckle_c=None, pad_r=P.OLIVE, reinf_r=P.OLIVE),
    'tactical_jeans': lambda: _pants(DENIM, 'tjn', P.LEATHER, buckle_c=BRASS[4], pad_r=BLACK, pocket=False, strapped_knee=True, stitch_c=WORK_TAN[4]),
    'tracksuit_pants': lambda: _pants(BLACK, 'trk', BLACK, base=2, buckle_c=None, pocket=False, stripes=True),
    'combat_boots_black': lambda: _footwear(BLACK, 'cbb', -14.6, base=2, lace_c=BLACK[4]),
    'combat_boots_tan': lambda: _footwear(COYOTE, 'cbt', -16.2, base=3, rib_r=MC_TAN, sole_r=BLACK, lace_c=DESERT[5]),
    'jungle_boots': lambda: _footwear(P.OLIVE, 'jnb', -14.6, base=3, toe_r=BLACK, rib_r=BLACK, sole_r=BLACK, lace_c=P.CHARCOAL[3]),
    'work_boots': lambda: _footwear(WORK_TAN, 'wkb', -16.2, base=3, sole_r=P.LEATHER, lace_c=BRASS[5]),
    'tactical_sneakers': lambda: _footwear(BLACK, 'snk', -19.0, base=2, sole_r=BLACK, lace_c=OFFWHITE[5], sneaker=True),
    'black_fox_helmet': model_black_fox_helmet,
    'black_fox_armor': model_black_fox_armor,
    'kirara_helmet': model_kirara_helmet,
    'kirara_armor': model_kirara_armor,
    'red_phosphorus_6b23': model_red_phosphorus_6b23,
    'juggernaut_plate_helmet': model_juggernaut_plate_helmet,
    'juggernaut_plate_armor': model_juggernaut_plate_armor,
    'sniper_hood': _sniper_hood,
    'sniper_cloak': _sniper_cloak,
    'juggernaut_plate_pants': model_juggernaut_plate_pants,
    'juggernaut_plate_boots': lambda: _footwear(BOILER_STEEL, 'jpb', -14.6, base=3, toe_r=RUST_IRON, rib_r=RUST_IRON, sole_r=BLACK, lace_c=AI2_ORANGE[5]),
    'sniper_pants': _sniper_pants,
    'nikita_skull_mask': model_nikita_skull_mask,
    'nikita_assault_carrier': model_nikita_assault_carrier,
    'vyacheslav_bandana': model_vyacheslav_bandana,
    'vyacheslav_grenadier_armor': model_vyacheslav_grenadier_armor,
    'anton_recon_boonie': model_anton_recon_boonie,
    'anton_recon_carrier': model_anton_recon_carrier,
}

BIOME_PATTERNS = ('desert', 'snow')

PATTERNS: dict[str, dict[str, callable]] = {
    'ghillie_hood': {
        'desert': lambda: _ghillie_hood(GH_DES_A, GH_DES_B, GH_DES_C, 'ghd'),
        'snow': lambda: _ghillie_hood(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C, 'ghs'),
    },
    'ghillie_jacket': {
        'desert': lambda: _ghillie_jacket(GH_DES_A, GH_DES_B, GH_DES_C, 'ghd'),
        'snow': lambda: _ghillie_jacket(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C, 'ghs'),
    },
    'ghillie_pants': {
        'desert': lambda: _ghillie_pants(GH_DES_A, GH_DES_B, GH_DES_C, 'ghd'),
        'snow': lambda: _ghillie_pants(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C, 'ghs'),
    },
    'ghillie_boots': {
        'desert': lambda: _ghillie_boots(GH_DES_A, GH_DES_B, GH_DES_C, 'ghd'),
        'snow': lambda: _ghillie_boots(GH_SNOW_A, GH_SNOW_B, GH_SNOW_C, 'ghs'),
    },
    'sniper_hood': {p: (lambda pat=p: _sniper_hood(pat)) for p in BIOME_PATTERNS},
    'sniper_cloak': {p: (lambda pat=p: _sniper_cloak(pat)) for p in BIOME_PATTERNS},
    'sniper_pants': {p: (lambda pat=p: _sniper_pants(pat)) for p in BIOME_PATTERNS},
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
                } else if (slot == EquipmentSlot.CHEST) {
                    model.body.visible = true;
                    model.rightArm.visible = true;
                    model.leftArm.visible = true;
                } else if (slot == EquipmentSlot.LEGS) {
                    model.body.visible = true;
                    model.rightLeg.visible = true;
                    model.leftLeg.visible = true;
                } else if (slot == EquipmentSlot.FEET) {
                    model.rightLeg.visible = true;
                    model.leftLeg.visible = true;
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
        PartDefinition rightLeg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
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
        private final ModelPart leftLegShell;
        private final ModelPart rightLegShell;

        public WornModel(ModelPart root) {
            super(root);
            this.headShell = this.head.hasChild("shell") ? this.head.getChild("shell") : null;
            this.headPlacard = this.headShell != null && this.headShell.hasChild("placard") ? this.headShell.getChild("placard") : null;
            this.bodyShell = this.body.hasChild("shell") ? this.body.getChild("shell") : null;
            this.bodyPlacard = this.bodyShell != null && this.bodyShell.hasChild("placard") ? this.bodyShell.getChild("placard") : null;
            this.leftShell = this.leftArm.hasChild("shell") ? this.leftArm.getChild("shell") : null;
            this.rightShell = this.rightArm.hasChild("shell") ? this.rightArm.getChild("shell") : null;
            this.leftLegShell = this.leftLeg.hasChild("shell") ? this.leftLeg.getChild("shell") : null;
            this.rightLegShell = this.rightLeg.hasChild("shell") ? this.rightLeg.getChild("shell") : null;
            scaleShells();
        }

        private void scaleShells() {
            if (this.headShell != null) scaleHalf(this.headShell);
            if (this.headPlacard != null) scaleHalf(this.headPlacard);
            if (this.bodyShell != null) scaleHalf(this.bodyShell);
            if (this.bodyPlacard != null) scaleHalf(this.bodyPlacard);
            if (this.leftShell != null) scaleHalf(this.leftShell);
            if (this.rightShell != null) scaleHalf(this.rightShell);
            if (this.leftLegShell != null) scaleHalf(this.leftLegShell);
            if (this.rightLegShell != null) scaleHalf(this.rightLegShell);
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
                'left_leg_shell': ('leftLeg', 'shell'),
                'right_leg_shell': ('rightLeg', 'shell'),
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
    cases = '\n'.join(f'            case "{name}" -> {_method_name(name)}(head, body, leftArm, rightArm, leftLeg, rightLeg);' for name in MODELS_3D)
    builders = []
    for name, m in built.items():
        body_lines = '\n'.join('        ' + l for l in _java_body(m))
        builders.append(f'    private static void {_method_name(name)}(PartDefinition head, PartDefinition body, PartDefinition leftArm, PartDefinition rightArm, PartDefinition leftLeg, PartDefinition rightLeg) {{\n{body_lines}\n    }}')
    return (JAVA
            .replace('@NAMES@', names)
            .replace('@CASES@', cases)
            .replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def _patterns(a) -> list:
    """Each patterned armour piece's list of patterns, and its item model overrides."""
    import json
    from .export import model_json
    out = []
    for name, variants in PATTERNS.items():
        patterns = list(variants)
        listing = a / 'patterns' / f'{name}.json'
        listing.parent.mkdir(parents=True, exist_ok=True)
        listing.write_text(json.dumps({'patterns': patterns}, indent=2) + '\n', encoding='utf-8')
        out.append(listing)
        overrides = [{'predicate': {'apoc_guns:pattern': i + 1}, 'model': f'apoc_guns:item/{name}_{p}'}
                     for i, p in enumerate(patterns)]
        model = a / 'models/item' / f'{name}.json'
        model.write_text(model_json({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_guns:item/{name}'},
                                     'overrides': overrides}), encoding='utf-8')
        out.append(model)
    return out


APART = 0.26
"""How far one layer of an armour stands out from the one under it, in fine units (0.13 texels): worn armour is drawn on
both sides and seen from across a street, and faces closer than that flicker."""

PIVOTS = {'left_arm_shell': (10, 4, 0), 'right_arm_shell': (-10, 4, 0)}
"""Where the arms hang from, from the body's own pivot, in fine units."""

INNER = {'left_leg_shell': -1, 'right_leg_shell': 1}
"""The side of a leg that is against the other leg: nothing grows that way, or the two would lie in each other."""


def _reach(c, axis: int, side: int, at=(0, 0, 0)) -> float:
    """Where a cube's face lies: the one towards more ({@code side} 1) or less (-1) of an axis, as grown."""
    g = (getattr(c, 'grow', None) or (0, 0, 0))[axis]
    return at[axis] + (c.lo[axis] + c.size[axis] + g if side > 0 else c.lo[axis] - g)


def _drawn(c, axis: int, side: int) -> bool:
    """Whether the cube has a face there; a mirrored cube has its west to the east."""
    if axis == 0 and c.mirror:
        side = -side
    return (('WEST', 'EAST'), ('DOWN', 'UP'), ('NORTH', 'SOUTH'))[axis][side > 0] in c.faces


def _holed(c, tex: Canvas) -> bool:
    """Whether a cube is painted with holes, as a fringe is: what is behind its faces shows through them."""
    w, h, d = (math.ceil(v - 1e-6) for v in c.size)
    return any(tex.get(u + i, v + j)[3] == 0 for face, u, v, fw, fh in net(c.uv, w, h, d) if face in c.faces
               for i in range(fw) for j in range(fh))


def _apart(m: Model, tex: Canvas) -> None:
    """Grows (or moves) a layer that lies in, or all but in, the plane of the one under it until it stands clear of it. The
    outer of two stays the outer; of two in one plane the smaller is; and a sleeve stands out from the trunk. A fringe,
    whose back shows through its holes, steps off what it lies on."""
    groups = []
    for part in m.root.children:
        flat = [part] + [k for k in part.children if not any((*k.pivot, *k.rot)) and k.name != 'placard']      # of finer units
        at = PIVOTS.get(part.name, (0, 0, 0))
        groups.append((part.name, [(c, at) for p in flat for c in p.cubes]))
    for c, _ in (e for _, cubes in groups for e in cubes):
        if getattr(c, 'grow', None) is None and c.twin is not None:
            c.grow = getattr(c.twin, 'grow', None)
    trunk = next((cubes for name, cubes in groups if name == 'body_shell'), [])
    sets = [(cubes, [], INNER.get(name, 0)) for name, cubes in groups] + [(cubes, trunk, 0) for name, cubes in groups if name in PIVOTS]
    was = {id(c): tuple(_reach(c, a, s) for a in range(3) for s in (-1, 1)) for _, cubes in groups for c, _ in cubes}
    first = lambda c, at, axis, side: at[axis] + was[id(c)][2 * axis + (side > 0)]
    holed = {id(c) for _, cubes in groups for c, _ in cubes if _holed(c, tex)}
    for _ in range(12):
        moved = False
        for own, under, inner in sets:
            everything = own + under
            pairs = [(a, b) for a in own for b in under] if under else [(own[j], own[i]) for j in range(len(own)) for i in range(j)]
            for (c, at), (d, dat) in pairs + [(b, a) for a, b in pairs]:
                for axis, side in ((k, s) for k in range(3) for s in (-1, 1)) if id(c) in holed else ():
                    gap = side * (_reach(c, axis, -side, at) - _reach(d, axis, side, dat))
                    if (side * _reach(d, axis, side) > 0 and -APART < gap < APART - 1e-3     # c lies outside d
                            and _drawn(c, axis, -side) and _drawn(d, axis, side)
                            and _bare(_reach(d, axis, side, dat), axis, side, (c, at), (d, dat), everything)):
                        moved = True
                        c.lo = tuple(v + (side * (APART - gap) if k == axis else 0) for k, v in enumerate(c.lo))
            for (c, at), (d, dat) in pairs:
                for axis in range(3):
                    for side in (-1, 1):
                        if not _drawn(c, axis, side) or not _drawn(d, axis, side) or (axis == 0 and side == inner):
                            continue
                        far = side * (first(c, at, axis, side) - first(d, dat, axis, side))
                        area = lambda q: math.prod(v for k, v in enumerate(q.size) if k != axis)
                        if far > 1e-3 or (far > -APART if under else far > -1e-3 and area(c) <= area(d)):
                            out, oat, low, lat = c, at, d, dat
                        elif under:
                            continue
                        else:
                            out, oat, low, lat = d, dat, c, at
                        need = APART - side * (_reach(out, axis, side, oat) - _reach(low, axis, side, lat))
                        if need < 1e-3:
                            continue
                        plane = max(side * _reach(out, axis, side, oat), side * _reach(low, axis, side, lat)) * side
                        if not _bare(plane, axis, side, (out, oat), (low, lat), everything):
                            continue
                        back = side * (first(low, lat, axis, -side) - first(out, oat, axis, -side))
                        steps = -APART < back < -1e-3       # behind it the other is the outer: one of them steps, whole, away
                        if steps and abs(first(out, oat, axis, side)) < abs(first(low, lat, axis, -side)):      # from the wearer
                            continue
                        moved = True
                        if len(out.faces) == 1 or steps:
                            out.lo = tuple(v + (side * need if k == axis else 0) for k, v in enumerate(out.lo))
                        else:
                            if axis == 0 and inner:             # a cube grows both ways: half of it, and half a step out
                                need /= 2
                                out.lo = (out.lo[0] + side * need, *out.lo[1:])
                            g = getattr(out, 'grow', None) or (0, 0, 0)
                            out.grow = tuple(round(v + (need if k == axis else 0), 4) for k, v in enumerate(g))
        if not moved:
            return
    raise ValueError('the layers of an armour do not come apart')


def _bare(plane: float, axis: int, side: int, a, b, cubes) -> bool:
    """Whether any of where two faces lie over each other is in sight: no other cube covers it."""
    u, v = (k for k in range(3) if k != axis)
    span = []
    for k in (u, v):
        lo = max(_reach(a[0], k, -1, a[1]), _reach(b[0], k, -1, b[1]))
        hi = min(_reach(a[0], k, 1, a[1]), _reach(b[0], k, 1, b[1]))
        if hi - lo < 0.45:      # an edge, no wider than the layers' own steps
            return False
        span.append((lo, hi))
    steps = [[lo + (hi - lo) * (i + 0.5) / 8 for i in range(8)] for lo, hi in span]
    for p in steps[0]:
        for q in steps[1]:
            spot = {axis: plane + side * 0.02, u: p, v: q}
            if not any(all(_reach(c, k, -1, at) < spot[k] < _reach(c, k, 1, at) for k in range(3))
                       for c, at in cubes if c is not a[0] and c is not b[0]):
                return True
    return False


def export(root) -> list:
    from .export import assets
    a = assets(root, 'guns', 'apoc_guns')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    built: dict[str, Model] = {}
    for name, fn in MODELS_3D.items():
        m = fn()
        tex, _ = m.paint(MODEL_SIZE)
        _apart(m, tex)
        built[name] = m
        out.append(tex.save(a / 'textures/models/armor' / f'{name}.png'))
    for name, variants in PATTERNS.items():
        base_uvs = [(c.uv, c.size) for _, c in built[name].cubes()]
        for pattern, fn in variants.items():
            pm = fn()
            tex, _ = pm.paint(MODEL_SIZE)
            assert [(c.uv, c.size) for _, c in pm.cubes()] == base_uvs, f'{name}__{pattern} UV layout mismatch'
            out.append(tex.save(a / 'textures/models/armor' / f'{name}__{pattern}.png'))
    out += _patterns(a)
    java_path = root / 'apoc-guns/src/main/java/dev/apoc/guns/client/ArmourModels.java'
    java_path.parent.mkdir(parents=True, exist_ok=True)
    java_path.write_text(generate_java(built), encoding='utf-8', newline='\n')
    out.append(java_path)
    return out
