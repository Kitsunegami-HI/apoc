"""apoc-mobs' bosses: vanilla player skins, 64x64, wide arms, drawn as bandits are (player model, player armour on top).

  kirara  绮良  the mall's boss (lead, 2026-12-17): a black tracksuit, three white stripes down each sleeve and leg, black
                gloves and black-and-white sneakers; short black hair and amber eyes. Her helmet and its face shield
                ("绮良" Maska, the cat's whiskers painted on) cover her head, and her vest her chest, so the tracksuit is what
                shows: on the arms, and on the legs when her trousers are off.

The outer layer is left clear: what she wears goes over it.
"""
from __future__ import annotations

from .merchants import BRASS, FAIR, SNOW, Merchant, art
from .palette import ramp
from .px import Canvas
from .skin import Part

# The tracksuit's black: cool, lifted enough that it reads as cloth and not as shadow; her hair a little bluer still.
TRACK = ramp('track', '#0a0a0d', '#121216', '#1a1a20', '#23232a', '#2d2d36', '#3a3a45', '#4b4b58')
HAIR = ramp('kirara_hair', '#08090d', '#0f1118', '#171a24', '#202432', '#2b3042', '#3a4157')


def stripes(part: Part, columns: tuple[int, ...], rows: range) -> None:
    """The three white stripes down the outer side, strip columns {@code columns}, over {@code rows}."""
    for s in columns:
        for y in rows:
            part.strip(s, y, SNOW[5 - (y == rows.stop - 1)])


def kirara() -> Canvas:
    t = Merchant('kirara')
    sk, hair, eye = FAIR, HAIR, BRASS
    t.bare_head(sk)
    # Short black hair: all round but the face, a fringe over the brow, the nape cut straight.
    for s, y in t.head.each_strip():
        face, x = t.head.face_of(s)
        if face == 'back' or (face != 'front' and y <= 5):
            t.head.strip(s, y, hair[3 + (t.r('hair', s, y) < 0.25) - (y >= 6)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[3 + (t.r('crown', x, z) < 0.2)])
    art(t.head.front, '''
        hhhhhhhh
        hHhhhhHh
        hhhhhhhh
        hssssssh
        sWEssEWs
        sWessWes
        ssssssss
        dssmmssd
    ''', {'h': hair[3], 'H': hair[4], 's': sk[4], 'W': SNOW[5], 'E': eye[3], 'e': eye[5],
          'm': (0xC8, 0x7C, 0x6E, 255), 'd': sk[3]})
    for side, e in ((t.head.right, 5), (t.head.left, 2)):
        side(e, 5, sk[3])

    # The tracksuit top: black, a white zip down the front and a white rim to the collar.
    t.cloth(t.body, TRACK, 3, range(0, 12), 'top', folds=0.25)
    t.lid(t.body, TRACK, 4, 'top', bottom=2)
    for y in range(1, 12):
        t.body.front(3, y, SNOW[3 if y % 3 else 4])
    for x in range(8):
        t.body.front(x, 0, SNOW[5] if x in (2, 3, 4, 5) else TRACK[5])
    for arm, cols, tag in ((t.ra, (15, 1, 3), 'ra'), (t.la, (8, 10, 12), 'la')):
        t.cloth(arm, TRACK, 3, range(0, 10), tag, folds=0.15)
        stripes(arm, cols, range(0, 10))
        # Black gloves to the cuff.
        for s in range(arm.strip_w):
            arm.strip(s, 9, SNOW[2])                       # the cuff's white rib
            for y in (10, 11):
                arm.strip(s, y, TRACK[1 + (y == 10) + (t.r(tag, 'glove', s, y) < 0.2)])
        t.lid(arm, TRACK, 4, tag, bottom=1)

    # The tracksuit trousers, striped like the sleeves; low sneakers, black with a white sole.
    for leg, cols, tag in ((t.rl, (15, 1, 3), 'rl'), (t.ll, (8, 10, 12), 'll')):
        t.cloth(leg, TRACK, 3, range(0, 10), tag, folds=0.2)
        stripes(leg, cols, range(0, 10))
        for s in range(leg.strip_w):
            face, x = leg.face_of(s)
            leg.strip(s, 10, TRACK[2] if face != 'front' or x in (0, 3) else SNOW[4])   # laces over the black
            leg.strip(s, 11, SNOW[5 - (s % 4 == 0)])
        for x in range(4):
            for z in range(4):
                leg.top(x, z, TRACK[3])
                leg.bottom(x, z, SNOW[3])
    return t.c


BOSSES = {
    'kirara': kirara,
}
"""What draws each boss's skin, by the name in its tier (``apoc_mobs:<name>``, ``textures/entity/boss/<name>.png``)."""


def export(root) -> list:
    """The bosses' skins: ``textures/entity/boss/<name>.png``."""
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/boss'
    return [draw().save(out / f'{name}.png') for name, draw in BOSSES.items()]
