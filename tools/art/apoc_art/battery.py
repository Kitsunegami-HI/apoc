"""Ship machinery. Sixteenths relative to the mounting point at the foot of the core.
The standalone kit models are also the parts of each inventory model, assembled at rest.
"""
from __future__ import annotations

import json

import numpy as np

from . import few, stuff
from .bridge import GOLD, INK, MATERIALS, NS, belt, crest, edge, faceplate, glow, instrument, keys, panel, rail_line, solid, trim
from .kits.barriers import loft, prism
from .marks import vent


def hatch(p):
    panel(p)
    x = abs(p.x - p.w * .5)
    p.lay(GOLD, (x < p.w * .37) & (abs(p.y - 4) < .7), of='brass')
    for side in (6, p.w - 16):
        vent(p, side, p.h * .33, side + 10, p.h * .68, 3, 'y', .3)
    if p.w > 38:
        p.joint((abs(x - 11) < .61).astype(float), .25, .18)
        d = x + abs(p.y - p.h / 2)
        p.lay(GOLD, d < 8, of='brass')
        p.lay(INK, d < 6.5, of='paint')
        glow(p, (d < 4.5) | ((x < 9) & (abs(p.y - p.h / 2) < .7)))


def barrel_flutes(p):
    p.joint((p.every(5, 1.3, 'x') > .5).astype(float), .16, .11)
    p.lay(GOLD, abs(p.y - 2) < .75, of='brass')


def bus(p):
    p.joint(p.every(13, 2, 'x'), .16, .12)
    p.lay(INK, abs(p.y - p.h / 2) < 3, of='paint')
    glow(p, (abs(p.y - p.h / 2) < 1.4) & (p.x % 13 > 3))


def turbine(p):
    u, v = p.x - p.w / 2, p.y - p.h / 2
    d = np.hypot(u, v) / (p.w / 2)
    a = np.arctan2(v, u)
    p.lay(INK, d < .91, of='iron')
    p.lay(GOLD, (abs(d - .83) < .035) | (abs(d - .37) < .03), of='brass')
    p.lay('#65858a', (d < .68) & (np.sin(12 * a + d * 8) > 0), of='steel')
    glow(p, ((d < .77) & (d > .68) & (np.cos(6 * a) > -.75)) | (d < .25))


def bore(p):
    x, y = p.x - p.w / 2, p.y - p.h / 2
    r = np.hypot(x, y) / (p.w / 2)
    p.lay('#b3a080', r < .85, of='brass')
    p.lay('#131d29', r < .71, of='hole', up=-.55)
    p.lay('#28474e', (r < .65) & (r > .52), of='iron')
    glow(p, abs(r - .56) < .047)


def octagon(w, h, cut, cx=0, cy=0):
    return [(cx + x, cy + y) for x, y in [
        (-w + cut, h), (w - cut, h), (w, h - cut), (w, -h + cut),
        (w - cut, -h), (-w + cut, -h), (-w, -h + cut), (-w, h - cut)]]


def plinth():
    s = solid('drive_plinth')
    prism(s, 'y', octagon(40, 43, 11, 0, 4), 0, 4, 'dark', on={i: belt for i in range(8)}, end_mat='steel', end_on=panel)
    prism(s, 'x', [(47, .25), (47, 4), (50, 4), (56, .25)], -21, 21, 'shell', on={2: rail_line}, skip=(0,))
    # Kick plates and two luminous access strips along the deck.
    for sign in (-1, 1):
        a, b = sorted((sign * 23, sign * 36))
        s.box((a, 4, -32), (b, 8, 39), 'bronze', on={'side': belt}, skip=('down',))
        x = 10 * sign
        s.box((x - .65, 4, -19), (x + .65, 4.45, 45), 'cyan', lit=11, skip=('down',))
    return s


def breech():
    s = solid('drive_breech')
    rings = [[(x, y, z) for x, y in octagon(w, h, cut, 0, cy)]
             for z, w, h, cut, cy in ((-54, 16, 15, 6, 40), (-43, 24, 24, 9, 37), (-25, 24, 29, 9, 33))]
    loft(s, rings, 'ivory', on=lambda p, k, side: hatch(p) if side in (0, 2, 6) else trim(p))
    s.patches[-2].mat = 'dark'
    s.patches[-1].on = hatch
    s.cyl('z', (0, 40), 14, -57, -53, 'bronze', 12, caps=(True, False))
    s.cyl('z', (0, 40), 11.25, -59, -56, 'dark', 12, on=bus, caps=(True, False))
    # Twin recoil rails.
    for x in (-12, 12):
        s.cyl('z', (x, 30), 2.3, -62, -46, 'steel', caps=(True, False))
        s.cyl('z', (x, 30), 2.75, -63, -61, 'brass')
    return s


def sleeve():
    s = solid('drive_slide')
    # The barrel is longer than an element's coordinate range. Free quads preserve the entire bore.
    for z, end, r, r2, mat, painter in [
            (-136, -133, 8, 8, 'steel', None), (-133, -122, 8, 9, 'dark', barrel_flutes),
            (-122, -120, 9, 9, 'brass', None), (-120, -97, 6, 6, 'steel', barrel_flutes),
            (-97, -94, 7.25, 7.25, 'dark', None), (-94, -91, 7.25, 7.25, 'brass', None),
            (-91, -78, 7, 8.5, 'ivory', barrel_flutes), (-78, -74, 9, 9, 'steel', bus),
            (-74, -47, 8.5, 8.5, 'dark', barrel_flutes)]:
        s.cyl('z', (0, 40), r, z, end, mat, 12, r2=r2, on=painter, cap=bore if z == -136 else None,
              caps=(z in (-136, -97, -78), end in (-120, -91, -74)))
    return s


def sponson(sign):
    s = solid('drive_port' if sign < 0 else 'drive_starboard')
    def side(l, r):
        return sorted((l * sign, r * sign))
    # An extractor slot below the wheel on the starboard cheek.
    pieces = [(-37, 39, 8, 55)] if sign < 0 else [(-37, -22, 8, 55), (5, 39, 8, 55), (-22, 5, 8, 16), (-22, 5, 32, 55)]
    for z, zz, y, yy in pieces:
        x, xx = side(23, 38)
        s.box((x, y, z), (xx, yy, zz), 'shell', on={'side': hatch, 'up': trim})
    x, xx = side(37, 52)
    # Upper armour on a shallow rake, lower armour flares out from the foot.
    prism(s, 'x', [(-35, 35), (-29, 54), (-15, 61), (16, 61), (33, 49), (34, 35)],
          x, xx, 'ivory', on={0: trim, 1: panel, 2: hatch, 3: hatch}, end_on=panel)
    prism(s, 'x', [(-34, 8.5), (-29, 15), (32, 15), (34, 9), (27, 6), (-29, 6)],
          *side(34, 48), 'ivory', on={1: hatch}, end_on=rail_line)
    s.cyl('x', (43, -2), 14, *side(50, 54), 'dark', 16, on=bus)
    s.cyl('x', (43, -2), 12, *side(53, 55.5), 'brass', 16, cap=turbine)
    for z in (-29, 31):
        x, xx = side(38, 42)
        s.box((x, 14.75, z - 2.5), (xx, 35.5, z + 2.5), 'bronze', on={'side': belt})
    x, xx = side(26, 34)
    s.box((x, 32, -38), (xx, 35, -37), 'cyan', lit=13, skip=('south',))
    # Deck sockets tie the fairings to the keel.
    for z in (-22, 22):
        x, xx = side(30, 41)
        s.box((x, .4, z - 4), (xx, 7.5, z + 4), 'steel', on={'side': trim})
    return s


def roof():
    s = solid('drive_crown')
    # A high spine with a warm strip down the middle of the roof, clear of the operator.
    rings = [[(x, y, z) for x, y in octagon(w, h, cut, 0, cy)]
             for z, w, h, cut, cy in ((-32, 21, 5, 3, 61), (-11, 30, 9, 5, 65), (22, 30, 9, 5, 65), (38, 24, 6, 4, 60))]
    loft(s, rings, 'ivory', on=lambda p, k, side: hatch(p) if side == 0 else trim(p))
    s.patches[-1].on = crest
    for sign in (-1, 1):
        x = sign * 26
        s.box((x - 2, 52, -25), (x + 2, 59, 36), 'dark')
        # Seal the bevel where the crown meets the cheek.
        x = sign * 23
        s.box((x - 2, 50.5, -27), (x + 2, 61, 31), 'steel', on={'side': belt})
        x = sign * 17
        s.box((x - .8, 55, -18), (x + .8, 56.25, 28), 'light', lit=14)
        # Rear door frame and handhold. No pane across the entrance.
        x = sign * 22
        s.box((x - 3.5, 4, 36), (x + 3.5, 54.25, 42), 'ivory', on={'south': trim})
        s.box((x - 1, 9, 42), (x + 1, 48, 42.6), 'brass', skip=('north',))
    s.box((-20, 52.5, 32), (20, 56.5, 40), 'dark', on={'south': belt})
    s.box((-13, 53.5, 40), (13, 55.5, 40.7), 'cyan', lit=13, skip=('north',))
    return s


def interior():
    s = solid('drive_cabin')
    s.cyl('y', (0, 1), 6.5, 4, 6, 'dark', sides=12, caps=(False, True))
    s.cyl('y', (0, 1), 3, 6, 12, 'brass', caps=(False, False))
    s.box((-6, 11.5, -4), (6, 14, 7), 'seat', on={'up': panel})
    prism(s, 'x', [(4.5, 13), (7, 30), (10, 30), (8, 13)], -5.5, 5.5, 'ivory', on={0: panel, 2: crest})
    s.box((-4, 29, 6), (4, 34, 11), 'seat', on={'south': trim})
    for x in (-7, 7):
        s.box((x - 1, 12.5, 3), (x + 1, 18, 6), 'brass')
        s.box((x - 1.25, 17, -5), (x + 1.25, 19, 5), 'dark')
        s.cyl('y', (x, -3), .8, 19, 22.5, 'steel', caps=(False, True))
    prism(s, 'x', [(-26, 12), (-26, 28), (-23, 28), (-16, 20), (-16, 12)],
          -11, 11, 'dark', on={2: instrument, 3: rail_line})
    s.patches[-5].mat, s.patches[-5].lit = 'display', 13
    s.box((-8, 19.5, -16), (8, 20.5, -12), 'steel', on={'up': keys})
    # Cartridge rack, conveyor and feed collar. The moving round runs directly over them.
    for x in (-20, -12):
        s.box((x - .65, 14, -24.5), (x + .65, 17, 24), 'steel', on={'up': belt})
    for z in (-20, 20):
        s.box((-21.5, 4, z - 1), (-10.5, 15, z + 1), 'dark')
    for x in (-16, 16):
        s.cyl('z', (x, 23), 5.8, -25.5, -21, 'bronze', cap=bore, caps=(False, True))
    for z in (12, 21, 30):
        s.cyl('y', (17, z), 3.5, 5, 23, 'brass', on=barrel_flutes, caps=(False, True))
        s.cyl('y', (17, z), 3.4, 23, 28, 'steel', r2=1.75, caps=(False, True))
    s.box((12, 4, 7), (22, 7, 35), 'dark', skip=('down',))
    s.box((12.5, 14, 7), (14, 16, 35), 'steel', on={'west': rail_line})
    s.box((21.5, 7, 9), (23.5, 19, 34), 'dark')
    return s


def cartridge(spent):
    s = solid('drive_case' if spent else 'drive_round')
    s.cyl('z', (0, 0), 3.3, -6, 6, 'brass', sides=12, on=barrel_flutes, cap=bore if spent else None)
    s.cyl('z', (0, 0), 3.65, 6, 7, 'bronze', sides=12, caps=(False, True))
    if not spent:
        s.cyl('z', (0, 0), 3.15, -10, -6, 'dark', sides=12, r2=3.3, on=bus, caps=(False, False))
        s.cyl('z', (0, 0), .9, -13, -10, 'steel', sides=12, r2=3.15, caps=(True, False))
    return s



def reactor(nozzle):
    s = solid('drive_thruster' if nozzle else 'drive_bed')
    back = 23 if nozzle else 39
    prism(s, 'y', octagon(23, (back + 27) / 2, 5, 0, (back - 27) / 2), 0, 4,
          'dark', on={i: belt for i in range(8)}, end_on=panel)
    for sign in (-1, 1):
        x = sign * 18
        s.box((x - 3.5, 4, -22), (x + 3.5, 9, back - 4), 'shell', on={'side': trim}, skip=('down',))
        for z in (-14, back - 10):
            s.box((x - 4, 8.5, z - 3), (x + 4, 25, z + 3), 'ash', on={'side': faceplate})
    s.cyl('z', (0, 25), 13.5, -16, back - 4, 'dark', sides=16, on=barrel_flutes, caps=(False, False))
    # Keep the 32px scale on the shell; the inner motor and bed use their own sheet.
    if not nozzle:
        return s
    # Ceramic cowling, graphite outlet and a twelve-segment rim.
    with s.turned():
        s.cyl('z', (0, 25), 19, -39, -20, 'steel', 16, r2=14, on=barrel_flutes, cap=turbine)
        s.cyl('z', (0, 25), 19.5, -38, -36, 'brass', 16)
        s.cyl('z', (0, 25), 16.25, -25, -22, 'dark', 16, on=bus)
        s.cyl('z', (0, 25), 16, -21.5, -14, 'bronze', 16, r2=20, on=bus)
        s.cyl('z', (0, 25), 21.5, -14, 7, 'ivory', 16, on=barrel_flutes)
        s.cyl('z', (0, 25), 21.7, -4, 1, 'dark', 16, on=bus)
        s.cyl('z', (0, 25), 21, 7, 21, 'shell', 16, r2=14, on=bus, cap=turbine)
    return s


def housing():
    s = solid('drive_reactor')
    with s.turned():
        for z in (-20, 24):
            s.cyl('z', (0, 25), 21, z, z + 12, 'ivory', 12, on=barrel_flutes, cap=turbine)
            s.cyl('z', (0, 25), 21.5, z + 4, z + 7, 'brass', 12)
        for z in (-8, 18):
            s.cyl('z', (0, 25), 17.5, z, z + 6, 'steel', 12, on=bus)
        for z in (-1, 5, 11, 16):
            s.cyl('z', (0, 25), 15.5, z, z + 1.5, 'brass', 16)
        for a in range(0, 360, 45):
            with s.turned(('z', a, (0, 25, 0))):
                s.box((-2, 42, -8.5), (2, 44, 24.5), 'shell', on={'up': rail_line})
                s.box((-.5, 44, -6), (.5, 44.45, 22), 'cyan', lit=13, skip=('down',))
        s.cyl('z', (0, 25), 16, -31, -19, 'shell', 12, r2=18, on=bus, cap=turbine)
        s.cyl('z', (0, 25), 17.5, -33, -30, 'bronze', 12, cap=turbine)
    return s


def rotor():
    s = solid('drive_rotor')
    for a in range(0, 360, 30):
        with s.turned(('z', a, (0, 0, 0))):
            prism(s, 'z', [(-.6, 2), (-2, 11.75), (1, 12), (1.75, 8), (.5, 2)], -.6, .6, 'steel', end_on=belt)
    s.cyl('z', (0, 0), 3.5, -1.5, 1.5, 'brass', 12, cap=turbine)
    return s


def parts():
    return [plinth(), breech(), sleeve(), sponson(-1), sponson(1), roof(), interior(),
            cartridge(False), cartridge(True), reactor(False), housing(), reactor(True), rotor()]


def blast_sheet(path):
    """32 px lobes, fire, glows and broken dust in one sampler."""
    from PIL import Image

    rng = np.random.default_rng(270417)
    sheet = np.zeros((128, 128, 4), dtype=np.uint8)
    y, x = (np.mgrid[:32, :32] - 15.5) / 15.5
    r = np.hypot(x, y)
    for tile in range(16):
        density = .6 - r
        for _ in range(15):
            angle = rng.uniform(0, np.pi * 2)
            d = rng.uniform(.08, .64)
            density = np.maximum(density, rng.uniform(.23, min(.55, .99 - d)) -
                                 np.hypot(x - d * np.cos(angle), y - d * np.sin(angle)))
        n = np.zeros_like(x)
        for side, weight in ((4, .56), (8, .28), (16, .12), (32, .04)):
            grid = rng.uniform(-1, 1, (side, side)).astype('f')
            n += np.asarray(Image.fromarray(grid).resize((32, 32), Image.Resampling.BILINEAR)) * weight
        field = density + n * .25
        lum = np.clip(np.round(5 + 2.7 * n - 1.8 * y + 1.6 * field), 2, 8) / 8
        alpha = np.clip(field * 6 + .4, 0, 1)
        if tile < 4:
            rgb = np.repeat(lum[..., None], 3, axis=2)
        elif tile < 8:
            heat = np.clip(field * 1.45 + n * .59 + .18 - y * .11, 0, 1)
            colors = np.array([(126, 32, 15), (210, 51, 10), (251, 93, 12), (255, 155, 25),
                               (255, 199, 65), (255, 230, 127), (255, 248, 203)]) / 255
            rgb = colors[np.rint(heat * 6).astype(int)]
        elif tile < 12:
            rgb = np.ones((32, 32, 3))
            if tile == 8:
                alpha = np.maximum(0, 1 - r) ** 2.25
            elif tile == 9:
                alpha = np.clip(1 - abs(x) * 2 - y * y, 0, 1)
            elif tile == 10:
                alpha = np.maximum(0, 1 - np.sqrt(np.abs(x * y)) * 5 - r)
            else:
                alpha = np.ones_like(x)
        else:
            rgb = np.repeat(np.minimum(1, lum + .16)[..., None], 3, axis=2)
            alpha *= np.clip((n + .19) * 2.5, 0, 1) * np.clip(1.15 - r, 0, 1)
        alpha[[0, -1], :] = 0
        alpha[:, [0, -1]] = 0
        i, j = tile // 4 * 32, tile % 4 * 32
        sheet[i:i + 32, j:j + 32] = np.rint(np.dstack((rgb, alpha)) * 255).astype(np.uint8)
    path.parent.mkdir(exist_ok=True, parents=True)
    Image.fromarray(sheet).save(path)
    return path


def export(root):
    from .export import assets, model_json
    a = assets(root, 'ark', 'apoc_ark')
    out = [blast_sheet(a / 'textures/effect/battery.png')]
    for d in ('textures/block', 'models/block', 'models/item', 'blockstates'):
        (a / d).mkdir(exist_ok=True, parents=True)

    def write(path, data):
        p = a / f'{path}.json'
        p.write_text(model_json(data), encoding='utf-8')
        out.append(p)

    for s in parts():
        few.fresh()
        s.bake(MATERIALS.__getitem__)
        s.square()
        png = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, png)
        out.extend([png, *stuff.write(png, s.maps)])
        model = s.models(NS + s.name, free=True)[0, 0, 0]
        write('models/block/' + s.name, model)

    # In-world parts are rendered by the core. The baked model supplies break particles.
    write('models/block/drive_particle', {'textures': {'particle': NS + 'bridge_marble'}})
    for block in ('main_gun', 'drive_engine', 'vector_thruster', 'machine_part'):
        write('blockstates/' + block, {'variants': {'': {'model': NS + 'drive_particle'}}})
    for name, children, scale, shift in [
            ('main_gun', ['plinth', 'breech', 'slide', 'port', 'starboard', 'crown', 'cabin'], .080, [-1.8, -1.1, 0]),
            ('drive_engine', ['bed', 'reactor'], .19, [0, -2.35, 0]), ('vector_thruster', ['thruster'], .21, [-1.5, -2.2, 0])]:
        poses = {'gui': {'rotation': [22, 215, 0], 'scale': [scale] * 3, 'translation': shift}}
        for mode in ('firstperson_righthand', 'firstperson_lefthand', 'thirdperson_righthand', 'thirdperson_lefthand', 'ground', 'fixed'):
            poses[mode] = {'rotation': [0, 45, 0], 'scale': [round(scale * .55, 4)] * 3}
        write('models/item/' + name, {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite',
              'textures': {'particle': NS + 'bridge_marble'},
              'children': {key: {'parent': NS + 'drive_' + key} for key in children}, 'display': poses})
    return out
