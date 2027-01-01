"""apoc-trade's nine merchants (#186): vanilla player skins, 64x64, wide arms, with the outer layer.

People of five factions (design doc, "商人与经济 Mod"), told apart across a room by main colour and by what the outer layer
builds on the same body; two of one faction share a mark:

  military    方舟军务处  navy         the armourer, guns: peaked cap, greatcoat, steel pauldron, a brass forearm
  outfitter   方舟军务处  olive        the outfitter: beret, plate carrier and pouches, knee pads; the office's navy, copper and badge
  sundries    方舟军务处  teal         the storekeeper: loupe goggles, shop coat full of pockets, a tape measure; the same mark
  mechanic    方舟军务处  yellow       the mechanic: headset, coverall and drop harness; the office's navy, copper and badge
  mages       魔术结社    violet       the researcher: hood, shoulder cape, robe to the floor, a porcelain doll's hand
  clinic      教会医疗团  white + red  the sister: veil, red stole, surgical apron
  scavengers  拾荒者工会  rust         the broker: goggles and respirator, a cloak over one shoulder, a road-sign pauldron
  farm        后勤农场    green        the cook: straw hat, ginger braids, knitted jumper, linen apron
  smith       后勤农场    soot black   the smith: bald and bearded, bare arms, a hide apron; the cook's green

Nobody wears a red cross or a red plus (protected emblems): the church's sign is a ring. Nothing purple sits on a
forehead either: that is the infected's spell core.
"""
from __future__ import annotations

from . import palette as P
from .palette import Ramp, ramp
from .px import CLEAR, Canvas, Colour, h01
from .skin import BODY, HAT, HEAD, JACKET, LEFT_ARM, LEFT_LEG, LEFT_PANTS, LEFT_SLEEVE, RIGHT_ARM, RIGHT_LEG, \
    RIGHT_PANTS, RIGHT_SLEEVE, Part

# --- Colours the living need that nothing else in the mod does -------------------------------------

FAIR = ramp('skin_fair', '#5e3a36', '#8a5a50', '#b98273', '#d8a491', '#ebc0ac', '#f5d5c3', '#fce8da')
TAN = ramp('skin_tan', '#4a2c20', '#6c4431', '#8f6047', '#ad7b5c', '#c59573', '#d8ae8b', '#e7c6a7')
DEEP = ramp('skin_deep', '#25130f', '#3b2119', '#543126', '#6e4535', '#875a45', '#9f7058', '#b7896f')
RUDDY = ramp('skin_ruddy', '#5f3326', '#864e3b', '#b07057', '#cf9173', '#e3ad8c', '#efc6a8', '#f7dcc5')

MARINE = ramp('marine', '#0d111c', '#141b2b', '#1d273c', '#293650', '#374866', '#4a5d7e', '#667a9b')
VIOLET = ramp('violet', '#1a1030', '#2a1a4b', '#3d2868', '#533a87', '#6c50a4', '#8a6fbf', '#ad97d8')
SNOW = ramp('snow', '#727b87', '#969fa9', '#b6bdc5', '#d0d5da', '#e3e6e9', '#f1f3f4', '#fcfdfd')
SCARLET = ramp('scarlet', '#4b0f15', '#70161d', '#971f27', '#bc2c34', '#d24b4d', '#e57c77')
EMBER = ramp('ember', '#3b180d', '#5b2612', '#82391a', '#aa5024', '#c96a33', '#df894d', '#efb07c')
HAZARD = ramp('hazard', '#4f3c10', '#7a5e17', '#a98420', '#d2a92e', '#ecc94e', '#f7e08a')
SIGNAL = ramp('signal', '#553d0e', '#835f16', '#b4861f', '#dda52c', '#f0c146', '#f9de85')
LEAF = ramp('leaf', '#1c2a14', '#2a3e1c', '#3b5627', '#506f35', '#698a48', '#85a561', '#a6c184')
STRAW = ramp('straw', '#503b18', '#755822', '#9b7831', '#be9a48', '#d6b866', '#e8d18d', '#f3e5b6')
GINGER = ramp('ginger', '#3f180c', '#602612', '#86391b', '#ab5228', '#c96f3c', '#df925d')
LILAC = ramp('lilac', '#3f375a', '#5a517c', '#7a709e', '#9b92bc', '#bcb5d5', '#d9d4e9', '#f0edf7')
PORCELAIN = ramp('porcelain', '#78727f', '#a29ca8', '#c5c0c8', '#dfdbdf', '#f1eeef', '#fbfaf9')
SOOT = ramp('soot', '#0f0d0c', '#191614', '#24201d', '#312c28', '#403933', '#544a41', '#6b5f52')
BRASS = ramp('brass', '#38260f', '#5a4019', '#826127', '#a98439', '#caa453', '#e3c67d', '#f4e5b2')


class Merchant:
    """A skin being painted: the six body cubes and the six outer ones, and cloth that shades itself."""

    def __init__(self, seed: str):
        self.seed = seed
        self.c = Canvas(64, 64)
        self.head, self.hat = Part(self.c, HEAD), Part(self.c, HAT)
        self.body, self.jacket = Part(self.c, BODY), Part(self.c, JACKET)
        self.ra, self.rs = Part(self.c, RIGHT_ARM), Part(self.c, RIGHT_SLEEVE)
        self.la, self.ls = Part(self.c, LEFT_ARM), Part(self.c, LEFT_SLEEVE)
        self.rl, self.rp = Part(self.c, RIGHT_LEG), Part(self.c, RIGHT_PANTS)
        self.ll, self.lp = Part(self.c, LEFT_LEG), Part(self.c, LEFT_PANTS)

    def r(self, *key) -> float:
        return h01('merchant', self.seed, *key)

    def cloth(self, part: Part, col: Ramp, base: int, rows: range, tag: str, *, folds: float = 0.2,
              rough: float = 0.1) -> None:
        """Cloth round the strip's rows: lit at the top row, dark at the last, darker where a face turns away at its
        edges, with a few long vertical folds. {@code rough} is how often a texel strays a step."""
        for s in range(part.strip_w):
            face, x = part.face_of(s)
            w = part.cube.w if face in ('front', 'back') else part.cube.d
            fold = 0 < x < w - 1 and self.r(tag, 'fold', s) < folds
            f0 = rows.start + 1 + int(self.r(tag, 'f0', s) * max(1, len(rows) // 3))
            f1 = rows.stop - 1 - int(self.r(tag, 'f1', s) * max(1, len(rows) // 3))
            for y in rows:
                i = base
                if y == rows.start:
                    i += 1
                elif y == rows.stop - 1:
                    i -= 1
                if w > 4 and x in (0, w - 1) and y != rows.start:
                    i -= 1
                if fold and f0 <= y <= f1:
                    i -= 1
                q = self.r(tag, 'q', s, y)
                i += 1 if q < rough * 0.4 else (-1 if q > 1 - rough * 0.6 else 0)
                part.strip(s, y, col[i])

    def lid(self, part: Part, col: Ramp, i: int, tag: str, *, bottom: int | None = None) -> None:
        """A cube's top, and its bottom too when given an index."""
        for x in range(part.cube.w):
            for z in range(part.cube.d):
                part.top(x, z, col[i - (self.r(tag, 'top', x, z) < 0.15)])
                if bottom is not None:
                    part.bottom(x, z, col[bottom])

    def ring(self, part: Part, y: int, col: Ramp, i: int) -> None:
        """One row all the way round."""
        for s in range(part.strip_w):
            part.strip(s, y, col[i])

    def skin(self, part: Part, col: Ramp, rows: range, tag: str, base: int = 4) -> None:
        for s in range(part.strip_w):
            for y in rows:
                i = base + (y == rows.start) - (y == rows.stop - 1)
                part.strip(s, y, col[i - (self.r(tag, s, y) < 0.08)])

    def bare_head(self, col: Ramp, base: int = 4) -> None:
        """Skin all over the head, lit from above, the face rounded at its edges."""
        for s, y in self.head.each_strip():
            face, x = self.head.face_of(s)
            i = base + (y <= 2) - (y >= 7)
            if face == 'front' and x in (0, 7):
                i -= 1
            self.head.strip(s, y, col[i])
        for x in range(8):
            for z in range(8):
                self.head.top(x, z, col[base + 1])
                self.head.bottom(x, z, col[base - 2])


def art(face, rows: str, key: dict[str, Colour], x0: int = 0, y0: int = 0) -> None:
    """Paints a picture of letters on a face: one row per line, '.' leaves what is there."""
    for y, row in enumerate(rows.strip('\n').splitlines()):
        for x, ch in enumerate(row.strip()):
            if ch != '.':
                face(x0 + x, y0 + y, key[ch])


# --- 方舟军务处: the quartermaster -----------------------------------------------------------------

def military() -> Canvas:
    t = Merchant('military')
    sk, coat = TAN, MARINE
    t.bare_head(sk)
    grey = P.HAIR_GREY
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        front = face == 'front'
        ear = (face == 'right' and x >= 5) or (face == 'left' and x <= 2)
        if not front and (y <= 2 or (y <= 5 and not ear) or (face == 'back' and y <= 6)):
            t.head.strip(s, y, grey[3 + (t.r('hair', s, y) < 0.3) - (y >= 5)])
    for side, e in ((t.head.right, (4, 5)), (t.head.left, (3, 2))):
        side(e[1], 3, grey[3])                             # sideburn
        side(e[1], 4, grey[2])
        side(e[0], 4, sk[2])                               # ear
        side(e[0], 5, sk[3])
    art(t.head.front, '''
        hhhhhhhh
        hssssssh
        dddddddd
        sBBddBBs
        lwusscwl
        lsSnnSsl
        sMMMMMMs
        gGGmmGGg
    ''', {'h': grey[3], 's': sk[4], 'd': sk[2], 'S': sk[5], 'l': sk[3], 'B': grey[2], 'w': SNOW[4], 'u': P.DENIM[4],
          'c': P.DENIM[4], 'n': sk[3], 'M': grey[5], 'g': grey[3], 'G': grey[4], 'm': (0x7A, 0x4A, 0x3C, 255)})
    t.head.front(3, 4, sk[5])                              # bridge of the nose
    t.head.front(4, 4, sk[4])
    t.head.front(5, 3, sk[5])                              # an old scar through the brow
    t.head.front(6, 5, sk[5])

    # The cap: crown, copper band, a black peak that shades the brow.
    for x in range(8):
        for z in range(8):
            rim = x in (0, 7) or z in (0, 7)
            t.hat.top(x, z, coat[4 if rim else 3])
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        t.hat.strip(s, 0, coat[4 if 0 < x < 7 else 3])
        t.hat.strip(s, 1, coat[3 if 0 < x < 7 else 2])
        t.hat.strip(s, 2, P.COPPER[4 if face == 'front' else 3])
    art(t.hat.front, '''
        .mmBBmm.
        .nBAABn.
        ccbBBbcc
        kKKKKKKk
    ''', {'m': coat[5], 'n': coat[3], 'B': BRASS[4], 'A': BRASS[6], 'b': BRASS[3], 'c': P.COPPER[4], 'k': P.CHARCOAL[1],
          'K': P.CHARCOAL[3]})
    for x in (2, 3):
        t.hat.front(x, 3, P.CHARCOAL[5])                   # light on the patent peak

    # The greatcoat, double-breasted, belt and cross strap.
    t.cloth(t.body, coat, 3, range(0, 12), 'coat')
    t.lid(t.body, coat, 4, 'coat', bottom=1)
    art(t.body.front, '''
        ..LsSL..
        .LLttLL.
        .fBtdBf.
        ..f.d.yo
        ..B.dB..
        ....d...
        ..B.dB..
        ....d...
        kkkAakkk
        KKKabKKK
        ....d...
        ....d...
    ''', {'L': coat[5], 's': P.LINEN[5], 'S': P.LINEN[4], 't': P.CHARCOAL[1], 'f': coat[4], 'B': BRASS[4], 'd': coat[1],
          'y': SCARLET[3], 'o': HAZARD[4], 'k': P.LEATHER[4], 'K': P.LEATHER[2], 'A': BRASS[5], 'a': BRASS[4],
          'b': BRASS[3]})
    for s in range(t.body.strip_w):
        face, x = t.body.face_of(s)
        if face != 'front':
            t.body.strip(s, 8, P.LEATHER[4 if 0 < x < 7 else 3])
            t.body.strip(s, 9, P.LEATHER[2])
    for x, y in ((0, 0), (1, 1), (1, 2), (2, 3), (3, 4), (3, 5), (4, 5), (5, 6), (6, 7)):
        t.body.front(x, y, P.LEATHER[4 if y < 4 else 3])   # cross strap, over one shoulder
    for y in range(8):
        t.body.back(min(7, 8 - y), y, P.LEATHER[3])
    # Back: pleat, half-belt buttons, vent.
    for y in (10, 11):
        t.body.back(3, y, coat[1])
    t.body.back(2, 8, BRASS[4])
    t.body.back(5, 8, BRASS[4])
    # Outer: standing collar with copper tabs, lapels standing proud, pocket flaps.
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face == 'front' and x in (3, 4):
            continue
        t.jacket.strip(s, 0, coat[5 if face == 'front' else 4])
    for x in (2, 5):
        t.jacket.front(x, 0, P.COPPER[4])
        t.jacket.front(x, 1, coat[5])
    for x in (1, 6):
        t.jacket.front(x, 1, coat[4])
        t.jacket.front(x, 2, coat[4])
    for x in (0, 1, 2, 5, 6, 7):
        t.jacket.front(x, 10, coat[4])
        t.jacket.front(x, 11, coat[2])
    for x in (1, 6):
        t.jacket.front(x, 10, BRASS[3])
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face in ('right', 'left') or (face == 'back' and x != 3):
            t.jacket.strip(s, 10, coat[3])
            t.jacket.strip(s, 11, coat[2])

    # Left arm: sleeve, gauntlet, and the steel pauldron on the outer layer.
    t.cloth(t.la, coat, 3, range(0, 9), 'la')
    t.lid(t.la, coat, 4, 'la')
    t.ring(t.la, 8, P.COPPER, 4)
    t.cloth(t.la, P.LEATHER, 3, range(9, 12), 'glove', folds=0)
    for x in range(4):
        for z in range(4):
            t.la.bottom(x, z, P.LEATHER[1])
            t.ls.top(x, z, P.IRON[5 + (x in (1, 2))])
    for s in range(t.ls.strip_w):
        face, x = t.ls.face_of(s)
        if face == 'right':                                # the side against the chest
            t.ls.strip(s, 0, P.IRON[4])
            continue
        edge = x in (0, 3) and face != 'left'
        t.ls.strip(s, 0, P.IRON[6])
        t.ls.strip(s, 1, P.IRON[5 - edge])
        t.ls.strip(s, 2, P.IRON[3])
        t.ls.strip(s, 3, P.IRON[5 - edge])
        t.ls.strip(s, 4, P.COPPER[4])
    for face in (t.ls.front, t.ls.back):
        face(1, 1, BRASS[4])
        face(2, 3, BRASS[4])
    for z in (0, 3):
        t.ls.left(z, 1, BRASS[4])
    art(t.ls.left, '''
        .cc.
        cAAc
        .cc.
    ''', {'c': P.COPPER[4], 'A': P.COPPER[6]}, 0, 0)

    # Right arm: the sleeve rolled above the elbow, a brass and steel forearm below.
    t.cloth(t.ra, coat, 3, range(0, 5), 'ra')
    t.lid(t.ra, coat, 4, 'ra')
    for s in range(t.rs.strip_w):
        t.rs.strip(s, 3, coat[5])
        t.rs.strip(s, 4, coat[3])
    for s in range(t.ra.strip_w):
        face, x = t.ra.face_of(s)
        mid = x in (1, 2)
        t.ra.strip(s, 5, BRASS[4 if mid else 3])           # elbow cup
        t.ra.strip(s, 6, P.CHARCOAL[2] if not mid else P.IRON[5])
        t.ra.strip(s, 7, P.IRON[5 if x == 1 else 3 if mid else 2])
        t.ra.strip(s, 8, P.IRON[5 if x == 1 else 3 if mid else 2])
        t.ra.strip(s, 9, BRASS[5 if mid else 3])           # wrist
        t.ra.strip(s, 10, P.IRON[4 if mid else 3])
        t.ra.strip(s, 11, P.IRON[4 if x in (0, 2) else 2])
    for z in (1, 2):
        t.ra.right(z, 7, BRASS[4])                         # piston rods
        t.ra.right(z, 8, BRASS[3])
    for x in range(4):
        for z in range(4):
            t.ra.bottom(x, z, P.IRON[2])

    # Legs: dark trousers, polished boots, the coat's skirts open down the front.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.CHARCOAL, 3, range(0, 7), tag)
        t.lid(leg, P.CHARCOAL, 3, tag)
        boots(t, leg, P.CHARCOAL, 7, tag, sole=P.LEATHER[1])
        t.cloth(over, coat, 3, range(0, 7), tag + 'skirt', folds=0.3)
        t.ring(over, 6, P.COPPER, 3)
        inner = over.left if leg is t.rl else over.right
        front_gap = 3 if leg is t.rl else 0
        for y in range(7):
            over.front(front_gap, y, CLEAR)
            for z in range(4):
                inner(z, y, CLEAR)
        for y in range(6):
            over.front(2 if leg is t.rl else 1, y, coat[4])
            over.back(0 if leg is t.rl else 3, y, coat[1])
    # A holster on the right hip.
    art(t.rp.right, '''
        .KK.
        .kAk
        .kk.
        .Kk.
    ''', {'K': P.LEATHER[2], 'k': P.LEATHER[4], 'A': BRASS[5]})
    return t.c


def boots(t: Merchant, leg: Part, col: Ramp, top: int, tag: str, sole: Colour) -> None:
    """Boots from row {@code top} down: a turned rim, a shine down the front, a sole."""
    for s in range(leg.strip_w):
        face, x = leg.face_of(s)
        leg.strip(s, top, col[4])
        for y in range(top + 1, 11):
            shine = face == 'front' and x == 1
            leg.strip(s, y, col[4 if shine else 2 - (y == 10) + (t.r(tag, 'boot', s, y) < 0.15)])
        leg.strip(s, 11, sole)
    for x in range(4):
        for z in range(4):
            leg.bottom(x, z, sole)


# --- 方舟军务处: the mechanic ---------------------------------------------------------------------

def mechanic() -> Canvas:
    t = Merchant('mechanic')
    sk, hair, suit, navy, strap = TAN, P.HAIR_DARK, SIGNAL, MARINE, P.CHARCOAL
    t.bare_head(sk, 5)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face != 'front' and (y <= 5 or face == 'back' and y <= 6):
            t.head.strip(s, y, hair[3 - (y >= 5) + (t.r('hair', s) < 0.3)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[4 - (t.r('crown', x, z) < 0.3)])
    art(t.head.front, '''
        hhHhhhHh
        hHhhHhhh
        hhshshhh
        hLLssLLh
        hEIssIEh
        hEissiEh
        sssmmsoo
        dssssooo
    ''', {'h': hair[3], 'H': hair[5], 's': sk[5], 'd': sk[4], 'L': hair[0], 'E': SNOW[5], 'I': (0x3B, 0x24, 0x18, 255),
          'i': (0x7C, 0x50, 0x2C, 255), 'm': (0xB4, 0x6A, 0x5A, 255), 'o': strap[4]})
    t.head.front(5, 7, sk[4])
    t.head.front(6, 6, sk[3])                              # the oil wiped across her cheek, thinning out
    # The headset: a yellow band over the crown, a cup on each ear, the microphone round to her mouth.
    for x in range(8):
        t.hat.top(x, 3, suit[4])
        t.hat.top(x, 4, suit[3])
    for side in (t.hat.right, t.hat.left):
        art(side, '''
            .yY.
            .yY.
            YYYY
            YkKY
            YkkY
            yyyy
        ''', {'k': strap[2], 'K': strap[5], 'y': suit[3], 'Y': suit[4]}, 2, 0)
    t.hat.left(1, 6, strap[3])
    t.hat.left(0, 6, strap[3])
    t.hat.front(7, 6, strap[3])
    t.hat.front(6, 6, strap[3])
    t.hat.front(5, 6, strap[5])

    # The coverall, yellow so a pod crew sees her, with the office's navy collar; a drop harness over it.
    t.cloth(t.body, suit, 3, range(0, 12), 'suit', folds=0.2)
    t.lid(t.body, suit, 4, 'suit', bottom=1)
    for y in range(2, 12):
        t.body.front(4, y, suit[1])                        # the zip
    # The office's brass badge on her chest; a pouch and two flares on the belt.
    art(t.jacket.front, '''
        nnN..Nnn
        .k....k.
        .k...Bk.
        .knN.bk.
        .knn..k.
        .kkCCkk.
        .k....k.
        .k....k.
        lllAAlll
        LLLaafLf
        ppp..r.r
        pPp..r.r
    ''', {'n': navy[4], 'N': navy[5], 'k': strap[3], 'r': SCARLET[3], 'f': SNOW[5], 'B': BRASS[6], 'b': BRASS[4],
          'C': P.COPPER[4], 'p': P.LEATHER[4], 'P': P.LEATHER[2], 'l': P.LEATHER[4], 'L': P.LEATHER[2], 'A': BRASS[5],
          'a': BRASS[3]})
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face != 'front':
            t.jacket.strip(s, 0, navy[4])
            t.jacket.strip(s, 8, P.LEATHER[4])
            t.jacket.strip(s, 9, P.LEATHER[2])
    for x in range(8):
        for z in range(4):
            if x in (0, 1, 6, 7) or z == 0:
                t.jacket.top(x, z, strap[4] if x in (1, 6) else navy[4])
    # Behind: the harness crosses, with the ring the pod's line clips to.
    art(t.jacket.back, '''
        nknnnnkn
        .kk..kk.
        ..kkkk..
        ...CC...
        ..CooC..
        ...CC...
        ..kkkk..
        .kk..kk.
    ''', {'n': navy[4], 'k': strap[3], 'C': P.COPPER[4], 'o': P.COPPER[1]})

    # Arms: navy at the shoulder over the office's copper band, then yellow to the big gloves.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        t.cloth(arm, suit, 3, range(0, 8), tag)
        t.lid(arm, suit, 4, tag)
        t.cloth(arm, navy, 3, range(8, 12), tag + 'glove', folds=0)
        t.cloth(sleeve, navy, 4, range(0, 3), tag + 'cap', folds=0, rough=0)
        t.lid(sleeve, navy, 5, tag + 'cap')
        t.ring(sleeve, 3, P.COPPER, 4)
        t.ring(sleeve, 7, suit, 4)                         # the cuff, turned back
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            if face in ('front', 'back') and x in (0, 2):
                arm.strip(s, 11, navy[1])
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, navy[2])

    # Legs: the coverall, harness straps round the thighs, knee pads, black boots with copper toes.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, suit, 3, range(0, 8), tag, folds=0.3)
        t.lid(leg, suit, 3, tag)
        boots(t, leg, strap, 8, tag, sole=strap[0])
        for x in range(4):
            leg.front(x, 10, P.COPPER[4 if x in (1, 2) else 3])
        t.ring(over, 1, strap, 3)
        t.ring(over, 7, P.COPPER, 3)
        art(over.front, '''
            .KK.
            KkkK
            KkkK
            .kk.
        ''', {'K': strap[4], 'k': strap[2]}, 0, 3)
    # A spanner down her right thigh.
    art(t.rp.right, '''
        i..i
        iIIi
        .iI.
        .iI.
        .iI.
        .iI.
        .ii.
    ''', {'i': P.IRON[5], 'I': P.IRON[6]})
    return t.c


# --- 方舟军务处: the outfitter ---------------------------------------------------------------------

def outfitter() -> Canvas:
    t = Merchant('outfitter')
    sk, hair, navy, rig, strap = DEEP, P.HAIR_DARK, MARINE, P.OLIVE, P.CHARCOAL
    t.bare_head(sk, 5)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        ear = (face == 'right' and x == 5) or (face == 'left' and x == 2)
        if face != 'front' and not ear and y <= (6 if face == 'back' else 4):
            t.head.strip(s, y, hair[2 + (s % 2) + (t.r('hair', s, y) < 0.2)])      # cornrows
    art(t.head.front, '''
        hhhhhhhh
        hsssSssh
        sssssSss
        sLLssLLs
        sWussuWs
        dssnSssd
        sssmmsss
        dssssssd
    ''', {'h': hair[3], 's': sk[5], 'S': sk[6], 'd': sk[4], 'L': hair[1], 'W': SNOW[5], 'u': (0x2A, 0x17, 0x10, 255),
          'n': sk[4], 'm': (0x8A, 0x45, 0x3D, 255)})
    # The beret, the office's navy, pulled down over one ear; its copper badge.
    for x in range(8):
        for z in range(8):
            t.hat.top(x, z, navy[4 + (2 <= x <= 5 and 1 <= z <= 5) - (t.r('felt', x, z) < 0.15)])
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        t.hat.strip(s, 0, navy[4])
        t.hat.strip(s, 1, navy[3])
        if face == 'left' or face == 'back' and x <= 3 or face == 'front' and x >= 5:
            t.hat.strip(s, 2, navy[2])
        if face == 'left' and 2 <= x <= 6:
            t.hat.strip(s, 3, navy[2])
    art(t.hat.front, '''
        ......cB
        ......Cb
    ''', {'c': P.COPPER[5], 'C': P.COPPER[3], 'B': BRASS[6], 'b': BRASS[4]}, -2)

    # A navy shirt under a plate carrier of olive webbing, its pouches full.
    t.cloth(t.body, navy, 3, range(0, 12), 'shirt')
    t.lid(t.body, navy, 4, 'shirt', bottom=1)
    for x, y in ((3, 0), (4, 0), (3, 1), (4, 1)):
        t.body.front(x, y, sk[4 - (y == 1)])                # open at the throat
    art(t.jacket.front, '''
        .wW..Ww.
        .wW..Ww.
        .rRRRRr.
        rRmmmmRr
        rRnnBnRr
        rwwwwwwr
        rRRRRRRr
        pPppPppP
        qQqqQqqQ
        qqqqqqqq
        kkkAAkkk
        KKKaaKKK
    ''', {'w': rig[3], 'W': rig[5], 'r': rig[3], 'R': rig[4], 'm': navy[5], 'n': navy[4], 'B': BRASS[5], 'p': rig[5],
          'P': rig[6], 'q': rig[3], 'Q': rig[2], 'k': strap[4], 'K': strap[2], 'A': P.COPPER[5], 'a': P.COPPER[3]})
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face in ('right', 'left'):
            for y in range(4, 9):
                t.jacket.strip(s, y, rig[4 if y in (4, 6, 8) else 2])               # the cummerbund
        if face != 'front':
            t.jacket.strip(s, 10, strap[4])
            t.jacket.strip(s, 11, strap[2])
    art(t.jacket.back, '''
        .wW..Ww.
        .wrHHrw.
        .rRRRRr.
        rRrRrRrr
        rwwwwwwr
        rRrRrRrr
        rwwwwwwr
        rRRRRRRr
        .rrrrrr.
    ''', {'w': rig[3], 'W': rig[5], 'r': rig[3], 'R': rig[4], 'H': strap[4]})

    # Sleeves turned back over the forearm, the office's copper band above; coyote gloves.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        t.cloth(arm, navy, 3, range(0, 6), tag)
        t.lid(arm, navy, 4, tag)
        t.ring(sleeve, 2, P.COPPER, 4)
        t.ring(sleeve, 5, navy, 5)
        t.ring(sleeve, 6, navy, 3)
        t.skin(arm, sk, range(6, 9), tag + 'skin', 5)
        t.cloth(arm, P.WORK, 4, range(9, 12), tag + 'glove', folds=0)
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, P.WORK[2])
    art(t.ls.left, '''
        .cc.
        cAAc
    ''', {'c': navy[5], 'A': BRASS[5]}, 0, 0)

    # Legs: olive trousers, hard knee pads, boots; a tape of sizes hangs at the left hip, a pouch at the right.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, rig, 2, range(0, 8), tag, folds=0.3)
        t.lid(leg, rig, 3, tag)
        boots(t, leg, P.WORK, 8, tag, sole=P.LEATHER[1])
        art(over.front, '''
            .kk.
            kKKk
            kKKk
            .kk.
        ''', {'K': strap[5], 'k': strap[3]}, 0, 3)
        t.ring(over, 7, rig, 4)
    art(t.rp.right, '''
        .PP.
        pPPp
        pqqp
        pqqp
    ''', {'P': rig[6], 'p': rig[4], 'q': rig[3]})
    art(t.lp.left, '''
        .yy.
        .yk.
        .yy.
        .yk.
        .yy.
        .yk.
    ''', {'y': HAZARD[4], 'k': strap[2]})
    return t.c


# --- 方舟军务处: the storekeeper -------------------------------------------------------------------

def sundries() -> Canvas:
    t = Merchant('sundries')
    sk, hair, navy, coat, strap = FAIR, P.HAIR_DUST, MARINE, P.TEAL, P.LEATHER
    t.bare_head(sk, 4)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        ear = (face == 'right' and x == 5) or (face == 'left' and x == 2)
        if face != 'front' and not ear and y <= (6 if face == 'back' else 5):
            t.head.strip(s, y, hair[4 + (t.r('hair', s, y) < 0.35) - (y >= 5)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[4 + (t.r('crown', x, z) < 0.3)])
    art(t.head.front, '''
        hHhhHhHh
        hhHshhhh
        hsssshsh
        sLLssLLs
        sWgssgWs
        fssnssfs
        sfsmMsfs
        dsssssds
    ''', {'h': hair[4], 'H': hair[5], 's': sk[4], 'L': hair[3], 'W': SNOW[5], 'g': P.VERDIGRIS[3], 'f': sk[3], 'n': sk[3],
          'm': (0xA8, 0x5C, 0x50, 255), 'M': (0xBF, 0x74, 0x64, 255), 'd': sk[3]})
    # Loupe goggles on a strap, pushed up on the brow: one brass lens, one longer.
    t.ring(t.hat, 1, strap, 3)
    art(t.hat.front, '''
        .BBBkBB.
        kBgGBkgB
        .BBBkBB.
    ''', {'B': BRASS[4], 'g': P.VERDIGRIS[5], 'G': SNOW[6], 'k': strap[2]}, 0, 0)
    t.hat.front(1, 0, BRASS[6])
    t.hat.front(5, 0, BRASS[6])

    # A linen shirt and the office's navy tie; over them a shop coat, all pockets.
    t.cloth(t.body, P.LINEN, 4, range(0, 12), 'shirt')
    t.lid(t.body, coat, 4, 'coat', bottom=1)
    for y in range(1, 8):
        t.body.front(3, y, navy[4 - (y % 3 == 0)])
        t.body.front(4, y, navy[3])
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        for y in range(12):
            if face == 'front' and x in (3, 4) or face == 'front' and y < 3 and x in (2, 5):
                continue
            fold = face == 'back' and x in (2, 5) and y > 2
            t.jacket.strip(s, y, coat[4 + (y == 0) - fold - (y == 11) - (t.r('coat', s, y) < 0.1)])
    art(t.jacket.front, '''
        CC....CC
        .C....C.
        ........
        cPPk.cBb
        .ppI..bB
        .ppi....
        ........
        cPPPcPPP
        .ppp.ppp
        .ppp.ppp
    ''', {'C': coat[6], 'c': coat[3], 'P': coat[6], 'p': coat[2], 'k': HAZARD[4], 'I': P.IRON[6], 'i': SCARLET[3],
          'B': BRASS[6], 'b': P.COPPER[4]})
    t.ring(t.jacket, 6, strap, 4)                            # the belt of his coat, its copper buckle
    t.jacket.front(3, 6, P.COPPER[5])
    t.jacket.front(4, 6, P.COPPER[4])
    # The tape measure round his neck.
    for y in range(0, 6):
        t.jacket.front(2, y, HAZARD[5 - (y % 2)])
    for y in range(0, 4):
        t.jacket.front(5, y, HAZARD[5 - (y % 2)])
    for x in range(2, 6):
        t.jacket.back(x, 0, HAZARD[4])

    # Sleeves shoved to the elbow, the office's copper band; ink on his fingers, a watch.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        t.cloth(arm, coat, 4, range(0, 6), tag)
        t.lid(arm, coat, 5, tag)
        t.ring(sleeve, 2, P.COPPER, 4)
        t.ring(sleeve, 5, coat, 6)
        t.ring(sleeve, 6, coat, 3)
        t.skin(arm, sk, range(6, 12), tag + 'skin', 4)
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            if face in ('front', 'back') and x in (0, 2):
                arm.strip(s, 11, sk[2])
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, sk[2])
    t.ra.front(1, 11, navy[3])
    t.ra.front(1, 10, sk[3])
    t.ring(t.la, 9, strap, 3)
    t.la.front(1, 9, BRASS[6])
    t.la.front(2, 9, BRASS[4])

    # Legs: the coat's skirts to the knee, open in front; plain trousers, worn shoes.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.CHARCOAL, 3, range(0, 9), tag, folds=0.3)
        t.lid(leg, P.CHARCOAL, 3, tag)
        boots(t, leg, strap, 9, tag, sole=strap[0])
        t.cloth(over, coat, 3, range(0, 6), tag + 'skirt', folds=0.3)
        t.ring(over, 5, coat, 2)
        inner = over.left if leg is t.rl else over.right
        gap = 3 if leg is t.rl else 0
        for y in range(6):
            over.front(gap, y, CLEAR)
            for z in range(4):
                inner(z, y, CLEAR)
    # Screwdrivers and a brush in the long pocket at his right.
    art(t.rp.right, '''
        .rIy
        .rIy
        cPPP
        .ppp
        .ppp
    ''', {'r': SCARLET[3], 'I': P.IRON[6], 'y': HAZARD[4], 'c': coat[3], 'P': coat[6], 'p': coat[2]})
    return t.c


# --- 魔术结社: the researcher ----------------------------------------------------------------------

def mage() -> Canvas:
    t = Merchant('mage')
    sk, hair, robe = FAIR, LILAC, VIOLET
    gold, rune = BRASS, P.MANA
    t.bare_head(sk, 5)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face != 'front':
            t.head.strip(s, y, hair[4 - (y >= 5) - (t.r('hair', s) < 0.3) + (y == 1)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[4 - ((x + z) % 4 == 0)])
    art(t.head.front, '''
        hHhHHhHh
        hHhHhhHh
        hhshshHh
        hLLssLLh
        gwVssVwg
        gwvssvwg
        gbsmmsbg
        fgssssgf
    ''', {'h': hair[3], 'H': hair[5], 'g': hair[3], 'f': hair[2], 's': sk[5], 'L': hair[0], 'w': SNOW[6],
          'V': P.AMETHYST[2], 'v': P.AMETHYST[5], 'b': (0xEE, 0xB4, 0xA6, 255), 'm': (0xD2, 0x8A, 0x80, 255)})

    # The hood: deep, its rim written with runes.
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        for y in range(8):
            if face == 'front':
                continue
            rim = (face == 'right' and x == 7) or (face == 'left' and x == 0)
            i = 4 if y == 0 else 3 - (y >= 6)
            if not rim and t.r('hood', s, y) < 0.12:
                i -= 1
            t.hat.strip(s, y, rune[3 + (y % 2)] if rim else robe[i])
    for x in range(8):
        for z in range(8):
            t.hat.top(x, z, robe[4 if z >= 6 else 3 - (x in (3, 4) and z < 5)])
    art(t.hat.front, '''
        gGgGgGgG
        RR....RR
        R......R
        R......R
        R......R
        R......R
        r......r
        rr....rr
    ''', {'G': rune[4], 'g': rune[3], 'R': robe[4], 'r': robe[3]})
    for y in range(1, 7):
        t.hat.back(3, y, robe[2])                          # the seam down the back
        t.hat.back(4, y, robe[4])

    # The robe, open down the middle over a dark dress; its edges, hems and cuffs are written with runes.
    def trim(s: int) -> Colour:
        return rune[4 if s % 2 else 3]

    t.cloth(t.body, robe, 2, range(0, 12), 'robe', folds=0.3)
    t.lid(t.body, robe, 3, 'robe', bottom=1)
    art(t.body.front, '''
        ..rsSr..
        ..rDDr..
        ..RDDR..
        ..rDDr..
        ..RDDR..
        ..rDDr..
        ..RDDR..
        kkkAAkkk
        KKrDDrKK
        ..RDDR..
        ..rDDr..
        ..RDDR..
    ''', {'r': rune[3], 'R': rune[4], 'D': P.CHARCOAL[2], 's': sk[4], 'S': sk[5], 'k': P.LEATHER[4],
          'K': P.LEATHER[2], 'A': gold[5]})
    for s in range(t.body.strip_w):
        face, x = t.body.face_of(s)
        if face != 'front':
            t.body.strip(s, 7, P.LEATHER[4])
            t.body.strip(s, 8, P.LEATHER[2])

    # The shoulder cape, on the outer layer: a rune hem, a gem clasp, the hair falling out over it.
    def cape(part: Part, rows: int, tag: str, faces=('right', 'front', 'left', 'back')) -> None:
        for s in range(part.strip_w):
            face, x = part.face_of(s)
            if face in faces:
                for y in range(rows):
                    part.strip(s, y, robe[4 - (y >= 2) + (y == 0) - (t.r(tag, 'cape', s, y) < 0.15)])
                part.strip(s, rows, trim(s))
    cape(t.jacket, 4, 'body', ('right', 'front', 'left'))
    cape(t.jacket, 7, 'behind', ('back',))
    t.lid(t.jacket, robe, 4, 'behindcape')
    for x in (2, 3, 4, 5):
        t.jacket.top(x, 3, CLEAR)
    for y in range(5):
        for x in (3, 4):
            t.jacket.front(x, y, CLEAR)
    t.jacket.front(3, 0, gold[5])
    t.jacket.front(4, 0, gold[4])
    t.jacket.front(3, 1, P.AMETHYST[6])
    t.jacket.front(4, 1, P.AMETHYST[5])
    for x, end in ((2, 5), (5, 4)):
        for y in range(end):
            t.jacket.front(x, y, hair[5 - (y % 2) - (y == end - 1)])
    t.jacket.front(1, 0, hair[4])
    t.jacket.front(6, 0, hair[4])
    # The society's circle, behind.
    art(t.jacket.back, '''
        ..cc..
        .cwwc.
        cw..wc
        cw..wc
        .cwwc.
        ..cc..
    ''', {'c': rune[4], 'w': rune[2]}, 1, 0)
    for x, y in ((3, 2), (4, 3)):
        t.jacket.back(x, y, rune[6])
    for x, y in ((4, 2), (3, 3)):
        t.jacket.back(x, y, rune[5])

    # Arms: the cape over the shoulder, a wide sleeve that flares over the wrist.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        t.cloth(arm, robe, 2, range(0, 10), tag, folds=0.3)
        t.lid(arm, robe, 3, tag)
        cape(sleeve, 4, tag)
        t.lid(sleeve, robe, 4, tag + 'cape')
        for s in range(sleeve.strip_w):
            for y in range(7, 10):
                sleeve.strip(s, y, robe[3 - (y == 7) - (t.r(tag, 'flare', s, y) < 0.15)])
            sleeve.strip(s, 10, trim(s))
    t.skin(t.ra, sk, range(10, 12), 'hand', 5)
    # Her left hand is a doll's: porcelain, jointed at the wrist and knuckles.
    for s in range(t.la.strip_w):
        face, x = t.la.face_of(s)
        t.la.strip(s, 9, PORCELAIN[0])
        t.la.strip(s, 10, PORCELAIN[4])
        t.la.strip(s, 11, PORCELAIN[1] if x in (1, 3) else PORCELAIN[4])
    for x in range(4):
        for z in range(4):
            t.ra.bottom(x, z, sk[3])
            t.la.bottom(x, z, PORCELAIN[1])

    # Legs: the dark dress and boots, the robe's skirts open over them; a book of pages at her right hip.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.CHARCOAL, 2, range(0, 10), tag)
        t.lid(leg, robe, 2, tag)
        for s in range(leg.strip_w):
            leg.strip(s, 10, P.LEATHER[2])
            leg.strip(s, 11, P.LEATHER[0])
        for x in range(4):
            for z in range(4):
                leg.bottom(x, z, P.LEATHER[0])
        t.cloth(over, robe, 3, range(0, 10), tag + 'skirt', folds=0.4)
        for s in range(over.strip_w):
            over.strip(s, 8, rune[2 if s % 2 else 4])      # the hem's rune band: a key pattern, two rows tall
            over.strip(s, 9, rune[4])
            over.strip(s, 10, robe[1])
        inner = over.left if leg is t.rl else over.right
        edge, gap = (2, 3) if leg is t.rl else (1, 0)
        for y in range(11):
            for z in range(4):
                inner(z, y, CLEAR)
            over.front(gap, y, CLEAR)
            over.front(edge, y, rune[3 + (y % 2)])
    art(t.rp.right, '''
        .kk.
        pkAk
        pkkk
        pkkk
    ''', {'k': P.DENIM[2], 'A': gold[5], 'p': P.LINEN[5]}, 0, 0)
    return t.c


# --- 教会医疗团: the sister ------------------------------------------------------------------------

def clinic() -> Canvas:
    t = Merchant('clinic')
    sk, white, red = DEEP, SNOW, SCARLET
    t.bare_head(sk)
    art(t.head.front, '''
        dddddddd
        dSSSSSSd
        dSSSSSSd
        dLLssLLd
        dEIssIEd
        dsiSsisd
        dssmmssd
        ddssssdd
    ''', {'d': sk[2], 'S': sk[5], 's': sk[4], 'L': sk[0], 'E': white[4], 'I': (0x3A, 0x1E, 0x12, 255),
          'i': (0x8A, 0x55, 0x28, 255), 'm': (0x93, 0x45, 0x3E, 255)})
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face != 'front':
            t.head.strip(s, y, white[2])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, white[3])

    # The veil: a band across the brow with a red line, then cloth down over the shoulders.
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        for y in range(8):
            if face == 'front':
                continue
            fold = t.r('veil', s) < 0.3
            t.hat.strip(s, y, white[5 - (y >= 5) - fold])
    for x in range(8):
        for z in range(8):
            t.hat.top(x, z, white[6 if z >= 2 else 5])
    art(t.hat.front, '''
        WWWWWWWW
        wrrrrrrw
        w......w
        w......w
        w......w
        w......w
        w......w
        vv....vv
    ''', {'W': white[6], 'w': white[5], 'v': white[4], 'r': red[3]})
    for side in (t.hat.right, t.hat.left):
        for z in range(8):
            side(z, 1, red[3])
    for x in range(8):
        t.hat.back(x, 1, red[2 if x in (0, 7) else 3])

    # The habit, deep red; over it a white apron, and the church's red stole down its middle with a gold ring.
    t.cloth(t.body, red, 2, range(0, 12), 'habit', folds=0.25)
    t.lid(t.body, red, 2, 'habit', bottom=0)
    for s in range(t.body.strip_w):
        face, x = t.body.face_of(s)
        t.body.strip(s, 8, white[3])
    art(t.body.front, '''
        .wwaaww.
        .wrRRrw.
        .wrRRrw.
        .wrGGrw.
        .wGrrGw.
        .wGrrGw.
        .wrGGrw.
        .wrRRrw.
        hhrRRrhh
        .wrRRrw.
        .wrRRrw.
        .wrRRrw.
    ''', {'w': white[6], 'a': white[4], 'R': red[3], 'r': red[2], 'G': BRASS[5], 'h': white[4]})
    for x in (0, 7):
        for y in range(8):
            t.body.front(x, y, white[4])
    # Outer: the veil's fall, white, over shoulders and back; the apron's strings tied behind.
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        fold = t.r('fall', s) < 0.3
        rows = {'back': 7, 'right': 5, 'left': 5, 'front': 2}[face]
        if face == 'front' and 1 < x < 6:
            rows = 1
        for y in range(rows):
            t.jacket.strip(s, y, white[5 - fold - (y == rows - 1)])
    t.lid(t.jacket, white, 5, 'fall')
    for x in range(8):
        t.jacket.back(x, 6, red[3 if 0 < x < 7 else 2])    # a red line along the veil's hem
        t.jacket.back(x, 7, white[3])
    art(t.jacket.back, '''
        wwwwwwww
        ...ww...
        ...ww...
        ...w....
    ''', {'w': white[5]}, 0, 8)
    t.jacket.back(3, 8, white[3])
    t.jacket.back(4, 8, white[4])

    # Arms: white sleeves under the veil's fall, a red band above the elbow and another at the cuff.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        t.cloth(arm, white, 4, range(0, 10), tag, folds=0.3, rough=0.05)
        t.lid(arm, white, 5, tag)
        t.skin(arm, sk, range(10, 12), tag + 'hand', 5)
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            if x in (0, 2) and face in ('front', 'back'):
                arm.strip(s, 11, sk[2])
            for y in range(0, 3):
                sleeve.strip(s, y, white[6 - (t.r(tag, 'fall', s) < 0.3) - (y == 2)])
            sleeve.strip(s, 3, red[3 if x in (1, 2) else 2])
            sleeve.strip(s, 8, white[6])                   # the cuff, turned back
            sleeve.strip(s, 9, red[3 if x in (1, 2) else 2])
        t.lid(sleeve, white, 6, tag + 'fall')
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, sk[2])

    # Legs: the habit to the ankle, the apron and the stole's gold-tipped ends over it, dark boots.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, red, 1, range(0, 10), tag)
        t.lid(leg, red, 2, tag)
        for s in range(leg.strip_w):
            leg.strip(s, 9, P.CHARCOAL[3])
            leg.strip(s, 10, P.CHARCOAL[2])
            leg.strip(s, 11, P.CHARCOAL[0])
        for x in range(4):
            for z in range(4):
                leg.bottom(x, z, P.CHARCOAL[0])
        t.cloth(over, red, 2, range(0, 9), tag + 'skirt', folds=0.4)
        inner = over.left if leg is t.rl else over.right
        for y in range(12):
            for z in range(4):
                inner(z, y, CLEAR)
        for y in range(0, 8):
            for x in range(4):
                over.front(x, y, white[(6 if x == 1 else 5) - 2 * (y == 7) - (t.r(tag, 'apron', x, y) < 0.1)])
        mid, edge = (3, 2) if leg is t.rl else (0, 1)
        for y in range(0, 5):
            over.front(mid, y, red[3])
            over.front(edge, y, red[2])
        over.front(mid, 5, BRASS[4])
        over.front(edge, 5, BRASS[3])
    # Holy water at the left hip.
    art(t.lp.left, '''
        .b..
        gGg.
        gcg.
        ggg.
    ''', {'b': P.LEATHER[2], 'g': (0x8F, 0xC7, 0xD4, 255), 'G': (0xD6, 0xF1, 0xF5, 255), 'c': (0xB4, 0xE0, 0xE8, 255)})
    return t.c


# --- 拾荒者工会: the broker ------------------------------------------------------------------------

def scavenger() -> Canvas:
    t = Merchant('scavenger')
    sk, hair, cloak, coat = TAN, P.WOOD, EMBER, P.LEATHER
    t.bare_head(sk)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face != 'front' and (y <= 5 or face == 'back'):
            t.head.strip(s, y, hair[2 + (t.r('hair', s, y) < 0.3) - (y >= 5)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[3 - (t.r('crown', x, z) < 0.4)])
    for side, e in ((t.head.right, (4, 3)), (t.head.left, (3, 4))):
        side(e[0], 4, sk[2])
        side(e[0], 5, sk[3])
    art(t.head.front, '''
        hhhhhhhh
        hHhhHhhh
        shshhshs
        dddddddd
        swessews
        ldsNNsdl
        rRRrrRRr
        rrRRRRrr
    ''', {'h': hair[2], 'H': hair[4], 's': sk[4], 'l': sk[3], 'B': hair[1], 'w': SNOW[4], 'e': (0x7A, 0x52, 0x1E, 255),
          'd': sk[2], 'N': P.CHARCOAL[3], 'r': P.CHARCOAL[1], 'R': P.CHARCOAL[3]})
    # Outer head: goggles over the eyes, tousled hair above, a half-mask with two filters.
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        if face != 'front':
            for y in range(3):
                if y == 0 or t.r('tuft', s) < (0.8, 0.45)[y - 1]:
                    t.hat.strip(s, y, hair[3 - (t.r('tuft', s, y) < 0.4)])
            if face == 'back' and t.r('tuft2', s) < 0.5:
                t.hat.strip(s, 4, hair[2])
                t.hat.strip(s, 5, hair[2])
        t.hat.strip(s, 3, P.LEATHER[4])                    # the goggles' strap
        if face == 'back' or (face == 'right' and x < 6) or (face == 'left' and x > 1):
            t.hat.strip(s, 6, P.CHARCOAL[4])               # the mask's strap
    for x in range(8):
        for z in range(8):
            if t.r('mop', x, z) < 0.75:
                t.hat.top(x, z, hair[3 + (t.r('mop2', x, z) < 0.35)])
    art(t.hat.front, '''
        hhhHhhhh
        h.hhH.hh
        .bbbbbb.
        kWGbbWGk
        bGgbbGgb
        .bb..bb.
    ''', {'h': hair[3], 'H': hair[4], 'k': BRASS[3], 'b': BRASS[4], 'G': P.VERDIGRIS[5], 'g': P.VERDIGRIS[4],
          'W': P.VERDIGRIS[6]})
    art(t.hat.front, '''
        ...NN...
        iI.nn.iI
        Ii.nn.Ii
    ''', {'N': P.CHARCOAL[6], 'n': P.CHARCOAL[4], 'i': P.IRON[5], 'I': P.IRON[3]}, 0, 5)
    for side, z in ((t.hat.right, 7), (t.hat.left, 0)):
        side(z, 6, P.IRON[4])
        side(z, 7, P.IRON[2])

    # Body: a worn leather coat, belted, with a breast pocket.
    t.cloth(t.body, coat, 3, range(0, 12), 'coat', folds=0.2, rough=0.2)
    t.lid(t.body, coat, 4, 'coat', bottom=1)
    art(t.body.front, '''
        ..kOOk..
        ..kOOk..
        ...kO...
        ...kk...
        ...kk.ff
        ...kk.pp
        ...kk.pP
        ...kk...
        bbbAabbb
        BBBaaBBB
        ...kk...
        ...kk...
    ''', {'k': coat[1], 'O': P.OLIVE[3], 'f': coat[5], 'p': coat[4], 'P': coat[2], 'b': P.LEATHER[5],
          'B': P.LEATHER[2], 'A': BRASS[5], 'a': BRASS[3]})
    for s in range(t.body.strip_w):
        face, x = t.body.face_of(s)
        if face != 'front':
            t.body.strip(s, 8, P.LEATHER[5])
            t.body.strip(s, 9, P.LEATHER[2])
    # The cloak: from the right shoulder, across the chest, and all down the back.
    t.cloth(t.jacket, cloak, 4, range(0, 12), 'cloak', folds=0.35, rough=0.2)
    t.lid(t.jacket, cloak, 5, 'cloak')
    for x in (3, 4):
        t.jacket.top(x, 3, CLEAR)
    hem = [12, 12, 10, 8, 6, 4, 3, 2]                      # how far down the cloak reaches, from the right hip up
    for x in range(8):
        for y in range(hem[x], 12):
            t.jacket.front(x, y, CLEAR)
        if hem[x] < 12:
            t.jacket.front(x, hem[x] - 1, cloak[2])
    for z in range(4):
        for y in range(3, 12):
            t.jacket.left(z, y, CLEAR)
        t.jacket.left(z, 2, cloak[2])
    art(t.jacket.front, '''
        ssss
        dsds
    ''', {'s': cloak[5], 'd': cloak[2]}, 2, 0)             # rolled round the neck
    for x, y, c in ((1, 5, P.OLIVE[4]), (1, 6, P.OLIVE[3]), (2, 5, P.OLIVE[3]), (2, 6, P.OLIVE[4]), (0, 4, P.LINEN[4]),
                    (3, 4, P.LINEN[4])):
        t.jacket.front(x, y, c)                            # a patch and its stitches
    # On the back: a pack, with rolled maps strapped under its flap.
    art(t.jacket.back, '''
        .kk..kk.
        .ffffff.
        .ffffff.
        .fFbbFf.
        .pppppp.
        .pPppPp.
        .pPppPp.
        cmMkmMmc
        cnnKnnnc
        .ppppPp.
        ........
        ........
    ''', {'k': coat[2], 'K': coat[1], 'f': coat[5], 'F': coat[4], 'b': BRASS[4], 'p': coat[4], 'P': coat[3], 'c': coat[1],
          'm': P.LINEN[6], 'M': P.LINEN[5], 'n': P.LINEN[4]})

    # Right arm: under the cloak to the elbow; left arm: a road sign for a pauldron, the forearm wrapped in bandage.
    t.cloth(t.ra, coat, 3, range(0, 10), 'ra', rough=0.2)
    t.lid(t.ra, coat, 4, 'ra')
    t.cloth(t.rs, cloak, 4, range(0, 8), 'rs', folds=0.35, rough=0.2)
    t.lid(t.rs, cloak, 5, 'rs')
    for s in range(t.rs.strip_w):
        cut = 7 - int(t.r('rag', s) * 3)
        for y in range(cut + 1, 8):
            t.rs.strip(s, y, CLEAR)
        t.rs.strip(s, cut, cloak[2])
    t.cloth(t.la, coat, 3, range(0, 6), 'la', rough=0.2)
    t.lid(t.la, coat, 4, 'la')
    for s in range(t.la.strip_w):
        for y in range(6, 10):
            t.la.strip(s, y, P.LINEN[3 if (s + 2 * y) % 6 == 0 else 5 - (y % 2)])
    for arm in (t.ra, t.la):
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            arm.strip(s, 10, P.LEATHER[2])                 # fingerless gloves
            arm.strip(s, 11, sk[4] if x in (0, 2) else sk[2])
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, sk[2])
    for s in range(t.ls.strip_w):
        face, x = t.ls.face_of(s)
        if face == 'right':
            continue
        for y in range(0, 4):
            t.ls.strip(s, y, P.CHARCOAL[2] if (s + y) % 4 < 2 else HAZARD[4 - (y == 3)])
        t.ls.strip(s, 4, P.IRON[4])
    for x in range(4):
        for z in range(4):
            t.ls.top(x, z, P.CHARCOAL[3] if (x + z) % 4 < 2 else HAZARD[4])

    # Legs: cargo trousers with a patched knee, odd boots; the cloak's tail behind, a big key at the belt.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.OLIVE, 2, range(0, 8), tag, rough=0.2)
        t.lid(leg, P.OLIVE, 2, tag)
        boots(t, leg, P.LEATHER if leg is t.rl else P.CHARCOAL, 8, tag, sole=P.CHARCOAL[0])
        for s in range(over.strip_w):
            face, x = over.face_of(s)
            outer = (face == 'right' and leg is t.rl)
            if face == 'back' or (outer and x < 3):
                cut = 5 - int(t.r(tag, 'rag', s) * 3)
                for y in range(cut + 1):
                    over.strip(s, y, cloak[2 if y == cut else 4 - (t.r(tag, 'tail', s) < 0.35)])
    for x, y in ((1, 4), (2, 4), (1, 5), (2, 5)):
        t.ll.front(x, y, P.DENIM[4 - (x + y) % 2])         # the patched knee
    for x, y in ((1, 3), (2, 3), (1, 6), (2, 6)):
        t.rl.front(x, y, P.IRON[3])                        # a knee pad's straps
    for x in range(4):
        t.rl.front(x, 4, P.IRON[4 + (x in (1, 2))])
        t.rl.front(x, 5, P.IRON[3 + (x in (1, 2))])
    art(t.lp.front, '''
        .BBB
        .B.b
        .Bbb
        ..b.
        ..bb
        ..b.
        ..bb
    ''', {'B': BRASS[5], 'b': BRASS[4]})
    return t.c


# --- 后勤农场: the cook ----------------------------------------------------------------------------

def farm() -> Canvas:
    t = Merchant('farm')
    sk, hair, knit, linen, straw = RUDDY, GINGER, LEAF, P.LINEN, STRAW
    t.bare_head(sk)
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face != 'front' and (y <= 5 or face == 'back'):
            t.head.strip(s, y, hair[3 + (t.r('hair', s) < 0.3) - (y >= 5)])
    art(t.head.front, '''
        hhhhhhhh
        hHhhhHhh
        hhHhhhhh
        hLLssLLh
        sWESSEWs
        sWesseWs
        bbssssbb
        dssmmssd
    ''', {'h': hair[3], 'H': hair[4], 's': sk[4], 'S': sk[5], 'L': hair[1], 'W': SNOW[5], 'E': LEAF[2], 'e': LEAF[5],
          'b': (0xE6, 0x9C, 0x84, 255), 'm': (0xB9, 0x62, 0x50, 255), 'd': sk[3]})
    for side, e in ((t.head.right, 5), (t.head.left, 2)):
        side(e, 5, sk[3])
        side(e, 4, hair[3])

    # The straw hat: a woven crown, a ribbon, and the brim standing out from the brow.
    for x in range(8):
        for z in range(8):
            d = min(x, z, 7 - x, 7 - z)
            t.hat.top(x, z, straw[(4, 5, 4, 5)[d] - ((x + z) % 2 and d % 2 == 0)])
    for s in range(t.hat.strip_w):
        face, x = t.hat.face_of(s)
        t.hat.strip(s, 0, straw[4 + (s % 2)])
        t.hat.strip(s, 1, knit[3 if s % 3 else 2])
        t.hat.strip(s, 2, straw[5 + (s % 2)])              # the brim's edge catches the light
        t.hat.strip(s, 3, straw[2 + (s % 3 == 0)])
    for x in range(8):
        t.hat.front(x, 3, CLEAR)                    # it curls up off the face

    # The jumper: ribbed, a pale band knitted in across the chest and the sleeves.
    def jumper(part: Part, rows: range, base: int = 3) -> None:
        for s in range(part.strip_w):
            face, x = part.face_of(s)
            for y in rows:
                i = base + (y == rows.start) - (x % 2) * (y > rows.start)
                part.strip(s, y, knit[i])
            part.strip(s, 2, straw[6 if s % 2 else 4])
            part.strip(s, 3, straw[5] if s % 4 == 1 else knit[base + 1])
    jumper(t.body, range(0, 12))
    t.lid(t.body, knit, 4, 'knit', bottom=1)
    # The scarf, wool, striped.
    for s in range(t.jacket.strip_w):
        t.jacket.strip(s, 0, straw[5 if s % 4 else 3])
        t.jacket.strip(s, 1, straw[4 if s % 4 else 2])
    # The apron: bib, straps over the shoulders, a pocket of herbs; a bow behind.
    art(t.jacket.front, '''
        .l....l.
        .l....l.
        .LlllLL.
        .llllll.
        .llllll.
        .lllgll.
        .lgGgGl.
        .pPPPPp.
        SsssssSS
        .pPPPPp.
        .llllll.
        .llllll.
    ''', {'l': linen[5], 'L': linen[6], 'g': LEAF[4], 'G': LEAF[6], 'p': linen[3], 'P': linen[4],
          'S': linen[3], 's': linen[3]}, 0, 0)
    for x in (2, 3, 4, 5):
        for y in (0, 1):
            t.jacket.front(x, y, straw[5 - y])
    for x in (0, 7):                                       # the braids, in front of the shoulders
        for y in range(6):
            t.jacket.front(x, y, hair[4 if y % 2 else 2])
        t.jacket.front(x, 6, SCARLET[2])
        t.jacket.front(x, 7, hair[3])
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face in ('right', 'left', 'back'):
            t.jacket.strip(s, 8, linen[4 - (face == 'back' and x in (0, 7))])
    art(t.jacket.back, '''
        ..l..l..
        ..l..l..
        ..l..l..
        ..l..l..
        ..l..l..
        ..l..l..
        ..l..l..
        .LL..LL.
        lLLddLLl
        ...ll...
        ..l..l..
        ..l..l..
    ''', {'l': linen[4], 'L': linen[6], 'd': linen[2]})
    for x in (1, 2, 5, 6):
        for y in (0, 1):
            t.jacket.back(x, y, straw[(5, 4)[y] if x % 4 else (3, 2)[y]])

    # Arms: sleeves shoved up past the elbow, bare forearms.
    for arm, sleeve, tag in ((t.ra, t.rs, 'ra'), (t.la, t.ls, 'la')):
        jumper(arm, range(0, 6))
        for s in range(sleeve.strip_w):
            sleeve.strip(s, 5, knit[4 - (s % 2)])          # the sleeve bunched above the elbow
            sleeve.strip(s, 6, knit[3 - (s % 2)])
        t.lid(arm, knit, 4, tag)
        t.skin(arm, sk, range(6, 12), tag + 'skin')
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            if face in ('front', 'back') and x in (0, 2):
                arm.strip(s, 11, sk[2])
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, sk[2])
    for x in range(4):
        t.la.front(x, 8, linen[5 - (x % 2)])               # a strip of cloth round a burnt wrist
        for side in (t.la.left, t.la.back, t.la.right):
            side(x, 8, linen[4])

    # Legs: work trousers into rubber boots caked with mud; the apron's skirt.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.LEATHER, 3, range(0, 7), tag, rough=0.15)
        t.lid(leg, P.LEATHER, 3, tag)
        boots(t, leg, P.OLIVE, 6, tag, sole=P.LEATHER[1])
        for s in range(leg.strip_w):
            face, x = leg.face_of(s)
            if t.r(tag, 'mud', s) < 0.7:
                leg.strip(s, 10, P.LEATHER[3])
        cols = (1, 2, 3) if leg is t.rl else (0, 1, 2)
        for y in range(0, 5):
            for x in cols:
                over.front(x, y, linen[5 - (y == 4) - (t.r(tag, 'apron', x, y) < 0.15)])
    t.lp.front(1, 2, P.LEATHER[4])                         # soil wiped on the apron
    t.lp.front(2, 3, P.LEATHER[5])
    t.rp.front(2, 3, linen[3])
    return t.c


# --- 后勤农场: the smith --------------------------------------------------------------------------

def smith() -> Canvas:
    t = Merchant('smith')
    sk, beard, hide, shirt = RUDDY, GINGER, SOOT, P.LINEN
    t.bare_head(sk, 4)
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, sk[6 if 2 <= x <= 4 and 3 <= z <= 5 else 5])  # the light on a bald head
    art(t.head.front, '''
        SSSSSSSS
        ssssssss
        ssssssss
        sBBssBBs
        lWussuWl
        lssSnssl
        bMMMMMMb
        bbbmmbbb
    ''', {'s': sk[4], 'S': sk[5], 'l': sk[3], 'B': beard[2], 'W': SNOW[4],
          'u': P.DENIM[3], 'n': sk[3], 'b': beard[3], 'M': beard[4],
          'm': (0x8E, 0x48, 0x3C, 255)})
    for side, e in ((t.head.right, (4, 5, 6, 7)), (t.head.left, (3, 2, 1, 0))):
        side(e[0], 3, sk[3])                               # ear
        side(e[0], 4, sk[2])
        for z in e[1:]:
            for y in range(5, 8):
                side(z, y, beard[3 - (y == 7)])
        side(e[2], 4, beard[3])
        side(e[2], 3, beard[2])
    # The headband, the same green as the cook's ribbon, knotted behind; the beard, thick enough to stand off the chin.
    for s in range(t.hat.strip_w):
        t.hat.strip(s, 1, LEAF[4 if s % 3 else 3])
        t.hat.strip(s, 2, LEAF[3 if s % 4 else 2])
    for x, y in ((3, 2), (4, 2), (3, 3), (4, 3), (3, 4), (4, 4), (4, 5)):
        t.hat.back(x, y, LEAF[5 - (y > 2) - (y > 3)])
    art(t.hat.front, '''
        g......g
        gMMMMMMg
        GgG..GgG
    ''', {'g': beard[3], 'G': beard[4], 'M': beard[5]}, 0, 5)
    for side, e in ((t.hat.right, (5, 6, 7)), (t.hat.left, (2, 1, 0))):
        for z in e:
            for y in (5, 6, 7):
                side(z, y, beard[4 - (y == 7) - (t.r('whisker', z, y) < 0.3)])

    # A sleeveless linen undershirt, a soot-black hide apron over it.
    t.cloth(t.body, shirt, 4, range(0, 12), 'shirt', folds=0.3)
    t.lid(t.body, shirt, 5, 'shirt', bottom=2)
    for x in (2, 3, 4, 5):
        t.body.front(x, 0, sk[4 - (x in (2, 5))])
    for s in range(t.body.strip_w):
        t.body.strip(s, 8, P.LEATHER[4])
        t.body.strip(s, 9, P.LEATHER[2])
    for x in range(1, 7):
        for y in range(2, 12):
            t.jacket.front(x, y, hide[4 - (x in (1, 6)) - (y >= 10) + (y == 2) - (t.r('apron', x, y) < 0.12)])
    art(t.jacket.front, '''
        .hgggGh.
        .hgGggh.
        .ihGghi.
        ...gg...
        ........
        ........
        ..e.....
        ........
        llllIlll
        LLLLiLLL
    ''', {'h': hide[5], 'i': P.IRON[6], 'g': beard[3], 'G': beard[4], 'e': EMBER[3],
          'l': P.LEATHER[4], 'L': P.LEATHER[2], 'I': P.IRON[6], 'i': P.IRON[4]})
    for x in (1, 6):
        t.jacket.front(x, 2, P.IRON[6])                    # the studs its straps hook on
    for s in range(t.jacket.strip_w):
        face, x = t.jacket.face_of(s)
        if face != 'front':
            t.jacket.strip(s, 8, P.LEATHER[4])
            t.jacket.strip(s, 9, P.LEATHER[2])
    for x in (1, 6):
        for z in range(4):
            t.jacket.top(x, z, hide[5])
    # Behind: a quiver across the back, arrows standing out of it.
    art(t.jacket.back, '''
        .h...wgw
        .h...wgw
        ..h.bbbb
        ..h.qQqk
        ...qQqk.
        ...qQqk.
        ..qQqkh.
        ..bbbbh.
        .qQqklll
        .qqkLLLL
    ''', {'h': hide[5], 'w': SNOW[5], 'g': LEAF[5], 'b': BRASS[4],
          'q': P.LEATHER[4], 'Q': P.LEATHER[6], 'k': P.LEATHER[2],
          'l': P.LEATHER[4], 'L': P.LEATHER[2]})

    # Arms: bare to the shoulder; a strap round the hammer arm, a gauntlet to the elbow on the other.
    for arm, tag in ((t.ra, 'ra'), (t.la, 'la')):
        t.skin(arm, sk, range(0, 12), tag)
        for s in range(arm.strip_w):
            face, x = arm.face_of(s)
            arm.strip(s, 5, sk[3])                         # the crook of the elbow
            if face in ('front', 'back') and x in (0, 2):
                arm.strip(s, 11, sk[2])
        outer = arm.right if arm is t.ra else arm.left
        for z in (1, 2):
            outer(z, 2, sk[5])                             # the light on a heavy shoulder
            outer(z, 3, sk[5])
        for x in range(4):
            for z in range(4):
                arm.top(x, z, sk[5])
                arm.bottom(x, z, sk[2])
    t.ring(t.rs, 2, P.LEATHER, 4)
    t.ring(t.rs, 3, P.LEATHER, 2)
    t.cloth(t.la, hide, 4, range(6, 12), 'gauntlet', folds=0)
    t.cloth(t.ls, hide, 4, range(6, 9), 'cuff', folds=0)
    t.ring(t.ls, 6, hide, 6)
    for x in range(4):
        for z in range(4):
            t.la.bottom(x, z, hide[2])

    # Legs: thick trousers, the apron to the shin in two halves, iron-capped boots; his hammer at the left hip.
    for leg, over, tag in ((t.rl, t.rp, 'rl'), (t.ll, t.lp, 'll')):
        t.cloth(leg, P.LEATHER, 3, range(0, 9), tag, rough=0.15)
        t.lid(leg, P.LEATHER, 3, tag)
        boots(t, leg, hide, 9, tag, sole=hide[0])
        for x in range(4):
            leg.front(x, 11, P.IRON[4 + (x in (1, 2))])
            leg.front(x, 10, P.IRON[3 + (x in (1, 2))])
        # The legs' inner columns overlap in the game, so both must be the same colour or they flicker.
        inner, edge = (3, 1) if leg is t.rl else (0, 2)
        for x in range(min(inner, edge), max(inner, edge) + 1):
            for y in range(8):
                worn = x != inner and t.r(tag, 'apron', x, y) < 0.12
                over.front(x, y, hide[4 - (y == 7) - (x == edge) - worn])
    for x, y in ((2, 6), (1, 3)):
        t.rp.front(x, y, EMBER[2 + (y == 3)])              # where sparks have landed
    art(t.lp.front, '''
        .III
        .IiI
        ..W.
        ..w.
        ..W.
        ..w.
        ..w.
    ''', {'I': P.IRON[6], 'i': P.IRON[4], 'w': P.WOOD[4], 'W': P.WOOD[5]})
    return t.c


MERCHANTS = {
    'military': military,
    'mechanic': mechanic,
    'outfitter': outfitter,
    'sundries': sundries,
    'mages': mage,
    'clinic': clinic,
    'scavengers': scavenger,
    'farm': farm,
    'smith': smith,
}
"""What draws each skin, by the merchant's id in apoc-trade (data/apoc_trade/apoc_trade/merchant/)."""


def export(root) -> list:
    """The merchants' skins: ``textures/entity/merchant/<id>.png``."""
    from .export import assets
    out = assets(root, 'trade', 'apoc_trade') / 'textures/entity/merchant'
    return [draw().save(out / f'{name}.png') for name, draw in MERCHANTS.items()]
