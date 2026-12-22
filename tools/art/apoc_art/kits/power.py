"""What runs on a current or tells one something: lamps, sirens and cameras, generators, racks and radios, dials, boards, signs.

A lamp is a lens, what is behind it, and what holds it. Lit, the lens glows by itself and falls off to its rim; off, it is
dull glass with dust on what faces up; broken, there are shards and a bare fitting. A screen's picture glows with its scan
lines, a dead one holds a dusty reflection. Hospital, army and port signs carry pictures, never words, never a red cross.
"""
from __future__ import annotations

import math
from typing import Callable

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, MOSS, RUST, STEEL, mat, tone
from ..solid import Mat
from ..surface import SS, Paint, Tone, step
from . import makes
from .barriers import Solid as _Solid
from .barriers import loft, prism

ARMY, PALE_ARMY, IRONY = 'coat:#5a5f49', 'coat:#74775f', 'coat:#3c4140'
STATES = ('on', 'off', 'broken')


# --- This file's own materials --------------------------------------------------------------------------------------


def _hammered(colour: str) -> Paint:
    """Hammer-tone enamel: small soft dimples close together, as on old instruments."""
    p = Paint(2, 2, 'hammer', colour).fill(tone(colour), .5)
    n = p.cloud(2.6, 'dimple', octaves=2)
    p.lift((n - p.shift(n, .7, .7)) * .1)
    p.lift((p.cloud(28, 'broad', octaves=2) - .5) * .07)
    p.lay(RUST, p.patches(.012, 6, 'blister', edge=.04) * .8, .4)
    return p


def _cork() -> Paint:
    p = Paint(2, 2, 'cork').fill(Tone('#5d4a35', '#7c6447', '#967b58', '#ab906b'), .55)
    p.lift((p.cloud(2.2, 'grain', octaves=2) - .5) * .1 + (p.cloud(24, 'sun', octaves=2) - .5) * .09)
    p.lay('#57442f', p.spots('bark', count=60, size=(.3, .7)) * .5)
    return p


def _prismatic() -> Paint:
    """A ceiling light's plastic: small pyramids, yellowed."""
    p = Paint(2, 2, 'prismatic').fill(Tone('#7f8480', '#a2a69e', '#bfc1b6', '#d5d5c8'), .6)
    p.lift((p.every(2, .9, 'x', .5) + p.every(2, .9, 'y', .5) - .9) * .035)
    p.lay('#a3946a', p.patches(.35, 18, 'yellowed', edge=.6) * .22)
    return p


def _optic() -> Paint:
    """Thick old lens glass: green in its depth, a light over it."""
    p = Paint(2, 2, 'optic').fill(Tone('#2c3b38', '#4a5f59', '#6f877e', '#9bb0a5', '#c6d3c6'), .45)
    p.lift((p.cloud(18, 'in', octaves=2) - .5) * .1)
    p.lay(DUST, p.patches(.4, 14, 'dust', edge=.6) * .25, .6)
    return p


OWN = {
    'cork': lambda: Mat(_cork, edge=.03, grime=.5),
    'prismatic': lambda: Mat(_prismatic, edge=.04, grime=.35),
    'optic': lambda: Mat(_optic, edge=.06, grime=.35, ao=.4),
    'alu': lambda: Mat(lambda: materials._steel(Tone('#525957', '#757c79', '#969b96', '#b0b3ab', '#c6c7bc'), 'alu', .52, 0), edge=.05, grime=.4),
    'mesh': lambda: Mat(lambda: materials._steel(materials.IRON, 'mesh', rust=.02), edge=.05, grime=.3),
    'pipe': lambda: Mat(lambda: materials._steel(Tone('#43302a', '#644739', '#85604c', '#a58068', '#c3a58c'), 'pipe', .5, 0), edge=.06, grime=.45),
    'oldbrass': lambda: Mat(lambda: materials._steel(Tone('#3a3425', '#5b5139', '#7a6f50', '#978b69', '#b8ae8c'), 'oldbrass', .5, 0), edge=.06, grime=.45),
    'flue': lambda: Mat(lambda: materials._steel(Tone('#312d2a', '#4b443e', '#665c52', '#817667', '#a09582'), 'flue', .45, .05), edge=.05, grime=.45),
}
MADE: dict[str, Mat] = {}


def own(name: str) -> Mat:
    """This family's paints by name; all else as everywhere. {@code coat:} is army and machine paint, hard, less rusted than
    {@code paint:}; {@code calm:} the same on frames too thin for its chips; {@code hammer:} instrument enamel; {@code milk:}
    dead lamp glass."""
    if name not in MADE:
        kind, _, colour = name.partition(':')
        if name in OWN:
            MADE[name] = OWN[name]()
        elif kind == 'coat':
            MADE[name] = Mat(lambda: materials._paint(tone(colour), 'power' + colour, rust=.006), edge=.08, chip=STEEL, chips=.12, grime=.5)
        elif kind == 'calm':
            MADE[name] = Mat(lambda: materials._paint(tone(colour), 'calm' + colour, rust=0), edge=.07, chip=STEEL, chips=.06, grime=.5)
        elif kind == 'hammer':
            MADE[name] = Mat(lambda: _hammered(colour), edge=.07, chip=RUST, chips=.2, grime=.5)
        else:
            MADE[name] = mat(name)
    return MADE[name]


def all_colours(s) -> None:
    """Lays the sheet out again in all its colours. {@code Solid._pack} picks 255 for the whole of it by area, which turns a
    small thing of another hue (a hazard stripe, a lamp, a crystal) into the nearest brown, and speckles the rest."""
    from PIL import Image
    if s.clear: return
    sheet = Image.new('RGB', s.sheet.size, s.sheet.convert('RGB').getpixel((0, 0)))
    for pa in s.patches:
        im, (x, y) = pa.image.convert('RGB'), pa.uv[:2]
        for dx, dy in ((-1, -1), (1, -1), (-1, 1), (1, 1), (-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)): sheet.paste(im, (int(x) + dx, int(y) + dy))
    s.sheet = sheet.convert('RGBA')


def weld(quads: list) -> None:
    """Corners that all but meet become one, so that no daylight sparkles along the seams of a bent skin."""
    seen: dict = {}
    for quad in quads:
        for point in quad['points']:
            cell = [math.floor(c / .04) for c in point[:3]]
            near = next((q for a in (0, -1, 1) for b in (0, -1, 1) for c in (0, -1, 1) for q in seen.get((cell[0] + a, cell[1] + b, cell[2] + c), ())
                         if max(abs(q[i] - point[i]) for i in range(3)) < .016), None)
            if near: point[:3] = near
            else: seen.setdefault(tuple(cell), []).append(point[:3])


class Solid(_Solid):
    def bake(self, mats=None):
        super().bake(mats or own), all_colours(self)
        return self

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        for m in out.values(): weld([q for holder in (m, *m.get('parts', [])) for q in holder.get('quads', [])])
        return out


# --- Shapes for all of them -----------------------------------------------------------------------------------------


def front(s, x0, y0, x1, y1, z, mat, on=None, **kw) -> None:
    """A lone face that looks north."""
    s.quad([(x1, y1, z), (x1, y0, z), (x0, y0, z), (x0, y1, z)], mat, on=on, **kw)


def disc(s, axis: str, way: int, centre, at: float, r: float, mat, on=None, sides: int = 10, **kw) -> None:
    """A lone round face across an axis, that looks along it ({@code way} 1) or against it (-1)."""
    n = len(s.patches)
    lo, hi = (at, at + .01) if way < 0 else (at - .01, at)
    s.cyl(axis, centre, r, lo, hi, mat, sides=sides, cap=on, caps=(way < 0, way > 0), hollow=True, **kw)
    del s.patches[n:n + sides]


def hoop(s, c, a, b, mat, n: int = 8, inward: bool = False, on=None, both: bool = False, turn: float = .5, **kw) -> None:
    """The skin between two circles about an axis along z, each (radius, z): it looks out, or in, or both ways."""
    for i in range(n):
        t0, t1 = (2 * math.pi * (i + turn + k) / n for k in (0, 1))
        at = lambda t, r, z: np.array([c[0] + r * math.cos(t), c[1] + r * math.sin(t), z])
        q = [at(t0, *a), at(t0, *b), at(t1, *b), at(t1, *a)]
        m = (t0 + t1) / 2
        out = np.array([math.cos(m), math.sin(m), 0]) * (-1 if inward else 1)
        if abs(a[1] - b[1]) < 1e-6:
            out = np.array([0, 0, 1. if inward else -1.])
        if np.cross(q[1] - q[0], q[3] - q[0]) @ out < 0:
            q = q[::-1]
        s.quad([tuple(v) for v in q], mat, on=(lambda p, i=i: on(p, i)) if on else None, both=both, **kw)


def ring(s, axis: str, centre, r: float, thick: float, mat, n: int = 8, sides: int = 3, arc: float = 360, start: float = 0) -> None:
    """A hoop of wire round an axis, or a part of one."""
    k = 'xyz'.index(axis)
    a, b = [i for i in range(3) if i != k]
    pts = []
    for i in range(n + 1):
        t, q = math.radians(start + arc * i / n), list(centre)
        q[a] += r * math.cos(t)
        q[b] += r * math.sin(t)
        pts.append(tuple(q))
    if arc == 360:
        mid = tuple((u + v) / 2 for u, v in zip(pts[0], pts[1]))
        pts = [mid, *pts[1:], mid]
    s.tube(pts, thick, mat, sides=sides, ends=False)


def wire(s, *pts, r: float = .16, mat: str = 'rubber', sides: int = 3) -> None:
    s.tube(pts, r, mat, sides=sides, ends=False)


def slack(a, b, sag: float, n: int = 4) -> list:
    """Points of a cable that hangs from a to b."""
    a, b = np.array(a, float), np.array(b, float)
    return [tuple(a + (b - a) * t + np.array([0, -4 * sag * t * (1 - t), 0])) for t in np.linspace(0, 1, n + 1)]


def elbow(s, x: float, y: float) -> None:
    """The fitting with a lid where a conduit goes into the wall."""
    s.box((x - .75, y, 14.7), (x + .75, y + 1.7, 16), 'zinc', {'north': lambda p: (panel(p, .5, .5, p.w - .5, p.h - .5, None, .08), bolt(p, p.w / 2, .9, .4), bolt(p, p.w / 2, p.h - .9, .4))})


# --- Light ----------------------------------------------------------------------------------------------------------


def burn(p, d, rim: str, mid: str, hot: str, core: float = .45) -> None:
    """A lit glass: hot where {@code d} is 0, its own colour further out, dark at the rim, where d is 1."""
    p.fill(rim)
    p.lay(mid, step(d, 1.05, .5))
    p.lay(hot, step(d, core + .25, core * .3))


def middle(p, cx=.5, cy=.5) -> np.ndarray:
    """How far from the face's middle, 1 at its edge."""
    return np.hypot((p.x / p.w - cx) * 2, (p.y / p.h - cy) * 2)


def dusty(p, much: float = .5, frm: str = 'down') -> None:
    """Dust that has settled low on a glass, or all over."""
    n = p.cloud(6, 'dusty', octaves=3)
    g = {'down': p.y / p.h, 'up': 1 - p.y / p.h, 'all': np.full_like(p.x, .6)}[frm]
    p.lay(DUST, np.clip(g * .9 + (n - .5) * .7, 0, 1) * much, .45)


def star(p, cx: float, cy: float, r: float, rays: int = 7, seed: int = 0, hole: float = .16, light: str = '#aebab4') -> None:
    """Where something hit a glass: a hole, cracks out from it, a ring or two of cracks round it."""
    g = p.rng('star', seed)
    a = np.sort((np.arange(rays) + .75 * g.random(rays)) / rays * 2 * np.pi)
    k = r * (.6 + .6 * g.random(rays))
    tip = [(cx + math.cos(t) * v, cy + math.sin(t) * v) for t, v in zip(a, k)]
    near = [(cx + math.cos(t) * r * hole * (1.6 + g.random()), cy + math.sin(t) * r * hole * (1.6 + g.random())) for t in a]
    m = p.draw(lambda d, at: ([d.line([at(cx, cy), at(*q)], fill=255, width=2) for q in tip], d.line([at(*q) for q in (*near, near[0])], fill=255, width=2)))
    p.lift(-p.shift(m, .4, .4) * .1), p.lay(light, m * .7)
    if hole:
        pts = [(cx + math.cos(t) * r * hole * (.6 + .7 * g.random()), cy + math.sin(t) * r * hole * (.6 + .7 * g.random())) for t in a]
        p.lay('#101415', p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255)))


def jagged(side: str = 'top', deep: float = .5, seed: int = 0):
    """Cuts a glass off in points, so much of it gone from that side."""
    def on(p):
        g = p.rng('jagged', seed)
        along, across, w, h = (p.x, p.y, p.w, p.h) if side in ('top', 'foot') else (p.y, p.x, p.h, p.w)
        n = max(3, round(w / 3.2))
        xs, ys = np.linspace(0, w, n + 1), h * np.clip(deep + (g.random(n + 1) - .5) * .75 * np.where(np.arange(n + 1) % 2, 1, -.6), .05, .95)
        line = np.interp(along, xs, ys)
        gone = across < line if side in ('top', 'left') else across > h - line
        p.lift(step(np.abs(across - (line if side in ('top', 'left') else h - line)), 1.1, .2) * .16)
        p.cut(gone)
    return on


def view(k, id: str, s, pitch: float = 30, up: float = 0, scale: float | None = None, turn: float = 225) -> None:
    """An item seen from another side than most: from below for what hangs under a ceiling."""
    d = s.view()
    d['gui'] = {'rotation': [pitch, turn, 0], 'translation': [0, up, 0], 'scale': [scale or d['gui']['scale'][0]] * 3}
    path = k.assets / f'models/item/{id}.json'
    import json
    k.json(f'models/item/{id}.json', {**json.loads(path.read_text(encoding='utf-8')), 'display': d})


# --- Lamps ----------------------------------------------------------------------------------------------------------


def _batten(state: str, n: int = 0) -> Solid:
    """A workshop's twin-tube light: an enamelled trough on two stems, green over, white under; two wires keep things off its
    tubes. {@code n} 1: its second tube is dying."""
    s = Solid(f'industrial_lamp_{state}{n or ""}', ground=False, dirt=.8)
    on, broken = state == 'on', state == 'broken'
    green, white = 'enamel:#4c5c52', 'enamel:#b9bcb0'
    for x in (4, 12):                                                   # ceiling roses, and the stems of those that still hold
        s.cyl('y', (x, 8), 1.1, 15.4, 16, 'zinc', sides=6, caps=(True, True))
        if not (broken and x == 12): s.cyl('y', (x, 8), .36, 14, 15.4, 'zinc', sides=4, caps=(False, False))

    def lamp():
        def outside(p):
            weep(p, (p.w * .2, p.w * .75), 0, (3, 7), strength=.5), p.lift(step(p.y, p.h * .5, 0) * .03)

        def inside(p):                                                  # white enamel in the light of the tube just under it
            if on: burn(p, np.abs(p.y / p.h - .55) * 1.5 + np.abs(p.x / p.w - .5) ** 4 * 5, '#8d8f7e', '#c9c8b2', '#ece9d3', .3)
            else: p.lift(-.03), p.lay(GRIME, p.patches(.2, 9, 'soot', edge=.4) * .3)
        glow = dict(lit=12, shade=False) if on else {}
        for a, b in ((-1, 0), (1, 0)):
            zi, zo = 8 + a * 1.1, 8 + a * 3.1
            q = [(1.3, 14.2, zi), (1.3, 12.2, zo), (14.7, 12.2, zo), (14.7, 14.2, zi)]
            s.quad(q if a > 0 else q[::-1], green, outside)
            q = [(1.3, 13.95, zi - a * .1), (1.3, 12.2, zo - a * .3), (14.7, 12.2, zo - a * .3), (14.7, 13.95, zi - a * .1)]
            s.quad(q[::-1] if a > 0 else q, white, inside, **glow)
            s.box((1.3, 11.95, min(zo, zo - a * .35)), (14.7, 12.25, max(zo, zo - a * .35)), green, skip=('west', 'east'))
        s.box((1.3, 13.9, 6.9), (14.7, 14.2, 9.1), {'up': green, 'down': white}, only=('up', 'down'), on={'up': lambda p: dusty(p, .7, 'all'), 'down': inside if on else None})
        s.box((3, 13.1, 7.3), (13, 13.9, 8.7), white, skip=('up',), on={'side': lambda p: None})     # the ballast's cover
        for x0, x1 in ((1, 1.3), (14.7, 15)):
            prism(s, 'x', [(4.8, 11.95), (6.9, 14.3), (9.1, 14.3), (11.2, 11.95)], x0, x1, green, end_on=lambda p: (bolt(p, p.w / 2, 2, .7), weep(p, (p.w * .5,), 2, (2, 4), strength=.4)))

    def tube_(z, x0=2.0, x1=14.0, how='on'):
        def lit(p):
            e = np.minimum(p.y, p.h - p.y)
            p.fill('#f0ecd8' if how == 'on' else '#cfc4a2')
            p.lay('#8f7350' if how == 'on' else '#4e4032', step(e, 3 if how == 'on' else 7, .4) * .85)
        live = how in ('on', 'dying')
        s.cyl('x', (12.45, z), .5, x0, x1, 'glow:#efe9d2' if live else 'plastic:#a3a69c', sides=6, caps=(False, False), on=lit if live else lambda p: p.lay('#3c3d39', step(np.minimum(p.y, p.h - p.y), 3, .5) * .7),
              **(dict(lit=15 if how == 'on' else 8, shade=False) if live else {}))

    def fittings():
        for z in (6.6, 9.4):
            for x in (1.3, 13.9): s.box((x, 11.9, z - .5), (x + .8, 13.4, z + .5), 'plastic:#b3b0a2', skip=('up', 'west' if x < 8 else 'east'))
        for x in (4.8, 11.2):                                           # the guard
            wire(s, (x, 12.1, 5.0), (x, 11.35, 6), (x, 11.2, 8), (x, 11.35, 10), (x, 12.1, 11.0), r=.12, mat='zinc')
    if not broken:
        lamp(), fittings()
        tube_(6.6, how=state), tube_(9.4, how='dying' if n else state)
        wire(s, (13.2, 14.1, 8.4), (13.7, 15.2, 8.2), (13.9, 16, 7.4))
        return s
    with s.turned(('z', -13, (4, 15.4, 8)), ('x', 4, (8, 14, 8))):      # one stem has let go; a tube still flickers in it
        lamp(), fittings(), tube_(6.6, how='dying')
        with s.turned(('z', -72, (1.9, 12.5, 9.4)), ('y', 10, (1.9, 12.5, 9.4))):
            s.cyl('x', (12.45, 9.4), .5, 2.0, 6.8, 'plastic:#a3a69c', sides=6, caps=(False, False), hollow=True, on=jagged('top', .3, 3))
    for a, b, z in ((12.3, 11.4, 7.6), (11.8, 12.7, 8.3)): wire(s, (a, 15.4, z), (a + (b - a) * .3, 14.4, z + .2), (b, 13.8, z - .3), r=.1)
    return s


@makes('industrial_lamp')
def industrial_lamp(k):
    on, dying = _batten('on'), _batten('on', 1)
    k.solid('industrial_lamp_on_b', dying)
    k.states('industrial_lamp', {'state=on': on, 'state=off': _batten('off'), 'state=broken': _batten('broken')})
    k.state('industrial_lamp', {'state=on': ['industrial_lamp_on'] * 4 + ['industrial_lamp_on_b'], 'state=off': 'industrial_lamp_off', 'state=broken': 'industrial_lamp_broken'})
    view(k, 'industrial_lamp', on, -30, -4)
    k.show('lamps under a ceiling', *[('minecraft:smooth_stone', x, 1, z) for x in range(5) for z in range(3)], *[(f'industrial_lamp[facing=north,state={x}]', i * 2, 0, 1) for i, x in enumerate(('on', 'broken', 'off'))])


def _flood_head(s: Solid, state: str) -> None:
    """A halogen work light about (0, 0, 0): a yellow box with fins, a bowl of tin behind the glass, bars before it."""
    yellow = 'coat:#99824e'
    prism(s, 'x', [(-1.5, -2.3), (-1.5, 2.3), (1.0, 1.9), (1.7, 1.1), (1.7, -1.1), (1.0, -1.9)], -2.7, 2.7, yellow, skip=(0,), end_on=lambda p: scratch(p, 2, 6, 6, 4.6))
    for x in (-1.1, 1.1): s.box((x - .18, -1.4, 1.7), (x + .18, 1.4, 2.4), IRONY, skip=('north', 'down'))
    # the door that holds the glass
    for lo, hi in (((-2.9, 1.9, -2.0), (2.9, 2.5, -1.5)), ((-2.9, -2.5, -2.0), (2.9, -1.9, -1.5)), ((-2.9, -1.9, -2.0), (-2.3, 1.9, -1.5)), ((2.3, -1.9, -2.0), (2.9, 1.9, -1.5))):
        s.box(lo, hi, IRONY, skip=('south',))

    def glass(p):
        dx, dy = np.abs(p.x / p.w - .5) * 2, np.abs(p.y / p.h - .5) * 2
        if state == 'on':
            burn(p, np.hypot(dx * .62, dy * .95), '#8f7c54', '#dccb9c', '#fbf6e2', .5)
            p.lay('#fffdf2', p.box(p.w * .16, p.h * .43, p.w * .84, p.h * .57, 1))
            return
        p.fill('#7d8178'), p.lift((dy * dy) * -.12 + np.abs((dx * 4) % 1 - .5) * .08)                  # hammered tin, the tube across it
        p.lay('#4a4d48', p.box(p.w * .12, p.h * .38, p.w * .88, p.h * .64, .6) * .5), p.lay('#b9b8a6', p.box(p.w * .16, p.h * .44, p.w * .84, p.h * .56, .3))
        for x in (.13, .87): p.lay('#57442f', p.box(p.w * x - 1, p.h * .38, p.w * x + 1, p.h * .62, .2))
        if state == 'broken': p.lay('#2b2620', p.patches(.35, 10, 'soot', edge=.5) * .6), p.lay('#4a4d48', p.box(p.w * .4, p.h * .42, p.w * .7, p.h * .58, .4))
        else: p.lay('#8ea3a0', step(np.abs(p.x - p.y * .8 - p.w * .22), 4, 2.6) * .22), dusty(p, .45)
    front(s, -2.3, -1.9, 2.3, 1.9, -1.52, 'plastic:#7d8178', glass, detail=2, **(dict(lit=15, shade=False) if state == 'on' else {}))
    if state == 'broken':
        front(s, -2.3, -1.9, 2.3, 1.9, -1.8, 'glass', jagged('top', .68, 5), detail=2)
    for x in (-.8, .8): s.box((x - .1, -2.2, -2.35), (x + .1, 2.2, -2.15), 'zinc', skip=('up', 'down', 'south'))
    s.box((-2.6, -.1, -2.5), (2.6, .1, -2.35), 'zinc', skip=('west', 'east', 'south'))
    for x in (-3.15, 2.95): s.box((x, -3.1, -.35), (x + .2, .4, .35), 'zinc', skip=('up', 'down'))             # the fork it tilts in, its wing nuts
    for x, way in ((-3.15, -1), (3.15, 1)): s.cyl('x', (0, 0), .5, min(x, x + way * .5), max(x, x + way * .5), IRONY, sides=5, caps=(way < 0, way > 0))
    s.box((-3.15, -3.3, -.35), (3.15, -3.1, .35), 'zinc')
    wire(s, (-1.6, 1.8, .4), (-1.4, 2.8, .4), (1.4, 2.8, .4), (1.6, 1.8, .4), r=.2, mat=IRONY)


def _floodlight(state: str) -> Solid:
    s = Solid(f'floodlight_{state}')
    broken = state == 'broken'
    s.cyl('y', (8, 8), .55, 2.8, 9.2, 'zinc', sides=6, caps=(True, False)), s.cyl('y', (8, 8), .38, 9.2, 12, 'zinc', sides=6, caps=(False, False))
    for y0, y1, r in ((3.4, 4.3, .95), (8.2, 9.3, .95)): s.cyl('y', (8, 8), r, y0, y1, IRONY, sides=6)
    s.cyl('z', (8, 8.8), .3, 6.4, 7.2, IRONY, sides=4)
    for i, a in enumerate((90, 210, 330)):                              # legs, their stays, rubber feet
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        at = lambda r, y: (8 + c * r, y, 8 + d * r)
        s.tube([at(.7, 8.5), at(5.8, .35)], .3, 'zinc', sides=4), s.tube([at(.7, 3.8), at(3.2, 4.5)], .2, 'zinc', sides=4, ends=False)
        with s.turned(('y', -a, (0, 0, 0)), move=at(5.9, 0)): s.box((-.7, 0, -.4), (.5, .7, .4), 'rubber', skip=('down',))
    s.box((3.6, 11.4, 7.6), (12.4, 12, 8.4), 'zinc')
    for x, yaw, tilt in ((4.3, 8, -9), (11.7, -10, -13)):
        if broken and x < 8: yaw, tilt = 21, -58
        drop = 3.0 * (1 - math.cos(math.radians(tilt))) if tilt < -40 else 0
        with s.turned(('x', tilt, (0, -3.2, 0)), ('y', yaw, (0, 0, 0)), move=(x, 15.2, 8)): _flood_head(s, state)
    if broken: wire(s, (4.8, 13, 9), (4.4, 9, 10), (3.6, 6.4, 9.6), r=.18)
    else: wire(s, (4.6, 14.4, 9.6), (5.2, 11, 10.2), (7, 8.6, 9.6), (7.8, 6.6, 9), r=.18)
    wire(s, (11.4, 14.2, 9.7), (10.6, 10.6, 10.4), (8.8, 8, 9.6), (8.2, 6.6, 9), r=.18)
    ring(s, 'z', (8.1, 5.2, 9.2), 1.7, .42, 'rubber', 8)
    s.tube([(9.2, 3.9, 9.5), (10.4, 1.4, 10), (11, .3, 11.4), (13.2, .25, 12)], .22, 'rubber', sides=3, ends=False)
    return s


@makes('floodlight')
def floodlight(k):
    k.states('floodlight', {f'state={x}': _floodlight(x) for x in STATES})


def _clean_panel(state: str) -> Solid:
    """A clean room's ceiling light: an aluminium frame, two tubes behind a sheet of plastic prisms."""
    s = Solid(f'cleanroom_light_panel_{state}', ground=False, dirt=.7)
    on, broken = state == 'on', state == 'broken'
    alu = 'alu'

    s.box((1, 14, 1), (15, 16, 2.1), alu, skip=('up',), on={'down': lambda p: (seam(p, 2.2, 0, 2.2, p.h, .4, .1), seam(p, p.w - 2.2, 0, p.w - 2.2, p.h, .4, .1), bolt(p, 1.1, p.h / 2, .5), bolt(p, p.w - 1.1, p.h / 2, .5))})
    s.box((1, 14, 13.9), (15, 16, 15), alu, skip=('up',), on={'down': lambda p: (seam(p, 2.2, 0, 2.2, p.h, .4, .1), seam(p, p.w - 2.2, 0, p.w - 2.2, p.h, .4, .1), bolt(p, 1.1, p.h / 2, .5), bolt(p, p.w - 1.1, p.h / 2, .5))})
    s.box((1, 14, 2.1), (2.1, 16, 13.9), alu, skip=('up',)), s.box((13.9, 14, 2.1), (15, 16, 13.9), alu, skip=('up',))
    s.box((1, 15.9, 1), (15, 16, 15), 'zinc', only=('up',))

    def sheet(p):                                                       # two tubes show through it as two soft bars
        z = p.y / p.h
        near = np.minimum(np.abs(z - .28), np.abs(z - .72))
        end = np.abs(p.x / p.w - .5) * 2
        if on:
            burn(p, near * 3.4 + step(end, .82, 1.05) * .5, '#a9b5b1', '#d5deda', '#f7fbf6', .42)
            p.lift(-(p.every(2, .8, 'x', .5) + p.every(2, .8, 'y', .5)) * .022)
        else:
            p.lift(step(near, .11, .03) * step(end, .95, .85) * -.05), p.lay('#4d4a40', p.runs('flies', count=9, length=(1, 2.5), width=(.6, 1.2)) * .5)
            p.lay(GRIME, step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 6, 0) * .22), p.lift(.06)
    if not broken:
        s.box((2.1, 14.35, 2.1), (13.9, 14.6, 13.9), 'prismatic', only=('down',), on={'down': sheet}, detail=2, **(dict(lit=15, shade=False) if on else {}))
        return s

    def tray(p):
        p.lift(-.03), [p.lift(step(np.abs(p.y / p.h - z), .1, .02) * .06) for z in (.28, .72)], p.lay('#7a6a4c', p.patches(.12, 9, 'damp', edge=.2) * .4)
        p.lay('#f2efd9', step(np.hypot((p.x / p.w - .5) * .7, (p.y / p.h - .28) * 2), .5, 0) * .5)
    s.box((2.1, 15.5, 2.1), (13.9, 16, 13.9), 'enamel:#b9bbb0', only=('down',), on={'down': tray})
    s.box((3.2, 14.9, 7.2), (12.8, 15.5, 8.8), 'enamel:#b9bbb0', skip=('up',))
    for z in (5.4, 10.6):
        for x in (2.1, 13.2): s.box((x, 14.5, z - .4), (x + .7, 15.5, z + .4), 'plastic:#b3b0a2', skip=('up',))
    s.cyl('x', (14.95, 5.4), .4, 2.8, 13.2, 'glow:#d8d6c0', sides=6, caps=(False, False), lit=13, shade=False, on=lambda p: p.lay('#4e4032', step(np.minimum(p.y, p.h - p.y), 5, .4) * .8))
    with s.turned(('z', -78, (2.3, 14.5, 8)), ('x', 3, (2.3, 14.5, 8))):  # the sheet hangs from the frame's edge, a corner of it gone
        def fallen(p):
            p.lay(GRIME, p.patches(.3, 12, 'grime', edge=.4) * .4)
            p.cut(p.draw(lambda d, at: d.polygon([at(p.w + 1, p.h * .5), at(p.w * .84, p.h * .58), at(p.w * .8, p.h * .74), at(p.w * .56, p.h * .8), at(p.w * .5, p.h + 1), at(p.w + 1, p.h + 1)], fill=255)))
        s.quad([(2.3, 14.5, 2.3), (2.3, 14.5, 13.7), (13.6, 14.5, 13.7), (13.6, 14.5, 2.3)], 'prismatic', fallen, both=True)
    wire(s, (9, 15.4, 9.6), (9.4, 13.4, 10.2), (8.8, 12.6, 10), r=.1), wire(s, (9.6, 15.4, 9.6), (10.4, 13.8, 9.2), (10.2, 13, 9.6), r=.1, mat='plastic:#8f4238')
    return s


@makes('cleanroom_light_panel')
def cleanroom_light_panel(k):
    lamps = {f'state={x}': _clean_panel(x) for x in STATES}
    k.states('cleanroom_light_panel', lamps)
    view(k, 'cleanroom_light_panel', lamps['state=on'], -38, -3.9, .7)


def _surgical(state: str) -> Solid:
    """The lamp over a table: a shallow dome on a short arm, seven lamps in it, a grip in the middle to aim it by."""
    s = Solid(f'surgical_lamp_{state}', ground=False, dirt=.8)
    on, broken = state == 'on', state == 'broken'
    shell, grey = 'enamel:#a8aea6', 'enamel:#6f7a76'
    s.cyl('y', (8, 8), 2.3, 15.4, 16, grey, sides=8, caps=(True, True), cap=lambda p: [bolt(p, p.w / 2 + math.cos(a) * 3.2, p.h / 2 + math.sin(a) * 3.2, .6) for a in (.8, 2.4, 3.9, 5.5)])
    s.cyl('y', (8, 8), .8, 14.6, 15.4, 'chrome', sides=6, caps=(False, False))
    with s.turned(('x', 25 if broken else 6, (8, 14.4, 8)), ('z', 14 if broken else 4, (8, 14.4, 8))):
        s.cyl('z', (8, 14.3), .62, 6.7, 9.3, grey, sides=6)             # the joint
        s.cyl('y', (8, 8), 1.5, 13.2, 14, grey, sides=8, caps=(False, True))
        s.cyl('y', (8, 8), 5.6, 12.1, 13.2, shell, sides=10, r2=1.9, caps=(False, False), on=lambda p: (vent(p, p.left + p.w * .3, p.h * .52, p.left + p.w * .7, p.h * .76, 1.6) if round(p.left / p.w) % 2 else None, dusty(p, .5, 'up')))
        s.cyl('y', (8, 8), 5.6, 11.3, 12.1, shell, sides=10, caps=(True, False), cap=lambda p: (p.lift(.07), p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .47, .4) - p.disc(p.w / 2, p.h / 2, p.w * .43, .4)) * .1)))
        at = [(8, 8)] + [(8 + 3.55 * math.cos(a * math.pi / 3 + .5), 8 + 3.55 * math.sin(a * math.pi / 3 + .5)) for a in range(6)]
        gone = {2, 3, 6} if broken else set()

        def lens(i):
            def paint(p):
                d = middle(p)
                if on: burn(p, d, '#8c8f86', '#dfe3d6', '#fffef4', .55), p.lay('#a9ab9b', step(np.abs(d - .72), .05, .01) * .5)
                else:
                    p.fill('#79837e' if i not in gone else '#24292a'), p.lift(step(np.abs(d - .5), .3, 0) * .1), p.lift(step(np.hypot(p.x / p.w - .36, p.y / p.h - .34), .22, 0) * (.22 if i not in gone else .05))
                    if i in gone: p.lay('#8d948c', p.disc(p.w * .5, p.h * .5, p.w * .13)), star(p, p.w * .5, p.h * .5, p.w * .6, 6, i, 0)
                    else: dusty(p, .25, 'all')
            return paint
        for i, c in enumerate(at):
            r = 1.75 if i == 0 else 1.55
            disc(s, 'y', -1, c, 11.18, r, 'chrome', sides=8)
            disc(s, 'y', -1, c, 11.05, r - .32, 'optic', lens(i), sides=8, detail=2, **(dict(lit=15, shade=False) if on else {}))
        s.cyl('y', (8, 8), .42, 9.6, 11.05, 'plastic:#8d938c', sides=6, r2=.34, caps=(True, False)), s.cyl('y', (8, 8), .7, 10.7, 11.05, 'chrome', sides=6, caps=(True, False))
        for x, w in ((13.2, 1), (2.8, -1)): wire(s, (x, 11.8, 6.4), (x + w * 1.2, 11.8, 6.7), (x + w * 1.2, 11.8, 9.3), (x, 11.8, 9.6), r=.26, mat=grey)
    wire(s, (9.6, 15.6, 9.2), (10.6, 14.4, 10.2), (10, 13.2, 10.4) if not broken else (10.8, 11.4, 11.6), r=.18)
    return s


@makes('surgical_lamp')
def surgical_lamp(k):
    lamps = {f'state={x}': _surgical(x) for x in STATES}
    k.states('surgical_lamp', lamps)
    view(k, 'surgical_lamp', lamps['state=on'], -34, -3, None)


RED, AMBER = ('#4a1412', '#a5251d', '#ee8262'), ('#6b4520', '#c98a3c', '#ffe9b6')


def _dome(s: Solid, c, z0: float, r: float, tones, state: str, seed: int = 0, beam: Callable = lambda t: 0) -> None:
    """A ribbed dome of coloured glass from its base at z0 to the north, or what is left of it, the bulb and its bowl.
    {@code beam}: how much brighter it is towards an angle round it, 0 to 1."""
    rim, mid, hot = tones
    on, broken = state == 'on', state == 'broken'
    z1, z2 = z0 - r * .95, z0 - r * 1.42
    if not on: mid = blend(mid, '#5d5049', .35)                         # without its lamp the glass is dull
    glow = dict(lit=15, shade=False) if on else {}
    ray = lambda p: beam(p.left / p.w * math.pi / 4)

    def side(p, i=0):                                                   # upright ribs all round
        if on: burn(p, np.clip(p.y / p.h * .5 + .3 - ray(p) * .45, 0, 1), rim, mid, hot, .3)
        else: p.fill(tone(mid), .3), p.lift(step(p.y, p.h, 0) * -.05)
        p.lift(p.every(2, .8, 'x', .5) * (.05 if not on else -.05))
    def slope(p, i=0):
        if on: burn(p, np.clip(p.y / p.h * .75 + .12 - ray(p) * .5, 0, 1), rim, mid, hot, .22 if tones is RED else .5)
        else: p.fill(tone(mid), .38), p.lift(step(np.abs(p.x / p.w - .5), .4, .1) * .06)
    def nose(p):
        if on: burn(p, middle(p) + .1 - beam(None) * .6, mid, mid, hot, .45 if tones is RED else .9)
        else: p.fill(tone(mid), .45), p.lift(step(np.hypot(p.x / p.w - .4, p.y / p.h - .35), .3, .05) * .2)
    if not broken:
        s.cyl('z', c, r, z1, z0, 'optic', sides=8, on=side, caps=(False, False), detail=2, **glow)
        s.cyl('z', c, r * .55, z2, z1, 'optic', sides=8, r2=r, on=slope, cap=lambda p: nose(p), caps=(True, False), detail=2, **glow)
        return
    hoop(s, c, (r, z0), (r, z1), 'optic', 8, on=lambda p, i: (p.fill(tone(mid), .36), p.lift(p.every(2, .8, 'x', .5) * .05), jagged('foot' , (.35, .5, .85, .95, .7, .3, .2, .3)[i], (seed, i))(p)), both=True, detail=2)
    disc(s, 'z', -1, c, z0 - .1, r * .9, 'chrome', lambda p: p.lift(step(middle(p), 0, 1) * -.18), sides=8)
    s.cyl('z', c, r * .3, z0 - r * .5, z0 - .1, 'brass', sides=6), s.cyl('z', c, r * .3, z0 - r * 1.0, z0 - r * .5, 'plastic:#8d9088', sides=6, r2=r * .36, caps=(True, False))


def film(k, id: str, frames: list, timing: dict, make: Callable) -> None:
    """A lamp whose lit look moves: the same thing painted once for each frame, the sheets one under another in one picture."""
    from PIL import Image
    for s in frames:
        s.bake()
        n = max(s.sheet.size)
        square = Image.new('RGBA', (n, n), s.sheet.getpixel((0, 0)))
        square.paste(s.sheet, (0, 0))
        s.sheet = square
    k.states(id, {'state=on': frames[0], 'state=off': make('off'), 'state=broken': make('broken')})
    strip = Image.new('RGBA', (n, n * len(frames)))
    for i, s in enumerate(frames): strip.paste(s.sheet, (0, i * n))
    strip.save(k.assets / f'textures/block/{id}_on.png', optimize=True)
    k.json(f'textures/block/{id}_on.png.mcmeta', {'animation': timing})


def _beacon(state: str, beam: Callable = lambda t: 0) -> Solid:
    """A red warning light on a wall: a cast base on a plate, its cable in a pipe from above, a cage over the dome."""
    s = Solid(f'emergency_beacon_{state}', ground=False)
    broken = state == 'broken'

    def plate(p):
        bolts(p, 1.8, r=.8), weep(p, (1.8, p.w - 1.8), 2, (4, 9), strength=.55)
        if state == 'on': p.lay('#a8493c', step(middle(p), 1.2, .5) * .3)
    s.box((5.1, 5.1, 15.3), (10.9, 10.9, 16), 'coat:#6e746d', {'north': plate})
    s.cyl('z', (8, 8), 2.75, 14.1, 15.3, 'iron', sides=8, r2=2.9, caps=(True, False), on=lambda p: None)
    s.cyl('z', (8, 8), 2.45, 13.7, 14.1, 'rubber', sides=8, caps=(True, False))
    _dome(s, (8, 8), 13.7, 2.15, RED, state, 1, beam)
    s.cyl('y', (8, 15.4), .5, 10.9, 13.6, 'zinc', sides=6, caps=(False, False)), s.cyl('y', (8, 15.4), .75, 10.5, 11.6, 'iron', sides=6), elbow(s, 8, 13.5)
    for a in (45, 135):
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        bend = .8 if broken and a == 45 else 0
        pts = [(2.75, 14.2), (2.75, 12), (1.6, 10.2), (-1.6, 10.2), (-2.75, 12), (-2.75, 14.2)]
        wire(s, *[(8 + c * u, 8 + d * u - (bend if 0 < i < 4 else 0), z + (bend * 1.4 if i in (2, 3) else 0) + (.12 if a == 45 else 0)) for i, (u, z) in enumerate(pts)], r=.17, mat='zinc')
    ring(s, 'z', (8, 8, 12.3), 2.85, .15, 'zinc', 8, start=22.5)
    return s


@makes('emergency_beacon')
def emergency_beacon(k):
    turning = lambda f: (lambda t: 0 if t is None else max(0, math.cos(t - f * math.pi / 4)) ** 2)
    film(k, 'emergency_beacon', [_beacon('on', turning(f)) for f in range(8)], {'frametime': 3, 'interpolate': True}, _beacon)


def _strobe(state: str, beam: Callable = lambda t: 0) -> Solid:
    """An amber flasher that stands on a bracket: a junction box, an arm, the lamp in its guard with a small tin roof."""
    s = Solid(f'port_warning_strobe_{state}', ground=False)
    broken = state == 'broken'
    s.box((6.1, 4.4, 15.4), (9.9, 10.4, 16), 'coat:#6d7168', {'north': lambda p: (bolts(p, 1.4, r=.7), weep(p, (1.4, p.w - 1.4), 1.6, (4, 8), strength=.6))})
    with s.turned(('z', 9 if broken else 0, (8, 5.6, 15)), ('x', -11 if broken else 0, (8, 5.6, 15.4))):
        s.box((7.3, 5.2, 9.4), (8.7, 5.8, 15.4), 'coat:#6d7168', on={'side': lambda p: weep(p, (6,), 0, (1, 2))})
        s.quad([(8, 5.2, 11.4), (8, 5.2, 15.4), (8, 3.4, 15.4), (8, 3.4, 15.2)], 'coat:#6d7168', both=True)
        s.cyl('y', (8, 11), 2.3, 5.8, 6.9, 'iron', sides=8, on=lambda p: p.lift(p.every(p.w, .7, 'x', 0) * .05))
        s.cyl('y', (8, 11), 2.05, 6.9, 7.2, 'rubber', sides=8)
        with s.turned(('x', 90, (8, 7.2, 11))): _dome(s, (8, 7.2), 11, 1.9, AMBER, state, 4, beam)
        for a in range(4):
            t = math.radians(45 + a * 90)
            c, d = math.cos(t) * 2.35, math.sin(t) * 2.35
            if broken and a == 2: continue
            wire(s, (8 + c, 6.6, 11 + d), (8 + c, 9.2, 11 + d), (8 + c * .42, 10.7, 11 + d * .42), r=.15, mat='zinc')
        ring(s, 'y', (8, 8.6, 11), 2.4, .13, 'zinc', 8, start=22.5)
        s.cyl('y', (8, 11), 1.25, 10.6, 11, 'coat:#6d7168', sides=8, on=None)
    wire(s, (8.4, 5.9, 12.6), (9.6, 7, 13.6), (9.4, 8.6, 14.8), (9, 9, 15.4), r=.19)
    return s


@makes('port_warning_strobe')
def port_warning_strobe(k):
    blink = [{'index': 0, 'time': 22}, {'index': 1, 'time': 2}, {'index': 0, 'time': 3}, {'index': 1, 'time': 2}]
    film(k, 'port_warning_strobe', [_strobe('on'), _strobe('on', lambda t: 1)], {'frames': blink}, _strobe)


# The lighthouse's lamp stands three blocks high there, and may stand alone: its foot, its belt of bull's-eyes and its cap
# show where they belong in the stack. Each ring of the lens is a facet of its own, stepped as Fresnel's were.


WIDE = 1.26


def _optic_glass(state: str, belt: bool = False, seed: int = 0):
    def on(p, i=0):
        side = round(getattr(p, 'left', 0) / p.w) if hasattr(p, 'left') else i
        x, y = (p.x - getattr(p, 'left', 0)) / p.w, p.y / p.h
        dx, dy = np.abs(x - .5) * 2, np.abs(y - .5) * 2
        d = np.hypot((x - .5) * p.w, (y - .5) * p.h)
        rings_ = step(np.abs(d % 3.2 - 1.6), .55, .15) if belt else p.every(2.4, .7, 'y', 1.2)
        if state == 'on':
            burn(p, np.hypot(dx * .8, dy * .8) if belt else np.hypot(dx * .95, .25), '#a3966a', '#e3d8aa', '#fffbe8', .6 if belt else .45)
            p.lift(-rings_ * .07)
            return
        p.lift(-rings_ * .07), p.lift(p.shift(rings_, 0, .8) * .05)
        p.lay('#c9d6c8', step(np.abs(x - .3 + y * .06), .12, .03) * .3)
        if belt: p.lift(step(d / p.h, .12, 0) * .14)
        dusty(p, .5)
        if state == 'broken':
            if side in ((2, 3, 6) if seed % 2 else (3, 7)): jagged('top' if (side + seed) % 3 else 'foot', .7, (seed, side))(p)
            elif side in (1, 5): star(p, p.w * .5, p.h * .5, p.h * .6, 7, (seed, side), .1)
    return on


def _lens(s: Solid, state: str, y0: float, y1: float, r0: float, r1: float, belt: bool = False, seed: int = 0, caps=(False, False)) -> None:
    glow = dict(lit=15, shade=False) if state == 'on' else {}
    ledge = lambda p: p.fill('#b9ac74') if state == 'on' else p.lift(-.05)
    n = len(s.patches)
    s.cyl('y', (8, 8), r0 * WIDE, y0, y1, 'optic', r2=r1 * WIDE, on=_optic_glass(state, belt, seed), cap=ledge, caps=(False, False) if state == 'broken' else caps, detail=2 if belt else 1.5, hollow=state == 'broken', **glow)
    for pa in s.patches[n + 8:]: pa.keep = True


def _bars(s: Solid, y0: float, y1: float, r0: float = 5.85, r1: float | None = None, bent: int = -1) -> None:
    r1 = r0 if r1 is None else r1
    r0, r1 = r0 * WIDE, r1 * WIDE
    for i in range(8):
        a = math.radians(22.5 + i * 45)
        c, d = math.cos(a), math.sin(a)
        s.tube([(8 + c * r0, y0, 8 + d * r0), (8 + c * r1, y1, 8 + d * r1)], .36, 'oldbrass', ends=False)


def _band(s: Solid, y: float, r: float = 6.25, h: float = .7) -> None:
    n = len(s.patches)
    s.cyl('y', (8, 8), r * WIDE, y, y + h, 'oldbrass', on=lambda p: bolt(p, p.left + p.w / 2, p.h / 2, .6))
    for pa in s.patches[n:]: pa.keep = True                             # the ledge round a narrower lens is seen, though its middle is not


def _optic_foot(s: Solid) -> None:
    n = len(s.patches)
    s.cyl('y', (8, 8), 8.2, 0, .9, 'coat:#4c5a56', caps=(False, True), cap=lambda p: ([bolt(p, p.w / 2 + math.cos(a * math.pi / 4) * p.w * .42, p.h / 2 + math.sin(a * math.pi / 4) * p.w * .42, 1) for a in range(8)], dusty(p, .4, 'all')))
    for pa in s.patches[n:]: pa.keep = True
    s.cyl('y', (8, 8), 5.2 * WIDE, .9, 2.6, 'coat:#4c5a56', r2=5.6 * WIDE, caps=(False, False), on=lambda p: (vent(p, p.left + 2, 1, p.left + p.w - 2, p.h - .6, 1.4) if round(p.left / p.w) % 2 else bolt(p, p.left + p.w / 2, p.h / 2)))


def _optic_cap(s: Solid, y: float, r: float) -> None:
    """A brass-edged dome of sheet with a vent on top."""
    r *= WIDE
    s.cyl('y', (8, 8), r, y, y + 1.7, 'coat:#4c5a56', r2=r * .62, caps=(False, False), on=lambda p: (seam(p, p.left + .4, 0, p.left + .4, p.h, .6), weep(p, (p.w * .5,), 0, (2, 4), strength=.4)))
    n = len(s.patches)
    s.cyl('y', (8, 8), r * .62, y + 1.7, y + 2.5, 'coat:#4c5a56', r2=r * .24, caps=(False, True))
    for pa in s.patches[n:]: pa.keep = True
    s.cyl('y', (8, 8), .8, y + 2.4, 15, 'pipe', sides=6, caps=(False, False)), s.cyl('y', (8, 8), 1.7, 14.7, 15.5, 'pipe', sides=8, r2=.7)


def _light(state: str) -> Solid:
    s = Solid(f'lighthouse_beacon_lamp_{state}', along='y')
    broken = state == 'broken'

    def burner(y0, y1, foot=None):                                      # what one sees through the gaps: the far side of the lens, the lamp on its stem
        if not broken: return
        at = [(8 + 4.6 * WIDE * math.cos(math.radians(22.5 + 45 * i)), 8 + 4.6 * WIDE * math.sin(math.radians(22.5 + 45 * i))) for i in range(8)]
        for (a, b), (c, d) in zip(at, at[1:] + at[:1]):
            s.quad([(a, y1, b), (a, y0, b), (c, y0, d), (c, y1, d)], 'optic', lambda p: (p.lift(-.12), p.lift(-p.every(2.4, .7, 'y', 1.2) * .05)))
        if foot is None: return
        s.cyl('y', (8, 8), 1.1, foot, 6.6, 'oldbrass', sides=6, caps=(False, True))
        s.cyl('y', (8, 8), .9, 6.6, 9.6, 'glow:#d9c48a', sides=6, r2=.55, lit=12, shade=False, caps=(False, True), on=lambda p: burn(p, np.abs(p.y / p.h - .6) * 2, '#8f6b3a', '#d9b978', '#fbeec2', .4))
        for i in (1, 4): wire(s, (8, 6, 8), (8 + 4.4 * math.cos(i * 1.4), foot + 1, 8 + 4.4 * math.sin(i * 1.4)), r=.2, mat='pipe')
    with s.only(up=False, down=False):
        _optic_foot(s), _band(s, 2.6)
        _lens(s, state, 3.3, 5.6, 4.8, 5.6, seed=1), _lens(s, state, 5.6, 9.4, 5.6, 5.6, True, 2), _lens(s, state, 9.4, 11.7, 5.6, 4.8, seed=3)
        _bars(s, 3.3, 11.7), _band(s, 11.7), _optic_cap(s, 12.4, 6.1), burner(3.3, 11.7, 3.3)
    with s.only(up=True, down=False):
        _optic_foot(s), _band(s, 2.6), _bars(s, 3.3, 16)
        for i in range(4): _lens(s, state, 3.3 + i * 3.175, 3.3 + (i + 1) * 3.175, 4.5 + i * .12, 5.3 + i * .1, seed=i, caps=(False, i < 3))
        burner(3.3, 16)
    with s.only(up=True, down=True):
        _bars(s, 0, 16)
        for a, b, r0, r1, c in ((0, 2.5, 4.9, 5.6, (False, True)), (2.5, 5, 4.9, 5.6, (False, False)), (11, 13.5, 5.6, 4.9, (False, False)), (13.5, 16, 5.6, 4.9, (True, False))): _lens(s, state, a, b, r0, r1, seed=int(a), caps=c)
        _lens(s, state, 5, 8, 5.6, 5.95, True, 4), _lens(s, state, 8, 11, 5.95, 5.6, True, 5), burner(0, 16, 0)
    with s.only(up=False, down=True):
        for i in range(3): _lens(s, state, i * 3.1, (i + 1) * 3.1, 5.6 - i * .25, 4.8 - i * .25, seed=i + 7, caps=(i > 0, False))
        _bars(s, 0, 9.3, 5.85, 5.3), _band(s, 9.3, 5.7), _optic_cap(s, 10, 5.6), burner(0, 9.3)
    return s


@makes('lighthouse_beacon_lamp')
def lighthouse_beacon_lamp(k):
    k.states('lighthouse_beacon_lamp', {f'state={x}': _light(x) for x in STATES})
    k.show('one alone', ('lighthouse_beacon_lamp[facing=north,state=on]', 0, 0, 0))


# --- On a wall: the way out, eyes, ears ------------------------------------------------------------------------------


def _runner(p, x: float, y: float, k: float, colour) -> None:
    """The man who runs for the door, {@code k} times 20 texels high, his middle at x, his head's top at y; he runs left."""
    P = lambda a, b: (x + a * k, y + b * k)

    def fn(d, at):
        line = lambda q, w: d.line([at(*P(*v)) for v in q], fill=255, width=round(w * k * SS), joint='curve')
        d.ellipse([*at(*P(-3.4, .2)), *at(*P(.8, 4.4))], fill=255)
        line([(.2, 5.8), (1.6, 11.6)], 4.2)
        line([(-.4, 6), (-4.4, 8), (-6.4, 5.8)], 1.7), line([(1, 6), (5, 7.8), (6.4, 11)], 1.7)
        line([(1.2, 11), (-3, 13.2), (-3.8, 18.4), (-5.6, 18.6)], 2.1), line([(1.8, 11), (4.6, 14.4), (9, 15.8), (9.8, 14.2)], 2.1)
    p.lay(colour, p.draw(fn))


def _arrow(p, x0: float, x1: float, y: float, w: float, colour, strength: float = 1) -> None:
    """An arrow from x0 to x1, its shaft {@code w} thick."""
    way = 1 if x1 > x0 else -1
    h = w * 1.5
    p.lay(colour, p.draw(lambda d, at: d.polygon([at(x0, y - w / 2), at(x1 - way * h * 1.1, y - w / 2), at(x1 - way * h * 1.1, y - h), at(x1, y), at(x1 - way * h * 1.1, y + h), at(x1 - way * h * 1.1, y + w / 2), at(x0, y + w / 2)], fill=255)) * strength)


def _exit_face(state: str):
    def on(p):
        lit = state == 'on'
        green, white = ('#3f8a66', '#e9f3e4') if lit else ('#4a6a5b', '#a9afa0')
        p.fill(green)
        p.lay(white, p.box(p.w * .56, p.h * .1, p.w * .93, p.h * .92, .4))
        _runner(p, p.w * .75, p.h * .15, p.h * .036, green)
        _arrow(p, p.w * .48, p.w * .09, p.h * .5, p.h * .2, white)
        if lit:                                                         # the tube is a little nearer the top
            p.lift(step(np.abs(p.y / p.h - .4), .75, .1) * .07 - .03), p.lift(-step(np.abs(p.x / p.w - .5) * 2, .8, 1.05) * .08)
        else: dusty(p, .4, 'all'), p.lift(step(np.abs(p.x + p.y * .7 - p.w * .4), 4, 2) * .05)
    return on


def _exit(state: str) -> Solid:
    """The green sign over a way out: a thin white case, its picture lit from behind, a cord to try its battery with."""
    s = Solid(f'exit_sign_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    white = 'plastic:#aeb0a5'
    turn = [('z', -11, (13, 11, 0))] if broken else []
    if broken:
        s.box((3, 9.4, 15.7), (13.4, 11.2, 16), 'zinc', {'north': lambda p: (bolts(p, 1.4, 8, .7), weep(p, (4, 15), 2, (3, 6)))})
    with s.turned(*turn, move=(0, 0, -.35 if broken else 0)):
        s.box((2, 5.2, 14.5), (14, 12, 16), white, hollow=broken, on={'up': lambda p: dusty(p, .6, 'all'), 'side': lambda p: seam(p, 0, 0, 0, 0)}, skip=('north',) if broken else ())
        for lo, hi in (((2, 11.3, 14.1), (14, 12, 14.5)), ((2, 5.2, 14.1), (14, 5.9, 14.5)), ((2, 5.9, 14.1), (2.6, 11.3, 14.5)), ((13.4, 5.9, 14.1), (14, 11.3, 14.5))): s.box(lo, hi, white, skip=('south',))
        if broken:                                                      # half the picture is out: a dead tube in a white tray
            front(s, 2.6, 5.9, 13.4, 11.3, 15.6, 'enamel:#a5a89d', lambda p: (p.lift(-.08), p.lay(GRIME, p.patches(.3, 10, 'soot', edge=.4) * .5)))
            s.cyl('x', (9.4, 15.1), .36, 3.4, 12.8, 'plastic:#a3a69c', sides=6, caps=(False, False), on=lambda p: p.lay('#3a332b', step(np.minimum(p.y, p.h - p.y), 5, .4) * .8))
            for x in (2.7, 12.6): s.box((x, 8.9, 14.8), (x + .7, 9.9, 15.6), 'plastic:#8f9088')

            def left_(p):
                _exit_face('off')(p), jagged('left', .42, 8)(p)
            front(s, 2.6, 5.9, 13.4, 11.3, 14.42, 'plastic:#4a6a5b', left_, detail=2)
        else:
            front(s, 2.6, 5.9, 13.4, 11.3, 14.42, 'plastic:#3f8a66', _exit_face(state), detail=2, **(dict(lit=15, shade=False) if on else {}))
        s.box((11.7, 4.9, 14.8), (12.7, 5.2, 15.6), 'plastic:#6e716a', skip=('up',))
        if on: s.box((12, 4.86, 14.7), (12.4, 5.1, 14.8), 'glow:#8fd08c', only=('north', 'down'), lit=14, shade=False)
        s.box((3.5, 3.2, 15.1), (3.62, 5.2, 15.22), 'plastic:#8f9088', skip=('up', 'down')), s.box((3.36, 2.7, 14.96), (3.76, 3.3, 15.36), 'plastic:#a3584a')
    s.cyl('y', (12.4, 15.4), .4, 12, 13.4, 'zinc', sides=6, caps=(False, False)) if not broken else wire(s, (12.6, 11.4, 15.2), (13.1, 12.6, 14.9), (12.6, 13.4, 15.1), r=.15)
    elbow(s, 12.4, 13.3)
    return s


@makes('exit_sign')
def exit_sign(k):
    k.states('exit_sign', {f'state={x}': _exit(x) for x in STATES})


def _camera(state: str) -> Solid:
    """A camera on a wall: a jointed arm from a round foot, a tin hood over the housing, a lens behind a ring of small lamps."""
    s = Solid(f'security_camera_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    shell, joint = 'enamel:#a4a79c', 'enamel:#83887f'
    s.cyl('z', (8, 10), 2.0, 15.3, 16, shell, sides=8, caps=(True, True), cap=lambda p: ([bolt(p, p.w / 2 + math.cos(a) * 2.8, p.h / 2 + math.sin(a) * 2.8, .6) for a in (.8, 2.4, 3.9, 5.5)], weep(p, (4,), 5, (3, 5))))
    s.cyl('z', (8, 10), .6, 13.7, 15.3, joint, sides=6, caps=(False, False))
    s.cyl('x', (9.9, 13.3), .85, 7.2, 8.8, joint, sides=8)
    lens = '#2a3338'

    def eye(p):
        d = middle(p)
        p.fill('#15191b'), p.lay(lens, step(d, .8, .7)), p.lay('#3f5a68', step(d, .62, .3) * .7), p.lay('#0c0f10', step(d, .3, .24))
        p.lay('#c4d3d6', step(np.hypot(p.x / p.w - .36, p.y / p.h - .33), .1, .05) * .9), p.lay('#7f8fa6', step(np.hypot(p.x / p.w - .64, p.y / p.h - .66), .12, .04) * .5)
        if broken: star(p, p.w * .55, p.h * .5, p.w * .5, 6, 2, .18)

    def face(p):
        p.fill('#1c2123'), p.lift(step(p.y, p.h, 0) * .04)
        for a in range(8):
            t = a * math.pi / 4 + .4
            p.lay('#4d5558' if not on else '#6a4a48', p.disc(p.w / 2 + math.cos(t) * p.w * .37, p.h * .46 + math.sin(t) * p.w * .37, .9, .3))
    drop = [('x', -78, (8, 9.9, 13.3)), ('z', 16, (8, 9.9, 13.3))] if broken else [('x', -15, (8, 9.9, 13.3)), ('y', 17, (8, 9.9, 13.3))]
    with s.turned(*drop, move=(0, -.4, .7) if broken else (0, 0, 0)):
        s.box((6.4, 7.5, 8.3), (9.6, 10.2, 13.6), shell, {'north': face, 'west': lambda p: (seam(p, 7, 0, 7, p.h, .6), weep(p, (12,), 0, (2, 4))), 'east': lambda p: seam(p, p.w - 7, 0, p.w - 7, p.h, .6), 'south': lambda p: bolts(p, 1, r=.5)})
        s.box((6.05, 10.2, 7.1), (9.95, 10.45, 13.2), shell, {'up': lambda p: (dusty(p, .5, 'all'), bolt(p, p.w / 2, 4, .6), bolt(p, p.w / 2, p.h - 3, .6))})
        for x in (6.05, 9.75):
            s.quad([(x + .1, 10.2, 7.1), (x + .1, 8.7, 7.7), (x + .1, 8.7, 13.2), (x + .1, 10.2, 13.2)], shell, both=True)
        s.cyl('z', (8, 9.0), 1.0, 7.9, 8.3, 'plastic:#202527', sides=8, caps=(True, False), cap=eye, detail=2)
        if on: s.box((9.0, 7.7, 8.2), (9.3, 8.0, 8.3), 'glow:#d2574a', skip=('south',), lit=15, shade=False)
        if broken: s.quad([(6.05, 10.45, 7.1), (6.0, 11.4, 5.4), (8.6, 11.0, 5.8), (9.0, 10.45, 7.1)], shell, both=True)
    if broken: wire(s, (8, 9.7, 13.6), (8.8, 7.4, 14.6), (8.6, 5.4, 14.6), (8.2, 4.4, 14.2), r=.17), wire(s, (8.2, 11, 15.4), (8.9, 10.4, 14.4), (9.2, 9, 14.4), r=.12, mat='plastic:#8f4238')
    else: wire(s, (8.6, 8.4, 13.4), (9.4, 7.6, 14.6), (9.6, 9, 15.2), (9, 10, 15.4), r=.17)
    return s


@makes('security_camera')
def security_camera(k):
    k.states('security_camera', {f'state={x}': _camera(x) for x in STATES})


def _horn(s: Solid, mouth: float, dented: bool = False) -> None:
    """A loudspeaker along z about (0, 0), its mouth at z = 0: driver, throat, two flares, a plug in the middle."""
    grey, dark = 'coat:#8c8f82', 'coat:#565c57'
    s.cyl('z', (0, 0), 1.0, 4.4, 6.0, dark, sides=8, on=lambda p: seam(p, p.left, p.h / 2, p.left + p.w, p.h / 2, .6)), s.cyl('z', (0, 0), 1.0, 2.6, 4.4, grey, sides=8, r2=.7, caps=(False, False))
    s.cyl('z', (0, 0), mouth, 0, 2.6, grey, sides=8, r2=1.0, caps=(False, False), hollow=True, on=lambda p: (weep(p, (p.w * .4,), 1, (2, 5), strength=.4) if round(p.left / p.w) % 3 == 0 else None))
    hoop(s, (0, 0), (mouth, -.02), (mouth - .3, -.02), grey, 8)
    hoop(s, (0, 0), (mouth - .3, -.02), (1.0, 2.2), grey, 8, inward=True, on=lambda p, i: (p.lift(-step(p.y, 0, p.h) * .12), dent(p, 4, 3, 5, .16) if dented and i == 2 else None))
    disc(s, 'z', -1, (0, 0), 2.2, 1.0, 'plastic:#1d2122', sides=8)
    s.cyl('z', (0, 0), .22, .7, 2.2, grey, sides=6, r2=.7, caps=(True, False))


def _speaker(state: str) -> Solid:
    """Two horns back to back on one bracket, looking up and down the road."""
    s = Solid(f'broadcast_speaker_{state}', ground=False)
    broken = state == 'broken'
    iron = 'coat:#565c57'
    s.box((6.2, 4.6, 15.5), (9.8, 11.6, 16), iron, {'north': lambda p: (bolts(p, 1.4, r=.7), weep(p, (1.4, p.w - 1.4), 2, (5, 10), strength=.6))})
    s.box((7.4, 5.4, 14.7), (8.6, 10.8, 15.5), iron, skip=('south',))
    for y in (6.0, 10.0):
        if broken and y < 8: continue
        s.box((7.2, y - .3, 13.0), (8.8, y + .3, 14.8), iron, on={'up': lambda p: bolt(p, p.w / 2, 1.4, .8)})
    with s.turned(('y', 27, (0, 0, 5)), ('x', -5, (0, 0, 5)), move=(8, 10, 8.4)): _horn(s, 2.45)
    if broken:
        with s.turned(('x', -66, (0, 0, 5)), ('z', 24, (0, 0, 5)), move=(8.6, 5.0, 9)): _horn(s, 2.35, True)
    else:
        with s.turned(('y', -24, (0, 0, 5)), ('x', -8, (0, 0, 5)), move=(8, 5.9, 8.4)): _horn(s, 2.35)
    s.box((9.0, 7.0, 14.5), (10.6, 9.2, 15.5), 'plastic:#8d8f86', {'north': lambda p: (bolts(p, .8, r=.4), weep(p, (2,), 2, (1.5, 3)))})
    if state == 'on': s.box((9.3, 8.6, 14.4), (9.6, 8.9, 14.5), 'glow:#8fd08c', skip=('south',), lit=15, shade=False)
    wire(s, (9.6, 9.2, 15), (9.8, 10.4, 14.6), (8.9, 10.4, 14.2), r=.15), wire(s, (9.6, 7.0, 15), (9.9, 5.6, 14.8), (9.0, 5.4, 14.0), r=.15), wire(s, (10.2, 7.0, 15.2), (10.5, 5, 15.3), (10.2, 3.6, 15.4), (10, 3.3, 16.1), r=.17)
    return s


@makes('broadcast_speaker')
def broadcast_speaker(k):
    k.states('broadcast_speaker', {f'state={x}': _speaker(x) for x in STATES})


def _sensor(state: str) -> Solid:
    """A movement sensor: a small case on a swivel, a milky faceted dome in front that sees warm things."""
    s = Solid(f'infrared_sensor_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    shell = 'plastic:#a7a99d'
    s.box((6.5, 6.2, 15.5), (9.5, 11, 16), shell, {'north': lambda p: (bolts(p, 1.2, r=.6), weep(p, (1.2,), 2, (3, 6)))})
    s.cyl('z', (8, 9.4), .6, 14.7, 15.5, 'plastic:#7d8178', sides=6, caps=(False, False))
    turn = [('x', -40, (8, 9.4, 14.7)), ('z', -14, (8, 9.4, 14.7))] if broken else [('x', -9, (8, 9.4, 14.7))]
    with s.turned(*turn):
        prism(s, 'z', [(5.6, 6.2), (5.6, 9.8), (6.3, 10.6), (9.7, 10.6), (10.4, 9.8), (10.4, 6.2), (9.6, 5.3), (6.4, 5.3)], 13.2, 14.7, shell, on={i: (lambda p: seam(p, 0, p.h * .5, p.w, p.h * .5, .5)) for i in range(8)})

        def facets(p, i=0):
            p.lift(-np.maximum(p.every(2.5, .5, 'x', 0), p.every(2.5, .5, 'y', 0)) * .09), p.lift((((p.x // 2.5) + (p.y // 2.5)) % 2 - .5) * .03)
            p.lay('#5b3a38', step(np.abs(p.y / p.h - .6), .5, 0) * .25)
        if broken:
            disc(s, 'z', -1, (8, 7.6), 13.15, 1.9, 'plastic:#262b2c', lambda p: (p.lay('#68604e', p.box(p.w * .3, p.h * .3, p.w * .7, p.h * .7, .3)), p.lay('#a39a72', p.disc(p.w / 2, p.h / 2, 1))), sides=8)
            hoop(s, (8, 7.6), (1.9, 13.2), (1.75, 12.4), 'plastic:#bdbcae', 8, on=lambda p, i: jagged('foot', (.2, .5, .9, .95, .9, .6, .3, .1)[i], i)(p), both=True, detail=2)
        else:
            s.cyl('z', (8, 7.6), 1.75, 12.5, 13.2, 'plastic:#bdbcae', sides=8, r2=1.95, on=facets, caps=(False, False), detail=2), s.cyl('z', (8, 7.6), .95, 12.05, 12.5, 'plastic:#bdbcae', sides=8, r2=1.75, on=facets, cap=facets, caps=(True, False), detail=2)
        s.box((7.7, 9.75, 13.1), (8.3, 10.15, 13.2), 'glow:#d2574a' if on else 'plastic:#4b2f2c', skip=('south',), **(dict(lit=15, shade=False) if on else {}))
    wire(s, (8, 11, 15.7), (8.4, 12.2, 15.4), (8.2, 13, 15.6), (7.8, 13.2, 16.1), r=.18)
    return s


@makes('infrared_sensor')
def infrared_sensor(k):
    k.states('infrared_sensor', {f'state={x}': _sensor(x) for x in STATES})


# --- What makes the current ------------------------------------------------------------------------------------------


def dial(p, at: float = .5, face: str = '#c9c4ac', red: tuple | None = (.75, 1), ticks: int = 9, lit: bool = False, sweep: float = 125, glass: str = 'whole', seed: int = 0) -> None:
    """A round instrument filling its face: a scale round it, a needle at {@code at} of the scale, a glint on its glass."""
    c, r = p.w / 2, p.w / 2
    ang = lambda t: math.radians(-90 + (t * 2 - 1) * sweep)
    P = lambda t, k: (c + math.cos(ang(t)) * r * k, c + math.sin(ang(t)) * r * k)
    p.fill(face), p.lift(step(middle(p), .6, 1.05) * -.14)
    if red: p.lay('#a5453a', p.draw(lambda d, a: d.line([a(*P(red[0] + (red[1] - red[0]) * i / 6, .74)) for i in range(7)], fill=255, width=round(r * .13 * SS))) * .9)
    p.lay('#2b2e2d', p.draw(lambda d, a: [d.line([a(*P(i / (ticks - 1), .84)), a(*P(i / (ticks - 1), .6 if i % 2 == 0 else .7))], fill=255, width=max(2, round(r * .06 * SS))) for i in range(ticks)]) * .85)
    if glass != 'gone' or at is not None:
        n = p.draw(lambda d, a: d.line([a(*P(at, -.2)), a(*P(at, .74))], fill=255, width=max(3, round(r * .09 * SS))))
        p.lift(-p.shift(n, .5, .6) * .13), p.lay('#1c1e1e' if not red else '#26282a', n)
    p.lay('#33373a', p.disc(c, c, r * .13, .4))
    if lit: p.lay('#fff1c4', step(middle(p), 1, .2) * .3)
    if glass == 'cracked': star(p, c * .8, c * .75, r * .95, 6, seed, .12)
    if glass != 'gone': p.lift(step(np.abs(p.x + p.y * .8 - p.w * .62), r * .22, r * .12) * .07), dusty(p, .28)


def gauge(s: Solid, x: float, y: float, z: float, r: float, on, deep: float = .4, sides: int = 10, rim: str = 'iron', detail: float = 3, lit: int = 0) -> None:
    """A dial with its bezel standing out of a panel that looks north."""
    s.cyl('z', (x, y), r, z - deep, z, rim, sides=sides, caps=(True, False), cap=lambda p: p.lift(step(np.hypot(p.x / p.w - .3, p.y / p.h - .3), .3, .1) * .08))
    disc(s, 'z', -1, (x, y), z - deep - .1, r * .8, 'plastic:#c9c4ac', on, sides=sides, detail=detail, **(dict(lit=lit, shade=False) if lit else {}))


def knob(s: Solid, x: float, y: float, z: float, r: float, deep: float = .5, mat='plastic:#202426', turn: float = 40, sides: int = 6) -> None:
    def cap(p):
        a = math.radians(turn)
        p.lift(step(middle(p), .8, .6) * .05), p.lay('#c9c4ac', p.draw(lambda d, at: d.line([at(p.w / 2 + math.cos(a) * p.w * .1, p.h / 2 + math.sin(a) * p.w * .1), at(p.w / 2 + math.cos(a) * p.w * .42, p.h / 2 + math.sin(a) * p.w * .42)], fill=255, width=4)) * .9)
    s.cyl('z', (x, y), r, z - deep, z, mat, sides=sides, caps=(True, False), cap=cap, detail=2)


def blend(a: str, b: str, t: float) -> str:
    return '#' + ''.join(f'{round(int(a[i:i + 2], 16) * (1 - t) + int(b[i:i + 2], 16) * t):02x}' for i in (1, 3, 5))


def pilot(s: Solid, x: float, y: float, z: float, colour: str, lit: bool, r: float = .36) -> None:
    """A little lamp on a panel."""
    if not lit: colour = blend(colour, '#4a4f4c', .55)
    s.box((x - r, y - r, z - .3), (x + r, y + r, z), f'glow:{colour}' if lit else f'plastic:{colour}', skip=('south',), on=(lambda p: p.lift(step(middle(p), .9, .1) * .12)) if lit else lambda p: p.lift(-.08), **(dict(lit=15, shade=False) if lit else {}))


def _danger(p, cx: float, cy: float, r: float) -> None:
    """The sticker on what may kill one: a yellow plate, a triangle and a bolt of lightning in it."""
    p.lift(-p.box(cx - r * 1.2 + .4, cy - r * 1.1 + .5, cx + r * 1.2 + .4, cy + r + .5, .4) * .08)
    p.lay('#ab9354', p.box(cx - r * 1.2, cy - r * 1.1, cx + r * 1.2, cy + r, .2) * .95), p.lay('#2a2c2c', emblem(p, 'warning', cx, cy, r) * .95)


def _outlet(p, x: float, y: float, r: float = 2.4) -> None:
    """A round socket with its hinged cover up."""
    p.lift(-p.disc(x + .4, y + .5, r + .4, .5) * .1), p.lay('#3c4246', p.disc(x, y, r, .4)), p.lift(-(p.disc(x, y, r * .72, .3)) * .08)
    for dx in (-.9, .9): p.lay('#0f1213', p.box(x + dx - .3, y - .8, x + dx + .3, y + .6, .1))


def _starter(p) -> None:
    """The pressed cover of a pull starter: slots round a boss."""
    c, r = p.w / 2, p.w / 2
    slots = p.draw(lambda d, at: [d.line([at(c + math.cos(a) * r * .5, c + math.sin(a) * r * .5), at(c + math.cos(a + .2) * r * .82, c + math.sin(a + .2) * r * .82)], fill=255, width=9) for a in np.arange(9) * math.pi * 2 / 9])
    p.lay('#1b1e1c', slots * .85), p.lift(p.shift(slots, -.6, -.6) * (1 - slots) * .07)
    p.emboss(p.disc(c, c, r * .3, .3), .08, .1), bolt(p, c, c, 1.1), weep(p, (c + r * .4,), c + r * .5, (2, 4), strength=.4)


def _field(state: str) -> Solid:
    """A portable generator in its cage of pipe: tank on top, an engine with a pull starter, the alternator, a panel."""
    s = Solid(f'field_generator_{state}')
    on, broken = state == 'on', state == 'broken'
    tank, steel, pipe = ARMY, 'coat:#777d78', 'coat:#3f4544'
    for z in (2.9, 13.1):
        s.tube([(8, .9, z), (2.3, .9, z), (1.6, 1.8, z), (1.6, 12.4, z), (2.5, 13.3, z), (13.5, 13.3, z), (14.4, 12.4, z), (14.4, 1.8, z), (13.7, .9, z), (8, .9, z)], .42, pipe, ends=False)
    for x, y in ((1.6, 12), (14.4, 12), (3.4, .9), (12.6, .9)): s.tube([(x, y, 2.9), (x, y, 13.1)], .29, pipe, ends=False)
    for x in (2.6, 12.4):
        for z in (2.6, 12.4): s.box((x, 0, z), (x + 1.2, .6, z + 1), 'rubber', skip=('down', 'up'))
    s.box((2.6, 1.2, 3.4), (13.4, 1.7, 12.6), 'iron', on={'up': lambda p: p.lay('#1b1c1a', p.patches(.35, 9, 'oil', edge=.3) * .5)})
    # engine: crankcase, a finned cylinder, the starter's drum with its handle on a cord
    s.box((8.2, 1.7, 5), (12.4, 5.6, 11), steel, on={'side': lambda p: (seam(p, 0, p.h * .55, p.w, p.h * .55), bolts(p, 1.4, r=.6), weep(p, (4,), 4, (3, 5), colour=Tone('#1b1c1a', '#33342f'), strength=.6))})
    s.box((8.8, 5.6, 5.4), (12, 8.2, 10.4), steel, on={'side': lambda p: p.lift(-p.every(1.5, .7, 'y', .8) * .17)})
    s.cyl('x', (5.2, 8), 2.9, 12.4, 13.6, ARMY, sides=10, caps=(False, True), on=lambda p: None, cap=_starter, detail=2)
    s.box((13.6, 7.2, 6.6), (14.2, 7.8, 8.2), 'plastic:#23282a') if not broken else (wire(s, (13.6, 7, 7), (14.4, 4, 5.4), (14.9, 1, 4), (14.6, .3, 2.4), r=.12, mat='plastic:#a39a7c'), s.box((14, 0, 1), (14.6, .6, 2.6), 'plastic:#23282a', skip=('down',)))
    s.cyl('x', (4.9, 8), 2.7, 3, 8.2, steel, sides=8, caps=(True, False), on=lambda p: (seam(p, p.left, p.h * .75, p.left + p.w, p.h * .75), vent(p, p.left + 1, p.h * .12, p.left + p.w - 1, p.h * .4, 1.8) if round(p.left / p.w) % 2 == 0 else None), cap=lambda p: (grille(p, 2.6, 2.6, p.w - 2.6, p.h - 2.6, 2, .8), bolt(p, p.w / 2, p.h / 2, 1.1)))
    s.box((8.2, 2.6, 11), (13, 6.2, 12.7), 'flue', on={'south': lambda p: ([p.lay('#17120f', p.disc(x, y, .5, .25)) for x in np.arange(2, p.w - 1, 2) for y in np.arange(1.6, p.h - 1, 2)], p.lay(RUST, p.patches(.2, 8, 'burnt', edge=.2) * .7, .4)), 'side': lambda p: p.lay(RUST, p.patches(.2, 8, 'burnt', edge=.2) * .7, .4)})
    s.tube([(8.2, 5.4, 11.9), (6.4, 5.6, 12), (5.6, 5.2, 12.7), (5.2, 4.8, 13.6)], .42, 'flue', sides=5)
    s.box((9, 5.9, 3.7), (12.4, 8.1, 5.4), 'plastic:#2c3132', on={'north': lambda p: (vent(p, 1, 1, p.w - 1, p.h - 1.4, 1.5), bolt(p, p.w / 2, p.h - 1, .6))})

    # the tank, its seam and its cap
    def side(p):
        seam(p, 0, p.h * .45, p.w, p.h * .45, .7, -.1)
        if broken: dent(p, p.w * .3, p.h * .5, 5, .14), p.lay(RUST, p.patches(.22, 9, 'rot', edge=.1) * .8, .4)
    def top(p):
        dusty(p, .55, 'all'), weep(p, (p.w * .3,), p.h * .5, (3, 6), strength=.3)
        label(p, 2, 2, 8, 7, '#b29a54', 'dark', 2)
        if broken: dent(p, p.w * .45, p.h * .5, 6, .12), p.lay(RUST, p.patches(.2, 8, 'rot', edge=.1) * .8, .4)
    with s.turned(('z', 5 if broken else 0, (3, 8.6, 8))):
        prism(s, 'x', [(3.8, 9.4), (3.8, 11.5), (5, 12.7), (11, 12.7), (12.2, 11.5), (12.2, 9.4), (11.2, 8.5), (4.8, 8.5)], 2.7, 13.3, tank, skip=(6,), on={0: side, 4: side, 2: top}, end_on=lambda p: weep(p, (p.w * .6,), 2, (3, 6), strength=.4))
        if not broken: s.cyl('y', (10.6, 8), 1.15, 12.7, 13.5, 'plastic:#2c3132', sides=8, caps=(False, True), on=lambda p: p.lift(p.every(2, .8, 'x') * .06))
        else: s.cyl('y', (10.6, 8), .9, 12.7, 13, 'iron', sides=8, caps=(False, True), cap=lambda p: p.lay('#0d0f0f', p.disc(p.w / 2, p.h / 2, 1.2)))
        s.cyl('y', (6, 6), .6, 12.7, 13, 'chrome', sides=6, caps=(False, True))

    def panel_(p):
        panel(p, .8, .8, p.w - .8, p.h - .8, '#4c524f', .06), bolts(p, 1.6, r=.6, colour='silver')
        for x in (4.6, 11): _outlet(p, x * 2, p.h - 8, 4.4)
        panel(p, p.w - 11, 4, p.w - 4, 10, '#23282a', .08), panel(p, p.w - 9, 5, p.w - 6, 8, '#7d3b33', .1)
        p.lay('#b9b49c', p.box(4, p.h - 2.6, 14, p.h - 2, .1) * .7), p.lay('#b9b49c', p.box(18, p.h - 2.6, 25, p.h - 2, .1) * .7)
        if broken: p.lay('#141414', p.patches(.3, 12, 'burnt', edge=.4) * .7)
    turn = [('x', 24, (5, 2.2, 3.2)), ('z', -7, (5, 2.2, 3.2))] if broken else []
    with s.turned(*turn, move=(0, 0, -.6 if broken else 0)):
        s.box((2.5, 2.1, 3.1), (8.0, 7.9, 4.4), 'coat:#565d58', {'north': panel_}, detail=2)
        gauge(s, 6.4, 6.4, 3.1, .95, lambda p: dial(p, .62 if on else 0, lit=on, glass='cracked' if broken else 'whole'), .25, 8, lit=13 if on else 0)
        pilot(s, 3.2, 4.9, 3.1, '#8fd08c' if not broken else '#8e4a40', on, .3)
    if broken: [wire(s, (x, 4 + i, 4.6), (x - .6, 5.4 + i * .4, 3.6), (x + .3, 4.6 + i, 2.8), r=.1, mat=m) for i, (x, m) in enumerate(((5, 'plastic:#8f4238'), (6, 'rubber'), (4.2, 'plastic:#b09a50')))]
    else: s.cyl('z', (5.8, 3.8), .62, 2.1, 3.1, 'plastic:#23282a', sides=6), wire(s, (5.8, 3.8, 2.1), (5.6, 2.8, 1.2), (4.6, .9, .7), (2.4, .26, .6), (.4, .26, 1.4), r=.24)
    return s


@makes('field_generator')
def field_generator(k):
    k.states('field_generator', {f'state={x}': _field(x) for x in ('off', 'on', 'broken')})


def _trailer(state: str) -> Solid:
    """A generator set under a tin canopy on two wheels: a drawbar with its little wheel, doors with louvres, a stack."""
    s = Solid(f'trailer_generator_{state}')
    on, broken = state == 'on', state == 'broken'
    iron = 'coat:#3f4544'

    def door(flip):
        def on_(p):
            for x0, x1 in ((1.6, p.w / 2 - .4), (p.w / 2 + .4, p.w - 1.6)):
                frame(p, x0, 1.6, x1, p.h - 2, .7), vent(p, x0 + 2, 4, x1 - 2, 9.6, 1.9)
                panel(p, (x1 - 3.4 if x0 < p.w / 3 else x0 + 1.4), 11, (x1 - 1.4 if x0 < p.w / 3 else x0 + 3.4), 13, 'dark', .12)
            weep(p, (3, 9, 14, 19), 9.6, (3, 7), strength=.35), p.lay('#837b63', step(p.y, p.h * .7, p.h * 1.05) * (.4 + .6 * p.cloud(5, 'mud', octaves=3)) * .5)
            if flip: p.lay('#a9a88f', p.box(4, p.h - 5.4, 10, p.h - 4.2, .1) * .7), p.lay('#a9a88f', p.box(12, p.h - 5.4, 15, p.h - 4.2, .1) * .7)
        return on_

    def top(p):
        for y in (p.h * .33, p.h * .7): seam(p, 0, y, p.w, y, .8, .1)
        dusty(p, .55, 'all'), p.lay(RUST, p.patches(.04, 8, 'rot', edge=.1) * .7, .4), p.lay('#1a1b1a', p.disc(p.w * .28, p.h * .78, 3.4, 4) * .45)

    def rear(p):
        panel(p, 3, 3, p.w - 3, p.h - 3, None, -.12), grille(p, 3.4, 3.4, p.w - 3.4, p.h - 3.4, 2, .8, .2), p.lift(p.box(p.w / 2 - .6, 3, p.w / 2 + .6, p.h - 3, .2) * .12), weep(p, (5, 16), p.h - 3, (2, 3), strength=.4)

    def fore(p):
        frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .6), weep(p, (3, p.w - 3), 2, (5, 12), strength=.35)
        panel(p, 3, p.h - 5.6, 9, p.h - 3, '#a5946f', .07), p.lay('#33352f', p.box(4, p.h - 4.7, 8, p.h - 4, .1) * .7)
    s.box((2.3, 3.0, 4.6), (13.7, 4.1, 15.6), iron, on={'south': lambda p: weep(p, (4, 15), 0, (1, 2))})
    prism(s, 'z', [(2.7, 4.1), (2.7, 12.4), (4, 13.9), (12, 13.9), (13.3, 12.4), (13.3, 4.1)], 5, 15.3, ARMY, skip=(5,), on={0: door(True), 4: door(False), 1: lambda p: dusty(p, .3, 'up'), 3: lambda p: dusty(p, .3, 'up'), 2: top, 6: fore, 7: rear})
    # stack with a flap, lifting eye
    s.cyl('y', (10.4, 12.6), .75, 13.8, 15.7, 'flue', sides=6, caps=(False, True), cap=lambda p: p.lay('#0f0e0d', p.disc(p.w / 2, p.h / 2, 1)))
    with s.turned(('z', 42 if on else 12, (9.6, 15.7, 12.6))): s.box((9.6, 15.7, 11.8), (11.3, 15.9, 13.4), 'flue')
    ring(s, 'x', (8, 14.2, 9.4), .8, .2, iron, 6)

    # the panel by the drawbar, under a lid that lifts
    def board(p):
        p.fill('#343a39'), bolts(p, 1.6, r=.6, colour='silver'), panel(p, 3, 8, 17, 17, '#23282a', .06)
        if on: p.lay('#7fc79a', p.box(5, 10, 14, 11.2, .1) * .9), p.lay('#7fc79a', p.box(5, 13, 11, 14.2, .1) * .7)
        for i in range(4): panel(p, 20.5 + i * 2.7, 13, 22.3 + i * 2.7, 16, '#8d9088' if i else '#8f4238', .1)
        if broken: p.lay('#0f1010', p.patches(.35, 12, 'burnt', edge=.4) * .8)
    s.box((4, 6.4, 4.6), (12, 12, 5), {'north': 'plastic:#343a39', 'all': ARMY}, {'north': board}, detail=2)
    for x in (4, 11.6): s.box((x, 6.4, 4.1), (x + .4, 12, 4.6), ARMY, skip=('south',))
    s.box((4.4, 6.4, 4.1), (11.6, 6.8, 4.6), ARMY, skip=('south',))
    for x, v in ((10.4, .55), (8.4, .3)): gauge(s, x, 10.6, 4.6, .85, lambda p, v=v: dial(p, v if on else 0, lit=on, glass='cracked' if broken else 'whole', seed=3), .2, 8, lit=13 if on else 0)
    pilot(s, 6.6, 10.9, 4.6, '#8fd08c', on, .3), pilot(s, 5.4, 10.9, 4.6, '#c4513f', False, .3)
    lid = lambda p: (weep(p, (4, 12), 1, (4, 8), strength=.4), _danger(p, p.w / 2, p.h * .42, 6))
    turn = [('x', 66, (8, 12.1, 4.4))] if on else [('x', 9, (8, 12.1, 4.4)), ('z', -14, (4, 12.1, 4.4))] if broken else []
    with s.turned(*turn): s.box((3.9, 6.6, 3.8), (12.1, 12.3, 4.1), ARMY, {'north': lid}, detail=2), s.box((7.4, 6.9, 3.5), (8.6, 7.4, 3.8), 'iron', skip=('south',))
    if on: [s.tube([(x, 8.4, 4.4), (x, 11.6, 1.6)], .12, 'zinc', sides=3, ends=False) for x in (4.2,)]
    # drawbar, coupling, jockey wheel
    for x in (3.6, 12.4): s.tube([(x, 3.5, 5), (8, 3.3, 1.8)], .5, iron, ends=False)
    s.box((7.4, 2.9, .2), (8.6, 3.9, 2.4), iron), s.box((7.2, 2.6, -.4), (8.8, 3.6, .8), 'steel')
    s.box((9.0, 1.2, 1.9), (9.6, 7.2, 2.5), 'zinc'), wire(s, (9.3, 7.2, 2.2), (9.3, 7.7, 2.2), (10.6, 7.7, 2.2), (10.6, 8.4, 2.2), r=.18, mat='zinc')
    s.cyl('x', (.95, 2.2), .95, 8.9, 9.7, 'rubber', sides=8)

    def hub(p):
        d = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
        p.lay(tone('#666a54'), step(d, .62, .58)), p.lift(-step(np.abs(d - .62), .06, .02) * .14), p.lift((step(d, .56, .4) - step(d, .36, .3)) * -.07)      # a rim, dished inside
        for i in range(5): p.lay('#23282a', p.disc(p.w / 2 + math.cos(i * 1.257) * p.w * .23, p.h / 2 + math.sin(i * 1.257) * p.w * .23, p.w * .035, .3))
        p.emboss(p.disc(p.w / 2, p.h / 2, p.w * .1, .3), .08, .1)
        p.lay('#7d7560', step(p.y / p.h + (p.cloud(12, 'mud', octaves=2) - .5) * .4, .6, 1) * .5)
    flat = broken
    for x0, x1, way in ((.4, 2.3, 0), (13.7, 15.6, 1)):
        y = 2.95 if not (flat and way) else 2.5
        s.cyl('x', (y, 10.4), 2.95, x0, x1, 'rubber', sides=10, caps=(way == 0, way == 1), cap=hub, on=lambda p: p.lift(-p.every(2.4, .8, 'x') * .07), phase=.5, detail=1.5)
        a, b = (0, 2.7) if way == 0 else (13.3, 16)                     # mudguards
        s.box((a, 6.3, 8.4), (b, 6.7, 12.4), ARMY, on={'up': lambda p: dusty(p, .6, 'all')})
        for q in ([(a, 6.7, 8.4), (a, 5, 6.7), (b, 5, 6.7), (b, 6.7, 8.4)], [(a, 5, 14.1), (a, 6.7, 12.4), (b, 6.7, 12.4), (b, 5, 14.1)]): s.quad(q, ARMY, both=True)
    for x in (3, 11.6): s.box((x, 3.2, 15.6), (x + 1.4, 3.9, 15.9), 'plastic:#7a3630', skip=('north',))
    if broken: s.quad([(4, .06, 6), (3.4, .06, 13), (11, .06, 13.6), (10.6, .06, 5.4)], 'flat:#1b1c1a', lambda p: p.cut(1 - p.patches(.5, 12, 'pool', edge=.02) * step(middle(p), 1, .8)))
    return s


@makes('trailer_generator')
def trailer_generator(k):
    k.states('trailer_generator', {f'state={x}': _trailer(x) for x in ('off', 'on', 'broken')})


# --- Screens ---------------------------------------------------------------------------------------------------------

GREEN_TUBE, AMBER_TUBE, BLUE_TUBE = ('#12291f', '#4f9a72', '#a9e6bd'), ('#2c1f10', '#b07a3c', '#f2cf94'), ('#13232e', '#4c8aa3', '#b5dbe2')


def picture(p, kind: str, tube=GREEN_TUBE, seed: int = 0) -> None:
    """What a screen shows, glowing by itself: words, a map, a sweep, a wave; scan lines over it, darker round its rim."""
    back, ink, hot = tube
    g = p.rng('picture', kind, seed)
    w, h = p.w, p.h
    p.fill(back), p.lay(ink, step(middle(p), 1.3, 0) * .14)
    if kind == 'text':
        def words(d, at):
            y = 2.2
            while y < h - 2.6:
                x = 2.2 + (2.4 if g.random() < .4 else 0)
                while x < w - 3 and g.random() < .84:
                    n = 1.4 + g.random() * 4
                    d.rectangle([*at(x, y), *at(min(x + n, w - 2.2), y + 1.1)], fill=int(150 + 105 * g.random()))
                    x += n + 1
                y += 2.4
            d.rectangle([*at(2.2, h - 3.2), *at(4.2, h - 1.8)], fill=255)
        m = p.draw(words)
        p.lay(ink, m), p.lay(hot, m * (p.y < 4.6))
    elif kind == 'map':
        n = p.cloud(19, 'land', seed, octaves=2)
        for i, v in enumerate((.32, .5, .68)): p.lay(ink, step(np.abs(n - v), .03, .012) * (.7 if i % 2 else .5))
        p.lay(ink, np.maximum(p.every(7, .4, 'x', 3), p.every(7, .4, 'y', 3)) * .25)
        route = [(w * .12, h * .8), (w * .3, h * .62), (w * .46, h * .66), (w * .6, h * .4), (w * .82, h * .3)]
        p.lay(hot, p.draw(lambda d, at: (d.line([at(*q) for q in route], fill=255, width=3), [d.rectangle([*at(a - 1.1, b - 1.1), *at(a + 1.1, b + 1.1)], outline=255, width=3) for a, b in (route[0], route[-1])])))
    elif kind == 'sweep':
        cx, cy, r = w * .5, h * .5, min(w, h) * .45
        d, a = np.hypot(p.x - cx, p.y - cy), np.arctan2(p.y - cy, p.x - cx)
        p.lay(ink, step((a + 2.2) % (2 * np.pi), 0, 1.7) * (d < r) * ((a + 2.2) % (2 * np.pi) < 1.7) * .55)
        for k in (.33, .66, 1): p.lay(ink, step(np.abs(d - r * k), .5, .2) * .7)
        p.lay(ink, np.maximum(step(np.abs(p.x - cx), .4, .1), step(np.abs(p.y - cy), .4, .1)) * (d < r) * .45)
        for k, t in ((.5, 2.4), (.8, -.8), (.62, .7)): p.lay(hot, p.disc(cx + math.cos(t) * r * k, cy + math.sin(t) * r * k, .9, .4))
    else:
        p.lay(ink, np.maximum(p.every(w / 6, .4, 'x', 0), p.every(h / 4, .4, 'y', 0)) * .4)
        xs = np.linspace(1, w - 1, 60)
        p.lay(hot, p.draw(lambda d, at: d.line([at(x, h / 2 + math.sin(x * 14 / w) * h * .28 * math.exp(-((x / w - .5) * 2.4) ** 2) + g.normal() * .25) for x in xs], fill=255, width=4)))
    p.lift(-p.every(2, .9, 'y', .2) * .05), p.lift(-step(np.maximum(np.abs(p.x / w - .5), np.abs(p.y / h - .5)) * 2, .82, 1.05) * .1)
    p.lift(step(np.hypot(p.x - w * .2, p.y - h * .16), h * .2, 0) * .05)


def dead(p, cracked: bool = False, seed: int = 0) -> None:
    """A screen with no picture: grey-green glass, a window's light leaning over it, dust."""
    p.fill(Tone('#151b1c', '#232c2c', '#36413f', '#4c5854'), .5), p.lift(step(middle(p, .5, .4), 1.2, 0) * .05)
    lean = p.x + p.y * .6
    p.lift((step(np.abs(lean - p.w * .42), p.w * .13, p.w * .11) + step(np.abs(lean - p.w * .66), p.w * .035, p.w * .025)) * .09)
    dusty(p, .5)
    if cracked: star(p, p.w * .62, p.h * .42, p.h * .75, 9, seed, .13)


# --- Things with switches --------------------------------------------------------------------------------------------


def _breaker(state: str) -> Solid:
    """A steel box of circuit breakers with a pane in its door and a main switch on its flank; conduits feed it from above."""
    s = Solid(f'electric_breaker_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    grey, inner = 'coat:#7c837c', 'enamel:#9da196'
    for x, r in ((4.4, .8), (7.2, .55), (9, .55)):
        s.tube([(x, 14.76, 14.5), (x, 14.98, 14.5), (x, 15.4, 14.95), (x, 15.4, 16.1)], r * .92, 'zinc', sides=6, ends=False), s.cyl('y', (x, 14.5), r + .35, 14.2, 14.75, 'zinc', sides=6, caps=(False, True))
    # the box: five plates, so it stands open when its door does
    s.box((2.4, 1.6, 15.5), (13.0, 14.2, 16), {'north': inner, 'all': grey}, skip=('west', 'east', 'up', 'down'), on={'north': lambda p: (p.lay('#181512', step(middle(p, .5, .45), 1, .2) * p.patches(.75, 8, 'burn', edge=.3) * .85) if broken else None)})
    flank = lambda p: (weep(p, (3,), 2, (4, 9), strength=.45), p.lay('#17140f', p.patches(.4, 7, 'burn', edge=.4) * step(p.y, p.h * .7, 0) * .6) if broken else None)
    s.box((2.4, 1.6, 12.6), (2.9, 14.2, 16), grey, flank, skip=('south',)), s.box((12.5, 1.6, 12.6), (13.0, 14.2, 16), grey, flank, skip=('south',))
    s.box((2.9, 1.6, 12.6), (12.5, 2.1, 16), grey, skip=('south', 'west', 'east')), s.box((2.2, 14.0, 12.2), (13.2, 14.4, 16), grey, {'up': lambda p: dusty(p, .6, 'all')}, skip=('south',))
    s.box((3.4, 2.5, 14.7), (12, 13.6, 15), inner, skip=('south',), on={'north': lambda p: (bolts(p, 1.4, r=.6), p.lay('#1b1712', p.patches(.5, 9, 'burn', edge=.4) * step(middle(p, .4, .4), 1.1, .2) * .9) if broken else None)})
    if broken: s.box((3, 9.6, 14.9), (6.4, 12.6, 15.2), 'flat:#14110f', only=('north',))

    def row(n):
        def fn(p):                                                      # a row of small black switches, up when on, tags over some
            w = p.w / 6
            for i in range(6):
                up = on or (not broken and (i + n) % 5 == 4) or (broken and (i * 3 + n) % 4 == 1)
                x = i * w
                p.lift(-step(np.abs(p.x - x), .5, .15) * .16)
                panel(p, x + w * .22, p.h * .25, x + w * .8, p.h * .8, '#101314', -.05)
                panel(p, x + w * .3, p.h * (.27 if up else .54), x + w * .72, p.h * (.52 if up else .79), '#c1bda9' if up else '#8f8c7d', .12)
                if up: p.lay('#a5483a', p.box(x + w * .3, p.h * .6, x + w * .72, p.h * .68, .1))
        return fn
    for n, y in enumerate((9.7, 6.4)):
        if broken and n == 0:
            s.box((7, y, 13.7), (11.4, y + 2.5, 14.7), 'plastic:#23282a', {'north': row(n)}, skip=('south',), detail=1.6)
            continue
        s.box((4, y, 13.7), (11.4, y + 2.5, 14.7), 'plastic:#23282a', {'north': row(n)}, skip=('south',), detail=1.6)
    s.box((6.2, 3.2, 13.6), (9.4, 5.3, 14.7), 'plastic:#30373a', {'north': lambda p: (panel(p, p.w * .32, p.h * (.12 if on else .5), p.w * .68, p.h * (.5 if on else .88), '#8f3f35', .14), p.lift(-step(p.y, .5, .1) * .1))}, skip=('south',))
    for x in (4.6, 10.9): s.cyl('z', (x, 4.2), .45, 14.2, 14.7, 'brass', sides=6, caps=(True, False))
    # pilots on the lintel

    # the door
    def leaf(p):
        weep(p, (2, p.w - 2.6), 1.6, (4, 10), strength=.45)
        if broken: p.lay('#1a1613', step(p.y, p.h * .55, 0) * p.patches(.6, 9, 'burn', edge=.4) * .75)

    def low(p):
        leaf(p), _danger(p, p.w * .5, p.h * .5, 5.6)

    def door():
        z0, z1 = 12.05, 12.5
        s.box((2.4, 1.6, z0), (13.0, 5.8, z1), grey, {'north': low, 'south': leaf}, detail=2), s.box((2.4, 12.6, z0), (13.0, 13.95, z1), grey, {'north': leaf})
        s.box((2.4, 5.8, z0), (3.9, 12.6, z1), grey, skip=('up', 'down')), s.box((11.5, 5.8, z0), (13.0, 12.6, z1), grey, skip=('up', 'down'))
        def clear(p):                                                   # a pane is seen by the light on it: two lean glints in a corner, dirt along its foot
            t = p.x + p.y * .7
            glint = ((np.abs(t - p.w * .34) < .8) | (np.abs(t - p.w * .44) < .4)) & (p.y < p.h * .5)
            dirt = p.h - p.y + p.cloud(7, 'grime', octaves=2) * 7 < 5.4
            p.fill('#6f7a76'), p.lay('#8b8470', dirt * 1.), p.cut(~(glint | dirt))
        s.quad([(11.5, 12.6, 12.3), (11.5, 5.8, 12.3), (3.9, 5.8, 12.3), (3.9, 12.6, 12.3)], 'glass', on=jagged('foot', .55, 4) if broken else clear, both=True, detail=2)
        s.box((12.0, 6.8, 11.6), (12.5, 8.6, z0), 'zinc', skip=('south',))
        for y in (3, 12): s.box((2.1, y, 11.9), (2.5, y + 1.3, 12.6), 'zinc')
        for x, c, lit in ((10.6, '#8fd08c', on), (9.3, '#e0b25c', on), (8.0, '#c4513f', False)): pilot(s, x, 13.3, z0, c, lit, .38)
    hinge = (2.4, 7, 12.6)
    turn = {'on': [], 'off': [('y', 96, hinge)], 'broken': [('y', 38, hinge), ('z', 13, (2.4, 2.8, 12.4))]}[state]
    with s.turned(*turn, move=(0, -.7, -.2) if broken else (0, 0, 0)): door()
    # the main switch: up is on
    s.cyl('x', (8, 14.2), .9, 13.0, 13.35, 'zinc', sides=8, caps=(False, True))
    with s.turned(('x', 0 if on else 128, (13, 8, 14.2))): s.box((13.35, 7.7, 13.9), (13.75, 10.6, 14.5), 'coat:#8f3f35'), s.box((13.25, 10.4, 13.7), (13.95, 11.2, 14.7), 'plastic:#23282a')
    if broken:
        for pts, m in (((( 6, 10.6, 14.9), (5.2, 9, 12.6), (5.8, 6.4, 12.2), (5, 4.8, 12.4)), 'plastic:#8f4238'), (((5, 11.6, 14.9), (4.2, 10, 13), (4.6, 7.6, 12.7)), 'plastic:#47677c'), (((4, 11, 14.9), (3.6, 8.2, 13.2), (4.2, 6, 13.2)), 'rubber')): wire(s, *pts, r=.15, mat=m)
    else: wire(s, (4.4, 13.9, 14.6), (4.0, 12.8, 14.4), (3.6, 11, 14.5), (3.6, 5, 14.5), (5, 3.4, 14.4), (6.2, 4, 14.3), r=.2)
    return s


@makes('electric_breaker')
def electric_breaker(k):
    k.states('electric_breaker', {f'state={x}': _breaker(x) for x in STATES})


def _terminal(state: str, kind: str = 'text', tube=GREEN_TUBE, n: int = 0) -> Solid:
    """A field computer in its transit case: the lid is the screen, the tray has the keys, rubber on every corner."""
    s = Solid(f'rugged_terminal_{state}{"_" + kind if n else ""}')
    on, broken = state == 'on', state == 'broken'
    pad = 'plastic:#23282a'

    def tray(p):
        p.lay('#2b3032', p.box(3, 3, p.w - 3, p.h - 3, .3)), p.lift(-p.box(3, 3, p.w - 3, 4, .3) * .07), dusty(p, .35, 'all')

    def keys(p):
        p.fill('#1a1e1f')
        g = p.rng('keys')
        rows = 5
        kh = p.h / rows
        for r in range(rows):
            x, w = (.4 + r * .5) % 1.6, 0
            while x < p.w - 1.4:
                w = min(p.w - x - .4, 2.3 if g.random() < .86 else 4.4) if r < rows - 1 else (p.w * .42 if 4 < x < 9 else 3)
                if not (broken and g.random() < .24): panel(p, x, r * kh + .35, x + w - .5, (r + 1) * kh - .35, '#6c706a' if g.random() < .84 else '#8f8a72', .13)
                x += w
        dusty(p, .3, 'all')

    def side(p):
        for i in (0, 1): p.lift(p.box(3, 2.4 + i * 3, p.w - 3, 3.6 + i * 3, .2) * .08), p.lift(-p.box(3, 3.6 + i * 3, p.w - 3, 4.2 + i * 3, .2) * .1)
        weep(p, (p.w * .3, p.w * .7), 0, (3, 6), strength=.35)
    tip = [('z', -5, (1.6, 0, 8)), ('y', 7, (8, 0, 8))] if broken else []
    with s.turned(*tip):
        s.box((1.7, .7, 3.0), (14.3, 4.4, 13.2), ARMY, {'side': side, 'up': tray}, skip=())
        for x in (1.4, 13.0):                                           # corners of rubber: they stand proud, and are its feet
            for z in (2.7, 12.0): s.box((x, 0 if not (broken and x < 5 and z < 5) else .5, z), (x + 1.6, 2.0, z + 1.5), pad)
        s.box((3.2, 4.4, 4.0), (12.8, 4.9, 8.4), pad, {'up': keys}, detail=2, skip=('down',))
        s.box((3.2, 4.4, 8.9), (6.2, 4.8, 10.2), 'plastic:#4a4f4c', {'up': lambda p: [panel(p, .8 + i * 1.7, .7, 2 + i * 1.7, p.h - .7, ('#8f3f35', '#b9b49c', '#b9b49c')[i], .1) for i in range(3)]}, skip=('down',))
        s.cyl('y', (11.2, 9.6), .75, 4.4, 4.95, 'plastic:#7d3b33', sides=8, caps=(False, True), cap=lambda p: p.lift(step(np.hypot(p.x / p.w - .35, p.y / p.h - .35), .3, 0) * .16))
        for x in (4.4, 10.4): s.box((x, 2.8, 2.6), (x + 1.2, 4.6, 3.0), 'zinc', {'north': lambda p: seam(p, 0, p.h * .55, p.w, p.h * .55, .5)}, skip=('south',))
        s.box((6.4, 2.2, 2.55), (9.6, 2.7, 2.8), pad), s.box((6.4, 2.2, 2.8), (6.9, 2.7, 3.0), pad, skip=('north', 'south')), s.box((9.1, 2.2, 2.8), (9.6, 2.7, 3.0), pad, skip=('north', 'south'))
        for i, (c, lit) in enumerate((('#8fd08c', on), ('#8fd08c', on), ('#e0b25c', False))): s.box((8.6 + i * .8, 4.4, 9.2), (9.0 + i * .8, 4.62, 9.6), f'glow:{c}' if lit else f'plastic:{c}', only=('up', 'north'), on=None if lit else lambda p: p.lift(-.2), **(dict(lit=15, shade=False) if lit else {}))
        s.cyl('x', (2.4, 6), .8, 14.3, 14.8, 'zinc', sides=6, caps=(False, True)), s.cyl('x', (2.4, 8.4), .8, 14.3, 14.8, 'zinc', sides=6, caps=(False, True))
        # the lid
        hinge = (8, 4.6, 11.4)
        with s.turned(('x', 13 if not broken else 24, hinge), ('z', 4 if broken else 0, (2, 4.6, 11.4))):
            y0, y1, z0, z1 = 4.7, 13.2, 10.6, 12.3
            s.box((1.7, y0, z0 + .5), (14.3, y1, z1), ARMY, {'south': lambda p: (frame(p, 4, 4, p.w - 4, p.h - 4, .8, .1), label(p, p.w - 11, 5.4, p.w - 5, 9, 'khaki', 'dark', 2), bolts(p, 2, r=.7)), 'side': None})
            s.box((2.2, y0 + .4, z0), (13.8, y0 + 1.6, z0 + .5), pad, {'north': lambda p: ([p.lay('#8a8c80', p.disc(3 + i * 2.6, p.h / 2, .8, .2)) for i in range(5)])}, skip=('south',))
            s.box((2.2, y1 - 1.2, z0), (13.8, y1 - .4, z0 + .5), pad, skip=('south',))
            for x in (2.2, 12.8): s.box((x, y0 + 1.6, z0), (x + 1, y1 - 1.2, z0 + .5), pad, skip=('south', 'up', 'down'))
            front(s, 3.2, y0 + 1.6, 12.8, y1 - 1.2, z0 + .42, 'glow:#4f9a72' if on else 'plastic:#36413f', (lambda p: picture(p, kind, tube, n)) if on else lambda p: dead(p, broken, 3), detail=2, **(dict(lit=15, shade=False) if on else {}))
            for x in (1.4, 13.2): s.box((x, y1 - 1.35, z0 + .2), (x + 1.4, y1 + .3, z1 + .3), pad)
        for x in (3.4, 11.4): s.cyl('x', (4.6, 11.8), .5, x, x + 1.4, 'zinc', sides=6)
    wire(s, (14.7, 2.4, 6), (15.6, 1.8, 6.4), (15.7, .3, 7.4), (15.4, .25, 10), (13.8, .25, 14.6), r=.24)
    return s


@makes('rugged_terminal')
def rugged_terminal(k):
    from .retail import looks
    looks(k, 'rugged_terminal', {'state=on': [_terminal('on'), _terminal('on', 'map', AMBER_TUBE, 1), _terminal('on', 'sweep', GREEN_TUBE, 2)], 'state=off': _terminal('off'), 'state=broken': _terminal('broken')}, item='state=on')


U = 1.7                                                                 # one unit of height in our racks: 8 to a block


def _unit(s: Solid, y: float, kind: str, state: str, seed: int = 0) -> float:
    """One thing screwed into a rack from the height y; gives the height over it."""
    on, broken = state == 'on', state == 'broken'
    tall = {'drives': 2, 'big': 3, 'kvm': 3, 'gap2': 2}.get(kind, 1) * U
    x0, x1, z = 1.3, 14.7, .7
    body = {'server': 'plastic:#3a4042', 'drives': 'plastic:#30363a', 'big': 'coat:#565d5c', 'switch': 'coat:#4a5a60', 'patch': 'plastic:#23282a', 'blank': 'coat:#6c726e', 'kvm': 'plastic:#30363a', 'fan': 'plastic:#30363a', 'ups': 'plastic:#8f9088'}.get(kind)
    burnt = (lambda p: p.lay('#0e0d0c', p.patches(.42, 13, 'burnt', seed, edge=.4) * .8)) if broken else (lambda p: None)
    if body is None: return y + tall
    leds: list = []

    def face(p):
        g = p.rng('unit', kind, seed)
        w, h = p.w, p.h
        led = lambda x, yy, c=0: leds.append((x / w, yy / h, c))
        if kind == 'server':
            for i in range(4): panel(p, 3 + i * 7.5, 1.2, 9.6 + i * 7.5, h - 1.2, '#22282a', .09), p.lift(p.box(8.2 + i * 7.5, 2, 9 + i * 7.5, h - 2, .1) * .12), led(4.2 + i * 7.5, h - 2.2, int(g.random() < .2))
            grille(p, 35, 1.4, w - 9, h - 1.4, 1.6, .7, .13), panel(p, w - 7.6, 1.4, w - 2.6, h - 1.4, '#555b5a', .06), led(w - 6.4, 2.4), led(w - 4.4, 2.4, 1), led(w - 6.4, h - 2.4, 2)
        elif kind == 'drives':
            for i in range(12):
                x = 2.6 + i * (w - 5.2) / 12
                if broken and i in (3, 4, 9): p.lay('#0b0d0e', p.box(x, 1.4, x + 3.6, h - 1.4, .1)); continue
                panel(p, x, 1.4, x + 3.7, h - 1.4, '#23292b', .1), p.lift(p.box(x + .7, 4.4, x + 3, 5.4, .1) * .14), grille(p, x + .7, 6.4, x + 3, h - 2, 1.4, .6, .12), led(x + 1.4, 2.9, int(g.random() < .15)), led(x + 2.6, 2.9, 2)
        elif kind == 'big':
            frame(p, 2.4, 1.6, w - 2.4, h - 1.6, .7), grille(p, 5, 3.4, w * .58, h - 3.4, 2, .9, .22), panel(p, w * .64, 3.6, w - 6, h * .5, '#22282a', .07)
            for i in range(3): led(w * .68 + i * 2.6, h * .7, i % 3), p.lay('#a9a690', p.box(w * .68 + i * 2.6 - .6, h * .8, w * .68 + i * 2.6 + .7, h * .84, .1) * .7)
        elif kind in ('switch', 'patch'):
            for r in (0, 1):
                for i in range(12):
                    x, yy = 5 + i * 3.3 + (i // 6) * 1.6, 1.3 + r * (h / 2 - .6)
                    panel(p, x, yy, x + 2.6, yy + h / 2 - 1.5, '#0f1213', -.04)
                    if kind == 'switch' and g.random() < .75: led(x + .7, yy + .4, int(g.random() < .3))
            p.lay('#b9b6a4', p.box(5, h / 2 - .35, 46, h / 2 + .15, .1) * .5)
        elif kind == 'blank': bolts(p, 1.6, r=.7), p.lift(-p.box(w * .3, h * .3, w * .7, h * .38, .2) * .05), scratch(p, w * .3, h * .7, w * .5, h * .4)
        elif kind == 'fan':
            for i in range(5):
                x = 5.6 + i * (w - 11) / 4.6
                p.lay('#0f1213', p.disc(x, h / 2, h * .42, .3)), p.lift(step(np.abs(np.hypot(p.x - x, p.y - h / 2) - h * .22), .4, .1) * .13), p.lay('#4d5558', p.disc(x, h / 2, .8, .3))
        elif kind == 'ups':
            panel(p, w * .4, 1.4, w * .6, h - 1.4, '#1b2021', .06), grille(p, 4, 1.8, w * .32, h - 1.8, 1.8, .8, .15), led(w * .66, h * .5), led(w * .7, h * .5, 1)
        elif kind == 'kvm': panel(p, 2.4, 1.4, w - 2.4, h - 1.4, '#1a1f20', .08)
        burnt(p)
    s.box((x0, y + .08, z), (x1, y + tall - .08, 1.05), body, {'north': face}, skip=('south',), detail=2)
    for x in (x0 + .1, x1 - .5):
        if kind in ('server', 'drives', 'big', 'ups'): s.box((x, y + .4, .3), (x + .4, y + tall - .4, z), 'zinc' if kind != 'ups' else 'plastic:#565b58', skip=('south',))
    if kind == 'kvm':
        front(s, 3.4, y + .7, 12.6, y + tall - .7, z - .07, 'glow:#4f9a72' if on else 'plastic:#36413f', (lambda p: picture(p, 'text', BLUE_TUBE, seed)) if on else lambda p: dead(p, broken, seed), detail=2, **(dict(lit=15, shade=False) if on else {}))
    if on and kind not in ('blank', 'patch', 'fan', 'kvm'):
        def lamps(p):                                                   # one glowing face for a machine, cut to its lamps, whose places its front knows once it has been painted
            m = np.zeros_like(p.x)
            for x, yy, c in leds:
                d = p.box(x * p.w - .5, yy * p.h - .5, x * p.w + .5, yy * p.h + .5)
                p.lay(('#9fe0a0', '#f0bf6a', '#8fc4e0')[c], d), np.maximum(m, d, out=m)
            p.cut(m < .5)
        front(s, x0, y + .08, x1, y + tall - .08, z - .06, 'glow:#9fe0a0', lamps, detail=2, lit=15, shade=False)
    return y + tall


def _rack(state: str, units: tuple, seed: int = 0, cables: tuple = (), door: bool = False) -> Solid:
    """A cabinet of the machine room: posts with rows of holes, what is screwed in between, a mesh of holes behind. It fills its
    block, so that the ones beside it need not be drawn where they touch; a stack of them is one tall cabinet."""
    s = Solid(f'server_rack_{state}{seed}', along='xy')
    broken = state == 'broken'
    steel = 'coat:#444b4b'

    def flank(p):
        frame(p, 2, 1.6, p.w - 2, p.h - 1.6, .7, .1), weep(p, (6, 21), 2, (5, 11), strength=.25), dusty(p, .2)
        if broken: p.lay('#0e0d0c', p.patches(.3, 14, 'burnt', edge=.4) * .6)

    def rear(p):
        frame(p, 2, 1.2, p.w - 2, p.h - 1.2, .8, .12), grille(p, 4, 3, p.w - 4, p.h - 3, 2, .9, .16), p.lift(p.box(p.w / 2 - .7, 1.4, p.w / 2 + .7, p.h - 1.4, .2) * .1)
        panel(p, p.w * .54, p.h * .44, p.w * .54 + 2, p.h * .6, 'silver', .1)

    def post(p):                                                        # a strip of square holes
        p.lay('#0f1213', p.every(1.7, .8, 'y', .9) * (np.abs(p.x - p.w / 2) < .55)), p.lift(step(p.x, .7, 0) * .06)
    s.box((0, 0, 1.0), (16, 16, 16), steel, {'west': flank, 'east': flank, 'south': rear, 'up': lambda p: (vent(p, 6, 8, p.w - 6, p.h - 8, 2.4), dusty(p, .6, 'all')), 'north': lambda p: (p.lift(-.12), p.lay('#0b0d0e', p.box(2, 0, p.w - 2, p.h, 1) * .75))})
    for x in (0, 14.8): s.box((x, 0, 0), (x + 1.2, 16, 1.0), steel, {'north': post}, skip=('south',))
    with s.only(down=False): s.box((1.2, 0, .1), (14.8, 1.2, 1.0), steel, {'north': lambda p: (vent(p, 3, .6, p.w - 3, p.h - .4, 1.2), dusty(p, .5))}, skip=('south', 'west', 'east'))
    with s.only(down=True): s.box((1.2, 0, .7), (14.8, 1.2, 1.0), 'coat:#6c726e', {'north': lambda p: bolts(p, 1.2, r=.6)}, skip=('south', 'west', 'east'))
    with s.only(up=False): s.box((1.2, 14.8, .1), (14.8, 16, 1.0), steel, {'north': lambda p: (panel(p, p.w * .36, .5, p.w * .64, p.h - .6, '#8d8f86', .05), bolts(p, 1.1, r=.5))}, skip=('south', 'west', 'east'))
    with s.only(up=True): s.box((1.2, 14.8, .7), (14.8, 16, 1.0), 'plastic:#23282a', {'north': lambda p: p.lift(-p.box(4, p.h * .3, p.w - 4, p.h * .7, .2) * .1)}, skip=('south', 'west', 'east'))
    y = 1.2
    for i, kind in enumerate(units): y = _unit(s, y, kind, state, seed * 10 + i)
    for n, ((xa, ya), (xb, yb), sag, colour) in enumerate(cables):
        kind = f'plastic:{colour}' if colour else 'rubber'
        wire(s, *slack((xa, ya - .2, .3 - n * .06), (xb, yb - .2, .3 - n * .06), sag, 4), r=.17, mat=kind)
        for x, y in ((xa, ya), (xb, yb)): s.box((x - .27, y - .4, -.1), (x + .27, y + .25, .7), kind, skip=('south', 'down'))
    holes = lambda p: p.cut((p.x % 2 < 1) & (p.y % 2 < 1) & (p.box(3, 3, p.w - 3, p.h - 3) > .5) & ((np.abs(p.y - p.h / 2) > 2) & (np.abs(p.x - p.w / 2) > 1)))
    if door:                                                            # a leaf of mesh, burst from one hinge
        with s.turned(('y', 24, (1, 8, 0)), ('z', 5, (1, 2, 0))): s.box((.6, 1.2, -.35), (15.2, 15, 0), steel, {'north': lambda p: (frame(p, 1, 1, p.w - 1, p.h - 1, .7), dent(p, p.w * .6, p.h * .5, 6), holes(p)), 'south': lambda p: (holes(p),)})
    return s


@makes('server_rack')
def server_rack(k):
    from .retail import looks
    yellow, blue, grey = '#b09a50', '#4b6a7c', '#8a8c84'

    port = lambda i: 14.7 - (6.3 + i * 3.3 + (i // 6) * 1.6) / 4         # where the sockets of a switch are

    def net(seed, y0, *ends):                                           # cables from the sockets at y0 to those at each of the heights
        g = np.random.default_rng(seed)
        up, down = g.permutation(12), {y: list(g.permutation(12)) for y in ends}
        out = []
        for i, y in enumerate(ends):
            a = port(up[i])
            b = next(v for v in down[y] if abs(port(v) - a) > 1.5)
            down[y].remove(b)
            out.append(((a, y0), (port(b), y), float(g.uniform(.4, 1.5)), (yellow, blue, grey, blue, None)[i % 5]))
        return tuple(out)
    a = ('ups', 'big', 'server', 'server', 'blank', 'switch')                # from the floor up, eight units each
    b = ('drives', 'drives', 'server', 'server', 'blank', 'fan')
    c = ('server', 'server', 'gap', 'patch', 'switch', 'patch', 'blank', 'server')
    d = ('server', 'kvm', 'server', 'server', 'gap2')
    looks(k, 'server_rack', {
        'state=on': [_rack('on', a, 0), _rack('on', b, 1), _rack('on', c, 2, net(4, 8.9, 7.2, 7.2, 7.2, 7.2, 10.6, 7.2, 5.5, 5.5)), _rack('on', d, 3)],
        'state=off': [_rack('off', b, 1), _rack('off', c, 2, net(9, 8.9, 7.2, 10.6, 7.2, 5.5, 7.2)), _rack('off', ('ups', 'big', 'gap', 'server', 'blank', 'server'), 4)],
        'state=broken': [_rack('broken', ('drives', 'gap', 'server', 'gap2', 'patch', 'server'), 5, net(3, 12.4, 1.4, 5, 5, 1.4)), _rack('broken', ('ups', 'gap2', 'big', 'gap', 'server'), 6, (), True)]})
    k.show('a row of racks', *[(f'server_rack[facing=north,state={x}]', i, y, 0) for i, x in enumerate(('on', 'on', 'off', 'on', 'broken')) for y in (0, 1)])


def _radio(state: str) -> Solid:
    """A signals bench: a transmitter under two receivers in a frame of angle iron, a handset on its curly cord, a whip."""
    s = Solid(f'radio_station_{state}')
    on, broken = state == 'on', state == 'broken'
    panel_ = 'hammer:#6b7466'
    for x in (1.2, 14.0):                                               # the frame
        for z in (3.0, 12.6): s.box((x, 0, z), (x + .8, 12.6, z + .8), IRONY, skip=('down',))
        s.box((x, 0.4, 3.8), (x + .8, 1.2, 12.6), IRONY, skip=('north', 'south')), s.box((x, 6.7, 3.8), (x + .8, 7.4, 12.6), IRONY, skip=('north', 'south'))
    s.box((2, .4, 3.2), (14, 1.2, 13.2), IRONY, skip=('west', 'east')), s.box((2, 6.8, 3.3), (14, 7.3, 13.2), IRONY, skip=('west', 'east'), on={'up': lambda p: dusty(p, .6, 'all')})

    def low(p):                                                         # the transmitter: tuning drum, meters, a row of switches, louvres
        frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .5, .08), bolts(p, 1.8, r=.7, colour='silver')
        vent(p, 5, p.h - 6, p.w * .45, p.h - 2.4, 1.7), panel(p, p.w * .5, p.h - 5.4, p.w - 5, p.h - 2.6, '#c1bda4', .03)
        p.lay('#35382f', p.box(p.w * .53, p.h - 4.4, p.w * .7, p.h - 3.6, .1) * .7)
        if broken: p.lay('#12110f', p.patches(.3, 12, 'burnt', edge=.5) * .75)
    s.box((2.1, 1.25, 3.4), (13.9, 6.6, 12.8), {'north': panel_, 'all': ARMY}, {'north': low, 'south': lambda p: (vent(p, 4, 3, p.w - 4, p.h - 3, 2), weep(p, (6,), p.h * .5, (2, 4)))}, detail=2)
    gauge(s, 11.9, 4.8, 3.4, 1.25, lambda p: dial(p, .58 if on else 0, lit=on, glass='cracked' if broken else 'whole', seed=2), .3, 10, lit=13 if on else 0)
    gauge(s, 9.0, 5.1, 3.4, .9, lambda p: dial(p, .3 if on else 0, lit=on), .25, 8, lit=13 if on else 0)
    s.cyl('z', (5.6, 4.4), 1.5, 2.9, 3.4, 'zinc', sides=10, caps=(True, False), cap=lambda p: [p.lift(-p.draw(lambda d, at, a=a: d.line([at(p.w / 2 + math.cos(a) * p.w * .4, p.h / 2 + math.sin(a) * p.w * .4), at(p.w / 2 + math.cos(a) * p.w * .5, p.h / 2 + math.sin(a) * p.w * .5)], fill=255, width=3)) * .3) for a in np.arange(20) * math.pi / 10], detail=2)
    knob(s, 5.6, 4.4, 2.9, .95, .8, turn=205)
    for i, x in enumerate((12.6, 11.4, 10.2, 9.0)): s.box((x - .25, 3.0, 2.9), (x + .25, 3.5, 3.4), 'chrome', skip=('south',)) if not (broken and i == 2) else None
    for x in (2.3, 13.2): s.tube([(x + .25, 2.2, 3.4), (x + .25, 2.2, 2.5), (x + .25, 5.6, 2.5), (x + .25, 5.6, 3.4)], .2, 'chrome', ends=False)
    pilot(s, 7.4, 5.7, 3.4, '#8fd08c', on, .3), pilot(s, 7.4, 3.2, 3.4, '#c4513f', on, .3)

    # upper left: the receiver, its tuning scale lit
    def rec(p):
        frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2, .5, .08), bolts(p, 1.7, r=.6, colour='silver')
        if broken: p.lay('#12110f', p.patches(.3, 12, 'burnt', edge=.5) * .6)

    def scale(p):
        if on: burn(p, np.abs(p.x / p.w - .5) * 1.2 + np.abs(p.y / p.h - .5) * .8, '#8f7440', '#dcbc79', '#fbe9b4', .3)
        else: p.fill('#6d6750'), dusty(p, .4)
        for i in range(17): p.lay('#2b2519', p.box(1.6 + i * (p.w - 3.2) / 16 - .2, p.h * .3, 1.6 + i * (p.w - 3.2) / 16 + .2, p.h * (.62 if i % 4 else .8), .05) * .9)
        p.lay('#a03d30', p.box(p.w * .37, .5, p.w * .37 + .7, p.h - .5, .1))
        if broken: star(p, p.w * .7, p.h * .4, 6, 6, 3)
    s.box((6.6, 7.3, 3.8), (13.9, 12.0, 12.4), {'north': panel_, 'all': PALE_ARMY}, {'north': rec, 'up': lambda p: (vent(p, 3, 4, p.w - 3, p.h - 4, 2), dusty(p, .6, 'all'))}, detail=2)
    s.box((7.4, 9.6, 3.5), (13.2, 11.4, 3.8), IRONY, skip=('south',)), front(s, 7.7, 9.85, 12.9, 11.15, 3.44, 'glow:#dcbc79' if on else 'plastic:#6d6750', scale, detail=2, **(dict(lit=15, shade=False) if on else {}))
    knob(s, 12.6, 8.5, 3.8, .75, .7, turn=120), knob(s, 10.7, 8.4, 3.8, .55, .5, turn=250), knob(s, 9.3, 8.4, 3.8, .55, .5, turn=310), knob(s, 7.8, 8.5, 3.8, .5, .5, turn=20)

    # upper right: the loudspeaker and what feeds it
    def horn_(p):
        frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2, .5, .08), bolts(p, 1.7, r=.6, colour='silver')
        c = (p.w * .5, p.h * .4)
        p.lift(p.disc(*c, p.w * .36, .4) * .06 - p.disc(*c, p.w * .32, .4) * .1), p.lay('#14181a', p.disc(*c, p.w * .3, .3) * ((np.hypot((p.x - c[0]) % 1.8 - .9, (p.y - c[1]) % 1.8 - .9) < .62)))
        if broken: p.cut(p.disc(p.w * .56, p.h * .44, 2.4) > .5)
    with s.turned(*([('z', 6, (4, 7.3, 8)), ('y', -13, (4, 7.3, 8))] if broken else [])):
        s.box((2.2, 7.32, 4.4), (6.3, 12.2, 11.4), {'north': panel_, 'all': 'hammer:#5d6470'}, {'north': horn_, 'up': lambda p: dusty(p, .6, 'all')}, detail=2, hollow=broken)
        knob(s, 3.4, 8.2, 4.4, .45, .4, turn=70), knob(s, 5.1, 8.2, 4.4, .45, .4, turn=160)

    # on top: headphones, a note pad with a pencil; the handset on the flank
    s.cyl('x', (12.7, 8.3), .85, 8.2, 8.8, 'plastic:#23282a', sides=6), s.cyl('x', (12.7, 8.3), .85, 11.2, 11.8, 'plastic:#23282a', sides=6)
    s.tube([(8.5, 13.3, 8.3), (8.7, 14.3, 8.6), (10, 14.9, 8.8), (11.3, 14.3, 8.6), (11.5, 13.3, 8.3)], .22, 'chrome', ends=False)
    with s.turned(('y', -14, (4.4, 12.3, 7))): s.box((2.9, 12.2, 5.4), (5.4, 12.5, 9), 'paper', {'up': lambda p: ([p.lay('#4a4f55', p.box(1, 1.6 + i * 1.1, 1 + (p.w - 2) * (.9, .7, .8, .5, .3, .2)[i], 2 + i * 1.1, .1) * .7) for i in range(4)], p.lay('#8f3f35', p.box(0, 0, p.w, .8, .1)))}, skip=('down',)), s.tube([(5.0, 12.65, 5.8), (3.6, 12.65, 8.2)], .13, 'plastic:#b0863f', sides=4)
    down = broken
    with s.turned(*([('x', 82, (15.2, 6, 5.6)), ('y', 20, (15.2, 6, 5.6))] if down else []), move=(0, -5.6, 0) if down else (0, 0, 0)):
        s.box((14.95, 6.6, 5.3), (15.6, 10.2, 6.1), 'plastic:#23282a')
        for y in (6.2, 9.6): s.box((14.85, y, 4.7), (15.7, y + 1.1, 5.5), 'plastic:#23282a')
    if not down: s.box((14.8, 8.0, 5.2), (15.1, 9.2, 6.3), 'zinc', skip=('west',))
    curl = [(15.3, 6.3, 5.8)] if not down else [(15.4, .6, 6.4)]
    for i in range(5): curl.append((15.2 + (.32 if i % 2 else -.25), (5.4 - i * .75) if not down else .7 + i * .5, 5.6 - i * .45 + (.2 if i % 2 else 0)))
    wire(s, *curl, (14.6, 2.0 if not down else 3.4, 3.2), r=.13)
    # the whip on its porcelain foot
    s.cyl('y', (3.4, 10.4), .7, 12.2, 13.4, 'plastic:#8a5a40', sides=6, r2=.45) if not broken else None
    if broken: s.tube([(12.9, 12.3, 11.8), (13.1, 15, 12.6), (14.6, 17.4, 13.4), (15.8, 16.6, 14.6)], .16, 'chrome', sides=3)
    else: s.tube([(3.4, 13.4, 10.4), (3.3, 18, 10.6), (2.8, 23.5, 11.2)], .16, 'chrome', sides=3), s.cyl('y', (2.8, 11.2), .3, 23.4, 24, 'plastic:#23282a', sides=6)
    wire(s, (3.4, 8.2, 11.4), (3.2, 7.6, 12.6), (5, 6.9, 13.7), (9, 5.6, 13.9), (10, 4.4, 12.8), r=.18), wire(s, (12, 3, 12.8), (12.6, 2, 14.2), (13.2, .25, 14.6), (15.6, .25, 14.9), r=.22)
    return s


@makes('radio_station')
def radio_station(k):
    k.states('radio_station', {f'state={x}': _radio(x) for x in STATES})


def _mast() -> Solid:
    """An aerial for a roof: a thin mast in a cast foot, a fishbone pointing north, a folded dipole, a whip; stays keep it up."""
    s = Solid('comms_antenna')
    s.box((5.6, 0, 5.6), (10.4, .6, 10.4), 'zinc', {'up': lambda p: ([bolt(p, x, y, 1) for x in (1.8, p.w - 1.8) for y in (1.8, p.h - 1.8)], dusty(p, .4, 'all'))}, skip=('down',))
    s.cyl('y', (8, 8), 1.0, .6, 2.6, 'zinc', sides=8, r2=.75), s.cyl('y', (8, 8), .48, 2.6, 14, 'zinc', sides=6, caps=(False, False)), s.cyl('y', (8, 8), .34, 14, 27, 'zinc', sides=6, caps=(False, True))
    for y in (7.4, 13.4): s.cyl('y', (8, 8), .75, y, y + .8, 'iron', sides=6)
    # the fishbone: a boom, rods that shorten to its nose, a hoop that is driven
    s.box((7.7, 19.2, 1.0), (8.3, 19.7, 14.6), 'zinc'), s.box((7.3, 18.7, 7.3), (8.7, 20.2, 8.0), 'iron')
    for i, z in enumerate((1.4, 3.6, 6.0, 9.4, 14.0)):
        w = (2.9, 3.3, 3.7, 0, 5.0)[i]
        if i == 1: s.tube([(8 - w, 19.7, z), (8.2, 19.85, z)], .16, 'chrome', sides=3), s.tube([(8.3, 19.85, z), (9.8, 19.8, z), (11, 18.6, z + .3)], .16, 'chrome', sides=3)     # a bird sat here
        elif w: s.tube([(8 - w, 19.85, z), (8 + w, 19.85, z)], .16, 'chrome', sides=3)
        else: s.tube([(8, 19.1, z), (3.8, 19.1, z), (3.5, 19.5, z), (3.8, 20.0, z), (12.2, 20.0, z), (12.5, 19.5, z), (12.2, 19.1, z), (8, 19.1, z)], .16, 'chrome', sides=3, ends=False)
    s.tube([(8, 14.8, 8), (11.6, 15.4, 8)], .26, 'zinc', sides=4), s.tube([(11.6, 11.8, 8), (11.6, 19, 8)], .2, 'chrome', sides=3), s.cyl('y', (11.6, 8), .42, 14.9, 15.9, 'plastic:#23282a', sides=6)
    s.cyl('y', (8, 8), .14, 27, 30.5, 'copper', sides=4, r2=.05)
    # weather-proof box, the cable from the fishbone down to it, stays
    s.box((8.6, 4.0, 6.9), (10.8, 7.0, 9.1), 'plastic:#8d8f86', {'east': lambda p: (bolts(p, 1.1, r=.5), panel(p, p.w * .3, 2, p.w * .7, 3.4, '#a5483a', .05), weep(p, (3,), 4, (2, 3))), 'up': lambda p: dusty(p, .6, 'all')}), s.box((8.4, 6.8, 6.7), (11.1, 7.2, 9.3), 'plastic:#7a7d75')
    wire(s, (8.2, 19.2, 9.4), (8.6, 17.4, 8.8), (8.7, 12, 8.6), (9.2, 8.4, 8.4), (9.6, 7.1, 8.2), r=.17), wire(s, (9.6, 4.1, 8.4), (9.9, 2, 9), (10.6, .8, 9.8), (11.6, .2, 11), (13, .2, 13.8), r=.2)
    for i, a in enumerate((35, 155, 275)):
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        s.tube([(8 + c * .5, 13.8, 8 + d * .5), (8 + c * 6.9, .5, 8 + d * 6.9)], .09, 'chrome', sides=3), s.box((8 + c * 6.9 - .5, 0, 8 + d * 6.9 - .5), (8 + c * 6.9 + .5, .6, 8 + d * 6.9 + .5), 'zinc', skip=('down',))
    return s


@makes('comms_antenna')
def comms_antenna(k):
    k.prop('comms_antenna', _mast())


def _gauges(state: str) -> Solid:
    """A bunker's instrument board: hammer-tone steel on a frame, dials of two sizes, a row of switches, lamps with bars under
    them for names nobody reads any more."""
    s = Solid(f'soviet_gauge_panel_{state}', ground=False, along='x')
    on, broken = state == 'on', state == 'broken'
    green = 'hammer:#5f7466'

    def face(p):
        X, Y = lambda x: (16 - x) * 4, lambda y: (15 - y) * 4
        for x, y, w in ((12.1, 6.55, 4), (4.9, 6.55, 4), (8.5, 8.1, 2.6)): p.lay('#c1bda4', p.box(X(x) - w * 2, Y(y) - 1.2, X(x) + w * 2, Y(y) + 1.2, .1) * .85), p.lay('#2e312c', p.box(X(x) - w * 1.5, Y(y) - .4, X(x) + w, Y(y) + .4, .1) * .7)
        for i in range(7): p.lay('#c1bda4', p.box(X(13.4 - i * 1.8) - 2.2, Y(2.55) - .8, X(13.4 - i * 1.8) + 2.2, Y(2.55) + .8, .1) * .8)
        p.lay('#a5463a', p.box(X(14.6), Y(5.65), X(1.4), Y(5.5), .1) * .55)
        weep(p, (X(12.1), X(4.9)), Y(7.4), (6, 14), (.8, 1.6), strength=.35)
        for x in (.9, 15.1):
            for y in (1.9, 8, 14.1): bolt(p, X(x), Y(y), 1.3, 'silver'), weep(p, (X(x),), Y(y) + 1, (4, 11), (.8, 2), strength=.5)
        if broken: p.lay('#171410', p.patches(.22, 22, 'burnt', edge=.5) * .7), scratch(p, X(9), Y(11), X(6), Y(9.4), STEEL, 1), p.lay('#101313', p.disc(X(4.9), Y(10.4), 9.6, .4)), p.lift(step(np.abs(np.hypot(p.x - X(4.9), p.y - Y(10.4)) - 10), 1, .3) * .1)
        elif not on: dusty(p, .18, 'all')
    s.box((0, 1, 14.8), (16, 15, 15.3), green, {'north': face, 'up': lambda p: dusty(p, .6, 'all')}, skip=('west', 'east'), detail=2)
    s.box((.8, 1.6, 15.3), (15.2, 14.4, 16), IRONY)
    with s.only(west=False): s.box((0, 1, 14.8), (.5, 15, 15.3), green, only=('west',))
    with s.only(east=False): s.box((15.5, 1, 14.8), (16, 15, 15.3), green, only=('east',))
    s.box((0, 14.5, 14.3), (16, 15, 14.8), IRONY, skip=('south', 'west', 'east'), on={'up': lambda p: dusty(p, .7, 'all')})
    v = (.62, .4, .71, .33, .55) if on else (0, 0, 0, 0, 0)
    look = lambda i, **kw: (lambda p: dial(p, v[i], lit=on, seed=i, **kw))
    gauge(s, 12.1, 10.4, 14.8, 2.9, look(0, ticks=13), .6, 12, lit=13 if on else 0)
    if not broken: gauge(s, 4.9, 10.4, 14.8, 2.9, look(1, ticks=13, red=(.0, .2)), .6, 12, lit=13 if on else 0)
    else:                                                               # one dial has been taken; its leads hang out
        for i, (m, x) in enumerate((('#8f4238', 4.1), ('#b09a50', 5.2), ('#47677c', 5.9))): wire(s, (x, 11 - i * .4, 14.85), (x - .3, 10.4 - i, 13.6), (x + .5, 8.2 - i * .8, 13.5), (x + .1, 7.2 - i * .5, 13.9), r=.13, mat=f'plastic:{m}')
        ring(s, 'z', (4.9, 10.4, 14.7), 2.75, .16, 'iron', 10, arc=210, start=60)
    gauge(s, 8.5, 12.4, 14.8, 1.35, look(2), .4, 10, lit=13 if on else 0)
    gauge(s, 8.5, 9.6, 14.8, 1.35, look(3, glass='cracked' if broken else 'whole'), .4, 10, lit=13 if on else 0)
    for i in range(7):                                                  # switches, a lamp over each
        x = 13.4 - i * 1.8
        s.cyl('z', (x, 3.6), .42, 14.5, 14.8, 'chrome', sides=6, caps=(True, False))
        up = (i * 5 + 2) % 3 != 0 if on else i == 4
        with s.turned(('x', 32 if up else -32, (x, 3.6, 14.5))): s.box((x - .17, 3.43, 13.5), (x + .17, 3.77, 14.5), 'chrome', skip=('south',)) if not (broken and i in (2, 5)) else None
        pilot(s, x, 4.75, 14.8, ('#8fd08c', '#8fd08c', '#e0b25c', '#8fd08c', '#c4513f', '#8fd08c', '#e0b25c')[i], on and i not in (2, 4), .36)
    return s


@makes('soviet_gauge_panel')
def soviet_gauge_panel(k):
    k.states('soviet_gauge_panel', {f'state={x}': _gauges(x) for x in STATES})


def _clock(state: str) -> Solid:
    """A station clock: a deep steel case, an enamel dial, a glass that has browned."""
    s = Solid(f'bunker_wall_clock_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    c = (8, 8.4)
    hour, minute = {'on': (10, 9), 'off': (4, 47), 'broken': (2, 26)}[state]

    def face(p):
        r = p.w / 2
        p.fill('#cfcbb8' if on else '#b9b39c'), p.lift((p.cloud(20, 'aged', octaves=3) - .5) * .07), p.lay('#8a734a', step(middle(p), .75, 1.05) * .35)
        P = lambda a, k: (r + math.sin(a) * r * k, r - math.cos(a) * r * k)
        p.lay('#2a2c2b', p.draw(lambda d, at: [d.line([at(*P(i * math.pi / 30, .9)), at(*P(i * math.pi / 30, .7 if i % 5 == 0 else .83))], fill=255, width=round((1.5 if i % 15 == 0 else 1.05 if i % 5 == 0 else .4) * SS)) for i in range(60)]))
        hands = lambda which: p.draw(lambda d, at: [d.line([at(*P(a, -.16)), at(*P(a, k))], fill=255, width=round(w * SS)) for a, k, w in which])
        h = [((hour % 12 + minute / 60) * math.pi / 6, .5, 1.9)] + ([] if broken else [(minute * math.pi / 30, .78, 1.3)])
        m = hands(h)
        p.lift(-p.shift(m, .9, 1.1) * .13), p.lay('#1f2221', m)
        if on: p.lay('#a5463a', hands([(38 * math.pi / 30, .8, .55)]))
        p.lay('#3b3e3c', p.disc(r, r, 1.5, .3))
        if broken: p.lift(-p.shift(p.box(r + 1, p.h * .7, r + 8.6, p.h * .7 + 1.2, .1), .8, 1) * .12), p.lay('#1f2221', p.draw(lambda d, at: d.line([at(r - 3, p.h * .84), at(r + 7.4, p.h * .74)], fill=255, width=5))), star(p, r * .7, r * .8, r * .95, 9, 5, .1)
        lean = p.x + p.y * .7
        p.lift((step(np.abs(lean - p.w * .55), p.w * .09, p.w * .07) + step(np.abs(lean - p.w * .73), p.w * .025, p.w * .015)) * .06)
        if not on: dusty(p, .5)
    with s.turned(('z', -9 if broken else 0, (8, 12, 15))):
        s.cyl('z', c, 4.3, 14.9, 16, 'coat:#4c5a56', sides=14, caps=(False, True), on=lambda p: weep(p, (p.w * .5,), 0, (1, 2)))
        hoop(s, c, (4.5, 14.35), (4.5, 15.0), 'coat:#4c5a56', 14), hoop(s, c, (4.5, 14.35), (3.9, 14.35), 'coat:#4c5a56', 14), hoop(s, c, (3.9, 14.35), (3.85, 14.75), 'coat:#4c5a56', 14, inward=True), hoop(s, c, (4.5, 15.0), (4.3, 15.0), 'coat:#4c5a56', 14, inward=True)
        disc(s, 'z', -1, c, 14.75, 3.9, 'enamel:#cfcbb8', face, sides=14, detail=3)
        s.cyl('z', (8, 3.8), .42, 14.6, 15.4, 'brass', sides=6, caps=(True, False))
    s.box((7.5, 12.5, 15.4), (8.5, 14, 15.9), 'zinc', on={'north': lambda p: bolt(p, p.w / 2, 1.2, .6)})
    wire(s, (8, 13.8, 15.6), (8.4, 14.7, 15.5), (8.1, 15.1, 16.1), r=.17)
    return s


@makes('bunker_wall_clock')
def bunker_wall_clock(k):
    k.states('bunker_wall_clock', {f'state={x}': _clock(x) for x in STATES})


# --- Boards ----------------------------------------------------------------------------------------------------------


def pinned(p, x0: float, y0: float, x1: float, y1: float, what: str = 'note', tone_: str = '#c9c2a6', turn: float = 0, pin: str = '#a5463a', curl: float = 2.4, seed: int = 0) -> None:
    """A paper on a board: its shadow, print or a picture on it, a corner that has curled, a pin. {@code turn} in degrees."""
    g = p.rng('pinned', seed, x0, y0)
    cx, cy, w, h, a = (x0 + x1) / 2, y0, x1 - x0, y1 - y0, math.radians(turn)
    P = lambda u, v: (cx + (u - w / 2) * math.cos(a) - v * math.sin(a), cy + (u - w / 2) * math.sin(a) + v * math.cos(a))
    poly = lambda q: p.draw(lambda d, at: d.polygon([at(*P(*v)) for v in q], fill=255))
    sheet = poly([(0, 0), (w, 0), (w, h - curl), (w - curl, h), (0, h)])
    p.lift(-np.clip(np.maximum(p.shift(sheet, .9, 1.1), p.shift(sheet, .3, 1.6)) - sheet, 0, 1) * .16)
    p.lay(tone_, sheet), p.lift((p.cloud(9, 'aged', octaves=3) - .5) * sheet * .09), p.lay('#8a734a', p.patches(.2, 9, 'damp', seed, edge=.4) * sheet * .3)
    ink = '#3f4348'
    if what in ('note', 'roster', 'form'):
        y = 3.4
        if what == 'form': p.lay('#5b6a5a', poly([(1.4, 2.4), (w - 1.4, 2.4), (w - 1.4, 4.4), (1.4, 4.4)]) * .85); y = 6
        while y < h - 2.2:
            n = (w - 3) * (.45 + .55 * g.random())
            if what == 'roster':
                p.lay(ink, poly([(1.4, y), (1.4 + n * .4, y), (1.4 + n * .4, y + .6), (1.4, y + .6)]) * .7)
                for k in range(4):
                    if g.random() < .7: u = w * .52 + k * w * .11; p.lay('#a5463a' if g.random() < .2 else ink, poly([(u, y - .1), (u + .9, y - .1), (u + .9, y + .8), (u, y + .8)]) * .75)
            else: p.lay(ink, poly([(1.4, y), (1.4 + n, y), (1.4 + n, y + .6), (1.4, y + .6)]) * .6)
            y += 1.7
    elif what == 'photo':
        p.lay('#4c504c', poly([(1, 1), (w - 1, 1), (w - 1, h - 2.6), (1, h - 2.6)]))
        lo = poly([(1, h * .55), (w * .4, h * .4), (w * .7, h * .52), (w - 1, h * .36), (w - 1, h - 2.6), (1, h - 2.6)])
        p.lay('#8c9189', np.clip(poly([(1, 1), (w - 1, 1), (w - 1, h - 2.6), (1, h - 2.6)]) - lo, 0, 1) * .8), p.lay('#2a2e2c', lo * .55)
        if seed % 2: p.lay('#1d2020', poly([(w * .42, h * .3), (w * .58, h * .3), (w * .64, h - 2.6), (w * .36, h - 2.6)]))
    elif what == 'plan':
        for q in (((1.6, 2.6), (w - 2, 2.6)), ((w - 2, 2.6), (w - 2, h * .62)), ((w - 2, h * .62), (1.6, h * .62)), ((1.6, h * .62), (1.6, 2.6)), ((w * .45, 2.6), (w * .45, h * .4)), ((w * .45, h * .45), (w - 2, h * .45))):
            p.lay('#47596a', p.draw(lambda d, at, q=q: d.line([at(*P(*v)) for v in q], fill=255, width=3)))
        p.lay('#a5463a', p.draw(lambda d, at: d.line([at(*P(*v)) for v in ((w * .2, h * .8), (w * .25, h * .5), (w * .7, h * .3))], fill=255, width=3)))
    back = poly([(w - curl, h - curl), (w, h - curl), (w - curl, h)])
    p.lay(tone_, back), p.lift(back * .07), p.lift(-p.shift(back, -.6, -.4) * sheet * .06)
    if pin:
        x, y = P(w / 2 + (g.random() - .5) * w * .3, 1.4)
        p.lift(-p.disc(x + .7, y + .9, .9, .5) * .2), p.lay(pin, p.disc(x, y, 1, .25)), p.lift(p.disc(x - .3, y - .3, .4, .2) * .25)


def chart(p, x0: float, y0: float, x1: float, y1: float, seed: int = 0, sea: bool = True) -> np.ndarray:
    """An old printed map: land with contour lines, woods, a river or a coast, roads, a grid, folds. Gives where it lies."""
    m = p.box(x0, y0, x1, y1, .2)
    n = p.cloud(max(24, (x1 - x0) * .5), 'land', seed, octaves=4)
    n = n + ((p.x - x0) / (x1 - x0) - .5) * .35 + ((p.y - y0) / (y1 - y0) - .5) * -.2
    p.lay('#b9b08c', m), p.lay('#8f9a78', step(p.cloud(15, 'woods', seed, octaves=3), .52, .6) * m * .6)
    if sea: p.lay('#7f979b', step(n, .4, .37) * m), p.lay('#4d6268', step(np.abs(n - .39), .014, .004) * m * .8)
    for i, v in enumerate((.48, .56, .64, .72, .8)): p.lay('#7a6344', step(np.abs(n - v), .009, .003) * m * (.75 if i % 2 else .45))
    w, h = x1 - x0, y1 - y0
    for road, c, t in ((((-.02, .3), (.25, .36), (.5, .22), (.72, .4), (1.02, .34)), '#8f4a3c', 4), (((.5, .22), (.55, .55), (.42, .8), (.46, 1.02)), '#5a5348', 3), (((.72, .4), (.8, .7), (1.02, .82)), '#5a5348', 3)):
        p.lay(c, p.draw(lambda d, at: d.line([at(x0 + a * w, y0 + b * h) for a, b in road], fill=255, width=t, joint='curve')) * m * .85)
    for i, (a, b) in enumerate(((.5, .22), (.72, .4), (.55, .55))):
        for k in range(5): p.lay('#4a443b', p.box(x0 + a * w + (k % 3) * 1.6 - 3.4, y0 + b * h + (k // 3) * 1.7 + .7, x0 + a * w + (k % 3) * 1.6 - 2.3, y0 + b * h + (k // 3) * 1.7 + 1.8, .1) * m * .75)
    for i in range(1, 6): p.lay('#5b6a70', np.maximum(p.box(x0 + w * i / 6 - .15, y0, x0 + w * i / 6 + .15, y1), p.box(x0, y0 + h * i / 6 - .15, x1, y0 + h * i / 6 + .15)) * m * .35)
    e = np.minimum(np.minimum(p.x - x0, x1 - p.x), np.minimum(p.y - y0, y1 - p.y))
    p.lay('#c5bfa4', step(e, 1.7, 1.4) * m), p.lay('#4a443b', step(np.abs(e - 1.8), .3, .1) * m * .8)
    for i in (1, 2, 3): p.lift((p.box(x0 + w * i / 4 - .5, y0, x0 + w * i / 4, y1, .1) * .06 - p.box(x0 + w * i / 4, y0, x0 + w * i / 4 + .5, y1, .1) * .08) * m)
    p.lift((p.box(x0, y0 + h / 2 - .5, x1, y0 + h / 2, .1) * .06 - p.box(x0, y0 + h / 2, x1, y0 + h / 2 + .5, .1) * .08) * m), p.lay('#8a734a', p.patches(.14, 18, 'stain', seed, edge=.4) * m * .35)
    return m


def sheet(s: Solid, x: float, y: float, w: float, h: float, z: float, what: str = 'note', tone_: str = '#c9c2a6', turn: float = 0, curl: float = .3, pin: str | None = '#a5463a', seed: int = 0, detail: float = 2, on=None, lift: float = 4, side: int = -1) -> None:
    """A paper that hangs from its pin at (x, y): a leaf of its own, a little off the board at its foot. {@code curl} of its
    width has come up at one lower corner ({@code side} -1 the one on the right as one reads it), and shows its back."""
    c = w * curl
    with s.turned(('z', turn, (0, 0, 0)), ('x', lift, (0, 0, 0)), move=(x, y, z)):
        def fn(p):
            (on or (lambda q: pinned(q, 0, 0, q.w, q.h, what, tone_, 0, None, 0, seed)))(p)
            if c: p.cut((p.w - p.x if side < 0 else p.x) + (p.h - p.y) < c * 2 * detail)
        front(s, -w / 2, -h, w / 2, 0, 0, 'paper', fn, detail=detail)
        if c:
            e = side * w / 2
            a, b, t = (e, -h + c, 0), (e - side * c, -h, 0), (e - side * c * .55, -h + c * .55, -c * .75)
            far = tuple(u + v - q for u, v, q in zip(a, b, t))
            s.quad([a, t, b, far] if side < 0 else [b, t, a, far], 'paper', lambda p: (p.fill(tone_), p.lift(.04 - step(p.x / p.w + 1 - p.y / p.h, .5, 1) * .1), p.cut(p.x / p.w > p.y / p.h + .02)), both=True, detail=detail)
        if pin: s.box((-.27, -.75, -.42), (.27, -.2, .1), f'plastic:{pin}', skip=('south',))


def _frame(s: Solid, mat, wide: float = 1.1, z: float = 14.3, y0: float = 1, y1: float = 15, on=None) -> None:
    """Four rails round a board that fills its block."""
    s.box((0, y1 - wide, z), (16, y1, 16), mat, {'up': lambda p: dusty(p, .7, 'all'), 'north': on}), s.box((0, y0, z), (16, y0 + wide, 16), mat, {'north': on})
    for x in (0, 16 - wide): s.box((x, y0 + wide, z + .05), (x + wide, y1 - wide, 16), mat, {'north': on}, skip=('up', 'down'))


def _briefing() -> Solid:
    """Where a raid was talked over: a map on cork, photographs, one red thread that joins them."""
    s = Solid('briefing_board', ground=False)
    s.box((1, 2, 15.3), (15, 14, 16), 'cork', {'north': lambda p: (p.lift(-step(p.y, 3, 0) * .12), [p.lay('#4a3b29', p.disc(x, y, .5, .2) * .8) for x, y in ((9, 5), (38, 9), (44, 41), (12, 43), (31, 40))])}, skip=('west', 'east', 'up', 'down'), detail=2)
    _frame(s, 'timber:#6f5336', 1.1, 14.4, on=lambda p: p.lay('#8a8c80', np.maximum(p.disc(1.1, p.h / 2, .5, .2), p.disc(p.w - 1.1, p.h / 2, .5, .2))) if p.w > p.h else None)
    sheet(s, 10.2, 13.4, 8.6, 7.6, 15.15, turn=1.5, curl=.16, seed=1, lift=1.5, side=1, on=lambda p: (chart(p, 0, 0, p.w, p.h, 3), p.lay('#a5463a', step(np.abs(np.hypot(p.x - p.w * .5, p.y - p.h * .25) - 4), .7, .3) * .9), p.lay('#31567a', p.draw(lambda d, at: d.line([at(p.w * .12, p.h * .86), at(p.w * .3, p.h * .62), at(p.w * .44, p.h * .4)], fill=255, width=6)) * .85)))
    s.box((13.7, 12.6, 14.75), (14.2, 13.1, 15.2), 'plastic:#31567a', skip=('south',))
    sheet(s, 3.7, 13.5, 3.0, 3.6, 15.1, 'photo', '#cfcab6', -5, 0, seed=1), sheet(s, 4.2, 9.2, 3.0, 3.4, 15.1, 'photo', '#c4bfa9', 6, .22, seed=2, pin='#b0863f')
    sheet(s, 2.7, 5.5, 2.3, 2.7, 15.1, 'note', '#c9b872', -3, .3, seed=5, pin=None), sheet(s, 12.3, 5.4, 3.6, 2.6, 15.1, 'form', '#c9c2a6', -4, .2, seed=6), sheet(s, 7.4, 5.5, 3.8, 2.9, 15.1, 'plan', '#b9c0bd', 3, .25, seed=7, pin='#31567a')
    a, b, c, d = (10.0, 11.4, 14.65), (3.7, 13.0, 14.62), (4.2, 8.7, 14.6), (7.4, 5.1, 14.6)
    for n, r_ in enumerate((b, c, d)):
        q = (a[0], a[1], a[2] - .12 + n * .12)
        s.tube([q, tuple((u + v) / 2 - (.25 if i == 1 else 0) for i, (u, v) in enumerate(zip(q, r_))), r_], .09, 'plastic:#a03d30', sides=3, ends=False)
    s.box((9.75, 11.15, 14.5), (10.25, 11.65, 15.1), 'plastic:#a03d30', skip=('south',))
    s.box((4.6, 2.1, 13.5), (11.4, 2.5, 14.4), 'timber:#6f5336', {'up': lambda p: dusty(p, .5, 'all')}, skip=('south',))    # a ledge, its pens
    for x0, x1, z, m in ((5.2, 7.6, 14.1, '#a03d30'), (8.2, 10.4, 13.85, '#31567a')): s.cyl('x', (2.78, z), .27, x0, x1, 'plastic:#b9b6a4', sides=5, caps=(True, False)), s.cyl('x', (2.78, z), .34, x1, x1 + .8, f'plastic:{m}', sides=5)
    return s


@makes('briefing_board')
def briefing_board(k):
    k.prop('briefing_board', _briefing())


def _clipboard(s: Solid, x: float, y: float, turn: float, what: str, seed: int, papers: bool = True) -> None:
    with s.turned(('z', turn, (0, 0, 0)), move=(x, y, 0)):
        s.box((-1.75, -5.2, 14.95), (1.75, 0, 15.2), 'timber_up:#6b5238', skip=('south',))
        if papers: sheet(s, 0, -.5, 3.1, 4.4, 14.85, what, '#cfcab6', 0, .28, None, seed)
        s.box((-.9, -.75, 14.55), (.9, .1, 14.95), 'zinc', {'north': lambda p: p.lift(p.box(0, p.h * .55, p.w, p.h * .75, .1) * .12)}, skip=('south',))
        s.box((-.18, .1, 14.7), (.18, .55, 15.2), 'chrome', skip=('south',))


def _bulletin() -> Solid:
    """The army's board: a steel frame under a little roof, cork, rosters on clipboards that still hang from their hooks."""
    s = Solid('military_bulletin_board', ground=False)
    s.box((.9, 1.9, 15.4), (15.1, 14.1, 16), 'cork', {'north': lambda p: (p.lift(-step(p.y, 5, 0) * .16), p.lay('#8a7a5a', p.box(8, 24, 24, 43, .4) * .25))}, skip=('west', 'east', 'up', 'down'), detail=2)
    _frame(s, ARMY, .9, 14.7, on=lambda p: (weep(p, (p.w * .3, p.w * .8), 1, (2, 5), strength=.4)))
    for x in (.45, 15.55):
        for y in (1.45, 14.55): s.box((x - .25, y - .25, 14.55), (x + .25, y + .25, 14.7), 'zinc', skip=('south',))
    s.quad([(16, 15, 15.6), (16, 14.4, 12.9), (0, 14.4, 12.9), (0, 15, 15.6)], ARMY, lambda p: dusty(p, .5, 'all'), both=True)
    s.box((1.6, 13.2, 15.1), (14.4, 13.8, 15.4), 'zinc', skip=('south',))                                              # a rail with its hooks
    _clipboard(s, 12.6, 12.9, -1.5, 'roster', 1), _clipboard(s, 8.4, 12.9, 2.5, 'form', 2), _clipboard(s, 4.2, 12.9, -7, 'note', 3, False)
    sheet(s, 11.6, 7.0, 4.8, 4.4, 15.25, 'roster', '#c9c2a6', 2, .2, seed=9, side=1), sheet(s, 6.6, 7.2, 3.2, 4.2, 15.2, 'plan', '#b3bcb6', -3, .25, '#31567a', 8), sheet(s, 3.0, 6.9, 2.6, 2.2, 15.2, 'note', '#c9b872', 5, .3, '#b0863f', 11)
    s.box((2.0, 2.2, 14.9), (4.2, 3.4, 15.4), ARMY, {'north': lambda p: (vent(p, 1, 1, p.w - 1, p.h - .6, 1.2))}, skip=('south',))
    return s


@makes('military_bulletin_board')
def military_bulletin_board(k):
    k.prop('military_bulletin_board', _bulletin())


# --- Pictures on signs ----------------------------------------------------------------------------------------------


def emblem(p, kind: str, cx: float, cy: float, r: float) -> np.ndarray:
    """A pictogram as a mask, {@code r} half its height."""
    P = lambda x, y: (cx + x * r, cy + y * r)
    x, y = (p.x - cx) / r, (p.y - cy) / r
    d, a = np.hypot(x, y), np.arctan2(y, x)
    soft = .22 / r
    dsc = lambda u, v, k: step(np.hypot(x - u, y - v), k + soft, k - soft)
    poly = lambda *q: p.draw(lambda c, at: c.polygon([at(*P(*v)) for v in q], fill=255))
    line = lambda w, *q: p.draw(lambda c, at: (c.line([at(*P(*v)) for v in q], fill=255, width=max(2, round(w * r * SS)), joint='curve'), [c.ellipse([*at(*P(u - w / 2, v - w / 2)), *at(*P(u + w / 2, v + w / 2))], fill=255) for u, v in q]))
    ringed = lambda k, w: step(np.abs(d - k), w / 2 + soft, w / 2 - soft)
    any_ = lambda *m: np.maximum.reduce(m)
    if kind == 'trefoil':
        blade = np.abs((a + math.pi / 2 + math.pi / 3) % (2 * math.pi / 3) - math.pi / 3)
        return any_(step(d, .2 + soft, .2 - soft), step(d, 1 + soft, 1 - soft) * step(d, .3 - soft, .3 + soft) * step(blade * d, .5236 * d + soft, .5236 * d - soft))
    if kind == 'biohazard':
        big, small, rings_ = [], [], []
        for i in range(3):
            t = -math.pi / 2 + i * 2 * math.pi / 3
            u, v = math.cos(t), math.sin(t)
            big.append(dsc(u * .46, v * .46 + .05, .53)), small.append(dsc(u * .62, v * .62 + .05, .4))
            small.append(step(np.abs(x * -v + (y - .05) * u), .09, .05) * step(x * u + (y - .05) * v, .5, .6))
        m = np.clip(any_(*big) - any_(*small), 0, 1)
        q = np.hypot(x, y - .05)
        m = m * step(q, .1, .15)
        return any_(m, step(np.abs(q - .47), .085 + soft, .085 - soft) * any_(*small[::2]) * (1 - any_(*[dsc(math.cos(-math.pi / 2 + i * 2 * math.pi / 3) * .62, math.sin(-math.pi / 2 + i * 2 * math.pi / 3) * .62 + .05, .0) for i in range(3)])))
    if kind == 'warning':
        m = np.clip(poly((0, -1), (1.12, .92), (-1.12, .92)) - poly((0, -.62), (.8, .74), (-.8, .74)), 0, 1)
        return any_(m, poly((-.13, -.3), (.13, -.3), (.08, .3), (-.08, .3)), dsc(0, .52, .12))
    if kind == 'halt':                                                  # a ring, a bar across a hand
        hand = any_(line(.17, (-.3, -.1), (-.3, -.42)), line(.17, (-.1, -.1), (-.1, -.6)), line(.17, (.1, -.1), (.1, -.58)), line(.17, (.3, -.1), (.3, -.4)), poly((-.39, -.12), (.39, -.12), (.36, .28), (.2, .5), (-.2, .5), (-.37, .25)), line(.17, (.3, .25), (.58, -.06)))
        return hand
    if kind == 'ban': return any_(ringed(.88, .22), line(.18, (-.62, -.62), (.62, .62)))
    if kind == 'shield':
        out = poly((-.8, -.82), (0, -1), (.8, -.82), (.8, .1), (.52, .62), (0, 1), (-.52, .62), (-.8, .1))
        inn = poly((-.64, -.68), (0, -.83), (.64, -.68), (.64, .06), (.42, .5), (0, .8), (-.42, .5), (-.64, .06))
        st = poly(*[(math.sin(i * math.pi / 5) * (.34 if i % 2 == 0 else .14), -.3 - math.cos(i * math.pi / 5) * (.34 if i % 2 == 0 else .14)) for i in range(10)])
        return any_(np.clip(out - inn, 0, 1), st, line(.13, (-.4, .32), (0, .12), (.4, .32)), line(.13, (-.34, .58), (0, .38), (.34, .58)))
    if kind == 'anchor':
        return any_(np.clip(dsc(0, -.78, .24) - dsc(0, -.78, .11), 0, 1), line(.17, (0, -.55), (0, .85)), line(.15, (-.45, -.36), (.45, -.36)),
                    step(np.abs(np.hypot(x, y - .08) - .76), .11, .07) * (y > .22), poly((-.98, .1), (-.5, .3), (-.88, .55)), poly((.98, .1), (.5, .3), (.88, .55)))
    if kind == 'case':                                                  # a suitcase under a magnifying glass: customs
        case = np.clip(any_(poly((-1, -.35), (.55, -.35), (.55, .75), (-1, .75)), np.clip(poly((-.55, -.7), (.1, -.7), (.1, -.3), (-.55, -.3)) - poly((-.4, -.54), (-.05, -.54), (-.05, -.3), (-.4, -.3)), 0, 1)) - any_(poly((-.75, -.35), (-.68, -.35), (-.68, .75), (-.75, .75)), dsc(.42, .1, .56)), 0, 1)
        return any_(case, np.clip(dsc(.42, .1, .46) - dsc(.42, .1, .3), 0, 1), line(.2, (.72, .46), (1.05, .86)))
    if kind == 'crane':
        return any_(line(.13, (-.62, 1), (-.5, -.3)), line(.13, (.2, 1), (.08, -.3)), line(.1, (-.58, .42), (.14, .42)), line(.15, (-.95, -.35), (1.05, -.35)), line(.1, (-.2, -.35), (-.2, -.95), (.85, -.35)), line(.08, (-.2, -.95), (-.85, -.35)),
                    line(.05, (.78, -.35), (.78, .1)), np.clip(poly((.42, .1), (1.14, .1), (1.14, .52), (.42, .52)) - any_(*[poly((q, .18), (q + .05, .18), (q + .05, .44), (q, .44)) for q in (.55, .7, .85, 1.0)]), 0, 1))
    if kind == 'boxes':
        def crate(u, v, w, h): return np.clip(poly((u, v), (u + w, v), (u + w, v + h), (u, v + h)) - any_(*[poly((u + w * k, v + .1), (u + w * k + .06, v + .1), (u + w * k + .06, v + h - .1), (u + w * k, v + h - .1)) for k in (.15, .33, .51, .69, .87)]), 0, 1)
        return any_(crate(-1.05, .02, 1.0, .6), crate(.05, .02, 1.0, .6), crate(-.55, -.7, 1.1, .64), poly((-1.15, .72), (1.15, .72), (1.15, .84), (-1.15, .84)), *[poly((q, .84), (q + .22, .84), (q + .22, 1), (q, 1)) for q in (-1.05, -.11, .83)])
    if kind == 'ship':
        wave = lambda v: line(.12, *[(-1.05 + i * .175, v + (.07 if i % 2 else -.07)) for i in range(13)])
        return any_(poly((-1, .02), (1.1, .02), (.72, .48), (-.75, .48)), np.clip(poly((-.72, -.42), (.3, -.42), (.42, -.05), (-.72, -.05)) - any_(*[dsc(q, -.22, .08) for q in (-.5, -.2, .1)]), 0, 1), poly((-.42, -.86), (-.1, -.86), (-.1, -.48), (-.42, -.48)), wave(.7), wave(.95))
    if kind == 'pulse':
        heart = any_(dsc(-.44, -.32, .5), dsc(.44, -.32, .5), poly((-.89, -.1), (0, -.35), (.89, -.1), (0, .95)))
        return np.clip(heart - line(.12, (-1, .02), (-.42, .02), (-.24, -.36), (.02, .42), (.22, -.1), (.36, .02), (1, .02)), 0, 1)
    if kind == 'pills':
        u, v = (x + .15) * .77 + (y - .1) * -.64, (x + .15) * .64 + (y - .1) * .77
        cap = step(np.hypot(np.maximum(np.abs(u) - .55, 0), v), .36, .32)
        cap = np.clip(cap - step(np.hypot(np.maximum(np.abs(u - .3) - .24, 0), v), .26, .22) * (u > .05), 0, 1)
        return any_(cap, np.clip(dsc(.62, .58, .36) - line(.09, (.4, .44), (.84, .72)), 0, 1))
    if kind == 'flask':
        body = any_(poly((-.17, -.8), (.17, -.8), (.17, -.22), (.72, .72), (.6, .9), (-.6, .9), (-.72, .72), (-.17, -.22)), poly((-.3, -.95), (.3, -.95), (.3, -.78), (-.3, -.78)))
        inn = poly((-.07, -.7), (.07, -.7), (.07, -.18), (.26, .16), (-.26, .16), (-.07, -.18))
        return any_(np.clip(body - inn - dsc(-.12, .5, .1) - dsc(.2, .66, .08), 0, 1), dsc(.52, -.3, .12), dsc(.72, -.62, .08))
    raise KeyError(kind)


SIGNS = {
    # id: {symbol: (plate, ink, picture, foot plate, its ink, arrow, story)}
    'military_sign': {
        'hazard': ('#a98f4c', '#23282a', 'warning', None, None, 0, 'shot'),
        'restricted': ('#c0bca9', '#8c3f35', 'halt', '#8c3f35', '#c9c2ae', 0, 'hung'),
        'shield': ('#5a614a', '#c1bb9f', 'shield', '#c1bb9f', '#4a503d', 0, 'worn'),
        'radiation': ('#a98f4c', '#23282a', 'trefoil', '#23282a', '#a98f4c', 0, 'bent')},
    'port_wayfinding_sign': {
        'anchor': ('#455b6a', '#cbc8b8', 'anchor', '#cbc8b8', '#455b6a', 1, 'worn'),
        'customs': ('#4c6a5b', '#cbc8b8', 'case', '#cbc8b8', '#4c6a5b', -1, 'worn'),
        'crane': ('#a07a3e', '#26292b', 'crane', '#26292b', '#c9b98a', 1, 'bent'),
        'cargo': ('#7a554b', '#cbc8b8', 'boxes', '#cbc8b8', '#7a554b', -1, 'hung'),
        'hazard': ('#a98f4c', '#23282a', 'warning', '#23282a', '#a98f4c', 0, 'worn'),
        'pier': ('#536e76', '#cbc8b8', 'ship', '#cbc8b8', '#536e76', 1, 'bent')},
    'hospital_wayfinding_sign': {
        'clinic': ('#4f7a68', '#d2cfc0', 'pulse', '#d2cfc0', '#4f7a68', 1, 'worn'),
        'pharmacy': ('#546f7a', '#d2cfc0', 'pills', '#d2cfc0', '#546f7a', -1, 'taped'),
        'biohazard': ('#a98f4c', '#23282a', 'biohazard', '#23282a', '#a98f4c', 0, 'worn'),
        'biolab': ('#5f6072', '#d2cfc0', 'flask', '#d2cfc0', '#5f6072', 1, 'worn')},
}


def _plate(id: str, symbol: str) -> Solid:
    """An enamelled plate on a zinc back: a picture, and where words were on such signs, bars and an arrow. Rust runs from its
    screws; the enamel has gone where it was bent or shot at."""
    colour, ink, kind, foot, foot_ink, way, story = SIGNS[id][symbol]
    faded = lambda c: c and blend(c, '#8a897c', .2)                     # twenty summers
    colour, foot, foot_ink = faded(colour), faded(foot), faded(foot_ink)
    s = Solid(f'{id}_{symbol}', ground=False)
    army, port = id == 'military_sign', id == 'port_wayfinding_sign'
    x0, y0, x1, y1 = (1.3, 2.3, 14.7, 13.7)
    sheet = f'enamel:{colour}' if army or port else f'plastic:{colour}'  # a ward's signs are acrylic: only their screws rust
    screws = [(2.1, 12.9), (13.9, 12.9), (2.1, 3.1), (13.9, 3.1)]
    if story == 'hung': screws = screws[1:]

    def face(p):
        X, Y = lambda x: (x1 - x) * 4, lambda y: (y1 - y) * 4
        p.lift(step(p.y, p.h * .9, 0) * .06), p.lift((p.cloud(26, 'sun', octaves=3) - .5) * .1)
        frame(p, 2, 2, p.w - 2, p.h - 2, .8, -.1)
        low = 9.6 if foot else 0
        if foot:
            p.lay(foot, p.box(3.4, p.h - 3.4 - low, p.w - 3.4, p.h - 3.4, .3) * .95)
            m = p.h - 3.4 - low / 2
            left, right = (8, p.w - 21) if way > 0 else (21, p.w - 8)
            if not way: left, right = 9, p.w - 9
            for q, f, t in ((-1.6, 1, 1.0), (1.6, .62, .55)): p.lay(foot_ink, p.box(left, m + q - t, left + (right - left) * f, m + q + t, .1) * .85)
            if way: _arrow(p, *((p.w - 17, p.w - 6.4) if way > 0 else (17, 6.4)), m, 2.2, foot_ink, .95)
        cy = (p.h - low - (3 if foot else 0)) / 2 + .4
        r = (p.h - low - (7 if foot else 0)) * (.42 if kind in ('warning', 'halt') else .46)
        if kind == 'trefoil': r *= 1.06; cy += r * .06
        if kind == 'halt': p.lay(ink, emblem(p, 'ban', p.w / 2, cy, r * 1.22)), p.lay('#2a2d2d', emblem(p, 'halt', p.w / 2, cy, r * .95) * (1 - emblem(p, 'ban', p.w / 2, cy, r * 1.22)))
        else: p.lay(ink, emblem(p, kind, p.w / 2, cy, r) * .96)
        worn = step(p.cloud(13, 'scour', symbol, octaves=4), .62, .72) * (.12 if ink == '#23282a' else .28)
        p.lay(colour, worn * (p.y < p.h - low - 4))
        for a, b in screws: weep(p, (X(a),), Y(b) + 1, (7, 18) if army or port else (3, 9), (1, 2.6), strength=.6 if army or port else .4)
        # the enamel goes where water stands: along the foot, up the sides a little; most by the sea, never in a ward
        salt = .75 if port else .55 if army else 0
        wet = np.maximum(step(p.h - p.y, 5 + 6 * salt, 0), step(np.minimum(p.x, p.w - p.x), 3.5, 0) * step(p.y, p.h * .2, p.h) * .7)
        n = p.cloud(9, 'chip', symbol, octaves=4)
        n = (n - np.quantile(n, .992)) / np.ptp(n) + wet * .42 * salt
        if salt: p.lay(RUST, step(n, -.05, 0) * .35, .7), p.lay(RUST, step(n, 0, .025) * .92, .4)
        if story == 'shot':
            for u, v, q in ((.24, .3, 1.7), (.71, .56, 1.5), (.64, .2, 1.3)):
                a, b = p.w * u, p.h * v
                p.lay(RUST, p.disc(a, b, q * 2.1, .8) * .9, .35), p.lift(step(np.abs(np.hypot(p.x - a, p.y - b) - q * 1.3), .6, .1) * .16), p.lay('#0d0f10', p.disc(a, b, q, .3)), weep(p, (a,), b + q, (6, 13), (.9, 2), strength=.6)
        if story == 'bent': p.lift((np.clip((p.w - p.x) + (p.h - p.y), 0, 18) < 1) * -.1)
        if story == 'taped': label(p, p.w * .62, p.h * .12, p.w * .9, p.h * .44, 'cream', 'dark', 4), p.lay('#c9b872', p.box(p.w * .72, p.h * .08, p.w * .8, p.h * .16, .2) * .8)
        if story == 'worn' and port: p.lay(MOSS, p.patches(.2, 8, 'moss', symbol, edge=.1) * step(p.y + p.x * .4, p.h * .8, p.h * 1.3) * .75)
    turn = [('z', -7, (13.9, 12.9, 0))] if story == 'hung' else []
    if army or port:
        for y in (4.4, 10.6): s.box((3, y, 15.5), (13, y + 1, 16), 'zinc')
    else: s.box((2.4, 3.4, 15.6), (13.6, 12.6, 16), 'plastic:#8d8f86')
    c = 2.6 if story == 'bent' else 0
    with s.turned(*turn):
        cut = (lambda p: (face(p), p.cut((p.w - p.x) + (p.h - p.y) < c * 4))) if c else face
        s.quad([(x1, y1, 15.05), (x1, y0, 15.05), (x0, y0, 15.05), (x0, y1, 15.05)], sheet, cut, detail=2)
        s.quad([(x0, y1, 15.4), (x0, y0, 15.4), (x1, y0, 15.4), (x1, y1, 15.4)], 'zinc', (lambda p: p.cut(p.x + (p.h - p.y) < c * 2)) if c else None)
        rim = 'zinc' if port else IRONY if army else 'plastic:#b3b3a8'
        for lo, hi, sk in (((x0 - .3, y1 - .05, 14.85), (x1 + .3, y1 + .3, 15.5), ()), ((x0 + (c or -.3), y0 - .3, 14.85), (x1 + .3, y0 + .05, 15.5), ()), ((x0 - .3, y0 + (c or .05), 14.9), (x0 + .05, y1 - .05, 15.5), ('up', 'down') if not c else ('up',)), ((x1 - .05, y0 + .05, 14.9), (x1 + .3, y1 - .05, 15.5), ('up', 'down'))):
            s.box(lo, hi, rim, skip=('south', *sk), on={'up': lambda p: dusty(p, .6, 'all')})
        if c:                                                           # the corner stands out towards one
            a, b, t = (x0, y0 + c, 15.05), (x0 + c, y0, 15.05), (x0 + c * .3, y0 + c * .3, 15.05 - c * .62)
            s.quad([a, t, b, tuple(u + v - q for u, v, q in zip(a, b, t))], f'enamel:{colour}', lambda p: (p.lay(RUST, step(p.cloud(4, 'crease', octaves=3), .4, .5) * .7), p.cut(p.x / p.w > p.y / p.h + .02)), both=True, detail=2)
        for a, b in screws: s.box((a - .32, b - .32, 14.8), (a + .32, b + .32, 15.1), 'zinc', skip=('south',))
    if story == 'hung': s.box((1.8, 11.9, 15.35), (2.4, 12.5, 15.5), 'rust', only=('north',))
    return s


def _signs(id: str):
    def make(k):
        k.states(id, {f'symbol={x}': _plate(id, x) for x in SIGNS[id]})
        k.show(id, *[(f'{id}[facing=north,symbol={x}]', i % 3, 1 - i // 3, 0) for i, x in enumerate(SIGNS[id])])
    return make


military_sign = makes('military_sign')(_signs('military_sign'))
port_wayfinding_sign = makes('port_wayfinding_sign')(_signs('port_wayfinding_sign'))
hospital_wayfinding_sign = makes('hospital_wayfinding_sign')(_signs('hospital_wayfinding_sign'))


def _quarantine() -> Solid:
    """What the hospital's gate was told at the end: a map with a ring drawn on it, a poster of masks and hands, one torn off,
    all of it stuck to painted steel."""
    s = Solid('quarantine_notice_board', ground=False)

    def head(p):
        p.fill('#a98f4c'), p.lift((p.cloud(18, 'sun', octaves=3) - .5) * .09)
        stripes(p, 0, 0, p.w, 2.4, '#a98f4c', '#23282a', 5, 1, .25), stripes(p, 0, p.h - 2.4, p.w, p.h, '#a98f4c', '#23282a', 5, 1, .25)
        for x in (p.w * .12, p.w * .88): p.lay('#23282a', emblem(p, 'biohazard', x, p.h / 2 - .2, p.h * .3))
        for y, a, b, t in ((p.h * .4, .24, .76, 1.0), (p.h * .62, .3, .7, .6)): p.lay('#23282a', p.box(p.w * a, y - t, p.w * b, y + t, .1) * .85)
        p.lay(RUST, step(p.cloud(8, 'chip', octaves=4) - np.minimum(p.x, p.w - p.x) * .05, .5, .54) * .9, .4)

    def back(p):
        weep(p, (4, 30, 46), 0, (6, 18), strength=.35)
        p.lay('#8a7f62', p.patches(.2, 14, 'glue', edge=.4) * .35), p.lift(-step(p.y, 4, 0) * .1)
        for x, y in ((9, 33), (13, 35), (38, 8)): p.lay('#a39a7c', p.box(x, y, x + 3.4, y + 1.6, .3) * .7)                  # tape that held something once
        p.lay(MOSS, step(p.y / p.h + (p.cloud(5, 'damp', octaves=3) - .5) * .5, .98, 1.12) * .7)
    s.box((1, 1.8, 15.4), (15, 14.4, 16), 'enamel:#a7aaa0', {'north': back}, skip=('west', 'east', 'up', 'down'), detail=2)
    s.box((.8, 11.3, 15.0), (15.2, 14.4, 15.4), 'enamel:#a98f4c', {'north': head}, skip=('south', 'west', 'east', 'up'), detail=2)
    _frame(s, 'alu', .8, 14.6, on=lambda p: weep(p, (p.w * .5,), 0, (1, 2)))
    for x in (.4, 15.6):
        for y in (1.4, 14.6): s.box((x - .3, y - .3, 14.4), (x + .3, y + .3, 14.6), 'plastic:#6e716a', skip=('south',))

    def area(p):
        chart(p, 0, 0, p.w, p.h, 11)
        d = np.hypot(p.x - p.w * .54, (p.y - p.h * .47) * 1.06)
        p.lay('#a5463a', step(np.abs(d - p.h * .3), .9, .4) * .95), p.lay('#a5463a', step(d, p.h * .3, p.h * .29) * p.every(2.6, .7, 'x', p.h * .1) * .5), p.lay('#8c3f35', p.box(p.w * .54 - .7, p.h * .47 - .7, p.w * .54 + .7, p.h * .47 + .7))

    def poster(p):                                                      # a masked face over washed hands, over rows of small print
        p.fill('#c6c4b2'), p.lift((p.cloud(12, 'aged', octaves=3) - .5) * .08), p.lay('#4f7a68', p.box(0, 0, p.w, 3))
        cx, y0 = p.w / 2, p.h * .33
        p.lay('#5a615c', p.disc(cx, y0, p.w * .24, .4)), p.lay('#d8d6c8', p.draw(lambda d, at: d.polygon([at(cx - p.w * .19, y0), at(cx + p.w * .19, y0), at(cx + p.w * .13, y0 + p.w * .2), at(cx - p.w * .13, y0 + p.w * .2)], fill=255)))
        for u in (-.09, .09): p.lay('#d8d6c8', p.disc(cx + p.w * u, y0 - p.w * .07, .55, .2))
        for i in range(4): p.lay('#4a4f4c', p.box(2, p.h * .64 + i * 1.9, p.w - (2, 4, 3, 7)[i], p.h * .64 + i * 1.9 + .7, .1) * .65)
        p.lay('#8a734a', p.patches(.2, 9, 'damp', edge=.4) * .3)

    def torn(p):
        p.fill('#c2b48a'), p.lay('#a5463a', p.box(1.2, 1.2, p.w - 1.2, 3.4)), [p.lay('#4a4f4c', p.box(1.6, 5 + i * 1.8, p.w - 1.6 - (i % 3) * 2, 5.7 + i * 1.8, .1) * .65) for i in range(6)]
        edge = np.interp(p.x, np.linspace(0, p.w, 8), p.h * np.array([.9, .62, .7, .46, .55, .38, .5, .3]))
        p.lift(step(np.abs(p.y - edge), .9, .2) * .14), p.cut(p.y > edge)
    sheet(s, 11.2, 10.8, 6.4, 5.4, 15.3, seed=1, curl=.14, on=area, pin=None, lift=1.5, side=1), sheet(s, 5.7, 10.9, 3.6, 5.2, 15.3, seed=2, curl=.26, on=poster, pin=None, turn=-2)
    sheet(s, 2.4, 10.4, 2.5, 4.4, 15.25, on=torn, pin=None, turn=4, curl=0, lift=6)
    sheet(s, 12.6, 4.8, 2.8, 2.6, 15.3, 'note', '#c9b872', -6, .3, None, 3), sheet(s, 9.0, 4.7, 3.0, 2.7, 15.3, 'roster', '#c9c2a6', 3, .24, None, 4)
    for i, (x, y, a) in enumerate(((14.1, 10.7, 40), (8.3, 10.7, -40), (7.4, 10.9, 45), (4.0, 10.8, -45), (12.6, 4.9, 4))):
        with s.turned(('z', a, (0, 0, 0)), move=(x, y, 0)): front(s, -.7, -.25, .7, .25, 15.26 - i * .055, 'plastic:#b5ac8a')
    # a tray for leaflets, one left
    s.box((2.2, 2.0, 14.2), (6.0, 3.4, 14.4), 'plastic:#8f979a', {'north': lambda p: (seam(p, 0, 1, p.w, 1, .5), dusty(p, .4))}), s.box((2.2, 2.0, 14.4), (6.0, 2.2, 15.4), 'plastic:#8f979a', skip=('north', 'south'))
    for x in (2.2, 5.8): s.box((x, 2.2, 14.4), (x + .2, 3.4, 15.4), 'plastic:#8f979a', skip=('north', 'south'))
    with s.turned(('x', -14, (4, 2.2, 14.9)), ('z', 7, (4, 2.2, 14.9))): s.box((2.9, 2.3, 14.8), (5.1, 5.0, 14.95), 'paper', {'north': lambda p: (p.lay('#4f7a68', p.box(0, 0, p.w, p.h * .35)), p.lay('#4a4f4c', p.every(1.5, .6, 'y', .5) * (p.y > p.h * .45) * .5))})
    return s


@makes('quarantine_notice_board')
def quarantine_notice_board(k):
    k.prop('quarantine_notice_board', _quarantine())


# --- The table with the map, the gun that keeps watch ------------------------------------------------------------------


def _map_table() -> Solid:
    """A field table with a map over it, held down by what was at hand: a mug, a lamp's battery, a ruler; pins where it went
    wrong. Two that stand side by side are one long table."""
    s = Solid('tactical_map_table', along='x')
    leg = 'timber_up:#63533d'

    def top(p):
        dusty(p, .3, 'all'), p.lift(-p.box(3, 3, p.w - 1, p.h - 1, 2) * .08), p.lay('#4a3b29', step(np.abs(np.hypot(p.x - p.w * .9, p.y - p.h * .86) - 2.6), .5, .2) * .5)
    s.box((0, 12.3, 0), (16, 13.1, 16), 'ply', {'up': top, 'down': None}, skip=('west', 'east'))
    with s.only(west=False): s.box((0, 12.3, 0), (.5, 13.1, 16), 'ply', only=('west',))
    with s.only(east=False): s.box((15.5, 12.3, 0), (16, 13.1, 16), 'ply', only=('east',))
    s.box((.6, 10.9, .7), (15.4, 12.3, 1.5), leg, skip=('up',)), s.box((.6, 10.9, 14.5), (15.4, 12.3, 15.3), leg, skip=('up',))
    for x, side in ((.8, 'west'), (13.9, 'east')):
        with s.only(**{side: False}):
            for z in (1.0, 13.7): s.box((x, 0, z), (x + 1.3, 12.3, z + 1.3), leg, skip=('up', 'down'), on={'side': lambda p: (p.lift(-step(p.y, p.h * .9, p.h) * .08), scratch(p, 1, p.h * .8, 2, p.h * .76))}), s.box((x - .1, 0, z - .1), (x + 1.4, 1.0, z + 1.4), IRONY, skip=('down',))
            s.box((x + .3, 3.0, 2.3), (x + 1.0, 4.0, 13.7), leg, skip=('north', 'south'))
            s.tube([(x + .65, 4, 8), (x + (5 if x < 8 else -3.7), 11.6, 8)], .4, leg, ends=False)
        s.box((x - .06, 11.1, .5), (x + 1.36, 12.1, .7), IRONY, {'north': lambda p: bolts(p, .8, r=.4)}, skip=('south',))
    s.box((1.6, 3.2, 7.5), (14.4, 3.9, 8.5), leg)
    for side, a, b in (('west', 0, 1.6), ('east', 14.4, 16)):           # rails and stretcher go on under the next one
        with s.only(**{side: True}): s.box((a, 3.2, 7.5), (b, 3.9, 8.5), leg, skip=('west', 'east')), [s.box((a if a == 0 else 15.4, 10.9, z), (.6 if a == 0 else 16, 12.3, z + .8), leg, skip=('west', 'east', 'up')) for z in (.7, 14.5)]

    # the map: over the edge in front, one corner up
    def chart_(p):
        chart(p, 0, 0, p.w, p.h, 5)
        for a, b, c, d in (((.16, .74), (.3, .56), (.46, .5), '#31567a'), ((.9, .2), (.74, .3), (.6, .38), '#a5463a')):
            q = [(p.w * u, p.h * v) for u, v in (a, b, c)]
            p.lay(d, p.draw(lambda g, at: (g.line([at(*v) for v in q], fill=255, width=8, joint='curve'), g.polygon([at(q[2][0] + (3 if d == '#31567a' else -3), q[2][1] + (-1.6 if d == '#31567a' else 1.8)), at(q[2][0], q[2][1] - 2.6), at(q[2][0], q[2][1] + 2.6)], fill=255))) * .85)
        p.lay('#a5463a', step(np.abs(np.hypot(p.x - p.w * .5, p.y - p.h * .24) - 5), .8, .3) * .9), p.lay('#6a5236', step(np.abs(np.hypot(p.x - p.w * .2, p.y - p.h * .2) - 3.6), .6, .2) * .5)
        p.lift(p.box(0, p.h * .5, p.w, p.h * .5 + .5) * .05), p.cut(p.x + p.y < 9)
    with s.only(east=False):
        with s.turned(('y', 3, (8, 13.2, 8))):
            s.quad([(14.6, 13.24, 14.2), (14.6, 13.24, 1.6), (1.4, 13.24, 1.6), (1.4, 13.24, 14.2)], 'paper', chart_, detail=2)
            a, b, t = (12.35, 13.24, 14.2), (14.6, 13.24, 11.95), (13.3, 14.1, 12.9)
            s.quad([a, t, b, tuple(u + v - q for u, v, q in zip(a, b, t))], 'paper', lambda p: (p.fill('#c5bfa4'), p.cut(p.x / p.w > p.y / p.h + .02)), both=True, detail=2)
        # what lies on it
        s.cyl('y', (12.6, 3.8), 1.0, 13.1, 15.0, 'enamel:#5f6d60', sides=8, caps=(False, True), cap=lambda p: (p.lift(step(middle(p), .8, 1) * .1), p.lay('#2a211a', step(middle(p), .8, .74)))), s.tube([(13.5, 14.7, 3.8), (14.3, 14.5, 3.8), (14.3, 13.7, 3.8), (13.5, 13.5, 3.8)], .16, 'enamel:#5f6d60', sides=3, ends=False)
        with s.turned(('y', 24, (6, 13.4, 5))): s.box((2.4, 13.28, 3.4), (9.6, 13.44, 4.5), 'plastic:#b0954f', {'up': lambda p: (p.lay('#3a2f1c', np.maximum(p.every(2, .4, 'x', .6) * (p.y < p.h * .5), p.every(1, .3, 'x', .6) * (p.y < p.h * .3)) * .7))}, skip=('down',), detail=2)
        s.cyl('y', (4.0, 11.6), .95, 13.24, 13.8, 'brass', sides=8, caps=(False, True), detail=2, cap=lambda p: (p.lay('#c9c4ac', step(middle(p), .82, .76)), p.lay('#a5463a', p.draw(lambda d, at: d.polygon([at(p.w * .5, p.h * .16), at(p.w * .58, p.h * .5), at(p.w * .42, p.h * .5)], fill=255))), p.lay('#26282a', p.draw(lambda d, at: d.polygon([at(p.w * .5, p.h * .84), at(p.w * .58, p.h * .5), at(p.w * .42, p.h * .5)], fill=255)))))
        for x, z, c in ((8.6, 11.2, '#a5463a'), (10.4, 9.6, '#a5463a'), (6.4, 7.8, '#31567a'), (9.6, 6.6, '#31567a')): s.box((x - .07, 13.2, z - .07), (x + .07, 14.1, z + .07), 'chrome', skip=('down', 'up')), s.quad([(x + .07, 14.6, z), (x + .07, 13.95, z), (x - .95, 14.05, z - .25), (x - .95, 14.5, z - .25)], f'plastic:{c}', both=True)
        s.cyl('x', (13.5, 1.0), .22, 5.2, 8.6, 'plastic:#a03d30', sides=5)
    with s.only(east=True):                                             # the other half: what the map was drawn from
        for x, z, w, h, a, kind, c, n in ((10.4, 5.0, 6.4, 5.4, -8, 'plan', '#b3bcb6', 21), (12.2, 11.6, 4.2, 4.6, 11, 'photo', '#cfcab6', 1), (7.6, 12.0, 4.2, 4.6, -5, 'photo', '#c4bfa9', 2), (3.6, 9.6, 3.6, 5.0, 17, 'roster', '#c9c2a6', 4)):
            with s.turned(('y', a, (0, 0, 0)), move=(x, 13.17 + n % 5 * .05, z)): s.quad([(w / 2, 0, h / 2), (w / 2, 0, -h / 2), (-w / 2, 0, -h / 2), (-w / 2, 0, h / 2)], 'paper', lambda p, kind=kind, c=c, n=n: pinned(p, 0, 0, p.w, p.h, kind, c, 0, None, 0, n), detail=2)
        s.cyl('x', (13.75, 2.2), .62, 5.4, 14.2, 'paper', sides=8, on=lambda p: p.lift(-step(np.abs(p.x - p.w * .6), .7, .3) * .15)), s.cyl('x', (13.6, 1.0), .48, 7.0, 14.8, 'plastic:#6b5238', sides=6)
        with s.turned(('y', -20, (3.4, 13.1, 4.4))): s.box((1.8, 13.1, 2.4), (4.8, 13.7, 6.4), 'card', {'up': lambda p: (label(p, 1.4, 1.4, p.w - 1.4, 3.6, 'cream', 'dark', 2), dusty(p, .3, 'all'))}, skip=('down',)), s.box((2.0, 13.7, 2.8), (4.9, 14.0, 6.6), 'plastic:#5f6d60', skip=('down',))
    return s


@makes('tactical_map_table')
def tactical_map_table(k):
    k.prop('tactical_map_table', _map_table())


def _gun_mount(s: Solid) -> None:
    for x in (3.0, 13.0):                                               # a splayed foot, bolted to a plate
        for z in (3.0, 13.0): s.box((x - 1, 0, z - 1), (x + 1, .5, z + 1), 'steel', {'up': lambda p: bolt(p, p.w / 2, p.h / 2, 1)}, skip=('down',)), s.tube([(x, .5, z), (8 + (x - 8) * .32, 4.6, 8 + (z - 8) * .32)], .62, ARMY, ends=False)
    s.cyl('y', (8, 8), 2.3, 1.6, 6.6, ARMY, sides=8, r2=1.9, on=lambda p: (weep(p, (p.left + p.w * .5,), 1, (3, 7), strength=.35) if round(p.left / p.w) % 3 == 0 else None))
    s.cyl('y', (8, 8), 3.1, 6.6, 7.4, 'iron', sides=10, on=lambda p: bolt(p, p.left + p.w / 2, p.h / 2, .6)), s.cyl('y', (8, 8), 2.6, 7.4, 8.1, 'steel', sides=10, on=lambda p: p.lift(-p.every(1.2, .6, 'x') * .12))
    s.box((9.6, 2.4, 6.7), (11.6, 5.4, 9.3), IRONY, {'east': lambda p: (bolts(p, 1.1, r=.5), panel(p, 1.4, 2, p.w - 1.4, 3.4, '#a98f4c', .04))})
    wire(s, (10.6, 5.4, 8), (11.4, 7, 8.6), (11, 8.6, 9.8), r=.26), wire(s, (11.6, 3, 8.6), (13, 1.4, 10), (14, .25, 11.6), (13.6, .25, 15.6), r=.24)


def _gun_head(s: Solid, broken: bool = False) -> None:
    """The yoke and what it carries: two barrels in jackets, a box of rounds and its belt, an eye behind a hood."""
    def cheek(p): weep(p, (p.w * .7,), 1, (3, 6), strength=.4), bolt(p, p.w / 2, p.h * .3, 1.4), stripes(p, 0, p.h - 2.4, p.w, p.h, '#a98f4c', '#23282a', 4, 1, .4)
    s.box((4.6, 8.2, 6.6), (11.4, 8.9, 10.4), ARMY)
    for x in (4.2, 11.0): prism(s, 'x', [(6.4, 8.1), (6.9, 12.7), (9.3, 12.7), (10.4, 8.1)], x, x + .8, ARMY, end_on=cheek)
    tip = [('x', -24, (8, 11.6, 8)), ('z', 5, (8, 11.6, 8))] if broken else []
    with s.turned(*tip):
        s.cyl('x', (11.6, 8), .8, 3.9, 12.1, 'iron', sides=8)

        def flank(p): seam(p, p.w * .4, 0, p.w * .4, p.h, .6), vent(p, p.w * .5, 2, p.w - 2, p.h - 2, 1.6), scratch(p, 2, 3, 6, 2)
        prism(s, 'x', [(3.6, 9.8), (3.6, 12.6), (4.8, 13.6), (11.6, 13.6), (12.6, 12.4), (12.6, 9.8)], 5.3, 10.7, ARMY, end_on=flank, on={2: lambda p: (seam(p, 0, p.h * .4, p.w, p.h * .4), dusty(p, .5, 'all')), 0: lambda p: p.lift(-.04)})
        for i, x in enumerate((6.6, 9.4)):                              # barrels
            gone = broken and i == 0
            s.cyl('z', (x, 10.9), .75, 1.2 if not gone else 2.2, 3.6, 'iron', sides=8, on=lambda p: p.lay('#0f1213', p.every(1.6, .8, 'y', .6) * p.every(1.6, .8, 'x', .4)))
            if not gone: s.cyl('z', (x, 10.9), .42, -1.4, 1.2, 'steel', sides=6, caps=(False, False)), s.cyl('z', (x, 10.9), .6, -2.4, -1.2, 'iron', sides=6, caps=(True, True), cap=lambda p: p.lay('#0b0d0e', p.disc(p.w / 2, p.h / 2, .6, .2)))
        # the eye: a housing on top, two lenses, a hood
        lens = lambda c, lit: (lambda p: (p.fill('#1b2124'), p.lay(c, step(middle(p), .75, .5) * (.95 if lit else .4)), p.lay('#d9e2dc', p.disc(p.w * .36, p.h * .34, p.w * .1, .2)), star(p, p.w * .5, p.h * .5, p.w * .5, 6, 3, .2) if broken else None))
        s.box((6.3, 13.6, 5.2), (9.7, 15.5, 9.2), IRONY, {'north': lambda p: p.fill('#1b2023'), 'up': lambda p: dusty(p, .5, 'all')}, skip=('down',)), s.box((6.1, 15.5, 4.2), (9.9, 15.75, 9.0), ARMY, {'up': lambda p: dusty(p, .5, 'all')})
        s.cyl('z', (8.9, 14.5), .68, 4.7, 5.2, 'iron', sides=8, caps=(True, False), cap=lens('#7a4a86', True), detail=2), s.cyl('z', (7.2, 14.4), .42, 4.8, 5.2, 'iron', sides=6, caps=(True, False), cap=lens('#4c7a8a', True), detail=2)
        if not broken: s.box((7.1, 15.0, 5.08), (7.4, 15.25, 5.2), 'glow:#d2574a', skip=('south',), lit=15, shade=False)
        # rounds: a box on its left, a belt into the breech
        if not broken:
            s.box((11.9, 8.4, 5.6), (14.4, 12.2, 10.6), 'coat:#6a6b4e', {'east': lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .6), p.lay('#a98f4c', p.box(2.6, p.h * .45, p.w - 2.6, p.h * .55, .1) * .8)), 'up': lambda p: dusty(p, .5, 'all')}), s.box((11.8, 12.2, 5.5), (14.5, 12.6, 10.7), 'coat:#6a6b4e', skip=('down',))
        rounds = lambda p: (p.fill('#8d7539'), p.lift(-p.every(1.3, .5, 'x', 0) * .2), p.lay('#a5673f', step(p.y, p.h * .32, p.h * .24)))
        belt = [(13.6, 12.7), (12.6, 13.7), (11.2, 13.9), (10.2, 13.3)] if not broken else [(10.2, 13.0), (11.6, 13.3), (12.6, 11.6), (12.9, 8.6)]
        for (a, b), (c, d) in zip(belt, belt[1:]): s.quad([(a, b, 6.6), (a, b, 8.6), (c, d, 8.6), (c, d, 6.6)], 'brass', rounds, both=True)
        wire(s, (6.6, 14.8, 9.2), (5.4, 14.4, 10.6), (5.0, 11, 11.4), (6.2, 8.8, 11), (7.4, 8.2, 10), r=.24)
        s.cyl('x', (11.6, 8), 1.3, 2.7, 3.9, 'iron', sides=8, caps=(True, False), on=lambda p: p.lift(-p.every(1.4, .6, 'y') * .12))


@makes('auto_turret')
def auto_turret(k):
    whole, mount, head, wreck = (Solid(f'auto_turret_{n}', ground=n in ('item', 'mount')) for n in ('item', 'mount', 'head', 'wreck'))
    _gun_mount(whole), _gun_head(whole), _gun_mount(mount), _gun_head(head), _gun_head(wreck, True)
    k.solid('auto_turret_mount', mount), k.solid('auto_turret_head', head), k.solid('auto_turret_head_broken', wreck)
    k.raw_state('auto_turret', {'multipart': [{'when': {'facing': f, **w}, 'apply': {'model': f'apoc_facility:block/auto_turret_{m}', **({'y': i * 90} if i else {})}}
                                              for i, f in enumerate(('north', 'east', 'south', 'west')) for m, w in (('mount', {}), ('head', {'broken': 'false'}), ('head_broken', {'broken': 'true'}))]})
    k.solid('auto_turret_item', whole), k.item('auto_turret', whole, 'auto_turret_item')
    k.show('turrets', ('auto_turret[facing=north,broken=false]', 0, 0, 0), ('auto_turret[facing=north,broken=true]', 2, 0, 0))


# --- What a safehouse lives on: its generator, its light on the roof, what keeps the dead off, a suit to go out in ----

MANA, GREEN = ('#272450', '#625fb4', '#d9dcf7'), ('#24443a', '#5f9a7a', '#dcf0d6')


def _crystal(s: Solid, c, y0: float, y1: float, r: float, lit: float | None = None, on=None, sides: int = 6, belly: float = .3) -> None:
    """A long cut crystal standing at c: two points and a waist. {@code lit}: how bright, None when it is only a stone;
    {@code on(p, k)} paints over it, k its three parts from below."""
    a, b = y0 + (y1 - y0) * belly, y1 - (y1 - y0) * belly
    glow = dict(lit=15, shade=False) if lit is not None else {}
    rim, mid, hot = MANA

    def part(k):
        def fn(p):
            i = round(p.left / p.w)
            f = (.0, .22, -.12, .1, -.2, .05)[i % 6]                    # every facet takes the light in its own way
            if lit is None:
                p.fill(Tone('#1b1930', '#2f2c4e', '#48456f', '#6d6a92'), .42 + f)
                p.lift(step(np.abs(p.x - p.left - p.w * .3 - p.y * .3), .9, .2) * .07)
            else:
                e = np.abs((p.x - p.left) / p.w - .5) * 2
                h = p.y / p.h if k == 2 else 1 - p.y / p.h if k == 0 else np.zeros_like(p.y)
                burn(p, np.clip(1.05 - lit * .62 - f * .9 - (1 - e) * .22 - (0 if k == 1 else -.18 * (1 - h)), 0, 1.1), rim, mid, hot, .3)
            if on: on(p, k)
        return fn
    tip = r * .12
    s.cyl('y', c, tip, y0, a, 'optic', sides=sides, r2=r, on=part(0), caps=(False, False), detail=1.5, **glow)
    s.cyl('y', c, r, a, b, 'optic', sides=sides, on=part(1), caps=(False, False), detail=1.5, **glow)
    s.cyl('y', c, r, b, y1, 'optic', sides=sides, r2=tip, on=part(2), caps=(False, False), detail=1.5, **glow)


def _hazard(p, y0: float, y1: float, x0: float = 0, x1: float | None = None, much: float = .55) -> None:
    """A strip of old hazard paint: scuffed through along its lower edge, where boots and forks reach it."""
    x1 = p.w if x1 is None else x1
    m = p.box(x0, y0, x1, y1, .1) * (1 - p.patches(much * .5, 6, 'scuffed', edge=.06) * step(p.y, y0, y1) ** .5)
    d = step((p.x + p.y) % 9, 4.7, 4.3)
    p.lay('#a5894a', m * (1 - d) * .92), p.lay('#2b2d2b', m * d * .92)


def _safehouse_generator(state: str, beat: float = 1.0) -> Solid:
    """The set that keeps a safehouse alive: a steel skid, a housing of olive sheet, the crystal in its round port behind two
    bars, a panel with a hood; fans in both flanks, louvres behind, a stack and a green lamp on its lid."""
    s = Solid(f'safehouse_generator_{state}')
    on, broken = state == 'on', state == 'broken'
    olive, iron = ARMY, 'calm:#3c4140'
    cx, cy, zf = 5.7, 6.9, 1.8

    def soot(p, much=.8, x=.3, y=.4):
        if broken: p.lay('#171513', step(np.hypot(p.x / p.w - x, p.y / p.h - y), .75, .1) * (.45 + .8 * p.cloud(6, 'soot', octaves=3)) * much)
    # skid: two runners, a frame of channel over them
    for x in (1.4, 12.2): s.box((x, 0, .9), (x + 2.4, .8, 15.1), 'iron', skip=('down',))
    s.box((.8, .8, .9), (15.2, 2.3, 15.3), iron, on={'north': lambda p: _hazard(p, .4, p.h - .3, much=.3), 'side': lambda p: (p.lift(-p.box(3, .8, p.w - 3, p.h - .7, .4) * .07), bolts(p, 1.4, r=.6)), 'up': lambda p: dusty(p, .6, 'all')})

    # housing: the front is a wall with a square hole behind the port's flange
    def flank(p):
        for x in (1.6, p.w - 1.6): p.lift(-step(np.abs(p.x - x), .5, .1) * .1)
        weep(p, (3, p.w * .5, p.w - 3), 0, (3, 8), strength=.35), p.lay('#7d7560', step(p.y + p.cloud(5, 'mud', octaves=3) * 6, p.h - 1, p.h + 3) * .5)

    def fan(p):                                                         # blades behind a wire guard
        d, a = np.hypot(p.x - p.w / 2, p.y - p.h / 2), np.arctan2(p.y - p.h / 2, p.x - p.w / 2)
        R = p.h * .46
        p.fill('#4c524d'), p.lay('#1d2120', p.disc(p.w / 2, p.h / 2, R, .4))
        k = (a * 5 / (2 * math.pi) + d / R * .16) % 1
        p.lay(Tone('#3c4240', '#555c57', '#717870'), step(d, R - .3, R - .8) * step(np.abs(k - .5), .33, .29), k * .9)
        p.lay('#777d76', p.disc(p.w / 2, p.h / 2, 2.2, .3)), p.emboss(p.disc(p.w / 2, p.h / 2, 2.2, .3), .08, .1)
        for x, y in ((1.6, 1.6), (p.w - 1.6, 1.6), (1.6, p.h - 1.6), (p.w - 1.6, p.h - 1.6)): bolt(p, x, y, .7)
        dusty(p, .4), soot(p, .7, .5, .1)
    s.box((1.2, 2.3, zf + .6), (14.8, 11.5, 15), olive, on={'west': flank, 'east': flank, 'south': lambda p: (flank(p), [(frame(p, x, 2.6, x + 11, p.h - 2.4, .7), vent(p, x + 1.6, 4.4, x + 9.4, 11.4, 1.8), weep(p, (x + 2.6, x + 7), 11.4, (2, 5), strength=.4)) for x in (1.8, 14.4)])}, skip=('north', 'up', 'down'), hollow=True)
    for lo, hi in (((1.2, 2.3), (cx - 2.95, 11.5)), ((cx + 2.95, 2.3), (14.8, 11.5)), ((cx - 2.95, 2.3), (cx + 2.95, cy - 2.95)), ((cx - 2.95, cy + 2.95), (cx + 2.95, 11.5))):
        s.box((*lo, zf), (*hi, zf + .6), olive, on={'north': lambda p: soot(p, .7, .1, .5)}, skip=('south', 'up', 'down'))
    for x0, x1, face in ((.7, 1.2, 'west'), (14.8, 15.3, 'east')):      # the fans' frames
        out = x0 if face == 'west' else x1
        for lo, hi in (((x0, 3.2, 3.6), (x1, 3.9, 13)), ((x0, 10.1, 3.6), (x1, 10.8, 13)), ((x0, 3.9, 3.6), (x1, 10.1, 4.3)), ((x0, 3.9, 12.3), (x1, 10.1, 13))): s.box(lo, hi, iron, skip=('east' if face == 'west' else 'west',))
        q = [(1.12, 10.1, 4.3), (1.12, 3.9, 4.3), (1.12, 3.9, 12.3), (1.12, 10.1, 12.3)]
        s.quad(q if face == 'west' else [(16 - x, y, z) for x, y, z in (q[3], q[2], q[1], q[0])], 'steel', fan)
        gx = x0 + .12 if face == 'west' else x1 - .12                   # its guard stands before it: two hoops on a cross
        way = -1 if face == 'west' else 1
        for r in (1.45, 2.75):
            for a in range(10):
                q = [(gx, 7 + R * math.sin(math.radians(b)), 8.3 - way * R * math.cos(math.radians(b))) for R, b in ((r + .28, a * 36), (r, a * 36), (r, a * 36 + 36), (r + .28, a * 36 + 36))]
                s.quad(q[::-1], 'zinc', both=False)
        for a in (45, 135):
            with s.turned(('x', a, (gx, 7, 8.3))): s.box((min(gx, gx - way * .2) + way * .1, 6.88, 5.2), (max(gx, gx - way * .2) + way * .1, 7.12, 11.4), 'zinc', only=(face, 'up', 'down'))
    for x in (7.3, 8.1): s.box((x, 7.8, 15), (x + .5, 9.4, 15.4), 'zinc', skip=('north',))
    s.box((10.4, 3.2, 15), (13.4, 5.2, 15.5), 'plastic:#30373a', {'south': lambda p: (_outlet(p, 1.8, 2, 1.5), _outlet(p, p.w - 1.8, 2, 1.5))}, skip=('north',))

    # the port: a flange with bolts, a deep collar, the crystal between two copper clamps
    level = beat if on else 0

    def light(p, i=0):
        if on: p.lay(MANA[1], np.clip(1 - p.y / p.h * .8, 0, 1) * (.35 + .4 * level)), p.lay(MANA[2], step(p.y, p.h * .5, 0) * .22 * level)
        elif broken: p.lay('#0f0e10', np.full_like(p.x, .6))
    def bolted(p, i): bolt(p, p.w / 2, p.h * .5, .8), weep(p, (p.w * .5,), p.h * .6, (1, 2), strength=.5) if i in (1, 4, 7) else None
    hoop(s, (cx, cy), (4.15, zf), (4.15, zf - .7), 'steel', 10)
    hoop(s, (cx, cy), (4.15, zf - .7), (2.95, zf - .7), 'steel', 10, on=bolted)
    hoop(s, (cx, cy), (2.95, zf - .7), (2.95, 5.2), 'iron', 10, inward=True, on=light, **(dict(lit=9) if on else {}))
    disc(s, 'z', -1, (cx, cy), 5.2, 3.05, 'iron', lambda p: (p.fill('#191a26'), p.lay(MANA[1], step(middle(p), 1.1, .1) * (.3 + .5 * level)) if on else None, p.lift(-step(np.abs(middle(p) - .6), .06, .02) * .08)), sides=10, **(dict(lit=11) if on else {}))
    for y0, y1 in ((cy - 2.75, cy - 2.05), (cy + 2.05, cy + 2.75)): s.cyl('y', (cx, 3.5), 1.1, y0, y1, 'pipe', sides=6)
    if not broken: _crystal(s, (cx, 3.5), cy - 2.25, cy + 2.25, 1.25, (.35 + .65 * level) if on else None)
    else:                                                               # split across: its lower half leans on the collar, dead
        with s.turned(('z', 17, (cx, cy - 2, 3.5))): _crystal(s, (cx, 3.5), cy - 2.2, cy + 1.1, 1.2, None, lambda p, k: jagged('top', .55, 4)(p) if k == 2 else None)
        s.quad([(cx + .4, cy - 1.7, 2.2), (cx + .3, cy - 2.5, 1.9), (cx + 1.9, cy - 2.4, 2.4), (cx + 1.5, cy - 1.8, 2.8)], 'optic', lambda p: (p.fill('#48456f'), p.lift(.08)), both=True)
    for n, x in enumerate((cx - 1.15, cx + 1.15)):                      # two bars keep hands out
        if broken and n: s.tube([(x, cy - 3.4, zf - .95), (x + .3, cy - 1, .5), (x + 1.4, cy + 1, -.2)], .26, 'steel', sides=4)
        else: s.tube([(x, cy - 3.5, zf - .95), (x, cy + 3.5, zf - .95)], .26, 'steel', sides=4)

    # the panel, under its hood
    def board(p):
        p.fill('#3a4140'), bolts(p, 1.6, r=.6, colour='silver'), p.lift(-step(np.abs(p.y - p.h * .5), .5, .1) * .12)
        panel(p, 3, p.h * .5 + 9.4, p.w - 3, p.h - 3, '#a5a08a', .06)
        for y in (p.h - 6.4, p.h - 4.8): p.lay('#3a3d39', p.box(4, y, p.w - 4 - (y > p.h - 5) * 4, y + .7, .1) * .7)
        if broken: p.lay('#141312', p.patches(.4, 10, 'burnt', edge=.4) * .8)
    px, py = 12.35, 7
    turn = [('z', 13, (10.6, 10.2, 1.4)), ('x', 9, (10.6, 10.2, 1.4))] if broken else []
    with s.turned(*turn, move=(0, -.6, -.5) if broken else (0, 0, 0)):
        s.box((10.3, 3.5, 1.4), (14.4, 10.5, zf), {'north': 'plastic:#3a4140', 'all': iron}, {'north': board}, detail=2)
        gauge(s, px, 8.75, 1.4, 1.15, lambda p: dial(p, .62 if on else 0, lit=on, glass='cracked' if broken else 'whole', seed=2), .3, 8, lit=13 if on else 0)
        for x, c, lit in ((11.2, '#8fd08c', on), (12.35, '#e0b25c', on), (13.5, '#c4513f', False)): pilot(s, x, 6.45, 1.4, c, lit, .3)
        s.cyl('z', (px, 5.25), .72, 1.15, 1.4, 'zinc', sides=8), s.box((px - .22, 5.25, .6) if on else (px - .22, 4.0, .6), (px + .22, 6.4, 1.15) if on else (px + .22, 5.25, 1.15), 'coat:#8f3f35')
    if broken: [wire(s, (x, 8.4 - i, 1.7), (x + .8, 6.4 - i, .9), (x + .2, 5 - i * .6, 1.2), r=.12, mat=m) for i, (x, m) in enumerate(((10.7, 'plastic:#8f4238'), (11.4, 'rubber'), (12.4, 'plastic:#b09a50')))]
    s.box((10.0, 10.5, .7), (14.7, 10.9, zf), olive, on={'up': lambda p: dusty(p, .6, 'all')}, skip=('south',))
    for x in (10.0, 14.4): s.quad([(x + .15, 10.5, zf), (x + .15, 8.6, zf), (x + .15, 9.8, .9), (x + .15, 10.5, .9)], olive, both=True)

    # the lid with all that stands on it
    def top(p):
        dusty(p, .5, 'all'), seam(p, 1.6, 1.4, p.w - 1.6, 1.4, .6), seam(p, 1.6, p.h - 1.4, p.w - 1.6, p.h - 1.4, .6)
        p.lay('#1b1a18', p.disc(p.w * .78, p.h * .72, 5.5, 5) * .4), weep(p, (p.w * .3,), p.h * .4, (4, 9), strength=.3), soot(p, .9, .7, .3)
        for x, y in ((2, p.h * .5), (p.w - 2, p.h * .5)): bolt(p, x, y, .8)

    def edge(p): weep(p, (p.w * .2, p.w * .7), .6, (1, 3), strength=.4), soot(p, .7)
    turn = [('x', -11, (8, 11.5, 15)), ('z', 5, (8, 11.5, 15))] if broken else []
    with s.turned(*turn):
        prism(s, 'x', [(1.2, 11.5), (1.2, 12.1), (2.3, 13.2), (14.3, 13.2), (15.4, 12.1), (15.4, 11.5)], .8, 15.2, olive, on={0: edge, 1: edge, 2: top, 3: edge, 4: edge}, end_on=edge, skip=() if broken else (5,))
        # stack: a copper collar, a sleeve gone blue and brown with heat, a cap on three legs
        sx, sz = 12.1, 11.4
        s.cyl('y', (sx, sz), 1.75, 13.2, 13.9, 'pipe', sides=8, r2=1.5, caps=(False, True), cap=lambda p: None)
        lean = [('z', -24, (sx, 14, sz))] if broken else []
        with s.turned(*lean):
            s.cyl('y', (sx, sz), 1.05, 13.8, 18, 'flue', sides=8, caps=(False, False), on=lambda p: (p.lay('#57606a', step(np.abs(p.y / p.h - .55), .25, 0) * .45), p.lay('#7b5a3e', step(np.abs(p.y / p.h - .85), .2, 0) * .45), p.lay('#26221f', step(p.y, p.h * .3, 0) * .6)))
            hoop_y = lambda r, y: s.cyl('y', (sx, sz), r, y, y + .4, 'iron', sides=8)
            hoop_y(1.25, 16)
            disc(s, 'y', 1, (sx, sz), 17.4, .95, 'iron', lambda p: p.fill('#d98d4a' if on else '#0f0f0e'), sides=8, **(dict(lit=12, shade=False) if on else {}))
            for a in range(3): s.tube([(sx + .95 * math.cos(a * 2.09), 17.4, sz + .95 * math.sin(a * 2.09)), (sx + 1.1 * math.cos(a * 2.09), 19.2, sz + 1.1 * math.sin(a * 2.09))], .16, 'iron', sides=3, ends=False)
            s.cyl('y', (sx, sz), 1.75, 19.1, 20, 'flue', sides=8, r2=.4, caps=(True, True), on=lambda p: (weep(p, (p.left + p.w * .5,), p.h * .3, (1, 3), strength=.6), dusty(p, .35, 'up')))
        # the green lamp says from afar that there is power
        bx, bz = 4.2, 4.8
        s.cyl('y', (bx, bz), 1.75, 13.2, 14, 'iron', sides=8, r2=1.6, caps=(False, True))
        with s.turned(('x', 90, (bx, 14, bz))): _dome(s, (bx, 14), bz, 1.25, GREEN, state, 6)
        for a in (45, 135):
            c, d = math.cos(math.radians(a)) * 1.55, math.sin(math.radians(a)) * 1.55
            q = [(bx + c, 13.9, bz + d), (bx + c, 15.4, bz + d), (bx + c * .5, 16.4, bz + d * .5), (bx - c * .5, 16.4, bz - d * .5), (bx - c, 15.4, bz - d), (bx - c, 13.9, bz - d)]
            wire(s, *[(x + (.7 if broken and 0 < i < 5 and a == 45 else 0), y - (.5 if broken and 1 < i < 4 else 0) + a * .0008, z) for i, (x, y, z) in enumerate(q)], r=.14, mat='zinc')
        s.tube([(8.2, 13.2, 3.6), (8.2, 14.5, 4.4), (8.2, 14.5, 11.4), (8.2, 13.2, 12.2)], .34, iron, ends=False)
    if broken:
        s.quad([(2.6, 11.55, 2.6), (2.6, 11.55, 14), (13.4, 11.55, 14), (13.4, 11.55, 2.6)], 'flat:#141210')
        for x, z in ((8.9, .7), (7.2, .2), (9.6, 0)): s.box((x, 0, z), (x + .5, .35, z + .6), 'optic', on=lambda p: p.fill('#48456f'), turn=('y', 22.5, (x, 0, z)), skip=('down',))
    s.tube([(11.6, 4.2, 15.6), (11.4, 2.6, 16.2), (10.4, .4, 16.2), (7, .3, 16)], .32, 'rubber', sides=3, ends=False) if not broken else None
    return s


@makes('safehouse_generator')
def safehouse_generator(k):
    off = _safehouse_generator('off')
    film(k, 'safehouse_generator', [_safehouse_generator('on', b) for b in (.35, .6, 1, .7)], {'frametime': 9, 'interpolate': True}, lambda x: off if x == 'off' else _safehouse_generator(x))
    k.item('safehouse_generator', off, 'safehouse_generator_off')


def _oval(cx: float, y: float, cz: float, rx: float, rz: float, n: int = 6, lean: float = 0) -> list:
    """A ring of corners round something that hangs: flattened, {@code lean} higher at its left; flat before and behind."""
    return [(cx + rx * math.cos(t), y + lean * math.cos(t), cz + rz * math.sin(t)) for t in (2 * math.pi * (i + (.5 if n == 8 else 0)) / n for i in range(n))]


def _searchlight_base() -> Solid:
    """A searchlight's stand: a plate bolted down, a turntable with its toothed ring, a post, the fork the lamp tilts in."""
    s = Solid('searchlight_base')
    olive, iron = ARMY, IRONY
    s.box((2.4, 0, 2.4), (13.6, .9, 13.6), iron, {'up': lambda p: (bolts(p, 2, r=1), dusty(p, .5, 'all'), weep(p, (2, p.w - 2), 3, (3, 5), strength=.5))}, skip=('down',))
    s.cyl('y', (8, 8), 4.4, .9, 2.0, 'steel', sides=12, r2=4.2, caps=(False, True), on=lambda p: p.lift(-p.every(1.1, .5, 'x') * .16), cap=lambda p: dusty(p, .4, 'all'))
    s.cyl('y', (8, 8), 3.5, 2.0, 3.2, olive, sides=12, r2=3.3, caps=(False, True), on=lambda p: bolt(p, p.left + p.w / 2, p.h * .5, .6), cap=lambda p: dusty(p, .4, 'all'))
    s.cyl('y', (8, 8), 1.9, 3.2, 7.4, olive, sides=8, r2=1.6, caps=(False, False), on=lambda p: (weep(p, (p.left + p.w * .5,), 0, (3, 8), strength=.4) if round(p.left / p.w) % 3 == 0 else None))
    for a in range(4):                                                  # webs from the post out to the turntable
        with s.turned(('y', 45 + a * 90, (8, 0, 8))): s.box((7.75, 3.2, 4.9), (8.25, 5.4, 6.5), olive, skip=('down', 'south'))
    s.cyl('y', (8, 8), 2.2, 7.4, 8.2, iron, sides=8)
    # the switch box on the post, its cable to the ground
    s.box((6.6, 4.4, 9.7), (9.4, 7.2, 11.2), iron, {'south': lambda p: (bolts(p, 1.1, r=.5), panel(p, p.w * .36, 1.6, p.w * .64, p.h - 1.8, '#8f3f35', .12)), 'up': lambda p: dusty(p, .5, 'all')}, skip=('north',))
    wire(s, (8.8, 4.4, 10.6), (9.2, 2.6, 11.8), (10.4, 1.2, 12.9), (12.2, .3, 14.6), (12.4, .28, 15.8), r=.26)
    # the fork: a cross-beam in two flanges, arms that thicken towards the pivot
    def arm(p): weep(p, (p.w * .5,), 6, (4, 9), strength=.35), bolt(p, p.w / 2, p.h - 2, .8)
    s.box((1.0, 8.2, 6.5), (15.0, 9.2, 9.5), olive, on={'up': lambda p: dusty(p, .5, 'all'), 'side': lambda p: p.lift(-p.box(2, .8, p.w - 2, p.h - .7, .2) * .08)})
    for x in (1.0, 14.2):
        prism(s, 'x', [(6.5, 9.2), (6.9, 17.4), (7.5, 18.2), (8.5, 18.2), (9.1, 17.4), (9.5, 9.2)], x, x + .8, olive, end_on=arm, skip=(5,))
    for x, way in ((.5, -1), (15.0, 1)):                                # the clamps one turns to hold its tilt
        s.cyl('x', (16.6, 8), .95, x, x + .5, 'steel', sides=8, caps=(way < 0, way > 0), cap=lambda p: bolt(p, p.w / 2, p.h / 2, 1))
        s.tube([(x + .25 + way * .4, 16.6, 8), (x + .25 + way * .5, 14.4, 7.2)], .22, 'steel', sides=4)
    return s


def _searchlight_head(state: str) -> Solid:
    """The lamp about its pivot: a drum of sheet with two hoops, the door that holds its glass, a dished back with cooling
    fins, a chimney on top, handles. Lit, one looks into the mirror; dead, into dusk."""
    s = Solid(f'searchlight_head_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    olive, iron, c, n = ARMY, IRONY, (8, 16.6), 12

    def drum(p):
        i = round(p.left / p.w)
        if i % 3 == 0: seam(p, p.left + .4, 0, p.left + .4, p.h, .5)
        if i in (4, 7): weep(p, (p.left + p.w * .5,), p.h * .2, (3, 8), strength=.35)
        if i in (2, 3): dusty(p, .45, 'all')
        if broken and i in (0, 1, 11): p.lay('#1b1815', p.patches(.5, 9, 'scorched', edge=.4) * step(p.y, p.h, p.h * .2) * .8)

    def back(p, i): seam(p, .4, 0, .4, p.h, .5), weep(p, (p.w * .5,), 1, (2, 4), strength=.3) if i % 4 == 1 else None

    def glass(p):
        d, x, y = middle(p), p.x / p.w, p.y / p.h
        strips = step(np.abs((p.x / p.w * 9) % 1 - .5), .06, .02)       # the front is of narrow panes side by side
        if on:
            burn(p, d * .95, '#a49772', '#e9dfba', '#fffdf0', .62), p.lift(-strips * .06)
            return
        a = np.arctan2(y - .5, x - .5)
        p.fill(Tone('#1f2726', '#36423f', '#5a6a64', '#8b9b92'), .4)
        p.lift(np.cos(a * 2 + 1.1) * step(d, .3, 1) * .09 + (y - .5) * -.12), p.lift(step(np.abs(d - .74), .06, .02) * .05)     # sky and ground in the mirror
        p.lay('#8f8b78', p.disc(p.w / 2, p.h / 2, p.w * .06, .5)), p.lay('#2a2d2b', p.box(p.w * .47, p.h * .5, p.w * .53, p.h * .95, .2) * .7)      # the lamp on its stem
        p.lift(-strips * .1), p.lift(p.shift(strips, .7, 0) * .06), dusty(p, .5)
        p.lift(step(np.abs(x + y * .5 - .55), .07, .04) * .07)

    def rim(p, i): bolt(p, p.w / 2, p.h * .5, .7) if i % 2 else None
    tilt = [('x', -27, (8, 16.6, 8))] if broken else [('x', 0, (8, 16.6, 8))]
    with s.turned(*tilt):
        s.cyl('z', c, 4.75, 3.6, 10.4, olive, sides=n, on=drum, caps=(False, False))
        for z in (5.6, 9.2): s.cyl('z', c, 5.0, z, z + .55, iron, sides=n, caps=(True, True))
        # the door: a deep hoop, the glass set back in it, dogs that hold it shut
        hoop(s, c, (5.35, 3.7), (5.35, 1.4), iron, n), hoop(s, c, (5.35, 1.4), (4.6, 1.4), 'steel', n, on=rim), hoop(s, c, (5.35, 3.7), (4.7, 3.7), iron, n, both=True)
        hoop(s, c, (4.6, 1.4), (4.6, 2.8 if not broken else 5.4), iron, n, inward=True, on=(lambda p, i: p.lay('#e9dfba', np.clip(1 - np.abs(p.y / p.h - (1 if i < 99 else 0)), 0, 1) * .5)) if on else None, **(dict(lit=10) if on else {}))
        if broken:
            disc(s, 'z', -1, c, 5.4, 4.7, 'steel', lambda p: (p.lift(-.12 + np.cos(np.arctan2(p.y - p.h / 2, p.x - p.w / 2) * 2 + 1) * .06), p.lay('#1b1815', step(middle(p), 1, .2) * p.patches(.6, 9, 'soot', edge=.4) * .8), star(p, p.w * .6, p.h * .4, p.w * .3, 8, 2, .14)), sides=n)
            s.cyl('y', (8, 4.6), .35, 12.4, 16, 'brass', sides=6, caps=(False, True))
            disc(s, 'z', -1, c, 2.8, 4.65, 'glass', lambda p: (p.cut(step(np.hypot(p.x - p.w * .46, p.y - p.h * .42) + (np.abs(((np.arctan2(p.y - p.h * .42, p.x - p.w * .46) * 5 / math.pi) % 2) - 1) - .5) * p.w * .16, p.w * .37, p.w * .36)), p.lift(.05), dusty(p, .5)), sides=n)
        else: disc(s, 'z', -1, c, 2.8, 4.65, 'optic', glass, sides=n, detail=1.5, **(dict(lit=15, shade=False) if on else {}))
        for a in (15, 165, 285):
            with s.turned(('z', a, (*c, 0))): s.box((8 + 5.1, 16.1, 1.1), (8 + 5.8, 17.1, 4.0), 'steel', {'east': lambda p: seam(p, 0, p.h * .5, p.w, p.h * .5, .5)})
        # a back dished out, its fins, two handles, the cable
        hoop(s, c, (4.75, 10.4), (3.3, 12.0), olive, n, on=back), disc(s, 'z', 1, c, 12.0, 3.35, olive, lambda p: (frame(p, 3, 3, p.w - 3, p.h - 3, .6), dusty(p, .2)), sides=n)
        for k in range(5): s.box((5.8, 14.6 + k * .9, 12.0), (10.2, 14.95 + k * .9, 13.3), iron, skip=('north',))
        for x in (4.6, 11.4): s.tube([(x, 14.4, 11.2), (x, 14.6, 13.6), (x, 18.6, 13.6), (x, 18.8, 11.2)], .28, 'steel', ends=False)
        # chimney: its heat goes out under a small roof
        s.box((6.5, 21.1, 5.9), (9.5, 22.4, 9.1), olive, {'side': lambda p: (vent(p, 1, .8, p.w - 1, p.h - .4, 1.2)), 'up': None}, skip=('down',)), s.box((6.1, 22.4, 5.5), (9.9, 22.8, 9.5), olive, {'up': lambda p: (dusty(p, .6, 'all'), p.lay('#1b1815', p.disc(p.w / 2, p.h / 2, 3, 3) * .3))})
        s.box((7.6, 22.8, 7.1), (8.4, 23.3, 7.9), 'steel', skip=('down',))
        for x in (2.0, 13.0): s.cyl('x', (16.6, 8), 1.25, x, x + 1.2, 'steel', sides=8)         # trunnions
    wire(s, *([(9.6, 13.6, 12.4), (10.2, 11.2, 12.6), (9.4, 8.6, 11.6), (8.6, 6.8, 10.8)] if not broken else [(9.6, 16.4, 13), (10.8, 12, 13.4), (9.6, 8, 12), (8.6, 6.8, 10.8)]), r=.26)
    return s


@makes('searchlight')
def searchlight(k):
    base = _searchlight_base()
    heads = {x: _searchlight_head(x) for x in STATES}
    k.solid('searchlight_base', base)
    for x, s in heads.items(): k.solid(f'searchlight_head_{x}', s)
    turned = [(f, {'y': i * 90} if i else {}) for i, f in enumerate(('north', 'east', 'south', 'west'))]
    k.raw_state('searchlight', {'multipart': [{'when': {'facing': f}, 'apply': {'model': 'apoc_facility:block/searchlight_base', **y}} for f, y in turned]
                                + [{'when': {'facing': f, 'state': x}, 'apply': {'model': f'apoc_facility:block/searchlight_head_{x}', **y}} for f, y in turned for x in STATES]})
    d = heads['off'].view()
    d['gui'] = {'rotation': [22, 225, 0], 'translation': [-.1, -2.2, 0], 'scale': [.52] * 3}
    k.json('models/item/searchlight.json', {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': 'apoc_facility:block/searchlight_base'},
                                            'children': {m: {'parent': f'apoc_facility:block/{m}'} for m in ('searchlight_base', 'searchlight_head_off')}, 'display': d})
    k.show('searchlights', *[(f'searchlight[facing=north,state={x}]', i * 2, 0, 0) for i, x in enumerate(STATES)])


def _repeller(level: list | None) -> Solid:
    """What keeps the dead off: a crystal on a cast foot, wound with copper pipe, four horns over it, one to each side.
    {@code level}: how bright the crystal's three parts are, None without power."""
    s = Solid(f'infected_repeller_{"on" if level else "off"}')
    olive, iron, on = ARMY, 'calm:#3c4140', level is not None
    for x in (2.6, 11.4):
        for z in (2.6, 11.4): s.box((x, 0, z), (x + 2, .5, z + 2), 'rubber', skip=('down', 'up'))
    s.box((2, .5, 2), (14, 1.5, 14), iron, on={'north': lambda p: _hazard(p, .2, p.h), 'side': None, 'up': lambda p: (bolts(p, 1.4, r=.7), dusty(p, .6, 'all'))})

    def side(p): weep(p, (p.w * .2, p.w * .8), 1, (2, 5), strength=.4), p.lay('#7d7560', step(p.y + p.cloud(5, 'mud', octaves=3) * 5, p.h, p.h + 4) * .5)
    prism(s, 'y', [(3.1, 4.2), (4.2, 3.1), (11.8, 3.1), (12.9, 4.2), (12.9, 11.8), (11.8, 12.9), (4.2, 12.9), (3.1, 11.8)], 1.5, 4.3, olive, on={i: side for i in range(8)}, end_on=lambda p: dusty(p, .5, 'all'))
    s.box((4.9, 1.9, 2.7), (11.1, 4.0, 3.1), 'plastic:#343a39', {'north': lambda p: (bolts(p, 1.1, r=.5, colour='silver'), [panel(p, 4 + i * 3.4, 4.4, 6 + i * 3.4, 6.6, '#8d9088' if i else '#8f4238', .1) for i in range(3)], p.lay('#b9b49c', p.box(3.6, 9.4, 13, 10, .1) * .7))}, skip=('south',), detail=2)
    gauge(s, 9.8, 2.95, 2.7, .8, lambda p: dial(p, .58 if on else 0, lit=on, seed=5), .2, 8, lit=13 if on else 0), pilot(s, 8.2, 3.3, 2.7, '#8fd08c', on, .26)
    # the crystal in its sockets, four rods with porcelain about it
    s.cyl('y', (8, 8), 2.0, 4.3, 5.1, 'pipe', sides=8, r2=1.5, caps=(False, True)), s.cyl('y', (8, 8), 1.5, 11.3, 12.1, 'pipe', sides=8, r2=2.0, caps=(True, False))

    def run(p, i): p.lift((level[i] - .6) * .08) if on else None
    _crystal(s, (8, 8), 4.9, 11.5, 1.5, sum(level) / 3 if on else None, run, belly=.26)
    for x, z in ((4.1, 4.1), (11.9, 4.1), (4.1, 11.9), (11.9, 11.9)):
        s.cyl('y', (x, z), .42, 4.3, 12.2, 'steel', sides=6, caps=(False, False))
        for y in (4.3, 11.1): s.cyl('y', (x, z), .8, y, y + 1.0, 'enamel:#a9a491', sides=6, on=lambda p: p.lift(-p.every(1, .4, 'y', .5) * .14))
    turns, steps = 3, 8                                                 # the winding, a helix of pipe with its two tails
    coil = [(8 + 2.75 * math.cos(2 * math.pi * i / steps + .4), 5.7 + 4.9 * i / (turns * steps), 8 + 2.75 * math.sin(2 * math.pi * i / steps + .4)) for i in range(turns * steps + 1)]
    tail = lambda i, y: (8 + 1.2 * math.cos(2 * math.pi * i / steps + .4), y, 8 + 1.2 * math.sin(2 * math.pi * i / steps + .4))
    s.tube([tail(-1.4, 4.7), *coil, tail(turns * steps + 1.4, 11.7)], .36, 'pipe', sides=3, ends=False)
    # the head: four horns out of one box
    prism(s, 'y', [(3.4, 4.4), (4.4, 3.4), (11.6, 3.4), (12.6, 4.4), (12.6, 11.6), (11.6, 12.6), (4.4, 12.6), (3.4, 11.6)], 12.1, 13.0, olive, on={i: (lambda p: weep(p, (p.w * .5,), 0, (1, 2), strength=.4)) for i in range(8)}, end_on=lambda p: dusty(p, .5, 'all'))
    s.box((5.8, 13.0, 5.8), (10.2, 15.2, 10.2), iron, on={'up': lambda p: dusty(p, .5, 'all')}, skip=('down',)), s.cyl('y', (8, 8), 1.5, 15.2, 15.9, olive, sides=8, r2=.9, caps=(False, True))
    for a in range(4):
        with s.turned(('y', a * 90, (8, 0, 8))):
            loop = lambda w, y0, y1, z: [(8 - w, y0, z), (8 + w, y0, z), (8 + w, y1, z), (8 - w, y1, z)]
            throat, mouth, lip, deep = loop(.8, 13.6, 14.9, 5.8), loop(2.7, 13.05, 15.85, 2.1), loop(2.35, 13.4, 15.5, 2.1), loop(.7, 13.7, 14.8, 5.0)
            for i in range(4):
                j = (i + 1) % 4
                quad = lambda q, out, mat, on_=None: s.quad(q if np.cross(np.subtract(q[1], q[0]), np.subtract(q[3], q[0])) @ np.array(out, float) > 0 else q[::-1], mat, on_)
                out = ((0, -1, 0), (1, 0, 0), (0, 1, 0), (-1, 0, 0))[i]
                quad([throat[i], mouth[i], mouth[j], throat[j]], out, 'coat:#777b69', (lambda p: dusty(p, .4, 'all')) if i == 2 else None)
                quad([deep[i], lip[i], lip[j], deep[j]], [-v for v in out], 'coat:#5c6054', lambda p: p.lift(-.1))
                quad([mouth[i], lip[i], lip[j], mouth[j]], (0, 0, -1), 'coat:#8a8e7b')
            q = [deep[k] for k in (3, 0, 1, 2)]
            s.quad(q if np.cross(np.subtract(q[1], q[0]), np.subtract(q[3], q[0]))[2] < 0 else q[::-1], 'flat:#111312')
    wire(s, (12.4, 2.6, 12), (13.4, 1.8, 12.8), (13.8, .3, 14.2), (12.6, .26, 15.8), r=.24)
    return s


@makes('infected_repeller')
def infected_repeller(k):
    from PIL import Image
    off, frames = _repeller(None), [_repeller(v) for v in ([.9, .5, .4], [.7, .95, .5], [.5, .7, 1], [.55, .5, .6])]
    for s in frames:
        s.bake()
        n = max(s.sheet.size)
        square = Image.new('RGBA', (n, n), s.sheet.getpixel((0, 0)))
        square.paste(s.sheet, (0, 0))
        s.sheet = square
    k.states('infected_repeller', {'powered=true': frames[0], 'powered=false': off}, models={'powered=true': 'infected_repeller_on', 'powered=false': 'infected_repeller_off'}, item='powered=false')
    strip = Image.new('RGBA', (n, n * len(frames)))
    for i, s in enumerate(frames): strip.paste(s.sheet, (0, i * n))
    strip.save(k.assets / 'textures/block/infected_repeller_on.png', optimize=True)
    k.json('textures/block/infected_repeller_on.png.mcmeta', {'animation': {'frametime': 5, 'interpolate': True}})


def _hazmat_rack() -> Solid:
    """A protective suit on its stand: it hangs from a yoke by its shoulders, empty, its hood tipped forward, the boots on a
    tray under it; a bottle of air on its belt, the hose up to the mask."""
    s = Solid('hazmat_rack', dirt=.8)
    suit, dark, tin, band = 'cloth:#a08d50', 'rubber', 'coat:#6e746d', '#b5b7ab'
    z = 13

    def cloth(p, span, side):                                           # long folds down from where it hangs, dirt at the hems
        n = p.cloud(9, 'fold', octaves=2)
        x = p.x + (n - .5) * 5
        p.lift(np.sin(x * .8 + side * 1.7) * .035 + (n - .5) * .08), p.lay('#6e6340', p.patches(.22, 10, 'grubby', edge=.5) * .4)

    # the stand
    for x in (1.7, 14.3):
        s.cyl('y', (x, 14.9), .5, .9, 30.2, tin, sides=6, caps=(False, False)), s.box((x - .7, 0, 10.4), (x + .7, .9, 15.9), tin, {'north': lambda p: p.lay('#26282a', p.box(-1, -1, 99, 99) * .8), 'up': lambda p: dusty(p, .5, 'all')}, skip=('down',))
    s.cyl('x', (30.2, 14.9), .5, 1.2, 14.8, tin, sides=6, caps=(True, True)), s.box((2.2, 5.6, 14.6), (13.8, 6.4, 15.2), tin, skip=('west', 'east'))
    s.box((2.4, .3, 10.2), (13.6, .9, 15.4), 'zinc', {'up': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, None, -.1), p.lay(GRIME, p.patches(.4, 7, 'mud', edge=.3) * .5))}, skip=('down',))
    s.tube([(8, 30.7, 14.9), (8, 30.6, 13.6), (8, 28.9, 13.3), (8, 25.6, 13.6)], .22, 'steel', sides=4, ends=False)
    s.tube([(4.6, 23.0, 13.4), (6.6, 24.2, 13.4), (9.4, 24.2, 13.4), (11.4, 23.0, 13.4)], .3, 'timber:#806b4e', sides=4)

    # boots, side by side, their toes to us, one fallen a little open
    for x, a in ((5.7, 6), (10.3, -11)):
        with s.turned(('y', a, (x, 0, z))):
            loft(s, [_oval(x, .9, z + .5, 1.35, 1.6), _oval(x, 2.4, z + .6, 1.25, 1.45), _oval(x, 5.4, z + .5, 1.6, 1.55)], dark, skip=(), caps=(False, False), on=lambda p, k, i: p.lift(np.sin(p.y * 1.4 + i) * .04 if k else 0))
            prism(s, 'x', [(z - 2.6, .9), (z - 2.7, 1.7), (z - 1.9, 2.5), (z - .4, 3.0), (z + .6, 3.0), (z + .6, .9)], x - 1.25, x + 1.25, dark, on={2: lambda p: dusty(p, .4, 'all')}), s.box((x - 1.4, .9, z - 2.8), (x + 1.4, 1.3, z + 2.2), 'plastic:#4c4a40', skip=('down',))

    # the suit: legs, body, arms, all of it empty and hanging
    def striped(y_a, y_b):                                              # reflective tape where it crosses these heights of a span
        def on(p, k, i):
            cloth(p, k, i)
            if k == 1: p.lay('#7d8078', p.box(-1, p.h * y_a, 99, p.h * y_b, .2)), p.lay(band, p.box(-1, p.h * (y_a + .06), 99, p.h * (y_b - .06), .2)), p.lift(p.every(1, .4, 'x') * p.box(-1, p.h * y_a, 99, p.h * y_b) * .03)
        return on
    for x, d in ((5.9, -.1), (10.1, .1)): loft(s, [_oval(x - d, 4.2, z + .4, 1.75, 1.7), _oval(x, 7.4, z + .3, 1.5, 1.4), _oval(x, 10.0, z + .3, 1.65, 1.5), _oval(x - (x - 8) * .14, 13.2, z + .3, 1.95, 1.75)], suit, striped(.3, .62), caps=(True, False))

    def trunk(p, k, i):
        cloth(p, k, i)
        if k == 2: p.lay('#7d8078', p.box(-1, p.h * .3, 99, p.h * .72, .2)), p.lay(band, p.box(-1, p.h * .36, 99, p.h * .66, .2))
        if i == 5 and k < 4: p.lift(-step(np.abs(p.x - p.w / 2), .7, .2) * .16), p.lay('#4c4a40', step(np.abs(p.x - p.w / 2), .35, .1) * .8)      # the zip under its flap
    loft(s, [_oval(8, 12.6, z + .3, 3.85, 1.85, 8), _oval(8, 15.4, z + .2, 3.45, 1.7, 8), _oval(8, 17.6, z, 3.7, 2.0, 8), _oval(8, 20.4, z, 3.9, 2.0, 8), _oval(8, 22.8, z + .2, 3.7, 1.6, 8), _oval(8, 24.4, z + .4, 1.7, 1.2, 8)], suit, trunk, caps=(True, False))
    loft(s, [_oval(8, 14.9, z + .2, 3.85, 2.15, 8), _oval(8, 15.8, z + .2, 3.85, 2.15, 8)], 'cloth:#4c4a3c', caps=(True, True)), s.box((7.2, 14.7, z - 2.1), (8.8, 16, z - 1.75), 'steel', {'north': lambda p: panel(p, 1, .8, p.w - 1, p.h - .8, None, -.14)}, skip=('south',))
    for w, lean in ((-1, .5), (1, -.2)):
        x = lambda k: 8 + w * k
        loft(s, [_oval(x(5.5), 11.4, z - .2 + lean * .6, 1.05, 1.15), _oval(x(5.4), 14.4, z + lean * .4, 1.2, 1.2), _oval(x(5.1), 16.6, z + lean * .2, 1.25, 1.3), _oval(x(4.5), 20.6, z + .1, 1.45, 1.4), _oval(x(3.4), 23.0, z + .2, 1.5, 1.3, lean=-w * .5)], suit, striped(.3, .75), caps=(True, True))
        # gloves, taped to the cuffs
        loft(s, [_oval(x(5.6), 7.9, z - .6 + lean * .8, .75, .5), _oval(x(5.6), 9.4, z - .4 + lean * .8, 1.1, .7), _oval(x(5.5), 11.0, z - .2 + lean * .6, .85, .95), _oval(x(5.5), 11.9, z - .2 + lean * .6, 1.2, 1.3)], dark, lambda p, k, i: p.lay('#8d8c7c', p.box(-1, -1, 99, p.h * .5, .3) * .9) if k == 2 else p.lift(np.sin(p.x * 2.4) * .06 if k == 0 else 0))
        s.box((x(5.0) - .3 if w > 0 else x(5.0) - .3, 8.9, z - 1.5 + lean * .8), (x(5.0) + .3, 10.4, z - .9 + lean * .8), dark)

    # the hood hangs forward from its loop: a wide window, the mask below it with its two filters
    with s.turned(('x', -9, (8, 24, z))):
        def hood(p, k, i): cloth(p, k, i), p.lift(-.03)
        loft(s, [_oval(8, 23.8, z + .3, 2.3, 1.7, 8), _oval(8, 25.6, z, 2.9, 2.3, 8), _oval(8, 28.0, z + .1, 2.8, 2.2, 8), _oval(8, 29.3, z + .3, 1.7, 1.3, 8)], suit, hood, caps=(False, True))
        for lo, hi in (((5.7, 28.0), (10.3, 28.5)), ((5.7, 25.1), (10.3, 25.6)), ((5.7, 25.6), (6.2, 28.0)), ((9.8, 25.6), (10.3, 28.0))): s.box((*lo, z - 2.6), (*hi, z - 1.8), dark, skip=('south',))
        front(s, 6.2, 25.6, 9.8, 28.0, z - 2.35, 'optic', lambda p: (p.fill(Tone('#1c2424', '#2f3c3a', '#4d5d57', '#82938a'), .35), p.lift(step(np.abs(p.x + p.y * .6 - p.w * .5), 2.2, 1.4) * .12), dusty(p, .45), scratch(p, 3, p.h * .7, p.w * .5, p.h * .8)), detail=2)
        s.cyl('z', (8, 24.0), 1.15, z - 3.1, z - 1.5, dark, sides=8, r2=1.4, caps=(True, False), cap=lambda p: (p.lift(step(middle(p), .56, .54) * -.1), grille(p, p.w * .3, p.h * .3, p.w * .7, p.h * .7, 1.1, .5)))
        for w in (-1, 1):
            with s.turned(('y', w * -38, (8 + w * 1.6, 0, z - 2))): s.cyl('z', (8 + w * 1.7, 23.6), .95, z - 3.5, z - 1.9, 'coat:#6a6f5c', sides=8, caps=(True, False), on=lambda p: p.lift(-p.every(p.h, .6, 'y', 2) * .1), cap=lambda p: [p.lay('#1c1f1e', p.disc(p.w / 2 + math.cos(a) * p.w * .26, p.h / 2 + math.sin(a) * p.w * .26, .55, .2)) for a in np.arange(6) * math.pi / 3])
    # the bottle on its hip, the ribbed hose up to the mask
    s.cyl('y', (12.2, 11.2), 1.15, 10.6, 15.2, 'coat:#5f6d60', sides=8, caps=(True, True), on=lambda p: (p.lay('#b5a26a', p.box(-1, p.h * .22, 999, p.h * .36, .1) * .85), weep(p, (p.left + p.w,), p.h * .1, (2, 4), strength=.3)), cap=lambda p: dusty(p, .4, 'all'))
    s.cyl('y', (12.2, 11.2), .55, 15.2, 15.9, 'brass', sides=6, caps=(False, True)), s.box((10.8, 13.4, 9.9), (13.5, 14.0, 12.6), 'cloth:#4c4a3c', skip=('up', 'down'), on=None)
    s.tube([(12.2, 15.9, 11.2), (12.3, 17.4, 10.6), (11.8, 20.0, 9.9), (10.4, 22.4, 9.6), (9.0, 23.6, 9.9), (8.3, 23.9, 10.6)], .5, 'rubber', sides=5, ends=False)
    return s


@makes('hazmat_rack')
def hazmat_rack(k):
    k.prop('hazmat_rack', _hazmat_rack())
