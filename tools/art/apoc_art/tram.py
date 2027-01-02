"""The last tram of apoc-ark: a city tram of the fifties, cream over rouge, one round lamp in the middle of her face, wood within.

She lies in the tram's own space (TramShape): x to her left, z ahead, y 0 the ground under the track; here in sixteenths of a
block. Both ends are alike but for what is lit, for she never turns round. The outside, what is within and what lies under her
have a model each, so that a renderer can light the saloon by its lamps and the rest by the world; a part that moves or lights up
is a model of its own ({@link PARTS}), drawn where it lies on her.

After a tram of Tokyo's 6000 class. What one bumps into is TramShape's, and is the same as these numbers.
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np

from . import few, materials, stuff
from .cabin_boat import Look, Part as Boat, _order, rect
from .kits.barriers import prism
from .kits.power import ring
from .kits.street import _browned
from .kits.vehicles import UP, rust, words
from .marks import bolt, bolts, frame, panel, seam
from .materials import DUST, GRIME, RUST, Mat, tone
from .surface import Paint, step

BLOCK = 'apoc_ark:block/tram/'
CREAM, ROUGE, LINE, ROOF, INK = '#c9ba95', '#85403a', '#d9cba6', '#837c72', '#4a3d33'
MAROON, IRONED, CEILING, PLANK, BARE, POLE, ALU = '#5c312d', '#3b3a3c', '#c6bd9f', '#87765f', '#a68c66', 'plastic:#8b9397', '#8f9492'

W, WI, F, SILL, HEAD, TOP, LOW = 24.0, 21.6, 16.0, 31.0, 47.5, 54.4, 11.0         # her sides, out and in; floor; a window's foot and head; the eaves; her skirt
END, END_IN, BEVEL, FACE = 104.0, 100.8, 96.5, 11.0                     # her ends, out and in; from where her corners are cut off, and how wide the flat of her face is
DOOR, LINTEL, LEAF = (62.4, 84.8), 48.8, (22.1, 23.3)                   # along her, the door ahead; the other lies as far behind
PANE, POST = 17.5, 2.0                                                  # texels are half a sixteenth: what is cut out ends on one
WINDOWS = [(-57.5 + i * (PANE + POST), -57.5 + i * (PANE + POST) + PANE) for i in range(6)]
CAB = (87.5, 93.5)                                                      # a small one beside the driver, at either end
RAILS, RAIL, WHEEL = 8.4, 5.4, 4.4                                      # from her middle to a rail, how high that is, a wheel's radius
SEAT, BENCH = (12.4, 21.0), 23.0                                        # across, from edge to back; how high one sits
CONTACT = 75.2                                                          # the wire

materials.PLAIN.setdefault('browned', lambda: Mat(_browned, edge=.08, grime=.3))
materials.PLAIN.setdefault('tramcoat', lambda: Mat(lambda: Paint(2, 2, 'tramcoat').fill(tone(CREAM), .52), edge=.05, grime=.2, of='enamel'))


class Part(Boat):
    def __init__(self, name: str, lo=(-28, 0, -112), hi=(28, 80, 112), **kw):
        super().__init__(name, False, lo, hi, **kw)
        self.name = f'tram_{name}'

    def face(self, pts, look, out, mat_: str = 'tramcoat', **kw) -> None:
        super().face(pts, look, out, mat_, **kw)

    def four(self, q, look, out, mat: str = 'tramcoat', **kw) -> None:
        super().four(q, look, out, mat, **kw)


def both(make) -> None:
    for way in (-1, 1): make(way)


# --- Painting ---------------------------------------------------------------------------------------------------------------


def coat(p: Paint, key: str, colour: str = CREAM) -> None:
    """Oil paint laid on by brush many times over, gone dull."""
    p.fill(tone(colour, .85), .52).be('paint')
    p.lift((p.cloud(50, 'dull', key, octaves=2, stretch=1.4) - .5) * .035)
    p.lift((p.cloud(5, 'brush', key, octaves=3, stretch=.3) - .5) * .02)


def dressed(p: Look, key: str, parting) -> None:
    """Cream over rouge, a line between them. {@code parting}: how high that runs, at each spot."""
    coat(p, key)
    y = p.up
    soft = (p.cloud(9, 'edge', key, octaves=3) - .5) * .2
    low = step(y, parting + .1 + soft, parting - .1 + soft)
    p.lay(tone(ROUGE), low, np.clip(.52 + (p.cloud(38, 'faded', key, octaves=2) - .5) * .4, 0, 1), of='paint')
    p.lay(tone(LINE), step(np.abs(y - parting + 2.1), .42, .3) * .9, .55, of='paint')
    # Where it has come off: first to the cream below, then to the iron.
    chips = p.cloud(7, 'chips', key, octaves=5)
    p.lay(tone('#a5765f'), low * step(chips, .69, .72) * .62, .5, of='paint')


def weathered(p: Look, key: str, spots, foot: float = LOW) -> None:
    """Rust from the foot up, from under each window's corners, and what has run down from them. {@code spots}: (along, up)."""
    y = p.up
    from_foot = step(y, foot + 3.4, foot) * .8
    X, Y = [p.X(a) for a, _ in spots], [p.Y(b) for _, b in spots]
    near = np.zeros_like(p.x)
    for a, b in zip(X, Y): near = np.maximum(near, step(np.hypot((p.x - a) / 1.3, p.y - b), 6.5, 0))
    rust(p, np.maximum.reduce([from_foot, near * .85, step(y, TOP - 2.6, TOP) * .5]), key, .55)
    p.lay('#6b4a38', p.runs('weep', key, xs=X, top=Y, length=(8, 26), width=(1, 2.6)) * .5)
    p.lay(GRIME, p.runs('dirt', key, count=int(p.w / 20), top=0, length=(10, 40), width=(1, 4), soft=.7) * .22, .6)
    p.lay('#6d6a52', step(y + (p.cloud(8, 'splash', key, octaves=4) - .5) * 7, foot + 4, foot + 1) * .4, of='soil')


NUMBER = '2400'                                                         # midnight, by the twenty-four-hour clock


def _side(p: Look, old: bool) -> None:
    z, y, left = p.across, p.up, p.view == 'right'
    dressed(p, 'side', np.full_like(p.x, SILL - 1.2))
    # Plates, and the rivets that hold them.
    for a in (-DOOR[1] - 1.4, -DOOR[0] + 1.4, -29, 0, 29, DOOR[0] - 1.4, DOOR[1] + 1.4):
        p.lift(-step(np.abs(z - a), .35, .15) * step(y, SILL - 2, SILL - 2.4) * .12)
        for b in np.arange(LOW + 1.6, SILL - 3.4, 2.4): bolt(p, p.X(a + 1), p.Y(b), .55, ROUGE)
    panes = [*WINDOWS, CAB, (-CAB[1], -CAB[0])]
    weathered(p, 'left' if left else 'right', [(a + d, SILL - .4) for w in panes for a, d in ((w[0], .8), (w[1], -.8))] + [(s * d, LOW + 1) for s in (-1, 1) for d in DOOR])
    for s in (-1, 1): words(p, NUMBER, p.X(s * 41), p.Y(23.0), 13, '#d6c9a4', left, worn=.16, strength=.95, gap=2)
    for w in panes: p.hole(rect(w[0], SILL, w[1], HEAD), .8)
    for s in (-1, 1): p.hole(rect(*doorway(s)[:1], F - .5, doorway(s)[1], 48.5), .0)


def doorway(end: int) -> tuple[float, float]:
    """What is cut out for a door: a little less than it is wide."""
    return (62.5, 84.5) if end > 0 else (-84.5, -62.5)


def at_bevel(t: float) -> tuple[float, float]:
    """On the cut-off corner to her left ahead, {@code t} of the way from her face to her side: across, along."""
    return FACE + (W - FACE) * t, END + (BEVEL - END) * t


AHEAD = (-9.0, 9.0)                                                     # the window in the middle of her face, and those in the corners: from where to where across, without and within
BESIDE, BESIDE_IN = (13.0, 22.0), (12.0, 20.0)
SLANT = (END - BEVEL) / (W - FACE)


def corner(x: float) -> float:
    """How far along her the cut-off corner is, so far across."""
    return END - (x - FACE) * SLANT


def corner_in(x: float) -> float:
    return END_IN - (x - FACE) * SLANT


def _face(p: Look, old: bool) -> None:
    """Her face: the cream comes down to a point over the lamp."""
    x, y, back = p.across, p.up, p.view == 'back'
    dressed(p, 'face', SILL - 1.2 - 7.4 * np.clip(1 - np.abs(x) / 19, 0, 1) ** 1.25)
    for a in (-FACE, FACE): p.lift(-step(np.abs(x - a), .3, .1) * .07)
    spots = [(a, SILL - .4) for a in (AHEAD[0] + .6, AHEAD[1] - .6, 14, 21, -14, -21)]
    weathered(p, 'back' if back else 'front', spots)
    words(p, NUMBER, p.X(0), p.Y(16.4), 7.0, '#d6c9a4', back, worn=.15, strength=.95, gap=1)
    p.hole(rect(AHEAD[0], SILL, AHEAD[1], HEAD), .8)
    for a, b in (BESIDE, (-BESIDE[1], -BESIDE[0])): p.hole(rect(a, SILL, b, HEAD), .8)


def _top(p: Look, old: bool) -> None:
    """Canvas over boards, painted with tar and dust: rust from what is bolted to it."""
    x, z = p.across, p.up
    p.fill(tone(ROOF, .9), .5).be('paint')
    p.lift((p.cloud(36, 'broad', octaves=3) - .5) * .07), p.lift((p.cloud(4, 'weave', octaves=3) - .5) * .03)
    for a in np.arange(-91, 92, 26): p.lift(-step(np.abs(z - a), .5, .2) * .1), p.lift(step(np.abs(z - a - .9), .4, .15) * .05)
    for a, b, r in ((0, -6, 12), (-13, 40, 6), (13, -52, 7), (12, 66, 5), (-12, -74, 6), (3, 84, 5)):
        p.lay(RUST, step(np.hypot(x - a, z - b) + (p.cloud(6, 'rust', a, octaves=4) - .5) * r * 1.4, r, r * .5) * .55, .5)
    edge = step(W - np.abs(x) + (p.cloud(7, 'wet', octaves=4) - .5) * 5, 4.4, 1.4)
    rust(p, edge * .75, 'eaves', .5)
    p.lay('#5d6042', step(p.cloud(8, 'moss', octaves=4) + edge * .16, .76, .8) * .7, of='moss')


# --- Her outside --------------------------------------------------------------------------------------------------------------

# The roof's section: how far across and how high, as parts of its width and height there; and along her: where, how wide, how high, how high the eaves are.
ARCH = [(1, 0), (.985, .2), (.86, .55), (.62, .82), (.32, .96), (0, 1)]
ALONG = [(106.2, 11.6, 1.2, 53.9), (104.6, 14.6, 3.2, 54.0), (99.4, 22.4, 6.0, 54.1), (94.6, 25.1, 7.2, 54.2), (84, 25.3, 7.6, 54.2)]


def _ribs() -> list:
    """The roof's outline at each of her stations, from her right over the top to her left."""
    out = []
    for z, wide, high, low in [(-z, *r) for z, *r in ALONG] + [(z, *r) for z, *r in reversed(ALONG)]:
        half = [(wide * a, low + high * b) for a, b in ARCH]
        out.append([(-x, y, z) for x, y in half] + [(x, y, z) for x, y in reversed(half[:-1])])
    return out


def shell(old: bool = False) -> Part:
    s = Part('shell')
    s.body((-W + 1, 8, -BEVEL + 1), (W - 1, F - .6, BEVEL - 1)), s.body((-W + 2, TOP, -END + 4), (W - 2, TOP + 4, END - 4))
    sides = {way: s.look('left' if way < 0 else 'right', 'left' if way < 0 else 'right', _side) for way in (-1, 1)}
    for way in (-1, 1): s.face([(way * W, LOW, -BEVEL), (way * W, TOP, -BEVEL), (way * W, TOP, BEVEL), (way * W, LOW, BEVEL)], sides[way], (way, 0, 0))
    dark = lambda p: (p.fill(tone('#4d3a34'), .5).be('paint'), p.lift((p.cloud(5, 'r', octaves=3) - .5) * .06))
    for end in (-1, 1):
        look, e = s.look('front' if end > 0 else 'back', 'front' if end > 0 else 'back', _face), end * END
        s.face([(-FACE, LOW, e), (-FACE, TOP, e), (FACE, TOP, e), (FACE, LOW, e)], look, (0, 0, end))
        for way in (-1, 1):
            s.face([(way * FACE, LOW, e), (way * FACE, TOP, e), (way * W, TOP, end * BEVEL), (way * W, LOW, end * BEVEL)], look, (way * .5, 0, end))
            # How thick she is at her windows.
            q, inner = [(x, corner(x)) for x in BESIDE], [(x, corner_in(x)) for x in BESIDE_IN]
            s.rim([(way * q[i][0], y, end * q[i][1]) for i, y in ((0, SILL), (0, HEAD), (1, HEAD), (1, SILL))], [(way * inner[i][0], y, end * inner[i][1]) for i, y in ((0, SILL), (0, HEAD), (1, HEAD), (1, SILL))], dark)
        s.rim([(x, y, e) for x, y in rect(AHEAD[0], SILL, AHEAD[1], HEAD)], [(x, y, end * END_IN) for x, y in rect(AHEAD[0], SILL, AHEAD[1], HEAD)], dark)
    for way in (-1, 1):
        for a, b in [*WINDOWS, CAB, (-CAB[1], -CAB[0])]:
            s.rim([(way * W, y, z) for z, y in rect(a, SILL, b, HEAD)], [(way * WI, y, z) for z, y in rect(a, SILL, b, HEAD)], dark)
        for end in (-1, 1):                                             # a doorway: its sides, its head, and an iron sill with a grooved edge
            a, b = sorted((end * DOOR[0], end * DOOR[1]))
            for z, o in ((a, 1), (b, -1)): s.face([(way * W, F, z), (way * W, LINTEL, z), (way * WI, LINTEL, z), (way * WI, F, z)], dark, (0, 0, o))
            s.face([(way * W, LINTEL, a), (way * W, LINTEL, b), (way * WI, LINTEL, b), (way * WI, LINTEL, a)], dark, (0, -1, 0))
            lo, hi = sorted((way * (WI - .2), way * (W + .3)))
            s.box((lo, F - 1.3, a), (hi, F - .05, b), 'browned', on={'up': lambda p: (p.lift(p.every(3, 1.2, 'x' if p.w < p.h else 'y') * .09), p.lay('#a39a8a', step(p.cloud(9, 'trod', octaves=3), .5, .6) * .4, of='steel'))}, skip=('down',))
        # The rail under her windows, and that at her eaves.
        for a, b in ((-BEVEL, -DOOR[1] - .6), (-DOOR[0] + .6, DOOR[0] - .6), (DOOR[1] + .6, BEVEL)):
            lo, hi = sorted((way * W, way * (W + .7)))
            s.box((lo, SILL - 1.5, a), (hi, SILL - .3, b), f'enamel:{CREAM}', skip=('west' if way > 0 else 'east',))
        lo, hi = sorted((way * W, way * (W + .8)))
        s.box((lo, LINTEL + 1.0, -BEVEL), (hi, LINTEL + 1.9, BEVEL), f'enamel:{CREAM}', skip=('west' if way > 0 else 'east',), on={'down': dark})
        # Grips to either side of a door.
        for z in (*DOOR, *(-d for d in DOOR)):
            o = z + (1.6 if abs(z) == DOOR[1] else -1.6) * (1 if z > 0 else -1)
            s.tube([(way * W, 24, o), (way * (W + 1.5), 24, o), (way * (W + 1.5), 42, o), (way * W, 42, o)], .42, 'brass_old', sides=4, ends=False)
    _ends(s)
    return s


def roof(old: bool = False) -> Part:
    s = Part('roof')
    s.body((-W + 3, TOP, -90), (W - 3, TOP + 2.6, 90))
    _roof(s), _roof_things(s), _pantograph(s)
    return s


def _roof(s: Part) -> None:
    ribs, top = _ribs(), s.look('top', 'top', _top)
    under = lambda p: (p.fill(tone('#8e846c'), .45).be('paint'), p.lift((p.cloud(6, 'u', octaves=3) - .5) * .05))
    for a, b in zip(ribs, ribs[1:]):
        for i in range(len(a) - 1):
            mid = (a[i][0] + a[i + 1][0]) / 2
            s.four([a[i], a[i + 1], b[i + 1], b[i]], top, (mid * .03, 1, 0))
        # The eaves from below, as far in as her walls.
        for i, way in ((0, -1), (len(a) - 1, 1)):
            q = [a[i], b[i], *(((way * (W - .6 if abs(r[i][2]) < 97 else max(8, abs(r[i][0]) - 5))), r[i][1], r[i][2] * (1 if abs(r[i][2]) < 97 else .965)) for r in (b, a))]
            s.four(q, under, (0, -1, 0))
    for rib, o in ((ribs[0], -1), (ribs[-1], 1)):                       # the brow over her face
        for i in range(len(rib) - 1):
            a, b = rib[i], rib[i + 1]
            c, d = (b[0], rib[0][1], b[2]), (a[0], rib[0][1], a[2])
            pts = [a, b] + ([c] if b[1] - c[1] > .01 else []) + ([d] if a[1] - d[1] > .01 else [])
            if len(pts) >= 3: s.face(pts, lambda p: (p.fill(tone(CREAM), .48).be('paint'), rust(p, np.full_like(p.x, .5), 'brow', .5)), (0, 0, o))
        s.face([(rib[0][0], rib[0][1], rib[0][2]), (rib[-1][0], rib[0][1], rib[0][2]), (8, rib[0][1], rib[0][2] * .965), (-8, rib[0][1], rib[0][2] * .965)], under, (0, -1, 0))


def high(x: float, wide: float = 25.3, tall: float = 7.6, low: float = 54.2) -> float:
    """How high her roof is, so far from its middle."""
    return float(np.interp(abs(x) / wide, [a for a, _ in reversed(ARCH)], [low + tall * b for _, b in reversed(ARCH)]))


def _roof_things(s: Part) -> None:
    iron = 'shipcoat:#77736a'
    for z in (-70, -36, 36, 70):                                        # ventilators, two and two
        for x in (-13.4, 13.4):
            y = high(x)
            s.box((x - 2.4, y - 1.4, z - 3.4), (x + 2.4, y + .9, z + 3.4), iron, skip=('down',))
            s.cyl('z', (x, y + 2.5), 2.3, z - 5.2, z + 5.2, iron, sides=8, on=lambda p: p.lift(-p.every(6, 1.6, 'y') * .1), cap=lambda p: p.lay('#25241f', p.disc(p.w / 2, p.h / 2, p.w * .36), of='hole'))
    # Boards to walk on, to either side of where the current comes in.
    for x in (-7.4, 7.4):
        for z in (-26, -12, 2, 16): s.box((x - 2.6, high(x) - 1.2, z - 1), (x + 2.6, 62.2, z + 1), iron, skip=('down',))
        for i in range(3): s.box((x - 2.8 + i * 2, 62.2, -30), (x - 1.0 + i * 2, 63.0, 20), 'timber:#6f675a', loose=True)
    s.tube([(4, 62.2, -4), (4, 62.6, 30), (15, 60.9, 46), (17.6, 58.8, 78), (17.6, 57.6, 92)], .5, 'rust_old', sides=4)


def _pantograph(s: Part) -> None:
    """The diamond that takes her current off the wire."""
    iron, c = 'shipcoat:#6c6a66', -5.0
    for x in (-6.6, 6.6):
        for z in (c - 8.5, c + 8.5): s.cyl('y', (x, z), 1.1, 61.0, 65.0, 'plastic:#7a5a46', sides=6, on=lambda p: p.lift(-p.every(3, 1.2, 'y') * .14))
        s.box((x - .7, 65, c - 11.5), (x + .7, 66.2, c + 11.5), iron)
    for z in (c - 9, c + 9): s.box((-6.6, 65.1, z - .6), (6.6, 66.1, z + .6), iron)
    knee, low, up = 13.4, 66.2, CONTACT - 1.3
    for o in (-1, 1):
        for x in (-5.6, 5.6):
            s.tube([(x, low, c + o * 1.6), (x * 1.25, 70.2, c + o * knee)], .42, iron, sides=4)
            s.tube([(x * 1.25, 70.2, c + o * knee), (x * .5, up, c + o * .5)], .34, iron, sides=4)
        s.tube([(-7, 70.2, c + o * knee), (7, 70.2, c + o * knee)], .36, iron, sides=4)
        s.tube([(-5.6, low, c + o * 1.6), (5.6, low, c + o * 1.6)], .5, iron, sides=4)
        s.tube([(7, 70.2, c + o * knee), (-2.8, up, c + o * .5)], .24, iron, sides=3)
    for z in (c - 1.5, c + 1.5):
        s.box((-9.6, CONTACT - 1.2, z - .5), (9.6, CONTACT, z + .5), 'browned')
        for way in (-1, 1): s.tube([(way * 9.4, CONTACT - .5, z), (way * 12.4, CONTACT - 1.3, z), (way * 13.8, CONTACT - 3.4, z)], .42, 'browned', sides=4)
    for x in (-3, 3): s.box((x - .4, CONTACT - 1.9, c - 1.6), (x + .4, CONTACT - 1.0, c + 1.6), iron)


LAMP = (0.0, 25.0)                                                      # her one lamp: across, up
BOARD = (-9.2, 49.4, 9.2, 53.4)
TAILS = .55


def _ends(s: Part) -> None:
    for end in (-1, 1):
        e = lambda d: sorted((end * (END + d[0]), end * (END + d[1])))
        x, y = LAMP
        a, b = e((-.5, 1.4)); s.cyl('z', (x, y), 4.3, a, b, f'enamel:{CREAM}', sides=14, r2=None)
        a, b = e((1.2, 2.2)); s.cyl('z', (x, y), 3.9, a, b, 'brass_old', sides=14, caps=(True, True))
        # Where it says where she goes.
        a, b = e((-.4, 1.1)); s.box((BOARD[0] - .9, BOARD[1] - .8, a), (BOARD[2] + .9, BOARD[3] + .7, b), 'enamel:#54413a', skip=('north' if end > 0 else 'south',))
        # Her wiper, and a rail to hold on to under the windows.
        z = lambda d: end * (END + d)
        s.tube([(-5.6, 48.4, z(.9)), (-1.4, 35.6, z(.7))], .26, 'rubber', sides=3), s.box(tuple(np.minimum((-6.6, 47.8, z(.1)), (-4.6, 48.5, z(1.3)))), tuple(np.maximum((-6.6, 47.8, z(.1)), (-4.6, 48.5, z(1.3)))), 'iron')
        s.tube([(-9.6, 29.4, z(-.2)), (-9.6, 29.4, z(1.6)), (9.6, 29.4, z(1.6)), (9.6, 29.4, z(-.2))], .4, 'brass_old', sides=4, ends=False)
        for way in (-1, 1):
            cx, cz = at_bevel(TAILS)
            n = np.array([END - BEVEL, 0, W - FACE]); n = n / np.linalg.norm(n)
            turn = math.degrees(math.atan2(way * n[0], end * n[2]))
            with s.turned(('y', turn, (0, 0, 0)), move=(way * cx, 21.4, end * cz)):
                s.cyl('z', (0, 0), 1.9, -.4, 1.0, 'brass_old', sides=10, caps=(False, True))
        # The plate that says which line: there is none of that number.
        cx = 16.6
        n = np.array([END - BEVEL, 0, W - FACE]); n = n / np.linalg.norm(n)
        with s.turned(('y', math.degrees(math.atan2(n[0], end * n[2])), (0, 0, 0)), move=(cx, 51.4, end * corner(cx))):
            s.box((-2.6, -2.4, -.3), (2.6, 2.4, .5), 'enamel:#b9b49f', skip=('north',), detail=2.5, on={'south': lambda p: (p.lay(tone('#7c3f37'), 1 - p.box(1.6, 1.6, p.w - 1.6, p.h - 1.6, .4), .5), words(p, '零', p.w * .5, p.h * .5, 17, '#7c3f37', False, worn=.08, strength=.95))})
        # A beam to bump with, its iron lug, and the slats that push aside what lies on the track.
        a, b = e((-3, 2.4)); s.box((-15, 9.6, a), (15, 12.8, b), 'browned', on=lambda p: (rust(p, np.full_like(p.x, .5), 'beam', .5), bolts(p, 2.4, 9, .8, '#3d322c')))
        a, b = e((2.2, 5.6)); s.box((-2, 10, a), (2, 12.4, b), 'iron', loose=True)
        for i in range(5): s.tube([(-14.4, 8.8 - i * 1.25, z(-2 + i * 1.5)), (14.4, 8.8 - i * 1.25, z(-2 + i * 1.5))], .46, 'browned', sides=4)
        for w in (-13.4, 0, 13.4): s.tube([(w, 9.6, z(-2.6)), (w, 3.4, z(4.4))], .5, 'browned', sides=4)


# --- Under her -----------------------------------------------------------------------------------------------------------------


def under(old: bool = False) -> Part:
    s = Part('under', dirt=.9)
    grim = 'paint:#45433f'
    s.box((-W + .8, LOW - .6, -BEVEL + 1), (W - .8, F - 1.4, BEVEL - 1), grim, skip=('up',), detail=.5, on={'down': lambda p: p.lift(-p.every(32, 2, 'y') * .1)})
    for end in (-1, 1): s.box((-12, LOW - .4, min(end * (BEVEL - 1), end * (END - 3))), (12, F - 1.4, max(end * (BEVEL - 1), end * (END - 3))), grim, skip=('up',), detail=.5)
    for end in (-1, 1):
        c = end * 64.0
        for z in (c - 13, c + 13):
            s.cyl('x', (RAIL + WHEEL, z), 1.1, -16, 16, 'iron', sides=8)
            for way in (-1, 1):
                a, b = sorted((way * (RAILS - 1.3), way * (RAILS + 1.3)))
                s.cyl('x', (RAIL + WHEEL, z), WHEEL, a, b, 'rust_old', sides=16, cap=lambda p: (p.lay('#8b8a84', (p.disc(p.w / 2, p.h / 2, p.w * .5) - p.disc(p.w / 2, p.h / 2, p.w * .43)) * .8, of='steel'), p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .36) - p.disc(p.w / 2, p.h / 2, p.w * .14)) * .12)))
                a, b = sorted((way * (RAILS - 2.0), way * (RAILS - 1.2)))
                s.cyl('x', (RAIL + WHEEL, z), WHEEL + .6, a, b, 'browned', sides=16)
                a, b = sorted((way * 15.4, way * 19.0))
                s.box((a, 7.4, z - 2.7), (b, 12.6, z + 2.7), 'iron', loose=True, on=lambda p: bolts(p, 2, 0, .8, '#6d6a64'))
        for way in (-1, 1):                                             # the frame that carries the wheels: bar, leaf springs, coils, a brake hanger
            a, b = sorted((way * 16.0, way * 18.2))
            s.box((a, 6.6, c - 19), (b, 9.0, c + 19), 'browned', loose=True, detail=.6)
            for i in range(4): s.box((a + .2, 9.0 + i * .7, c - 8.5 + i * 1.7), (b - .2, 9.7 + i * .7, c + 8.5 - i * 1.7), 'rust_old', loose=True)
            for z in (c - 13, c + 13): s.cyl('y', (way * 17.1, z), 1.7, 12.6, F - 1.5, 'iron', sides=8, on=lambda p: p.lift(-p.every(3, 1.4, 'y') * .2))
            for z in (c - 5.2, c + 5.2): s.tube([(way * 13.6, 14, z), (way * 13.6, 6.6, z + (1.4 if z > c else -1.4))], .6, 'rust_old', sides=4)
            s.tube([(way * (W - 2), 13, end * 92), (way * (W - 2), 5.2, end * 92), (way * (W - 2), 5.2, end * 36)], .55, 'browned', sides=4)      # a bar that keeps feet from her wheels
    # Between them: the box of resistances, the air tank, the battery's.
    s.box((-20, 5.4, -24), (-5, LOW - .6, 14), grim, loose=True, on={'west': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .8, .12), p.lift(-p.every(4, 1.6, 'x') * p.box(4, 4, p.w - 4, p.h - 3, .2) * .2))})
    s.cyl('z', (12.6, 7.6), 3.3, -26, 6, 'paint:#54514b', sides=10, on=lambda p: seam(p, 0, p.h * .5, p.w, p.h * .5, 1, .1))
    s.box((7, 5.8, 12), (20.4, LOW - .6, 30), 'timber_up:#4b4239', loose=True, on={'east': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, 1, .14), words(p, '蓄電池', p.w * .5, p.h * .5, 5.4, '#a39878', True, worn=.35, strength=.8, gap=.6))})
    return s


# --- Within ----------------------------------------------------------------------------------------------------------------------


def wood(p: Paint, colour: str, key: str, worn: float = 0.0, along: str = 'x', gloss: bool = True) -> None:
    """Old varnish over boards; where hands and coats have been, the wood."""
    p.fill(tone(colour), .5).be('wood' if not gloss else 'paint')
    grain = p.cloud(3, 'grain', key, octaves=3, stretch=.1 if along == 'x' else 9)
    p.lift((grain - .5) * .07), p.lift((p.cloud(26, 'broad', key, octaves=2) - .5) * .05)
    if worn:
        p.lay(tone(BARE), step(p.cloud(8, 'worn', key, octaves=5, stretch=.4 if along == 'x' else 2.4) + (grain - .5) * .2, 1 - worn, 1.04 - worn) * .85, np.clip(.45 + (grain - .5) * .7, 0, 1), of='wood')


def _lined(p: Look, old: bool) -> None:
    """A side from within: iron panels in a frame of wood, the windows' posts, and over them what was advertised last."""
    z, y, left = p.across, p.up, p.view == 'right'
    wood(p, MAROON, 'lined', .1, 'y')
    X, Y = p.X, p.Y
    for a, b in ((-56.8, -38.6), (-37, -19.2), (-17.6, 0), (1.6, 19.2), (20.8, 38.6), (40.2, 56.8), (86.4, 99), (-99, -86.4)):
        m = p.box(*p.R(a, F + 2.4, b, SILL - 2.4), .3)
        p.lay(tone(IRONED), m, np.clip(.5 + (p.cloud(12, 'iron', a, octaves=3) - .5) * .4, 0, 1), of='steel'), p.lift(-np.clip(p.shift(m, 1, 1) - m, 0, 1) * .12)
    p.lift(step(np.abs(y - SILL + 1.0), .7, .4) * .07), p.lift(-step(np.abs(y - SILL + 1.9), .3, .1) * .1)
    p.lift(-step(np.abs(y - HEAD - 1.2), .3, .1) * .1), p.lift(-step(np.abs(y - TOP + 2.0), .3, .1) * .1)
    p.lay('#3b2b26', step(y, F + 2.2, F + .4) * .55)
    for w in [*WINDOWS, CAB, (-CAB[1], -CAB[0])]: p.hole(rect(w[0], SILL, w[1], HEAD), .5)
    for s in (-1, 1): p.hole(rect(doorway(s)[0], F - .5, doorway(s)[1], 48.5), .0)


def _ended(p: Look, old: bool) -> None:
    x, y, back = p.across, p.up, p.view == 'back'
    wood(p, MAROON, 'ended', .08, 'y')
    m = p.box(*p.R(-WI + 1.6, F + 2.4, WI - 1.6, SILL - 2.4), .3)
    p.lay(tone('#3a2f2d'), m, .5, of='steel'), p.lift(-np.clip(p.shift(m, 1, 1) - m, 0, 1) * .12)
    p.lift(step(np.abs(y - SILL + 1.0), .7, .4) * .07)
    p.hole(rect(AHEAD[0], SILL, AHEAD[1], HEAD), .5)
    for a, b in (BESIDE_IN, (-BESIDE_IN[1], -BESIDE_IN[0])): p.hole(rect(a, SILL, b, HEAD), .5)


def _boards(p: Look, old: bool) -> None:
    """Her floor: boards that run as she does, grey where people walk, black along the benches."""
    x, z = p.across, p.up
    wood(p, PLANK, 'floor', 0, 'y', False)
    each = p.cloud(2, 'x', octaves=1) * 0
    n = np.floor((x + 22) / 3.1)
    rng = np.random.default_rng(6080)
    shade = rng.uniform(-.05, .05, 40)
    each = shade[np.clip(n.astype(int), 0, 39)]
    p.lift(each), p.lift(-step(np.abs((x + 22) / 3.1 - np.round((x + 22) / 3.1)), .09, .04) * .2)
    for k in range(15): p.lift(-step(np.abs(z - rng.uniform(-96, 96)), .35, .15) * (n == rng.integers(0, 14)) * .2)
    way = step(np.abs(x) + (p.cloud(13, 'way', octaves=3) - .5) * 7, 11, 5)
    p.lay('#9b917d', way * .45, of='wood'), p.lay('#4f463b', step(WI - np.abs(x) + (p.cloud(9, 'dirt', octaves=4) - .5) * 6, 10.5, 6) * .55, of='soil')
    for end in (-1, 1):                                                 # hatches over her motors, each with a ring to lift it by
        for a in (-6.6, 6.6):
            q = _order(p.X(a - 5), p.Y(end * 42), p.X(a + 5), p.Y(end * 60))
            p.lay('#9a9588', (p.box(q[0] - 1.2, q[1] - 1.2, q[2] + 1.2, q[3] + 1.2, .2) - p.box(*q, .2)) * .75, of='steel'), p.lift(-(p.box(q[0] - .2, q[1] - .2, q[2] + .2, q[3] + .2, .1) - p.box(*q, .1)) * .3)
            p.lay('#26231f', p.disc(p.X(a), p.Y(end * 46), 2.4, 1.3) * .9), p.lay('#a8a294', (p.disc(p.X(a), p.Y(end * 46), 1.9, .9) - p.disc(p.X(a), p.Y(end * 46), 1.2, .4)), of='steel')
    petals = p.cloud(1.6, 'petal', octaves=1)
    p.lay('#c9a0a6', step(petals, .965, .97) * step(np.minimum(np.abs(z - 74), np.abs(z + 74)) + np.abs(x) * .3, 26, 12) * .9, of='leaf')


def _overhead(p: Look, old: bool) -> None:
    """Her ceiling: painted ply, bent over ribs, yellow from smoke."""
    x, z = p.across, p.up
    coat(p, 'ceiling', CEILING)
    p.lay('#a08a5e', step(p.cloud(22, 'smoke', octaves=3) + .2 * (np.abs(z) < 60), .55, .85) * .3)
    for a, b in ((-9, 20), (12, -52), (-14, 78)): p.lay('#8c7350', step(np.hypot(x - a, (z - b) * .8) + (p.cloud(6, 'leak', a, octaves=4) - .5) * 9, 8, 6.5) * .35)


VAULT = [(1, 0), (.9, .34), (.68, .64), (.38, .9), (0, 1)]              # the ceiling's section, as ARCH


def within(old: bool = False) -> Part:
    s = Part('within', dirt=.35)
    both(lambda w: (s.body(*[tuple(c) for c in (np.minimum((w * WI, 8, -END), (w * W, SILL, -DOOR[1])), np.maximum((w * WI, 8, -END), (w * W, SILL, -DOOR[1])))]), s.body(tuple(np.minimum((w * WI, 8, -DOOR[0]), (w * W, SILL, DOOR[0]))), tuple(np.maximum((w * WI, 8, -DOOR[0]), (w * W, SILL, DOOR[0]))))))
    s.body((-W, 8, -END), (W, F - .02, END))
    eave = 53.0
    for way in (-1, 1): s.face([(way * WI, F, -99), (way * WI, eave, -99), (way * WI, eave, 99), (way * WI, F, 99)], s.look('left' if way < 0 else 'right', 'left' if way < 0 else 'right', _lined), (-way, 0, 0))
    for end in (-1, 1):
        look = s.look('fore' if end > 0 else 'aft', 'front' if end > 0 else 'back', _ended)
        # As high as the ceiling, and a hair more: over that is her roof.
        arch = [(FACE, 57.95), (8.2, 58.5), (0, 59.1), (-8.2, 58.5), (-FACE, 57.95)]
        s.face([(-FACE, F, end * END_IN), *((x, y, end * END_IN) for x, y in reversed(arch)), (FACE, F, end * END_IN)], look, (0, 0, -end))
        for way in (-1, 1):
            a, b = (FACE, END_IN), (WI, corner_in(WI))
            s.face([(way * a[0], F, end * a[1]), *((way * x, y, end * corner_in(x)) for x, y in ((FACE, 57.95), (14.7, 56.95), (19.4, 55.15), (WI, 53.2))), (way * b[0], F, end * b[1])], look, (-way * .5, 0, -end))
    c = corner_in(WI)                                                  # her corners are cut off, and so is all that lies in them
    s.face([(-WI, F, -c), (-WI, F, c), (-FACE, F, END_IN), (FACE, F, END_IN), (WI, F, c), (WI, F, -c), (FACE, F, -END_IN), (-FACE, F, -END_IN)], s.look('floor', 'top', _boards), UP)
    top = s.look('overhead', 'top', _overhead)
    line = [(-WI * a, eave + 6.0 * b) for a, b in VAULT] + [(WI * a, eave + 6.0 * b) for a, b in reversed(VAULT[:-1])]
    ends = lambda x: corner_in(max(abs(x), FACE)) + .2
    bend = float(np.interp(FACE, [q[0] for q in line], [q[1] for q in line]))
    line = sorted([*line, (-FACE, bend), (FACE, bend)])                 # where her face turns into her corners
    for (a, ya), (b, yb) in zip(line, line[1:]): s.face([(a, ya, -ends(a)), (a, ya, ends(a)), (b, yb, ends(b)), (b, yb, -ends(b))], top, (0, -1, 0), detail=.5)
    for z in (-84, -58, -29, 0, 29, 58, 84):                            # the ribs it is nailed to
        s.tube([(x * .992, y - .25, z) for x, y in line], .55, f'enamel:{CEILING}', sides=4, ends=False)
    return s


def fittings(old: bool = False) -> Part:
    """What stands and hangs in there."""
    s = Part('fittings', dirt=.35)
    s.body((-W, 8, -END), (W, F - .02, END)), both(lambda w: s.body(tuple(np.minimum((w * WI, 8, -END), (w * W, SILL, END))), tuple(np.maximum((w * WI, 8, -END), (w * W, SILL, END)))))
    _benches(s), _straps(s), _papers(s), _umbrella(s)
    for end in (-1, 1): _stand(s, end)
    return s


def _benches(s: Part) -> None:
    a, b = SEAT
    for way in (-1, 1):
        cross = lambda x0, x1: sorted((way * x0, way * x1))
        slat = lambda key, worn, run='x': (lambda p: (wood(p, '#6a3a32', key, worn, run), p.lift(-step(np.minimum(p.y, p.h - p.y) if run == 'x' else np.minimum(p.x, p.w - p.x), .9, .2) * .08)))
        for i in range(4):                                              # what one sits on: four boards, the foremost worn to the wood
            x0 = a + i * (b - a) / 4
            lo, hi = cross(x0 + .12, x0 + (b - a) / 4 - .12)
            s.box((lo, BENCH - 1.5 + i * -.12, -57), (hi, BENCH + i * -.12, 57), f'timber:#6a3a32', loose=True, on={'up': slat(('seat', way, i), (.46, .34, .24, .14)[i], 'y'), 'side': slat(('edge', way, i), .4 if i == 0 else .1)})
        for i in range(3):                                              # and what one leans on
            y0 = BENCH + .9 + i * 2.5
            lo, hi = cross(b - .9 + i * .25, WI)
            s.box((lo, y0, -57), (hi, y0 + 2.3, 57), f'timber:#6a3a32', loose=True, on={'side': slat(('back', way, i), (.1, .16, .36)[i])})
        lo, hi = cross(a + 1.4, a + 2.0)
        s.box((lo, F, -56), (hi, BENCH - 1.5, 56), 'paint:#39302c', on={'side': lambda p: p.lift(-p.every(8, 1.4, 'x') * p.box(2, 3, p.w - 2, p.h - 2, .2) * .2)}, skip=('up', 'down'))
        for z in (-57.6, 57.6):                                         # a pipe at either end, from the back down to the floor
            o = .9 if z > 0 else -.9
            s.tube([(way * WI, SILL - .2, z + o * .4), (way * (a + 3.4), SILL - .2, z + o * .4), (way * (a + .9), SILL - 1.1, z + o * .4), (way * a, SILL - 3.6, z + o * .4), (way * a, F, z + o * .4)], .62, POLE, sides=6)
            lo, hi = cross(a + .4, WI)
            s.box((lo, F, min(z, z - o * .5)), (hi, BENCH - 1.2, max(z, z - o * .5)), 'timber:#5c312d', skip=('down',))


def _straps(s: Part) -> None:
    """A rail along either side, and what one holds on to: a strap of webbing and a white ring."""
    for way in (-1, 1):
        x = way * 12.6
        s.tube([(x, 50.6, -57), (x, 50.6, 57)], .5, POLE, sides=6)
        for z in (-57, -19, 19, 57): s.tube([(x, 50.6, z), (x * 1.16, 55.6, z)], .42, POLE, sides=4, ends=False)
        for i, z in enumerate(np.arange(-51, 52, 8.5)):
            lean = (0, 3, -2, 0, 5, 0, -3, 1, 0, 4, -1, 0, 2)[i % 13] * way
            with s.turned(('z', lean, (x, 50.6, 0))):
                s.box((x - .55, 48.3, z - .22), (x + .55, 51.3, z + .22), 'cloth:#8b7d5e', hollow=True)
                ring(s, 'z', (x, 46.6, z), 1.7, .36, 'plastic:#cfc8ae', n=8, sides=4)


def sheet(s: Part, pts, paper: str, lines, frame_: str | None = '#8d8064', worn: float = .12) -> None:
    """Something printed, by its corners from above on the left: {@code lines}: what, how far across and down (parts), how large, in which ink."""
    def on(p):
        p.fill(tone(paper), .5).be('paper'), p.lift((p.cloud(9, 'foxed', octaves=3) - .5) * .07), p.lay('#8a7350', step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) + (p.cloud(7, 'edge', octaves=3) - .5) * 9, 5, 0) * .35)
        for word, x, y, size, ink in lines: words(p, word, p.w * x, p.h * y, size, ink, False, worn=worn, strength=.95, gap=size * .12)
        if frame_: frame(p, 1, 1, p.w - 1, p.h - 1, 1.6, 0), p.lay(tone(frame_), 1 - p.box(2.2, 2.2, p.w - 2.2, p.h - 2.2, .2), .5, of='brass')
    s.quad(pts, 'paper', on=on, detail=3, shade=True, name=f'sheet {lines[0][0]}')


ADS = (((-50, 15, '#b9ae8c', (('汐見温泉', .5, .36, 15, '#7c4a40'), ('海を見ながら一ト風呂', .5, .76, 6.4, '#55504a'))), (-30, 11, '#aeb09a', (('貸間あり', .5, .34, 11, '#3f4a50'), ('狐坂下ル 卯月荘', .5, .74, 6, '#55504a'))),
        (-9, 16, '#8fa0a2', (('月夜の遊覧船', .5, .38, 13, '#2c3b44'), ('汐見桟橋ヨリ毎夜', .5, .77, 6.4, '#3c4a50'))), (20, 12, '#b8a67e', (('ラムネ', .5, .4, 17, '#4a6a70'), ('冷エテヰマス', .5, .8, 6.4, '#6a4a3c'))),
        (44, 15, '#bdb69a', (('終電ニ乗リ遅レヌヤウ', .5, .36, 8.4, '#45423c'), ('お忘れ物は車掌まで', .5, .74, 7.4, '#7c3f37')))),
       ((-46, 14, '#a9a58c', (('猫屋敷醤油', .5, .38, 13.4, '#3c3630'), ('一滴デ旨イ', .5, .78, 7, '#7c3f37'))), (-22, 12, '#b3a88a', (('歯科', .32, .46, 15, '#3f5a58'), ('二階', .78, .46, 8, '#55504a'))),
        (4, 16, '#c0b79a', (('次ハ', .18, .46, 8, '#55504a'), ('きさらぎ', .62, .46, 13, '#3c3a36'))), (48, 13, '#9ba18e', (('夜ハ静カニ', .5, .46, 11, '#4a463e'),))))


def _papers(s: Part) -> None:
    """What was advertised last, over the windows, one a side gone from its frame; her number and the rules at either end."""
    y0, y1 = HEAD + 1.0, 52.6
    for way, all_ in zip((-1, 1), ADS):
        x = way * (WI - .12)
        for z, wide, paper, lines in all_:
            a, b = z - wide / 2, z + wide / 2
            sheet(s, [(x, y1, b), (x, y0, b), (x, y0, a), (x, y1, a)] if way < 0 else [(x, y1, a), (x, y0, a), (x, y0, b), (x, y1, b)], paper, lines)
    for end in (-1, 1):
        z = end * (END_IN - .12)
        for x0, x1, paper, lines in ((-9, -1.4, '#a8a088', (('運転中話シ', .5, .32, 6.4, '#3c3630'), ('カケヌコト', .5, .7, 6.4, '#3c3630'))), (1.0, 9, '#3d2b28', ((NUMBER, .5, .5, 11, '#c9c0a2'),))):
            q = [(x0, 53.4, z), (x0, 49.4, z), (x1, 49.4, z), (x1, 53.4, z)]
            sheet(s, q if end < 0 else [q[3], q[2], q[1], q[0]], paper, lines, None, .04)


def _umbrella(s: Part) -> None:
    """Hung over the pipe by whoever sat there last."""
    x, z = SEAT[0] + 2.0, 58.9
    s.tube([(x + 1.5, SILL - 1.2, z), (x + 1.3, SILL + .9, z), (x, SILL + 1.3, z), (x - .9, SILL + .2, z), (x - 1.0, SILL - 4, z)], .34, 'timber:#4b3226', sides=5)
    s.cyl('y', (x - 1.0, z), 1.0, 20.0, SILL - 3.6, 'cloth:#2f3338', sides=7, r2=.5, on=lambda p: p.lift(-p.every(5, 1, 'x') * .14)), s.cyl('y', (x - 1.0, z), .25, 18.4, 20.0, 'steel', sides=4)


def _stand(s: Part, end: int) -> None:
    """Where her driver stood: the controller's drum with its brass handle, the brake's pipes, and a frame of pipe with a board on it."""
    z = lambda d: end * d
    span = lambda a, b: sorted((z(a), z(b)))
    x = 6.6 * end                                                       # on his left, whichever way she goes
    s.cyl('y', (x, z(95.4)), 4.5, F, 37.4, 'paint:#6f777b', sides=12, caps=(False, True), on=lambda p: (p.lift(-step(np.abs(p.y - 6), .6, .2) * .14), p.lift(-step(np.abs(p.y - p.h + 7), .6, .2) * .14), rust(p, step(p.y, p.h - 6, p.h) * .8, 'drum', .5)),
          cap=lambda p: (p.lay('#33302c', p.disc(p.w / 2, p.h / 2, p.w * .38) * .9), [p.lay('#b9b199', p.disc(p.w / 2 + math.cos(t) * p.w * .3, p.h / 2 + math.sin(t) * p.h * .3, .8)) for t in np.arange(0, 6, .7)]))
    s.cyl('y', (x, z(95.4)), 1.0, 37.4, 39.0, 'brass_old', sides=8)
    s.box(tuple(np.minimum((x - 3.4, 38.4, z(94.8)), (x + .6, 39.4, z(96.0)))), tuple(np.maximum((x - 3.4, 38.4, z(94.8)), (x + .6, 39.4, z(96.0)))), 'brass_old')
    s.cyl('y', (x - 2.9, z(95.4)), .75, 39.4, 41.6, 'timber:#4b3226', sides=6)
    b = -7.4 * end
    for i, (dx, top) in enumerate(((-1.6, 33.6), (0, 36.6), (1.6, 30.6))): s.tube([(b + dx, F, z(97.4)), (b + dx, top, z(97.4)), (b + dx * .3, top + 1.2, z(97.2))], .5, ('browned', 'brass_old', 'iron')[i], sides=6)
    s.cyl('y', (b, z(97.0)), 1.5, 37.0, 38.6, 'brass_old', sides=8), s.tube([(b, 38.4, z(97.0)), (b + 3.6 * end, 39.0, z(95.6))], .5, 'brass_old', sides=5)
    for w in (-7.8, 7.8): s.tube([(w, F, z(87.6)), (w, 57.2, z(87.6))], .62, POLE, sides=6)
    for y in (34.6, 46.0): s.tube([(-7.8, y, z(87.6)), (7.8, y, z(87.6))], .5, POLE, sides=6)
    lo, hi = span(87.1, 88.1)
    s.box((-7.0, 46.6, lo), (7.0, 54.4, hi), 'paint:#5b6265', loose=True)
    zz = z(87.0)
    q = [(-6.2, 53.8, zz), (-6.2, 47.2, zz), (6.2, 47.2, zz), (6.2, 53.8, zz)]
    sheet(s, q if end < 0 else [q[3], q[2], q[1], q[0]], '#b7ae92', (('お降りの方は', .5, .22, 8.4, '#4b3a34'), ('綱をお引き下さい', .5, .5, 8.0, '#7a3a33'), ('終点デハ必ズ御降車下サイ', .5, .8, 5.0, '#4b3a34')), None)
    # The cord for the bell, along under the ceiling to where he stood.
    if end > 0: s.tube([(3.4, 57.6, -86), *[(3.4, 57.0 if i % 2 else 57.7, zz) for i, zz in enumerate((-58, -43, -29, -14, 0, 14, 29, 43, 58))], (3.4, 57.6, 86)], .2, 'cloth:#a08a5c', sides=3)


# --- What one looks through, what moves, what shines ------------------------------------------------------------------------------


def _pane(key, sash: bool = True, drop: bool = False):
    """A window in two halves, in frames of aluminium: clear, but for dust in the corners and a streak of sky."""
    def on(p):
        half = p.h * .47
        u = np.minimum(p.x, p.w - p.x)
        v = np.minimum.reduce([p.y, p.h - p.y] + ([np.abs(p.y - half)] if sash else []))
        n = p.cloud(5, 'dust', key, octaves=4)
        low = np.where(p.y < half, half - p.y, p.h - p.y) if sash else p.h - p.y
        dirt = step(np.clip(1 - u / 11, 0, 1) * np.clip(1 - low / 9, 0, 1) * 1.3 + np.clip(1 - low / 4, 0, 1) * .5 + n * .5 - .4, .5, .54)
        d = np.floor(p.x) + np.floor(p.y) - np.floor(p.w * .5)
        shine = ((d >= 0) & (d < 1) & (p.y > 4) & (p.y < p.h * .36)) | ((d == 3) & (p.y > 4) & (p.y < p.h * .24))
        p.fill('#b7c0b8', of='glass'), p.lay('#a59f88', dirt, of='glass')
        bars = (u < 2.2) | (v < 1.6)
        p.lay(tone(ALU), bars * 1.0, .5, of='steel'), p.lift(((u > 1.4) & (u < 2.2) | (v > .9) & (v < 1.6)) * -.1)
        keep = np.maximum(np.maximum(dirt, shine), bars)
        if drop: keep = np.where(p.y > half + 1.6, np.maximum(bars * (p.y < half + 2.6), 0) + (u < 1.2), keep)     # let down into her side
        p.cut(keep < .5)
    return on


def glass(old: bool = False) -> Part:
    s = Part('glass', dirt=0)
    for way in (-1, 1):
        x = way * (W - .75)
        for i, (a, b) in enumerate([*WINDOWS, CAB, (-CAB[1], -CAB[0])]):
            y0, y1, a, b = SILL - .3, HEAD + .3, a - .3, b + .3
            s.quad([(x, y1, b), (x, y0, b), (x, y0, a), (x, y1, a)] if way > 0 else [(x, y1, a), (x, y0, a), (x, y0, b), (x, y1, b)], 'glass', on=_pane((way, i), i < 6, (way, i) == (1, 4)), both=True, shade=False, name=f'pane {way} {i}')
    for end in (-1, 1):
        z, (a, b) = end * (END - 1.2), AHEAD
        q = [(a - .3, HEAD + .3, z), (a - .3, SILL - .3, z), (b + .3, SILL - .3, z), (b + .3, HEAD + .3, z)]
        s.quad(q if end > 0 else [q[3], q[2], q[1], q[0]], 'glass', on=_pane(('f', end), False), both=True, shade=False, name=f'ahead {end}')
        for way in (-1, 1):
            (x0, z0), (x1, z1) = ((x, corner(x)) for x in BESIDE)
            n = np.array([END - BEVEL, W - FACE]) / math.hypot(END - BEVEL, W - FACE) * 1.0
            q = [(way * (x - n[0]), y, end * (zz - n[1])) for (x, zz), y in (((x0, z0), HEAD + .3), ((x0, z0), SILL - .3), ((x1, z1), SILL - .3), ((x1, z1), HEAD + .3))]
            s.quad(q if way * end > 0 else [q[3], q[2], q[1], q[0]], 'glass', on=_pane(('c', end, way), False), both=True, shade=False, name=f'corner {end} {way}')
    return s


def leaf(old: bool = False) -> Part:
    """A door, on her left and ahead, drawn shut; it slides towards her middle. The others are this one turned and moved."""
    s = Part('leaf')
    (x0, x1), (z0, z1) = LEAF, DOOR

    def on(out):
        def paint(p):
            if out: coat(p, 'leaf')
            else: wood(p, MAROON, 'leaf', .12, 'y')
            frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2, .9, .12)
            a, b, top, low = 5, p.w - 5, 5, p.h * .56
            if out: p.lay(tone(ROUGE), step(p.y, p.h * .62, p.h * .62 + .5), .5, of='paint')
            panel(p, 6, p.h * .67, p.w - 6, p.h - 5, None, -.07)
            if out: rust(p, step(p.y, p.h - 7, p.h) * .8, 'leaf', .5)
            for k in range(3):
                l, r = a + (b - a) * k / 3 + .9, a + (b - a) * (k + 1) / 3 - .9
                m = p.box(l, top, r, low, .1)
                d = np.floor(p.x) + np.floor(p.y) - 20 - k * 2
                keep = ((d >= 0) & (d < 1) & (p.y < p.h * .26)) | (p.y > low - 2)
                p.lay('#a8b0a6', m, of='glass'), p.cut(m * (1 - keep))
            g = p.w * (.1 if out else .9)
            p.lay('#8d7440', p.box(g - 1.1, p.h * .42, g + 1.1, p.h * .6, .3), of='brass')
        return paint
    s.box((x0, F + .1, z0 - .4), (x1, LINTEL + .6, z1 + .4), {'east': 'tramcoat', 'all': 'timber:#5c312d'}, on={'east': on(True), 'west': on(False)}, hollow=True)
    return s


def lamps(lit: bool) -> Part:
    """Three under her ceiling: a bowl of milk glass in a ring of brass."""
    s = Part('lamps_on' if lit else 'lamps_off', dirt=0)
    for z in (-43.5, 0, 43.5):
        s.cyl('y', (0, z), 4.2, 57.0, 58.9, 'brass_old', sides=14, caps=(True, False))
        s.cyl('y', (0, z), 2.0, 54.9, 57.0, 'glow:#f2d9a0' if lit else 'plastic:#bdb59a', sides=12, r2=3.7, caps=(True, False), lit=15 if lit else 0, detail=1.5)
    return s


def lights(lit: bool) -> Part:
    """What she is seen by: the lamp ahead, where it says where she goes, and two red ones behind."""
    s = Part('lights_on' if lit else 'lights_off', dirt=0)
    for end in (-1, 1):
        on, tail = lit and end > 0, lit and end < 0
        z = lambda d: end * (END + d)
        a, b = sorted((z(2.1), z(2.9)))
        s.cyl('z', LAMP, 3.5, a, b, 'glow:#fff0c4' if on else 'plastic:#a9aa9c', sides=14, r2=None, lit=15 if on else 0, detail=2,
              cap=lambda p, on=on: None if on else (p.lay('#7d8482', p.disc(p.w * .5, p.h * .5, p.w * .36) * .6, of='glass'), p.lay('#c9cdc2', p.disc(p.w * .36, p.h * .36, p.w * .1) * .7)))
        a, b = sorted((z(1.1), z(1.35)))
        s.box((BOARD[0], BOARD[1], a), (BOARD[2], BOARD[3], b), 'glow:#f0e2b6' if on else 'plastic:#a79f86', lit=15 if on else 0, skip=('north' if end > 0 else 'south',))
        for way in (-1, 1):
            cx, cz = at_bevel(TAILS)
            n = np.array([END - BEVEL, 0, W - FACE]); n = n / np.linalg.norm(n)
            with s.turned(('y', math.degrees(math.atan2(way * n[0], end * n[2])), (0, 0, 0)), move=(way * cx, 21.4, end * cz)):
                s.cyl('z', (0, 0), 1.45, .9, 1.7, 'glow:#d8402f' if tail else 'plastic:#5f2a25', sides=10, lit=15 if tail else 0, detail=2, caps=(False, True))
    return s


PARTS = {'shell': shell, 'roof': roof, 'under': under, 'within': within, 'fittings': fittings, 'glass': glass, 'leaf': leaf,
         'lamps_off': lambda: lamps(False), 'lamps_on': lambda: lamps(True), 'lights_off': lambda: lights(False), 'lights_on': lambda: lights(True)}


def write(assets: Path, name: str, s: Part) -> list[Path]:
    from .export import model_json
    s.bake()
    texture, path = assets / 'textures/block/tram' / f'{name}.png', assets / 'models/block/tram' / f'{name}.json'
    model = s.models(BLOCK + name, free=True)[0, 0, 0]
    model['render_type'] = 'minecraft:cutout_mipped' if s.clear else 'minecraft:solid'
    few.save(s.sheet, texture)
    path.write_text(model_json(model), encoding='utf-8')
    return [path, texture, *stuff.write(texture, s.maps)]


def export(root: Path, only=(), say=lambda line: None) -> list[Path]:
    from .export import assets
    a = assets(root, 'ark', 'apoc_ark')
    for d in ('models', 'textures'): (a / d / 'block/tram').mkdir(parents=True, exist_ok=True)
    out = []
    for name, make in PARTS.items():
        if only and name not in only: continue
        few.fresh()
        s = make()
        out += write(a, name, s)
        say(f'{name}: {len(s.models("x", free=True)[0, 0, 0]["quads"])} quads, {s.sheet.size[0]} x {s.sheet.size[1]}')
    few.fresh()
    return out


if __name__ == '__main__':
    import sys
    export(Path(__file__).resolve().parents[3], sys.argv[1:], print)
