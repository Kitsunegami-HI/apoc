"""Ark bath deck. Two texels per sixteenth, single-sided opaque joinery and open screens."""
from functools import partial

import numpy as np

from . import few, stuff
from .bridge import GOLD, AMBER, NS, belt, crest, edge, finish, glow, panel, solid, trim, variants
from .export import assets, model_json
from .kits.barriers import loft, prism
from .suite import PALETTE
from .surface import Paint, Tone

MATS = PALETTE | {key: finish(key, colour, mat) for key, colour, mat in (
    ('granite', '#aaa198', 'stone'), ('rockgrey', '#968e88', 'stone'),
    ('rockwarm', '#998779', 'stone'), ('shale', '#817c7a', 'stone'),
    ('cedar', '#b0784b', 'wood'), ('hinoki', '#dbac71', 'wood'), ('beam', '#704631', 'wood'),
    ('indigo', '#264465', 'tile'), ('jade', '#226362', 'tile'), ('porcelain', '#fff4e2', 'enamel'),
    ('stone1', '#675d58', 'stone'), ('stone2', '#867974', 'stone'), ('moss', '#7a924b', 'leaf'),
    ('red', '#aa3b29', 'leaf'), ('fire', '#d8562c', 'leaf'), ('wine', '#963837', 'cloth'),
    ('amber', '#ffcc79', 'lamp'), ('bamboo', '#98ab5e', 'wood'), ('coal', '#423539', 'stone'))}


def grains(p):
    p.lift(.052 * np.sin(p.x * 1.74 + np.sin(p.y * .27 + p.x * .41) * 1.35))
    p.joint((p.x % 8 < .76).astype(float), .17, .14)


def tiles(p):
    cut = (p.x % 16 < .95) | (p.y % 16 < .95)
    p.joint(cut.astype(float), .13, .13)
    p.lift(p.cloud(14, 'marble') * .09, flat=True)


def stripe(p):
    tiles(p)
    t = abs(p.y - p.h / 2)
    p.lay('#315581', t < 5, of='tile')
    p.lay(GOLD, (t < 6.5) & (t > 5), of='brass')
    p.lay('#b5ccce', abs(t - abs(p.x % 12 - 6) * .72) < .65, of='tile')


def key(p):
    w = p.w / round(max(1, p.w / 16))
    x, y = (p.x % w) * 16 / w, p.y * 16 / p.h
    pattern = ((y < 4) & (x < 14)) | ((y > 12) & (x > 2))
    pattern |= (x < 3) & (y < 10) | (x >= 11) & (x < 14) & (y < 10) | (x < 14) & (x > 5) & (abs(y - 9) < 1.5)
    pattern |= (x > 4) & (x < 7) & (y >= 8)
    p.fill('#203c56', of='tile')
    p.lay('#e4ae58', (pattern & (y > 1) & (y < 15)) | (abs(y - 8) > 7.5), of='brass', up=.24)


def drop(p):
    trim(p)
    x, y = abs(p.x - p.w / 2), p.y - p.h / 2
    shape = np.hypot(x, y - 2) < 5.6
    shape |= (x < (y + 8) * .67) & (y < 1)
    p.lay(GOLD, abs(abs(y) + x - 11.8) < 1, of='brass')
    glow(p, shape, '#84ece4')
    glow(p, (x < 2.4) & (abs(y - 3) < 1), '#fff1cc')


def lightbox(p):
    trim(p)
    glow(p, (edge(p) > 2.5) & (p.x % 8 > 1.6) & (p.y % 12 > 1.2), '#ffdda1')


def ribs(p):
    panel(p)
    p.lay('#18453f', ((p.x - 2) % 5 < 1.6) & (edge(p) > 2), of='paint', up=-.2)
    p.lay(GOLD, abs(edge(p) - 1.6) < .68, of='brass')


def mirror(p):
    trim(p)
    p.lay('#c7dede', (edge(p) > 3) & ((p.x + p.y * .65) % 18 < 4), of='glass')
    p.lay('#566a6a', (edge(p) > 3) & (p.y > p.h * .79), of='glass')


def mosaic(p):
    p.fill('#399497', of='tile')
    p.joint(((p.x % 4 < .73) | (p.y % 4 < .73)).astype(float), .12, .15)
    p.lift(.24 * p.cloud(6, 'mosaic'), flat=True)


def scene(p, n):
    # The design spans 9 x 4 cells. Paint once, then clip in model space, including UVs.
    x, y = np.floor(p.x * 288 / p.w), np.floor(p.y * 128 / p.h)
    rng = np.random.default_rng(362)
    u = x - 144
    def paint(c, mask):
        p.lay(c, mask, of='tile')
    if n == 0:
        # Recessed aquarium with shafts of light, reefs, clustered fronds and two schools.
        p.fill(Tone('#3cbccc', '#165e79', '#102f47'), y / 128, of='glass')
        paint('#4bb6c0', ((x + y * .4) % 57 < 14) & (y < 30 + 6 * np.sin(x / 12)))
        paint('#134055', y > 94 - np.cos(x * .057) * 6 - np.cos(x * .17) * 3)
        for j in range(27):
            a, h = rng.integers(0, 287), rng.integers(10, 35)
            if a < 62 or a > 215:
                h += 22
            d = x - a
            paint(('#23786e', '#398c72', '#79ab70')[j % 3],
                  (abs(d - 6 * np.sin(y / 10 + j)) < 4 + 2 * np.cos(y / 2)) & (y > 111 - h))
        for j in range(20):
            d = x - j * 15
            paint(('#375764', '#59747b', '#293f4c')[j % 3],
                  (abs(d) < 12) & (y > 114 - j % 4 * 3 + abs(d) * .64))
        paint('#b1e8e8', (y < 6) & (y > 2) | (np.cos(x * 2.7 + y * .08) * np.sin(y * .15) > .996))
    elif n in (1, 2):
        day = n == 1
        p.fill(Tone('#8abdd5', '#fce2bd') if day else Tone('#253662', '#9373a1', '#ee967c'), y / 97, of='tile')
        paint('#d66341' if day else '#fff1cd', np.hypot(u - (0 if day else 47), y - 41) < (32 if day else 17))
        for j in range(10):
            cx, cy = rng.integers(18, 270), rng.integers(6, 61)
            paint('#fff1dd' if day else '#be8fa1', (abs(x - cx) + 10 * abs(y - cy) < 26) & (abs(u) > 36))
        if day:
            dx = abs(u)
            slope = 39 + np.maximum(dx - 10, 0) * .67 + np.sin(x * .19)
            paint('#536d96', y >= slope)
            paint('#304769', (y >= slope) & (u > 5 * np.sin(y * .5)))
            paint('#fff9e7', (y >= slope) & (y < 57 + .22 * dx + 5 * np.cos(u * .53) + 2 * np.sin(u * 1.3)))
            paint('#a7c5d9', (y >= slope) & (y < 56 + .15 * dx + 5 * np.cos(u * .53)) & (u > 5))
        else:
            for i in range(3):
                h = 64 + i * 14 + np.sin(x * .05 + 2 * i) * 12 + 3 * np.sin(x * .16 + i)
                paint(('#59537b', '#394060', '#25364b')[i], y >= h)
            for i in range(3):
                cx, cy = 229, 46 + i * 11
                half = abs(x - cx)
                paint('#332843', (half < 12 + 3 * i) & (y >= cy) & (y < cy + 13))
                glow(p, (half < 10 + 3 * i) & (abs(y - cy - 6) < 2.4) & (half % 5 < 3), '#ffb464')
                paint('#191d37', (half < 22 + i * 3) & (y < cy + 4) & (y > cy - 7 + half * .45 - (half > 17) * 4))
            paint('#191d37', (abs(x - 229) < 1.3) & (y > 28) & (y < 44))
        for i in range(3):
            h = (87 if day else 94) + i * 10 - abs(u) * .16 + 5 * np.cos(x / 8 + i) + np.sin(x * 1.55) * 2
            paint((('#618494', '#385e75', '#223e56') if day else ('#243249', '#1f3439', '#172636'))[i], y >= h)
        if day:
            paint('#477c92', y > 107 + 3 * np.cos(x / 18))
            paint('#d6ece4', (y > 104) & (np.sin(x * .11 + y) + np.sin(y * 1.8) > 1.62))
            p.joint(((x % 16 == 0) | (y % 16 == 0)).astype(float), .1, .075)
        else:
            for i in range(24):
                cx, cy = rng.integers(0, 106), rng.integers(0, 23)
                paint(('#b03732', '#e26034', '#812b3a')[i % 3],
                      np.hypot(x - cx, (y - cy) * 1.5) < rng.integers(9, 22) + 2 * np.sin(x * 1.3))
            glow(p, (np.sin(x * .58) * np.cos(y * 2.33) > .997) & (y > 80), AMBER)
    else:
        p.fill('#193453', of='tile')
        r, angle = np.hypot(u, y - 72), np.arctan2(y - 72, u)
        paint('#335481', r < 61)
        paint('#b67c35', (r < 23) | (r < 54 - abs(np.sin(12 * angle)) * 28))
        paint('#efbd59', (r < 18) | (r < 50 - abs(np.sin(12 * angle)) * 32) | (abs(r - 57) < 1.7))
        paint('#ffdf93', (r < 14) | (abs(r - 25) < 1.5) | (abs(r - 61) < 1))
        for side in (-1, 1):
            dx = abs(u - 99 * side)
            paint('#8f2f31', (dx < 21) & (y < 106 - dx * .6))
            paint('#dcb262', (abs(dx - 18) < 1.6) & (y < 102 - dx * .6) |
                  (abs(dx + abs(y - 64) - 12) < 2) | ((dx < 1.4) & (y > 29) & (y < 54)))
        p.joint(((x % 4 == 0) | (y % 4 == 0)).astype(float), .08, .085)
    p.lift(.07 * p.cloud(3, 'grain'), flat=True)
    d = np.minimum(np.minimum(x, 287 - x), np.minimum(y, 127 - y))
    paint('#493932' if n in (1, 2) else GOLD, d < 3)


def fittings():
    for i in (*range(54), 230, 231, 232, 233):
        s = solid(f'bath_{i}')
        box, cyl = s.box, s.cyl
        if i in (0, 1):
            box((0, 0, 0), (16, 16, 16), 'stone' if i else 'ivory', on={'up': tiles} if not i else {})
        elif i == 2:  # WC
            cyl('y', (8, 7), 3.8, 0, 3.2, 'ivory', 10, r2=3.1)
            cyl('y', (8, 7), 3.1, 3.2, 7, 'porcelain', 10, r2=6)
            cyl('y', (8, 7), 6, 7, 8, 'ivory', 10)
            cyl('y', (8, 7), 4.4, 8, 8.12, 'visor', 10, caps=(False, True))
            box((2, 2, 12.5), (14, 14, 15.8), 'porcelain', on={'north': panel})
            box((1.6, 14, 12), (14.4, 15, 16), 'ivory')
            box((6, 15, 13), (10, 15.45, 15), 'brass')
        elif i in (3, 4, 7):
            stool = i == 3
            for x in (2, 12):
                for z in (3, 11):
                    box((x, 0, z), (x + 2, 6.6, z + 2), 'cedar', skip=('down',))
            for z in (2, 6, 10):
                box((1 if stool else 0, 6.6, z), (15 if stool else 16, 8.5, z + 3.75), 'hinoki', on={'up': grains})
            if i == 7:
                for j in range(3):
                    box((2, 8.5 + j * 2, 3), (14, 10.5 + j * 2, 12), 'linen' if j != 1 else 'mint',
                        on={'north': belt}, skip=('down',))
        elif i == 5:
            box((1, 0, 3), (15, 9.4, 15.8), 'beam', on={'north': trim})
            for x in (3, 10):
                box((x, 1.6, 2.4), (x + 3, 8, 3), 'cedar', on={'north': grains})
            box((.1, 9.4, 1.6), (15.9, 10.7, 16), 'porcelain')
            cyl('y', (8, 7.8), 4.2, 10.7, 13.2, 'ivory', 10, r2=5.9)
            cyl('y', (8, 7.8), 4.75, 13.2, 13.28, 'glass', 10, caps=(False, True))
            s.tube([(8, 10.7, 14.4), (8, 15.3, 14.4), (8, 15.3, 10)], .62, 'brass', sides=6)
        elif i == 6:
            cyl('z', (8, 8), 8.2, 14, 15.96, 'brass', 8)
            cyl('z', (8, 8), 7.36, 13.7, 14, 'visor', 8, cap=mirror, caps=(True, False))
        elif i == 8:
            box((0, 3, 8), (16, 4.35, 16), 'cedar', on={'north': belt})
            for j in range(3):
                x = 3 + j * 5
                cyl('y', (x, 11.7), 1.8, 4.35, 9 + j, ('jade', 'glass', 'mint')[j], 8)
                cyl('y', (x, 11.7), 1.15, 9 + j, 10.5 + j, 'brass', 8)
        elif i == 9:
            box((5, 1, 14), (11, 15, 16), 'bronze')
            for y in (1, 13):
                box((4, y, 8.5), (12, y + 1.7, 14), 'brass')
            box((4.7, 2.7, 9.4), (11.3, 13, 14), 'light', lit=14)
            for x in (4.6, 10.7):
                box((x, 2.7, 9), (x + .65, 13, 9.6), 'beam')
        elif i in (10, 33):
            box((0, 0, 13), (16, 16, 15.9), 'beam' if i == 10 else 'jade',
                on={'north': lightbox if i == 10 else crest}, lit=11 if i == 10 else 0)
        elif i in (11, 12, 14, 15):
            # The vessel has an opaque inner lining. Its only liquid surface belongs to Minecraft.
            roman = i >= 14
            if i in (11, 14):
                if not roman:
                    prism(s, 'x', [(14, 0), (14, 3), (8, 6), (4, 13), (4, 14), (16, 14), (16, 0)],
                          0, 16, 'porcelain', on={2: panel})
                else:
                    box((0, 0, 6), (16, 14, 16), 'stone', on={'north': key})
                box((0, 13.8, 3), (16, 14.8, 15.95), 'brass')
                box((0, 14.8, 2), (16, 16, 16), 'porcelain', on={'up': tiles})
            else:
                for y, h, w, mat in ((0, 5, 10, 'brass'), (5, 13.8, 6, 'stone' if roman else 'porcelain'),
                                      (13.8, 14.8, 3, 'brass'), (14.8, 16, 2, 'porcelain')):
                    if roman and y == 0:
                        w = 6
                    prism(s, 'y', [(16, w), (w, 16), (16, 16)], y, h, mat, on={0: key} if h == 13.8 and roman else {})
        elif i == 13:
            box((0, 0, 0), (16, 16, 16), 'ivory', on={'side': stripe, 'north': stripe, 'up': tiles})
        elif i in (16, 17, 18):
            r = (7.9, 8.1, 7.4)[i - 16]
            h = (10, 14, 8)[i - 16]
            box((0, 0, 0), (16, 5, 16), 'stone1', skip=('down',))
            cyl('y', (8, 8), r, 4.8, h, 'stone1' if i == 17 else 'stone2', 7, r2=r * .78, phase=.15)
            if i == 17:
                cyl('y', (8, 8), r * .83, h - .85, h + 1, 'moss', 7, r2=5.8, phase=.15)
        elif i == 19:
            for lo, hi, r, r2, mat in ((0, 2, 6, 5, 'stone2'), (2, 6, 2, 2.8, 'stone1'),
                                       (6, 7.5, 5, 5, 'stone2'), (7.5, 12, 4, 4, 'amber'),
                                       (12, 14.6, 7, 2.3, 'stone1'), (14.6, 16, 1.4, 1, 'stone2')):
                cyl('y', (8, 8), r, lo, hi, mat, 6, r2=r2, lit=14 if mat == 'amber' else 0)
            for x in (4.6, 10.6):
                box((x, 7.5, 4.4), (x + .8, 12, 5.3), 'beam')
        elif i in (20, 47, 48):
            material = ('bamboo' if i == 20 else 'brass')
            cyl('y', (8, 11.5), 1.6, 0, 13, material, 8)
            cyl('z', (8, 10), 1.7, .7, 12, material, 8)
            cyl('z', (8, 10), 2, 1.8, 3.3, 'bronze', 8)
            if i != 48:
                cyl('y', (8, 1.3), 1.07, .17, 9.3, 'glass', 7, r2=.78, lit=9)
            if i == 47:
                cyl('z', (8, 9.4), 6.8, 8, 12.7, 'brass', 10, cap=crest)
            if i == 48:
                for x in (3, 13):
                    cyl('y', (x, 9), 1.2, 0, 3.2, 'brass')
        elif i == 21:
            box((.1, 0, 6), (15.9, 5, 16), 'ivory', on={'north': tiles})
            box((1, 5, 13), (15, 15, 15.8), 'indigo', on={'north': trim})
            cyl('z', (8, 10), 1.12, 6, 13, 'brass')
            for x in (3, 13):
                cyl('z', (x, 10), 1.3, 11, 13, 'brass')
        elif i == 22:
            cyl('y', (8, 8), 5, 0, 7.7, 'hinoki', 10, r2=6, on=grains)
            cyl('y', (8, 8), 5, 7.7, 7.85, 'cedar', 10)
            for y in (1.2, 5.7):
                cyl('y', (8, 8), 5.4 + y * .14, y, y + .8, 'bronze', 10)
        elif i == 23:
            # Fluted screen with real gaps and opaque mullions; no stacked transparent faces.
            for x in (0, 15):
                box((x, 0, 13), (x + 1, 16, 15.3), 'brass')
            for x in (2, 5, 8, 11):
                box((x, 0, 14.2), (x + 1.45, 16, 15.1), 'glass')
            box((1, 0, 13.3), (15, 1.1, 14.1), 'bronze')
        elif i in (24, 25):
            cyl('z', (8, 14.7), .84, 8, 16, 'brass', 8)
            cyl('y', (8, 8), 6.5, 11.3, 14, 'brass', 12, r2=2.5)
            cyl('y', (8, 8), 5.9, 11.06, 11.3, 'cyan' if i == 25 else 'steel', 12, caps=(True, False))
            if i == 25:
                streams(s, 0, 11.06)
        elif i == 230:
            streams(s, 0, 16)
        elif i in (26, 231):
            if i == 231:
                streams(s, 1.1, 16)
            box((0, 0, 0), (16, .8, 16), 'ivory', on={'up': tiles})
            box((5, .8, 5), (11, .97, 11), 'dark')
            for x in range(6, 11, 2):
                box((x, .97, 5), (x + .64, 1.11, 11), 'steel')
        elif i == 27:
            cyl('y', (8, 8), 6.4, 0, 11, 'coal', 10, r2=7)
            for j in range(10):
                a = j * np.pi / 5
                cyl('y', (8 + 7 * np.cos(a), 8 + 7 * np.sin(a)), .75, 0, 12.35, 'cedar', 6)
            cyl('y', (8, 8), 6.5, 11, 12, 'amber', 10, lit=14)
            for x in (5, 11):
                for z in (5, 11):
                    cyl('y', (x, z), 2.95, 12, 14 + (x + z) % 3, 'stone1', 6, r2=1.94)
        elif i == 28:
            for x in (1, 5, 9, 13):
                box((x, 0, 13), (x + 2.3, 16, 16), 'hinoki', on={'north': grains})
        elif i in (29, 30, 31, 32, 34, 35, 36, 37, 38, 51):
            mat, effect = {29: ('cedar', grains), 30: ('jade', ribs), 31: ('ivory', tiles), 32: ('ivory', stripe),
                           34: ('porcelain', panel), 35: ('jade', mosaic), 36: ('indigo', key), 37: ('ocean', drop),
                           38: ('beam', grains), 51: ('cedar', trim)}[i]
            box((0, 0, 0), (16, 16, 16), mat, on=effect)
        elif i in (39, 40, 41):
            if i == 40:
                cyl('y', (8, 8), 5.7, 0, 16, 'ivory', 12, caps=(False, False))
                for j in range(12):
                    a = j * np.pi / 6
                    cyl('y', (8 + 5.5 * np.cos(a), 8 + 5.5 * np.sin(a)), .94, 0, 16, 'porcelain', 6, caps=(False, False))
            else:
                for y, h, r, mat in ((0, 3.5, 8, 'stone'), (3.5, 5, 8, 'brass'), (5, 12, 7.5, 'ivory'), (12, 16, 7, 'stone')):
                    low, high = (y, h) if i == 39 else (16 - h, 16 - y)
                    cyl('y', (8, 8), r, low, high, mat, 8, r2=r * .9 if mat == 'ivory' else r)
        elif i in (42, 43):
            box((1, 0, 14), (15, 16, 15.6), 'wine', on={'north': crest if i == 42 else drop}, skip=('south',))
            if i == 42:
                cyl('x', (14.8, 13.6), .72, 0, 16, 'brass', 8)
        elif i == 44:
            cyl('y', (8, 8), 3.4, 0, 6.8, 'bronze', 10, r2=7.6)
            for x, z, h in ((8, 8, 15), (5, 6, 12), (10, 6, 11), (8, 11, 13)):
                cyl('y', (x, z), 2.15, 6.75, h, 'amber', 6, r2=.18, lit=14, caps=(False, True))
        elif i == 45:
            cyl('y', (8, 8), 4, 0, 6.8, 'jade', 8, r2=5.8)
            cyl('y', (8, 8), 6, 6.8, 7.5, 'brass')
            for j in range(9):
                a = j * np.pi * 2 / 9
                tip = (8 + 6 * np.cos(a), 11 + j % 5, 8 + 6 * np.sin(a))
                s.tube([(8, 6.9, 8), tip], .94, 'leaf' if j % 2 else 'sprig', sides=5)
        elif i == 46:
            cyl('y', (8, 8), 7.8, 14, 16, 'brass', 12, caps=(True, False))
            cyl('y', (8, 8), 6.6, 13.45, 14, 'light', 12, lit=14)
        elif i == 49:
            for x, w, d, mat in ((0, 16, 10, 'jade'), (1, 2, 9, 'brass'), (13, 2, 9, 'brass'), (6, 4, 9, 'bronze')):
                box((x, 0, d), (x + w, 16, d + (1 if d == 9 else 6)), mat, skip=('up', 'down'))
        elif i == 50:
            box((0, 0, 0), (16, 7, 16), 'stone', on={'north': belt, 'up': panel})
        elif i == 232:
            box((0, 0, 0), (16, 16, 16), 'hinoki', on={'up': borders})
        elif i == 233:
            box((1, 0, 2.3), (15, 9.4, 16), 'cedar', on={'north': trim})
            box((0, 9.4, 1.6), (16, 10.7, 16), 'porcelain')
            for x in (4, 8, 12):
                cyl('y', (x, 11), 1.6, 10.7, 13.45, 'jade', 7)
                cyl('y', (x, 11), .91, 13.45, 14.6, 'brass', 7)
        elif i in (52, 53):
            cyl('y', (8, 14.8), .75, 0, 16, 'brass', 8, caps=(False, False))
            if i == 53:
                cyl('z', (8, 7), 4, 11, 15, 'jade', 10, cap=drop)
                cyl('z', (8, 7), 1.9, 9, 11, 'brass')
        else:
            raise ValueError(i)
        yield i, s


def streams(s, lo, hi):
    for j in range(9):
        a = j * np.pi * 2 / 9
        s.cyl('y', (8 + 4.2 * np.sin(a), 8 + 4.2 * np.cos(a)), .115, lo, hi, 'glass' if j % 3 else 'visor',
              4, caps=(False, False), lit=10)


def borders(p):
    x, y = p.x, p.y
    grains(p)
    p.lay('#215057', abs(x-16) < 5, of='tile')
    p.lay(GOLD, (abs(abs(x-16) - 6) < 1.2) | (abs(abs(x-16) + abs(y-16) - 4) < 1.1), of='brass')


def leaves(p):
    n = p.cloud(3, 'leaves') + .08 * np.sin(p.y * 1.37 + p.x)
    p.lay('#d8512f', n > .55, of='leaf')
    p.lay('#903130', n < .3, of='leaf')
    p.lay('#ed794b', n > .78, of='leaf')


def fish():
    s = solid('bath_fish')
    for lo, hi, r, r2, mat in ((-3.5, -1.1, .89, 2.14, 'fire'), (-1.1, .2, 2.14, 2.16, 'porcelain'),
                               (.2, 2.4, 2.16, 1.76, 'fire'), (2.4, 3.9, 1.76, .64, 'brass')):
        s.cyl('x', (0, 0), r, lo, hi, mat, 8, r2=r2, caps=(lo == -3.5, hi == 3.9), lit=11)
    prism(s, 'z', [(-2.9, 1), (-2.4, 3.1), (.82, 1.49)], -.22, .22, 'red')
    for z in (-1.85, 1.85):
        s.cyl('z', (2.1, .45), .53, z - .18, z + .18, 'coal', 6)
    yield s
    s = solid('bath_fin')
    prism(s, 'z', [(-3.1, -2.1), (0, -.43), (0, .43), (-3.1, 2.1)], -.18, .18, 'fire')
    yield s


def tree():
    s = solid('bath_maple')
    s.tube([(25, 0, 9), (26, 12, 10), (19, 24, 9), (22, 38, 7)], 2.35, 'beam', sides=7)
    s.tube([(24, 12, 9), (33, 21, 9), (39, 28, 7)], 1.28, 'beam', sides=6)
    s.tube([(20, 23, 10), (9, 28, 8), (6, 32, 5)], 1.24, 'beam', sides=6)
    for j, (x, y, z, r) in enumerate(((21, 39, 8, 10), (36, 31, 7, 11), (12, 32, 8, 11), (29, 35, 8, 9),
                                      (7, 29, 6, 6), (27, 41, 10, 6), (38, 27, 9, 8), (18, 27, 8, 7))):
        # Clipped crowns with a warm, sunlit upper plane.
        s.box((x-r + .09 * j, y-2.5, max(1, z-5) + .09 * j), (x+r - .09 * j, y+2.3, min(15, z+5) - .09 * j),
              'fire' if j % 3 else 'red', on=leaves)
    return s


def arch():
    s = solid('bath_arch')
    for i in range(19):
        def point(k, r):
            a = np.pi * k / 19
            return 88 - r * np.cos(a), r * .36 * np.sin(a)
        shape = [point(i, 74), point(i + 1, 74), point(i + 1, 88), point(i, 88)]
        prism(s, 'z', shape, 6, 15.8, 'porcelain' if i % 2 else 'ivory', end_on=panel)
        rim = [point(i, 74), point(i + 1, 74), point(i + 1, 76), point(i, 76)]
        prism(s, 'z', rim, 5.4, 6, 'brass')
    return s


def scenery():
    yield 54, tree(), 3, 3
    s = solid('bath_reeds')
    for x, z in ((3, 13), (8, 10), (13, 12)):
        s.cyl('y', (x, z), 1.42, 0, 16, 'bamboo', 7, caps=(False, False))
        s.cyl('y', (x, z), 1.63, x, x + 1.4, 'leaf', 7)
        s.tube([(x, x + .5, z), (x + 1.7, x + 2, z - 4)], .59, 'leaf', sides=4)
    yield 63, s, 1, 1
    for n in range(4):
        s = solid('bath_scene_' + str(n))
        s.box((0, 0, 13.1), (144, 64, 15.9), 'beam' if n in (1, 2) else 'brass',
              on={'north': partial(scene, n=n)}, skip=('south',), lit=(11, 8, 10, 7)[n])
        yield 64 + n * 36, s, 9, 4
    yield 208, arch(), 11, 2
    yield 342, gable(), 11, 2
    s = solid('bath_garden')
    s.box((0, 0, 13.1), (208, 64, 15.9), 'beam', on={'north': partial(scene, n=2)}, skip=('south',), lit=10)
    yield 364, s, 13, 4
    s = tree()
    s.name = 'bath_canopy'
    # Support the overhanging crown with sweeping branches in front of the rear panel.
    s.tube([(31, 0, 10), (26, 16, 8), (31, 26, 9), (50, 35, 8), (69, 39, 7)], 2.2, 'beam', sides=6)
    s.tube([(22, 22, 9), (14, 34, 9), (17, 48, 8)], 1.86, 'beam', sides=7)
    rng = np.random.default_rng(41)
    for j, (x, y, r) in enumerate(((13, 45, 11), (24, 49, 12), (38, 43, 15), (54, 40, 13), (69, 41, 10),
                                   (16, 52, 13), (39, 51, 11), (49, 46, 14), (10, 37, 9), (60, 34, 8))):
        z = 7 + rng.uniform(-1.6, 1.6) - (.29 if j == 8 else 0)
        h = rng.uniform(3.1, 4.2)
        s.box((x-r + j*.081, y-h, z-5.2), (x+r - .086*j, y+h, z+6),
              'fire' if j % 2 else 'red', on=leaves)
    for j in range(26):
        x = rng.uniform(4, 75)
        y = 31 + np.sin(x / 12) * 4 + rng.uniform(-3, 9)
        z = rng.uniform(1.6, 7.8)
        r = rng.uniform(1.1, 3.6)
        s.box((x-r, y-1, z), (x+r, y+1.2, z+4.2), 'red' if j % 4 else 'fire', on=leaves)
    yield 416, s, 5, 4



def granite(p, shade, moss, face):
    # Moss follows crevices and ledges. Leave the mineral grain visible on the rest.
    n = p.cloud(4.5, 'speckle')
    q = p.cloud(10, 'lichen')
    p.lift((n - .5) * .055 + .011 * np.sin(p.x * .5 + p.y * .38), flat=True)
    p.lay('#d1c5b3', .21 * ((n > .76) & (q > .48)), of='stone')
    p.lay('#574e49', .26 * ((n < .22) | ((p.y + np.sin(p.x * .2) * 2) % 15 < .75) & (q < .44)), of='stone')
    if moss:
        density = q + n * .28
        threshold = (.59 if face == 2 else .73 if face == 1 else .95) + shade
        p.lay('#435031', density > threshold - .075, of='moss')
        p.lay('#63733a', density > threshold, of='moss', up=.14)
        p.lay('#8d993e', density > threshold + .088, of='moss', up=.2)


def boulder(s, rng, cx, cz, rx, rz, height, moss=False):
    # An uneven perimeter, battered sides, sloped shoulders and a pitched crown.
    count = int(rng.integers(5, 9))
    phase = rng.uniform(0, 2 * np.pi)
    points = []
    for j in range(count):
        a = phase + (j + rng.uniform(-.19, .19)) * np.pi * 2 / count
        k = rng.uniform(.955, 1.045)
        points.append((np.cos(a) * k * rx, np.sin(a) * k * rz))
    dx, dz = rng.uniform(-1.85, 1.85, 2)
    sx, sz = rng.uniform(-.115, .115, 2)
    def ring(scale, h, drift):
        return [(cx + x * scale + dx * drift, h * height + (sx*x + sz*z) * scale, cz + z * scale + dz * drift)
                for x, z in points]
    base = ring(.86, -.2, 0)
    waist = ring(1, rng.uniform(.32, .57), .28)
    top = ring(rng.uniform(.62, .88), .9, 1)
    material = rng.choice(['rockgrey', 'rockwarm', 'shale', 'granite'])
    shade = rng.uniform(-.07, .11)
    loft(s, [base, waist, top], material, caps=(False, True),
         on=lambda p, k, i: granite(p, shade, moss, k))
    # A single planar face across the crown keeps the lichen continuous.
    s.patches[-1].on = partial(granite, shade=shade, moss=moss, face=2)


def stones():
    for i in range(24):
        s = solid('bath_bank_' + str(i))
        rng = np.random.default_rng(6821 + i)
        h = i // 6
        # The buried bed closes gaps between the free faces, but has no flat curb above the water.
        s.box((0, 0, 0), (16, 2.75 + h * .52, 16), 'shale', skip=('down',))
        high = (7.4, 10.5, 14.3, 17.8)[h]
        if h == 0:
            boulder(s, rng, 8, 8, 12.6, 10.6, high, False)
        else:
            boulder(s, rng, 8, 7, rng.uniform(9, 13.5), rng.uniform(9.7, 13), high + rng.uniform(-1, 2), h == 3 or i % 5 == 1)
            for j in range(1 + i % 2):
                boulder(s, rng, 2 + j * 11, 12, 5.75, 6.15, high * .64 + j * .63, i % 4 == 2)
        yield s


def vessel(roman):
    # Keep the native rectangular water cells. Join them to a continuous elliptical or octagonal shell.
    s = solid('bath_octagon' if roman else 'bath_oval')
    x, z = (56, 48) if roman else (40, 32)
    inner_x, inner_z = x - 16, z - 16
    rx, rz = x - .55, z - .55
    cut = 21
    angles = [np.arctan2(inner_z, inner_x)]
    if roman:
        angles += [np.arctan2(rz - cut, rx), np.arctan2(rz, rx - cut), .14, .32, .56, .76, 1.07, 1.25, 1.42]
    else:
        angles += list(np.linspace(.15, 1.41, 9))
    full = sorted([d for a in angles for d in (a, np.pi-a, np.pi+a, 2*np.pi-a)])
    def ring(scale, h, inside=False):
        result = []
        for a in full:
            dx, dz = np.cos(a), np.sin(a)
            if inside:
                r = min(inner_x / abs(dx), inner_z / abs(dz))
            elif roman:
                r = min(rx / abs(dx), rz / abs(dz), (rx + rz - cut) / (abs(dx) + abs(dz)))
            else:
                r = 1 / np.hypot(dx / rx, dz / rz)
            result.append((x + dx * r * scale, h, z + dz * r * scale))
        return result
    layers = ([(.97, 0, ''), (.97, 2, 'stone'), (.94, 2, 'brass'), (.94, 12.3, 'indigo'),
               (.965, 12.3, 'brass'), (.965, 13.45, 'brass'), (1, 14, 'porcelain'), (1, 16, 'ivory')]
              if roman else [(.73, 3.15, ''), (.8, 3.8, 'brass'), (.89, 6, 'ivory'), (.97, 11.6, 'porcelain'),
                             (.97, 13.3, 'porcelain'), (1, 13.9, 'brass'), (1, 15.2, 'porcelain'), (.98, 16, 'porcelain')])
    last = ring(*layers[0][:2])
    def link(lower, upper, mat):
        for j in range(len(lower)):
            s.quad([lower[j-1], upper[j-1], upper[j], lower[j]], mat, on=key if mat == 'indigo' else None)
    for scale, h, mat in layers[1:]:
        now = ring(scale, h)
        link(last, now, mat)
        last = now
    inner = ring(1, 16, True)
    link(last, inner, 'porcelain')
    link(inner, ring(1, .1, True), 'ivory')
    if not roman:
        for dx in (-22, 22):
            for dz in (-14, 14):
                s.cyl('y', (x+dx, z+dz), 3.75, 0, 5.75, 'brass', 6, r2=2.4)
    return s


def gable():
    s = solid('bath_gable')
    for x in range(11):
        rise = min(4, min(x, 10 - x))
        y = rise * 4 + 3
        s.box((x*16, y, 8), ((x+1)*16, 32, 15.75), 'ivory', on={'north': panel})
        s.box((x*16, y-2, 7), ((x+1)*16, y, 15.8), 'brass')
        s.box((x*16+.35, y-2.65, 8), ((x+1)*16-.35, y-2, 11), 'light', lit=13)
    s.box((78, 9, 5), (98, 29, 7), 'jade', on={'north': drop}, lit=11)
    return s


def export(root):
    a = assets(root, 'ark', 'apoc_ark')
    out, states = [], {}

    def write(path, data):
        f = a / (path + '.json')
        f.write_text(model_json(data), encoding='utf-8')
        out.append(f)

    for start, s, width, height in [*((i, s, 1, 1) for i, s in fittings()), *scenery()]:
        few.fresh()
        s.bake(MATS.__getitem__)
        s.square()
        path = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, path)
        out.extend([path, *stuff.write(path, s.maps)])
        models = s.models(NS + s.name, (width, height, 1))
        for k in range(width * height):
            name = s.name + ('_part_' + str(k) if width > 1 else '')
            model = models.get((k % width, k // width, 0), {'textures': {'particle': NS + s.name}})
            write('models/block/' + name, model)
            states.update(variants(name, f'cell={start + k},'))
    for i, s in enumerate(stones()):
        few.fresh()
        s.bake(MATS.__getitem__)
        s.square()
        path = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, path)
        out.extend([path, *stuff.write(path, s.maps)])
        write('models/block/' + s.name, s.models(NS + s.name, free=True)[0, 0, 0])
        states.update(variants(s.name, f'cell={296+i},'))
    for roman in (False, True):
        s = vessel(roman)
        few.fresh()
        s.bake(MATS.__getitem__)
        s.square()
        path = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, path)
        out.extend([path, *stuff.write(path, s.maps)])
        w, d, start = (7, 6, 254) if roman else (5, 4, 234)
        # Keep each quad on a solid edge cell. Interior cells belong to vanilla water.
        models = s.models(NS + s.name, (w, 1, d), free=True)
        for (x, y, z), part in list(models.items()):
            if not (0 < x < w-1 and 0 < z < d-1):
                continue
            i, k = min(((0,z), (w-1,z), (x,0), (x,d-1)), key=lambda pos: abs(pos[0]-x) + abs(pos[1]-z))
            for q in part.get('quads', []):
                for point in q['points']:
                    point[0] += 16 * (x-i)
                    point[2] += 16 * (z-k)
                target = models.setdefault((i,0,k), {'loader': 'apoc_fx:kit', 'textures': {'all': NS+s.name, 'particle': NS+s.name}, 'quads': []})
                target['quads'].append(q)
        for i in range(w*d):
            name = f'{s.name}_{i}'
            x, z = i % w, i // w
            if x in (0, w-1) or z in (0,d-1):
                write('models/block/' + name, models.get((x,0,z), {'textures': {'particle': NS + s.name}}))
            else:
                name = 'bath_0'
            states.update(variants(name, f'cell={start+i},'))
    for k in range(22):
        states.update(variants(f'bath_arch_part_{k}', f'cell={320 + k},'))
    assert len(states) == 436 * 4
    write('blockstates/bath_aquarium', {'variants': {'': {'model': NS + 'bath_30'}}})
    for s in fish():
        few.fresh()
        s.bake(MATS.__getitem__)
        s.square()
        path = a / 'textures/block' / (s.name + '.png')
        few.save(s.sheet, path)
        out.extend([path, *stuff.write(path, s.maps)])
        write('models/block/' + s.name, s.models(NS + s.name, free=True)[0, 0, 0])
    write('blockstates/bath_fitting', {'variants': states})
    for i, name in enumerate(('sento', 'onsen', 'thermae')):
        p = Paint(1, 1, 'bath', name).fill(('#36557a', '#913c36', '#294d50')[i], of='cloth')
        drop(p)
        path = a / 'textures/item' / ('cabin_' + name + '.png')
        few.save(p.image(), path)
        out.append(path)
        write('models/item/cabin_' + name, {'parent': 'minecraft:item/generated',
                                            'textures': {'layer0': 'apoc_ark:item/cabin_' + name}})
    return out
