"""apoc-mobs' crow: the texture of ``client/crow/CrowModel`` (boxes) and ``CrowFar`` (the flat bird of a flock), one sheet.

A large-billed crow. Black, but not a hole: a dark blue-grey ramp whose cold lights lie where the sky does, on the back,
the crown, the ridge of the bill and the edges of the wing's feathers; the belly and the inside of the wing are duller and
a little warmer. The sheen stays blue: violet is for what glows (docs/scene-content.md).

Two texels to a unit (32 to a block): the layer is 64×32 units, the sheet 128×64. ``BOXES`` repeats the boxes of
``CrowModel.createBodyLayer`` (texture corner, width, height, depth, all in units); ``CrowModelTest`` checks the two against
each other through the sheet: every face of the model that should show has something painted on it.
"""
from __future__ import annotations

import math

from .palette import ramp
from .px import CLEAR, Canvas, Colour, h01, mix

W, H = 128, 64
# From the deepest gap between feathers to the light on the back.
FEATHER = ramp('crow_feather', '#13161c', '#1d212a', '#282e39', '#343c49', '#434e5d', '#576576', '#728292')
# The neck's hackles are a little bluer, the belly and the inside of the wing are matt.
HACKLE = ramp('crow_hackle', '#14161e', '#1e212c', '#292d3a', '#363b4a', '#464e60', '#5b667a')
MATT = ramp('crow_matt', '#17191e', '#22252b', '#2f333a', '#3e434b', '#50565f')
HORN = ramp('crow_horn', '#0f1014', '#181a1f', '#24272d', '#353a42', '#4d545e', '#727b86')
LEG = ramp('crow_leg', '#131417', '#1e2024', '#2d3036', '#41454c')
IRIS, GLINT = (34, 26, 24, 255), (150, 164, 176, 255)

BOXES = {
    'body': (0, 0, 3, 3, 4), 'head': (14, 0, 2, 2, 2.5), 'bill': (24, 0, 1, 1, 1.5), 'bill_tip': (24, 3, 1, 1, 1),
    'jaw': (24, 5, 1, .5, 1.5), 'neck': (0, 7, 2.5, 2.5, 2), 'rump': (10, 7, 2, 1.5, 1.5), 'tail': (30, 0, 1.5, .25, 3),
    'tail_side': (30, 4, 1.5, .25, 3), 'arm': (0, 12, 3, .5, 4), 'hand': (14, 12, 4.5, .3, 5),
    'blade': (0, 18, 4.5, .3, 1.5), 'thigh': (34, 12, 1, 1.5, 1.5), 'shank': (34, 16, .5, 1.6, .5), 'foot': (37, 16, 1.5, .25, 2),
}

# The outer wing from above, the right one: the tip to the left, the front edge at the bottom. Five fingers.
HAND = ('.......##',
        '....#####',
        '......###',
        '..#######',
        '....#####',
        '#########',
        '....#####',
        '#########',
        '....#####',
        '.########')
# The foot from above: heel at the top (its back), three toes to the front.
FOOT = ('.#.',
        '.#.',
        '###',
        '#.#')
# The far bird: from above, bill at the top; and from its left side, bill at the top, back to the right.
PLAN = ('....##....', '....##....', '....##....', '....##....', '...####...', '..######..', '..######..', '..######..', '..######..',
        '.########.', '##########', '##########', '##########', '##########', '##########', '.########.', '.########.', '..######..',
        '..######..', '...####...')
SIDE = ('...#......', '...###....', '...####...', '...####...', '...######.', '..#######.', '..########', '..########', '..#######.',
        '.########.', '#########.', '#########.', '#########.', '#########.', '.########.', '.########.', '..#######.', '...######.',
        '....####..', '....####..')


def faces(name: str) -> dict[str, tuple[int, int, int, int]]:
    """Where each face of a box lies on the sheet, in texels: vanilla's unwrapping. ``down`` is the top of the thing (y points
    down in a model); its first row is the box's back, its last the front. On ``west`` (the right side) the front is at the
    right end, on ``east`` at the left."""
    u, v, w, h, d = (math.ceil(2 * x) for x in BOXES[name])
    return {'down': (u + d, v, w, d), 'up': (u + d + w, v, w, d), 'west': (u, v + d, d, h), 'north': (u + d, v + d, w, h),
            'east': (u + d + w, v + d, d, h), 'south': (u + 2 * d + w, v + d, w, h)}


def fill(c: Canvas, at: tuple[int, int, int, int], colour) -> None:
    """``colour(i, j)`` for each texel of a face, None leaves it clear."""
    x, y, w, h = at
    for j in range(h):
        for i in range(w):
            c.put(x + i, y + j, colour(i, j))


def plumage(tones, base: float, key, up: float = 0.0, rows: int = 3):
    """Feathers lying over each other like tiles, ``base`` the step of the ramp they are in; each one's edge a little lighter,
    the gap under it dark. ``up`` lifts the first rows of the face."""
    def colour(i: int, j: int) -> Colour:
        row = j // rows
        k = (i + row * 2) % 4
        step = base + (.75 if j % rows == rows - 1 and k in (1, 2) else -.7 if j % rows == 0 and k == 0 else 0)
        step += .8 * (h01(key, i // 2, row) - .5) + up * max(0, 1 - j / 3)
        return at_step(tones, step)
    return colour


def at_step(tones, step: float) -> Colour:
    return tones[max(0, min(len(tones) - 1, int(math.floor(step + .5))))]


def body(c: Canvas) -> None:
    f = faces('body')
    # The mantle: the light of the sky along the middle, scales to both sides.
    fill(c, f['down'], lambda i, j: at_step(FEATHER, 3.1 - abs(i - 2.5) * .35 + (.9 if (i + j // 2 * 2) % 4 == 1 and j % 2 else 0)
                                            - (.8 if (i + j // 2 * 2) % 4 == 3 else 0) + .7 * (h01('mantle', i, j) - .5)))
    for side in ('west', 'east'):
        fill(c, f[side], plumage(FEATHER, 2.2, side, .9))
    fill(c, f['up'], plumage(MATT, 1.7, 'belly'))
    fill(c, f['north'], plumage(HACKLE, 2.1, 'breast', .6))
    fill(c, f['south'], plumage(MATT, 1.5, 'vent', .5))


def neck(c: Canvas) -> None:
    f = faces('neck')

    def hackles(base: float, key, up: float):
        # Long pointed feathers, hanging: light along every third, dark beside it.
        return lambda i, j: at_step(HACKLE, base + (1 if (i + j // 3) % 3 == 0 else -.6 if (i + j // 3) % 3 == 1 else 0)
                                    + up * max(0, 1 - j / 3) + .6 * (h01(key, i, j // 2) - .5))
    fill(c, f['down'], lambda i, j: at_step(FEATHER, 3 + (.8 if (i + j) % 3 == 0 else -.4)))
    for side in ('west', 'east', 'north', 'south'):
        fill(c, f[side], hackles(2.0, side, .8))
    fill(c, f['up'], hackles(1.5, 'throat', 0))


def head(c: Canvas) -> None:
    f = faces('head')
    fill(c, f['down'], lambda i, j: at_step(FEATHER, 3.6 - .6 * (i in (0, 3)) + .8 * (h01('crown', i, j) - .5)))
    fill(c, f['north'], lambda i, j: at_step(FEATHER, 3 - .5 * j + .6 * (h01('brow', i, j) - .5)))
    fill(c, f['south'], plumage(FEATHER, 2.2, 'nape', .6))
    fill(c, f['up'], lambda i, j: at_step(HACKLE, 1.4 + (h01('chin', i, j) - .5)))
    for side, front in (('west', True), ('east', False)):
        # x counted from the front of the face.
        def cheek(i: int, j: int) -> Colour:
            x = 4 - i if front else i
            if (x, j) == (2, 1):
                return GLINT
            if (x, j) in ((1, 1), (2, 2)):
                return IRIS if j == 2 else FEATHER[0]
            step = 3.2 - .55 * j + .6 * (h01('cheek', x, j) - .5)
            # The skin round the eye and the bristles over the base of the bill.
            if (x, j) in ((3, 1), (2, 0)):
                step = 3.8
            if x == 0:
                step -= .8
            return at_step(FEATHER, step)
        fill(c, f[side], cheek)


def bill(c: Canvas) -> None:
    for name, ridge in (('bill', 5), ('bill_tip', 4)):
        f = faces(name)
        fill(c, f['down'], lambda i, j: HORN[ridge - (name == 'bill' and j == 0)])
        for side in ('west', 'east', 'north'):
            fill(c, f[side], lambda i, j: HORN[3 if j == 0 else 1])
        fill(c, f['up'], lambda i, j: HORN[0])
        fill(c, f['south'], lambda i, j: HORN[1])
    f = faces('jaw')
    fill(c, f['down'], lambda i, j: mix(HORN[0], (74, 34, 38, 255), .8))    # inside the mouth
    for side in ('west', 'east', 'north', 'south'):
        fill(c, f[side], lambda i, j: HORN[2])
    fill(c, f['up'], lambda i, j: HORN[1])


def rump(c: Canvas) -> None:
    f = faces('rump')
    fill(c, f['down'], plumage(FEATHER, 2.9, 'rump', 0, 2))
    for side in ('west', 'east', 'south'):
        fill(c, f[side], plumage(FEATHER, 2.0, side, .6, 2))
    fill(c, f['up'], plumage(MATT, 1.8, 'under'))


def thin(c: Canvas, name: str, shape, above, below, edge: Colour) -> None:
    """A flat thing cut out by ``shape(i, j)`` (as seen from above): its two faces and the narrow ones round it, which are
    there only where the shape reaches them."""
    f = faces(name)
    w, d = f['down'][2:]
    fill(c, f['down'], lambda i, j: above(i, j) if shape(i, j) else None)
    fill(c, f['up'], lambda i, j: below(i, j) if shape(i, j) else None)
    fill(c, f['north'], lambda i, j: edge if shape(i, d - 1) else None)
    fill(c, f['south'], lambda i, j: edge if shape(w - 1 - i, 0) else None)
    fill(c, f['west'], lambda i, j: edge if shape(0, i) else None)
    fill(c, f['east'], lambda i, j: edge if shape(w - 1, d - 1 - i) else None)


def wing(c: Canvas) -> None:
    # The inner wing: small coverts at the front, a row of long ones with light tips, then the secondaries, side by side.
    def above(i: int, j: int) -> Colour:
        front = 7 - j
        if front <= 2:
            return at_step(FEATHER, 2.6 + (1 if (i + 2 * front) % 5 == 0 else 0) + .7 * (h01('covert', i, front) - .5))
        if front == 3:
            return FEATHER[5 if i % 3 == 1 else 4 if i % 3 else 3]
        return at_step(FEATHER, (3.1 if i % 2 else 1.8) - .2 * (front - 4) + .5 * (h01('sec', i) - .5))

    def below(i: int, j: int) -> Colour:
        return at_step(MATT, 1.7 if j > 4 else 2.8 - (1 if i % 2 else 0))
    thin(c, 'arm', lambda i, j: True, above, below, FEATHER[2])

    # The outer wing: each finger with its light shaft, darker towards the gaps.
    def hand(i: int, j: int) -> Colour:
        if i >= 7 and j >= 5:
            return at_step(FEATHER, 2.7 + (.9 if (i + 2 * j) % 5 == 0 else 0))
        return at_step(FEATHER, (3.2 if j % 2 else 1.7) - (.8 if i <= 1 else 0) + .5 * (h01('prim', j) - .5))

    def palm(i: int, j: int) -> Colour:
        return at_step(MATT, 1.7 if i >= 6 and j >= 6 else 3.1 - (0 if j % 2 else 1.4))
    thin(c, 'hand', lambda i, j: HAND[j][i] == '#', hand, palm, FEATHER[2])
    # Closed: three long feathers, the lowest (the front edge) the longest; a light edge runs along the middle one.
    thin(c, 'blade', lambda i, j: i >= (4, 2, 0)[j], lambda i, j: FEATHER[(2, 3, 2)[j] + (1 if j == 1 and i % 4 == 2 else 0)], lambda i, j: MATT[1], FEATHER[1])


def tail(c: Canvas) -> None:
    for name, base in (('tail', 3), ('tail_side', 2.4)):
        # The first row of the face is the end of the feather; the outer corner is round.
        shape = (lambda i, j: j > 0 or i == 1) if name == 'tail' else (lambda i, j: j > 1 or (j == 1 and i > 0) or (j == 0 and i == 1))
        thin(c, name, shape, lambda i, j, b=base: at_step(FEATHER, b + (1 if i == 1 else -.6 if i == 2 else 0) - (.7 if j <= 1 else 0)),
             lambda i, j: MATT[3 if i == 1 else 2], FEATHER[1])


def legs(c: Canvas) -> None:
    f = faces('thigh')
    for side, at in f.items():
        fill(c, at, plumage(MATT, 1.6 if side != 'down' else 2, side, .6, 2))
    f = faces('shank')
    for side, at in f.items():
        fill(c, at, lambda i, j: LEG[3 if j % 2 == 0 else 2])
    thin(c, 'foot', lambda i, j: FOOT[j][i] == '#', lambda i, j: LEG[3 if j < 3 else 1], lambda i, j: LEG[1], LEG[2])


def far(c: Canvas) -> None:
    """What ``CrowFar`` takes besides the wing: the body from above and from the side, the tail. Quiet and dark: from twenty
    blocks on it is a shape against the sky."""
    fill(c, (96, 0, 10, 20), lambda i, j: None if PLAN[j][i] == '.' else at_step(FEATHER, 2.3 + (.7 if 3 <= i <= 6 and j > 4 else 0) - (.8 if j < 4 else 0)))
    fill(c, (108, 0, 10, 20), lambda i, j: None if SIDE[j][i] == '.' else at_step(FEATHER, 1.4 + .16 * i - (.6 if j < 4 else 0)))
    # The tail, its end at the bottom, rounded.
    fill(c, (96, 22, 10, 8), lambda i, j: None if j == 7 and i in (0, 1, 8, 9) or j == 6 and i in (0, 9) else at_step(FEATHER, 2.4 - (.9 if i % 2 else 0)))


def sheet() -> Canvas:
    c = Canvas(W, H, CLEAR)
    for part in (body, neck, head, bill, rump, wing, tail, legs, far):
        part(c)
    return c


def export(root) -> list:
    """``textures/entity/crow.png``."""
    from .export import assets
    return [sheet().save(assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/crow.png')]
