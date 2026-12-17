"""apoc-mobs' bosses: vanilla player skins, 64x64, wide arms, drawn as bandits are (player model, player armour on top).

  nikita, vyacheslav, anton  the boss squad (lead, 2026-12-17), all under helmets, masks and vests, so their sleeves and
                trousers are what show: Nikita black tactical (the commander), Vyacheslav olive with a full beard and bare
                forearms (the heavy), Anton sand camouflage with tan gloves (the recon marksman).

  kirara  绮良  the mall's boss (lead, 2026-12-17): a black tracksuit, three white stripes down each sleeve and leg, black
                gloves and black-and-white sneakers; short black hair and amber eyes. Her helmet and its face shield
                ("绮良" Maska, the cat's whiskers painted on) cover her head, and her vest her chest, so the tracksuit is what
                shows: on the arms, and on the legs when her trousers are off.

The outer layer is left clear: what she wears goes over it.
"""
from __future__ import annotations

from .merchants import BRASS, FAIR, RUDDY, SNOW, STRAW, TAN, Merchant, art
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


# The squad's cloth: an olive drab, a sand camouflage's two tones, a coyote brown; and Vyacheslav's beard.
OLIVE = ramp('olive_drab', '#1d2014', '#2a2e1c', '#383d26', '#474d31', '#575e3d', '#6a714b', '#80875d')
SAND = ramp('sand_camo', '#4a3d2a', '#605036', '#776444', '#8d7853', '#a38c64', '#b9a278', '#ccb68e')
COYOTE = ramp('coyote', '#2e2216', '#40301f', '#54402a', '#6a5236', '#806443', '#977752')
BEARD = ramp('beard', '#1e140e', '#2c1e15', '#3b291d', '#4c3627', '#5e4432')


def operator(seed: str, shirt, skin, hair, gloves, trousers, boots, *, beard=None, bare_forearms=False, camo=None) -> Canvas:
    """A soldier under his kit: a face, short hair, a shirt (camouflage if {@code camo}, its second tone), gloves, trousers
    and boots, all of which his armour mostly covers."""
    t = Merchant(seed)
    t.bare_head(skin)
    for s_, y in t.head.each_strip():
        face, x = t.head.face_of(s_)
        if face == 'back' or (face != 'front' and y <= 4):
            t.head.strip(s_, y, hair[2 + (t.r('hair', s_, y) < 0.25)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[2 + (t.r('crown', x, z) < 0.2)])
    art(t.head.front, '''
        hhhhhhhh
        hhhhhhhh
        ssssssss
        sDDssDDs
        sWEssEWs
        ssssssss
        ssssssss
        dssmmssd
    ''', {'h': hair[2], 's': skin[4], 'D': skin[3], 'W': SNOW[5], 'E': (0x3a, 0x4a, 0x5a, 255), 'm': skin[2], 'd': skin[3]})
    if beard is not None:
        art(t.head.front, '''
            b......b
            bbbmmbbb
            bbbbbbbb
        ''', {'b': beard[2], 'm': beard[1]}, 0, 5)
        for side in (t.head.right, t.head.left):
            for z in range(8):
                for y in (5, 6, 7):
                    if z >= 4: side(z if side is t.head.left else 7 - z, y, beard[2 + (t.r('beard', z, y) < 0.3)])
    def cloth(part, rows, tag):
        t.cloth(part, shirt, 3, rows, tag, folds=0.2)
        if camo is not None:
            for s_ in range(part.strip_w):
                for y in rows:
                    if t.r(tag, 'camo', s_ // 2, y // 2) < 0.35:
                        part.strip(s_, y, camo[3 + (t.r(tag, 'camo2', s_, y) < 0.3)])
    cloth(t.body, range(0, 12), 'shirt')
    t.lid(t.body, shirt, 4, 'shirt', bottom=2)
    for arm, tag in ((t.ra, 'ra'), (t.la, 'la')):
        cloth(arm, range(0, 7 if bare_forearms else 10), tag)
        if bare_forearms:
            t.skin(arm, skin, range(7, 10), tag + 'skin')
        for s_ in range(arm.strip_w):
            for y in (10, 11):
                arm.strip(s_, y, gloves[1 + (y == 10) + (t.r(tag, 'glove', s_, y) < 0.2)])
        t.lid(arm, shirt, 4, tag, bottom=1)
    for leg, tag in ((t.rl, 'rl'), (t.ll, 'll')):
        t.cloth(leg, trousers, 3, range(0, 9), tag, folds=0.25)
        for s_ in range(leg.strip_w):
            for y in (9, 10):
                leg.strip(s_, y, boots[2 + (y == 9) + (t.r(tag, 'boot', s_, y) < 0.2)])
            leg.strip(s_, 11, boots[1])
        for x in range(4):
            for z in range(4):
                leg.top(x, z, trousers[3])
                leg.bottom(x, z, boots[1])
    return t.c


def nikita() -> Canvas:
    return operator('nikita', TRACK, FAIR, HAIR, TRACK, TRACK, TRACK)


def vyacheslav() -> Canvas:
    return operator('vyacheslav', OLIVE, RUDDY, BEARD, COYOTE, OLIVE, STRAW, beard=BEARD, bare_forearms=True)


def anton() -> Canvas:
    return operator('anton', SAND, TAN, BEARD, COYOTE, SAND, COYOTE, camo=OLIVE)


BOSSES = {
    'kirara': kirara,
    'nikita': nikita,
    'vyacheslav': vyacheslav,
    'anton': anton,
}
"""What draws each boss's skin, by the name in its tier (``apoc_mobs:<name>``, ``textures/entity/boss/<name>.png``)."""


def export(root) -> list:
    """The bosses' skins: ``textures/entity/boss/<name>.png``."""
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/boss'
    return [draw().save(out / f'{name}.png') for name, draw in BOSSES.items()]
