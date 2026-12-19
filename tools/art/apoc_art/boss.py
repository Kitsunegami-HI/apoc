"""apoc-mobs' bosses: vanilla player skins, 64x64, wide arms, drawn as bandits are (player model, player armour on top).

  nikita, vyacheslav, anton  the boss squad (lead, 2026-12-17), all under helmets, masks and vests, so their sleeves and
                trousers are what show: Nikita black tactical (the commander), Vyacheslav olive with a full beard and bare
                forearms (the heavy), Anton sand camouflage with tan gloves (the recon marksman).

  andrei  "红磷"安德烈  solo veteran marksman, bare-headed with iron-grey buzzcut, stubble and a red-phosphorus burn scar
                on his left cheek; Gorka jacket sleeves, fingerless shooting gloves, olive-brown trousers and black boots.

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


def _operator(seed: str, shirt, skin, hair, gloves, trousers, boots, *, beard=None, bare_forearms=False, camo=None) -> Merchant:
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
    return t


def nikita() -> Canvas:
    return _operator('nikita', TRACK, FAIR, HAIR, TRACK, TRACK, TRACK).c


def vyacheslav() -> Canvas:
    return _operator('vyacheslav', OLIVE, RUDDY, BEARD, COYOTE, OLIVE, STRAW, beard=BEARD, bare_forearms=True).c


def anton() -> Canvas:
    return _operator('anton', SAND, TAN, BEARD, COYOTE, SAND, COYOTE, camo=OLIVE).c


IRON_HAIR = ramp('andrei_hair', '#1b1d20', '#2c2f34', '#3f434a', '#595e68', '#787e89', '#99a0ab')
GORKA = ramp('andrei_gorka', '#2e291f', '#423a2c', '#574d3b', '#6d614b', '#84775e', '#9b8d72')
SCAR = ramp('andrei_scar', '#5a1917', '#842823', '#ae3b32', '#cf5648')


def andrei() -> Canvas:
    """'Red Phosphorus' Andrei: bare head, iron-grey buzzcut, stubble and a burn scar on his left cheek; Gorka sleeve and fingerless gloves."""
    t = _operator('andrei', GORKA, FAIR, IRON_HAIR, TRACK, GORKA, TRACK)
    # Receding silver-flecked buzzcut, furrowed brow, steel-amber eyes, dark stubble and red-phosphorus scar on left cheek.
    for s_, y in t.head.each_strip():
        face, _ = t.head.face_of(s_)
        if face == 'back' or (face in ('left', 'right') and y <= 3):
            t.head.strip(s_, y, IRON_HAIR[2 + (t.r('buzz', s_, y) < 0.35)])
        elif face in ('left', 'right') and y == 4:
            t.head.strip(s_, y, FAIR[4])
    for x in range(8):
        for z in range(8):
            if z >= 6 and x in (0, 7):
                t.head.top(x, z, FAIR[4])
            else:
                t.head.top(x, z, IRON_HAIR[2 + (t.r('crown2', x, z) < 0.35)])
    art(t.head.front, '''
        hhhhhhhh
        shhhhhhs
        sDDssDDs
        sWEssEWs
        ssssssXs
        sssssXxs
        bddmmXxd
        ddddxxdd
    ''', {
        'h': IRON_HAIR[2], 'H': IRON_HAIR[4], 's': FAIR[4], 'D': FAIR[3],
        'W': SNOW[5], 'E': (0x6e, 0x5c, 0x38, 255), 'm': FAIR[2],
        'd': IRON_HAIR[1], 'b': IRON_HAIR[2],
        'X': SCAR[1], 'x': SCAR[2],
    })
    art(t.head.left, '''
        ......
        x.....
        Xxx...
        ddx...
    ''', {'X': SCAR[1], 'x': SCAR[2], 'd': IRON_HAIR[1]}, 0, 4)
    art(t.head.right, '''
        ....dd
        ...ddd
    ''', {'d': IRON_HAIR[1]}, 0, 6)
    # Fingerless shooting gloves: dark charcoal cuffs/knuckles, bare fingertips on the last row.
    for arm, tag in ((t.ra, 'ra'), (t.la, 'la')):
        for s_ in range(arm.strip_w):
            arm.strip(s_, 9, TRACK[2])
            arm.strip(s_, 10, TRACK[1 + (t.r(tag, 'knuckle', s_) < 0.25)])
            arm.strip(s_, 11, FAIR[3 + (s_ % 2)])
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, FAIR[3])
    return t.c


def alpha_wolf() -> Canvas:
    """Alpha Wolf under his ghillie hood: woodland greasepaint streaks, ice-grey wolf eyes, dark forest sniper tunic
    with fingerless shooting gloves, olive trousers, and dark field boots."""
    t = Merchant('alpha_wolf')
    skin = TAN
    hair = BEARD
    t.bare_head(skin)
    for s_, y in t.head.each_strip():
        face, _ = t.head.face_of(s_)
        if face == 'back' or (face != 'front' and y <= 4):
            t.head.strip(s_, y, hair[1 + (t.r('hair', s_, y) < 0.25)])
    for x in range(8):
        for z in range(8):
            t.head.top(x, z, hair[1 + (t.r('crown', x, z) < 0.2)])
    art(t.head.front, '''
        hhhhhhhh
        hhhhhhhh
        ssggccss
        gWEccEWs
        gWessWes
        ssbbccss
        ccbbbbsc
        dccccccd
    ''', {
        'h': hair[1],
        's': skin[4],
        'd': skin[3],
        'g': OLIVE[2],
        'c': OLIVE[1],
        'b': TRACK[2],
        'W': SNOW[5],
        'E': (0x5C, 0x7A, 0x88, 255),
        'e': (0xA8, 0xC4, 0xD0, 255),
    })
    for side, col in ((t.head.right, 6), (t.head.left, 1)):
        for y in (5, 6, 7):
            side(col, y, TRACK[2])
            side(col + (1 if side is t.head.left else -1), y, OLIVE[1])

    def camo_cloth(part, rows, tag):
        t.cloth(part, OLIVE, 2, rows, tag, folds=0.2)
        for s_ in range(part.strip_w):
            for y in rows:
                v = t.r(tag, 'wcamo', s_ // 2, y // 2)
                if v < 0.25:
                    part.strip(s_, y, OLIVE[1])
                elif v > 0.72:
                    part.strip(s_, y, TRACK[2])

    camo_cloth(t.body, range(0, 12), 'shirt')
    t.lid(t.body, OLIVE, 2, 'shirt', bottom=1)
    for arm, tag in ((t.ra, 'ra'), (t.la, 'la')):
        camo_cloth(arm, range(0, 9), tag)
        # Fingerless dark shooting gloves: dark cuff/palm at rows 9-10, tanned fingers at row 11.
        for s_ in range(arm.strip_w):
            for y in (9, 10):
                arm.strip(s_, y, TRACK[1 + (y == 9) + (t.r(tag, 'glove', s_, y) < 0.2)])
            arm.strip(s_, 11, skin[3 + (t.r(tag, 'finger', s_, 11) < 0.3)])
        t.lid(arm, OLIVE, 2, tag, bottom=1)
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, skin[3])
    for leg, tag in ((t.rl, 'rl'), (t.ll, 'll')):
        camo_cloth(leg, range(0, 9), tag)
        for s_ in range(leg.strip_w):
            for y in (9, 10):
                leg.strip(s_, y, TRACK[1 + (y == 9) + (t.r(tag, 'boot', s_, y) < 0.2)])
            leg.strip(s_, 11, TRACK[0])
        for x in range(4):
            for z in range(4):
                leg.top(x, z, OLIVE[2])
                leg.bottom(x, z, TRACK[0])
    return t.c


def greg() -> Canvas:
    """'Rail-Hung' Old Greg under his welded boiler-plate armor: unkempt grizzled hair and salt-and-pepper survivalist
    beard, wide bloodshot paranoid eyes behind the helmet cross-slit, grease-stained quilted welding liner jacket with
    dark oil-stained leather welding gauntlets, workshop canvas trousers, and steel-toe work boots."""
    t = Merchant('greg')
    skin = RUDDY
    liner = ramp('greg_liner', '#191a1d', '#24262b', '#31343a', '#40444b', '#50555d', '#636972')
    leather = ramp('greg_leather', '#1d1410', '#2b1e17', '#3c2a1f', '#4e3729', '#624735')
    t.bare_head(skin)
    # Grizzled salt-and-pepper unkempt hair at crown/back/sides and full survivalist beard around jaw.
    for s_, y in t.head.each_strip():
        face, _ = t.head.face_of(s_)
        if face == 'back' or (face != 'front' and y <= 4):
            v = t.r('hair', s_, y)
            t.head.strip(s_, y, IRON_HAIR[4 if v > 0.72 else (2 if v > 0.3 else 1)])
        elif face != 'front' and y >= 5:
            v = t.r('beard_side', s_, y)
            t.head.strip(s_, y, IRON_HAIR[3 if v > 0.65 else 1] if y >= 6 else BEARD[2])
    for x in range(8):
        for z in range(8):
            v = t.r('crown', x, z)
            t.head.top(x, z, IRON_HAIR[4 if v > 0.75 else (2 if v > 0.35 else 1)])
    # Wide bloodshot eyes aligned at rows 3-4 so they glare out behind juggernaut_plate_helmet's cross-slit.
    art(t.head.front, '''
        hHhHHhHh
        hshhhHsh
        sDDssDDs
        rWEssEWr
        rWessWer
        sbBbbBbs
        bBgmmgBb
        bBBggBBb
    ''', {
        'h': IRON_HAIR[2],
        'H': IRON_HAIR[4],
        's': skin[4],
        'D': skin[2],
        'r': (0xA8, 0x32, 0x28, 255),
        'W': SNOW[5],
        'E': (0x7A, 0x52, 0x1E, 255),
        'e': (0xC6, 0x8F, 0x2E, 255),
        'b': BEARD[1],
        'B': IRON_HAIR[2],
        'g': IRON_HAIR[4],
        'm': (0x54, 0x28, 0x24, 255),
    })

    # Grease-stained quilted welding liner jacket with dark soot smudges and leather shoulder pads.
    t.cloth(t.body, liner, 2, range(0, 12), 'liner', folds=0.25)
    t.lid(t.body, liner, 2, 'liner', bottom=1)
    for s_ in range(t.body.strip_w):
        for y in range(0, 12):
            if (s_ + y) % 4 == 0:
                t.body.strip(s_, y, liner[1])
            elif t.r('grease', s_, y) < 0.16:
                t.body.strip(s_, y, liner[0])
    for x in range(8):
        t.body.front(x, 0, leather[2])
        t.body.front(x, 10, leather[1])
        t.body.front(x, 11, leather[2] if x in (3, 4) else leather[1])
    for y in range(1, 10):
        t.body.front(3, y, liner[4] if y % 2 == 0 else liner[1])

    # Arms: quilted liner sleeves, leather elbow guards, and heavy oil-stained leather welding gauntlets (zero bare skin).
    for arm, tag in ((t.ra, 'ra'), (t.la, 'la')):
        t.cloth(arm, liner, 2, range(0, 9), tag, folds=0.2)
        for s_ in range(arm.strip_w):
            for y in (4, 5):
                arm.strip(s_, y, leather[2 + (t.r(tag, 'pad', s_, y) < 0.25)])
            for y in (9, 10, 11):
                arm.strip(s_, y, leather[1 + (y == 9) + (t.r(tag, 'gauntlet', s_, y) < 0.2)])
        t.lid(arm, leather, 2, tag, bottom=1)
        for x in range(4):
            for z in range(4):
                arm.bottom(x, z, leather[1])

    # Legs: heavy workshop canvas trousers with leather straps and steel-toe work boots.
    for leg, tag in ((t.rl, 'rl'), (t.ll, 'll')):
        t.cloth(leg, GORKA, 1, range(0, 9), tag, folds=0.2)
        for s_ in range(leg.strip_w):
            leg.strip(s_, 4, leather[1])
            leg.strip(s_, 5, leather[2])
            for y in (9, 10):
                leg.strip(s_, y, leather[1 + (y == 9) + (t.r(tag, 'boot', s_, y) < 0.2)])
            leg.strip(s_, 11, liner[2])
        for x in range(4):
            for z in range(4):
                leg.top(x, z, GORKA[1])
                leg.bottom(x, z, liner[0])
    return t.c


BOSSES = {
    'kirara': kirara,
    'nikita': nikita,
    'vyacheslav': vyacheslav,
    'anton': anton,
    'andrei': andrei,
    'alpha_wolf': alpha_wolf,
    'greg': greg,
}
"""What draws each boss's skin, by the name in its tier (``apoc_mobs:<name>``, ``textures/entity/boss/<name>.png``)."""


def export(root) -> list:
    """The bosses' skins: ``textures/entity/boss/<name>.png``."""
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/boss'
    return [draw().save(out / f'{name}.png') for name, draw in BOSSES.items()]
