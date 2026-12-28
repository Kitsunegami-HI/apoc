"""Twin Ark AA turrets. Parts share the renderer's pivot (8, 8, 8), in sixteenths.
The plinth is fixed, the capsule turns, and only the two outboard pods pitch.
"""
from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from . import few, stuff
from .containers import display
from .kits.barriers import Solid, loft, prism
from .marks import bolts, seam, vent
from .px import Canvas
from .solid import Mat
from .surface import STUFF, Paint

BLK = 'apoc_facility:block/'
ID = 'ark_aa_turret'
PIVOT = (8, 8, 8)
OFFSET = 17  # BallTurretWeapon.BARREL_OFFSET
GOLD, INK, LIGHT = '#c7a269', '#343e48', '#7cece2'


def finish(colour: str, of: str, edge=.065) -> Mat:
    def sheet():
        p = Paint(2, 2, 'ark', colour).fill(colour, of=of)
        p.lift((p.cloud(12, 'grain', octaves=3) - .5) * .038, flat=True)
        return p
    return Mat(sheet, edge=edge, of=of, ao=.6)


MATERIALS = {
    'porcelain': finish('#e6e1d6', 'enamel'),
    'stone': finish('#c1bfb7', 'paint'),
    'trim': finish(GOLD, 'brass'),
    'socket': finish('#525e65', 'steel'),
    'joint': finish(INK, 'iron'),
    'seal': finish('#202b34', 'rubber', .035),
    'seat': finish('#305358', 'leather'),
    'instrument': finish('#16373d', 'glass'),
    'crystal': finish('#40828c', 'glass', 0),
    'jade': finish(LIGHT, 'lamp', 0),
}


def plate(p: Paint):
    """A recessed panel line, a fine bright return and flush corner fasteners."""
    d = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
    p.joint((d < .85).astype(float), .14, .125)
    p.lift(((d >= 1) & (d < 2)) * .055)
    if min(p.w, p.h) >= 9:
        bolts(p, inset=2.5, r=.8, colour='#747978')


def inlay(p: Paint, mask):
    p.lay(LIGHT, mask, of='lamp', up=-.125)
    p.lab[..., STUFF][..., 4] = np.maximum(p.lab[..., STUFF][..., 4], .42 * mask)


def crest(p: Paint):
    """A lozenge between two swept wings. Inlay stays on the enamel at all distances."""
    plate(p)
    u, v = abs(p.x - p.w / 2), p.y - p.h / 2
    d = u + abs(v) * .86
    wing = v + np.clip(u - 6, 0, 4)
    p.lay(GOLD, (d < 5.4) | ((abs(wing) < .95) & (u < 14)), of='brass')
    p.lay(INK, d < 3.8, of='paint')
    inlay(p, (d < 2.3) | ((abs(wing - 2.3) < .65) & (u > 6) & (u < 13)))


def flank(p: Paint):
    plate(p)
    u, v = abs(p.x - p.w / 2), p.y
    p.lay(GOLD, (v >= p.h - 3) & (v < p.h - 2), of='brass')
    if p.w > 35:
        vent(p, p.w / 2 - 7, 1, p.w / 2 + 7, p.h - 3, 3, 'x', .3)
        for x in (10.5, p.w - 10.5):
            seam(p, x, 0, x, p.h)
    else:
        p.lay(INK, (u < 4) & (abs(v - 4) < 1.7), of='paint')
        inlay(p, (u < 3) & (abs(v - 4) < .6))


def tread(p: Paint):
    p.joint(p.every(5, 1, 'y'), .09, .125)
    x = np.minimum(p.x, p.w - p.x)
    p.lay(GOLD, (x > 1) & (x < 3), of='brass')


def race(s: Solid, hanging: bool):
    """Fixed bearing under the turntable. Omit the rear segment at the walk-in door."""
    for a in (0, 90, 180, 270):
        if not hanging and a == 180:
            continue
        with s.turned(('y', a, (0, 0, 0))):
            prism(s, 'y', [(-8.5, -8.5), (-11, -11), (-6, -14.75), (6, -14.75),
                           (11, -11), (8.5, -8.5)], -22, -17, 'joint',
                  on={1: rail, 2: flank, 3: rail})


def mount(hanging: bool) -> Solid:
    """Clipped deck plate and four bolted shoes. The coaming has a clear 16 by 16 well."""
    s = part('_underslung_base' if hanging else '_base')
    with s.turned(('z', 180 if hanging else 0, (0, 0, 0)), move=PIVOT):
        race(s, hanging)
        for a in (0, 90, 180, 270):
            with s.turned(('y', a, (0, 0, 0))):
                # One quarter of the deck, meeting its neighbours along the diagonals.
                prism(s, 'y', [(-8, -8), (-18, -18), (-15, -21),
                               (15, -21), (18, -18), (8, -8)],
                      -24, -22, 'socket', skip=(0, 4), end_mat='stone', end_on=plate)
                # The back of the deck mount is a step, with the two jambs on either side.
                spans = [(-14, -8), (8, 14)] if a == 180 and not hanging else [(-14, 14)]
                for l, r in spans:
                    prism(s, 'x', [(-21.5, -23), (-21.5, -19.5), (-19, -17.5),
                                   (-16, -17.5), (-16, -22), (-18, -23)], l, r, 'porcelain',
                          on={0: flank, 1: plate, 2: tread})
                # Shorter armour at each change of direction, with a raised tie-down.
                with s.turned(('y', 45, (0, 0, 0))):
                    prism(s, 'x', [(-25, -23.5), (-25, -20), (-22, -17.8), (-18, -17.8),
                                   (-18, -22.5)], -6.5, 6.5, 'stone', on={0: flank, 1: plate})
                    prism(s, 'x', [(-26, -23.75), (-26, -22.25), (-22, -18.25), (-20, -18.25),
                                   (-20, -23.75)], -2.5, 2.5, 'joint', on={1: tread})
        if hanging:
            for y in (-22.75, -19.75):
                s.box((-5, y, -9), (5, y + 1, -6.75), 'trim', skip=('north',))
        else:
            s.box((-8, -24, -8), (8, -22, 8), 'stone', on={'up': tread}, only=('up', 'down'))
            s.box((-8, -24, 21), (8, -22, 24), 'socket', on={'up': tread}, skip=('north',))
    return s


def part(suffix: str) -> Solid:
    return Solid(ID + suffix, res=32, ground=False, dirt=0, wear=.82)


def cheek(p: Paint):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    u, v = abs(x), abs(y)
    r = np.hypot(x, y)
    p.lay('#b5b8b4', (r < 18) | (u + v * .45 > 31), of='paint')
    p.joint(((abs(r - 18) < .6) | (abs(u + v * .45 - 31) < .6)).astype(float), .19, .25)
    p.lay(GOLD, abs(r - 15.5) < .75, of='brass')
    p.joint(((abs(u - 10) < .6) & (v > 15)).astype(float), .16, .25)
    p.lay(INK, (u < 6) & (abs(v - 24) < 2.6), of='paint')
    inlay(p, (u < 4.5) & (abs(v - 24) < 1))
    for cx in (-22, 22):
        vent(p, p.w / 2 + cx - 4, p.h / 2 - 7, p.w / 2 + cx + 4, p.h / 2 + 7, 3.5)


def rail(p: Paint):
    plate(p)
    x = p.x if p.w < p.h else p.y
    p.lay(GOLD, (x >= 2) & (x < 3), of='brass')


def lining(p: Paint):
    plate(p)
    x = np.minimum(p.x, p.w - p.x)
    p.lay('#555f61', x < 6, of='paint')
    p.lay(GOLD, (x > 5) & (x < 6), of='brass')
    p.joint(p.every(22, 1, 'y') * (x > 6), .13, .15)
    for cx in (9, p.w - 9):
        vent(p, cx - 2, p.h / 2 - 6, cx + 2, p.h / 2 + 6, 3, 'y')


def radar(p: Paint):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    d = np.hypot(x, y)
    p.lay('#32757a', (abs(d - 3) < .6) | ((d < 6) & (x > 0) & (y < 0)), of='paint')
    inlay(p, (abs(d - 6) < .6) | ((abs(x - y) < .65) & (x < 0) & (d < 6)))
    inlay(p, p.disc(11, 6, 1.1))


def gauge(p: Paint):
    bars = (p.y % 3 < 1.5) & (p.x > 6) & (p.x < 12)
    p.lay('#e7bb64', bars & (p.y < 5), of='paint')
    inlay(p, (bars & (p.y > 5)) | ((p.x < 4) & (p.x > 2) & (p.y > 2) & (p.y < 14)))


def wing(p: Paint):
    plate(p)
    x = abs(p.x - p.w / 2)
    y = p.y - p.h / 2 + np.clip(x - 7, 0, 2)
    p.lay(INK, (abs(y) < 1.9) & (x < 15), of='paint')
    inlay(p, (abs(y) < .85) & (x < 14))


def shoulder(s: Solid, sign: int):
    """A swept fairing below each gun. Keep the rear tip outside the breech's pitch arc."""
    def section(x, top, front, back):
        return [(sign * x, y, z) for z, y in [
            (front, -15), (front + 1, -16.8), (back - 2, -16.8), (back, -15),
            (back - 2, top), (front + 5, top), (front, -13)]]

    loft(s, [section(9.5, -10.8, -16.5, 13), section(15.25, -11.75, -16.5, 13),
             section(17, -13, -14, 11)], 'porcelain',
         on=lambda p, span, side: rail(p) if side in (4, 5) else plate(p))
    s.patches[-1].on = wing
    # A narrow running light at the nose.
    s.box((min(11 * sign, 14 * sign), -15, -16.875),
          (max(11 * sign, 14 * sign), -13.5, -16.45), 'jade', lit=13, skip=('south',))


def chair() -> Solid:
    """One seat carried by the side walls, leaving the floor glass clear."""
    s = part('_seat')
    with s.turned(move=PIVOT):
        s.box((-8.25, -14, 1), (8.25, -12, 5), 'joint', skip=('west', 'east'))
        prism(s, 'x', [(-4, -12), (-4, -10.5), (-3, -9.5), (5, -9.5), (5, -12)], -5, 5, 'seat',
              on={2: tread})
        prism(s, 'x', [(4, -10), (5, 4), (7, 4), (7, -10)], -4.5, 4.5, 'seat', on={0: plate, 2: plate})
        s.box((-3.5, 4, 4.5), (3.5, 7, 7.5), 'stone', on={'south': flank})
        for x in (-6, 6):
            s.box((x - .75, -12.5, 2), (x + .75, -6.5, 4), 'socket')
            s.box((x - 1, -7, -5), (x + 1, -5, 4.5), 'trim')
            s.cyl('y', (x, -3), .75, -5, -2, 'joint', caps=(False, True))
    return s


def canopy(p: Paint, facet: int):
    """Single skin. Photon can make a blended block entity look solid. Leave
    the sight optically clear, with broad cutout reflections around its rim."""
    u = np.minimum(p.x, p.w - p.x)
    rim = (p.y > p.h - 2) if facet == 0 else (p.y < 2) if facet == 4 else False
    gleam = p.x - np.floor(p.y * .7) - (3, 14, -4, 7, 10)[facet]
    shine = ((gleam >= 0) & (gleam < 3)) | ((gleam >= 5) & (gleam < 7) & (p.y < p.h * .55))
    p.cut((u >= 4) & ~(shine | rim))
    p.lay('#244a54', (u < 1) | rim, of='glass')
    p.lay('#71afba', (u >= 3) & (u < 4), of='glass')
    p.lay('#a7d7d6', shine & (u >= 3), of='glass')


def capsule(hanging: bool) -> tuple[Solid, Solid]:
    name = '_underslung' if hanging else ''
    hull, glass = part(name + '_ball'), part(name + '_glass')
    # Sweep the same jambs from the sill past the windscreen and into the roof.
    # On the belly version the roof becomes the observation floor, level with its collision.
    high = 22 if hanging else 19
    profile = [(-12, -17), (-17, -12), (-18, -6), (-18, 3), (-15, 11), (-9, high - 3),
               (-3, high), (8, high), (14, high - 4), (17, 11), (17, -12), (12, -17)]
    flip = ('z', 180 if hanging else 0, (0, 0, 0))
    with hull.turned(flip, move=PIVOT), glass.turned(flip, move=PIVOT):
        for sign in (-1, 1):
            # A bevel around each cheek; the end of the axle stops at its outside.
            rings = [[(sign * x, y * scale, z * scale) for z, y in profile]
                     for x, scale in ((8.25, 1), (9.75, 1), (12.25, .82))]
            loft(hull, rings, 'porcelain', on=lambda p, span, side: rail(p) if span == 0 else plate(p))
            hull.patches[-1].on = cheek
            hull.patches[-2].mat = 'stone'
            hull.patches[-2].on = lining
            shoulder(hull, sign)
            # Paired, angled displays are bolted to the inner cheeks.
            with hull.turned(('y', -22 * sign, (0, 0, 0)), move=(sign * 6.8, -3, -10.75)):
                hull.box((-2.15, -2.25, -1.25), (2.15, 2.25, 0), 'socket', on={'south': plate})
                hull.box((-1.75, -1.75, 0), (1.75, 1.75, .4), 'instrument',
                         on={'south': gauge if sign > 0 else radar}, lit=13, detail=2)

        # The sill and rear lintel land on the exact end edges of the glazing.
        prism(hull, 'x', profile[:3] + [(-14, -6), (-10, -13), (-10, -17)],
              -8.25, 8.25, 'porcelain', on={0: plate, 1: crest, 2: rail})
        back = profile[7:10] + [(13, 11), (7, high - 3)]
        prism(hull, 'x', back, -8.25, 8.25, 'porcelain', on={0: plate, 1: rail})
        if hanging:
            prism(hull, 'x', [(17, 11), (17, -12), (12, -17), (10, -17), (10, 11)],
                  -8.25, 8.25, 'stone', on={0: crest, 1: plate, 4: plate})
        else:
            hull.box((-7, 10.5, 13.5), (7, 11.25, 15.5), 'joint')
            hull.box((-5, 10, 14), (5, 10.5, 15), 'jade', lit=13, skip=('up',))

        for i, ((z, y), (zz, yy)) in enumerate(zip(profile[2:7], profile[3:8])):
            glass.quad([(8.25, yy, zz), (8.25, y, z), (-8.25, y, z), (-8.25, yy, zz)],
                       'crystal', on=lambda p, facet=i: canopy(p, facet), shade=False)
    return hull, glass


def hub(p: Paint):
    u, v = p.x - p.w / 2, p.y - p.h / 2
    d = np.hypot(u, v)
    a = np.arctan2(v, u)
    p.lay('#262d35', d < 9, of='rubber')
    p.lay(GOLD, (abs(d - 9) < .7) | (abs(u) + abs(v) < 4.5), of='brass')
    p.lay(INK, abs(u) + abs(v) < 3.5, of='enamel')
    inlay(p, ((abs(d - 6.7) < .9) & (np.cos(4 * a) < .8)) | (abs(u) + abs(v) < 2.3))


def pod(p: Paint):
    plate(p)
    x = p.x - p.w / 2
    p.lay(GOLD, abs(x) > p.w / 2 - 2, of='brass')
    vent(p, 5, 2, p.w - 5, p.h - 2, 3, 'x', .28)


def trunnion() -> Solid:
    """Cantilevered bearings. The entire pitch sweep stays outside the cheek plates."""
    s = part('_trunnion')
    with s.turned(move=PIVOT):
        for x in (-OFFSET, OFFSET):
            sign = 1 if x > 0 else -1
            s.cyl('x', (0, 0), 5.75, *sorted((sign * 12.25, sign * 14)), 'joint', sides=12,
                  on=flutes, caps=(False, False))
            # Eight-sided pods with a narrowed rear and a gold shoulder at the slide.
            def ring(z, w, h, cut):
                return [(x + dx, y, z) for dx, y in [
                    (-w + cut, h), (w - cut, h), (w, h - cut), (w, -h + cut),
                    (w - cut, -h), (-w + cut, -h), (-w, -h + cut), (-w, h - cut)]]

            loft(s, [ring(-9, 3.25, 4.5, 1.5), ring(-7, 4, 6.5, 2),
                     ring(7.5, 4, 6.5, 2), ring(10, 3.25, 5, 1.5)], 'porcelain',
                 on=lambda p, span, side: pod(p) if span == 1 and side in (0, 4) else plate(p))
            s.patches[-1].on = flank
            s.patches[-2].mat = 'trim'
            s.cyl('x', (0, 0), 6.25, *sorted((20.5 * sign, 22 * sign)), 'socket',
                  sides=12, caps=(sign < 0, sign > 0), cap=hub)
            s.cyl('z', (x, 0), 3.25, -10, -9, 'joint', caps=(True, False))
    return s


def flutes(p: Paint):
    p.lift(-.19 * p.every(3, 1.25, 'x'))
    p.lay(GOLD, p.y < 1, of='brass')


def jacket(p: Paint):
    p.lay('#192533', (p.y > 3) & (p.y < p.h - 3) & (p.every(4, 2, 'y') > .5), of='hole', up=-.25)
    p.lay(GOLD, abs(p.y - 1.5) < .6, of='brass')


def brake(p: Paint):
    # Slots run lengthwise between the two turned collars.
    u = p.x - p.left
    p.lay('#141e29', (u > 1) & (u < p.w - 1) & (p.y > 4) & (p.y < p.h - 3), of='hole', up=-.25)
    p.lay('#949899', abs(p.y - 2) < 1, of='steel')


def bore(p: Paint):
    d = np.hypot(p.x - p.w / 2, p.y - p.h / 2)
    p.lay('#929893', d < p.w * .39, of='steel')
    p.lay('#111820', d < p.w * .31, of='hole', up=-.375)


def barrel(left: bool) -> Solid:
    """A sliding jacket, heat sink and muzzle brake. Kit quads reach the full two blocks."""
    s = part('_barrel_l' if left else '_barrel_r')
    x = -OFFSET if left else OFFSET
    with s.turned(move=PIVOT):
        for a, b, r, mat, paint in [(-32, -28, 2, 'socket', brake), (-28, -21, 1.35, 'joint', None),
                                     (-21, -20, 2, 'trim', None), (-20, -14, 2, 'socket', jacket),
                                     (-14, -8, 2.45, 'joint', flutes)]:
            s.cyl('z', (x, 0), r, a, b, mat, on=paint, cap=bore if a == -32 else None,
                  caps=(a in (-32, -21, -14), b == -28), detail=2 if a == -32 else 1)
    return s


def particle(assets: Path) -> list[Path]:
    from .export import model_json
    p = Paint(1, 1, 'turret').fill('#e6e1d6', of='enamel')
    crest(p)
    texture = assets / 'textures/block' / f'{ID}_particle.png'
    model = assets / 'models/block' / f'{ID}_particle.json'
    few.save(few.flat([p.image()])[0], texture)
    model.write_text(model_json({'parent': 'minecraft:block/cube_all', 'textures': {'all': BLK + texture.stem}}), encoding='utf-8')
    return [model, texture, *stuff.write(texture, p.maps())]


def write(assets: Path, s: Solid) -> list[Path]:
    from .export import model_json
    s.bake(MATERIALS.__getitem__)
    s.square()
    texture = assets / 'textures/block' / f'{s.name}.png'
    path = assets / 'models/block' / f'{s.name}.json'
    model = s.models(BLK + s.name)[0, 0, 0]
    few.save(s.sheet, texture)
    path.write_text(model_json(model), encoding='utf-8')
    return [path, texture, *stuff.write(texture, s.maps)]


def item(assets: Path, name: str, parts: list[Solid], hanging: bool) -> Path:
    from .export import model_json
    view = display({'elements': [{'from': lo.tolist(), 'to': hi.tolist()} for lo, hi in
                                  (s.bounds() for s in parts)]}, (-23 if hanging else 23, 215, 0))
    # The vanilla hand transforms assume a one-block cube.
    for hand, turn in (('righthand', 45), ('lefthand', 225)):
        view['firstperson_' + hand] = {'rotation': [0, turn, 0], 'scale': [.13] * 3}
        view['thirdperson_' + hand] = {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [.115] * 3}
    model = {
        'parent': 'minecraft:block/block',
        'loader': 'neoforge:composite',
        'textures': {'particle': BLK + ID + '_particle'},
        'children': {s.name: {'parent': BLK + s.name} for s in parts},
        'display': view,
    }
    path = assets / 'models/item' / f'{name}.json'
    path.write_text(model_json(model), encoding='utf-8')
    return path


def vapour_trail() -> Canvas:
    """The white trail a round leaves (particle/vapour_trail): the game draws it as a ribbon along the round's way with
    its width across x, so all there is to it is how it thins out from the middle to nothing at the edges."""
    c = Canvas(32, 8)
    for x in range(32):
        d = (x + 0.5 - 16) / 16
        alpha = round(255 * max(0.0, 1 - d * d) ** 2.4)
        for y in range(8):
            c.put(x, y, (255, 255, 255, alpha))
    return c


def export(root: Path) -> list[Path]:
    from .export import assets
    a = assets(root, 'facility', 'apoc_facility')
    for directory in ('models/block', 'models/item', 'textures/block', 'blockstates'):
        (a / directory).mkdir(parents=True, exist_ok=True)
    few.fresh()
    out = [vapour_trail().save(a / 'textures/particle/vapour_trail.png'), *particle(a)]
    common = [chair(), trunnion(), barrel(True), barrel(False)]
    for s in common:
        out.extend(write(a, s))
    for hanging in (False, True):
        name = ID + ('_underslung' if hanging else '')
        base = mount(hanging)
        hull, glass = capsule(hanging)
        for s in (base, hull, glass):
            out.extend(write(a, s))
        out.append(item(a, name, [base, hull, *common, glass], hanging))

    # All 27 cells are invisible. Only their particles use the blockstate model.
    for name in (ID, ID + '_underslung', ID + '_part'):
        path = a / 'blockstates' / f'{name}.json'
        state = {'variants': {'': {'model': BLK + ID + '_particle'}}}
        path.write_text(json.dumps(state, indent=2) + '\n', encoding='utf-8')
        out.append(path)
    return out
