"""Cabin fabrication shop. Each output is split into opaque, chunk-baked cells."""
from functools import partial

import numpy as np

from . import few, stuff
from .bridge import (AMBER, GOLD, INK, NS, belt, crest, edge, faceplate, finish, glow,
                     instrument, keys, panel, solid, trim)
from .export import assets, model_json
from .kits.barriers import prism
from .suite import PALETTE, heartbeat, symbol

FINISHES = PALETTE | {'rust': finish('rust', '#b96943', 'paint'),
                      'honey': finish('honey', '#efa855', 'brass')}


def pictogram(p, kind):
    trim(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    d = edge(p)
    p.lay('#245363', (d > 3) & ((p.x % 4 < 1) | (p.y % 4 < 1)), of='glass')
    if kind == 0:  # magazine
        for k in (-6, 0, 6):
            u = abs(x - k)
            glow(p, ((u < 2) & (abs(y) < 4)) | ((u < 2.45) & (abs(y - 5.5) < 1)), AMBER)
            glow(p, (u < 2.2) & (y < -4) & (u < (8 + y) * .73))
    elif kind == 1:  # blueprint
        shape = (x > -7) & (x < 10) & (abs(y + 1.5) < 2)
        shape |= (x > 8) & (x < 17) & (abs(y + 2) < 1)
        shape |= (x < -6) & (x > -16) & (abs(y + x * .28 + 2) < 2.5)
        shape |= ((abs(x + y * .37 + 5) < 1.9) | (abs(x - y * .4 - 2) < 2)) & (abs(y - 3) < 3)
        glow(p, shape & (d > 3))
        glow(p, (abs(y + 5.3) < 1) & (abs(x) < 4), AMBER)
    else:
        shape = ((abs(x + y) < 2) & (abs(x) < 6)) | (np.hypot(x + 5, y - 5) < 2.5)
        circle = np.hypot(x - 4, y + 4)
        glow(p, shape | ((circle < 4.7) & (circle > 2.3) & ((x < 5) | (y > -5))))
        glow(p, (abs(x + 6) < 3.4) & (abs(y + 5) < 3.4) &
             ((abs(x + 6) < 1.1) | (abs(y + 5) < 1.1)), AMBER)


def drawer(p):
    panel(p)
    x, y = abs(p.x - p.w / 2), p.y
    p.joint((abs(y - p.h / 2) < 1).astype(float), .28, .2)
    for h in (4, 4 + p.h / 2):
        p.lay(INK, (x < 6.5) & (abs(y - h) < 1.8), of='iron')
        p.lay(GOLD, (x < 6) & (abs(y - h + 1) < .8), of='brass')


def hazard(p):
    panel(p)
    p.lay('#e4aa58', ((p.x - p.y * .67) % 8 < 4) & (edge(p) > .8), of='paint')


def round_on(s, x, y, z):
    s.cyl('y', (x, z), 1.04, y, y + 3.2, 'brass', 6, caps=(False, False))
    s.cyl('y', (x, z), .93, y + 3.2, y + 4.85, 'rust', 6, r2=.27, caps=(False, True))


def bench(kind):
    s = solid(('workshop_press', 'workshop_assembly', 'workshop_repair')[kind])
    # A 16 x 31 socket accepts the native reloading workbench, including its animated handle.
    for x in (0, 32):
        s.box((x + 1, 0, 1), (x + 15, 2, 15), 'dark', skip=('down',))
        s.box((x + .5, 2, 1.25), (x + 15.5, 12, 15.5), 'shell',
              on={'north': drawer if x == 0 else faceplate, 'east': panel, 'west': panel})
        s.box((x + .25, 12, .5), (x + 15.75, 14, 15.75), 'brass', on={'north': belt})
        s.box((x + .25, 14, .5), (x + 15.75, 15, 15.75), 'ivory', on={'up': panel})
        s.box((x + 1, 15, 13), (x + 15, 30, 15.5), 'ocean', on={'north': trim})
        u = x + (1.5 if not x else 11.5)
        prism(s, 'x', [(3, 15), (7, 25), (7, 30), (14, 30), (14, 15)], u, u + 3,
              'ivory', end_on=panel, on={0: belt, 1: belt})
        s.box((u + .65, 26, 6.5), (u + 2.35, 29, 7), 'light', lit=13, skip=('south',))
        s.box((x + .5, 30, 5), (x + 15.5, 31, 15.65), 'shell', on={'north': belt, 'up': panel})
    if kind:
        s.box((16, 2, 9), (32, 12, 15), 'dark', on={'north': faceplate})
        s.box((16, 12, .5), (32, 14, 15.75), 'brass', on={'north': belt})
        s.box((16, 14, .5), (32, 15, 15.75), 'ivory', on={'up': panel})
        s.box((15.25, 16, 12), (32.75, 30, 15.7), 'steel', on={'north': trim})
        s.box((15, 18, 10.6), (33, 29, 12), 'display', on={'north': partial(pictogram, kind=kind)},
              skip=('south',), lit=12)
    else:
        s.box((16.15, 0, 1.5), (31.85, 12, 15), 'ocean', on={'north': crest}, skip=('down',))
        s.box((16.15, 12, .5), (31.85, 15, 15.5), 'steel', on={'north': hazard, 'up': panel})
        s.box((16, 31, 6), (32, 32, 15), 'brass', on={'north': belt})
        s.box((4.8, 17.5, 11.5), (15.1, 29, 13), 'display', on={'north': partial(pictogram, kind=0)}, lit=11)
    # Left tool rack, right oscilloscope, task lamp.
    if kind:
        s.box((15.5, 30, 5.5), (32.5, 31.8, 15.1), 'ivory', on={'north': belt})
        s.box((16.4, 29.55, 6), (31.6, 30, 8), 'light', lit=14, skip=('up',))
        for j, x in enumerate((6, 9, 12)):
            s.cyl('y', (x, 11), .58, 18 + j, 27, 'steel', 6)
            s.cyl('y', (x, 11), 1.1, 22 + j, 27.5, ('brass', 'rust', 'mint')[j], 6)
        s.box((4.6, 20.4, 9.4), (13.4, 21.5, 13), 'bronze', on={'north': belt})
    s.box((33, 19, 11), (43.1, 28, 13), 'display',
          on={'north': heartbeat if kind == 2 else instrument}, lit=12)
    prism(s, 'x', [(2, 15), (7, 18), (10, 18), (10, 15)], 33.3, 42.8, 'dark', on={0: keys})
    if kind == 0:
        for x in (6.5, 9.6, 12.7):
            round_on(s, x, 15, 5)
    elif kind == 1:
        # Pair of supports and a contoured receiver on a cut mat.
        s.box((10, 15.1, 1.6), (31, 15.6, 10), 'ocean', on={'up': trim}, skip=('down',))
        for x in (15, 26):
            s.box((x, 15.6, 4), (x + 2, 17.7, 8), 'brass')
        s.box((13, 17.7, 4.7), (25.2, 20.6, 7.3), 'dark', on={'north': panel})
        s.cyl('x', (18.95, 6), .89, 25.2, 32.3, 'steel', 8)
        s.box((8, 16.6, 5), (13, 19.8, 7), 'bronze')
    else:
        s.cyl('y', (23, 6), 5.4, 15.1, 16.5, 'bronze', 10, caps=(False, True))
        s.box((16.5, 16.5, 3), (29.5, 19, 9), 'ocean', on={'north': belt})
        for x in (17, 25.6):
            s.box((x, 19, 3.25), (x + 3.4, 21.5, 8.75), 'steel', on={'up': panel})
        s.cyl('x', (17.5, 6.2), .73, 11, 16.5, 'steel')
        s.cyl('y', (12, 6.2), .55, 15, 20.6, 'brass')
        for x in (6.4, 9.35):
            s.cyl('y', (x, 4), 1.24, 15, 18.6, 'rust', 8)
            s.cyl('y', (x, 4), .74, 18.6, 19.5, 'brass', 8)
    return s

def line(ammo):
    s = solid('workshop_ammo' if ammo else 'workshop_supply')
    accent = 'rust' if ammo else 'ocean'
    # Enclosed drive, segmented front, guarded rollers. No transparent overlays or per-frame renders.
    s.box((1, 0, 2), (47, 2, 31), 'dark', skip=('down',))
    s.box((.5, 2, 1.3), (47.5, 12, 31.6), 'shell', on={'east': panel, 'west': panel, 'south': panel})
    for x in (1, 17, 33):
        s.box((x, 2.5, .75), (x + 14, 11.6, 1.3), accent if x == 17 else 'ivory',
              on={'north': crest if x == 17 else faceplate}, skip=('south',))
    s.box((.25, 12, .5), (47.75, 14, 31.75), 'dark', on={'north': belt, 'up': panel})
    s.box((.5, 14, 16), (47.5, 30, 31.5), 'ocean', on={'north': trim, 'east': faceplate, 'west': faceplate})
    for x in (1, 33):
        prism(s, 'x', [(11.5, 14), (11.5, 26), (15, 30), (26, 30), (26, 14)], x, x + 14,
              'ivory', end_on=panel, on={0: trim, 1: belt})
    s.box((.5, 30, 14), (47.5, 31.75, 31.5), 'ivory', on={'north': belt, 'up': panel})
    s.box((16, 29.55, 14.5), (32, 30, 15.75), 'light', lit=14, skip=('up',))
    for x in (2, 34):
        s.box((x, 19.5, 10.75), (x + 12, 26, 11.5), 'display', skip=('south',), lit=13,
              on={'north': partial(instrument, kind=2) if x == 34 else instrument})
    s.box((17, 17, 15), (31, 29, 16), 'display',
          on={'north': partial(pictogram, kind=0) if ammo else partial(symbol, kind=0)}, lit=12)
    # The indexing bed, moving shoes and carriers are separate meshes (one motor per line).
    s.box((1, 14, 3.13), (47, 15.76, 9.87), 'dark', skip=('down',))
    for z in (1, 9.9):
        s.box((.6, 14, z), (47.4, 16.2, z + 2.1), accent, on={'north': hazard, 'up': panel})
    for x in (16.1, 29.4):
        s.box((x, 14, 12.3), (x + 2.5, 26.7, 15.7), 'brass', on={'north': panel})
        s.tube([(x + 1.25, 25.3, 13), (x + 1.25, 28, 10), (x + 1.25, 28, 6.3)], .84, 'dark', sides=6)
    s.box((15.7, 26.5, 3.2), (32.3, 29.8, 9), 'ivory', on={'north': belt, 'up': panel})
    for x in (20.5, 27.5):
        s.cyl('y', (x, 6.4), 1.68, 25.7, 26.5, 'bronze', 8, caps=(True, False))
    # Opaque end hoods hide the handoff from the magazine and into the finished-goods tray.
    for x in (.2, 39.1):
        s.box((x, 16.25, 1.05), (x + 8.7, 22.6, 2.85), 'shell', on={'north': trim})
        s.box((x, 22.6, 1.05), (x + 8.7, 23.65, 10.4), 'ivory', on={'up': panel})
        outer = .025 if x < 1 else 47.85
        s.box((outer, 16.3, 2.85), (outer + .125, 22.6, 10.4), 'dark')
        s.box((x + 1, 17.1, .76), (x + 7.7, 21.75, 1.05), 'display',
              on={'north': arrows}, lit=11, skip=('south',))
    s.box((1.5, 3.2, .35), (14.35, 10.8, .75), 'dark', on={'north': trim}, skip=('south',))
    s.box((2, 4.9, .1), (13.85, 6.1, .35), 'brass', skip=('south',))
    s.box((3.8, 8.6, .2), (12.05, 9.2, .35), 'cyan', lit=11, skip=('south',))
    return s


def arrows(p):
    x, y = p.x - p.w / 2, abs(p.y - p.h / 2)
    glow(p, (y < 3.45) & ((abs(x + y - 5) < 1.3) | (abs(x + y) < 1.3)), AMBER)


def moving():
    # Same coordinate frame as the static 48-wide cell assembly. Hidden ends absorb one 4-unit pitch.
    s = solid('workshop_treads')
    for x in range(2, 43, 4):
        s.box((x - 1.84, 15.8, 3.2), (x + 1.84, 16.1, 9.8), 'steel',
              only=('up', 'north'))
    yield s
    for ammo in (True, False):
        s = solid('workshop_ram' if ammo else 'workshop_sealer')
        for x in (20.5, 27.5):
            s.cyl('y', (x, 6.4), 1.05, 24.8, 28.45, 'steel', 8, caps=(False, False))
        s.box((17.8, 23.6, 3), (30.2, 24.8, 9.8), 'rust' if ammo else 'ocean',
              on={'north': belt, 'up': panel})
        if ammo:
            for x in (21.45, 24, 26.55):
                s.cyl('y', (x, 6.4), 1.13, 22.8, 23.6, 'brass', 8, caps=(False, False))
                s.cyl('y', (x, 6.4), .64, 22.35, 22.8, 'steel', 8, caps=(True, False))
        else:
            s.box((19.6, 22.7, 3.25), (28.4, 23.6, 9.6), 'steel', skip=('up',))
            s.box((19.8, 22.35, 3.5), (28.2, 22.7, 9.4), 'cyan', lit=11, skip=('up',))
        yield s
    s = solid('workshop_rounds')
    s.box((20.2, 16.15, 3.55), (27.8, 16.75, 9.25), 'dark', on={'north': belt})
    for x in (21.45, 24, 26.55):
        round_on(s, x, 16.75, 6.4)
        s.cyl('y', (x, 6.4), 1.15, 16.85, 17.35, 'bronze', 6)
    yield s
    s = solid('workshop_parcel')
    s.box((20.3, 16.15, 3.6), (27.7, 20.55, 9.2), 'mint', on={'north': panel, 'up': trim})
    s.box((22.4, 16.24, 3.45), (25.6, 20.72, 9.35), 'ivory', on={'north': belt})
    s.box((23.45, 16.9, 3.26), (24.55, 19.9, 3.45), 'rust', skip=('south',))
    s.box((22.6, 17.9, 3.14), (25.4, 18.9, 3.26), 'rust', skip=('south',))
    yield s


# Short stencilled labels fit between the number and the telltale.
GLYPHS = dict(zip('012345ACEHILMNOPRSTUVY',
                  ('75557', '26227', '71747', '71717', '55711', '74717', '25755', '74447',
                   '74647', '55755', '72227', '44447', '57755', '67555', '25552', '75744',
                   '75655', '74217', '72222', '55557', '55552', '55222')))


def legend(p, text):
    trim(p)
    for i, letter in enumerate(text):
        for row, mask in enumerate(GLYPHS[letter]):
            for col in range(3):
                if int(mask) & (4 >> col):
                    x = p.w / 2 + i * 4 + col + 1.5 - len(text) * 2
                    glow(p, (abs(p.x - x) < .55) & (abs(p.y - p.h / 2 - (row - 2) * 2) < 1.05), '#fff0b7')


def status(p, mode):
    trim(p)
    x, y = p.x - p.w / 2, p.y - p.h / 2
    if mode == 'ready':
        shape = (abs(y) < 4) & (abs(x) < 8) & (abs((x + 2) % 5 - 2.5) < 1.4)
    elif mode == 'full':
        shape = (abs(y + x - 1) < 2) & (x >= -2) & (x < 7)
        shape |= (abs(y - x - 5) < 2) & (x < -2) & (x > -7)
    elif mode == 'stop':
        shape = (abs(y) < 5) & (abs(abs(x) - 3.5) < 1.7)
    else:
        shape = (abs(abs(y) + (x + 8) % 6 - 5) < 1.4) & (abs(x) < 9) & (abs(y) < 5)
    glow(p, shape, AMBER if mode in ('ready', 'stop') else '#85ffdd')


def banner(i):
    extra = i >= 5
    s = solid('workshop_header_' + str(i))
    for x in range(1 if extra else 3):
        k = x * 16
        label = '0' + str(i + 1) if not x else ('PRESS', 'ARMORY', 'REPAIR', 'AMMO', 'SUPPLY')[min(i, 4)]
        mode = ('run', 'ready', 'full', 'stop')[max(0, i - 4)]
        screen = partial(status, mode=mode) if extra or x == 2 else partial(legend, text=label)
        s.box((k, 3, 12), (k + 16, 15, 15.8), 'shell', on={'north': panel, 'up': belt})
        s.box((k + .5, 4, 10.6), (k + 15.5, 14, 12), 'display', on={'north': screen}, lit=11, skip=('south',))
        s.box((k, 1.35, 9), (k + 16, 3, 15.8), 'brass', on={'north': belt})
        s.box((k + .55, .85, 9.5), (k + 15.45, 1.35, 11.5), 'light', lit=14, skip=('up',))
    return s


def column():
    s = solid('workshop_column')
    s.box((1, 0, 10), (15, 16, 15.8), 'ocean', on={'north': panel}, skip=('up', 'down'))
    for x in (3, 13):
        s.cyl('y', (x, 8.5), 1.82, 0, 16, 'brass', 8, caps=(False, False))
        s.cyl('y', (x, 8.5), 2.23, 6.8, 9.2, 'steel', 8)
    s.box((5.25, 0, 5), (10.75, 16, 11), 'ivory', on={'north': panel}, skip=('up', 'down'))
    s.box((7, 1.5, 4.55), (9, 14.5, 5), 'cyan', lit=12, skip=('south',))
    return s


def machines():
    return [bench(i) for i in range(3)] + [line(True), line(False)] + [banner(i) for i in range(8)] + [column()]


def export(root):
    a = assets(root, 'ark', 'apoc_ark')
    out, states = [], {}

    def write(path, data):
        f = a / (path + '.json')
        f.write_text(model_json(data), encoding='utf-8')
        out.append(f)

    rotations = (180, 180, 270, 0, 0)
    for index, machine in enumerate(machines()):
        depth = 2 if index in (3, 4) else 1
        turn = rotations[index % 5] if index < 10 else 0
        few.fresh()
        machine.bake(FINISHES.__getitem__)
        machine.square()
        path = a / 'textures/block' / (machine.name + '.png')
        few.save(machine.sheet, path)
        out.extend([path, *stuff.write(path, machine.maps)])
        width = 3 if index < 10 else 1
        height = 2 if index < 5 else 1
        pieces = machine.models(NS + machine.name, (width, height, depth))
        for i in range(width * height * depth):
            name = f'{machine.name}_{i}'
            write('models/block/' + name, pieces[i % 3, i // 3 // depth, i // 3 % depth])
            for angle in ((180, 0, 270) if index == 13 else (turn,)):
                states[f'cell={len(states)}'] = {'model': NS + name, 'y': angle}
    write('blockstates/workshop_unit', {'variants': states})
    write('blockstates/workshop_drive', {'variants': {'ammo=true': states['cell=19'], 'ammo=false': states['cell=31']}})
    for part in moving():
        few.fresh()
        part.bake(FINISHES.__getitem__)
        part.square()
        path = a / 'textures/block' / (part.name + '.png')
        few.save(part.sheet, path)
        out.extend([path, *stuff.write(path, part.maps)])
        write('models/block/' + part.name, part.models(NS + part.name, free=True)[0, 0, 0])
    return out
