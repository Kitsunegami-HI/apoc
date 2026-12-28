"""Cabin vestibule, open treatment cradles and brass-framed ship lift. Two texels per sixteenth."""
from __future__ import annotations

from functools import partial
import numpy as np

from . import few, stuff
from .bridge import (AMBER, GOLD, INK, MATERIALS, NS, belt, crest, edge, faceplate, finish, glow,
                     panel, solid, trim, variants)
from .export import assets, model_json
from .kits.barriers import prism


PALETTE = MATERIALS | {
    'pad': finish('pad', '#75aaa5', 'leather'),
    'linen': finish('linen', '#faf3df', 'cloth'),
    'leaf': finish('leaf', '#599882', 'paint'),
    'sprig': finish('sprig', '#8bb4a0', 'paint'),
    'mint': finish('mint', '#b7d9cc', 'enamel'),
    'ocean': finish('ocean', '#23565b', 'enamel'),
}


def symbol(p, kind):
    trim(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r = np.hypot(x, y)
    if kind == 0:
        shape = (np.maximum(abs(x), abs(y)) < 7) & (np.minimum(abs(x), abs(y)) < 2.4)
    elif kind == 1:
        shape = ((r < 6) | ((r < 8) & (np.cos(np.arctan2(x, y) * 8) > .15))) & (r > 3)
    else:
        shape = (abs(abs(x) - y - 7) < 1.35) & (abs(x) < 8)
        shape |= (abs(x) < 5.5) & (y >= -.3) & (y < 6) & ((abs(x) > 1.6) | (y < 2))
    glow(p, shape, AMBER if kind == 1 else '#9bffed')
    p.lay(GOLD, (r > 9.2) & (r < 10.2) & (abs(y) < 5), of='brass')


def keys(p):
    panel(p)
    x, y = abs(p.x - p.w / 2), p.y
    glow(p, (abs(x - y + 2) < 1) & (x < 5.5) | ((x < 4) & (y > 7) & (y < 12) & ((x > 1.4) | (y < 9))))
    p.lay(GOLD, abs(y - 14) < .68, of='brass')
    glow(p, (abs(y - 17) < 1.1) & ((abs(x - 4) < 1.05) | (x < 1.05)), AMBER)


def arrow(p):
    trim(p)
    x, y = abs(p.x - p.w / 2), p.y
    for i in (-1, 0, 1):
        glow(p, (abs(x - y + 3 + 4 * i) < 1) & (x < 5.7) & (edge(p) > 2.6))
    glow(p, (x > 9) & (edge(p) > 3) & (abs(y - p.h / 2) < 1), AMBER)


def rate(p):
    trim(p)
    glyphs = ['          ###  ###    #  # ',
              '    #       #  # #   #  #  ',
              '    #       #  # #     #   ',
              '  #####    #   # #    #    ',
              '    #      #   # #   #     ',
              '    #     #    # #  #  #   ',
              '          #    ### #  #    ']
    for row, line in enumerate(glyphs):
        for col, pixel in enumerate(line):
            if pixel == '#':
                glow(p, (abs(p.x - (col + .5)) < .6) & (abs(p.y - (2 * row + 8)) < 1.1), '#a1ffe4')


def heartbeat(p):
    trim(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    p.lay('#244d57', (edge(p) > 2.5) & ((p.x % 4 < 1) | (p.y % 4 < 1)), of='glass')
    trace = np.interp(x, [-14, -9, -7, -5, -3, -1, 1, 3, 5, 7, 14], [0, 0, -2, 0, 0, -6, 4, 0, 0, -1, 0])
    glow(p, (abs(y - trace) < 1.1) & (edge(p) > 3))
    glow(p, (p.y > p.h - 5) & (p.y < p.h - 3) & (p.x % 3 < 1.5) & (edge(p) > 2), AMBER)


def platform(p):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r, a = np.hypot(x, y), np.arctan2(y, x)
    panel(p)
    p.lay(INK, r < 35, of='iron')
    p.lay('#4c666b', r < 30, of='iron')
    p.lay(GOLD, (abs(r - 35) < 1.5) | (abs(r - 22) < .9) | (abs(abs(x) + abs(y) - 13) < 1.8), of='brass')
    glow(p, ((abs(r - 32) < 1.2) & (np.cos(12 * a) > -.66)) | ((abs(r - 24) < 2.3) & (np.cos(32 * a) > .88)))
    glow(p, abs(x) + abs(y) < 7)


def lift():
    s = solid('suite_lift')
    # 3 by 3, controls at the same south centre and height as the compact lift.
    s.box((0, 0, 0), (48, 1, 48), 'shell', on={'up': platform}, skip=('down',))
    s.box((0, 1, 46), (48, 57, 48), 'shell', on={'north': trim, 'south': panel})
    for x in (6, 15, 33, 42):
        s.box((x - .65, 1, 45), (x + .65, 56, 46), 'brass', skip=('south',))
    for x in (10, 38):
        s.box((x - .65, 9, 45.5), (x + .65, 43, 46), 'cyan', skip=('south',), lit=13)
    s.box((18, 14, 45.6), (30, 32, 46), 'bronze', on={'north': trim}, skip=('south',))
    s.box((20, 18, 45), (28, 28, 45.6), 'display', on={'north': keys}, lit=14, skip=('south',))
    s.box((17, 34, 45.3), (31, 41, 46), 'display', on={'north': arrow}, lit=13, skip=('south',))
    for x in (0, 1):
        flip = 48 * x
        def span(a, b):
            return (flip - b, flip - a) if x else (a, b)
        def box(a, b, bottom, top, z1, z2, mat, **kw):
            l, r = span(a, b)
            s.box((l, bottom, z1), (r, top, z2), mat, **kw)
        # Fluted jambs, rails and a row of ivory cheek panels.
        box(0, 3, 1, 57, 6, 46, 'ivory', on={'side': trim}, skip=('south',))
        box(3, 4.1, 1, 7, 6.3, 45, 'dark', on={'side': belt})
        box(3, 3.85, 40, 53, 6.3, 45, 'shell', on={'side': faceplate})
        for z in (12, 39):
            box(3, 4.4, 7, 40, z, z + 2, 'brass')
            box(4.4, 4.65, 12, 35, z + .44, z + 1.56, 'cyan', lit=13)
        axis = span(5.5, 5.5)[0]
        s.cyl('z', (axis, 14), .81, 12, 41, 'brass', 8)
        for z in (13, 40):
            box(4.4, 5.9, 12.4, 13.8, z - .81, z + .81, 'steel')
        box(.08, 5.9, 1, 57, .4, 6, 'dark', on={'north': panel})
        for y1, y2, mat in ((1, 8, 'steel'), (8, 10, 'brass'), (10, 45, 'ivory'), (45, 47, 'brass'), (47, 57, 'shell')):
            box(.3, 5.5, y1, y2, 0, 2.2, mat, on={'north': trim if mat == 'ivory' else panel})
        box(2.3, 3.5, 12, 43, -.28, 0, 'cyan', lit=14, skip=('south',))
        # Faceted crown around the opening.
        def point(u, v):
            return flip - u if x else u, v
        prism(s, 'z', [point(5.9, 45), point(5.9, 57), point(17.9, 57)], .5, 6, 'shell')
        s.tube([(*point(5.95, 44.6), .25), (*point(18.3, 56.95), .25)], .49, 'brass', sides=6)
        box(5.9, 16.9, 1, 2, .36, 2, 'brass')
    s.box((0, 57, 0), (48, 64, 48), 'ivory', on={'side': trim, 'up': panel, 'down': trim})
    s.box((14, 55, .06), (34, 61.5, 2.6), 'bronze', on={'north': panel})
    s.box((15, 55.5, -.4), (33, 61, .06), 'display', on={'north': arrow}, lit=14, skip=('south',))
    s.cyl('y', (24, 24), 12, 56, 57, 'dark', 12, caps=(False, False))
    s.cyl('y', (24, 24), 11.8, 55.5, 56, 'brass', 12)
    s.cyl('y', (24, 24), 10.5, 55.1, 55.5, 'light', 12, lit=14, caps=(True, False))
    return s


def quilting(p):
    d = edge(p)
    p.lift(.08 * np.minimum(1, d / 3))
    p.joint((abs(d - 1.5) < .6).astype(float), .2, .2)
    p.lay('#a6d7c7', (abs(d - 2.5) < .59) | (p.y % 12 < 1), of='cloth')


def bed():
    s = solid('suite_recovery')
    s.box((2, 0, 1), (14, 3, 31), 'dark', on={'side': belt}, skip=('down',))
    s.box((1, 3, .75), (15, 4.3, 31.25), 'brass')
    s.box((0, 4.3, .25), (16, 7.4, 31.75), 'ivory', on={'south': faceplate, 'side': panel})
    s.box((1, 7.4, 1), (15, 9, 30), 'pad', on={'up': quilting})
    s.box((2.5, 9, 2), (13.5, 10.6, 8), 'linen', on={'up': quilting}, skip=('down',))
    for x in (0, 15):
        s.box((x, 7.4, 2), (x + 1, 10.75, 30), 'bronze')
        s.box((x + .1, 10.75, 4), (x + .9, 11.08, 18), 'cyan', lit=12, skip=('down',))
    s.box((1, 7.4, 30), (15, 10, 31.75), 'mint', on={'south': belt})
    return s


def fixtures():
    for name in ('tower', 'trace', 'top', 'hood', 'locker', 'cross', 'tools', 'home',
                 'fern', 'bench', 'pendant', 'compass', 'rib', 'fin', 'guard', 'canopy', 'sill', 'rates'):
        s = solid('suite_' + name)
        if name == 'tower':
            s.box((0, 0, 4), (16, 16, 16), 'shell', on={'north': faceplate}, skip=('up', 'down', 'south'))
            s.box((1, 10, 2), (15, 14, 4), 'ocean', on={'north': belt}, skip=('south',))
        if name == 'trace':
            s.box((0, 0, 5), (16, 16, 16), 'ivory', on={'side': panel}, skip=('down', 'south'))
            s.box((.4, 1.5, 3.25), (15.6, 14.6, 5), 'brass', skip=('south',))
            s.box((1, 2, 2.7), (15, 14, 3.25), 'display', on={'north': heartbeat}, lit=13, skip=('south',))
        if name == 'top':
            prism(s, 'x', [(4, 0), (0, 10), (0, 15), (12, 15), (16, 11), (16, 0)], .1, 15.9, 'ivory', on={0: crest, 2: belt})
        if name == 'hood':
            prism(s, 'x', [(0, 9), (0, 11), (4, 15), (16, 15), (16, 10), (4, 10)], .1, 15.9, 'mint', on={0: belt, 1: trim}, skip=(3,))
            s.box((2, 9.3, 4), (14, 10, 15), 'light', lit=14, skip=('up',))
        if name == 'locker':
            s.box((0, 0, 4), (16, 16, 16), 'ivory', on={'north': trim}, skip=('south',))
            for y in (2, 9):
                s.box((1.5, y, 3), (14.5, y + 5, 4), 'shell', on={'north': panel}, skip=('south',))
                s.box((5, y + 3, 2.3), (11, y + 3.75, 3), 'brass', skip=('south',))
                s.box((2.5, y + 2, 2.8), (3.5, y + 3, 3), 'cyan', lit=11, skip=('south',))
        if name == 'rates':
            s.box((.5, .5, 14), (15.5, 15.5, 16), 'bronze', skip=('south',))
            s.box((1, 1, 13.4), (15, 15, 14), 'display', on={'north': rate}, lit=13, skip=('south',))
        if name in ('cross', 'tools', 'home'):
            s.box((.5, .5, 14), (15.5, 15.5, 16), 'brass', skip=('south',))
            s.box((1, 1, 13.4), (15, 15, 14), 'display',
                  on={'north': partial(symbol, kind=('cross', 'tools', 'home').index(name))}, lit=13, skip=('south',))
        if name == 'fern':
            s.cyl('y', (8, 8), 4.8, 0, 6.2, 'ivory', 8, r2=6.3, on=panel)
            s.cyl('y', (8, 8), 6.5, 6.2, 7.3, 'brass', 8, cap=panel, caps=(False, True))
            for i in range(12):
                a = np.pi * i / 6
                dx, dz = np.cos(a), np.sin(a)
                side = np.array([-dz, 0, dx]) * 2
                lo = np.array([8, 7.3, 8])
                mid = np.array([8 + 3.5 * dx, 11 + i % 3, 8 + 3.5 * dz])
                tip = np.array([8 + 6 * dx, 11 + (i % 3) * 2, 8 + 6 * dz])
                s.quad([lo, mid + side, tip, mid - side], 'sprig' if i % 2 == 0 else 'leaf', both=True)
        if name == 'bench':
            s.box((1, 0, 3), (15, 5, 15), 'shell', on={'north': trim}, skip=('down',))
            s.box((0, 5, 2), (16, 6.5, 16), 'brass')
            s.box((.1, 6.5, 1), (15.9, 9, 13), 'seat', on={'up': quilting})
            s.box((.1, 6.5, 13), (15.9, 16, 16), 'pad', on={'north': quilting})
        if name == 'pendant':
            s.cyl('y', (8, 8), 7.75, 14.75, 16, 'bronze', 12, caps=(True, False))
            s.cyl('y', (8, 8), 6.5, 13.65, 14.75, 'light', 12, lit=14, caps=(True, False))
        if name == 'compass':
            s.box((0, 0, 0), (16, 16, 16), 'ocean', on={'up': crest})
        if name == 'rib':
            s.box((0, 0, 12), (16, 16, 16), 'ivory', on={'north': trim}, skip=('south', 'up', 'down'))
            s.box((6.5, 0, 11), (9.5, 16, 12), 'brass', skip=('up', 'down', 'south'))
            s.box((7.5, 0, 10.7), (8.5, 16, 11), 'cyan', skip=('up', 'down', 'south'), lit=12)
        if name in ('fin', 'guard'):
            h = 15 if name == 'fin' else 10
            prism(s, 'x', [(12, 2), (10.8, 5), (10.8, h - 3), (13, h), (16, h), (16, 3)], .6, 15.4, 'ivory', on={1: trim, 2: belt})
            s.box((3, 5.5, 10.35), (13, 6.45, 10.8), 'cyan' if h > 10 else 'brass', lit=10, skip=('south',))
            if h > 10:
                s.cyl('z', (8, 10), 2.1, 10, 10.8, 'brass', 10, caps=(True, False))
                s.cyl('z', (8, 10), 1.4, 9.6, 10, 'display', 10, caps=(True, False))
        if name == 'canopy':
            # An open, cantilevered arch. No pane between the doctor and the patient.
            arc = [(0, 0), (0, 7), (2.75, 11.5), (6, 13.1), (10, 13.1), (13.25, 11.5), (16, 7), (16, 0)]
            for z in (3, 13):
                s.tube([(x, y, z) for x, y in arc], .79, 'brass' if z == 13 else 'ivory', sides=6)
            s.tube([(x, y, 2.2) for x, y in arc[1:-1]], .38, 'cyan', sides=6, lit=14)
            for x in (.6, 15.4):
                s.box((x - .55, .12, 3), (x + .55, 1.35, 14), 'ocean')
        if name == 'sill':
            s.box((0, 0, 0), (16, .65, 16), 'brass', skip=('down', 'east', 'west'))
            s.box((0, .65, 1), (16, 1, 15), 'ocean', on={'up': belt}, skip=('down', 'east', 'west'))
        yield s


def export(root):
    a = assets(root, 'ark', 'apoc_ark')
    out = []
    for name in ('textures/block', 'blockstates', 'models/block', 'models/item'):
        (a / name).mkdir(parents=True, exist_ok=True)

    def write(name, data):
        path = a / (name + '.json')
        path.write_text(model_json(data), encoding='utf-8')
        out.append(path)

    def bake(s):
        few.fresh()
        s.bake(PALETTE.__getitem__)
        s.square()
        texture = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, texture)
        out.extend([texture, *stuff.write(texture, s.maps)])

    def item(s, name, center, scale):
        m = s.models(NS + s.name, free=True)[0, 0, 0]
        for q in m['quads']:
            for point in q['points']:
                for i, c in enumerate(center):
                    point[i] -= c - 8
        m['display'] = {k: {'rotation': r, 'scale': [scale * factor] * 3} for k, r, factor in (
            ('gui', [28, 215, 0], 1), ('ground', [0, 0, 0], .4), ('fixed', [0, 0, 0], .8),
            ('firstperson_righthand', [0, 45, 0], .55), ('thirdperson_righthand', [75, 45, 0], .55))}
        write('models/item/' + name, m)

    s = lift()
    bake(s)
    pieces = s.models(NS + s.name, (3, 4, 3))
    frame, controls = {}, {}
    for y in range(4):
        for z in range(3):
            for x in range(3):
                i = y * 9 + z * 3 + x
                name = f'suite_lift_{i}'
                model = pieces.get((x, y, z), {'textures': {'particle': NS + s.name}})
                write('models/block/' + name, model)
                frame.update(variants(name, f'cell={i},'))
                if i in (7, 16):
                    half = 'lower' if i == 7 else 'upper'
                    controls.update(variants('cabin_lift_' + half, f'wide=false,half={half},'))
                    controls.update(variants(name, f'wide=true,half={half},'))
    write('blockstates/cabin_lift', {'variants': controls})
    write('blockstates/lift_frame', {'variants': frame})
    item(s, 'cabin_lift', (24, 32, 24), .196)

    s = bed()
    bake(s)
    pieces = s.models(NS + s.name, (1, 1, 2))
    states = {}
    for z, part in enumerate(('head', 'foot')):
        name = 'suite_recovery_' + part
        write('models/block/' + name, pieces[0, 0, z])
        states.update(variants(name, f'part={part},'))
    write('blockstates/recovery_pod', {'variants': states})
    item(s, 'recovery_pod', (8, 6, 16), .454)
    variants_by_kind = {}
    for i, s in enumerate(fixtures()):
        bake(s)
        write('models/block/' + s.name, s.models(NS + s.name)[0, 0, 0])
        variants_by_kind.update(variants(s.name, f'kind={i},'))
    for i, model in enumerate(('bridge_marble', 'bridge_border', 'ark_ivory_panel', 'ark_ivory_panel_trimmed'), 18):
        variants_by_kind.update(variants(model, f'kind={i},'))
    write('blockstates/suite_detail', {'variants': variants_by_kind})
    return out
