"""The stops of the last tram: track that lies in shallow water, a platform of concrete cast long ago, a shelter of boards whose green paint comes off,
the iron that holds the wire, and what shines there at midnight.

The track lies as that of the towns does (rails 8.4 from its middle, their heads at 5.4); the platform is a block high, as the tram's floor is; the wire hangs
at {@code WIRE} over the track, which is where the tram's pantograph ends (tram.py, CONTACT)."""
from __future__ import annotations

import math

import numpy as np

from ..marks import bolt, bolts, frame, seam
from ..materials import GRIME, RUST, tone
from ..surface import Paint, step
from . import makes
from .barriers import prism
from .medical import Solid
from .power import ring
from .retail import looks
from .vehicles import rust, words

WIRE = 75.2 - 64                                                        # in the fifth block over the track
GREEN, GREYED, IRON, TIN = '#66735d', 'timber:#77705f', '#6f6a62', '#7f7a6e'
MOSSY = '#5f6b44'


# --- The track in the water ---------------------------------------------------------------------------------------------------


@makes('rail_track_water')
def rail_track_water(k):
    """Track whose bed the water has covered: the sleepers still look out of it, green where it laps at them. It stands over a block of water."""
    s = Solid('rail_track_water', along='z', ground=False)
    def wet(p):
        p.lay(MOSSY, step(p.cloud(7, 'green', octaves=4), .55, .62) * .7, of='moss'), p.lay('#4a4034', p.patches(.3, 8, 'rot', edge=.3) * .5)
        for u in (p.w * .245, p.w * .755):
            p.lay(RUST, p.box(u - 5, -1, u + 5, p.h + 1, 2.5) * .5, .4)
            for dx in (-3, 3): bolt(p, u + dx, p.h / 2, .8, 'dark')
    side = lambda p: p.lay(MOSSY, step(p.y, p.h * .35, p.h * .6) * .8, of='moss')
    for z, off in ((4, .5), (12, -.8)):
        s.box((6.4 + off, -3.2, z - 1.9), (41.6 + off, 2.6, z + 1.9), 'timber:#62564a', on={'up': wet, 'side': side}, skip=('down',), loose=True)
    for x in (15.6, 32.4):
        s.box((x - 1.5, 2.7, 0), (x + 1.5, 3.2, 16), 'browned', only=('up', 'west', 'east'))
        s.box((x - .35, 3.2, 0), (x + .35, 4.4, 16), 'browned', only=('west', 'east'), on=lambda p: p.lift(-.06))
        s.box((x - .85, 4.4, 0), (x + .85, 5.4, 16), {'up': 'steel', 'side': 'browned', 'down': 'browned'}, only=('up', 'west', 'east', 'down'), on={'up': lambda p: (p.lay('#5d4a40', .5 + .3 * p.patches(.5, 9, 'r', edge=.4)), p.lift(p.box(.9, -9, p.w - .9, p.h + 9, .8) * .13))})
        for face, z in (('north', 0), ('south', 16)):
            with s.only(**{face: False}): s.box((x - .85, 2.7, z - .01 if z == 0 else z - .02), (x + .85, 5.4, z + .02 if z == 0 else z + .01), 'browned', only=(face,))
    with s.only(every=('z', 6, 2)):
        for x in (15.6, 32.4): s.box((x - .8, 3.2, 4.6), (x + .8, 4.3, 11.4), 'iron', only=('west', 'east'), on=lambda p: [bolt(p, u, p.h / 2, .7) for u in (2, 5, 9, 12)])
    k.big('rail_track_water', (3, 1, 1), s, shape=[(6, 0, 0, 42, 3, 16)])
    k.show('rail_track_water five', *[(f'rail_track_water[facing=north,part={x}]', x, 0, z) for x in range(3) for z in range(5)])


# --- The platform ----------------------------------------------------------------------------------------------------------------


def _edge(variant: int):
    """One block of the edge, its front to the track (north): a slab laid on a wall, a white line along it that many feet have worn."""
    s = Solid(f'platform_edge_{variant}', along='x', dirt=.9)
    def top(p):
        y = p.y / 2                                                     # back from the track, in sixteenths
        line = step(y, 4.6, 4.8) * step(y, 7.6, 7.4)
        p.lay('#bdb7a2', line * (1 - step(p.cloud(8, 'trod', octaves=5), .5, .56) * .85) * .9, of='paint')
        p.lift(-step(np.abs(y - 9.6), .35, .15) * .12)
        p.lay(MOSSY, step(y + (p.cloud(6, 'moss', octaves=4) - .5) * 5, 1.6, .2) * .55 + step(np.abs(y - 9.6) + (p.cloud(5, 'joint', octaves=4) - .5) * 4, .9, .2) * .6, of='moss')
        p.lay('#59564c', p.patches(.14, 11, 'damp', edge=.3) * .35)
    def face(p):
        p.lay(MOSSY, step(p.y, 2.5, 0) * .5, of='moss')
        p.lay('#5b594e', p.runs('down', count=3, top=0, length=(8, 24), width=(1, 4)) * .45)
        p.lay('#4f5138', step(p.y + (p.cloud(7, 'tide', octaves=4) - .5) * 9, p.h - 9, p.h - 3) * .75, of='moss')
        if variant == 1:
            c = p.crack(p.w * .55, 0, 26, 95, 'split', width=.7, wander=.35, fork=.2); p.lift(-c * .24); p.lay(MOSSY, c * .4)
    lip = lambda p: (p.lift(-step(p.y, p.h - 1.4, p.h) * .1), p.lay('#a39d8b', p.patches(.35, 5, 'knock', edge=.1) * step(p.y, 2, 0) * .6))
    s.box((0, 0, 2.4), (16, 12.6, 16), 'concrete', on={'north': face}, skip=('west', 'east', 'up', 'down', 'south'))
    if variant == 2:                                                    # a corner has broken out of the slab, and grass has come up there
        prism(s, 'y', [(0, .6), (8.6, .6), (10.2, 2.6), (12.4, 3.4), (13.4, 5.6), (16, 6.2), (16, 16), (0, 16)], 12.6, 16, 'concrete', skip=(5, 6, 7, 8), on={9: lambda p: p.lay('#5b594e', p.patches(.2, 9, 'd', edge=.3) * .3), **{i: (lambda p: p.lift(-.12)) for i in (1, 2, 3, 4)}})
        s.box((8.4, 12.4, 2.4), (16, 12.9, 8), 'soil', only=('up',), hollow=True)
        from .street import _tuft
        _tuft(s, 13.2, 4.6, 7.5, 5, 30, 12.9, 'edge a', .25, 12)
    else:
        s.box((0, 12.6, .6), (16, 16, 16), 'concrete', on={'up': top, 'north': lip}, skip=('west', 'east', 'south'))
        with s.only(every=('x', 3)):
            s.box((-.02, 12.5, .5), (.3, 16.02, 16), 'flat:#4f4e45', only=('up', 'north'), hollow=True)
    with s.only(down=False):                                            # where it stands in water, its foot: a block further down
        s.box((0, -16, 2.4), (16, 0, 16), 'concrete', only=('north',), on=lambda p: p.lay('#4f5138', np.full_like(p.x, .8), of='moss'))
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            a, b = (0, .05) if x == 0 else (15.95, 16)
            s.box((a, 0, 2.4), (b, 12.6, 16), 'concrete', only=(side,), on=lambda p: p.lay('#4f5138', step(p.y + (p.cloud(7, 'tide', octaves=4) - .5) * 9, p.h - 9, p.h - 3) * .7, of='moss'))
            s.box((a, 12.6, .6 if variant != 2 or x == 0 else 6.2), (b, 16, 16), 'concrete', only=(side,))
    with s.only(south=False): s.box((0, 0, 15.95), (16, 16, 16), 'concrete', only=('south',))
    with s.only(down=False): s.box((0, 0, 2.4), (16, .05, 16), 'concrete', only=('down',))
    return s


@makes('platform_edge')
def platform_edge(k):
    """The edge of a platform, cast sixty years ago; what lies behind it is weathered_concrete. Now and then it is cracked, or a corner has gone."""
    looks(k, 'platform_edge', {'': [_edge(0), (_edge(3), 4), (_edge(1), 2), _edge(2)]})
    k.shape('platform_edge', [(0, 0, 1, 16, 16, 16)])
    k.show('platform_edge row', *[('platform_edge[facing=north]', x, 0, 0) for x in range(7)], *[('weathered_concrete', x, 0, z) for x in range(7) for z in (1, 2)])


# --- The shelter -------------------------------------------------------------------------------------------------------------------


def peeled(key: str, much: float = .34, upright: bool = True, colour: str = GREEN):
    """Green oil paint over grey boards: off in long flakes, along the grain."""
    def on(p: Paint):
        gone = step(p.cloud(7, 'flake', key, octaves=5, stretch=2.6 if upright else .38) + step(p.y, p.h * .6, p.h) * .1, 1 - much, 1.03 - much)
        grain = p.cloud(2.4, 'g', key, octaves=2, stretch=7 if upright else .14)
        p.lay(tone(colour), 1 - gone, np.clip(.5 + (p.cloud(20, 'sun', key, octaves=2) - .5) * .4 + (grain - .5) * .15, 0, 1), of='paint')
        p.lift(-np.clip(gone - p.shift(gone, .6, .9), 0, 1) * .1)
    return on


def _boards(s, lo, hi, key: str, face: str, each: float = 4, much: float = .34, back: bool = True) -> None:
    """A wall of upright boards, {@code each} wide, painted on both sides."""
    def on(p):
        peeled(key, much)(p)
        for a in np.arange(each * 2, p.w - 1, each * 2): p.lift(-p.box(a - .5, -9, a + .5, p.h + 9, .1) * .26)
        p.lay('#4d4a3c', step(p.y + (p.cloud(8, 'foot', key, octaves=4) - .5) * 10, p.h - 9, p.h) * .6, of='soil')
    faces = ('north', 'south') if face in ('north', 'south') else ('west', 'east')
    s.box(lo, hi, GREYED, on={f: on for f in faces})


def _paper(s, pts, paper: str, paint, detail: float = 3) -> None:
    def on(p):
        p.fill(tone(paper), .52).be('paper'), p.lift((p.cloud(10, 'foxed', octaves=3) - .5) * .09)
        p.lay('#8a7350', step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) + (p.cloud(9, 'edge', octaves=3) - .5) * 14, 6, 0) * .45)
        paint(p)
    s.quad(pts, 'paper', on=on, detail=detail, name=f'paper {pts[0]}')


def _timetable(p) -> None:
    """All that left from here has been rubbed out, hour by hour, but for one."""
    w, h, ink = p.w, p.h, '#3a3a38'
    words(p, '時刻表', w * .5, h * .075, h * .085, ink, False, worn=.1, strength=.9, gap=3)
    p.lay('#7c3f37', p.box(w * .05, h * .135, w * .95, h * .15, .2))
    for i in range(15):
        y = h * (.195 + .0485 * i)
        p.lay('#8b8571', p.box(w * .05, y + h * .022, w * .95, y + h * .026, .2) * .6)
        words(p, str(5 + i), w * .12, y, h * .034, ink, False, worn=.25, strength=.75)
        for j in range(4):                                              # smears where minutes were
            p.lay('#8f8a78', p.disc(w * (.3 + .17 * j), y, h * .016, h * .011) * p.cloud(4, 'rub', i, j, octaves=3) * .9)
    y = h * .945
    p.lay('#c9c09e', p.box(w * .05, y - h * .032, w * .95, y + h * .036, .4) * .8, of='paper')
    words(p, '0', w * .13, y, h * .062, '#7c2f2b', False, worn=0, strength=1), words(p, '00', w * .36, y, h * .062, '#7c2f2b', False, worn=0, strength=1, gap=1)
    words(p, '終', w * .66, y, h * .05, '#7c2f2b', False, worn=.05, strength=.95)


def _shelter(lit: bool):
    s = Solid('tram_shelter', ground=True, dirt=.9)
    post, roof = GREYED, lambda z: 51 - (z + 6) * .19                     # its underside falls to the back
    for x in (3, 74):
        for z in (3, 42): s.box((x, 0, z), (x + 3, roof(z + 1.5) - .1, z + 3), post, on={'side': peeled(('post', x, z), .4)}, loose=True)
    s.box((38.6, 0, 42.1), (41.4, roof(44) - .1, 44.9), post, on={'side': peeled('mid', .4)}, loose=True)
    # The back: boards, panes over them, a rail between; a pane is gone and boarded over.
    for a, b in ((6, 38.6), (41.4, 74)):
        _boards(s, (a, 2, 42.8), (b, 17, 44.2), ('back', a), 'north')
        s.box((a, 17, 42.2), (b, 19, 44.8), post, on={'side': peeled(('sill', a), .5, False)}, loose=True), s.box((a, 34, 42.4), (b, 36, 44.6), post, on={'side': peeled(('head', a), .4, False)}, loose=True)
        m = (a + b) / 2
        s.box((m - .8, 19, 42.8), (m + .8, 34, 44.2), post, on={'side': peeled(('bar', a), .4)}, loose=True)
        for i, (x0, x1) in enumerate(((a, m - .8), (m + .8, b))):
            if (a, i) == (41.4, 1):
                s.box((x0, 19, 43), (x1, 34, 44), 'ply', on=lambda p: (bolts(p, 2, 9, .7, '#5d4b3a'), p.lay('#5b5546', p.runs('wet', count=3, top=0, length=(8, 26), width=(2, 5)) * .4))); continue
            s.quad([(x1, 34, 43.5), (x1, 19, 43.5), (x0, 19, 43.5), (x0, 34, 43.5)], 'glass', on=_dusty((a, i)), both=True, shade=False, name=f'pane {a} {i}')
    for way, x in ((-1, 3.8), (1, 74.8)):                               # its sides come half as far forward
        _boards(s, (x, 2, 19), (x + 1.4, 17, 42), ('side', x), 'west')
        s.box((x - .6, 17, 19), (x + 2, 19, 42), post, on={'side': peeled(('sill', x), .5, False)}, loose=True), s.box((x - .4, 0, 17), (x + 1.8, 36, 19), post, on={'side': peeled(('stile', x), .4)}, loose=True), s.box((x - .4, 34, 19), (x + 1.8, 36, 42), post, on={'side': peeled(('top', x), .4, False)}, loose=True)
        s.quad([(x + .7, 34, 19), (x + .7, 19, 19), (x + .7, 19, 42), (x + .7, 34, 42)], 'glass', on=_dusty(('s', way), 'crazed' if way > 0 else ''), both=True, shade=False, name=f'side {x}')
    # What bears the roof.
    for z in (3.2, 42.3): s.box((-2, roof(z + 1.3) - 3.2, z), (82, roof(z + 1.3) - .3, z + 2.4), post, on={'side': peeled(('plate', z), .42, False)}, loose=True)
    for x in (1.2, 20.6, 38.9, 57.2, 76.6): prism(s, 'x', [(-5, roof(-5) - 2.4), (49.6, roof(49.6) - 2.2), (49.6, roof(49.6) - .05), (-5, roof(-5) - .05)], x, x + 2.2, post)
    for x, o in ((6, 1), (74, -1)): s.tube([(x, 34, 4.5), (x + o * 9, roof(4.5) - 3.4, 4.5)], 1.1, post, sides=4)
    for x in (4.5, 75.5): s.tube([(x, 36, 6), (x, roof(14) - 2.4, 14)], 1.1, post, sides=4)
    def tin(p):
        p.fill(tone(TIN), .5).be('zinc'), p.lift((p.cloud(30, 'broad', octaves=3) - .5) * .06)
        p.lift(p.every(5, 2.5, 'x') * .1)
        rust(p, np.maximum(p.patches(.3, 22, 'rusty', edge=.3) * .9, step(p.y, p.h - 8, p.h) * .8), 'tin', .6)
        for a in range(54, int(p.w), 54): p.lift(-p.box(a, -9, a + 1, p.h + 9, .2) * .2)
        p.lay(MOSSY, step(p.cloud(9, 'moss', octaves=4) + step(p.y, 20, 0) * .12, .74, .8) * .8, of='moss')
        p.lay('#c79aa2', step(p.cloud(1.7, 'petal', octaves=1), .955, .96) * p.patches(.4, 26, 'lie', edge=.3) * .9, of='leaf')
    prism(s, 'x', [(-6, roof(-6)), (50.6, roof(50.6)), (50.6, roof(50.6) + 1.1), (-6, roof(-6) + 1.1)], -3.4, 83.4, 'zinc', on={2: tin, 0: lambda p: (p.fill(tone('#5e5648'), .5).be('wood'), p.lift(-p.every(12, 1, 'y') * .12), p.lift((p.cloud(5, 'u', octaves=3) - .5) * .08))}, detail=.7)
    s.box((-3.8, roof(-6) - 3.4, -6.9), (83.8, roof(-6) + 1.5, -5.9), GREYED, on={'north': peeled('fascia', .46, False), 'south': peeled('fascia in', .5, False)}, loose=True)
    # A gutter at the back, and its pipe.
    s.tube([(-3, roof(50.6) - .6, 51.6), (83, roof(50.6) - 1.4, 51.6)], 1.1, 'rust_old', sides=6), s.tube([(79.6, roof(50.6) - 1.6, 51.4), (79.6, 34, 46.6), (79.6, 1, 46.6), (80.6, .6, 48.8)], .9, 'rust_old', sides=6)
    # The bench: slats gone grey where people sat.
    for x in (12, 39, 66): s.box((x, 0, 31.5), (x + 2.2, 7, 33.6), post), s.box((x, 0, 39.4), (x + 2.2, 7, 41.5), post), s.box((x + .3, 5.2, 33.6), (x + 1.9, 6.9, 39.4), post, skip=('north', 'south'))
    for i in range(4): s.box((8, 7, 31 + i * 2.8), (72, 8.2, 33.3 + i * 2.8), 'timber_up:#7d705c', loose=True, on={'up': lambda p, i=i: p.lay('#a3957c', step(p.cloud(14, 'sat', i, octaves=3, stretch=.3), .5, .62) * .5, of='wood')})
    for i in range(2): s.box((8, 12.4 + i * 3.4, 41.6), (72, 15.2 + i * 3.4, 42.4), 'timber_up:#7d705c', loose=True)
    # On the walls: when it goes, where it went, whom somebody looks for.
    _paper(s, [(33.4, 37.0, 42.1), (33.4, 20.4, 42.1), (22.4, 20.4, 42.1), (22.4, 37.0, 42.1)], '#c2b997', _timetable)
    s.box((21.6, 19.8, 42.2), (34.2, 37.6, 42.9), 'timber:#5d4a3a', loose=True)
    def route(p):
        p.lay('#5d6f74', step(np.abs(p.y - p.h * .46), 1.5, .8) * step(p.x, p.w * .06, p.w * .08) * step(p.x, p.w * .94, p.w * .92))
        names = ('汐見', '裏町', '水鏡', '漁火', '', '')
        for i, n in enumerate(names):
            x = p.w * (.1 + .16 * i)
            p.lay('#3a3a38', p.disc(x, p.h * .46, 3)), p.lay('#c9c2a8', p.disc(x, p.h * .46, 1.7))
            if n: [words(p, c, x, p.h * (.62 + .17 * j), 7.6, '#3a3a38', False, worn=.12, strength=.9) for j, c in enumerate(n)]
            else: p.lay('#8f8a78', p.disc(x, p.h * .7, 4, 8) * p.cloud(4, 'rub', i, octaves=3))
        words(p, '電車路線図', p.w * .5, p.h * .17, 9, '#7c3f37', False, worn=.1, strength=.9, gap=1)
    _paper(s, [(62, 33, 42.9), (62, 22.6, 42.9), (44, 22.6, 42.9), (44, 33, 42.9)], '#b9b59e', route)
    def seek(p):
        words(p, '尋ね人', p.w * .5, p.h * .13, 11, '#7c2f2b', False, worn=.05, strength=.95, gap=1)
        p.lay('#8a8474', p.box(p.w * .24, p.h * .27, p.w * .76, p.h * .66, .4)), p.lay('#4f4a42', p.disc(p.w * .5, p.h * .42, p.w * .12) + p.disc(p.w * .5, p.h * .62, p.w * .2, p.h * .07), of='paper')
        for i in range(4): p.lay('#5a564b', p.box(p.w * .14, p.h * (.73 + .06 * i), p.w * (.86 - .2 * (i == 3)), p.h * (.745 + .06 * i), .2) * .7)
    _paper(s, [(5.3, 31.6, 28), (5.3, 22, 28), (5.3, 22, 35), (5.3, 31.6, 35)], '#c2b99d', seek)
    # A fluorescent tube in a tin tray, its ends gone dark.
    y = roof(25) - 4.6
    for x in (30, 50): s.box((x - .6, y + 1.4, 24.2), (x + .6, roof(25) - .2, 25.4), 'rust_old', skip=('up', 'down'))
    s.box((27, y, 23.2), (53, y + 1.4, 26.4), 'enamel:#b9b6a6', on={'side': lambda p: rust(p, step(np.minimum(p.x, p.w - p.x), 5, 0) * .8, 'tray', .5)})
    for x in (28, 51): s.box((x, y - 2.2, 24), (x + 1, y, 25.6), 'plastic:#a9a595', skip=('up',))
    s.cyl('x', (y - 1.4, 24.8), .8, 29, 51, 'glow:#eef0dc' if lit else 'plastic:#bfc0b2', sides=6, caps=(False, False), lit=15 if lit else 0, on=lambda p: p.lay('#7d6a52', step(np.minimum(p.x, p.w - p.x), 4, 1) * .7))
    return s


@makes('tram_shelter')
def tram_shelter(k):
    """Where one waits: three walls of boards under a roof of tin, glass over them, a bench along the back; the timetable, of which one line is left; a tube that is lit, or not."""
    from ..solid import together
    dark, lit = _shelter(False), _shelter(True)
    together(dark, lit)
    boxes = [(3, 0, 42, 77, 36, 45), (3, 0, 17, 6, 36, 42), (74, 0, 17, 77, 36, 42), (3, 0, 3, 6, 46, 6), (74, 0, 3, 77, 46, 6), (8, 0, 31, 72, 8, 42), (0, 46, 0, 80, 52, 16), (0, 43, 16, 80, 49, 32), (0, 40, 32, 80, 46, 48)]
    k.big('tram_shelter', (5, 4, 3), None, states={'lit=false': dark, 'lit=true': lit}, hollow=True, shape=boxes, texture='tram_shelter')
    k.show('tram_shelter', *[(f'tram_shelter[facing=north,lit=true,part={n}]', n % 5, n // 5 % 4, n // 20) for n in range(60)])


def _dusty(key, state: str = ''):
    def on(p):
        u, v = np.minimum(p.x, p.w - p.x), p.h - p.y
        n = p.cloud(7, 'dust', key, octaves=4)
        dirt = step(np.clip(1 - u / 12, 0, 1) * np.clip(1 - v / 16, 0, 1) * 1.3 + np.clip(1 - v / 7, 0, 1) * .6 + np.clip(1 - p.y / 5, 0, 1) * .4 + n * .6 - .45, .5, .54)
        d = np.floor(p.x) + np.floor(p.y) - np.floor(p.w * .6)
        keep = np.maximum(dirt, ((d >= 0) & (d < 1) & (p.y > 3) & (p.y < p.h * .6)) | ((d == 4) & (p.y > 3) & (p.y < p.h * .4)))
        p.fill('#aeb5a6', of='glass'), p.lay('#948f78', dirt, of='glass')
        if state == 'crazed':
            c = np.maximum.reduce([p.crack(p.w * .4, p.h * .45, 30, a, 'c', key, a, width=.6, wander=.16, fork=.1) for a in (20, 85, 140, 200, 265, 320)])
            p.lay('#cdd2c4', c, of='glass'), keep.__setitem__(c > .4, 1)
        p.cut(keep < .5)
    return on


# --- What shines ---------------------------------------------------------------------------------------------------------------


def _shaft(s, key) -> None:
    s.cyl('y', (8, 8), 1.35, 0, 16, 'enamel:#59655a', sides=8, caps=(False, False), name='shaft', on=lambda p: rust(p, p.patches(.2, 12, key, edge=.3) * .7, str(key), .5))


@makes('platform_lamp')
def platform_lamp(k):
    """A lamp on a bent pipe, its shade of enamelled iron: a length of its post, and its head."""
    s = Solid('platform_lamp_post', along='y', ground=False)
    _shaft(s, 'post')
    with s.only(down=False):
        s.cyl('y', (8, 8), 2.5, 0, 5, 'enamel:#59655a', sides=8, r2=1.9, caps=(False, True), name='foot', on=lambda p: rust(p, step(p.y, p.h * .4, p.h), 'foot', .7)), s.cyl('y', (8, 8), 3.6, 0, .8, 'browned', sides=8, name='plate')
    with s.only(every=('y', 3, 1)): s.cyl('y', (8, 8), 1.75, 7.2, 8.8, 'browned', sides=8, name='band')
    k.prop('platform_lamp_post', s, shape=[(6, 0, 6, 10, 16, 10)])
    out = {}
    for lit in (False, True):
        s = Solid('platform_lamp', ground=False)
        s.cyl('y', (8, 8), 1.35, 0, 6, 'enamel:#59655a', sides=8, caps=(False, False)), s.cyl('y', (8, 8), 1.9, 5, 6.4, 'browned', sides=8)
        arc = [(8, 6, 8), (8, 11.6, 7.4), (8, 14.4, 4.8), (8, 15.0, 1.2), (8, 13.6, -2.2), (8, 11.6, -3.4)]
        s.tube(arc, .85, 'enamel:#59655a', sides=6), s.tube([(8, 7, 7), (8, 9.4, 3.4), (8, 13.6, 1.4)], .36, 'browned', sides=4)
        s.cyl('y', (8, -3.4), 1.3, 9.6, 11.8, 'browned', sides=8)
        s.cyl('y', (8, -3.4), 5.4, 7.2, 9.8, 'enamel:#5f6f66', sides=12, r2=1.5, caps=(False, True), on=lambda p: rust(p, step(p.y, p.h - 3, p.h) * .8, 'shade', .5))
        s.cyl('y', (8, -3.4), 5.3, 7.1, 7.3, 'glow:#e8c98c' if lit else 'enamel:#b5b2a2', sides=12, caps=(True, False), lit=11 if lit else 0, hollow=True)
        s.cyl('y', (8, -3.4), 1.2, 5.2, 7.2, 'glow:#fff0c8' if lit else 'plastic:#b5b09a', sides=8, r2=1.7, caps=(True, False), lit=15 if lit else 0)
        out[f'lit={str(lit).lower()}'] = s
    k.states('platform_lamp', out, shape=[(6, 0, 6, 10, 9, 10), (3, 5, -8, 13, 15, 8)])
    k.show('platform_lamp three', *[('platform_lamp_post[facing=north]', 0, y, 0) for y in range(3)], ('platform_lamp[facing=north,lit=true]', 0, 3, 0))


# --- Where one is ------------------------------------------------------------------------------------------------------------------

NAMES = (('みかがみ', '水鏡'), ('いさりび', '漁火'), ('うらまち', '裏町'), ('きさらぎ', '如月'), ('やみ', '闇'), ('かたす', '片す'), ('', ''))


@makes('tram_stop_board')
def tram_stop_board(k):
    """The name of the stop, hung in a frame of pipe. 0 to 2 are in the world; 3 to 5 are not; of 6 nothing is left. Where the next ones were called is scratched out."""
    def board(v):
        s = Solid(f'tram_stop_board_{v}')
        pipe = 'enamel:#8a857a'
        old = lambda p: rust(p, p.patches(.4, 10, 'pipe', edge=.3) * .9, 'pipe', .6)
        for x in (4.4, 27.6): s.cyl('y', (x, 8), 1.0, 0, 28.4, pipe, sides=6, caps=(True, False), on=old), s.cyl('y', (x, 8), 2.3, 0, .8, 'browned', sides=8)
        s.tube([(4.4, 28.2, 8), (5.0, 30.2, 8), (7, 31, 8), (25, 31, 8), (27, 30.2, 8), (27.6, 28.2, 8)], 1.0, pipe, sides=6)
        for x in (10, 22): s.tube([(x, 31, 8), (x, 28.2, 8)], .34, 'rust_old', sides=4)
        kana, kanji = NAMES[v]
        ink = '#4b3a34'
        def face(p):
            m = p.w / 2
            if kana:
                words(p, kana, m, p.h * .31, 24 if len(kana) < 4 else 19, ink, False, worn=.14, strength=.95, gap=2 if len(kana) < 4 else .6)
                words(p, kanji, m, p.h * .57, 11, ink, False, worn=.16, strength=.9, gap=2)
            p.lay('#8e4a40', p.box(5, p.h * .71, p.w - 5, p.h * .74, .2) * (1 - p.patches(.2, 6, 'l', edge=.1) * .8))
            for a, o in ((6, 1), (p.w - 6, -1)):
                for i in range(5): p.lay('#8e4a40', p.box(a + o * i - .6, p.h * .725 - i * .8, a + o * i + .6, p.h * .725 + i * .8, .2))
            for a in (.24, .76):                                        # somebody took a nail to them
                p.lay('#8a7d66', p.disc(p.w * a, p.h * .87, 11, 4) * p.cloud(3, 'rub', a, octaves=3) * 1.1)
                for i in range(5): p.lift(-p.crack(p.w * a - 10, p.h * (.83 + .02 * i), 20, 4 * (i % 3) - 4, 'nail', a, i, width=.5, wander=.1, fork=0) * .3)
            much = .7 + .5 * (v == 6)
            rust(p, np.maximum.reduce([step(np.minimum(p.x, p.w - p.x), 6, 0), step(np.minimum(p.y, p.h - p.y), 5, 0), p.patches(.1 + .4 * (v == 6), 12, 'eat', v, edge=.2)]) * much, f'board{v}', .6)
            p.lay('#6d4a38', p.runs('b', v, count=6, top=0, length=(6, 30), width=(1, 3)) * .5)
        s.box((6.6, 11, 7.3), (25.4, 28.4, 8.7), 'enamel:#cbc4ac', on={'north': face, 'south': face}, detail=2)
        return s
    k.big('tram_stop_board', (2, 2, 1), None, states={f'variant={v}': board(v) for v in range(len(NAMES))}, shape=[(3, 0, 6, 29, 32, 10)])


# --- The wire, and what holds it ------------------------------------------------------------------------------------------------------

SPAN = 16                                                               # blocks from one mast to the next
MESSENGER = (20.0, 27.0)                                                # how high the wire that bears the other hangs: in the middle between two, at a mast


def _irony(key, much: float = .5):
    return lambda p: (p.lift((p.cloud(12, 'paint', key, octaves=3) - .5) * .05), rust(p, p.patches(.4, 13, key, edge=.35) * much + step(p.y, p.h - 2, p.h) * .3, str(key), .55))


@makes('catenary_post')
def catenary_post(k):
    """A length of a mast of riveted iron pipe."""
    s = Solid('catenary_post', along='y', ground=False)
    s.cyl('y', (8, 8), 2.8, 0, 16, f'paint:{IRON}', sides=10, caps=(False, False), name='shaft', on=_irony('mast'))
    with s.only(every=('y', 2, 1)): s.cyl('y', (8, 8), 3.25, 6.6, 9.4, 'browned', sides=10, name='band', on=lambda p: bolts(p, 2, 4, .6))
    with s.only(down=False): s.cyl('y', (8, 8), 5.4, 0, 1.4, 'concrete', sides=8, name='foot'), s.cyl('y', (8, 8), 3.9, 1.4, 3.4, 'browned', sides=10, name='shoe')
    with s.only(up=False): s.cyl('y', (8, 8), 3.2, 16, 17.2, 'browned', sides=10, r2=1.2, name='cap')
    k.prop('catenary_post', s, shape=[(5, 0, 5, 11, 16, 11)])


@makes('catenary_beam')
def catenary_beam(k):
    """A block of the lattice that reaches from mast to mast, across the track."""
    s = Solid('catenary_beam', along='x', ground=False)
    paint = f'paint:{IRON}'
    for y in (1.6, 12.8):
        for z in (6.2, 8.8): s.box((0, y, z), (16, y + 1.6, z + 1.0), paint, skip=('west', 'east'), on={'side': _irony(('bar', y)), 'up': lambda p: p.lay('#6d5b46', p.patches(.4, 8, 'dust', edge=.3) * .6)})
        s.box((6.4, y + .2, 7.2), (9.6, y + 1.4, 8.8), 'browned', skip=('north', 'south'))
    for n, (a, b) in enumerate((((.6, 3), (15.4, 13)), ((.6, 13), (15.4, 3)))):
        with s.only(every=('x', 2, n)): s.tube([(a[0], a[1], 7.9 + .2 * n), (b[0], b[1], 7.9 + .2 * n)], .8, paint, sides=4)
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            a, b = (0, 1.4) if x == 0 else (14.6, 16)
            s.box((a, .8, 5.6), (b, 15.2, 10.4), 'browned', on={'side': lambda p: bolts(p, 2, 6, .7)}, loose=True)
            o = -1 if x == 0 else 1
            s.tube([(x + o * 4.6, -9, 8 + o * .1), (x - o * 9, 1.6, 8 + o * .1)], .9, paint, sides=4)      # a strut from the mast beside it
    k.prop('catenary_beam', s, shape=[(0, 1, 6, 16, 15, 10)])


@makes('catenary_hanger')
def catenary_hanger(k):
    """Under the beam, over the middle of the track: bells of brown china, and the arm that keeps the wire where it is to be."""
    s = Solid('catenary_hanger', ground=False)
    s.box((6.6, 15.6, 6), (9.4, 17.6, 10), 'browned')
    s.cyl('y', (8, 8), .5, 11, 16, 'rust_old', sides=6)
    for i in range(3): s.cyl('y', (8, 8), 1.9, 12.6 - i * 1.3, 13.6 - i * 1.3, 'plastic:#6d4433', sides=8, r2=.8)
    s.tube([(8, 10.8, 8), (8, MESSENGER[1] - 16, 8)], .4, 'rust_old', sides=4)
    s.tube([(13.8, 17.6, 8), (13.8, 2.4, 8)], .5, 'rust_old', sides=4), s.cyl('x', (2.4, 8), 1.2, 11.2, 13.4, 'plastic:#6d4433', sides=8), s.tube([(13.4, 2.4, 8), (4.4, 2.0, 8), (4.0, .4, 8), (8, WIRE - 15.7, 8)], .32, 'rust_old', sides=4)
    k.prop('catenary_hanger', s, shape=[])


def _sags(t: float) -> float:
    low, high = MESSENGER
    return low + (high - low) * (2 * t - 1) ** 2


@makes('contact_wire')
def contact_wire(k):
    """A block of the wire over the track, and of the one that bears it. {@code at}: how many blocks it lies past the last mast, of {@code SPAN}."""
    states = {}
    for n in range(SPAN):
        s = Solid('contact_wire', ground=False)
        s.tube([(8, WIRE, 0), (8, WIRE, 16)], .3, 'rubber', sides=4, ends=False)
        cut = [0, 8, 16] if n == 0 else [0, 16]
        h = lambda z: _sags((((n * 16 + z - 8) / 16) % SPAN) / SPAN)
        s.tube([(8, h(z), z) for z in cut], .24, 'rubber', sides=3, ends=False)
        if n % 4 == 2: s.tube([(8, h(8), 8), (8, WIRE, 8)], .17, 'rubber', sides=3, ends=False)
        states[f'at={n}'] = s
    k.states('contact_wire', states, shape=[])
    k.show('contact_wire span', *[(f'contact_wire[facing=north,at={z % SPAN}]', 0, 0, z) for z in range(SPAN + 1)])


# --- What falls on it -----------------------------------------------------------------------------------------------------------------


def _petals(seed: int, floats: bool):
    s = Solid(f'fallen_petals_{seed}', ground=False, dirt=0, wear=0)
    r = np.random.default_rng([77, seed, floats])
    drift = r.uniform(0, 32, (3, 2))
    spots = [(float(x), float(y), float(a), int(c)) for x, y, a, c in zip(r.uniform(1, 31, 90), r.uniform(1, 31, 90), r.uniform(0, 3.14, 90), r.integers(0, 4, 90)) if np.hypot(*(drift - (x, y)).T).min() < r.uniform(5, 15 if not floats else 11)]
    def on(p):
        keep = np.zeros_like(p.x)
        k_ = p.w / 32
        for x, y, a, c in spots:
            u, v = (p.x / k_ - x) * math.cos(a) + (p.y / k_ - y) * math.sin(a), -(p.x / k_ - x) * math.sin(a) + (p.y / k_ - y) * math.cos(a)
            m = (np.hypot(u / 1.05, v / .7) < 1) * 1.0
            p.lay(('#d9b3b6', '#cf9fa7', '#e2c8c6', '#c48d97')[c], m, of='leaf'); keep = np.maximum(keep, m)
        p.cut(keep < .5)
    y = -1.25 if floats else .12
    s.quad([(0, y, 0), (0, y, 16), (16, y, 16), (16, y, 0)], 'leaf', on=on, detail=2, shade=False, name='petals')
    if floats: s.quad([(0, y, 16), (0, y, 0), (16, y, 0), (16, y, 16)], 'leaf', on=lambda p: (on(p), p.lift(-.1)), detail=2, shade=False, name='petals from below')
    return s


@makes('fallen_petals')
def fallen_petals(k):
    """Petals, blown together: on the ground, or on the water under it."""
    looks(k, 'fallen_petals', {f'floats={str(f).lower()}': [_petals(i, f) for i in range(4)] for f in (False, True)})
    k.shape('fallen_petals', [])


# --- By the sea ------------------------------------------------------------------------------------------------------------------------


@makes('corner_mirror')
def corner_mirror(k):
    """A round mirror on a post, for whoever drives the tram to see the platform in. In it there is the platform, the sea, and nobody."""
    s = Solid('corner_mirror')
    orange = 'enamel:#9a5a3a'
    s.cyl('y', (8, 9), 1.3, 0, 44, orange, sides=8, on=lambda p: rust(p, np.maximum(p.patches(.3, 14, 'post', edge=.3), step(p.y, p.h - 14, p.h)) * .9, 'post', .6)), s.cyl('y', (8, 9), 2.6, 0, .9, 'browned', sides=8)
    def face(p):
        x, y = p.x / p.w - .5, p.y / p.h - .5
        d = np.hypot(x, y)
        bent = y + x * x * .5
        p.fill('#8d9a9f', of='glass'), p.lay('#a9b2b3', step(bent, -.02, -.3) * .8, of='glass'), p.lay('#56676f', step(bent, .0, .02), of='glass')
        p.lay('#7f7c70', step(bent - np.abs(x) * .25, .1, .12), of='glass'), p.lay('#a9a48f', step(np.abs(bent - .2 - np.abs(x) * .2), .016, .008), of='glass')
        p.lay('#5f6a5c', p.box(p.w * .6, p.h * .36, p.w * .74, p.h * .56, .4), of='glass')
        p.lay('#cfd4cf', step(np.abs(np.hypot(x + .16, y + .2) - .12), .02, .01) * step(x, -.14, -.2) * .6, of='glass')
        p.lay('#7a6a52', step(p.cloud(6, 'spots', octaves=4) + step(d, .36, .5) * .22, .7, .76) * .8, of='rust')
    with s.turned(('x', 12, (8, 40, 8))):
        s.cyl('z', (8, 39), 7.4, 5.0, 6.6, orange, sides=16, caps=(False, True))
        s.cyl('z', (8, 39), 6.7, 4.7, 5.4, 'glass', sides=16, caps=(True, False), cap=face, detail=2)
        s.cyl('z', (8, 39), 7.4, 5.0, 5.05, orange, sides=16, caps=(True, False))
        for a in range(-3, 4):                                          # a hood over it
            t0, t1 = math.radians(90 + a * 18 - 9), math.radians(90 + a * 18 + 9)
            q = [(8 + math.cos(t) * 7.9, 39 + math.sin(t) * 7.9, z) for t, z in ((t1, 2.2), (t1, 6.4), (t0, 6.4), (t0, 2.2))]
            s.quad(q, orange, both=True, name=f'hood {a}')
    s.box((7, 38, 6.4), (9, 40, 9), 'browned')
    s.box((4.6, 24, 7.2), (11.4, 32.6, 7.7), 'enamel:#c4bfae', detail=2, on={'north': lambda p: (words(p, '注', p.w * .5, p.h * .3, 9, '#7c3f37', False, worn=.15), words(p, '意', p.w * .5, p.h * .7, 9, '#7c3f37', False, worn=.15), rust(p, step(np.minimum(p.x, p.w - p.x), 3, 0) * .8, 'plate', .5))})
    k.big('corner_mirror', (1, 3, 1), s, shape=[(6, 0, 7, 10, 44, 11), (0, 31, 4, 16, 47, 8)])
