"""apoc-raid's biological and medical loot: 21 flat 16x16 icons, and three collectibles with an icon and a 3D model.

The specimens keep to the infected's own colours (raw flesh, the blue-violet of a spell core); the instruments are the
hospital's: off-white plastic, steel, one accent. The three red ones stand on a table, flush on y = 0, their front to the
north, and each has an ``_active`` model for when it is played with:

  progenitor_strain_case  始祖毒株三联安瓿箱 — a titanium case with a window; active: open, three ampoules glowing
  artificial_heart        人工心脏 — twin titanium ventricles on a stand; active: the rotors spin up and glow
  ecmo_machine            体外膜肺机 — a cart with pump, oxygenator and lines; active: screen on, blood running
"""
from __future__ import annotations

import math
from typing import Callable

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .icons import art, ink_outline, keys
from .palette import Ramp, ramp
from .px import Canvas, Colour, h01
from .raid_expansion_icons import BLUE, BRASS, BRIGHT_RED, GLASS, ICE_CYAN, SAFETY_ORANGE, SILVER, YELLOW

FLESH = ramp('flesh', '#2e0c14', '#54161f', '#7f2630', '#ab3f45', '#cf655f', '#e89583', '#f8c6ae')
SERUM = ramp('serum', '#4a3212', '#7a5a1e', '#ab8a36', '#d3b75a', '#ecd98a', '#faf0c0')
SCREEN = ramp('screen', '#07130f', '#0c241b', '#12442f', '#1d7a4d', '#35bd72', '#8af0b0', '#d8ffe4')
PLASTIC = ramp('plastic', '#3c434c', '#5c6670', '#838e97', '#aab4ba', '#cbd3d6', '#e4e9ea', '#f7f9f8')
AGAR = ramp('agar', '#5a3a2c', '#8c6048', '#b98a68', '#d9b18c', '#eed2b2', '#fae9d2')
VIOLET = P.AMETHYST
TITANIUM = ramp('titanium', '#23262c', '#3a3f48', '#565d68', '#767e8a', '#99a1ac', '#bcc3cb', '#dde2e7', '#f5f7f9')
RUBBER = P.CHARCOAL


# =======================================================================================================================
# Specimens
# =======================================================================================================================

def contaminated_swab() -> Canvas:
    """A capped transport tube, a throat swab standing in it, its cotton gone violet."""
    return art("""
................
...........43...
..........4432..
.........G4321..
........GF321...
.......GFeFE....
......GFeFE.....
.....GFeFE......
....GFeFE.......
...GFwvFE.......
..GFwvuE........
..GwvvuE........
..Gvv5E.........
..GFEE..........
................
................
""", keys(None, GLASS, BRIGHT_RED, e=P.LINEN[6], w=VIOLET[6], v=VIOLET[5], u=VIOLET[3], **{'5': VIOLET[2]}))


def tissue_slide_box() -> Canvas:
    """A slide box with its lid off, the glass standing in rows, each with a stained smear."""
    return art("""
................
................
..GFGGFGGFGGFG..
..GFpqFGpFqpFG..
..GFqpFpqFpFFG..
..GFGpFGqFGqFG..
.fffffffffffffd.
.feeeeeeeeeeedc.
.feGGGGGGGGGedc.
.feG1G11G1GGedc.
.feGGGGGGGGFedc.
.feedddddddddcb.
.fddccccccccbbb.
..bbbbbbbbbbbb..
................
................
""", keys(P.VERDIGRIS, GLASS, RUBBER, p=FLESH[4], q=VIOLET[5]))


def infected_serum() -> Canvas:
    """A spun blood tube: a lavender stopper, serum that has turned, the red cells packed below."""
    return art("""
................
.....5554.......
.....5443.......
.....4332.......
......GF........
.....GssE.......
.....GssE.......
.....Gt6E.......
....WWWWWX......
....W1111X......
....WWWWWX......
.....GrqE.......
.....GrqE.......
.....GqpE.......
......FE........
................
""", keys(None, GLASS, VIOLET, s=VIOLET[6], t=SERUM[5], r=FLESH[3], q=FLESH[2], p=FLESH[1], W=PLASTIC[6], X=PLASTIC[4],
          **{'1': RUBBER[3]}))


def vein_culture_dish() -> Canvas:
    """A dish of agar from above, veins branching across it from one dark knot."""
    c = Canvas(16, 16)
    c.disc(8, 8, 6.6, GLASS[4])
    c.disc(7.6, 7.6, 6.0, GLASS[6])
    c.disc(8, 8, 5.4, AGAR[3])
    c.disc(7.4, 7.4, 4.4, AGAR[4])
    thick, thin = FLESH[2], FLESH[3]
    for x0, y0, x1, y1, col in ((9, 9, 5, 5, thick), (5, 5, 4, 7, thin), (5, 5, 7, 3, thin), (9, 9, 11, 6, thick),
                                (11, 6, 10, 4, thin), (11, 6, 12, 7, thin), (9, 9, 6, 10, thick), (6, 10, 4, 10, thin),
                                (6, 10, 6, 12, thin), (9, 9, 11, 11, thin), (9, 9, 9, 12, thin)):
        c.line(x0, y0, x1, y1, col)
    c.rect(8, 8, 9, 9, FLESH[1])
    c.put(8, 8, VIOLET[6])
    ink_outline(c)
    return c


def gland_fluid_ampoule() -> Canvas:
    """A flame-sealed ampoule, narrow at the neck, of something thick and pink that gives off light."""
    return art("""
.......G........
......GGF.......
......GFE.......
.......F........
......432.......
......GFE.......
.....GFFFE......
....GFrrqFE.....
....GrsrqpE.....
....GrtrqpE.....
....GrsrqpE.....
....GrrqqoE.....
....GqqppoE.....
....FqpponE.....
.....EEEEE......
................
""", keys(None, GLASS, BLUE, t=FLESH[6], s=FLESH[5], r=FLESH[4], q=FLESH[3], p=FLESH[2], o=FLESH[1], n=FLESH[0]))


def mutant_nerve_cord() -> Canvas:
    """A specimen jar: a length of spinal cord in formalin, crystals where its sheath was."""
    return art("""
................
....4443332.....
....3222221.....
....GFFFFFE.....
...GllwxllmE....
...GlwwxllmE....
...GllwxwwmE....
...GlvwxllmE....
...GwwwvxlmE....
...GlluvxwmE....
...GlvwxllmE....
...GllwxwlmE....
...GlwwxlwmE....
...GmmwxmmmE....
....FEEEEEE.....
................
""", keys(None, GLASS, RUBBER, l=SERUM[4], m=SERUM[3], w=AGAR[5], x=AGAR[3], v=P.MANA[3], u=P.MANA[4]))


def nest_stem_cells() -> Canvas:
    """A culture flask on its foot: pink medium, and a colony that has started up the walls."""
    return art("""
................
......5443......
......4332......
......GFFE......
.....GFFFFE.....
....GFFFFFFE....
...GFFFFFFuFE...
..GFuFFFFFvuFE..
..GuvFFFuFFvuE..
..GvvrrrvrrrvE..
..GvrsrvwvrsqE..
..GrsrvwxwvrqE..
..GrrqrvwvqqpE..
..GqqqqqqqqppE..
...EEEEEEEEEE...
................
""", keys(None, GLASS, SAFETY_ORANGE, r=FLESH[5], s=FLESH[6], q=FLESH[4], p=FLESH[3], u=VIOLET[4], v=VIOLET[3], w=VIOLET[2], x=P.MANA[5]))


def strain_cryotube() -> Canvas:
    """A cryogenic vial, violet screw cap, frost on the wall and cold running off it."""
    return art("""
................
.....65655......
.....54544......
.....54543......
.....43433......
....GGFFFFE.....
....GWWWWXE.....
....G1111XE.....
....GWWWWXE.....
....G111WXE.....
....GonnmmE.....
.o..GommlmE..n..
..n.GnmmllE.o...
.on..FEEEE.on.n.
..onnoonnonno...
................
""", keys(None, GLASS, VIOLET, W=PLASTIC[6], X=PLASTIC[4], o=ICE_CYAN[6], n=ICE_CYAN[5], m=ICE_CYAN[4], l=ICE_CYAN[3],
          **{'1': RUBBER[2]}))


def patient_zero_csf() -> Canvas:
    """A collection vial of clear fluid with a light in it, a morgue tag tied to its neck: a nought."""
    return art("""
................
...GFFE.........
...FEED.........
...EDDC.........
....HG..eed.....
...HGGFs...d....
...HxyFs.ttts...
...HxyyFttttts..
...HxyyFtt11tts.
...HxyzFt1tt1ts.
...HyyzFt1tt1ts.
...HyyzFt1tt1ts.
...HyzzFtt11tts.
...GFFF.sssssss.
................
................
""", keys(None, SILVER, None, H=GLASS[6], s=AGAR[2], t=AGAR[5], e=P.LINEN[4], d=P.LINEN[2],
                               x=P.MANA[6], y=P.MANA[5], z=P.MANA[4], **{'1': FLESH[1]}))


# =======================================================================================================================
# Instruments
# =======================================================================================================================

def infusion_set() -> Canvas:
    """A giving set in a loose coil: spike, drip chamber, a blue roller clamp on the line."""
    return art("""
................
...GG...........
...GF...........
..WWWWX.........
...GFE...FFFF...
...GFE..F....E..
...G6E.F..54..E.
...G5E.F..43..E.
....FE.F......E.
....F..F......E.
....F...F....E..
....F....EEEE...
.....F...E......
......FFE.......
................
................
""", keys(None, GLASS, BLUE, W=PLASTIC[6], X=PLASTIC[4], **{'6': ICE_CYAN[5], '5': ICE_CYAN[4]}))


def glass_thermometers() -> Canvas:
    """A box of mercury thermometers, three pulled up out of it: one stopped far too high."""
    return art("""
................
....G...G...G...
....G...G...r...
....G...G...r...
....G...r...r...
....r...r...r...
....r...r...r...
..fffffffffffe..
..feeeeeeeeedc..
..feGGG3GGGedc..
..feGG333GGedc..
..feGGG3GGGedc..
..fedddddddddc..
..dccccccccccb..
................
................
""", keys(P.TEAL, PLASTIC, None, r=BRIGHT_RED[3], **{'3': SCREEN[3]}))


def pulse_oximeter() -> Canvas:
    """A finger clip, its little screen still lit red."""
    return art("""
................
................
...GGGGGGGGGF...
..GFFFFFFFFFFE..
..GF00000000FE..
..GF0rrr0r00FE..
..GF000r0r00FE..
..GF00r00r0hFE..
..GF00000000FE..
..GFFFFFFFFFFE..
..EEEEEEEEEEED..
..11.........0..
..5444444444431.
..4333333333321.
...22222222221..
................
""", keys(None, PLASTIC, BLUE, r=BRIGHT_RED[4], h=BRIGHT_RED[2], **{'0': RUBBER[1], '1': RUBBER[2]}))


def blood_pressure_monitor() -> Canvas:
    """The monitor with its cuff rolled on top, the hose between them, dried blood on the cuff."""
    return art("""
................
...55555554.....
..5444444443....
..54333r3433.G..
..5433rr3433..G.
..5444444443..G.
...33333333...G.
.....G........G.
.....GGGGGGGGG..
..FFFFFFFFFFFE..
..F2222222FFFE..
..F2g2ggg2F3FE..
..F2g2g2g2F3FE..
..F2222222FFFE..
..EDDDDDDDDDDD..
................
""", keys(None, PLASTIC, P.NAVY, r=FLESH[2], g=SCREEN[5], **{'2': SCREEN[1], '3': BLUE[3], '5': P.NAVY[6], '4': P.NAVY[5]}))


def ophthalmoscope_set() -> Canvas:
    """The hand instrument, lens lit, with two of its ear specula beside it."""
    return art("""
................
...GFFF.........
..GF55FE........
..F5665E........
..F5655E...2....
..FE55ED..212...
...EEDDdb.212...
......dcb.212...
......ddcb.0....
...2...ddcb.....
..212...ddcb....
..212....ddcb...
..212.....ddcb..
...0.......dcb..
............bb..
................
""", keys(None, SILVER, None, b=P.IRON[2], c=P.IRON[4], d=P.IRON[6], **{'0': P.IRON[2], '1': P.IRON[6], '2': P.IRON[4], '5': SERUM[4], '6': SERUM[5]}))


def portable_centrifuge() -> Canvas:
    """A squat bench centrifuge, its glass lid up: six capped tubes in the ring of the rotor."""
    return art("""
................
.....777777.....
....78888887....
...GFFFFFFFFE...
..GF000rr000FE..
..F0oo0000vv0E..
..F00000H0000E..
..F0gg0000bb0E..
..GF000yy000FE..
..GGFFFFFFFFEE..
..GFFFFFFFFFFE..
..GF0000FF4FFE..
..GF0g0gFF3FFE..
..444444444443..
..EEDDDDDDDDDD..
...11......11...
""", keys(None, PLASTIC, P.TEAL, r=BRIGHT_RED[3], o=SAFETY_ORANGE[3], v=VIOLET[5], g=SCREEN[5], b=BLUE[3], y=YELLOW[3], H=SILVER[5],
                 **{'0': RUBBER[1], '1': RUBBER[3], '4': P.TEAL[5], '3': P.TEAL[4], '7': GLASS[5], '8': GLASS[3]}))


def infusion_pump() -> Canvas:
    """A volumetric pump: amber figures, a keypad, the line running through and out."""
    return art("""
................
.....7776.......
...GGGGGGGGGG...
..GFFFFFFFFFFE..
..GF0000000FFE..
..GF0a0aa0aFFE..
..GF0a0a0aaFFE..
..GF0000000FFE..
..GFFFFFFFFFFE..
..GF54F54F54FE..
..GF43F43F43FE..
..GEEEEEEEEEEE6.
..66666666666665
..EDDDDDDDDDDD6.
.............65.
................
""", keys(None, PLASTIC, BLUE, a=YELLOW[4], **{'0': RUBBER[1], '6': ICE_CYAN[5], '7': SILVER[5]}))


def portable_ultrasound() -> Canvas:
    """A tablet console, a grey fan of an image on it with two bright spots, the probe on its cord."""
    return art("""
................
.GFFFFFFFFFFE...
.F0000330000D...
.F0003443000D...
.F0034w44300D...
.F034444w430D...
.F0344w44430D...
.F0033444300D...
.F0000000000D...
.GEEEEEEEEEED...
.E5DD5DD5DD.GG..
.DDDDDDDD..GFFE.
..1.......GFFED.
..1......3FFED..
...1111113ED....
................
""", keys(None, PLASTIC, P.IRON, w=ICE_CYAN[6], **{'0': RUBBER[0], '1': RUBBER[3], '3': P.IRON[3], '4': P.IRON[6], '5': BLUE[3]}))


def vein_finder() -> Canvas:
    """The scanner head over a forearm: where its green light falls, the veins stand dark in the skin."""
    return art("""
................
...GGGGGGGGF....
..GFFFFFFFFFE...
..GF022220FFE...
...EED66DDDD....
.....e66e.......
....e6666e......
...e666666e.....
.SSTTUUUUUUTTT..
.SSTU1UU1U1UTTT.
.STTUU11U1UUTTS.
.RSTU1UU11U1TSS.
.RRSUU1UU1UUSSR.
..RRRRRRRRRRRR..
................
................
""", keys(None, PLASTIC, None, e=SCREEN[3], R=AGAR[1], S=AGAR[2], T=AGAR[3], U=SCREEN[5],
                 **{'0': RUBBER[1], '1': SCREEN[2], '2': BRIGHT_RED[3], '6': SCREEN[4]}))


def portable_ventilator() -> Canvas:
    """A ventilator with a carrying handle, pressure curves on the screen, the blue corrugated hose to a mask."""
    return art("""
................
....22222222....
...2........2...
..GGGGGGGGGGGF..
..GF00000000FE..
..GF0g00g00gFE..
..GFg0gg0gg0FE..
..GF0y0y0y0yFE..
..GF00000000FE..
..GF3FF4FF55FE..
..FEEEEEEE45ED..
...DDDDDDD54....
.WWW.....45.....
.WXX545454......
.WWW............
................
""", keys(None, PLASTIC, BLUE, g=SCREEN[5], y=YELLOW[4], W=GLASS[5], X=GLASS[3], **{'0': RUBBER[0], '2': RUBBER[4], '3': BRIGHT_RED[3]}))


# =======================================================================================================================
# For the nest
# =======================================================================================================================

def sampling_needle() -> Canvas:
    """A long coring needle on an orange grip, the empty vacuum tube seated behind it."""
    return art("""
................
..GGF...........
.GFFFE..........
.GFHFFE.........
.FFFHFFE........
..EFFHFFE.......
...EFFHF54......
....EFF5432.....
.....E54321.....
......4321G.....
.......21FGF....
..........EGF...
...........EGF..
............EG..
..............G.
................
""", keys(None, GLASS, SAFETY_ORANGE, H=GLASS[2]))


def living_sample() -> Canvas:
    """A clamped cylinder with a lump of the core in it, lit from inside and reaching for the glass."""
    return art("""
................
....554444443...
....443333332...
...GhhhhhhhhE...
...GhrhhqhrhE...
...GhqrqrrqhE...
...GqrstsrqhE...
...GhrtyytrqE...
...GqrsyytrhE...
...GhqrtsrqhE...
...GhqrqrqrhE...
...GrhhqhhqhE...
...GhhhhhhhhE...
....554444443...
....332222221...
................
""", keys(None, GLASS, BRASS, h=VIOLET[1], q=FLESH[2], r=FLESH[3], s=FLESH[4], t=FLESH[5], y=P.MANA[6]))


# =======================================================================================================================
# The three red ones: icons
# =======================================================================================================================

def icon_progenitor_strain_case() -> Canvas:
    """The case open: three ampoules in black foam, red, violet and green, a hazard band along the front."""
    return art("""
................
..GFFFFFFFFFFE..
..F0000000000D..
..F0Y1Y1Y1Y10D..
..F0000000000D..
..EEEEEEEEEEED..
..G1111111111E..
..F1rR1vV1gN1D..
..F1rR1vV1gN1D..
..F1RT1VT1NT1D..
..F1rR1vV1gN1D..
..F1111111111D..
..Y0Y0Y0Y0Y0Y0..
..EDDDDDDDDDDC..
................
................
""", keys(None, TITANIUM, RUBBER, Y=YELLOW[4], r=BRIGHT_RED[2], R=BRIGHT_RED[3], v=P.MANA[2], V=P.MANA[4], g=SCREEN[3], N=SCREEN[4], T=PLASTIC[6]))


def icon_artificial_heart() -> Canvas:
    """Two titanium ventricles with a lit ring each, a red graft and a blue one, the driveline trailing."""
    return art("""
................
.....443..32....
....4WWW..W2....
....3WXW.WWX....
.....WWEFWX.....
...GGFFEFFFE....
..GFFFFEF55FE...
..GFFFFEF5hFE...
..GF656EFFFFD...
..GF5h5EEFFFD...
..GF656FEFFFD...
...FFFFFEFFED...
....FFEEEED.0...
.....FEEED...0..
......EDD000.0..
..........000...
""", keys(None, TITANIUM, RUBBER, W=PLASTIC[6], X=PLASTIC[4], h=ICE_CYAN[2], **{'6': ICE_CYAN[4], '5': ICE_CYAN[5],
          '4': BRIGHT_RED[3], '3': BRIGHT_RED[2], '2': BLUE[3]}))


def icon_ecmo_machine() -> Canvas:
    """The cart: a monitor on its mast, dark blood going into the pump and bright blood out of the oxygenator."""
    return art("""
................
...FFFFFFFFFE...
...F0g00g000D...
...F0gg0ggg0D...
...F00y0y0y0D...
...EEEEEEEEED...
..b....EE....r..
..b.GGGEEGGG.r..
..b.G55FE3rGrr..
..bbG55rr3rG....
...GGFFFFFFGE...
...GFFFFFFFFE...
...G444444443...
...EEEEEEEEED...
...00......00...
................
""", keys(None, PLASTIC, BLUE, g=SCREEN[5], y=BRIGHT_RED[4], r=BRIGHT_RED[3], b=FLESH[2],
          **{'0': RUBBER[1], '3': BRIGHT_RED[1], '5': BLUE[4]}))


# =======================================================================================================================
# The three red ones: models
# =======================================================================================================================

MODEL_NS = 'apoc_raid:block/collectible/'


def _path(name: str, active: bool) -> str:
    return MODEL_NS + name + ('_active' if active else '')


def _edge(tx: Tx) -> int:
    """Light on the top and left edge of a face, dark on the bottom and right."""
    if tx.w < 3 and tx.h < 3:
        return 0
    if tx.j == 0 or tx.i == 0:
        return 1
    return -1 if tx.j == tx.h - 1 or tx.i == tx.w - 1 else 0


def _solid(col: Ramp, base: int, seed: str = '', noise: float = 0.06) -> Painter:
    """A plain material: bevelled, lighter on top, darker below, a little worn."""
    def paint(tx: Tx) -> Colour:
        i = base + _edge(tx) + (1 if tx.face == 'up' else -1 if tx.face == 'down' else 0)
        q = h01('medical_loot', seed, tx.face, tx.i, tx.j)
        return col[i + (1 if q < noise / 2 else -1 if q > 1 - noise / 2 else 0)]
    return paint


def _flat(colour: Colour) -> Painter:
    return lambda tx: colour


def _hazard(tx: Tx) -> Colour:
    """Yellow and black, slanting."""
    return YELLOW[4 if tx.j == 0 else 3] if (tx.i + tx.j) % 4 < 2 else RUBBER[1]


def _pane(tint: Colour, body: int = 40, rim: int = 130) -> Painter:
    """Clear plastic: a tint, an edge that catches the light, a streak across."""
    def paint(tx: Tx) -> Colour:
        if tx.edge == 0:
            return tint[0], tint[1], tint[2], rim
        if tx.i + tx.j in (3, 4):
            return 240, 248, 255, body + 60
        return tint[0], tint[1], tint[2], body
    return paint


AMPOULES = ((4.3, BRIGHT_RED, 1, 'wild'), (7.25, VIOLET, 3, 'attenuated'), (10.2, SCREEN, 2, 'control'))
"""The three ampoules: where each lies, its colour and the darkest step of it."""


def block_progenitor_strain_case(active: bool = False) -> Block:
    """A titanium transport case. Shut, the ampoules show through the lid's window; open, the lid stands behind them."""
    b = Block(_path('progenitor_strain_case', active))
    x0, x1, z0, z1, rim = 1.8, 14.2, 3.4, 12.6, 4.6

    def front(tx: Tx) -> Colour:
        if 1 <= tx.j <= 2 and tx.face in ('north', 'south'):
            return _hazard(tx)
        return TITANIUM[4 + _edge(tx)]

    for x in (2.4, 12.4):                                                        # rubber feet
        for z in (4.0, 11.0):
            b.box((x, 0.0, z), (x + 1.2, 0.4, z + 1.0), _solid(RUBBER, 2, 'foot'), skip=('up',))
    b.box((x0, 0.4, z0), (x1, rim, z1), {'side': front, 'down': _solid(TITANIUM, 2, 'floor'), 'up': _solid(TITANIUM, 5, 'rim')})

    def foam(tx: Tx) -> Colour:
        return RUBBER[1 if (tx.i + tx.j) % 2 else 2]

    b.box((x0 + 0.7, rim, z0 + 0.7), (x1 - 0.7, rim + 0.05, z1 - 0.7), foam, only=('up',))

    # The ampoules on the foam, their tips to the back; each has a paper label.
    for at, col, dark, seed in AMPOULES:
        glow = [col[dark + i + (1 if active else 0)] for i in range(3)]

        def fluid(tx: Tx, glow=glow) -> Colour:
            return glow[2] if tx.face == 'up' and tx.i == 0 else glow[1 if tx.face == 'up' or tx.j == 0 else 0]

        w = 1.5
        b.box((at, rim + 0.05, 5.0), (at + w, rim + 1.35, 6.6), fluid, lit=active, skip=('down',))
        b.box((at - 0.03, rim + 0.05, 6.6), (at + w + 0.03, rim + 1.38, 7.8), _solid(PLASTIC, 5, 'label' + seed), skip=('down',))
        b.box((at, rim + 0.05, 7.8), (at + w, rim + 1.35, 9.0), fluid, lit=active, skip=('down',))
        b.box((at + 0.45, rim + 0.35, 9.0), (at + w - 0.45, rim + 1.0, 9.7), _solid(GLASS, 5, 'neck'), skip=('down',))
        b.box((at + 0.25, rim + 0.2, 9.7), (at + w - 0.25, rim + 1.15, 10.8), _solid(GLASS, 5, 'tip'), skip=('down',))

    # Handle and latches at the front.
    b.box((5.6, 2.2, 2.7), (6.3, 3.2, z0), _solid(RUBBER, 3, 'lug'), skip=('south',))
    b.box((9.7, 2.2, 2.7), (10.4, 3.2, z0), _solid(RUBBER, 3, 'lug'), skip=('south',))
    b.box((5.6, 2.3, 2.0), (10.4, 3.1, 2.7), _solid(RUBBER, 4, 'grip'))

    # The lid: four walls and a frame round a window. Open, it leans back past upright on its hinge.
    lid = b.part('lid', ('x', 104, (8, rim, z1))) if active else ''
    top = rim + 1.9
    wall = _solid(TITANIUM, 4, 'lid')
    y = rim + 0.06
    b.box((x0, y, z0), (x1, top, z0 + 0.7), wall, part=lid)
    b.box((x0, y, z1 - 0.7), (x1, top, z1), wall, part=lid)
    b.box((x0, y, z0 + 0.7), (x0 + 0.7, top, z1 - 0.7), wall, skip=('north', 'south'), part=lid)
    b.box((x1 - 0.7, y, z0 + 0.7), (x1, top, z1 - 0.7), wall, skip=('north', 'south'), part=lid)
    frame = _solid(TITANIUM, 5, 'frame')
    b.box((x0 + 0.7, top - 0.5, z0 + 0.7), (x1 - 0.7, top, z0 + 1.5), _hazard, only=('up', 'down', 'south'), part=lid)
    b.box((x0 + 0.7, top - 0.5, z1 - 1.5), (x1 - 0.7, top, z1 - 0.7), _hazard, only=('up', 'down', 'north'), part=lid)
    b.box((x0 + 0.7, top - 0.5, z0 + 1.5), (x0 + 1.7, top, z1 - 1.5), frame, only=('up', 'down', 'east'), part=lid)
    b.box((x1 - 1.7, top - 0.5, z0 + 1.5), (x1 - 0.7, top, z1 - 1.5), frame, only=('up', 'down', 'west'), part=lid)
    glass = b.sheet('glass', layer='minecraft:translucent')
    b.box((x0 + 1.7, top - 0.3, z0 + 1.5), (x1 - 1.7, top - 0.1, z1 - 1.5), _pane(ICE_CYAN[5]), only=('up', 'down'), sheet=glass, part=lid)
    for x in (3.4, 11.4):                                                        # latches, and the lead seal on the right one
        b.box((x, rim - 0.9, z0 - 0.35), (x + 1.2, rim + (0.05 if active else 0.9), z0), _solid(SILVER, 5, 'latch'), skip=('south',))
    b.box((11.6, rim - 1.8, z0 - 0.3), (12.4, rim - 0.95, z0), _solid(BRIGHT_RED, 3, 'seal'), skip=('south',))
    return b


def _rotor(active: bool) -> Painter:
    """A pump's window, three texels across: four blades round a hub, dull till it runs."""
    def paint(tx: Tx) -> Colour:
        across, down = tx.i - 1, tx.j - 1
        if across and down:
            return TITANIUM[3]
        if not across and not down:
            return TITANIUM[7]
        return ICE_CYAN[4 if active else 1]
    return paint


def block_artificial_heart(active: bool = False) -> Block:
    """A total artificial heart on a museum stand, its driveline coiled round to the controller."""
    b = Block(_path('artificial_heart', active))
    b.box((2.6, 0.0, 2.6), (13.4, 1.0, 13.4), _solid(RUBBER, 2, 'plinth'))
    b.box((3.2, 1.0, 3.2), (12.8, 1.3, 12.8), _solid(TITANIUM, 4, 'plate'), skip=('down',))
    b.box((5.2, 0.25, 2.45), (10.8, 0.8, 2.6), _solid(BRASS, 4, 'name'), only=('north', 'up', 'west', 'east'))
    b.box((7.3, 1.3, 7.6), (8.7, 4.2, 9.0), _solid(TITANIUM, 3, 'stem'), skip=('down', 'up'))

    # The heart hangs a little to one side, as in a chest: every box of it is in one part.
    h = b.part('heart', ('z', -14, (8, 7, 8)))
    shell = _solid(TITANIUM, 5, 'shell', 0.04)

    def ventricle(x: float, wide: float, low: float, high: float) -> None:
        """A rounded pump housing: a core, and slabs on each side of it that stop short of the edges."""
        z = 5.6
        deep = 4.8
        b.box((x, low + 0.7, z), (x + wide, high - 0.6, z + deep), shell, part=h)
        b.box((x + 0.6, low, z + 0.6), (x + wide - 0.6, low + 0.7, z + deep - 0.6), shell, skip=('up',), part=h)
        b.box((x + 0.6, high - 0.6, z + 0.6), (x + wide - 0.6, high, z + deep - 0.6), shell, skip=('down',), part=h)
        b.box((x + 0.5, low + 1.2, z - 0.5), (x + wide - 0.5, high - 1.1, z), shell, skip=('south',), part=h)
        b.box((x + 0.5, low + 1.2, z + deep), (x + wide - 0.5, high - 1.1, z + deep + 0.5), shell, skip=('north',), part=h)
        mid = (low + high) / 2
        b.box((x + wide / 2 - 1.5, mid - 1.5, z - 0.8), (x + wide / 2 + 1.5, mid + 1.5, z - 0.5),
              {'north': _rotor(active), 'all': _solid(TITANIUM, 3, 'ring')}, lit=active, skip=('south',), part=h)

    ventricle(3.7, 4.1, 4.2, 9.8)
    ventricle(8.2, 4.3, 3.4, 10.0)
    b.box((7.8, 4.4, 6.2), (8.2, 9.2, 9.8), _solid(RUBBER, 2, 'seam'), skip=('west', 'east'), part=h)
    b.box((12.5, 5.6, 6.8), (12.9, 8.2, 9.2), shell, skip=('west',), part=h)
    b.box((3.3, 5.8, 6.8), (3.7, 8.2, 9.2), shell, skip=('east',), part=h)

    def graft(tx: Tx) -> Colour:
        """Crimped white polyester."""
        return PLASTIC[(6 if tx.j % 2 == 0 else 4) - (1 if tx.i == tx.w - 1 else 0)]

    # The aorta goes up and arches over; the pulmonary graft stands in front of it; behind, an atrial cuff. Red is
    # oxygenated, blue is not: a coloured cuff at each root and a coloured mouth at each cut end.
    red, blue = _solid(BRIGHT_RED, 2, 'red', 0), _solid(BLUE, 2, 'blue', 0)
    b.box((8.4, 10.0, 6.6), (11.0, 11.0, 9.2), red, skip=('down',), part=h)
    b.box((8.7, 11.0, 6.9), (10.7, 13.4, 8.9), graft, skip=('down',), part=h)
    b.box((6.3, 11.8, 7.0), (8.7, 13.6, 8.8), graft, skip=('east',), part=h)
    b.box((5.7, 11.5, 6.7), (6.3, 13.9, 9.1), red, part=h)
    b.box((4.6, 9.8, 5.9), (7.0, 10.6, 8.3), blue, skip=('down',), part=h)
    b.box((4.9, 10.6, 6.2), (6.7, 11.3, 8.0), graft, skip=('down', 'up'), part=h)
    b.box((4.6, 11.3, 5.9), (7.0, 11.8, 8.3), blue, part=h)
    b.box((11.2, 9.4, 8.4), (12.4, 10.9, 9.6), red, skip=('down',), part=h)

    # Driveline and controller.
    cable = _solid(RUBBER, 3, 'cable')
    b.box((9.6, 1.3, 9.6), (10.3, 4.6, 10.3), cable, skip=('down',))
    b.box((10.3, 1.3, 9.6), (12.0, 1.9, 10.3), cable, skip=('down', 'west'))
    b.box((11.4, 1.3, 6.6), (12.0, 1.9, 9.6), cable, skip=('down', 'south'))

    def controller(tx: Tx) -> Colour:
        if tx.face == 'up' and tx.j == 1 and 1 <= tx.i <= tx.w - 2:
            return SCREEN[5] if active else SCREEN[1]
        return PLASTIC[4 + _edge(tx)]

    b.box((9.6, 1.3, 4.0), (12.4, 2.3, 6.6), controller, skip=('down',))
    b.box((10.0, 2.3, 5.6), (10.6, 2.5, 6.2), _flat(SCREEN[5] if active else BRIGHT_RED[2]), lit=active, skip=('down',))
    return b


def _trace(active: bool) -> Painter:
    """The monitor: two curves and figures, or nothing."""
    def paint(tx: Tx) -> Colour:
        if tx.edge == 0:
            return PLASTIC[4 if tx.j == 0 else 3]
        if not active:
            return SCREEN[1] if tx.i + tx.j == 4 else SCREEN[0]
        i, j = tx.i - 1, tx.j - 1
        if j == (0 if i % 4 == 1 else 1) and i < tx.w - 5:
            return SCREEN[5]
        if j == 2 - (i % 3 == 0) + 1 and i < tx.w - 5:
            return BRIGHT_RED[4]
        if i >= tx.w - 4 and j % 2 == 0:
            return YELLOW[4]
        return SCREEN[0]
    return paint


def block_ecmo_machine(active: bool = False) -> Block:
    """The cart: a cabinet on castors, a monitor on a mast, and at the front the pump, the oxygenator and the lines."""
    b = Block(_path('ecmo_machine', active))
    dark, bright = FLESH, BRIGHT_RED                                             # blood before the oxygenator, and after it
    for x in (2.4, 11.8):
        for z in (3.0, 11.2):
            b.box((x, 0.0, z), (x + 1.8, 1.2, z + 1.8), _solid(RUBBER, 2, 'castor'))
    b.box((2.2, 1.2, 2.8), (13.8, 2.0, 13.2), _solid(PLASTIC, 4, 'base'))

    def cabinet(tx: Tx) -> Colour:
        if tx.face in ('north', 'south', 'west', 'east') and tx.j == 1:
            return BLUE[3]
        if tx.face == 'north' and tx.j == 3 and tx.i in (2, 4, 6):
            return SCREEN[4] if active else RUBBER[3]
        if tx.face in ('west', 'east') and tx.j >= 3 and 1 <= tx.i <= tx.w - 2 and tx.j % 2:
            return PLASTIC[2]
        return PLASTIC[5 + _edge(tx)]

    b.box((3.2, 2.0, 6.2), (12.8, 7.4, 12.6), cabinet, skip=('down',))
    b.box((3.0, 7.4, 6.0), (13.0, 7.9, 12.8), _solid(PLASTIC, 5, 'top'))
    b.box((7.4, 7.9, 9.8), (8.6, 11.4, 11.0), _solid(SILVER, 4, 'mast'), skip=('down',))

    monitor = b.part('monitor', ('x', 10, (8, 11.4, 9.8)))
    b.box((3.0, 10.4, 8.8), (13.0, 15.6, 10.2), {'north': _trace(active), 'all': _solid(PLASTIC, 4, 'monitor')}, part=monitor, lit=False)
    if active:
        b.plane((3.9, 11.3, 8.75), (12.1, 14.7, 8.75), 'north', _glow_trace, lit=True, part=monitor)

    # The centrifugal pump, right of the middle: a drive with a clear head on it, the rotor inside.
    b.box((3.6, 3.0, 4.0), (6.8, 6.2, 6.2), _solid(TITANIUM, 3, 'drive'), skip=('south',))

    def head(tx: Tx) -> Colour:
        dx, dy = tx.i + 0.5 - tx.w / 2, tx.j + 0.5 - tx.h / 2
        if math.hypot(dx, dy) > tx.w / 2:
            return TITANIUM[2]
        return SILVER[6] if abs(dx) < 1 and abs(dy) < 1 else bright[2 if (tx.i + tx.j) % 2 == 0 else 1] if active else dark[2]

    b.box((3.9, 3.3, 3.3), (6.5, 5.9, 4.0), {'north': head, 'all': _solid(dark, 3, 'head')}, lit=active, skip=('south',))

    # The oxygenator: a block of hollow fibre stood on its corner, blue where the blood comes in, red where it goes out.
    ox = b.part('oxygenator', ('z', 45, (10.4, 5.2, 4.6)))

    def fibre(tx: Tx) -> Colour:
        if tx.edge == 0:
            return PLASTIC[5]
        out = tx.i + (tx.h - 1 - tx.j) < tx.w - 1
        return bright[3 if active else 2] if out else BLUE[3 if active else 2]

    b.box((8.6, 3.4, 3.4), (12.2, 7.0, 5.8), {'north': fibre, 'south': fibre, 'all': _solid(PLASTIC, 5, 'ox')}, part=ox)
    b.box((9.8, 4.6, 5.8), (11.0, 5.8, 6.2), _solid(SILVER, 3, 'bracket'), skip=('north', 'south'))

    def line(col: Ramp) -> Painter:
        """A clear line full of blood: a highlight along it, brighter when it runs."""
        def paint(tx: Tx) -> Colour:
            lit = tx.i == 0 if tx.h >= tx.w else tx.j == 0
            return col[(3 if active else 2) if lit else (2 if active else 1)]
        return paint

    # Venous: from over the left side down to the pump, and on under to the oxygenator. Arterial: up and back over the right.
    b.box((1.5, 2.6, 4.2), (2.2, 9.4, 4.9), line(dark))
    b.box((1.5, 9.4, 4.2), (2.2, 10.1, 12.0), line(dark))
    b.box((2.2, 2.6, 4.2), (3.6, 3.3, 4.9), line(dark), skip=('west',))
    b.box((4.8, 2.3, 3.4), (5.5, 3.3, 4.0), line(dark), skip=('up',))
    b.box((5.5, 2.3, 3.4), (10.1, 3.0, 4.0), line(dark), skip=('west',))
    b.box((10.1, 2.3, 3.4), (10.8, 2.9, 4.0), line(dark), skip=('west',))
    b.box((10.1, 7.5, 4.2), (10.8, 9.0, 4.9), line(bright))
    b.box((10.8, 8.3, 4.2), (13.8, 9.0, 4.9), line(bright), skip=('west',))
    b.box((13.8, 8.3, 4.2), (14.5, 9.0, 12.0), line(bright), skip=())

    # The oxygen bottle on the side.
    b.box((13.0, 2.0, 7.6), (14.6, 6.8, 9.2), _solid(P.VERDIGRIS, 4, 'oxygen'), skip=('down',))
    b.box((13.4, 6.8, 8.0), (14.2, 7.6, 8.8), _solid(BRASS, 4, 'valve'), skip=('down',))
    return b


def _glow_trace(tx: Tx) -> Colour | None:
    """What shines on the monitor: the curves, apart from the glass."""
    if tx.i >= tx.w - 2:
        return YELLOW[4] if tx.j % 2 == 0 else SCREEN[0]
    if tx.j == (0 if tx.i % 3 == 1 else 1):
        return SCREEN[5]
    if tx.j == (2 if tx.i % 3 == 2 else 3):
        return BRIGHT_RED[4]
    return SCREEN[0]


# =======================================================================================================================
# Registry
# =======================================================================================================================

ITEMS: tuple[tuple[str, Callable[[], Canvas]], ...] = tuple((f.__name__, f) for f in (
    contaminated_swab, tissue_slide_box, infected_serum, vein_culture_dish, gland_fluid_ampoule, mutant_nerve_cord,
    nest_stem_cells, strain_cryotube, patient_zero_csf,
    infusion_set, glass_thermometers, pulse_oximeter, blood_pressure_monitor, ophthalmoscope_set, portable_centrifuge,
    infusion_pump, portable_ultrasound, vein_finder, portable_ventilator,
    sampling_needle, living_sample))

ICONS = {
    'progenitor_strain_case': icon_progenitor_strain_case,
    'artificial_heart': icon_artificial_heart,
    'ecmo_machine': icon_ecmo_machine,
}
BLOCKS = {
    'progenitor_strain_case': block_progenitor_strain_case,
    'artificial_heart': block_artificial_heart,
    'ecmo_machine': block_ecmo_machine,
}
COLLECTIBLE_IDS = tuple(BLOCKS)
HAS_ACTIVE = set(BLOCKS)


def self_test() -> None:
    assert len(ITEMS) == 21 and len(dict(ITEMS)) == 21
    for name, draw in (*ITEMS, *ICONS.items()):
        c = draw()
        assert (c.w, c.h) == (16, 16) and sum(c.opaque(x, y) for x in range(16) for y in range(16)) >= 40, name
    for name, build in BLOCKS.items():
        for active in (False, True):
            b = build(active)
            for child in b.build()[0].get('children', {'': b.build()[0]}).values():
                no_flicker(child['elements'])
            ends = [b._bounds(el, part) for _, el, part in b.elements]
            assert abs(min(e['from'][1] for e in ends)) < 1e-4 and max(e['to'][1] for e in ends) <= 16, name
