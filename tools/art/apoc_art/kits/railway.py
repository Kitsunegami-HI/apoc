"""A railway in the snow country, as it is where nobody has come through for years: track and bridge, telegraph poles, a halt where a freight car serves as the waiting room, a crossing."""
from __future__ import annotations

import numpy as np

from ..marks import bolt, frame, panel, seam
from ..materials import RUST, tone
from ..surface import Paint, step
from . import makes
from .barriers import prism
from .medical import Solid
from .snow import SNOW
from .street import crossing_signal
from .train import INSIDE, MOQUETTE, ROOF, bench, frosted, heap, icicles, rime
from .vehicles import rust, words

GREY_WOOD, TAR = 'timber:#6f665a', 'timber_up:#4d443b'
RAILS = (15.6, 32.4)


def lying(much: float, key, cell: float = 11):
    """Snow that lies on it in patches."""
    return lambda p: p.lay(SNOW, p.patches(much, cell, 'lies', key, edge=.05) * .96, np.clip(.74 + (p.cloud(3, 'l', key, octaves=3) - .5) * .3, 0, 1))


# --- The track -------------------------------------------------------------------------------------------------------------


def _rail(s, x: float) -> None:
    s.box((x - 1.5, 2.7, 0), (x + 1.5, 3.2, 16), 'browned', only=('up', 'west', 'east'))
    s.box((x - .35, 3.2, 0), (x + .35, 4.4, 16), 'browned', only=('west', 'east'), on=lambda p: p.lift(-.06))
    s.box((x - .85, 4.4, 0), (x + .85, 5.4, 16), {'up': 'steel', 'side': 'browned', 'down': 'browned'}, only=('up', 'west', 'east', 'down'),
          on={'up': lambda p: (p.lay('#5d4a40', .5 + .3 * p.patches(.5, 9, 'r', edge=.4)), p.lay(SNOW, p.patches(.2, 7, 's', edge=.05) * .9, .72))})
    for side, z in (('north', 0), ('south', 16)):
        with s.only(**{side: False}): s.box((x - .85, 2.7, (z - .06) if z == 0 else (z - .02)), (x + .85, 5.4, (z + .02) if z == 0 else (z + .06)), 'browned', only=(side,))


def _track(variant: int):
    s = Solid('rail_track_snow', along='z')
    # How high the snow lies at the edge, beside a rail and between the two: 0 the sleepers look through, 1 only the rails, 2 hardly those.
    edge, by, mid = ((.6, 2.1, 2.2), (2.6, 3.7, 3.5), (4.2, 5.0, 5.6))[variant]
    on = lambda p: p.lift((p.cloud(13, 'soft', octaves=3) - .5) * .05)
    line = [(0, edge), (8, (edge + by) / 2 + .3), (14.4, by), (16.8, by - .1), (24, mid), (31.2, by - .1), (33.6, by), (40, (edge + by) / 2 + .3), (48, edge)]
    for (a, ya), (b, yb) in zip(line, line[1:]):
        s.quad([(a, ya, 0), (a, ya, 16), (b, yb, 16), (b, yb, 0)], 'snow', on=on)
        for side, z in (('north', 0), ('south', 16)):
            with s.only(**{side: False}):
                q = [(b, yb, z), (b, 0, z), (a, 0, z), (a, ya, z)]
                s.quad(q if z == 0 else [q[3], q[2], q[1], q[0]], 'snow', shade=False)
    s.quad([(0, edge, 0), (0, 0, 0), (0, 0, 16), (0, edge, 16)], 'snow', shade=False); s.quad([(48, edge, 16), (48, 0, 16), (48, 0, 0), (48, edge, 0)], 'snow', shade=False)
    if variant == 0:
        for z, off in ((4, .5), (12, -.6)):
            s.box((7 + off, 1.0, z - 1.65), (41 + off, 2.75, z + 1.65), 'timber:#62564a', on={'up': lying(.42, z)}, skip=('down',), loose=True)
    for x in RAILS: _rail(s, x)
    return s


@makes('rail_track_snow')
def rail_track_snow(k):
    """The track of the towns under snow: 0 its sleepers still look through, 1 the rails alone, 2 hardly those."""
    k.big('rail_track_snow', (3, 1, 1), None, states={f'variant={v}': _track(v) for v in range(3)}, shape=[(4, 0, 0, 44, 3, 16)])
    k.show('rail_track_snow', *[(f'rail_track_snow[facing=north,variant={z // 3},part={x}]', x, 0, z) for x in range(3) for z in range(9)])


@makes('rail_bridge')
def rail_bridge(k):
    """A block of a girder bridge: two rusted girders, sleepers across them, and between those the water. The rails lie as high as on the ground beside it."""
    s = Solid('rail_bridge', along='z')
    web = lambda p: (rust(p, .55 * np.ones_like(p.x), 'web', .6), seam(p, 0, 2, p.w, 2, .6, .2), [bolt(p, u, v, .6, 'dark') for u in np.arange(2, p.w, 4) for v in (1.6, p.h - 1.6)])
    for x in RAILS:
        s.box((x - .5, 1.6, 0), (x + .5, 15, 16), 'paint:#5c4a40', only=('west', 'east'), on=web)
        for y0, y1 in ((.4, 1.6), (15, 16)):
            s.box((x - 2.6, y0, 0), (x + 2.6, y1, 16), 'paint:#5c4a40', on={'up': lying(.3, x)}, skip=('north', 'south'))
        with s.only(north=False): s.box((x - 2.6, .4, 0), (x + 2.6, 16, .3), 'paint:#5c4a40', on={'north': lambda p: rust(p, .5 * np.ones_like(p.x), 'end', .6)}, only=('north',))
        with s.only(south=False): s.box((x - 2.6, .4, 15.7), (x + 2.6, 16, 16), 'paint:#5c4a40', on={'south': lambda p: rust(p, .5 * np.ones_like(p.x), 'end', .6)}, only=('south',))
    with s.only(every=('z', 3, 1)):                                     # what holds the two apart
        s.box((RAILS[0] + .5, 3, 7), (RAILS[1] - .5, 4.6, 8.6), 'paint:#5c4a40', skip=('west', 'east')); s.box((RAILS[0] + .5, 11, 7), (RAILS[1] - .5, 12.6, 8.6), 'paint:#5c4a40', skip=('west', 'east'))
    for z, off in ((4, .5), (12, -.6)):
        s.box((8 + off, 16.4, z - 1.9), (40 + off, 18.7, z + 1.9), 'timber:#5a4f44', on={'up': lying(.5, z)}, loose=True)
    # A plank to walk on between the rails.
    s.box((20, 18.7, 0), (28, 19.5, 16), GREY_WOOD, on={'up': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h), lying(.55, 'walk')(p))}, skip=('north', 'south'))
    with s.turned(('y', 0, (0, 0, 0)), move=(0, 16, 0)):
        for x in RAILS: _rail(s, x)
    k.big('rail_bridge', (3, 2, 1), s, shape=[(8, 0, 0, 40, 19, 16)])
    k.show('rail_bridge five', *[(f'rail_bridge[facing=north,part={x + 3 * y}]', x, y, z) for x in range(3) for y in range(2) for z in range(5)])


# --- Beside it -------------------------------------------------------------------------------------------------------------

POLE, WIRES = 2.0, ((-4.6, 13.0), (1.4, 13.0), (14.6, 13.0), (20.6, 13.0), (-1.6, 5.4), (17.6, 5.4))
SPAN, SAG = 32, 13.0


def _shaft(s, key) -> None:
    s.cyl('y', (8, 8), POLE, 0, 16, TAR, sides=8, caps=(False, False), name='shaft')


@makes('telegraph_pole')
def telegraph_pole(k):
    """A length of a tarred pole; the lowest one stands in the snow it caught."""
    s = Solid('telegraph_pole', along='y')
    _shaft(s, 0)
    with s.only(down=False): s.cyl('y', (8, 8), 5.4, 0, 1.6, 'snow', sides=8, r2=2.2, caps=(False, False), name='foot')
    k.prop('telegraph_pole', s, shape=[(6, 0, 6, 10, 16, 10)])


def _hangs(z: float) -> float:
    t = ((z - 8) % (SPAN * 16)) / (SPAN * 16)
    return 4 * SAG * t * (1 - t)


def _wires(s, z0: float, z1: float) -> None:
    """From z0 to z1, counted from the pole's block, drawn in the block z0 lies in."""
    o = z0 // 16 * 16
    for x, y in WIRES:
        cut = [z0, 8, z1] if z0 < 8 < z1 else [z0, z1]
        s.tube([(x, y + 1.4 - _hangs(z), z - o) for z in cut], .24, 'rubber', sides=3, ends=False)


@makes('telegraph_pole_arms')
def telegraph_pole_arms(k):
    """Its head: two arms with bells of white china on them, snow along both. The wires go through it."""
    s = Solid('telegraph_pole', along='y')
    _shaft(s, 1)
    for y, a, b in ((11, -7, 23), (3.4, -4, 20)):
        s.box((a, y, 4.6), (b, y + 1.7, 6.2), GREY_WOOD, loose=True)
        for u, v in ((a + .4, 6), (10, b - .4)): s.box((u, y + 1.7, 4.7), (v, y + 2.5, 6.1), 'snow', skip=('down',))
        s.box((6.4, y - .5, 4.2), (9.6, y + 2.1, 4.7), 'browned')
    for x, y in WIRES:
        s.cyl('y', (x, 5.4), 1.05, y - .2, y + 1.7, 'plastic:white', sides=6, r2=.75, name='bell')
    _wires(s, 0, 16)
    with s.only(up=False):
        s.cyl('y', (8, 8), POLE, 15.9, 16.1, TAR, sides=8, name='cut'); s.cyl('y', (8, 8), 2.3, 16.1, 17.6, 'snow', sides=8, r2=1.2, name='cap')
    k.prop('telegraph_pole_arms', s, shape=[(6, 0, 6, 10, 16, 10)])
    _straight(k, 'telegraph_pole_arms')


@makes('telegraph_wires')
def telegraph_wires(k):
    """Laid in a line from one pole to the next, thirty-two blocks on, where the world's count is a round thirty-two."""
    s = Solid('telegraph_wires', ground=False, along='')
    for n in range(SPAN):
        with s.only(every=('z', SPAN, n)): _wires(s, n * 16, n * 16 + 16)
    item = Solid('telegraph_wires_item', ground=False)
    for r, z in ((5.6, 7.2), (6.2, 8), (5.6, 8.8)): item.tube([(8 + np.cos(a) * r, 8 + np.sin(a) * r, z) for a in np.linspace(0, 2 * np.pi, 13)], .55, 'rubber', ends=False)
    item.cyl('y', (8, 8), 1.6, 6.6, 9.2, 'plastic:white', sides=8, r2=1.1)
    k.prop('telegraph_wires', s, item=item, shape=[])
    _straight(k, 'telegraph_wires')
    k.show('telegraph line', *_line())


def _straight(k, id):
    """Wires run the same seen from either end: only the axis turns the model, so that they always meet."""
    k.raw_state(id, {'variants': {f'facing={f}': {'model': f'{k.ns}:block/{id}', **({'y': y} if y else {})} for f, y in {'north': 0, 'south': 0, 'west': 270, 'east': 270}.items()}})


def _line(high: int = 5):
    out = []
    for z in (0, 32): out += [('telegraph_pole[facing=north]', 0, y, z) for y in range(high)] + [('telegraph_pole_arms[facing=north]', 0, high, z)]
    return out + [('telegraph_wires[facing=north]', 0, high, z) for z in range(1, 32)]


@makes('snow_pole')
def snow_pole(k):
    """What stands along the roads up there, so that a plough finds them: a pole with an arrow in red and white over it, that points at the edge of what the snow has taken."""
    s = Solid('snow_pole')
    bands = lambda p: ([p.lay('#a83f35', p.box(-99, y, 999, y + 8, .3)) for y in np.arange(2, p.h, 16)], p.lay('#7a6a58', p.runs('w', count=3, top=0, length=(8, 40), width=(1, 2)) * .35), rime(p, .2))
    s.cyl('y', (8, 8), 1.3, 0, 60, 'enamel:#d6d2c4', sides=8, on=bands, name='pole')
    s.cyl('y', (8, 8), 5.4, 0, 1.6, 'snow', sides=9, r2=1.8, name='foot')
    s.box((7.2, 56.6, -11), (8.8, 58.2, 8), 'zinc', loose=True); s.box((7.1, 58.2, -10.6), (8.9, 59, 6.6), 'snow', skip=('down',))
    arrow = lambda p: ([p.lay('#a83f35', p.box(-9, y, p.w + 9, y + 6.4, .3)) for y in (6.4, 19.2)], rust(p, step(p.y, 3, 0) * .5, 'arrow', .3))
    s.box((7.3, 38, -9.4), (8.7, 56.6, -4.6), 'enamel:#d6d2c4', on={'east': arrow, 'west': arrow})
    # Its point.
    prism(s, 'x', [(-11.6, 38), (-7, 31), (-2.4, 38)], 7.3, 8.7, 'enamel:#a83f35')
    k.big('snow_pole', (1, 4, 1), s, shape=[(6.5, 0, 6.5, 9.5, 60, 9.5)])


@makes('level_crossing_signal_snow')
def level_crossing_signal_snow(k):
    """The crossing's post where it snows: nothing grows on it, and the snow lies on all that holds some."""
    s = Solid('level_crossing_signal_snow')
    crossing_signal(s, green=False)
    s.cyl('y', (13, 9), 9.4, 0, 3, 'snow', sides=10, r2=7); s.cyl('y', (37.5, 9), 9.2, 0, 2.9, 'snow', sides=10, r2=6.8)
    s.box((33, 18.8, 5.5), (42, 20.4, 12.5), 'snow', skip=('down',)); s.box((10.4, 18.6, 10.1), (15.6, 19.8, 13.5), 'snow', skip=('down',))
    s.box((6.3, 28.2, 8.2), (10.4, 28.9, 9.8), 'snow', skip=('down',)); s.box((15.6, 28.2, 8.2), (19.7, 28.9, 9.8), 'snow', skip=('down',))
    s.cyl('y', (13, 9), 1.7, 47, 48.4, 'snow', sides=8, r2=.8)
    k.big('level_crossing_signal_snow', (3, 3, 1), s, shape=[(9, 0, 5, 17, 3, 13), (11, 3, 7, 15, 48, 11), (33, 0, 5, 42, 19, 13)])


# --- The halt --------------------------------------------------------------------------------------------------------------


@makes('halt_deck')
def halt_deck(k):
    """A block of the platform: planks across, on a beam and legs, their front toward the track. A row of them, more behind it."""
    s = Solid('halt_deck')
    r = np.random.default_rng(5)
    for i in range(4):
        x = i * 4
        s.box((x + .12, 13.6, 0), (x + 3.88, 16, 16), 'timber_up:#7a7063', on={'up': lying(.5, i, 8)}, skip=('north', 'south') if i % 4 else ('south',), loose=True)
    with s.only(north=False):
        s.box((0, 9.6, 1), (16, 13.6, 3.4), GREY_WOOD, on={'north': lambda p: rime(p, .5)}, skip=('west', 'east'))
        s.box((.12, 13.6, -.4), (15.88, 15.7, 0), 'timber:#837766', on={'north': lambda p: p.lay('#cfcab6', p.box(-9, .6, p.w + 9, p.h - .6, .3) * (1 - p.patches(.45, 6, 'worn', edge=.1)) * .8)})
        s.box((2, 0, 1.4), (5, 9.6, 4), TAR); s.box((11, 0, 1.4), (14, 9.6, 4), TAR)
        s.box((0, 0, 6), (16, 13.6, 6.4), 'flat:#24231f', only=('north',))
        s.box((-.0, 0, .6), (16, 2.6, 6), 'snow', on={'north': lambda p: p.lift(-step(p.y, 0, p.h) * .06)}, skip=('west', 'east', 'south', 'down'))
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            a = 0 if x == 0 else 15.6
            s.box((a, 0, 3.4), (a + .4, 13.6, 16), GREY_WOOD, only=(side,), on={side: lambda p: (seam(p, 0, p.h / 3, p.w, p.h / 3), seam(p, 0, p.h * 2 / 3, p.w, p.h * 2 / 3), rime(p, .7))})
    k.prop('halt_deck', s, shape=[(0, 0, 0, 16, 16, 16)])
    k.show('halt_deck five', *[('halt_deck[facing=north]', x, 0, z) for x in range(5) for z in range(2)])


@makes('station_board')
def station_board(k):
    """The name of the halt, and what the next ones are called. 0 and 1 are two halts of one line, 2 has lost its paint to the wind. 3 is the last
    station, down by the sea: no snow lies there, and after it there is nothing on the board."""
    names = (('おとなし', '音無', 'しろほろ', 'きつねざわ'), ('きつねざわ', '狐沢', 'おとなし', 'しおみ'), ('ゆきむかえ', '雪迎', '', ''), ('しおみ', '汐見', 'きつねざわ', ''))
    def board(v):
        s, sea = Solid(f'station_board_{v}'), v == 3
        silt = lambda p: p.lay('#5c604a', step(p.y + (p.cloud(6, 'silt', octaves=3) - .5) * 12, p.h * .55, p.h * .9) * .6)
        for x in (6, 42):
            s.box((x - 1.4, 0, 6.6), (x + 1.4, 30.4, 9.4), 'timber_up:#6b6052', loose=True, on={'side': silt} if sea else None)
            if sea: continue
            s.box((x - 1.7, 30.4, 6.3), (x + 1.7, 31.8, 9.7), 'snow', skip=('down',))
            s.cyl('y', (x, 8), 5, 0, 1.5, 'snow', sides=8, r2=2)
        kana, kanji, left, right = names[v]
        def face(p):
            m = p.w / 2
            words(p, kana, m, p.h * .3, 21 if len(kana) < 5 else 17, '#2d3438', False, worn=.16 + .3 * (v == 2), strength=.92, gap=3)
            words(p, kanji, m, p.h * .57, 8.6, '#2d3438', False, worn=.2, strength=.85, gap=3)
            p.lay('#8e3a32', p.box(1, p.h * .68, p.w - 1, p.h * .77, .2) * (1 - p.patches(.25, 8, 'w', edge=.1) * .9))
            if left: words(p, left, p.w * .2, p.h * .88, 7.4, '#2d3438', False, worn=.25, strength=.85, gap=.3)
            if right: words(p, right, p.w * .8, p.h * .88, 7.4, '#2d3438', False, worn=.25, strength=.85, gap=.3)
            rust(p, np.maximum(step(np.minimum(p.x, p.w - p.x), 3, 0), step(np.minimum(p.y, p.h - p.y), 2.4, 0)) * (.75 + .3 * (v == 2)), f'b{v}', .5)
            p.lay('#6d5b46', p.runs('b', v, count=5, top=0, length=(6, 24), width=(1, 3)) * .4)
            if v == 2: p.lay(SNOW, p.patches(.35, 14, 'plastered', edge=.05) * .95, .74)
            if sea: p.lay('#7f7e64', step(p.y / p.h + (p.cloud(16, 'film', octaves=3) - .5) * .5, .62, 1.05) * .4)
        s.box((3, 11.6, 5.4), (45, 29, 6.6), 'enamel:#d2cdbd', on={'north': face, 'south': lambda p: rust(p, .35 * np.ones_like(p.x), 'back', .5)}, detail=2)
        if sea: s.box((2.6, 29, 5.2), (45.4, 29.7, 6.8), 'timber:#6b6052')
        else: s.box((3, 29, 5.2), (45, 30.3, 6.8), 'snow', skip=('down',))
        return s
    k.big('station_board', (3, 2, 1), None, states={f'variant={v}': board(v) for v in range(4)}, shape=[(3, 0, 5, 45, 30, 10)])


@makes('halt_house')
def halt_house(k):
    """The waiting room: the body of a guard's van, taken off its wheels, a stove in it that went out, two long seats, a book in which people wrote down that they had been here."""
    X0, X1, T, F, SILL, HEAD, TOP, L = 1.5, 46.5, 2.0, 2.0, 18.0, 29.0, 38.0, 80
    body, D0, D1 = 'enamel:#6d3f35', 52, 68
    s = Solid('halt_house', ground=False, along='')
    def outside(hi, lo, key):
        def on(p):
            for z in np.arange(8, p.w, 16): p.lift(-p.box(z - .5, 0, z + .5, p.h, .2) * .12)
            rust(p, np.maximum(step(p.y, p.h - 8, p.h) * (lo < 1), step(p.y, 4, 0) * (hi > 37)) * .95, key, .6)
            p.lay('#4d3a30', p.runs('d', key, count=max(3, int(p.w / 12)), top=0, length=(8, 34), width=(1, 3)) * .4)
            p.lay('#9c8d7a', p.patches(.2, 18, 'chalk', key, edge=.4) * .3)
            if lo < 1: rime(p, .9)
        return on
    windows = {'west': ((8, 22), (30, 44), (56, 70)), 'east': ((8, 22), (30, 44))}
    for side in ('west', 'east'):
        a, b = (X0, X0 + T) if side == 'west' else (X1 - T, X1)
        in_ = 'east' if side == 'west' else 'west'
        mat, ends = {side: body, in_: INSIDE, 'all': body}, [L] if side == 'west' else [D0, D1, L]
        at = 0
        for n in range(0, len(ends), 2) if side == 'east' else (0,):
            lo_, hi_ = (0, ends[0]) if n == 0 else (ends[1], L)
            s.box((a, 0, lo_), (b, SILL, hi_), mat, on={side: outside(SILL, 0, f'{side}{n}')})
            s.box((a, HEAD, lo_), (b, TOP, hi_), mat, on={side: outside(TOP, HEAD, f'{side}{n}u')})
            z = lo_
            for w0, w1 in [w for w in windows[side] if lo_ <= w[0] < hi_] + [(hi_, hi_)]:
                if w0 > z: s.box((a, SILL, z), (b, HEAD, w0), mat, skip=('up', 'down'))
                z = w1
                if w0 == w1: continue
                m = (a + b) / 2
                for q in (((m - .8, SILL, w0), (m + .8, SILL + 1, w1)), ((m - .8, HEAD - 1, w0), (m + .8, HEAD, w1)), ((m - .8, SILL + 1, w0), (m + .8, HEAD - 1, w0 + 1)), ((m - .8, SILL + 1, w1 - 1), (m + .8, HEAD - 1, w1)), ((m - .6, SILL + 1, (w0 + w1) / 2 - .5), (m + .6, HEAD - 1, (w0 + w1) / 2 + .5))): s.box(*q, 'timber:#8b8271', loose=True)
                for i, (g0, g1) in enumerate(((w0 + 1, (w0 + w1) / 2 - .5), ((w0 + w1) / 2 + .5, w1 - 1))):
                    s.quad([(m, HEAD - 1, g0), (m, SILL + 1, g0), (m, SILL + 1, g1), (m, HEAD - 1, g1)], 'glass', on=frosted('crazed' if (w0, i) == (30, 1) else 'whole', int(w0) + i + (90 if side == 'east' else 0)), both=True)
    s.box((X1 - T, 32, D0), (X1, TOP, D1), {'east': body, 'west': INSIDE, 'all': body})
    # The door, slid back along the outside, on its rail.
    s.box((X1, 1, D0 - 17.4), (X1 + .9, 32.4, D0 - .6), 'timber_up:#75685a', on={'east': lambda p: (frame(p, 1, 1, p.w - 1, p.h - 1, .8, .2), rime(p, .5))}, loose=True)
    s.box((X1, 32.4, D0 - 19), (X1 + 1.3, 33.6, D1 + 1), 'browned')
    for z0, z1, side in ((0, T, 'north'), (L - T, L, 'south')):
        s.box((X0 + T, 0, z0), (X1 - T, TOP, z1), {side: body, 'all': INSIDE}, on={side: lambda p: (outside(TOP, 0, side)(p), words(p, '待合室', p.w / 2, p.h * .24, 11, '#c9c2ae', False, worn=.3, strength=.9, gap=2) if side == 'south' else None)}, skip=('west', 'east'))
    s.box((X0 + T, 0, T), (X1 - T, F, L - T), {'up': GREY_WOOD, 'all': 'flat:#2c2d2b'}, on={'up': lambda p: ([p.lift(-p.box(x - .3, 0, x + .3, p.h, .1) * .2) for x in np.arange(5, p.w, 5)], lying(.12, 'in')(p))}, skip=('north', 'south', 'west', 'east'))
    s.box((X0 + T, TOP - 1.4, T), (X1 - T, TOP, L - T), INSIDE, only=('down',))
    prism(s, 'z', [(X1 + .6, TOP), (X0 - .6, TOP), (X0 + .6, 40), (8, 42.2), (24, 43.2), (40, 42.2), (X1 - .6, 40)], 0, L, ROOF, detail=.5)
    prism(s, 'z', [(X1 + 1.4, 38.8), (X0 - 1.4, 38.8), (X0 - 1.2, 41), (5, 44.4), (14, 47), (33, 47.6), (43, 44.6), (X1 + 1.2, 41)], -.8, L + .8, 'snow', detail=.5)
    icicles(s, 2, L - 2, 39, 41, 9)
    # Inside: long seats on the west and along the east as far as the door, the stove, a shelf with the book, a timetable.
    for x0, x1, z1 in ((X0 + T, 11.6, 74), (36.4, X1 - T, 47)):
        s.box((x0 + .4, F, 5), (x1 - .4, 8, z1 - 1), 'timber:#6e5a48'); s.box((x0, 8, 4), (x1, 10.6, z1), MOQUETTE, on={'up': lambda p: p.lay('#7d7a6a', p.patches(.35, 9, 'sat', edge=.4) * .45)}, loose=True, detail=.6)
    s.cyl('y', (24, 8), 4.6, F, 4, 'iron', sides=10); s.cyl('y', (24, 8), 3.7, 4, 13, 'rust_old', sides=10); s.cyl('y', (24, 8), 4.2, 13, 14, 'iron', sides=10)
    s.cyl('y', (24, 6.4), 1.2, 14, TOP - 1.4, 'iron', sides=8, caps=(False, False)); s.cyl('y', (24, 6.4), 1.4, 40, 53, 'iron', sides=8); s.cyl('y', (24, 6.4), 2.4, 53, 54.4, 'browned', sides=8, r2=.6)
    s.cyl('y', (24, 8), 2.6, 14, 17.4, 'zinc', sides=10, r2=1.9)          # a kettle
    s.box((13, 19, L - T - 4), (24, 20, L - T), 'timber:#8b8271'); s.box((15.4, 20, L - T - 3.6), (21, 20.7, L - T - .5), 'card', on={'up': lambda p: ([p.lay('#5d5a50', p.box(1, y, p.w / 2 - 1, y + .4, .1) * .6) for y in np.arange(1, p.h - 1, 1)])}, loose=True)
    def table(p):
        p.fill(tone('#c9c3ae'), .6); p.lay('#8e3a32', p.box(1, 1, p.w - 1, 4, .2)); [p.lay('#55524a', p.box(2 + 6 * (i % 2), 6 + 2.6 * (i // 2), 5.6 + 6 * (i % 2), 6.9 + 2.6 * (i // 2), .1) * (i not in (3, 6))) for i in range(10)]
        p.lay('#8a7a5e', p.patches(.3, 7, 'damp', edge=.3) * .5)
    s.box((27, 17, L - T - .4), (41, 32, L - T), 'card', on={'north': table}, detail=2)
    s.box((21.6, TOP - 2.4, 30), (26.4, TOP - 1.4, 50), 'enamel:white')
    heap(s, 40, 61, 6.2, F, 3.6); heap(s, 33, 58, 5.4, F, 1.5)
    walls = [(1, 0, 0, 4, 38, L), (44, 0, 0, 47, 38, D0), (44, 32, D0, 47, 38, D1), (44, 0, D1, 47, 38, L), (4, 0, 0, 44, 38, 2), (4, 0, L - 2, 44, 38, L), (4, 0, 2, 44, 2, L - 2), (1, 38, 0, 47, 46, L), (4, 2, 4, 12, 11, 74), (36, 2, 4, 44, 11, 47), (20, 2, 4, 28, 14, 12)]
    k.big('halt_house', (3, 3, 5), s, shape=walls)
    k.show('halt_house', *[(f'halt_house[facing=north,part={n}]', n % 3, n // 3 % 3, n // 9) for n in range(45)])


@makes('left_suitcase')
def left_suitcase(k):
    """Somebody's suitcase, set down on the platform and not picked up again: snow on it, a label with a place that is no more."""
    s = Solid('left_suitcase', ground=False)
    leather = lambda p: (p.lay('#4a3526', p.patches(.3, 7, 'rubbed', edge=.4) * .5), frame(p, .8, .8, p.w - .8, p.h - .8, .7, .16), rime(p, .3))
    with s.turned(('y', -14, (8, 0, 8))):
        s.box((1.6, .5, 5.4), (14.4, 9.4, 10.2), 'vinyl:#7a5a40', on={'north': lambda p: (leather(p), p.lay('#c9bfa4', p.box(p.w * .58, p.h * .42, p.w * .84, p.h * .72, .3)), p.lay('#8e3a32', p.box(p.w * .58, p.h * .42, p.w * .84, p.h * .5, .3))), 'south': leather, 'east': leather, 'west': leather}, detail=2)
        for x in (3.6, 11): s.box((x, .4, 5.2), (x + 1.3, 9.5, 10.4), 'vinyl:#4c382a', loose=True)
        for x in (2.4, 13): s.box((x - .9, .0, 5.2), (x + .9, 1.4, 10.4), 'brass', loose=True)
        for x in (3.8, 11.2): s.box((x, 6.8, 5.0), (x + .9, 8, 5.2), 'brass')
        s.tube([(6, 9.4, 7.8), (6.4, 11, 7.8), (9.6, 11, 7.8), (10, 9.4, 7.8)], .45, 'vinyl:#4c382a')
        s.box((1.9, 9.4, 5.6), (5.6, 10.5, 10), 'snow', skip=('down',)); s.box((10.4, 9.4, 5.7), (14.2, 10.2, 9.9), 'snow', skip=('down',))
    s.cyl('y', (8, 8.4), 9, -.1, 1.3, 'snow', sides=11, r2=5.8)
    k.prop('left_suitcase', s, shape=[(1, 0, 5, 15, 10, 11)])
