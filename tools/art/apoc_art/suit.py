"""apoc-medical's hazmat suit (防化服): its four icons, and how it looks worn. It is the suit on apoc-facility's rack (see
{@code hazmat_rack} in {@code kits/power}): yellow rubbered cloth with pale bands, black gloves and boots, a hood with a visor and a mask.
"""
from __future__ import annotations

from . import palette as P
from .icons import art, keys, write_items
from .palette import ramp
from .px import Canvas, h01, mix

SUIT = ramp('hazmat', '#43300a', '#6d4f10', '#9a761b', '#c79b2a', '#e3bb41', '#f3d873', '#fbecab')
GLASS = ramp('visor', '#0d1416', '#17242a', '#26404a', '#4a7684', '#a9d2da')

LEGEND = keys(SUIT, W=P.CALCITE[6], w=P.CALCITE[4], k=P.CHARCOAL[3], K=P.CHARCOAL[5], j=P.CHARCOAL[1], Y=P.IRON[6], S=P.IRON[6], s=P.IRON[4],
            V=GLASS[4], v=GLASS[3], u=GLASS[2], t=GLASS[1])


def hazmat_helmet() -> Canvas:
    return art("""
................
.....gffff......
...gggfffffe....
..gggffffffeed..
..ggffffffffed..
..gfkKKKKKkfed..
.ggfKVVvuutkfed.
.gffKVvuuttkfed.
.gffkvuuuttkfed.
.gfedkkkkkkdfed.
.ffeeSSKKSSeeed.
.ffeeSskkSseedd.
..feessjjsseed..
..deedkkkkdedc..
...ccd....dcc...
................
""", LEGEND)


def hazmat_chestplate() -> Canvas:
    return art("""
................
....gff..ffe....
..gggfffffffee..
.gggffffdfffeed.
.ggfffffdfffeed.
.gffWWWWdWWweed.
.WWfwwwwdwwweww.
.wwffgffdffeeww.
.gfffgffdffeeed.
.gfe.gffdffe.ed.
.kKk.gffdffe.kk.
.kkj.kkkYYkk.kj.
.kkj.gffdffe.kj.
.....gffdfee....
.....feeeeed....
................
""", LEGEND)


def hazmat_leggings() -> Canvas:
    return art("""
................
...kkkkYYkkkk...
...gfffdffeed...
...gfffdffeed...
...gffddefeed...
...gffd.defed...
...gfed..ffed...
...gfed..ffed...
...WWWw..WWww...
...wwww..wwww...
...gffd..ffed...
...gffd..ffed...
...gffd..ffed...
...gfed..ffed...
...eedd..eedc...
................
""", LEGEND)


def hazmat_boots() -> Canvas:
    return art("""
................
................
................
..gffe....gffe..
..feed....feed..
..KKkk....KKkk..
..Kkkk....Kkkk..
..Kkkj....Kkkj..
..Kkkj....Kkkj..
.KKkkj...KKkkj..
KKkkkj..KKkkkj..
Kkkkkj..Kkkkkj..
kkkkjj..kkkkjj..
ssssss..ssssss..
................
................
""", LEGEND)


def armour() -> dict[str, Canvas]:
    """The suit worn: vanilla's two sheets of 64 by 32. The rubbered cloth's folds, its bands and its black rubber are the
    rack's (hazmat.py)."""
    one, two = Canvas(64, 32), Canvas(64, 32)

    def box(c, u, v, w, h, d, paint):
        """A cuboid's six faces, where vanilla has them; paint(face, i, j, w, h)."""
        for face, x0, y0, fw, fh in (('up', u + d, v, w, d), ('down', u + d + w, v, w, d), ('right', u, v + d, d, h), ('front', u + d, v + d, w, h),
                                     ('left', u + d + w, v + d, d, h), ('back', u + 2 * d + w, v + d, w, h)):
            for j in range(fh):
                for i in range(fw):
                    col = paint(face, i, j, fw, fh)
                    if col:
                        c.put(x0 + i, y0 + j, col)

    def cloth(face, i, j, w, h, key=''):
        n = 4 + (face == 'up') - (face == 'down') - (i == w - 1 and face == 'front')
        fold = h01('hazworn', key, face, i, (j + i) // 3)
        return SUIT[n - (fold < 0.16) + (fold > 0.93)]

    def rubber(face, i, j, w, h):
        return P.CHARCOAL[3 + (face == 'up') + (i == 0) - (h01('hazworn', 'r', face, i, j) < 0.2)]

    def tape(i, j):
        return P.CALCITE[5 if (i + j) % 5 else 4]

    def seam(col):
        return mix(col, SUIT[1], 0.6)

    def hood(face, i, j, w, h):
        col = cloth(face, i, j, w, h, 'hood')
        if face == 'front':
            if 1 <= i <= 6 and 1 <= j <= 4:
                if i in (1, 6) or j == 1:
                    return P.CHARCOAL[2]
                return GLASS[4 if i - j == 0 else 3 if i - j == 1 else 2 if j < 3 else 1]
            if 1 <= i <= 6 and j == 5:
                return P.CHARCOAL[1]
            if j == 0:
                return SUIT[5]
        if face == 'back' and i in (3, 4) and j > 1:
            return seam(col) if i == 4 else col
        if face in ('right', 'left') and j == 7:
            return seam(col)
        return col
    box(one, 0, 0, 8, 8, 8, hood)

    def mask(face, i, j, w, h):                                         # the hat's layer, a little out from the head
        if face == 'front' and j >= 5:
            if i in (1, 2, 5, 6) and j in (6, 7):
                return P.IRON[6 if (i, j) in ((1, 6), (5, 6)) else 4 if j == 6 else 3]
            if i in (3, 4) and j >= 5:
                return P.CHARCOAL[4 if j == 5 else 2 if j == 7 else 3]
        return None
    box(one, 32, 0, 8, 8, 8, mask)

    def jacket(face, i, j, w, h):
        col = cloth(face, i, j, w, h, 'body')
        if face in ('up', 'down'):
            return col
        if j in (3, 4):
            return tape(i, j)
        if j in (2, 5):
            return seam(col)
        if j == 10:
            return P.IRON[6] if face == 'front' and i in (3, 4) else P.CHARCOAL[2]
        if face == 'front' and i in (3, 4):
            return SUIT[5 if i == 3 else 2]
        if face == 'back' and 2 <= i <= 5 and 6 <= j <= 9:             # the bottles the air comes from
            return P.IRON[5] if j == 6 else P.OLIVE[5 if i in (2, 4) else 3] if j < 9 else P.OLIVE[2]
        return col
    box(one, 16, 16, 8, 12, 4, jacket)

    def sleeve(face, i, j, w, h):
        if face == 'down':
            return rubber(face, i, j, w, h)
        col = cloth(face, i, j, w, h, 'arm')
        if face == 'up':
            return col
        if j >= 9:
            return rubber(face, i, j, w, h) if j > 9 else P.CHARCOAL[4]
        if j == 5:
            return tape(i, j)
        return seam(col) if j in (4, 6) else col
    box(one, 40, 16, 4, 12, 4, sleeve)

    def boot(face, i, j, w, h):
        if face == 'up' or face != 'down' and j < 7:
            return None
        if face == 'down':
            return P.CHARCOAL[1]
        if j == 7:
            return SUIT[3]
        return P.CHARCOAL[1] if j == 11 else rubber(face, i, j, w, h)
    box(one, 0, 16, 4, 12, 4, boot)

    def waist(face, i, j, w, h):
        if face in ('up', 'down') or j < 7:
            return None
        if j == 7:
            return P.CHARCOAL[2]
        return cloth(face, i, j, w, h, 'waist')
    box(two, 16, 16, 8, 12, 4, waist)

    def leg(face, i, j, w, h):
        if face == 'down':
            return None
        col = cloth(face, i, j, w, h, 'leg')
        if face == 'up':
            return col
        if j == 6:
            return tape(i, j)
        return seam(col) if j in (5, 7, 11) else col
    box(two, 0, 16, 4, 12, 4, leg)
    return {'hazmat_layer_1': one, 'hazmat_layer_2': two}


ITEMS = (hazmat_helmet, hazmat_chestplate, hazmat_leggings, hazmat_boots)


def export(root) -> list:
    from .export import assets
    a = assets(root, 'medical', 'apoc_medical')
    return (write_items(a, [(f.__name__, f) for f in ITEMS])
            + [c.save(a / 'textures/models/armor' / f'{name}.png') for name, c in armour().items()])
