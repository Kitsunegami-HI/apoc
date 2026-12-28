"""Bridge furnishings at 32 texels per block. The panels are lit in the model.
The actual terrain is drawn by BridgeProjector, never painted on the screen.
"""
from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from . import few, stuff
from .kits.barriers import prism
from .kits.medical import Solid
from .marks import bolts, vent
from .solid import Mat
from .surface import STUFF, Paint

NS = 'apoc_ark:block/'
GOLD, INK, ICE, AMBER = '#c2a271', '#35414a', '#87ebeb', '#ecbd6b'
DIRECTIONS = ('north', 'east', 'south', 'west')


def finish(name, colour, of):
    def sheet():
        p = Paint(2, 2, 'bridge', name).fill(colour, of=of)
        p.lift((p.cloud(10, 'soft') - .5) * .045, flat=True)
        return p
    return Mat(sheet, of=of, ao=.56, edge=.072)


MATERIALS = {name: finish(name, colour, of) for name, colour, of in (
    ('ivory', '#e4dfd3', 'enamel'), ('shell', '#cecac0', 'enamel'), ('ash', '#adaea9', 'paint'),
    ('stone', '#d4cbbd', 'tile'), ('dark', INK, 'iron'), ('brass', GOLD, 'brass'),
    ('steel', '#68737b', 'steel'), ('bronze', '#91744d', 'brass'), ('seat', '#34535a', 'leather'),
    ('display', '#123443', 'glass'), ('visor', '#7eaaac', 'glass'), ('glass', '#b5d8dc', 'glass'),
    ('light', '#fff2cb', 'lamp'), ('cyan', ICE, 'lamp'))}


def solid(name):
    return Solid(name, ground=False, wear=.75, dirt=0)


def glow(p: Paint, where, colour=ICE):
    p.lay(colour, where, of='lamp')
    light = p.lab[..., STUFF][..., 4]
    light[:] = np.maximum(light, .48 * where)


def edge(p):
    return np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))


def panel(p):
    d = edge(p)
    p.joint((d < .83).astype(float), .145, .125)
    p.lift((abs(d - 1.5) < .5) * .052)
    if min(p.w, p.h) >= 10:
        bolts(p, 2.5, r=.72, colour='#847e76')


def trim(p):
    panel(p)
    p.lay(GOLD, abs(edge(p) - 2.5) < .54, of='brass')


def belt(p):
    p.lay(GOLD, abs(p.y - p.h / 2) < .74, of='brass')
    p.joint((abs(p.y - p.h / 2 - 1.3) < .46).astype(float), .16, .12)


def crest(p):
    panel(p)
    x, y = abs(p.x - p.w / 2), abs(p.y - p.h / 2)
    d = x + y
    wings = (abs(y + np.minimum(x * .6, 8) - 8) < .75) & (x > 6)
    p.lay(GOLD, (d < 7) | wings, of='brass')
    p.lay(INK, d < 5, of='enamel')
    glow(p, d < 3.5)


def faceplate(p):
    panel(p)
    x = abs(p.x - p.w / 2)
    p.joint((abs(x - 6) < .67).astype(float), .23, .18)
    vent(p, 4, p.h - 8, p.w - 4, p.h - 3, 3.5, 'x', .24)
    glow(p, (x < 4) & (abs(p.y - 4) < 1))


def instrument(p, kind=0):
    """An azimuth dial, a relief trace and a bank of power meters, inset under dark glass."""
    trim(p)
    d = edge(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r = np.hypot(x, y)
    a = np.arctan2(y, x)
    h = p.h * .32
    p.lay('#244e58', ((p.y % 5 < 1) | (p.x % 6 < 1)) & (d > 3), of='glass')
    p.lay('#458993', (d > 4) & ((abs(y) < .55) | (abs(x) < .55)), of='glass')
    if kind == 0:
        glow(p, (abs(r - h) < .65) | (abs(r - h * .53) < .6)
             | ((abs(r - h * .8) < 1.3) & (np.cos(a * 20) > .55)))
        glow(p, (r < 1.7) | ((r < h) & (abs(.5 * x + y) < .6) & (x > 0)), AMBER)
        glow(p, (abs(y) < 5) & (p.y % 3 < 1.25) & (abs(x) > h + 2) & (d > 5))
    elif kind == 1:
        wave = 3 * np.sin(x * .34) + 1.6 * np.sin(x * .88)
        glow(p, (abs(y + wave) < .9) & (d > 4))
        glow(p, (abs(y - 6) < .7) & (p.x % 4 < 2) & (d > 4), AMBER)
    else:
        bars = ((p.x - 6) % 4 < 2.5) & (d > 5)
        glow(p, bars & (y > -5 * np.cos(np.floor((p.x - 6) / 4))) & (y < h * .8))
        glow(p, bars & (abs(y + h * .8) < .85), AMBER)


def well(p):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r, a = np.hypot(x, y), np.arctan2(y, x)
    p.lay('#2e6572', (abs((x + .5) % 6.75 - .5) < .39) | (abs((y + .5) % 6.75 - .5) < .39), of='glass')
    p.lay('#558e95', (abs(r - 39) < .55) | (abs(r - 22) < .55) | ((abs(r - 42) < 1.9) & (np.cos(a * 64) > .65)), of='glass')
    glow(p, (abs(edge(p) - 1.5) < .6) | (abs(r - 6) < .75))
    glow(p, (abs(x) + abs(y) < 3) | ((abs(x) < 4) & (abs(y + 51 - abs(x)) < 1)), AMBER)


def chart():
    """Each of the four instrument banks wraps an octagonal shell. The projection fits the entire square aperture."""
    s = solid('bridge_chart')
    # The well and its lining are a continuous image, split at block boundaries.
    s.box((13, 0, 13), (67, 13, 67), 'display', on={'up': well}, only=('up', 'down'), lit=9, shade=False)
    for a in range(0, 360, 90):
        with s.turned(('y', a, (40, 0, 40))):
            # Pedestal and kick plate, narrower than the instrument overhang.
            s.box((14, 0, 3), (66, 2, 13), 'dark', on={'north': belt})
            for i in range(3):
                x = 16 + i * 16
                s.box((x, 2, 5), (x + 16, 11, 13), 'shell', on={'north': faceplate if i != 1 else crest})
                s.box((x + 1, .35, 2), (x + 15, 2.4, 5.5), 'steel', on={'north': belt})
            for x in (16, 32, 48, 64):
                s.box((x - 1, 1, 4), (x + 1, 10.5, 6), 'bronze', on={'north': belt})
            # Sealed, chamfered corners with recessed downlights.
            prism(s, 'y', [(14, 3.5), (16, 3.5), (16, 13), (13, 16), (3.5, 16), (3.5, 14)],
                  .25, 10.75, 'ash', on={5: crest})
            s.box((14, 10, 1), (66, 11, 13), 'dark')
            prism(s, 'y', [(12, 0), (16, 0), (16, 13), (13, 16), (0, 16), (0, 12)],
                  11, 15.75, 'ivory', on={5: belt, 7: trim})
            # The sloped display is part of the bezel, not a second face laid against it.
            for i in range(3):
                x = 16 + i * 16
                prism(s, 'x', [(0, 11), (0, 12.5), (10, 16), (13, 16), (13, 11)], x, x + 16,
                      'ivory', on={0: belt, 1: lambda p, k=i: instrument(p, (k - 1) % 3), 2: rail_line})
                for patch in s.patches[-7:]:
                    if patch.name == 'body face 1':
                        patch.mat, patch.lit, patch.detail = 'display', 12, 1.75
            for x in (16, 32, 48, 64):
                prism(s, 'x', [(-.3, 11.25), (-.3, 13), (10, 16.6), (12.5, 16.6), (12.5, 12)],
                      x - .85, x + .85, 'brass')
    return s


def rail_line(p):
    p.lay(GOLD, abs(p.y - 1.5) < .55, of='brass')
    p.lay(INK, abs(p.y - p.h + 1.25) < 1.15, of='paint')
    glow(p, (abs(p.y - p.h + 1.5) < .68) & (abs(p.x - p.w / 2) < 9))


def telemetry(p):
    # Live figures are drawn in WatchInstruments on this dark, recessed face.
    trim(p)
    d = edge(p)
    p.lay('#0b2630', d > 3, of='glass')
    glow(p, (abs(d - 3.5) < .55) & (abs(p.x - p.w * .5) > p.w * .38))


def console(repair=False):
    """A three-section watch station, or the one-cell repair terminal."""
    s = solid('bridge_service' if repair else 'bridge_console')
    w = 16 if repair else 48
    feet = (1, w - 4)
    for x in feet:
        prism(s, 'x', [(1, 0), (3, 2), (5, 8), (13, 10), (15, 0)], x, x + 3, 'ash', end_on=panel)
        s.box((x - .5, 0, .5), (x + 3.5, 1, 15.5), 'dark', on={'north': belt}, skip=('down',))
    s.box((0, 8, .5), (w, 10, 15.5), 'ivory', on={'north': belt, 'up': panel})
    s.box((2, 1, 11), (w - 2, 8, 14), 'dark', on={'north': faceplate})
    for k in range(w // 16):
        x = 16 * k
        prism(s, 'x', [(4, 10), (12.5, 16), (15.5, 16), (15.5, 10)], x, x + 16, 'shell',
              on={0: (lambda p: instrument(p, 2)) if repair else telemetry, 1: rail_line, 2: faceplate})
        s.patches[-6].mat, s.patches[-6].lit, s.patches[-6].detail = 'display', 12, 1.5
        s.box((x + 2, 10, 1), (x + 14, 10.5, 3.75), 'dark', on={'up': keys}, skip=('down',))
    if repair:
        s.box((3, 1.5, 3), (13, 8, 11), 'shell', on={'north': service})
    else:
        for x in (15, 31):
            prism(s, 'x', [(3.5, 10), (12.25, 16.5), (15, 16.5), (15, 10)], x, x + 2, 'ivory', on={0: trim})
    return s


def keys(p):
    buttons = (p.x % 3 < 2) & (p.y % 3 < 2)
    p.lay('#829497', buttons, of='paint', up=.125)
    glow(p, buttons & (p.x < 5))
    glow(p, buttons & (p.x > p.w - 4), AMBER)


def service(p):
    panel(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    glow(p, ((abs(x + y) < 1.4) & (abs(x) < 5)) | (abs(np.hypot(x - 3, y + 3) - 2.4) < .9), AMBER)


def chair():
    s = solid('bridge_chair')
    s.cyl('y', (8, 8), 6.5, 0, 1, 'dark', sides=12)
    s.cyl('y', (8, 8), 2.15, 1, 6.25, 'brass', caps=(False, False))
    s.box((2.75, 6, 2), (13.25, 7.5, 13), 'ivory')
    s.box((3, 7.5, 2.5), (13, 9, 12.5), 'seat', on={'up': panel})
    prism(s, 'x', [(10.5, 8), (12, 16), (14, 16), (13, 7)], 3.3, 12.7, 'ivory', on={0: panel, 2: crest})
    for x in (1.75, 14.25):
        s.box((x - .5, 6.5, 8), (x + .5, 11, 11), 'brass')
        s.box((x - .85, 11, 3), (x + .85, 12, 12), 'seat')
        s.box((x - 1, 6.25, 8.25), (x + 1.05, 7, 10.75), 'dark')
    return s



def floor(s, kind):
    def stone(p):
        d = edge(p)
        p.joint((d < .52).astype(float), .13, .125)
        p.lift((abs(d - 1.4) < .5) * .04)
        p.lift((p.cloud(11, 'stone', stretch=3.2) - .5) * .06)
        if kind == 'border':
            v = abs(p.y - 16)
            p.lay(INK, v < 4, of='tile')
            p.lay(GOLD, (abs(v - 5.5) < .6) | (v < 1), of='brass')
            glow(p, (abs(p.x - 16) + v < 3.5))
        if kind == 'coffer':
            p.lay('#b7ad9f', d < 2.2, of='paint')
            p.lay(GOLD, abs(d - 3.5) < .58, of='brass')
            p.lift((d < 4) * -.07)
    s.box((0, 0, 0), (16, 16, 16), 'ivory' if kind == 'coffer' else 'stone', on={'up': stone, 'down': stone})


def window(s, vaulted):
    # Narrow highlights at the edge of the opening, with optical clearance through the centre.
    def glint(p):
        p.cut((p.x > 1.8) & (p.x < p.w - 3.5))
        p.lay('#78969c', p.x < 2, of='glass')
    # A ribbon whose outside bows up into the vault. All adjacent panels share the exact edge.
    points = [(14, 0), (13, 5), (10, 10), (5, 14), (0, 16)] if vaulted else [(14, 0), (14, 16)]
    for (z, y), (zz, yy) in zip(points, points[1:]):
        s.quad([(16, yy, zz), (16, y, z), (0, y, z), (0, yy, zz)], 'glass', glint, both=True)
        prism(s, 'x', [(z - .85, y), (z + .85, y), (zz + .85, yy), (zz - .85, yy)],
              0, 1.25, 'steel', on={3: belt}, skip=(0, 2))
    if vaulted:
        prism(s, 'x', [(0, 13.5), (2.75, 15.5), (2.75, 16), (0, 16)], 1.25, 16, 'ivory', on={0: belt})
        s.box((1.25, .35, 12.75), (16, 1.5, 15), 'brass')


def pier(s):
    s.box((0, 0, 5), (16, 16, 16), 'shell', on={'north': trim})
    prism(s, 'y', [(2, 5), (2, 2), (4, .5), (12, .5), (14, 2), (14, 5)], 0, 16, 'ivory', on={2: rail_line})
    for x in (2.25, 13.75):
        s.box((x - .5, .4, 1), (x + .5, 15.6, 2.5), 'brass')
    s.box((7.5, .35, .05), (8.5, 15.65, .55), 'light', lit=14)


def rail(s):
    s.box((0, 0, 5), (16, 3, 11), 'shell', on={'side': belt})
    s.box((0, 3, 7.25), (16, 4, 8.75), 'brass')
    s.box((0, 14, 7), (16, 15.5, 9), 'brass')
    for x in (1.25, 14.75):
        s.box((x - .5, 4, 7.35), (x + .5, 14, 8.65), 'bronze')
        s.box((x - .9, 4, 7.1), (x + .9, 5.25, 8.9), 'brass')
    s.box((0, 8, 7.55), (16, 8.75, 8.45), 'brass')
    s.box((.5, 14.5, 6.75), (15.5, 15.25, 9.25), 'bronze')


def halo(p):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r, a = np.hypot(x, y), np.arctan2(y, x)
    p.lay(GOLD, (abs(r - 9) < .65) | ((abs(r - 11.5) < 1) & (np.cos(a * 12) > .35)), of='brass')
    glow(p, (abs(x) + abs(y) < 7) | (abs(r - 13.25) < .66), '#ffe9b7')


def emblem(p):
    # The paired wings on the diagonal bulkheads point to a single illuminated keel.
    x, y = abs(p.x - p.w / 2), p.y - p.h / 2
    shield = x * 1.35 + abs(y)
    wings = abs(y + (x - 10) * .55)
    p.lay(INK, shield < 12, of='paint', up=-.25)
    p.lay(GOLD, (abs(shield - 12) < .9) | ((wings < 1.1) & (x > 7) & (x < 21)), of='brass')
    p.lay(GOLD, ((x > 6) & (x < 18) & (abs(y + (x - 10) * .55 - 4) < .85)), of='brass')
    glow(p, (shield < 6) | ((abs(y) < .7) & (x < 10)))


def architecture():
    for kind in ('marble', 'border', 'coffer', 'window', 'vault', 'pier', 'rail', 'beam', 'dial', 'chamfer', 'arms', 'fascia'):
        s = solid('bridge_' + kind)
        if kind in ('marble', 'border', 'coffer'):
            floor(s, kind)
        if kind in ('window', 'vault'):
            window(s, kind == 'vault')
        if kind == 'pier':
            pier(s)
        if kind == 'rail':
            rail(s)
        if kind in ('chamfer', 'arms'):
            prism(s, 'y', [(0, 16), (16, 0), (16, 12), (12, 16)], 0, 16, 'ivory',
                  on={0: emblem if kind == 'arms' else panel, 2: belt})
            if kind == 'arms':
                s.patches[0].lit = 11
        if kind == 'fascia':
            s.box((0, 0, 0), (16, 16, 16), 'stone', on={'up': trim, 'north': rail_line})
        if kind == 'beam':
            s.box((0, 6, 0), (16, 16, 16), 'ivory', on={'side': belt, 'down': panel})
            prism(s, 'x', [(0, 6), (3, 2.5), (13, 2.5), (16, 6)], 0, 16, 'shell', on={0: belt, 2: belt})
            s.box((0, 1.5, 5), (16, 2.5, 11), 'bronze')
            s.box((0, 1, 6), (16, 1.5, 10), 'light', lit=14)
        if kind == 'dial':
            s.box((0, 9, 0), (16, 16, 16), 'ivory', on={'side': belt})
            s.cyl('y', (8, 8), 8, 8, 9, 'brass', sides=12)
            s.cyl('y', (8, 8), 7.5, 6, 8, 'dark', sides=12, cap=halo, lit=14)
        yield s


def variants(name, key=''):
    return {f'{key}facing={direction}': {'model': NS + name, **({'y': 90 * i} if i else {})}
            for i, direction in enumerate(DIRECTIONS)}


def export(root: Path):
    from .export import assets, model_json
    a = assets(root, 'ark', 'apoc_ark')
    out = []
    for directory in ('models/block', 'models/item', 'textures/block', 'blockstates'):
        (a / directory).mkdir(parents=True, exist_ok=True)

    def write(path, data):
        f = a / (path + '.json')
        f.write_text(model_json(data), encoding='utf-8')
        out.append(f)

    def bake(s):
        few.fresh()
        s.bake(MATERIALS.__getitem__)
        s.square()
        png = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, png)
        out.extend([png, *stuff.write(png, s.maps)])

    wings = {}
    for s, w, d, item in ((chart(), 5, 5, 'chart_table'), (console(), 3, 1, 'bridge_console')):
        bake(s)
        models = s.models(NS + s.name, (w, 1, d))
        for z in range(d):
            for x in range(w):
                i = z * w + x
                name = s.name + '_' + str(i)
                write('models/block/' + name, models[x, 0, z])
                if w == 5:
                    wings.update(variants(name, f'panel={i},'))
                elif i != 1:
                    wings.update(variants(name, f'panel={25 + i // 2},'))
        center = s.name + '_' + str(w * d // 2)
        states = variants('chart_table', 'wide=false,') | variants(center, 'wide=true,') if w == 5 else variants(center)
        write('blockstates/' + item, {'variants': states})
        # Baked item uses the same geometry, centred on its own pivot.
        model = s.models(NS + s.name, free=True)[0, 0, 0]
        for q in model['quads']:
            for point in q['points']:
                point[0] -= (w - 1) * 8
                point[2] -= (d - 1) * 8
        model['display'] = {mode: {'rotation': rot, 'scale': [round(scale / w, 4)] * 3}
                            for mode, rot, scale in [('gui', [32, 210, 0], .65), ('ground', [0, 0, 0], .25),
                                                    ('fixed', [0, 0, 0], .5), ('firstperson_righthand', [0, 45, 0], .4),
                                                    ('firstperson_lefthand', [0, 225, 0], .4), ('thirdperson_righthand', [75, 45, 0], .38)]}
        write('models/item/' + item, model)
    write('blockstates/bridge_wing', {'variants': wings})

    for s in (console(True), chair(), *architecture()):
        bake(s)
        name = 'repair_station' if s.name == 'bridge_service' else s.name
        write('models/block/' + name, s.models(NS + s.name)[0, 0, 0])
        state = {'': {'model': NS + name}} if name in ('bridge_marble', 'bridge_coffer') else variants(name)
        write('blockstates/' + name, {'variants': state})
        write('models/item/' + name, {'parent': NS + name, 'display': s.view()})
    return out
