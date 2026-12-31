"""What stands in the rooms of the western house: heavy dark furniture bought once and never moved, and in the two upper rooms on the east what the
family really lived with, painted sliding doors and an altar.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import *
from ..materials import *
from ..materials import tone
from ..surface import SS, Paint, Tone, noise, step
from . import makes
from .barriers import prism
from .manor import FIGURE, LATHS, PAPER, RAW, WALNUT, WHITED, sheer, shed
from .manor_out import _lights
from .medical import Solid
from .retail import clear, looks
from .town import DAMP, at

OAK, OAK2, HIDE, BRASS = 'timber:#7b654e', 'timber:#8c755c', 'vinyl:#7d5646', 'brass'
MARBLE = Tone('#8d8b82', '#a5a39a', '#bcbab0', '#cfcdc3', of='tile')
BAIZE = Tone('#43554a', '#556a57', '#687d67', '#7e917a', of='cloth')
CRIMSON = Tone('#5c3636', '#774a46', '#8d5f58', '#a2776d', of='cloth')
GOLDLEAF = Tone('#6e6040', '#8b7a52', '#a59366', '#bcab80', of='paper')
LINEN = Tone('#8d897b', '#a5a192', '#bbb7a8', of='cloth')


def aged(key: str, much: float = .10):
    """Polished wood: the varnish crazed and white with damp in places, dust on what faces up."""
    def on(p):
        p.lay('#a39a86', p.patches(much, 9, 'bloom', key, edge=.12) * .35)
        p.lay('#2a211a', p.patches(.05, 5, 'knock', key, edge=.03) * .5)
        p.lift(-p.box(-9, p.h - 1, 99, p.h + 9, .3) * .05)
    return on


def panelled(key: str, inset: float = 2.2, much: float = .10):
    """A door or a side with a sunk panel."""
    def on(p):
        aged(key, much)(p)
        b, w, h = inset * 2, p.w, p.h
        if w < 3 * b or h < 3 * b: return
        edge = p.box(b, b, w - b, h - b, .3) - p.box(b + 1.2, b + 1.2, w - b - 1.2, h - b - 1.2, .3)
        p.lift(-np.clip(edge, 0, 1) * .13), p.lift(np.clip(p.box(b, h - b - 1.2, w - b, h - b, .2) + p.box(w - b - 1.2, b, w - b, h - b, .2), 0, 1) * .10)
    return on


def stone(key: str):
    def on(p):
        p.fill(MARBLE, np.clip(.58 + (p.cloud(14, 'm', key, octaves=4) - .5) * .35, 0, 1))
        for i in range(2): p.lay('#6f6e68', p.crack(p.w * (.2 + .5 * i), 0, p.h * 1.5, 70 - 50 * i, 'vein', key, i, width=.5, wander=.5, fork=.2) * .6)
        p.lay('#6d6451', p.patches(.10, 8, 'soot', key, edge=.2) * .4)
    return on


@makes('manor_fireplace')
def manor_fireplace(k):
    """Three wide and three high: a marble surround, a deep shelf, the grate still full of the last ashes."""
    s = Solid('manor_fireplace', dirt=.5, wear=.4)
    soot = lambda p: (p.fill('#25211e', of='char'), p.lift((p.cloud(5, 's', octaves=3) - .5) * .10))
    s.box((0, 0, 14), (48, 44, 16), 'concrete', on=stone('back'))
    for x0, x1 in ((0, 9), (39, 48)):
        s.box((x0, 2, 5), (x1, 36, 14), 'concrete', on=stone(f'leg{x0}')), s.box((x0 - .6, 0, 4), (x1 + .6, 3, 14), 'concrete', on=stone(f'foot{x0}'))
        s.box((x0 + 2, 6, 4.2), (x1 - 2, 31, 5.2), 'concrete', on=stone(f'pan{x0}'))
    s.box((9, 28, 5), (39, 36, 14), 'concrete', on=stone('head')), s.box((20, 29.5, 4.0), (28, 34.5, 5.2), 'concrete', on=stone('boss'))
    s.box((-2, 36, 2.6), (50, 38, 14), 'concrete', on=stone('ledge')), s.box((-3, 38, 1.0), (51, 40.4, 15.9), 'concrete', on=stone('shelf'))
    s.box((9, 0, 12.6), (39, 28, 14.1), 'iron', on=soot), s.box((8.8, 0, 5.6), (9.35, 28, 12.7), 'iron', on=soot), s.box((38.65, 0, 5.6), (39.2, 28, 12.7), 'iron', on=soot)
    s.box((9.5, 0, 0), (38.5, .9, 12.7), 'concrete', on=lambda p: p.fill('#4a4742', of='stone'))
    for x in (14, 34): s.box((x - .6, .9, 5.4), (x + .6, 7.4, 6.6), 'iron'), s.cyl('y', (x, 6), 1.1, 7.4, 9.4, BRASS, sides=6)
    for y in (3.6, 5.4): s.box((14, y, 5.7), (34, y + .5, 6.3), 'iron')
    for i, (x, z, r) in enumerate(((19, 9.6, 4.2), (25, 9.2, 5.0), (30, 10, 3.6))): s.cyl('y', (x, z), r, .8, 2.0 + .3 * i, 'concrete', sides=7, r2=r * .55, on=lambda p: (p.fill('#6b675f', of='dust'), p.lift((p.cloud(3, 'a', octaves=3) - .5) * .14)))
    s.box((16, 2.2, 8.6), (31, 4.0, 10.4), 'timber:#2c2723', turn=('y', 9, (24, 3, 9)))
    k.big('manor_fireplace', (3, 3, 1), s, shape=[(0, 0, 5, 9, 36, 16), (39, 0, 5, 48, 36, 16), (9, 28, 5, 39, 36, 16), (0, 36, 1, 48, 41, 16), (9, 0, 12, 39, 28, 16)], hollow=True)


@makes('manor_mirror')
def manor_mirror(k):
    """A gilt mirror, two wide and three high, its silver gone in clouds; cracked from one corner."""
    s = Solid('manor_mirror', ground=False, dirt=.4, wear=.8)
    gild = lambda p: (p.fill('#6f6243', of='brass'), p.lift((p.cloud(5, 'gilt', octaves=3) - .5) * .16), p.lay('#4a4030', p.patches(.16, 6, 'worn', edge=.04) * .8, of='wood'))
    def glass(p):
        p.fill(Tone('#4f5a59', '#6c7876', '#8b9693', '#a7b0ab', of='chrome'), np.clip(.55 + (p.x - p.y * .4) / 200 + (p.cloud(20, 'sky', octaves=2) - .5) * .25, 0, 1))
        far = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
        p.lay('#3a382f', step(p.cloud(6, 'fox', octaves=4) * 14 - far * .8, 2.4, 5) * .85, of='paint')
        for i, a in enumerate((205, 232, 190)): p.lay('#c6cfca', p.crack(p.w, p.h * .06, p.h * (.9 - .2 * i), a - 60, 'c', i, width=.5, wander=.14, fork=.1) * .8)
    s.box((3.2, 3, 14.2), (28.8, 45, 15.2), {'all': OAK, 'north': 'canvas'}, on={'north': glass}, detail=1.5)
    for lo, hi in (((0, 0), (32, 3.4)), ((0, 44.6), (32, 48)), ((0, 3.4), (3.4, 44.6)), ((28.6, 3.4), (32, 44.6))): s.box((*lo, 12.8), (*hi, 15.8), BRASS, on=gild)
    prism(s, 'z', [(6, 47.9), (12, 51.4), (16, 52.6), (20, 51.4), (26, 47.9)], 13.2, 15.4, BRASS, on=gild, skip=(4,))
    k.big('manor_mirror', (2, 3, 1), s, shape=[], hollow=True)


def _leg(s, x, z, y0, y1, key, mat=OAK):
    s.cyl('y', (x, z), 1.7, y1 - 3, y1, mat, sides=8, on=aged(key)), s.cyl('y', (x, z), 1.0, y0 + 5, y1 - 3, mat, sides=8, r2=1.6, on=aged(key + 'b')), s.cyl('y', (x, z), 1.7, y0 + 1.2, y0 + 5, mat, sides=8, r2=1.0, on=aged(key + 'c')), s.cyl('y', (x, z), .8, y0, y0 + 1.2, BRASS, sides=6)


@makes('manor_dining_table')
def manor_dining_table(k):
    """Four long and two deep. {@code variant=1}: laid for a dinner nobody ate, the cloth grey."""
    def one(laid: bool):
        s = Solid('manor_dining_table' + ('_laid' if laid else ''), dirt=.4)
        s.box((0, 12.6, 0), (64, 14.2, 32), OAK, on=aged('top', .16)), s.box((2, 10, 2), (62, 12.6, 30), OAK2, on=aged('apron'))
        for x in (5, 32, 59):
            for z in (5, 27): _leg(s, x, z, 0, 10.2, f'l{x}{z}')
        if laid:
            def cloth(p):
                p.fill(LINEN, np.clip(.6 + (p.cloud(12, 'c', octaves=3) - .5) * .4, 0, 1))
                p.lay('#6b6450', p.patches(.10, 12, 'stain', edge=.10) * .5), p.lift(-p.every(32, .8, 'x', .5) * .05)
            s.box((3, 14.2, 3), (61, 14.6, 29), 'cloth:#a5a192', on=cloth)
            plate = lambda p: (p.fill('#b7b5aa', of='tile'), p.lift(-(step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .30), .8, .2)) * .12), p.lay('#7c7663', p.patches(.3, 5, 'd', edge=.2) * .5))
            for i, (x, z) in enumerate(((11, 8), (25, 8), (39, 8), (53, 8), (11, 24), (25, 24), (39, 24), (53, 24))):
                if i == 5: continue
                s.cyl('y', (x + (i % 3 - 1) * .6, z), 3.6, 14.6, 15.2, 'plastic:#b7b5aa', sides=10, cap=plate)
                s.box((x + 4.6, 14.6, z - 2.6), (x + 5.1, 14.9, z + 2.4), 'zinc'), s.box((x - 5.2, 14.6, z - 2.6), (x - 4.7, 14.9, z + 2.4), 'zinc')
            for x in (18, 46):
                s.cyl('y', (x, 16), 2.4, 14.6, 15.6, BRASS, sides=8), s.cyl('y', (x, 16), .6, 15.6, 24, BRASS, sides=6)
                for d in (-4.4, 0, 4.4):
                    if d: s.tube([(x, 20.6, 16), (x + d * .6, 19.8, 16), (x + d, 21.6, 16)], .4, BRASS)
                    s.cyl('y', (x + d, 16), 1.0, (24 if not d else 21.6), (25 if not d else 22.6), BRASS, sides=6), s.cyl('y', (x + d, 16), .55, (25 if not d else 22.6), (27.6 if not d else 24.2 + d * .2), 'plastic:#b9b3a0', sides=6)
            s.cyl('x', (15.7, 20.5), 1.1, 30, 36.4, 'plastic:#39463b', sides=8, r2=1.1), s.cyl('x', (15.7, 20.5), .45, 36.4, 39, 'plastic:#39463b', sides=6)
        return s
    k.big('manor_dining_table', (4, 1, 2), None, states={'variant=0': one(False), 'variant=1': one(True)}, shape=[(0, 10, 0, 64, 15, 32), (3, 0, 3, 7, 10, 29), (30, 0, 3, 34, 10, 29), (57, 0, 3, 61, 10, 29)])


@makes('manor_chair')
def manor_chair(k):
    """High-backed, its seat in faded crimson. 0 as it was left, 1 its seat split, 2 on its back, 3 on its side."""
    def one(v: int):
        s = Solid(f'manor_chair_{v}', dirt=.4 if v < 2 else .2, ground=v < 2)
        def stuff(p):
            p.fill(CRIMSON, np.clip(.5 + (p.cloud(5, 'n', octaves=3) - .5) * .5, 0, 1)), p.lay('#8d7b57', p.every(5.33, 1, 'x', 1) * .25)
            if v == 1: p.lay('#a39a80', p.patches(.22, 7, 'split', edge=.02), of='straw')
        turn = {2: (('x', 90, (8, 1.6, 14.6)),), 3: (('z', 90, (14.0, 1.0, 8)),)}.get(v, (('y', (0, 14)[v % 2], (8, 0, 8)),))
        with s.turned(*turn, move=(0, 0, -4 if v == 2 else 0) if v < 3 else (0, 0, 0)):
            for x in (3.2, 12.8): s.box((x - .8, 0, 2.6), (x + .8, 8, 4.2), OAK, on=aged(f'f{x}')), s.box((x - .8, 0, 12.8), (x + .8, 21.5, 14.4), OAK, on=aged(f'b{x}'))
            s.box((2.2, 7.2, 2.0), (13.8, 8.8, 14), OAK, on=aged('seat')), s.box((2.8, 8.8, 2.6), (13.2, 10.2, 12.8), 'cloth:#764a46', on=stuff)
            s.box((4, 19.4, 13.0), (12, 21.9, 14.2), OAK, on=aged('crest')), s.box((4, 12.2, 13.0), (12, 13.4, 14.2), OAK, on=aged('rail')), s.box((4.8, 13.4, 13.1), (11.2, 19.4, 14.1), 'cloth:#764a46', on=stuff)
            s.box((3.2, 3.2, 5), (3.9, 4.2, 12.8), OAK), s.box((12.1, 3.2, 5), (12.8, 4.2, 12.8), OAK)
        return s
    k.states('manor_chair', {f'variant={v}': one(v) for v in range(4)}, shape={'variant=2': [(2, 0, 0, 14, 8, 16)], 'variant=3': [(0, 0, 2, 16, 12, 14)], '': [(2, 0, 2, 14, 10, 14), (2, 10, 12, 14, 22, 15)]})


@makes('manor_sideboard')
def manor_sideboard(k):
    """Three wide, a chest of doors and drawers with a shelf above it."""
    def one(full: bool):
        s = Solid('manor_sideboard' + ('' if full else '_empty'), dirt=.4)
        s.box((0, 1.4, 3), (48, 15, 16), OAK, on={'side': aged('body')}), s.box((-1, 15, 2), (49, 16.6, 16), OAK2, on=aged('top', .2)), s.box((1, 0, 4), (47, 1.4, 15.6), OAK)
        for i, x in enumerate((1.2, 16.6, 32)):
            if not full and i == 1: s.box((x, 2.4, 2.4), (x + 14.8, 9.6, 3.1), 'timber:#241e19')
            else: s.box((x, 2.4, 2.4), (x + 14.8, 9.6, 3.1), OAK2, on={'north': panelled(f'd{i}')})
            out = 5 if not full and i == 2 else 0
            s.box((x, 10.4, 2.2 - out), (x + 14.8, 14.4, 3.1), OAK2, on={'north': panelled(f'w{i}', 1.2)}), s.cyl('z', (x + 7.4, 12.4), .8, 1.3 - out, 2.3 - out, BRASS, sides=6)
        s.box((0, 16.6, 14.6), (48, 30, 16), OAK, on={'north': panelled('back', 2.4)})
        for x in (1, 45.4): s.box((x, 16.6, 9), (x + 1.6, 24, 14.6), OAK2, on=aged(f's{x}'))
        s.box((-.6, 24, 8), (48.6, 25.4, 15.9), OAK2, on=aged('shelf', .2)), s.box((-1.4, 30, 12), (49.4, 31.6, 16), OAK2, on=aged('crown'))
        if full:
            for x, h in ((8, 5), (12, 3.6), (40, 4.4)): s.cyl('y', (x, 9), 1.9, 16.6, 16.6 + h, 'plastic:#a9a698', sides=8, r2=1.2)
            for x in (20, 25.4, 30): s.cyl('z', (x, 28.0), 2.4, 13.4, 14.5, 'plastic:#b7b5aa', sides=10)
        return s
    k.big('manor_sideboard', (3, 2, 1), None, states={'condition=stocked': one(True), 'condition=empty': one(False)}, shape=[(0, 0, 3, 48, 17, 16), (0, 17, 8, 48, 32, 16)])


@makes('manor_chandelier')
def manor_chandelier(k):
    """Brass arms and glass drops, three wide and two high. {@code variant=1}: it came down; what is left lies on the floor."""
    def one(down: bool):
        s = Solid('manor_chandelier' + ('_down' if down else ''), ground=False, dirt=.4, wear=.7)
        def lamp():
            s.cyl('y', (24, 24), .6, 10, 32, BRASS, sides=6) if not down else s.cyl('y', (24, 24), .6, 10, 20, BRASS, sides=6)
            for r0, y0, y1, r1 in ((3.0, 8, 10.4, 1.6), (1.4, 5.4, 8, 3.0), (2.6, 17, 19, 1.2)): s.cyl('y', (24, 24), r0, y0, y1, BRASS, sides=8, r2=r1)
            for i in range(8):
                if i in ((3, 5) if down else (6,)): continue
                a = math.pi * i / 4; c, q = math.cos(a), math.sin(a)
                at_ = lambda r, y: (24 + c * r, y, 24 + q * r)
                s.tube([at_(1.6, 8.6 + i * .11), at_(8, 5.2 + i * .11), at_(14, 6.0 + i * .11), at_(17, 10)], .55, BRASS)
                s.cyl('y', (24 + c * 17, 24 + q * 17), 2.0, 10, 11, BRASS, sides=8), s.cyl('y', (24 + c * 17, 24 + q * 17), .7, 11, 14.6, 'plastic:#b9b3a0', sides=6)
                if i % 3: s.cyl('y', (24 + c * 17, 24 + q * 17), 1.3, 14.4, 18.6, 'plastic:#b8c0b8', sides=6, r2=2.3, hollow=True, caps=(False, False))
                s.tube([at_(17, 9.8), at_(12, 7.4 + i * .13), at_(4, 16.4 + i * .13)], .22, 'plastic:#aab4ae')
        if down:
            with s.turned(('z', 24, (24, 0, 24)), ('x', 9, (24, 0, 24)), move=(1, -1.5, 0)): lamp()
        else:
            with s.turned(('z', 5, (24, 32, 24))): lamp()
        return s
    k.big('manor_chandelier', (3, 2, 3), None, states={'variant=0': one(False), 'variant=1': one(True)}, shape={'variant=0': [], 'variant=1': [(12, 0, 12, 36, 10, 36)]}, hollow=True)


@makes('manor_bookcase')
def manor_bookcase(k):
    """Two wide and four high, glass doors over cupboards; {@code empty}: a door hangs open, the shelves were cleared in a hurry."""
    def one(full: bool):
        s, r = Solid('manor_bookcase' + ('' if full else '_empty'), dirt=.4), np.random.default_rng(3 + full)
        s.box((0, 0, 14), (32, 62, 16), OAK), s.box((0, 0, 4), (1.6, 62, 14), OAK, on=aged('l')), s.box((30.4, 0, 4), (32, 62, 14), OAK, on=aged('r')), s.box((-1, 62, 2.6), (33, 64, 16), OAK2, on=aged('crown'))
        s.box((1.6, 0, 3.4), (30.4, 16, 14), OAK, on={'north': lambda p: (panelled('low')(p), p.lift(-p.box(p.w / 2 - .6, 0, p.w / 2 + .6, p.h, .2) * .16))}), s.box((-.4, 16, 3), (32.4, 17.4, 14), OAK2, on=aged('ledge'))
        for y in (28.4, 39.4, 50.4): s.box((1.6, y, 5.4), (30.4, y + .9, 14), OAK, on=aged(f's{y}'))
        for row, y in enumerate((17.4, 29.3, 40.3, 51.3)):
            x = 2.2
            while x < 29.6:
                w = r.uniform(1.0, 2.3)
                if x + w > 30: break
                if r.random() < (.88 if full else .20):
                    h = r.uniform(6.6, 9.4); lean = 0 if full or r.random() < .6 else 14
                    with s.turned(('z', lean, (x, y, 9))): s.box((x, y, 7 + r.random()), (x + w - .12, y + h, 13.6), str(r.choice(['cloth:#4d3b33', 'cloth:#3c4338', 'cloth:#5c4a35', 'cloth:#6a5a48', 'cloth:#43393b'])), on={'north': lambda p: (p.lift((p.box(0, 1.5, 99, 2.4, .2) + p.box(0, p.h - 3, 99, p.h - 2.2, .2)) * .13), p.lift((p.cloud(4, 'b', octaves=2) - .5) * .10))})
                x += w
        g = lambda key: aged(key)
        for j, (a, b) in enumerate(((1.2, 16), (16, 30.8))):
            swing = not full and j == 1
            with s.turned(('y', 74 if swing else 0, (b, 0, 4.4))):
                for lo, hi in (((a, 17.6), (a + 1.6, 61.8)), ((b - 1.6, 17.6), (b, 61.8)), ((a + 1.6, 17.6), (b - 1.6, 19.4)), ((a + 1.6, 60), (b - 1.6, 61.8))): s.box((*lo, 3.6), (*hi, 4.8), OAK2, on=g(f'g{lo}'))
                s.quad([(b - 1.6, 60, 4.2), (b - 1.6, 19.4, 4.2), (a + 1.6, 19.4, 4.2), (a + 1.6, 60, 4.2)], 'glass', on=clear(5 + j, .5, crack=(.4, .7) if j == 0 else None), both=True)
        return s
    k.big('manor_bookcase', (2, 4, 1), None, states={'condition=stocked': one(True), 'condition=empty': one(False)}, shape=[(0, 0, 3, 32, 64, 16)])


@makes('manor_desk')
def manor_desk(k):
    """A pedestal desk two wide, its top green leather; a lamp, a blotter, a letter begun."""
    s = Solid('manor_desk', dirt=.4)
    for x in (0, 21): s.box((x + .6, 1, 1.4), (x + 10.4, 12, 15), OAK, on={'side': aged(f'p{x}')}), s.box((x, 0, .8), (x + 11, 1, 15.6), OAK2)
    for x in (.9, 21.9):
        for y in (1.6, 5.2, 8.8): s.box((x + .3, y, .7), (x + 9.0, y + 3.0, 1.5), OAK2, on={'north': panelled(f'd{x}{y}', .8)}), s.cyl('z', (x + 4.6, y + 1.5), .6, 0, .8, BRASS, sides=6)
    s.box((11, 9.4, 1.6), (21, 12, 15), OAK, on=aged('mid')), s.box((-.8, 12, 0), (32.8, 13.6, 16), OAK2, on=aged('rim', .16))
    s.box((1.6, 13.5, 1.8), (30.4, 13.8, 14.2), 'vinyl:#4b5a48', on=lambda p: (p.lay('#8a7a50', np.clip(p.box(1, 1, p.w - 1, p.h - 1, .2) - p.box(1.8, 1.8, p.w - 1.8, p.h - 1.8, .2), 0, 1) * .7), p.lay('#7b7461', p.patches(.2, 8, 'worn', edge=.2) * .5)))
    s.box((8, 13.8, 4), (19, 14.1, 11), 'paper', turn=('y', 7, (13, 14, 7)), on={'up': lambda p: (p.fill('#b3ab93', of='paper'), p.lift(-p.every(3, .8, 'y', 1) * p.box(2, 3, p.w - 3, p.h * .6, .4) * .16))})
    s.cyl('y', (26, 10), 2.4, 13.8, 14.6, BRASS, sides=8), s.cyl('y', (26, 10), .5, 14.6, 20.6, BRASS, sides=6)
    prism(s, 'x', [(6.4, 20), (7.2, 23), (12.8, 23), (13.6, 20)], 21.4, 30.6, 'plastic:#41604d')
    s.cyl('y', (5, 5), 1.4, 13.8, 16.0, 'plastic:#2d302f', sides=6)
    k.big('manor_desk', (2, 1, 1), s, shape=[(0, 0, 0, 32, 14, 16)])


def _stuffed(p, key):
    p.lay('#8a6a58', p.patches(.2, 7, 'dry', key, edge=.2) * .5), p.lay('#a89d80', p.patches(.07, 7, 'torn', key, edge=.02) * .95, of='straw')
    p.lift(-p.spots('stud', key, count=int(p.w * p.h / 60), size=(.4, .6)) * .10)


@makes('manor_armchair', 'manor_sofa')
def manor_armchair(k):
    """Leather, wings at the back; the sofa is the same two wide. {@code variant=1} of the chair is thrown over."""
    def seat(name, W, over=False):
        s = Solid(name, dirt=.4, ground=not over)
        b = lambda key: (lambda p: _stuffed(p, key))
        with s.turned(('x', 84 if over else 0, (8, 1, 14))):
            for x in (1.6, W - 1.6):
                for z in (2.4, 14): s.cyl('y', (x, z), .8, 0, 2.6, OAK, sides=6)
            s.box((.6, 2.6, 1.4), (W - .6, 6.4, 15), HIDE, on=b('base')), s.box((2.8, 6.4, .8), (W - 2.8, 9.4, 12.4), HIDE, on=b('seat'))
            for x0, x1 in ((0, 2.9), (W - 2.9, W)): s.box((x0, 6.4, 1), (x1, 12, 13.4), HIDE, on=b(f'arm{x0}')), s.box((x0 + .4, 12, 9.6), (x1 - .4, 19, 13.6), HIDE, on=b(f'wing{x0}'))
            s.box((.6, 6.4, 12.4), (W - .6, 21, 15.4), HIDE, on=b('back'))
            if W > 16: s.box((W / 2 - .2, 9.4, .9), (W / 2 + .2, 9.7, 12.4), 'vinyl:#3f2a23')
        return s
    k.states('manor_armchair', {'variant=0': seat('manor_armchair_0', 16), 'variant=1': seat('manor_armchair_1', 16, True)}, shape={'variant=0': [(0, 0, 1, 16, 10, 15), (0, 10, 10, 16, 21, 16)], '': [(0, 0, 0, 16, 14, 16)]})
    k.big('manor_sofa', (2, 1, 1), seat('manor_sofa', 32), shape=[(0, 0, 1, 32, 10, 15), (0, 10, 12, 32, 21, 16)])


@makes('manor_billiard_table')
def manor_billiard_table(k):
    """Four by two: six legs like tree trunks, the cloth ripped to the slate, three balls where the last game stopped."""
    s = Solid('manor_billiard_table', dirt=.4)
    for x in (6, 32, 58):
        for z in (5, 27): _leg(s, x, z, 0, 8.6, f'l{x}{z}'), s.box((x - 3, 5.4, z - 3), (x + 3, 8.8, z + 3), OAK, on=aged(f'k{x}{z}'))
    s.box((1.4, 8.4, 1.4), (62.6, 11.4, 30.6), OAK, on=aged('bed')), s.box((3.4, 11.4, 3.4), (60.6, 12.2, 28.6), 'cloth:#586b58', on={'up': lambda p: (p.fill(BAIZE, np.clip(.56 + (p.cloud(9, 'n', octaves=3) - .5) * .4, 0, 1)), p.lay('#6d6f6b', np.maximum(p.patches(.05, 12, 'slate', edge=.02), p.crack(p.w * .55, p.h * .1, p.h * .8, 70, 'rip', width=2.2, wander=.3, fork=.05)), of='stone'), p.lay('#4c4433', p.patches(.08, 14, 'damp', edge=.12) * .5))})
    for lo, hi in (((0, 0), (64, 3.4)), ((0, 28.6), (64, 32)), ((0, 3.4), (3.4, 28.6)), ((60.6, 3.4), (64, 28.6))): s.box((lo[0], 10.6, lo[1]), (hi[0], 14.2, hi[1]), OAK2, on=aged(f'c{lo}'))
    for x in (2.6, 32, 61.4):
        for z in (2.6, 29.4): s.cyl('y', (x, z), 1.9, 14.1, 14.4, 'rubber', sides=8)
    for x, z, c in ((18, 11, '#b9b3a0'), (24, 20, '#6f3431'), (44, 9, '#b9b3a0')): s.cyl('y', (x, z), 1.0, 12.2, 12.9, f'plastic:{c}', sides=8, r2=1.3), s.cyl('y', (x, z), 1.3, 12.9, 14.0, f'plastic:{c}', sides=8, r2=.6)
    with s.turned(('y', 16, (36, 14.6, 16))): s.cyl('x', (14.7, 17), .4, 20, 57, 'timber:#8a7350', sides=6, r2=.65)
    k.big('manor_billiard_table', (4, 1, 2), s, shape=[(0, 8, 0, 64, 14, 32), (2, 0, 2, 10, 8, 30), (28, 0, 2, 36, 8, 30), (54, 0, 2, 62, 8, 30)])


@makes('manor_cue_rack')
def manor_cue_rack(k):
    s = Solid('manor_cue_rack', ground=False, dirt=.4)
    for y in (3, 27): s.box((0, y, 12.6), (32, y + 2.2, 16), OAK2, on=aged(f'r{y}'))
    s.box((0, 5.2, 15), (32, 27, 16), OAK, on=aged('board')), s.box((0, 34, 14), (32, 44, 16), OAK, on={'north': panelled('score', 1.6)})
    for i, x in enumerate((3, 7.2, 11.4, 15.6, 19.8, 24, 28.2)):
        if i in (2, 5): continue
        with s.turned(('z', 9 if i == 6 else 0, (x, 4, 14))): s.cyl('y', (x, 13.6), .75, 5, 41 if i != 3 else 24, 'timber:#8a7350', sides=6, r2=.4)
    for x in range(4, 30, 3): s.cyl('z', (x, 39), .8, 13.0, 14.1, 'plastic:#8f3f40' if x < 16 else 'plastic:#b9b3a0', sides=6)
    k.big('manor_cue_rack', (2, 3, 1), s, shape=[], hollow=True)


@makes('manor_clock')
def manor_clock(k):
    """A long-case clock three high; it stopped at eight minutes past four."""
    s = Solid('manor_clock', dirt=.4)
    s.box((1, 0, 3), (15, 11, 16), OAK, on={'side': panelled('foot')}), s.box((2.6, 11, 4.6), (13.4, 33, 16), OAK, on={'side': aged('trunk')}), s.box((1, 33, 3), (15, 45, 16), OAK, on={'side': aged('hood')})
    prism(s, 'z', [(0, 45), (0, 46.2), (5, 47.6), (8, 50.4), (11, 47.6), (16, 46.2), (16, 45)], 2.2, 16, OAK2, on=aged('crown'))
    s.box((4.6, 13.4, 4.0), (11.4, 30.6, 4.7), 'timber:#241e19'), s.cyl('z', (8, 17), 1.9, 3.3, 4.1, BRASS, sides=10), s.box((7.7, 18.6, 3.5), (8.3, 30, 4.0), BRASS)
    def face(p):
        c = p.w / 2
        p.fill('#b7ae95', of='enamel'), p.lay('#7d7257', p.patches(.2, 5, 'age', edge=.2) * .5)
        ang, d = np.degrees(np.arctan2(p.x - c, -(p.y - c))) % 360, np.hypot(p.x - c, p.y - c) / c
        p.lay('#2b2823', step(np.abs((ang + 15) % 30 - 15), 4, 2.4) * step(d, .66, .70) * step(d, .92, .88))
        for a, l in ((124, .5), (48, .76)): p.lay('#1f1d1a', p.draw(lambda q, to, a=a, l=l: q.line([to(c, c), to(c + math.sin(math.radians(a)) * c * l, c - math.cos(math.radians(a)) * c * l)], fill=255, width=6)))
    s.box((3, 34, 2.4), (13, 44, 3.1), {'all': BRASS, 'north': 'canvas'}, on={'north': face}, detail=2)
    k.big('manor_clock', (1, 3, 1), s, shape=[(1, 0, 3, 15, 47, 16)])


@makes('manor_banister')
def manor_banister(k):
    """Turned oak along a stair or a landing. {@code variant=1}: it climbs a block, up to the left as one faces its front; 2: some are gone, the rail hangs."""
    def one(v: int):
        s = Solid(f'manor_banister_{v}', along='x', dirt=.4, ground=False)
        up = (lambda x: x) if v == 1 else (lambda x: 0)
        for i, x in enumerate((2, 7.3, 12.6)):
            y = up(x)
            if v == 2 and i: continue
            for y0, y1, r0, r1 in ((.15, 3, .95, .95), (3, 7, .7, 1.05), (7, 11, 1.05, .55), (11, 14.4, .55, .8)): s.cyl('y', (x, 8), r0, y + y0 - (4 if v == 1 and y0 < 1 else 0), y + y1, OAK, sides=6, r2=r1, on=aged(f'b{i}{y0}'))
        if v == 1: prism(s, 'z', [(0, 14), (0, 16.6), (16, 32.6), (16, 30)], 6.4, 9.6, OAK2, on=aged('rail'))
        elif v == 2:
            with s.turned(('z', -13, (0, 14, 8))): s.box((0, 14, 6.4), (11, 16.4, 9.6), OAK2, on=aged('rail'))
        else: s.box((0, 14, 6.4), (16, 16.4, 9.6), OAK2, on=aged('rail'), skip=('west', 'east'))
        if v != 1:
            for side, x in (('west', -.2), ('east', 12.6)):
                with s.only(**{side: False}): s.box((x, 0, 6.0), (x + 3.6, 18.6, 10.0), OAK2, on=panelled('newel' + side, 1), keep=True), s.cyl('y', (x + 1.8, 8), 1.4, 18.6, 21.4, OAK2, sides=8, r2=.8)
        return s
    k.states('manor_banister', {f'variant={v}': one(v) for v in range(3)}, shape=[(0, 0, 6, 16, 16, 10)])
    k.show('manor_banister row', *[(f'manor_banister[facing=north,variant={v}]', x, 0, 0) for x, v in enumerate((0, 0, 2, 0))])


@makes('manor_carpet')
def manor_carpet(k):
    """A figured carpet of any size: its border goes round where it ends. Worn to the thread along the way people went."""
    p = Paint(4, 4, 'manor carpet', wrap=False)
    r, n = p.res, (p.x // p.res + 4 * (p.y // p.res)).astype(int)
    u, w = p.x % r, p.y % r
    far = np.full_like(u, 99.)
    for bit, d in ((1, w), (2, r - u), (4, r - w), (8, u)): far = np.where(n & bit, far, np.minimum(far, d))
    p.fill(CRIMSON, .52)
    a, b = (u - 16) / 16, (w - 16) / 16
    rose = np.hypot(a, b)
    p.lay('#8c7a52', step(np.abs(rose - .34), .07, .03) * .7), p.lay('#4b5348', step(rose, .20, .16) * .8), p.lay('#8c7a52', step(np.abs(np.abs(a) + np.abs(b) - 1.0), .06, .02) * .55)
    p.lay('#3f2527', step(far, 9.2, 8.8)), p.lay('#94815a', step(np.abs(far - 9), .9, .4)), p.lay('#94815a', step(np.abs(far - 3), .8, .4)), p.lay('#8c7a52', step(np.abs(far - 6), 1.2, .6) * ((u + w) % 8 < 4) * .8)
    same = np.tile(noise(r * SS, r * SS, 9 * SS, 'thread', octaves=4), (4, 4))
    p.lift((np.tile(noise(r * SS, r * SS, 1.6 * SS, 'pile', octaves=2), (4, 4)) - .5) * .06), p.lay('#7d705e', step(same, .56, .74) * .55), p.lay(DAMP, step(1 - same, .60, .8) * .35, .5)
    fringe = step(far, 1.0, .6) * ((u + w) % 3 < 1.4)
    p.cut(fringe)
    k.picture('textures/block/manor_carpet.png', p)
    k.json('models/block/manor_carpet.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': False, 'textures': {'particle': at(k, 'manor_carpet'), 'up': at(k, 'manor_carpet')},
                                             'sheets': {'up': 'joined'}, 'elements': [{'from': [0, 0, 0], 'to': [16, .3, 16], 'faces': {'up': {'texture': '#up'}}}]})
    k.state('manor_carpet', {'': 'manor_carpet'}), k.shape('manor_carpet', []), k.json('models/item/manor_carpet.json', {'parent': at(k, 'manor_carpet')})
    k.show('manor_carpet', *[('manor_floor', x, 0, z) for x in range(6) for z in range(5)], *[('manor_carpet[facing=north]', x, 1, z) for x in range(1, 5) for z in range(1, 4)])


# --- The two rooms at the east end ------------------------------------------------------------------------------------


@makes('manor_fusuma')
def manor_fusuma(k):
    """Sliding doors two wide and three high, painted once on gold leaf: pines and cranes, dark now. 0 shut, 1 torn through, 2 one slid open."""
    def painting(half, torn):
        def on(p):
            p.fill(GOLDLEAF, np.clip(.52 + (p.cloud(16, 'leaf', half, octaves=3) - .5) * .5, 0, 1))
            p.lift(-np.maximum(p.every(10.67, .7, 'x', .5), p.every(10.67, .7, 'y', .5)) * .045, flat=True)
            X = lambda x: x - half * p.w
            trunk = [(2, 96), (6, 76), (14, 62), (12, 48), (22, 38), (34, 34), (46, 40)]
            p.lay('#3f372a', p.draw(lambda d, to: [d.line([to(X(a), b), to(X(c), e)], fill=255, width=int((9 - i) * 2.2)) for i, ((a, b), (c, e)) in enumerate(zip(trunk, trunk[1:]))], .3) * .9)
            pads = [(8, 44, 10, 4), (20, 30, 12, 5), (36, 27, 11, 4.4), (48, 35, 9, 4), (27, 48, 8, 3.4)]
            p.lay('#4a5642', p.draw(lambda d, to: [d.ellipse([*to(X(x) - a, y - b), *to(X(x) + a, y + b)], fill=255) for x, y, a, b in pads], .5) * .92)
            for cx, cy, z in ((38, 66, 1.0), (50, 56, .8)):
                body = [(cx - 6 * z, cy), (cx, cy - 2.4 * z), (cx + 7 * z, cy - .6 * z), (cx + 1 * z, cy + 2.2 * z)]
                wing = [(cx - 1 * z, cy - 1.4 * z), (cx + 1 * z, cy - 9 * z), (cx + 6 * z, cy - 7 * z), (cx + 4 * z, cy - .8 * z)]
                p.lay('#c4bfa9', p.draw(lambda d, to, q=(body, wing): [d.polygon([to(X(x), y) for x, y in s_], fill=255) for s_ in q], .2) * .95)
                p.lay('#c4bfa9', p.draw(lambda d, to, c=(cx, cy, z): d.line([to(X(c[0] - 5 * c[2]), c[1]), to(X(c[0] - 11 * c[2]), c[1] - 3 * c[2])], fill=255, width=6))), p.lay('#7a3a34', p.disc(X(cx - 11 * z), cy - 3.2 * z, .9 * z))
            p.lay('#8b7f5e', p.patches(.10, 12, 'rubbed', half, edge=.10) * .5), p.lay('#3f382b', step(p.y + (p.cloud(12, 'low', half, octaves=3) - .5) * 26, 74, 98) * .5)
            if torn:
                hole = p.patches(.16, 13, 'torn', half, edge=.015) * p.box(4, 10, p.w - 4, p.h - 6, 2)
                rim = np.clip(np.maximum(p.shift(hole, .7, .7), p.shift(hole, -.7, -.7)) - hole, 0, 1)
                p.lay('#b7b19a', rim), p.lay('#2a251e', hole, of='wood')
                p.lay('#6a5c45', hole * np.maximum(p.every(8, 1.4, 'x', 4), p.every(12, 1.4, 'y', 6)), of='wood')
        return on
    def one(v: int):
        s = Solid(f'manor_fusuma_{v}', dirt=.3, ground=False)
        s.box((0, 46.4, 4), (32, 48, 12), OAK2, on=aged('head')), s.box((0, 0, 4), (32, .8, 12), OAK2, on=aged('sill'))
        for half in (0, 1):
            x, z = (16 * (1 - half) if v != 2 or half else 1.4), 5.4 if half else 8.0
            s.box((x + .8, 1.6, z + .3), (x + 15.2, 45.6, z + 1.7), 'timber:#8b7a52', on={'north': painting(half, v == 1), 'south': lambda p: p.fill(GOLDLEAF, .5)})
            for lo, hi in (((x, .8), (x + .8, 46.4)), ((x + 15.2, .8), (x + 16, 46.4)), ((x + .8, .8), (x + 15.2, 1.6)), ((x + .8, 45.6), (x + 15.2, 46.4))): s.box((*lo, z), (*hi, z + 2), 'timber:#2f2822', on=aged(f'f{half}{lo}'))
            s.cyl('z', (x + (13.4 if half else 2.6), 22), 1.1, z - .1, z + .4, 'iron', sides=8)
        return s
    k.big('manor_fusuma', (2, 3, 1), None, states={f'variant={v}': one(v) for v in range(3)}, shape={'variant=2': [(0, 0, 5, 18, 48, 11), (0, 46, 4, 32, 48, 12)], '': [(0, 0, 5, 32, 48, 11)]})


@makes('manor_scroll')
def manor_scroll(k):
    """A hanging scroll three high in its alcove: a moon over reeds, the paper brown."""
    s = Solid('manor_scroll', ground=False, dirt=.2, wear=.3)
    def on(p):
        p.fill('#6b6a58', of='cloth'), p.lift((p.cloud(3, 'brocade', octaves=2) - .5) * .10)
        m = p.box(3, 12, p.w - 3, p.h - 14, .3)
        p.lay('#a29678', m, of='paper'), p.lift(m * (p.cloud(10, 'age', octaves=3) - .5) * .12)
        p.lay('#bdb498', p.disc(p.w * .62, p.h * .30, 4.2) * m), p.lay('#6a604a', m * step(p.y, p.h * .56, p.h * .74) * .35)
        p.lay('#3f3a2e', p.draw(lambda d, to: [d.line([to(p.w * (.2 + .055 * i), p.h - 16), to(p.w * (.2 + .055 * i) + (i % 5 - 2) * 1.4, p.h * (.50 + .03 * (i * 7 % 5)))], fill=255, width=3) for i in range(11)]) * m * .9)
        p.lay('#7c3a33', p.box(p.w - 7, p.h - 22, p.w - 5, p.h - 20, .1)), p.lay('#57503d', p.patches(.10, 7, 'fox', edge=.12) * m * .5)
    s.quad([(13.6, 45, 15.4), (13.6, 6, 15.0), (2.4, 6, 15.0), (2.4, 45, 15.4)], 'card', on=on, both=True, detail=1.5)
    s.cyl('x', (5.6, 14.9), .9, 1, 15, OAK, sides=8), s.cyl('x', (45.4, 15.2), .5, 1.6, 14.4, OAK, sides=6), s.tube([(4, 45.6, 15.2), (8, 47.8, 15.4), (12, 45.6, 15.2)], .18, 'cloth:#6b6a58')
    k.big('manor_scroll', (1, 3, 1), s, shape=[], hollow=True)


@makes('manor_altar')
def manor_altar(k):
    """The family's altar, two wide and three high, black lacquer and gold inside; its doors stand open, the photograph is gone from its stand."""
    s, L = Solid('manor_altar', dirt=.3), 'enamel:#2b2624'
    gold = lambda p: (p.fill(GOLDLEAF, np.clip(.62 + (p.cloud(6, 'g', octaves=3) - .5) * .5, 0, 1)), p.lay('#3b2f22', p.patches(.15, 6, 'w', edge=.1) * .7))
    s.box((1, 0, 2), (31, 14, 16), L, on={'north': panelled('low', 1.6)}), s.box((0, 14, 1), (32, 15.4, 16), L), s.box((2, 15.4, 14.6), (30, 44, 16), L, on={'north': gold}), s.box((2, 15.4, 4), (3.4, 44, 14.6), L), s.box((28.6, 15.4, 4), (30, 44, 14.6), L)
    s.box((.6, 44, 2.4), (31.4, 46.4, 16), L), s.box((3, 46.4, 5), (29, 48, 16), L)
    for y, z in ((20, 6), (26, 9)): s.box((3.4, y, z), (28.6, y + 1.2, 14.6), L, on={'north': gold})
    s.box((3.4, 38, 4.4), (28.6, 43.8, 5.2), 'timber:#8b7a52', on={'north': lambda p: (gold(p), p.cut(p.box(4, p.h * .45, p.w - 4, p.h + 2, .2) * step(np.abs(np.sin(p.x * .42)) * p.h * .5 + p.h * .42, p.y + .5, p.y)))})
    s.box((13.4, 27.2, 10), (18.6, 37, 12), L, on={'north': gold}), s.cyl('y', (16, 7.6), 1.6, 21.2, 23.4, BRASS, sides=8, r2=2.0)
    for x in (7, 25): s.cyl('y', (x, 7.6), .9, 21.2, 25.2, BRASS, sides=6, r2=.5), s.cyl('y', (x, 7.6), .4, 25.2, 27, 'plastic:#b9b3a0', sides=6)
    s.box((11, 15.4, 3.4), (21, 16.0, 9), 'cloth:#764a46'), s.cyl('y', (24.6, 6), 1.8, 15.4, 17.6, BRASS, sides=8, r2=2.2)
    for side, x, a in (('l', 2, 1), ('r', 30, -1)):
        with s.turned(('y', 104 * a, (x, 0, 4))): s.box((min(x, x + 14 * a), 15.6, 3.2), (max(x, x + 14 * a), 43.8, 4), L, on={'south': gold, 'north': panelled('door' + side, 1.6)})
    k.big('manor_altar', (2, 3, 1), s, shape=[(0, 0, 1, 32, 48, 16)])


@makes('manor_piano_marks')
def manor_piano_marks(k):
    """Two by two of floor where something heavy stood for eighty years: its outline in the dust, three dents of its castors."""
    p = Paint(2, 2, 'manor piano marks', wrap=False)
    sheer(p)
    out = [(4, 60), (4, 34), (10, 24), (12, 10), (22, 4), (36, 5), (46, 16), (52, 30), (60, 38), (60, 60)]
    inside = p.draw(lambda d, to: d.polygon([to(x, y) for x, y in out], fill=255), 1.2)
    dust = np.clip(step(np.hypot(p.x - 32, p.y - 34) + (p.cloud(9, 'edge', octaves=3) - .5) * 14, 40, 27) - inside, 0, 1)
    p.fill('#8f8873', of='dust'), p.lift((p.cloud(3, 'd', octaves=3) - .5) * .10)
    dents = np.maximum.reduce([p.disc(x, y, 2.0) for x, y in ((9, 55), (55, 55), (24, 12))])
    p.lay('#1f1a16', dents, of='wood')
    p.cut(1 - np.maximum(np.maximum(dust * .62, inside * .10), dents * .9))
    k.picture('textures/block/manor_piano_marks.png', p)
    for n in range(4):
        u, v = (1 - n % 2) * 8, (1 - n // 2) * 8
        k.json(f'models/block/manor_piano_marks/part_{n}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent', 'ambientocclusion': False, 'textures': {'particle': at(k, 'manor_piano_marks'), 'up': at(k, 'manor_piano_marks')},
                                                              'elements': [{'from': [0, 0, 0], 'to': [16, .12, 16], 'faces': {'up': {'texture': '#up', 'uv': [u, v, u + 8, v + 8]}}}]})
    k.state('manor_piano_marks', {f'part={n}': f'manor_piano_marks/part_{n}' for n in range(4)}), k.shape('manor_piano_marks', [])
    k.json('models/item/manor_piano_marks.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': at(k, 'manor_piano_marks')}})
    k.show('manor_piano_marks', *[('manor_floor', x, 0, z) for x in range(-1, 3) for z in range(-1, 3)], *[(f'manor_piano_marks[facing=north,part={a + 2 * b}]', a, 1, b) for a in (0, 1) for b in (0, 1)])
