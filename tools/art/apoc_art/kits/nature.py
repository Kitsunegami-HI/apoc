"""What has grown over the town and what has come down: ivy, moss, weeds, a shrub, rubble, broken timber, and the marks on
floors and walls (paint, rust, soot, holes, glass, paper).

Plants are cut-out sheets that stand crossed, lean, or lie in thin layers one over another, each leaf and blade drawn by
itself ({@link Growth}); rubble is made of real lumps with flat faces ({@link lump}); marks are single faces, soft at the edge.
"""
from __future__ import annotations

import json
import math

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .. import materials
from ..marks import glyph, text
from ..materials import DUST, RUST, mat
from ..solid import Mat, Patch, Solid
from ..surface import SS, Paint, Tone, from_lab, noise, seed_of, step, to_lab
from . import FACINGS, makes

# Greens as in the pictures: grey and soft with a little yellow in them, none of them bright.
IVY = Tone('#262d1c', '#374129', '#4b5636', '#606b48', '#78825e', '#939a78', '#a9ad8f')
GRASS = Tone('#2a301d', '#3c442a', '#515a3b', '#676e4d', '#7f8460', '#9b9b78', '#b2ae8e')
SEDGE = Tone('#2a3321', '#3c4830', '#525e42', '#6a7455', '#858c6b', '#a2a582', '#b7b699')
BUSH = Tone('#232a1a', '#343f27', '#495637', '#606d49', '#79845d', '#949b75', '#abaf8c')
FERN = Tone('#232c19', '#344026', '#485736', '#5f6f47', '#7a875c', '#969f77')
CUSHION = Tone('#292b1b', '#393d27', '#494f33', '#5a6042', '#6d7354', '#83876a')
STRAW = Tone('#575036', '#756b4b', '#948965', '#b2a681', '#cdc2a0')
BROWN = Tone('#342b20', '#4b3e2d', '#64543e', '#7f6c51', '#9d8a6a')
RED = Tone('#3b2820', '#553a2d', '#70503d', '#8c6a51')
STEM = Tone('#2c281e', '#443d2d', '#5d543f', '#7a6f56')

materials.PLAIN.setdefault('growth', lambda: Mat(lambda: Paint(1, 1, 'growth').fill('#4b5a3b'), edge=0, grime=0, ao=0))      # what is painted whole by its own painter


class Thin(Solid):
    """Sheets that stand about in the air: the game gives them no shade by side and no soft corners (either would make one
    leaf light and the next one dark); the light on them is painted. {@code see}: their half-clear parts stay so."""

    def __init__(self, name: str, see: bool = False, **kw):
        super().__init__(name, **{'ground': False, 'dirt': 0, 'wear': 0, **kw})
        self.see = see

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values():
            m['ambientocclusion'] = False
            m['render_type'] = 'minecraft:translucent' if self.see else 'minecraft:cutout'
        return out

    def bounds(self):
        mine = [pa for pa in self.patches if not pa.cond.joined]
        c = np.array([pa.corner(a, b) for pa in mine or self.patches for a, b in (pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)])])
        return c.min(0), c.max(0)


# --- Leaves and blades -----------------------------------------------------------------------------------------------

# Half of a leaf's outline, from its stalk (0) to its tip (1), and how far out it goes.
LEAF = {
    'ivy': [(0, .1), (-.12, .36), (.1, .56), (.3, .4), (.52, .46), (.66, .26), (1, 0)],
    'heart': [(0, .06), (-.12, .3), (.1, .5), (.4, .48), (.7, .28), (1, 0)],
    'oval': [(0, .04), (.2, .3), (.5, .38), (.8, .22), (1, 0)],
    'long': [(0, .04), (.25, .17), (.55, .18), (.85, .08), (1, 0)],
}

FINE = 2                                                                # what grows is drawn twice as fine as a wall: a leaf is a hand wide, a blade a finger


class Growth:
    """Leaves, blades and stalks laid one over another on an empty sheet, back to front. A leaf throws a shade on what is
    already there and has a light and a dark half; the sheet stays clear between them. Everything is given in the texels of a
    wall (32 to a block), however fine the sheet is drawn; {@code w}, {@code h}: how large it is in those."""

    def __init__(self, p: Paint, *key):
        self.p, self.r, self.e = p, p.rng('growth', *key), getattr(p, 'k', 2) / 2
        self.w, self.h, self.u = p.w / self.e, p.h / self.e, SS * self.e
        self.rgb, self.a = Image.new('RGB', (p.W, p.H)), Image.new('L', (p.W, p.H), 0)
        self.d, self.da = ImageDraw.Draw(self.rgb), ImageDraw.Draw(self.a)

    @staticmethod
    def colour(tn: Tone, t: float) -> tuple:
        return tuple(int(c * 255 + .5) for c in np.clip(from_lab(tn(np.array([t])))[0], 0, 1))

    def poly(self, pts, col, solid: bool = True) -> None:
        q = [(x * self.u, y * self.u) for x, y in pts]
        self.d.polygon(q, fill=col)
        if solid: self.da.polygon(q, fill=255)

    def leaf(self, x, y, angle, size, tn: Tone = None, t: float = .5, kind: str = 'ivy', shade: float = .26, narrow: float = 1.0) -> None:
        """One leaf from its stalk at (x, y), pointing {@code angle} degrees (0 right, 90 down), {@code size} texels long."""
        tn = tn or IVY
        c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
        half = LEAF[kind]
        at = lambda u, v: (x + (u * c - v * s * narrow) * size, y + (u * s + v * c * narrow) * size)
        one, two = [at(u, v) for u, v in half], [at(u, -v) for u, v in half]
        if shade:
            self.poly([(a + .3, b + .65) for a, b in one + two[::-1]], self.colour(tn, max(0, t - shade)), solid=False)
        # The half that is turned up to the sky is the lighter one.
        up = 1 if c > 0 else -1
        self.poly(one + [at(0, 0)], self.colour(tn, t - .06 * up))
        self.poly(two + [at(0, 0)], self.colour(tn, t + .06 * up))
        if size * self.e > 5.5:
            self.d.line([tuple(v * self.u for v in at(.08, 0)), tuple(v * self.u for v in at(.8, 0))], fill=self.colour(tn, t + .15), width=2)

    def blade(self, x, y, tx, ty, width: float = 1.0, tn: Tone = None, dark: float = .15, light: float = .62, sag: float = .35, tip: float = 0) -> None:
        """A blade of grass from its foot to its tip, straight up at first, then bending over by {@code sag}."""
        tn = tn or GRASS
        mx, my = x + (tx - x) * .22, y + (ty - y) * (.62 + sag * .5)
        n = 10
        k = np.linspace(0, 1, n)[:, None]
        c = (1 - k) ** 2 * np.array([[x, y]]) + 2 * k * (1 - k) * np.array([[mx, my]]) + k ** 2 * np.array([[tx, ty]])
        d = np.gradient(c, axis=0)
        d = d / np.maximum(np.linalg.norm(d, axis=1, keepdims=True), 1e-6)
        w = np.maximum(width * (1 - k ** 2.2), max(tip, 1.12 / self.e)) / 2      # thinner than a texel and it falls to pieces
        l, r = c + np.stack([-d[:, 1], d[:, 0]], 1) * w, c - np.stack([-d[:, 1], d[:, 0]], 1) * w
        for i in range(n - 1):
            t = dark + (light - dark) * ((i + .5) / (n - 1)) ** .8
            self.poly([l[i], l[i + 1], c[i + 1], c[i]], self.colour(tn, t - .05))
            self.poly([r[i], r[i + 1], c[i + 1], c[i]], self.colour(tn, t + .05))

    def stalk(self, pts, width: float = 1.0, tn: Tone = None, t: float = .5) -> None:
        q = [(a * self.u, b * self.u) for a, b in pts]
        w = max(round(1.1 * SS), round(width * self.u))
        self.da.line(q, fill=255, width=w, joint='curve')
        self.d.line(q, fill=self.colour(tn or STEM, t), width=w, joint='curve')
        self.d.line([(a - w * .22, b - w * .22) for a, b in q], fill=self.colour(tn or STEM, t + .18), width=max(1, w // 3))

    def dot(self, x, y, r, tn: Tone, t: float) -> None:
        box = [(x - r) * self.u, (y - r) * self.u, (x + r) * self.u, (y + r) * self.u]
        self.d.ellipse(box, fill=self.colour(tn, t))
        self.da.ellipse(box, fill=255)

    def done(self) -> None:
        """Puts it on the face."""
        p, a = self.p, np.asarray(self.a, float) / 255
        p.lab = to_lab(np.asarray(self.rgb, float) / 255)
        # What is clear takes the colour of the whole, so no dark rim comes in when it is seen from far off.
        mean = p.lab[a > .5].mean(0) if (a > .5).any() else p.lab[0, 0]
        p.lab = np.where((a > .02)[..., None], p.lab, mean)
        p.alpha = a


def grow(*key):
    """{@code on=grow('name')(fn)}: a painter that is handed a {@link Growth} and its random numbers."""
    def wrap(fn):
        def on(p: Paint):
            g = Growth(p, *key)
            fn(g, g.r)
            g.done()
        return on
    return wrap


def sheet(s: Solid, q, fn, *key, both: bool = False, detail: float = FINE, mat_: str = 'growth') -> None:
    """A cut-out sheet by its corners (top left, bottom left, bottom right, top right), what grows on it drawn by {@code fn(growth, random)}."""
    s.quad(q, mat_, grow(s.name, *key)(fn), both=both, detail=detail, shade=False, name=' '.join(map(str, key)))


def upright(x, z, wide, low, high, angle, lean: float = 0.0, out: float = 0.0):
    """Corners of a sheet that stands at (x, z), turned {@code angle} degrees round, its top leaning over by {@code lean}."""
    c, d = math.cos(math.radians(angle)) * wide / 2, math.sin(math.radians(angle)) * wide / 2
    nx, nz = -math.sin(math.radians(angle)), math.cos(math.radians(angle))
    a, b = (x + nx * out, z + nz * out), (x + nx * (out + lean), z + nz * (out + lean))
    return [(b[0] - c, high, b[1] - d), (a[0] - c, low, a[1] - d), (a[0] + c, low, a[1] + d), (b[0] + c, high, b[1] + d)]


# --- Ivy -------------------------------------------------------------------------------------------------------------


def mass(g: Growth, r, x, y, rx, ry, n: int = 0, size=(2.5, 3.9), t=(.12, .7), tn: Tone = None, kind: str = 'ivy', hang: float = 90, open_: float = 34, dead: float = .02, where=None) -> None:
    """A rounded bunch of leaves in the light of a grey sky: behind and below they are dark and small, up in front light and large.
    {@code hang}: which way they point, those at its sides turned outwards by {@code open_}; {@code where(x, y)}: how likely one is at a place."""
    n = n or int(rx * ry * 1.05)
    for k in range(n):
        f = k / n
        a, q = r.random() * 2 * math.pi, math.sqrt(r.random()) * (1.08 - .34 * f)
        px, py = x + rx * q * math.cos(a), y + ry * (q * math.sin(a) - .2 * f)
        if where and r.random() > where(px, py): continue
        c = t[0] + (t[1] - t[0]) * min(1, max(0, .6 * f + .4 * (.5 - .5 * (py - y) / ry))) + r.normal(0, .04)
        s = r.uniform(*size) * (.84 + .26 * f)
        ang = hang - open_ * q * math.cos(a) + r.normal(0, 24)
        o = r.random()
        cx, cy = math.cos(math.radians(ang)) * s * .4, math.sin(math.radians(ang)) * s * .4
        if o < dead: g.leaf(px - cx, py - cy, ang, s * .95, BROWN if o < dead * .5 else STRAW, .3 + .3 * f, kind)
        else: g.leaf(px - cx, py - cy, ang, s, tn, c, kind)


def creep(g: Growth, r, x, y, tx, ty, width: float = .7, n: int = 7, wander: float = 1.6) -> list:
    """A stem that finds its way over the wall."""
    pts = [(x + (tx - x) * i / n + (r.normal(0, wander) if 0 < i < n else 0), y + (ty - y) * i / n + (r.normal(0, wander * .6) if 0 < i < n else 0)) for i in range(n + 1)]
    g.stalk(pts, width, STEM, .34 + .2 * r.random())
    return pts


def shoot(g: Growth, r, pts, size=(3.2, 1.7), t=(.34, .62), tn: Tone = None, kind: str = 'ivy', every: float = 1.9, down: bool = False, stem: bool = True) -> None:
    """A shoot: a stem with leaves to its left and right in turn, smaller towards its tip. {@code down}: it hangs, and so do they."""
    pts = [np.array(q, float) for q in pts]
    if stem: g.stalk(pts, .6, STEM, .42)
    long = [np.linalg.norm(b - a) for a, b in zip(pts, pts[1:])]
    total, at, side = sum(long), 0.0, 1 if r.random() < .5 else -1
    beat, start = r.uniform(5, 9), r.random() * 6.283                   # a hanging one is full here and nearly bare there, or it would look like a plait
    while at < total:
        left, i = at, 0
        while left > long[i] and i < len(long) - 1: left, i = left - long[i], i + 1
        way = (pts[i + 1] - pts[i]) / long[i]
        q, f = pts[i] + way * left, at / total
        s = (size[0] + (size[1] - size[0]) * f) * (.82 + .34 * r.random())
        a = math.degrees(math.atan2(way[1], way[0])) + side * (62 + r.normal(0, 14))
        if down:
            full = .5 + .5 * math.sin(start + at / beat * 6.283)
            a, s = 90 - side * (28 + 34 * full + r.normal(0, 16)), s * (.62 + .56 * full)
            q = q + np.array((side * r.uniform(0, .9) * full, 0))
            if full < .24 and r.random() < .55: side, at = -side, at + every; continue
        g.leaf(q[0], q[1], a, s, tn, t[0] + (t[1] - t[0]) * f + r.normal(0, .05), kind)
        side, at = -side, at + every * (.75 + .5 * r.random()) * (1 - .25 * f)
    if not down: g.leaf(*pts[-1], math.degrees(math.atan2(*(pts[-1] - pts[-2])[::-1])), size[1] * 1.1, tn, t[1], kind)


OVER = 4.5                                                              # how far a sheet of ivy laps over its neighbours, in sixteenths


def lapped(z: float, x0=-OVER, y0=-OVER, x1=16 + OVER, y1=16 + OVER):
    """Corners of a sheet on the wall behind (z = 0), seen from the south. It lies a little aslant, like a shingle: its right side and its foot
    stand further out, so that they lie over the next ones' left side and top and never in one plane with them."""
    at = lambda x, y: (x, y, z + .022 * (x + OVER) + .03 * (16 + OVER - y))
    return [at(x0, y1), at(x0, y0), at(x1, y0), at(x1, y1)]


def _ivy(n: int, wall: bool = True) -> Solid:
    s = Thin(f'ivy_{"" if wall else "up_"}{n}')
    bare = (.0, .1, .5, .0, .62, .2)[n]                                  # how much wall is seen between it

    def body(west: bool, east: bool, up: bool):
        """The plant on one block; towards a side where it does not go on it ends in a ragged edge and single shoots."""
        def fn(g, _):
            r = np.random.default_rng(seed_of('ivy', n, wall))           # the same plant whatever is next to it
            a, o = r.random(8) * 6.283, 2 * OVER
            rag = lambda v, i: .5 + .3 * math.sin(v * 4.6 + a[i]) + .2 * math.sin(v * 11 + a[i + 1])
            rise = lambda v, lo, hi: min(1, max(0, (v - lo) / (hi - lo)))
            holes = [(r.uniform(-.1, 1.1), r.uniform(-.1, 1.1), r.uniform(.12, .2) * (1 + bare), r.uniform(.16, .34) * (1 + bare * .6), r.uniform(-.6, .6)) for _ in range((1, 2, 3, 0, 3, 2)[n])]

            def where(x, y):
                u, v = (x - o) / 32, (y - o) / 32
                d = 1.0
                lap = o / 32
                for joined, c, w, i in ((west, u, v, 0), (east, 1 - u, v, 2), (up, v, u, 4)):
                    if joined: d *= rise(c, -lap - .02, .12)            # half of it here and half on the next one's sheet
                    else:
                        lo = (-.1 if i < 4 else -.02) + (.44 if i < 4 else .5) * rag(w, i)
                        d *= rise(c, lo, lo + (.16 if i < 4 else .26))
                d *= rise(1 - v, -lap - .02, .12)
                for hu, hv, hw, hh, lean in holes:
                    q = math.hypot((u - hu + (v - hv) * lean) / hw, (v - hv) / hh)
                    d *= 1 - (.55 + .45 * min(1, bare * 2)) * (1 - rise(q, .55, 1.1))
                return d
            for i in range(170):                                         # what lies on the wall, in the shade of the rest
                x, y = r.uniform(0, g.w), r.uniform(0, g.h)
                if r.random() < where(x, y) ** 2.4 * (1 - bare * .5): g.leaf(x, y - 1.4, 90 + r.normal(0, 40), r.uniform(2.3, 3.5), IVY, r.uniform(.04, .28))
            for i in range(2):                                           # its stems climb from below
                x = o + 32 * (i + .2 + .6 * r.random()) / 2
                top = o - 3 if up else o + 32 * (.1 + .5 * rag((x - o) / 32, 4))
                bend, foot_ = r.normal(0, 4), g.h if where(x, g.h - o) > .3 else g.h * .7
                if where(x, g.h * .6) < .3: continue
                pts = creep(g, r, x, foot_, x + bend, top, .55, wander=1.0)
                if not up: shoot(g, r, [*pts[-3:], (pts[-1][0] + r.normal(0, 2), pts[-1][1] - r.uniform(3, 7))])
            spots = []
            for i in range(34):                                          # anywhere, only not two on one spot
                for _ in range(12):
                    x, y = r.uniform(0, g.w), r.uniform(0, g.h)
                    if all(math.hypot(x - c[0], (y - c[1]) * 1.2) > 6.6 for c in spots): break
                else: continue
                k_ = r.random()
                spots.append((x, y, 3.6 + 4.6 * k_, 3.2 + 3.2 * k_, r.random(), r.uniform(-.1, .08)))
            for x, y, rx, ry, q, t in sorted(spots, key=lambda c: c[1]):
                d = where(x, y)
                if q < 1 - d or q < bare * .55: continue
                mass(g, r, x, y, rx, ry, size=(2.4, 3.7), t=(.16 + t, .62 + t), where=lambda a_, b_: where(a_, b_) * 1.2, dead=.012 + .02 * bare)
            for side, on in ((-1, west), (1, east)):                     # runners that go their own way over the bare wall
                if on: continue
                for i in range(2):
                    y = o + r.uniform(4, 28)
                    x = o + 16 + side * (16 - 32 * (-.02 + .44 * rag((y - o) / 32, 0 if side < 0 else 2)))
                    way = [(x - side * 5, y + 3), (x, y + r.normal(0, 1)), (x + side * r.uniform(4, 8), y + r.uniform(-6, 1))]
                    if where(*way[0]) > .45: shoot(g, r, way, size=(3.1, 1.8), every=1.6)
        return fn
    if wall:
        for west in (True, False):
            for east in (True, False):
                for up in (True, False):
                    with s.only(west=west, east=east, up=up): sheet(s, lapped(.32), body(west, east, up), 'body', west, east, up)
    else: sheet(s, lapped(.32), body(True, True, True), 'body')

    # In front of it a few bunches that stand off the wall, their leaves in the light; where the plant ends above they stay low.
    r = np.random.default_rng(seed_of('ivy bunches', n, wall))
    count = (2, 3, 1, 3, 1, 2)[n]
    for up in ((True, False) if wall else (None,)):
        spots = [(r.uniform(6, 34), r.uniform(4, 34) if up is not False else r.uniform(20, 34), 4 + 4.4 * q, 3.4 + 3 * q) for q in r.random(count)]

        def bunches(g, r_, spots=spots):
            for x, y, rx, ry in sorted(spots, key=lambda c: c[1]):
                mass(g, r_, x, y, rx, ry, size=(2.7, 4.1), t=(.2, .76), dead=.02)
                for i in range(2): shoot(g, r_, [(x + r_.normal(0, rx * .6), y + ry * .5), (x + r_.normal(0, rx * .7), y + ry * 1.1), (x + r_.normal(0, rx * .8), y + ry * r_.uniform(1.3, 2.1))], down=True, t=(.3, .55), stem=False)
        with s.only(**({} if up is None else {'up': up})): sheet(s, lapped(1.75, -2, -3, 18, 17), bunches, 'bunches', up)
    if not wall: return s
    with s.only(down=False):                                            # it is oldest and thickest at the foot; over a drop its ends hang
        def foot(g, r_):
            for i in range(7):                                          # below its foot, where nobody sees it if it stands on the ground
                x = g.w * (i + .5) / 7 + r_.normal(0, 2)
                shoot(g, r_, [(x, g.h * .45), (x + r_.normal(0, 1), g.h * .62), (x + r_.normal(0, 2), g.h * r_.choice((.62, .7, .78, .97)) * r_.uniform(.94, 1))], size=(3.4, 1.9), t=(.26, .46), down=True)
            spots = [(g.w * r_.uniform(.1, .9), g.h * r_.uniform(.16, .52), q) for q in r_.uniform(.7, 1.3, 5)]
            for x, y, q in sorted(spots, key=lambda c: c[1]): mass(g, r_, x, y, 5 * q, 4.4 * q, size=(2.6, 4), t=(.06, .58), dead=.04)
        q = lapped(2.3, -2, -7, 18, 10)
        sheet(s, q, foot, 'foot')
    return s


@makes('ivy')
def ivy(k):
    """Ivy on a wall, in the vine's states; six looks at random, each laps over its neighbours."""
    walls, tops = [], []
    for n in range(6):
        k.solid(f'ivy_{n}', _ivy(n))
        walls.append(f'{k.ns}:block/ivy_{n}')
    for n in range(3):
        k.solid(f'ivy_up_{n}', _ivy(n, False))
        tops.append(f'{k.ns}:block/ivy_up_{n}')
    turn = {'north': {}, 'east': {'y': 90}, 'south': {'y': 180}, 'west': {'y': 270}}
    parts = [{'when': {f: 'true'}, 'apply': [{'model': m, **t} for m in walls]} for f, t in turn.items()]
    parts.append({'when': {'up': 'true'}, 'apply': [{'model': m, 'x': 270} for m in tops]})
    parts.append({'when': {f: 'false' for f in (*turn, 'up')}, 'apply': [{'model': m} for m in walls]})
    k.raw_state('ivy', {'multipart': parts})

    def held(g, r):
        creep(g, r, 9, 33, 12, 3); creep(g, r, 21, 33, 20, 6)
        shoot(g, r, [(12, 10), (9, 5), (6, 2)], size=(6, 4), every=3.6); shoot(g, r, [(20, 10), (24, 6), (28, 6)], size=(6, 4), every=3.6)
        for x, y, rx, ry in ((11, 12, 8, 6), (21, 13, 8, 6), (9, 22, 7, 6), (21, 24, 8, 6)): mass(g, r, x, y, rx, ry, 15, size=(5.5, 8), t=(.14, .78))
    icon(k, 'ivy', held)
    k.show('ivy', *[('ivy[south=true]', x, y, 0) for x in range(4) for y in range(4) if (x, y) not in ((0, 3), (3, 0))], *[('town_plaster_grey', x, y, 1) for x in range(-1, 5) for y in range(5)])
    k.show('ivy one', ('ivy[south=true]', 0, 0, 0), ('town_plaster_grey', 0, 0, 1))


def icon(k, id: str, fn) -> None:
    """A picture of its own for what is held or lies in a slot: {@code textures/item/<id>.png}."""
    p = Paint(1, 1, 'icon', id, wrap=False)
    grow('icon', id)(fn)(p)
    k.picture(f'textures/item/{id}.png', p)
    k.flat_item(id, f'item/{id}')


@makes('ivy_hanging')
def ivy_hanging(k):
    """Ivy that hangs from an edge: single strands that go on from block to block and end one by one."""
    for n in range(3):
        s = Thin(f'ivy_hanging_{n}', along='y')
        at_ = ((4, 8, 14.5, 17.5, 23, 28), (5, 11, 14, 20, 26), (5, 13, 21))   # where the stems of each sheet cross from one block into the next

        def strands(mode: str, key: int):
            def fn(g, r):
                for i, x in enumerate(at_[key]):
                    far = (i + key) % 3 != 0                             # the others end in the first block, whatever hangs below
                    if 'mid' in mode and not far: continue
                    a, b = -1, g.h + 1 if 'on' in mode and far else g.h * (r.uniform(.3, .96) if i != (n + key) % 3 else .97)
                    mid = [(x + r.normal(0, 1.4), a + (b - a) * f) for f in (.25, .5, .75)]
                    last = 'on' not in mode or not far
                    shoot(g, r, [(x, a), *mid, (x + (r.normal(0, 2) if last else 0), b)], size=(3.9, 1.9 if last else 3.7), t=(.22 if 'top' in mode else .4, .62 if last else .4), down=True, every=1.75)
                if 'top' in mode:
                    for i in range(5): mass(g, r, g.w * (i + .5) / 5 + r.normal(0, 1), r.uniform(.5, 5), 5, 5, size=(2.6, 4), t=(.1, .7))
            return fn
        for key, (x, z, a) in enumerate(((8, 6.6, 8), (8.6, 8.4, 98), (7.6, 10.8, -14))):
            q = upright(x, z, 15.8 if key < 2 else 13, 0, 16, a)
            for mode, cond in ((('top', {'up': False}),) if key == 2 else (('mid on', {'up': True, 'down': True}), ('top on', {'up': False, 'down': True}), ('top', {'up': False, 'down': False}), ('mid', {'up': True, 'down': False}))):
                with s.only(**cond): sheet(s, q, strands(mode, key), mode, key, both=True)
        with s.only(up=False):                                          # it comes over the edge in a thick roll
            for i, (z, a) in enumerate(((3.6, -34), (12.6, 34))):
                def roll(g, r):
                    for j in range(5): shoot(g, r, [(3 + 6 * j + r.normal(0, 1), 4), (3 + 6 * j + r.normal(0, 1.4), g.h * r.uniform(.7, .98))], down=True, t=(.3, .55), stem=False)
                    for j in range(5): mass(g, r, g.w * (j + .5) / 5 + r.normal(0, 1), r.uniform(2, 7), 5, 5, size=(2.7, 4.2), t=(.14, .78))
                with s.turned(('x', a, (8, 16, z))): sheet(s, [(.5, 16, z), (.5, 7.6, z), (15.5, 7.6, z), (15.5, 16, z)], roll, 'roll', i, both=True)
        k.solid(f'ivy_hanging_{n}', s)
    k.shape('ivy_hanging', [])
    k.state('ivy_hanging', {'': [f'ivy_hanging_{n}' for n in range(3)]})

    def held(g, r):
        for x, e in ((5, 25), (11, 31), (18, 22), (23, 30), (28, 19)): shoot(g, r, [(x, -1), (x + r.normal(0, 1), e * .5), (x + r.normal(0, 2), e)], size=(5.6, 3), down=True, every=2.8)
        for x in (5, 13, 21, 28): mass(g, r, x, 4, 6, 5, 11, size=(5, 7.5), t=(.14, .8))
    icon(k, 'ivy_hanging', held)
    k.show('ivy_hanging', *[('ivy_hanging[facing=north]', x, y, 0) for x in range(3) for y in range(3) if y > x - 1], *[('town_plaster_grey', x, 3, z) for x in range(3) for z in range(2)])


# --- On the ground ----------------------------------------------------------------------------------------------------


def flat(x0, z0, x1, z1, y, tilt: float = 0):
    """Corners of a sheet that lies on the ground, seen from above with north at its top."""
    return [(x0, y + tilt, z0), (x0, y, z1), (x1, y, z1), (x1, y + tilt, z0)]


def cushions(p: Paint, key, count: int, size=(3, 6.4), x0: float = 0, y0: float = 0) -> np.ndarray:
    """How high moss stands: domes run together, 1 at the top of the highest, 0 between them."""
    r = np.random.default_rng(seed_of('cushions', key))
    h = np.zeros_like(p.x)
    for _ in range(count):
        a, q, w = r.random() * 6.283, r.random() ** .62, r.uniform(*size)
        k_ = .8 + .2 * math.sin(2 * a + seed_of(key) % 7) + .1 * math.sin(3 * a + seed_of(key) % 5)      # no patch is round
        x, y = 16 + 12.4 * q * k_ * math.cos(a), 16 + 12.4 * q * k_ * math.sin(a)
        d = np.hypot((p.x + x0 - x) / w, (p.y + y0 - y) / (w * r.uniform(.75, 1.1)))
        h = np.maximum(h, np.sqrt(np.clip(1 - d ** 2, 0, 1)) * (.55 + .45 * w / size[1]))
    return h


@makes('moss_carpet_patch')
def moss_carpet_patch(k):
    """Moss that has filled a low place: cushions grown together, each lit on one side and dark at its foot; their tops are sheets that lie a little higher."""
    def pile(p, h, name):
        """Moss of the height {@code h}: short and thick, brown where it dried."""
        fine_ = p.cloud(1.5, 'pile', name, octaves=2)
        p.fill(CUSHION, np.clip(.04 + h * .5 + (fine_ - .5) * .3, 0, 1))
        p.lay(Tone('#4a412c', '#65593d', '#83744f'), p.patches(.2, 9, 'dry', name, edge=.4) * .4, .2 + h * .6)
        low = p.shift(h, 1.4, 1.6)
        p.lift(np.clip(h - low, -.3, .3) * .3)
    for n in range(4):
        s = Thin(f'moss_carpet_patch_{n}')

        def layer(level: float):
            def on(p):
                h = cushions(p, n, 26)
                h = h * (.86 + .28 * p.cloud(3, 'rim', n, octaves=3))
                pile(p, h, n)
                p.cut(1 - step(h, level + .16, level + .2))
            return on
        for level, y in ((0, .12), (.46, .5), (.68, .9)): s.quad(flat(0, 0, 16, 16, y), 'growth', layer(level), shade=False, name=f'layer {level}')

        def bridge(p, n=n):                                             # what fills the gap to the next one
            u, v = p.x / p.w * 32, p.y / p.h * 32
            p_x, p_y = p.x, p.y
            p.x, p.y = u, v
            h = cushions(p, ('bridge', n), 22, (4, 7))
            p.x, p.y = p_x, p_y
            pile(p, h, 'b')
            p.cut(1 - step(h * (.86 + .28 * p.cloud(3, 'rim', n, octaves=3)), .16, .2))
        with s.only(east=True): s.quad(flat(9.4, .3, 22.6, 15.7, .31), 'growth', bridge, shade=False, name='east')
        with s.only(south=True): s.quad(flat(.3, 9.4, 15.7, 22.6, .22), 'growth', bridge, shade=False, name='south')
        with s.only(east=True, south=True): s.quad(flat(10, 10, 22, 22, .4), 'growth', bridge, shade=False, name='corner')
        if n % 2:                                                       # a few blades have come up in it
            x, z = (4.5, 10) if n == 1 else (11, 5.5)
            for a in (20, 110): sheet(s, upright(x, z, 6, .1, 5, a), lambda g, r: tuft(g, r, 9, straw=.2), 'blades', a, both=True)
        k.solid(f'moss_carpet_patch_{n}', s)
    k.shape('moss_carpet_patch', [])
    k.state('moss_carpet_patch', {'': [f'moss_carpet_patch_{n}' for n in range(4)]})
    p = Paint(1, 1, 'icon', 'moss', wrap=False)
    h = cushions(p, 'icon', 26)
    pile(p, h, 'icon'); p.cut(1 - step(h, .16, .2))
    k.picture('textures/item/moss_carpet_patch.png', p); k.flat_item('moss_carpet_patch', 'item/moss_carpet_patch')
    k.show('moss_carpet_patch', *[('moss_carpet_patch[facing=north]', x, 0, z) for x in range(3) for z in range(3) if x + z < 4], *[('town_plaster_grey', x, -1, z) for x in range(3) for z in range(3)])


def tuft(g: Growth, r, n: int = 24, tn: Tone = None, width: float = .95, straw: float = .1, spread: float = .5, high: float = 1.0, foot: float = .24, low: float = .4, droop: float = 1.0, t=(.04, .66)) -> None:
    """Blades from one foot that part to both sides, the outer ones lower and bent over, one or two across the others; the back ones are the darker."""
    order = r.permutation(n)
    for k, i in enumerate(order):
        f = k / n
        out = (i + .5 + r.normal(0, .35)) / n * 2 - 1
        x = g.w * (.5 + foot * out)
        h = g.h * high * (1 - (1 - low) * abs(out) ** 1.3) * r.uniform(.5, .99)
        if r.random() < .16: out = -out * .7                            # this one leans the other way
        tx = x + g.w * (spread - foot) * out * r.uniform(.6, 1.15) + r.normal(0, g.w * .07)
        q = r.random()
        g.blade(x, g.h + .4, min(g.w - .5, max(.5, tx)), g.h - h, width * r.uniform(.8, 1.25), STRAW if q < straw else tn, t[0] + .12 * f, t[0] + (t[1] - t[0]) * (.62 + .38 * f) + r.normal(0, .05), droop * (.15 + abs(out)) * r.uniform(.4, 1.1))


@makes('leaf_litter')
def leaf_litter(k):
    """Last autumn's leaves, flat and dull with a few still curled, thickest where the wind left them."""
    GREY = Tone('#3c3a33', '#55524a', '#6f6c61')

    def strew(g, r, count, size, t, at):
        for i in range(count):
            q = r.random()
            x, y = at(r)
            tn = BROWN if q < .6 else STRAW if q < .8 else RED if q < .9 else GREY if q < .97 else IVY
            if r.random() < .08: g.stalk([(x, y), (x + r.normal(0, 3), y + r.normal(0, 3))], .5, STEM, .4)
            g.leaf(x, y, r.random() * 360, r.uniform(*size), tn, t[0] + (t[1] - t[0]) * (i / count) + r.normal(0, .08) - (.12 if tn is STRAW else 0), ('oval', 'heart', 'ivy', 'oval')[int(r.random() * 4)], shade=.22)
    for n in range(4):
        s = Thin(f'leaf_litter_{n}')
        rr = np.random.default_rng(seed_of('litter', n))
        cx, cy, ea, eb, lean = 16 + rr.normal(0, 2), 16 + rr.normal(0, 2), rr.uniform(12, 15), rr.uniform(8, 13), rr.random() * 3.14

        def heap(spread):
            def at(r):
                d, a = spread * r.random() ** .62, r.random() * 6.283
                u, v = ea * d * math.cos(a), eb * d * math.sin(a)
                return min(29, max(3, cx + u * math.cos(lean) - v * math.sin(lean))), min(29, max(3, cy + u * math.sin(lean) + v * math.cos(lean)))
            return at
        sheet(s, flat(0, 0, 16, 16, .12), lambda g, r: strew(g, r, 120, (2.5, 4.2), (.02, .5), heap(1.05)), 'low')
        sheet(s, flat(0, 0, 16, 16, .5), lambda g, r: strew(g, r, 34, (2.8, 4.4), (.3, .68), heap(.8)), 'high')
        over_ = lambda g, r: strew(g, r, 60, (2.5, 4.2), (.05, .5), lambda q: (g.w * (.5 + .4 * q.normal(0, .5)), g.h * (.5 + .4 * q.normal(0, .5))))
        with s.only(east=True): sheet(s, flat(9.6, .6, 22.4, 15.4, .28), over_, 'east')
        with s.only(south=True): sheet(s, flat(.6, 9.6, 15.4, 22.4, .2), over_, 'south')
        for i in range(5):                                              # curled ones stand on their edge
            x, z, a, w = rr.uniform(4, 12), rr.uniform(4, 12), rr.uniform(0, 180), rr.uniform(1.0, 1.5)
            with s.turned(('x', rr.uniform(20, 50), (x, .2, z)), ('y', a, (x, 0, z))):
                sheet(s, flat(x - w, z - w, x + w, z + w, .7), lambda g, r, i=i: g.leaf(g.w * .5, .2, 90, g.h * .97, (BROWN, STRAW, RED)[i % 3], .5, 'oval', shade=0), 'curl', i, both=True)
        k.solid(f'leaf_litter_{n}', s)
    k.shape('leaf_litter', [])
    k.state('leaf_litter', {'': [f'leaf_litter_{n}' for n in range(4)]})
    icon(k, 'leaf_litter', lambda g, r: [g.leaf(16 + 11 * math.cos(i * 2.4) * (i / 14) ** .6, 17 + 9 * math.sin(i * 2.4) * (i / 14) ** .6, r.random() * 360, r.uniform(8, 11), (BROWN, STRAW, RED)[i % 3], .3 + .03 * (14 - i), ('oval', 'heart')[i % 2]) for i in range(14, -1, -1)])
    k.show('leaf_litter', *[('leaf_litter[facing=north]', x, 0, z) for x in range(2) for z in range(2)], *[('town_plaster_grey', x, -1, z) for x in range(2) for z in range(2)])


# --- Standing plants --------------------------------------------------------------------------------------------------


def _grass(n: int, dry: bool) -> Solid:
    """A tuft: three sheets across each other, and shorter ones that lean out all round, so that it is full from above too."""
    s = Thin(f'weeds_{n}')
    r = np.random.default_rng(seed_of('weeds', n))
    tn = SEDGE if dry else GRASS

    def heads(g, r_):                                                   # foxtails: a bristly brush that nods on a thin stalk
        for i in range(3):
            x = g.w * (.38 + .12 * i) + r_.normal(0, 1)
            tx, ty, lean = g.w * (.24 + .24 * i) + r_.normal(0, 1.5), g.h * r_.uniform(.14, .3), (-1, 1, 1)[i]
            g.stalk([(x, g.h), (x + (tx - x) * .3, g.h * .6), (tx, ty)], .5, STRAW, .22)
            axis = [(tx + lean * 3.6 * f ** 2, ty - 6.8 * (f - .22 * f * f)) for f in np.linspace(0, 1, 15)]
            for j, (a, b) in enumerate(axis):
                f = j / 14
                w = .95 * math.sin(math.pi * min(1, .16 + f * .84)) ** .7 + .15
                if j % 2:
                    for side in (-1, 1): g.stalk([(a, b), (a + side * (w + .7) + lean * .3 * f, b - 1.1)], .3, STRAW, .34 + .2 * f + r_.normal(0, .06))
                g.dot(a, b, w * .8, STRAW, .14 + .3 * f + r_.normal(0, .05))
    for i, a in enumerate((12, 74, 132)):
        def fn(g, r_, i=i):
            tuft(g, r_, 26 if dry else 32, tn, straw=.26 if dry else .07, low=.34, foot=.26)
            if dry: heads(g, r_)
        sheet(s, upright(8 + r.normal(0, 1.2), 8 + r.normal(0, 1.2), 18, 0, (14 if dry else 11.6) + r.normal(0, 1), a), fn, 'in', i, both=True)
    for i in range(4):
        a = 30 + 90 * i + r.normal(0, 14)
        sheet(s, upright(8, 8, 14, 0, r.uniform(4.6, 7), a, lean=r.uniform(4, 6), out=2), lambda g, r_: tuft(g, r_, 20, tn, straw=.16 if dry else .06, low=.5, high=.98, foot=.3), 'out', i, both=True)
    return s


def _flowers() -> Solid:
    """Fleabane and its like: thin stalks with narrow leaves, small white heads on some and yellow on a few, a rosette at the foot."""
    s = Thin('weeds_2')
    WHITE, GOLD = Tone('#8d8f80', '#abac9d', '#c6c5b6', '#d5d3c6'), Tone('#75643a', '#92804c', '#a99560')

    def stems(g, r):
        for i in range(6):
            x = g.w * (.3 + .08 * i) + r.normal(0, .8)
            tx, ty = g.w * (.5 + (i - 2.5) * .17) + r.normal(0, 1.5), g.h * r.uniform(.08, .5)
            pts = [(x, g.h), (x + (tx - x) * .3, g.h * .66), (x + (tx - x) * .7, (g.h * .66 + ty) / 2), (tx, ty)]
            shoot(g, r, pts, size=(5.2, 2.2), t=(.2, .6), tn=SEDGE, kind='long', every=1.9)
            for a, b in [(tx, ty), (tx - 2.4, ty + 2.2), (tx + 2.2, ty + 1.6), (tx + .4, ty + 3.4)][:2 + int(r.random() * 3)]:
                g.stalk([(tx, ty + 3.6), (a, b)], .4, SEDGE, .45)
                if i == 3: g.dot(a, b, .85, GOLD, r.uniform(.4, .9))
                else:
                    t_ = r.uniform(.3, .85)
                    g.dot(a, b, 1.1, WHITE, t_); g.dot(a - .25, b - .3, .7, WHITE, min(1, t_ + .25)); g.dot(a, b + .1, .42, GOLD, .5)
    for i, a in enumerate((25, 88, 150)): sheet(s, upright(8, 8, 16, 0, 14.6 - i, a), stems, 'stems', i, both=True)
    for i in range(6):                                                  # the rosette
        with s.turned(('y', 60 * i + 15, (8, 0, 8))):
            sheet(s, [(6.8, 1.8, 12.6), (6.8, .3, 8.2), (9.2, .3, 8.2), (9.2, 1.8, 12.6)], lambda g, r, i=i: g.leaf(g.w * .5, g.h, -90, g.h * .97, SEDGE, .2 + .05 * (i % 3), 'oval', shade=0), 'rosette', i, both=True)
    return s


def frond(g: Growth, r, dead: bool = False, t=(.2, .74)) -> None:
    """A fern's frond over the whole sheet, its foot below: a bare stalk, then leaflets in pairs with air between them, longest a third of the way up."""
    tn, step_ = BROWN if dead else FERN, 2.15
    n = int(g.h * .9 / step_)
    g.stalk([(g.w / 2, g.h), (g.w / 2, g.h * .05)], .6, tn, .34)
    for i in range(n):
        f = (i + .5) / n
        y = g.h * (.9 - .88 * f)
        long = (g.w * .5 - .3) * min(1, .42 + 2.4 * f) * (1 - f) ** .72 * 1.12 + .6
        for side in (-1, 1):
            a = -90 + side * (76 - 30 * f) + r.normal(0, 4)
            tone_ = t[0] + (t[1] - t[0]) * (.25 + .75 * f) + (.1 if side > 0 else -.06) + r.normal(0, .04)
            c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
            w = .8 * min(1, long / 3 + .3)
            x0, y0 = g.w / 2, y
            tip = (x0 + c * long, y0 + d * long + .1 * long)             # they droop a little at their tips
            mid = (x0 + c * long * .5, y0 + d * long * .5 - .02 * long)
            g.poly([(x0, y0 - w), (mid[0], mid[1] - w * .95), tip, (mid[0], mid[1])], g.colour(tn, tone_ + .07))
            g.poly([(x0, y0 + w), (mid[0], mid[1] + w * .95), tip, (mid[0], mid[1])], g.colour(tn, tone_ - .07))
    g.stalk([(g.w / 2, g.h * .9), (g.w / 2, g.h * .06)], .34, tn, .66)


def _fern() -> Solid:
    """A fern: fronds all round that rise, arch and hang over at their tips, younger ones upright in the middle."""
    s = Thin('weeds_3')
    r = np.random.default_rng(seed_of('fern'))
    for i in range(11):
        inner = i > 7
        a = (45 * i + r.normal(0, 8)) if not inner else 120 * i + 20 + r.normal(0, 14)
        w, up, far = r.uniform(8, 9.8), r.uniform(11, 14) if inner else r.uniform(6.5, 10), r.uniform(3.6, 5.2) if inner else r.uniform(9.4, 12.6)
        with s.turned(('y', a, (8, 0, 8))):
            pts = [(.4, 0), (far * .34, up * .74), (far * .72, up), (far * 1.05, up * (.92 if inner else .7))]
            whole = [math.dist(b, c) for b, c in zip(pts, pts[1:])]
            total, x0, x1 = sum(whole), 8 - w / 2, 8 + w / 2

            def fn(j, i=i, whole=whole, total=total):                    # one frond over three sheets: each shows its part of it
                def on(p):
                    tall = round(p.h * total / whole[j])
                    q = Paint(p.w / 32, tall / 32, 'frond', i, wrap=False)
                    q.k = p.k
                    g = Growth(q, i); frond(g, g.r, dead=i == 5); g.done()
                    a0 = min(q.H - p.H, max(0, round((total - sum(whole[:j + 1])) / total * q.H)))
                    p.lab, p.alpha = q.lab[a0:a0 + p.H].copy(), q.alpha[a0:a0 + p.H].copy()
                    p.lift((.0, .02, -.03)[j])
                return on
            for j in range(3):
                (z0, y0), (z1, y1) = [(8 + d, h) for d, h in pts[j:j + 2]]
                s.quad([(x0, y1, z1), (x0, y0, z0), (x1, y0, z0), (x1, y1, z1)], 'growth', fn(j), both=True, shade=False, detail=FINE, name=f'frond {i} {j}')
    return s


@makes('weeds')
def weeds(k):
    """What comes up in the cracks: 0 grass, 1 dry grass with foxtails, 2 small flowers, 3 fern."""
    looks = [_grass(0, False), _grass(1, True), _flowers(), _fern()]
    for n, s in enumerate(looks): k.solid(f'weeds_{n}', s)
    k.shape('weeds', [])
    k.state('weeds', {f'variant={n}': f'weeds_{n}' for n in range(4)})
    icon(k, 'weeds', lambda g, r: tuft(g, r, 19, GRASS, 1.6, straw=.12, spread=.48, foot=.16))
    for n in range(4): k.show(f'weeds {n}', (f'weeds[facing=north,variant={n}]', 0, 0, 0))


@makes('silver_grass')
def silver_grass(k):
    """Susuki, two blocks high: a sheaf of long blades that arch over at the top, and silver plumes above them all blown to one side."""
    s = Thin('silver_grass')
    r = np.random.default_rng(seed_of('susuki'))
    PLUME = Tone('#746b57', '#8f866f', '#a89f88', '#bdb5a0', '#cbc4b2')

    def plume(g, r_, x, tx, ty, long, way):
        """A plume: silky threads that leave the end of the stalk one above another, rise and hang over to one side, the longest in the middle."""
        g.stalk([(x, g.h), (x + (tx - x) * .25, g.h * .6), (x + (tx - x) * .7, ty + (g.h - ty) * .22), (tx, ty)], .5, STRAW, .3)
        top = (tx + way * long * .16, ty - long * .42)
        g.stalk([(tx, ty), ((tx + top[0]) / 2 - way * .3, (ty + top[1]) / 2), top], .4, STRAW, .5)
        n = 17
        for i in range(n):
            f = i / (n - 1)
            a, b = tx + (top[0] - tx) * f, ty + (top[1] - ty) * f
            ln = long * (.62 + .3 * math.sin(math.pi * f)) * r_.uniform(.8, 1.08)
            rise = math.radians(14 + 66 * f ** 1.4 + r_.normal(0, 5))
            side = way if i % 5 else -way * .6                           # one now and then falls to the back
            g.blade(a, b, a + side * ln * math.cos(rise), b - ln * math.sin(rise) * .86 + ln * .16 * (1 - f), .6, PLUME, .12 + .22 * f, .5 + .38 * f + r_.normal(0, .06), sag=.5)
    for i, a in enumerate((8, 53, 98, 143)):
        def fn(g, r_, i=i, way=1 if a < 90 else -1):
            for j in range(2 if i % 2 == 0 else 1):
                x = g.w * (.46 + .08 * j) + r_.normal(0, 1)
                plume(g, r_, x, g.w * (.5 + way * (.02 - .24 * j)) + r_.normal(0, 1.5), g.h * (r_.uniform(.22, .28) + .06 * j), g.h * .2, way)
            tuft(g, r_, 40, SEDGE, 1.0, straw=.13, spread=.52, foot=.13, low=.36, high=.8, droop=1.6)
        sheet(s, upright(8 + r.normal(0, .8), 8 + r.normal(0, .8), 24, 0, 31.6 - 2.4 * (i % 2), a), fn, 'sheaf', i, both=True)
    for i in range(5):
        a = 72 * i + r.normal(0, 10)
        sheet(s, upright(8, 8, 15, 0, r.uniform(11, 16), a, lean=r.uniform(5, 7.5), out=1.4), lambda g, r_: tuft(g, r_, 24, SEDGE, 1.0, straw=.2, spread=.5, foot=.2, low=.5, droop=1.5), 'skirt', i, both=True)
    k.big('silver_grass', (1, 2, 1), s, shape=[])


@makes('shrub')
def shrub(k):
    """A bush that seeded itself: a few bare stems, small leaves in bunches at their ends, dark within and below and light on top."""
    for n in range(2):
        s = Thin(f'shrub_{n}')
        r = np.random.default_rng(seed_of('shrub', n))
        spots = [(8 + r.normal(0, .6), 12.4, 8 + r.normal(0, .6), 9.6)]
        spots += [(8 + d * math.cos(a), h, 8 + d * math.sin(a), w) for a, h, w, d in zip(np.arange(4) * 1.571 + r.uniform(0, 1), r.uniform(9, 11, 4), r.uniform(8, 9.6, 4), r.uniform(3.2, 4.4, 4))]
        spots += [(8 + d * math.cos(a), h, 8 + d * math.sin(a), w) for a, h, w, d in zip(np.arange(5) * 1.257 + r.uniform(0, 1), r.uniform(4.6, 6.6, 5), r.uniform(7, 8.8, 5), r.uniform(4.4, 5.8, 5))]
        for i in (1, 3, 5, 7):
            x, y, z, _ = spots[i]
            s.tube([(8 + (x - 8) * .12, 0, 8 + (z - 8) * .12), (8 + (x - 8) * .45 + .4, y * .5, 8 + (z - 8) * .4), (x, y, z)], .32, 'wood_up', sides=3, ends=False)

        def bunch(high):
            def fn(g, r_):
                w, h = g.w / 2, g.h / 2
                for j in range(5):                                       # single twigs that stick out of it
                    a = -2.9 + 2.6 * (j + r_.random()) / 5
                    shoot(g, r_, [(w, h), (w + w * .55 * math.cos(a), h + h * .55 * math.sin(a)), (w + w * .92 * math.cos(a), h + h * .9 * math.sin(a))], size=(3, 2), t=(.2 + .2 * high, .4 + .3 * high), tn=BUSH, kind='oval')
                mass(g, r_, w, h * 1.08, w * .8, h * .74, int(w * h * .6), size=(2.5, 3.9), t=(.04 + .16 * high, .42 + .4 * high), tn=BUSH, kind='oval', hang=80, open_=70, dead=.015)
            return fn
        for i, (x, y, z, w) in enumerate(spots):
            high = min(1, max(0, (y - 4) / 8.5))
            a = math.degrees(math.atan2(z - 8, x - 8)) - 90 if i else 20
            for j, (turn, tip) in enumerate(((a, 24), (a + 78, -10)) if i else ((20, 6), (112, -6))):
                with s.turned(('x', -tip, (x, y, z)), ('y', -turn, (x, y, z))):
                    sheet(s, [(x - w / 2, y + w / 2, z), (x - w / 2, y - w / 2, z), (x + w / 2, y - w / 2, z), (x + w / 2, y + w / 2, z)], bunch(high), 'bunch', i, j, both=True)
        sheet(s, flat(2.6, 2.6, 13.4, 13.4, 12.6), bunch(1), 'crown', both=True)
        k.solid(f'shrub_{n}', s)
    k.shape('shrub', [])
    k.state('shrub', {'': ['shrub_0', 'shrub_1']})

    def held(g, r):
        g.stalk([(15, 32), (15, 22), (9, 14)], 1.3, STEM, .5); g.stalk([(16, 32), (17, 20), (23, 13)], 1.3, STEM, .5)
        for x, y, rx, ry, t in ((8, 19, 7, 6, -.08), (24, 19, 7, 6, -.06), (16, 21, 7, 5, -.04), (10, 11, 8, 6, .03), (22, 11, 8, 6, .03), (16, 8, 9, 6, .1)): mass(g, r, x, y, rx, ry, 20, size=(4, 6), t=(.14 + t, .68 + t), tn=BUSH, kind='oval', hang=80, open_=70)
    icon(k, 'shrub', held)
    k.show('shrub', ('shrub[facing=north]', 0, 0, 0)); k.show('shrub behind', ('shrub[facing=south]', 0, 0, 0))


# --- Rubble -----------------------------------------------------------------------------------------------------------


def facets(p: Paint, cell: float, key) -> tuple[np.ndarray, np.ndarray]:
    """A broken surface: small faces at all angles, about {@code cell} texels wide. How light each place is (-1 to 1), and how near an edge it lies (1 on it)."""
    r = np.random.default_rng(seed_of('facets', key))
    n = max(3, int(p.w * p.h / cell ** 2))
    x, y = r.random(n) * p.w, r.random(n) * p.h
    one, two = np.full_like(p.x, 1e9), np.full_like(p.x, 1e9)
    light = np.zeros_like(p.x)
    for i in range(n):
        dx, dy = (p.x - x[i] + p.w / 2) % p.w - p.w / 2, (p.y - y[i] + p.h / 2) % p.h - p.h / 2      # it meets itself at the border
        d = np.hypot(dx * r.uniform(.8, 1.3), dy)
        a = r.random() * 6.283
        near = d < one
        two = np.where(near, one, np.minimum(two, d))
        light = np.where(near, r.normal(0, .5) + (dx * math.cos(a) + dy * math.sin(a)) / cell * .7, light)
        one = np.where(near, d, one)
    return np.clip(light, -1, 1), 1 - step(two - one, .1, 1.1)


def _fracture() -> Paint:
    """Concrete where it broke: small faces at all angles with its gravel in them, round stones that stand out and holes others fell from."""
    p = Paint(3, 3, 'fracture').fill(Tone('#403f38', '#5a5850', '#757269', '#918d82', '#aca79a'), .5)
    light, edge = facets(p, 7.5, 'fracture')
    p.lift(light * .075 - edge * .05)
    p.lift((p.cloud(16, 'broad', octaves=4, rough=.6) - .5) * .12)
    p.lay('#7f7462', p.patches(.35, 16, 'warm', edge=.4) * .3)
    r = p.rng('gravel')
    for i, (colour, count) in enumerate((('#6a665c', 26), ('#a39d8e', 22), ('#7a6d5b', 18), ('#565750', 22), ('#b5b0a2', 8))):
        at_ = [(r.random() * p.w, r.random() * p.h, r.uniform(.9, 2.1), r.uniform(.8, 1.5), r.random() * 3) for _ in range(count)]
        m = p.draw(lambda d, to: [d.polygon([to(x + a * math.cos(t + k * 1.05), y + b * math.sin(t + k * 1.05)) for k in range(6)], fill=255) for x, y, a, b, t in at_])
        p.lift(-np.clip(p.shift(m, .6, .9) - m, 0, 1) * .16)
        p.lay(colour, m * .75)
        p.lift(np.clip(m - p.shift(m, .7, .8), 0, 1) * .09)
    hole = p.spots('gone', count=60, size=(.6, 1.3))
    p.lift(-hole * .13); p.lift(np.clip(p.shift(hole, .6, .7) - hole, 0, 1) * .06)
    return p


def _fallen(warm: float = .35) -> Paint:
    """The face of a slab that lay out in the rain: quiet, blotched, dust on it."""
    p = Paint(3, 3, 'fallen').fill(Tone('#555449', '#727065', '#908d80', '#aaa699', '#c0bcae'), .58)
    p.lift((p.cloud(26, 'broad', octaves=3) - .5) * .1)
    p.lift((p.cloud(5, 'mid', octaves=3) - .5) * .05)
    p.lift(-step(np.abs((p.y + (p.cloud(30, 'bow', octaves=2) - .5) * 1.5) % 12 - .5), .5, .15) * .05)      # the boards it was cast on
    p.lay('#8d8371', p.patches(.4, 22, 'warm', edge=.5) * warm)
    p.lay(Tone('#4d5040', '#6a6c57'), p.patches(.2, 15, 'damp', edge=.3) * .35, .5)
    p.lift(-p.spots('pits', count=46, size=(.3, .75)) * .1)
    for k in range(5):
        r = p.rng('cr', k)
        p.lift(-p.crack(r.random() * p.w, r.random() * p.h, 16 + 20 * r.random(), r.random() * 360, k, width=.55, wander=.4, fork=.1) * .15)
    return p


def _splinter() -> Paint:
    p = Paint(2, 2, 'splinter').fill(Tone('#4f4333', '#6e5f48', '#8f7e61', '#ab9a7b', '#c1b194'), np.clip(.5 + (Paint(2, 2, 'splinter', 'n').cloud(3, 'g', octaves=3, stretch=.1) - .5) * .9, 0, 1))
    return p


KAWARA = Tone('#2d2f2e', '#474a48', '#636662', '#82837d', '#a4a59c')    # as town.py's roof has them


def _kawara() -> Paint:
    p = Paint(2, 2, 'kawara').fill(KAWARA, .4)
    p.lift((p.cloud(14, 'fire', octaves=3) - .5) * .12)
    p.lift((p.cloud(3, 'skin', octaves=2) - .5) * .04)
    p.lay(Tone('#7d8276', '#9aa090', '#b4b8a6'), p.patches(.07, 5, 'lichen', edge=.12) * .5, .5)
    p.lay(DUST, p.patches(.3, 18, 'dust', edge=.5) * .22, .3)
    return p


materials.PLAIN.setdefault('fracture', lambda: Mat(_fracture, edge=.07, grime=.3, ao=.85))
materials.PLAIN.setdefault('fallen', lambda: Mat(_fallen, edge=.07, grime=.35, ao=.85))
materials.PLAIN.setdefault('splinter', lambda: Mat(_splinter, edge=.05, grime=.15, ao=.8))
materials.PLAIN.setdefault('kawara', lambda: Mat(_kawara, edge=.08, grime=.35, ao=.85))
materials.PLAIN.setdefault('greywood', lambda: Mat(lambda: materials._wood(Tone('#3a362e', '#555044', '#716b5d', '#8d8677', '#a7a08f'), 'greywood', board=32), edge=.08, grime=.4))
materials.PLAIN.setdefault('redwood', lambda: Mat(lambda: materials._wood(Tone('#352c23', '#4f4335', '#6a5b49', '#867560', '#a1907a'), 'redwood', board=32), edge=.08, grime=.4))


class Heap(Solid):
    """A {@link Solid} with lumps in it; faces that reach out of the block take no corner shading from the game (it is worked
    out from inside the cube and comes out black there)."""

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values():
            for part in [m] + m.get('parts', []):
                for q in part.get('quads', []):
                    if any(not -.01 <= c <= 16.01 for pt in q['points'] for c in pt[:3]): q['ambientocclusion'] = False
        return out


def _solid_of(planes) -> list:
    """The corners of each face of what lies behind all the planes (n, d: n . x <= d), counter-clockwise from outside."""
    out = []
    for i, (n, d) in enumerate(planes):
        a = np.cross(n, (0, 1, 0) if abs(n[1]) < .9 else (1, 0, 0))
        a = a / np.linalg.norm(a)
        b = np.cross(n, a)
        q = [n * d + (a * x + b * y) * 200 for x, y in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
        for j, (m, e) in enumerate(planes):
            if i == j or not q: continue
            new = []
            for k in range(len(q)):
                u, v = q[k], q[(k + 1) % len(q)]
                su, sv = m @ u - e, m @ v - e
                if su <= 1e-9: new.append(u)
                if (su < -1e-9 and sv > 1e-9) or (su > 1e-9 and sv < -1e-9): new.append(u + (v - u) * (su / (su - sv)))
            q = new
        # Corners that fell together count once.
        q = [c for k, c in enumerate(q) if np.linalg.norm(c - q[k - 1]) > 1e-3] if len(q) > 2 else []
        out.append(q if len(q) > 2 else [])
    return out


def lump(s: Solid, planes, mats, on=None, skip=(), detail: float = 1.0, name: str = 'lump', rim: float = .075, solid: bool = True) -> None:
    """A lump with flat faces, given as planes: (normal, distance). {@code mats}, {@code on}: a material and a painter by face (one
    for all, or a function of its number). The painter finds in {@code p.at} where each of its texels lies (x, y, z as the lump
    is built). Its edges are knocked pale."""
    planes = [(np.array(n, float) / np.linalg.norm(n), d / np.linalg.norm(n)) for n, d in planes]
    m, t = s.stack[-1]
    faces = _solid_of(planes)
    every = np.array([c for f in faces for c in f])
    hull = s._hull([(m @ n, m @ (n * d) + t) for n, d in planes], [m @ c + t for c in every]) if solid else -1
    for i, q in enumerate(faces):
        if not q or i in skip: continue
        n = planes[i][0]
        q = np.array(q)
        if np.cross(q[1] - q[0], q[2] - q[0]) @ n < 0: q = q[::-1]
        w = m @ n
        # The texture lies level across a side, north up on top.
        uh = np.cross((0, 1, 0), w)
        uh = uh / np.linalg.norm(uh) if np.linalg.norm(uh) > .05 else m @ np.array((1.0, 0, 0))
        uh = uh - w * (uh @ w)
        uh = uh / np.linalg.norm(uh)
        vh = np.cross(uh, w)
        c = np.array([m @ v + t for v in q])
        a, b = (c - c[0]) @ uh, (c - c[0]) @ vh
        size = max(.05, np.ptp(a)), max(.05, np.ptp(b))
        if min(size) < .12: continue
        poly = [(float((x - a.min()) / size[0]), float((y - b.min()) / size[1])) for x, y in zip(a, b)]
        p0 = c[0] + uh * a.min() + vh * b.min()
        fn = on(i) if on else None

        def paint(p, poly=poly, p0=p0, uh=uh, vh=vh, fn=fn, n=n, w=w):
            here = p0 + p.x[..., None] / p.k * uh + p.y[..., None] / p.k * vh
            p.at = (here - t) @ m                                       # m is a turn: its transpose turns back
            p.up = w[1]
            if fn: fn(p)
            pts = np.array(poly) * (p.w, p.h)
            far = np.full_like(p.x, 99.0)
            for k in range(len(pts)):
                e = pts[k] - pts[k - 1]
                far = np.minimum(far, np.abs((p.x - pts[k][0]) * e[1] - (p.y - pts[k][1]) * e[0]) / max(1e-6, np.hypot(*e)))
            nick = p.cloud(6, 'nick', i, octaves=3)
            p.lift(step(far, .5 + nick * 1.2, .1 + nick * .5) * rim * (.4 + nick) * (1 if w[1] > -.2 else .3))
        s.patches.append(Patch(p0, uh * size[0], vh * size[1], w, mats(i) if callable(mats) else mats, paint, hull, -1, '', poly, detail,
                               offset=(seed_of(s.name, name, i) % 61, seed_of(s.name, name, i, 1) % 53), name=f'{name} {i}', cond=s.conds[-1]))


def chunk(s: Solid, at, size, yaw: float = 0, tilt: float = 0, roll: float = 0, seed=0, top: str = 'fallen', rough: str = 'fracture', sides: int = 6, on=None, detail: float = 1.0, bar: int = 0) -> None:
    """A piece of a slab: flat above and below, broken off all round. {@code at}: its middle; {@code size}: wide, thick, deep;
    {@code bar}: so many rods stick out of its broken sides."""
    r = np.random.default_rng(seed_of(s.name, 'chunk', seed))
    w, h, d = (v / 2 for v in size)
    planes = [((r.normal(0, .06), 1, r.normal(0, .06)), h), ((0, -1, 0), h)]
    for i in range(sides):
        a = 2 * math.pi * (i + r.uniform(-.28, .28)) / sides
        c, e = math.cos(a), math.sin(a)
        planes.append(((c, r.uniform(-.42, .42), e), math.hypot(w * c, d * e) * r.uniform(.8, 1.0)))
    if h * 2.2 > min(w, d):                                             # a thick one has lost a corner as well
        a = r.random() * 6.28
        planes.append(((math.cos(a), 1.1, math.sin(a)), (min(w, d) * .75 + h * .8)))
    m = lambda i: top if i < 2 else rough
    with s.turned(('y', yaw, (0, 0, 0)), ('x', tilt, (0, 0, 0)), ('z', roll, (0, 0, 0)), move=at):
        lump(s, planes, m, on, name=f'chunk {seed}', detail=detail)
        for k in range(bar):
            a = r.uniform(0, 6.28)
            x, z, y = math.cos(a) * w * .7, math.sin(a) * d * .7, r.uniform(-.3, .3) * h
            ln = r.uniform(2.6, 5)
            s.tube([(x, y, z), (x + math.cos(a) * ln * .6, y + r.normal(0, .3), z + math.sin(a) * ln * .6), (x + math.cos(a + .5) * ln, y + r.uniform(.3, 1.6), z + math.sin(a + .5) * ln)], .26, 'rebar', sides=3, ends=False)


def _rebar() -> Paint:
    """A rusty rod with ribs across it."""
    p = Paint(2, 2, 'rebar').fill(Tone('#332921', '#4e3d31', '#6a5444', '#86705b', '#a08b75'), .5)
    p.lift((p.cloud(6, 'b', octaves=3) - .5) * .13 + p.every(1.6, .6, 'x') * .06 - .03)
    p.lay('#4b4b47', p.patches(.3, 8, 'dark', edge=.3) * .4)
    return p


materials.PLAIN.setdefault('rebar', lambda: Mat(_rebar, edge=.0, grime=.2, ao=.7))


def crumbs(s: Solid, x0, z0, x1, z1, y: float = .12, amount: float = .5, seed=0, tn: Tone | None = None, stones: int = 60, size=(.5, 1.7)) -> None:
    """Grit and small bits spread over the ground, thinning out to a ragged edge."""
    def on(p):
        r = p.rng('crumbs', seed)
        p.fill(tn or Tone('#45433b', '#5b5950', '#737066', '#8b887b', '#a19e90'), np.clip(.45 + (p.cloud(5, 'b', octaves=4) - .5) * .7, 0, 1))
        d = np.hypot(p.x / p.w - .5, p.y / p.h - .5) * 2
        f = p.cloud(8, 'edge', octaves=5, rough=.65) * .6 + (1 - d) * .8
        dust = step(f, .92 - amount * .6, .96 - amount * .6)
        keep = dust
        at_ = []
        while len(at_) < stones:
            a, q = r.random() * 6.283, r.random() ** .6
            at_.append((p.w * (.5 + .47 * q * math.cos(a)), p.h * (.5 + .47 * q * math.sin(a)), r.uniform(*size) * (1.15 - .5 * q), r.random() * 3, r.normal(0, .06)))
        for i in range(0, len(at_), 6):
            part = at_[i:i + 6]
            m = p.draw(lambda dr, to: [dr.polygon([to(x + a * (1 + .3 * math.sin(k * 2.3 + t)) * math.cos(t + k * 1.26), y + a * .8 * math.sin(t + k * 1.26)) for k in range(5)], fill=255) for x, y, a, t, _ in part])
            p.lift(-np.clip(p.shift(m, .5, .8) - m, 0, 1) * .16)
            p.lift(m * (.02 + part[0][4]) + np.clip(m - p.shift(m, .6, .6), 0, 1) * .08)
            keep = np.maximum(keep, m)
        p.cut(1 - keep)
    s.quad(flat(x0, z0, x1, z1, y), 'growth', on, name=f'crumbs {seed}')


@makes('concrete_rubble')
def concrete_rubble(k):
    """What is left of a wall or a ceiling: pieces of slab, flat above and below and broken off all round, steel in some."""
    small = Heap('concrete_rubble_small')
    crumbs(small, 1, 1, 15, 15, amount=.3, stones=46)
    chunk(small, (5.4, 1.2, 9.4), (6.4, 2.6, 5), 20, 9, 0, 1, sides=6)
    chunk(small, (10.6, 1.5, 6), (4.6, 2.8, 5), 70, -14, 8, 2, sides=5, bar=1)
    chunk(small, (11, .9, 11.4), (3.2, 1.8, 2.8), 10, 5, 20, 3, sides=5)
    chunk(small, (5.6, .8, 4.4), (3, 1.7, 2.6), 50, 12, -10, 4, sides=5)

    medium = Heap('concrete_rubble_medium')
    crumbs(medium, -.5, -.5, 16.5, 16.5, amount=.55, stones=60, seed=1)
    chunk(medium, (8.6, 2.0, 9.4), (11.4, 3.6, 9.4), 24, -11, 6, 1, sides=7, bar=2, on=lambda i: _moss_on(.24))
    chunk(medium, (5.6, 5.0, 7.4), (9.2, 2.6, 6.6), -28, 21, 13, 2, sides=6, bar=1)
    chunk(medium, (11.6, 4.8, 7.2), (6.2, 2.8, 5.8), 64, -19, -23, 3, sides=6, top='plaster')
    chunk(medium, (3.1, 1.5, 3.8), (5, 2.6, 4.4), 15, 14, 10, 4, sides=5)
    chunk(medium, (13, 1.3, 3.2), (4.2, 2.4, 3.6), 48, -8, 18, 5, sides=5)
    chunk(medium, (13.6, 1.1, 13.4), (3.6, 2, 3), 33, 10, 0, 6, sides=5)

    large = Heap('concrete_rubble_large')
    crumbs(large, -1.5, -1.5, 17.5, 17.5, amount=.75, stones=60, seed=2)
    chunk(large, (8, 3, 8.6), (14.4, 6, 12.4), 12, 7, -5, 1, sides=7, bar=2)
    chunk(large, (5.2, 7.6, 9.6), (10.8, 3, 9), -24, -22, 15, 2, sides=6, bar=2, on=lambda i: _moss_on(.3))
    chunk(large, (11.4, 8, 8), (8.4, 3.2, 8), 40, 26, -19, 3, sides=6, bar=1, top='plaster')
    chunk(large, (7.6, 11.2, 7.6), (8.2, 2.7, 6), 74, 31, 10, 4, sides=6)
    chunk(large, (2.8, 2, 2.8), (5.6, 3.6, 4.6), 20, 22, 12, 5, sides=5)
    chunk(large, (13.4, 2, 2.6), (5, 3.2, 4.4), 60, 14, -16, 6, sides=5)
    chunk(large, (14, 1.8, 13.6), (4.4, 3, 4.2), 25, -16, 6, 7, sides=5)
    k.states('concrete_rubble', {'size=medium': medium, 'size=small': small, 'size=large': large},
             shape={'size=small': [(3, 0, 3, 13, 2, 13)], 'size=medium': [(1, 0, 1, 15, 4, 15), (3, 4, 4, 14, 6, 11)], 'size=large': [(0, 0, 0, 16, 6, 16), (2, 6, 3, 14, 11, 13)]})


def _moss_on(amount: float, colour: Tone = CUSHION):
    """Moss on what of a lump faces up, in from an edge."""
    def on(p):
        if p.up < .5: return
        f = p.cloud(8, 'moss', octaves=4)
        q = np.quantile(f, 1 - amount)
        m = step(f, q, q + .05)
        p.lift(-np.clip(p.shift(m, .7, .9) - m, 0, 1) * .1)
        p.lay(colour, m * .92, np.clip(.45 + (p.cloud(2.4, 'pile', octaves=3) - .5) * .7, 0, 1))
    return on


@makes('rebar_burst')
def rebar_burst(k):
    """Steel that sticks out where concrete broke off: a ragged boss of it on the surface behind, two rows of rods and a tie, all bent."""
    s = Heap('rebar_burst', ground=False)
    r = np.random.default_rng(seed_of('burst'))
    # Lumps of what was left standing round the steel, half sunk in the surface: only what stands out of it is drawn.
    for i, (x, y, w, h, d) in enumerate(((8.6, 6.8, 8.8, 7.4, 1.6), (4.3, 5.6, 5.6, 6.4, .9), (12.3, 7.6, 5, 6.2, 1.0), (6.2, 11.2, 7.6, 5.4, 1.3))):
        with s.turned(('z', r.uniform(0, 90), (0, 0, 0)), ('x', r.uniform(-9, 9), (0, 0, 0)), ('y', r.uniform(-9, 9), (0, 0, 0)), move=(x, y, 16)):
            planes = [((r.normal(0, .1), r.normal(0, .1), -1), d), ((0, 0, 1), .4)]
            n = 5 + i % 2
            for j in range(n):
                a = 2 * math.pi * (j + r.uniform(-.3, .3)) / n
                planes.append(((math.cos(a), math.sin(a), -r.uniform(.5, 1.5)), math.hypot(w / 2 * math.cos(a), h / 2 * math.sin(a)) * r.uniform(.8, 1.0)))
            lump(s, planes, 'fracture', name=f'boss {i}', skip=(1,))

    def spall(p):
        """Round it the face of the concrete is off, chipped away in flat pieces: a sunken floor with a hard rim, dark under the upper lip, and cracks that run on."""
        c, u = p.w / 2, p.w / 34
        r_ = p.rng('rim')
        n = 11
        rim = [(c + u * q * math.cos(a), c + u * q * math.sin(a)) for a, q in ((6.283 * (i + r_.uniform(-.34, .34)) / n, (13.2, 15.6)[i % 2] + r_.uniform(-1.2, .7)) for i in range(n))]
        m = p.draw(lambda d, to: d.polygon([to(*q) for q in rim], fill=255))
        light, edge = facets(p, 8, 'spall')
        p.fill(Tone('#4e4c44', '#69665c', '#858176', '#a09c8f'), np.clip(.44 + light * .16 - edge * .08, 0, 1))
        p.lift(-np.clip(m - p.shift(m, .7, 1.2), 0, 1) * .11); p.lift(np.clip(m - p.shift(m, -.8, -1.0), 0, 1) * .1)
        p.lay(RUST, step(np.hypot(p.x - c, (p.y - c) * .8 - 1), 14 * u, 5 * u) * p.patches(.45, 7, 'rust', edge=.3) * .3, .5)
        cracks = np.zeros_like(p.x)
        for i in range(5):
            x, y = rim[(i * 3 + 1) % n]
            cracks = np.maximum(cracks, p.crack(x, y, 7 * u, math.degrees(math.atan2(y - c, x - c)), i, width=.6, wander=.35, fork=.05))
        p.lay('#4a483f', cracks * (1 - m))
        p.cut(1 - np.maximum(m, step(cracks, .3, .5)))
    s.quad([(16, 16, 15.9), (16, 0, 15.9), (0, 0, 15.9), (0, 16, 15.9)], 'growth', spall, shade=False, name='spall')
    for row, y in enumerate((5.0, 10.6)):
        for i in range(4):
            x = 3.2 + 3.2 * i + r.normal(0, .4)
            ln, side, sag = r.uniform(7.5, 15.4), r.normal(0, 2), r.normal(-1.4, 2.2)
            s.tube([(x, y, 15), (x + side * .15, y + sag * .1, 15 - ln * .4), (x + side * .6, y + sag * .5, 15 - ln * .75), (x + side * 1.5, y + sag * 1.6, 15 - ln)], .36, 'rebar', sides=3)
    s.tube([(2.2, 10.0, 11.0), (8, 10.4, 10.5), (14.6, 11.0, 11.6)], .26, 'rebar', sides=3, ends=False)      # what is left of the ties across them
    s.tube([(2.8, 3.4, 11.8), (3.2, 8, 11.2), (3.0, 12.8, 11.7)], .26, 'rebar', sides=3, ends=False)
    k.shape('rebar_burst', [])
    k.solid('rebar_burst', s)
    at_ = {'north': {}, 'east': {'y': 90}, 'south': {'y': 180}, 'west': {'y': 270}, 'up': {'x': 270}, 'down': {'x': 90}}
    k.raw_state('rebar_burst', {'variants': {f'facing={f}': {'model': f'{k.ns}:block/rebar_burst', **t} for f, t in at_.items()}})
    k.item('rebar_burst', s, 'rebar_burst')
    k.show('rebar_burst', ('rebar_burst[facing=north]', 0, 0, 0), ('weathered_concrete', 0, 0, 1)); k.show('rebar_burst up', ('rebar_burst[facing=up]', 0, 1, 0), ('weathered_concrete', 0, 0, 0))
    k.show('rebar_burst down', ('rebar_burst[facing=down]', 0, 0, 0), ('weathered_concrete', 0, 1, 0))


@makes('broken_slab')
def broken_slab(k):
    """A piece of floor that came down: one end on the ground, the other up on what lies under it, cracked through, its steel out all along the
    broken edge. North is where it touches the ground."""
    s = Heap('broken_slab')
    r = np.random.default_rng(seed_of('slab'))
    thick = 5.2

    def slab_paint(i):
        def top(p):
            x, z = p.at[..., 0], p.at[..., 2]
            f = p.cloud(14, 'wear', octaves=4)
            for a in (-9.6, 6.4):                                       # joints of the screed
                p.lift(-step(np.abs(x - a), .34, .1) * .14); p.lift(step(np.abs(x - a - .42), .3, .08) * .05)
            p.lift(-step(np.abs(z - 21), .34, .1) * .14)
            stain = step(np.hypot((x - 3) / 12, (z - 26) / 9) + (f - .5) * .8, 1, .7)
            p.lay(Tone('#4b4a40', '#66645a'), stain * .4, .5)
            # Moss keeps to the joints and to the low side, where the water stands, and creeps out from there.
            wet = f * .8 + step(np.minimum(np.minimum(np.abs(x + 9.6), np.abs(x - 6.4)), np.abs(z - 21)), 4.5, .3) * .34 + step(z, 13, 0) * .3
            q = np.quantile(wet, .84)
            m = step(wet, q, q + .05)
            p.lift(-np.clip(p.shift(m, .8, 1.1) - m, 0, 1) * .1)
            p.lay(CUSHION, m * .92, np.clip(.45 + (p.cloud(2.4, 'pile', octaves=3) - .5) * .7, 0, 1))
        def edge(p):                                                    # the steel's rust weeps down the broken face
            y = p.at[..., 1]
            xs = [4 + 8 * j + r.uniform(-2, 2) for j in range(int(p.w / 8) + 1)]
            p.lay(RUST, p.runs('steel', xs=[x for x in xs if x < p.w], top=p.h * .3, length=(4, 9), width=(1, 2.6)) * .5, .5)
            p.lift(-step(np.abs(y - .4), .35, .1) * .06)
        return top if i == 0 else None if i == 1 else edge

    def piece(outline, name, leans, mats=None):
        planes = [((0, 1, 0), thick / 2), ((0, -1, 0), thick / 2)]
        n = len(outline)
        for j in range(n):
            a, b = np.array(outline[j], float), np.array(outline[(j + 1) % n], float)
            e = b - a
            o = np.array((-e[1], e[0])) / np.linalg.norm(e)
            planes.append(((o[0], leans[j], o[1]), o @ a))
        lump(s, planes, lambda i: 'fallen' if i < 2 else 'fracture', slab_paint, name=name, rim=.09)
    # Built flat, its north edge at z = 0, then leaned up; the back third snapped off and hangs from the steel.
    with s.turned(('y', -4, (24, 0, 24)), ('x', -27, (0, 0, 0)), move=(0, 3.0, 5)):
        with s.turned(move=(24, 0, 0)):
            piece([(-19, 1.5), (-20.5, 14), (-17, 27), (-2, 30.5), (6.4, 28.8), (11.4, .15), (8, 0), (-8, -.6)], 'main', [.12, -.22, .3, -.35, 0, .1, .1, .2])
            piece([(9.42, 11.5), (19.8, 9.6), (19, 3), (11.4, .15)], 'front', [.12, -.2, .18, 0])
            for i in range(8):                                          # rods out of the upper edge
                x = -15.4 + 4.6 * i + r.normal(0, .5)
                z = 28.4 if abs(x) < 12 else 26.2
                a, b = r.normal(0, 2), r.uniform(-4.6, 1.8)
                s.tube([(x, .3, z - 1.4), (x + a * .3, .4 + b * .15, z + 2.6), (x + a, .3 + b * .6, z + r.uniform(4.6, 6.6)), (x + a * 2.1, .2 + b * 1.5, z + r.uniform(7, 9.6))], .34, 'rebar', sides=3)
            for x, z, w in ((8.2, 14, .7), (7, 21, .4), (14, 10.2, .5)):  # and across the crack
                s.tube([(x - 2.6, .6, z - w), (x + .4, .1, z), (x + 3, -.3, z + w)], .3, 'rebar', sides=3)
            with s.turned(('z', -5, (7, 0, 20)), ('x', 3, (0, 0, 12)), move=(.7, -.5, .7)):      # the corner that broke loose and sank
                piece([(10, 12), (7.2, 28.6), (17.5, 27.2), (20, 14), (19.9, 10.2)], 'corner', [.02, -.3, .26, -.2, -.1])
            for z in (9, 17.6): s.tube([(19, .4, z), (22.4, .7 + r.normal(0, .4), z + r.normal(0, .7)), (24 + r.random(), r.uniform(-2, 2.6), z + r.normal(0, 1.5))], .32, 'rebar', sides=3)
            s.tube([(-19, .4, 11), (-22, .2, 11.6), (-23.4, -1.8, 12.4)], .32, 'rebar', sides=3)
    # what it lies on
    chunk(s, (15, 5, 33), (18, 10, 13), 14, 6, -4, 'under', sides=7, bar=1)
    chunk(s, (33, 5.6, 35), (15, 11, 12), -22, -7, 5, 'under2', sides=7, bar=1)
    chunk(s, (26, 13.4, 38), (15, 4.4, 9), 12, -24, 12, 'up', sides=6, bar=2)
    chunk(s, (8, 2.2, 4.4), (8, 4, 6), 30, 10, 6, 'foot', sides=6)
    chunk(s, (36.5, 2, 4.2), (9, 3.6, 6), -18, 8, -9, 'foot2', sides=6)
    chunk(s, (43.4, 1.6, 21), (5.4, 3, 6), 40, -12, 8, 'side', sides=5)
    crumbs(s, 1, -.5, 47, 14, amount=.62, stones=110, seed='front', size=(.6, 2.2))
    crumbs(s, 2, 24, 46, 48, y=.16, amount=.72, stones=90, seed='back', size=(.6, 2.2))
    k.big('broken_slab', (3, 2, 3), s, shape=[(4, 0, 4, 44, 8, 16), (4, 4, 16, 44, 14, 26), (4, 0, 26, 44, 20, 36), (12, 0, 36, 40, 14, 44)])


def _kawara_tile(s: Solid, at, yaw, tilt, roll, size: float = 4.8, part: float = 1.0, both: bool = True, key=0) -> None:
    """A pan tile: a shallow trough with a roll along one side, as thick as a finger; {@code part}: how much of its length is left."""
    line = [(-.5, .13), (-.3, .01), (.08, .02), (.34, .24), (.5, .1)]
    long = size * 1.05 * part
    r = np.random.default_rng(seed_of(s.name, 'tile', key))
    cut_ = [0 if part == 1 else r.uniform(-.12, .12) * size for _ in line]
    with s.turned(('y', yaw, (0, 0, 0)), ('x', tilt, (0, 0, 0)), ('z', roll, (0, 0, 0)), move=at):
        for i in range(len(line) - 1):
            (x0, y0), (x1, y1) = line[i], line[i + 1]
            x0, y0, x1, y1 = x0 * size, y0 * size, x1 * size, y1 * size
            z0, z1 = -long / 2, long / 2
            lit = lambda p, i=i: p.lift((-.03, .0, .03, -.05)[i])
            s.quad([(x0, y0, z0 + cut_[i]), (x0, y0, z1), (x1, y1, z1), (x1, y1, z0 + cut_[i + 1])], 'kawara', lit, both=both, name=f'tile {key} {i}')
            s.quad([(x0, y0, z1), (x0, y0 - .42, z1), (x1, y1 - .42, z1), (x1, y1, z1)], 'kawara', name=f'tile end {key} {i}')


def plank(s: Solid, a, b, wide: float, thick: float, twist: float = 0, m: str = 'greywood', ends=(None, None), key=0, on=None) -> None:
    """A board from one point to another; {@code ends}: how far each has splintered to a point (None: sawn off), above 0 at its left, below at its right."""
    a, b = np.array(a, float), np.array(b, float)
    x = (b - a) / np.linalg.norm(b - a)
    z = np.cross(x, (0, 1, 0)) if abs(x[1]) < .98 else np.array((0, 0, 1.0))
    z = z / np.linalg.norm(z)
    y = np.cross(z, x)
    c, d = math.cos(math.radians(twist)), math.sin(math.radians(twist))
    y, z = y * c + z * d, z * c - y * d
    m0, t0 = s.stack[-1]
    s.stack.append((m0 @ np.stack([x, y, z], 1), m0 @ a + t0))
    try:
        ln = float(np.linalg.norm(b - a))
        w, h = wide / 2, thick / 2
        planes = [((0, 1, 0), h), ((0, -1, 0), h), ((0, 0, 1), w), ((0, 0, -1), w)]
        broken = set()
        for way, e in ((-1, ends[0]), (1, ends[1])):
            at_ = ln if way > 0 else 0
            if e is None: planes.append(((way, 0, 0), at_ * way))
            else:                                                       # two slanting breaks that meet off the middle
                tip = e / abs(e) * w * .35
                for side in (1, -1):
                    run = abs(e) * (1.0 if side * e < 0 else .45)
                    n = np.array((w - side * tip, 0, side * run)); n[0] *= way
                    broken.add(len(planes))
                    planes.append((n, float(n @ np.array((at_, 0, tip)))))
        lump(s, planes, lambda i: 'splinter' if i in broken else m, on, name=f'plank {key}', rim=.06)
    finally:
        s.stack.pop()


@makes('roof_debris')
def roof_debris(k):
    """A bit of tiled roof that slid off: pan tiles whole and broken, still half in their rows on a torn length of batten and board, clay among them."""
    s = Heap('roof_debris')
    crumbs(s, -.5, -.5, 16.5, 16.5, amount=.5, stones=56, seed='clay', tn=Tone('#3d372f', '#564d40', '#736856', '#8d816c', '#a39882'), size=(.5, 1.5))
    # the boards they lay on, still nailed together
    with s.turned(('y', 14, (8, 0, 8)), ('x', -9, (8, 0, 14)), move=(0, .7, 0)):
        for i, (x0, x1, e0, e1) in enumerate(((1.2, 14.6, 1.8, None), (.4, 13, None, -2.6), (2.6, 15, -2.2, 1.6))):
            plank(s, (x0, .5, 6.2 + 3.1 * i), (x1, .5, 6.2 + 3.1 * i), 2.9, .7, 0, 'redwood', (e0, e1), f'board {i}')
        for x in (4.4, 11): plank(s, (x, 1.25, 4.2), (x + .3, 1.25, 15), 1.3, .8, 0, 'greywood', (1.4 if x > 9 else None, None), f'batten {x}')
        for i, (x, z, y, t) in enumerate(((4.0, 12.7, 2.3, 7), (8.5, 12.9, 2.3, 7), (12.8, 12.5, 2.4, 8), (4.4, 9.1, 2.7, 9), (8.8, 9.2, 2.8, 8))):
            _kawara_tile(s, (x, y, z), 180 + (3, -2, 6, -5, 9)[i], t, 0, both=False, key=i)
    for i, (x, y, z, yaw, tilt, roll, part) in enumerate(((3.4, 1.7, 3.4, 40, -24, 10, 1), (8.4, 1.0, 2.8, -65, 4, 4, .6), (12.6, 1.9, 4.6, 110, 30, -12, 1), (13.4, .6, 1.8, 20, 2, 0, .45), (12.2, 4.7, 9.4, 150, 24, 18, .7))):
        _kawara_tile(s, (x, y, z), yaw, tilt, roll, part=part, key=10 + i)
    k.prop('roof_debris', s, shape=[(1, 0, 1, 15, 3, 15)])


@makes('wood_debris')
def wood_debris(k):
    """What a wooden house leaves: beams and boards that broke and fell across each other, a corner of a lattice screen, nails."""
    s = Heap('wood_debris')
    crumbs(s, .5, .5, 15.5, 15.5, amount=.36, stones=50, seed='chips', tn=Tone('#3b3225', '#564936', '#74644b', '#92805f', '#a99875'), size=(.4, 1.3))
    nails = lambda at_: (lambda i: (lambda p: [p.lay(RUST, step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - z), .7, .35) * .8, .2) for x, z in at_]) if i == 0 else None)
    plank(s, (.2, 1.4, 11.6), (15.8, 2.0, 7.4), 2.7, 2.7, 6, 'redwood', (2.6, None), 'beam')
    plank(s, (2.6, .9, 2.4), (12.6, 1.0, 14.6), 3.4, .8, 0, 'greywood', (None, 2.4), 'low', on=nails([(1.2, -.8), (1.2, .8)]))
    plank(s, (13.8, .5, 2.2), (4.6, 4.2, 10.4), 3.2, .8, 10, 'greywood', (-2.8, None), 'across', on=nails([(8, -.8), (8, .9)]))
    plank(s, (1.6, 4.2, 4.6), (14.8, 3.6, 12), 2.6, .7, -8, 'redwood', (2.2, -3), 'over')
    plank(s, (9, 3.6, 13.6), (3.4, 9.6, 6.2), 2.2, .8, 24, 'greywood', (None, 3.2), 'up')
    plank(s, (15, .4, 13), (9.6, .5, 15.4), 2, .7, 0, 'greywood', (1.4, -1.8), 'short')
    # a corner of a paper screen: a frame, its bars, a rag of paper
    with s.turned(('x', -62, (9, 0, 3)), ('y', -24, (9, 0, 3)), move=(.6, .5, .2)):
        for a, b, w, h in (((5, 0, 3), (14.4, 0, 3), .8, .7), ((5, 0, 3.2), (5, 0, 12), .8, .58)): plank(s, a, b, w, h, 0, 'redwood', (None, 1.0), f'frame {a}{b}')
        for i in range(2): plank(s, (8 + 2.9 * i, .02, 3.2), (8 + 2.9 * i, .02, 10.6 - 2.2 * i), .4, .46, 0, 'redwood', (None, .5), f'bar {i}')
        for i in range(2): plank(s, (5.2, .02, 6 + 2.7 * i), (12.4 - 1.8 * i, .02, 6 + 2.7 * i), .4, .34, 0, 'redwood', (None, .5), f'rung {i}')
        def paper(p):
            f = p.cloud(7, 'torn', octaves=4)
            p.fill(Tone('#8f8770', '#a69e87', '#bab39d', '#cbc5b2'), np.clip(.6 + (f - .5) * .7, 0, 1))
            p.lift(-p.shift(step(f, .5, .54), .6, .8) * .03)
            p.lay('#7d6c4c', p.patches(.3, 9, 'damp', edge=.4) * .35)
            p.cut(step(f * .8 + p.x / p.w * .45 + p.y / p.h * .4, .72, .75))
        s.quad([(5.45, -.26, 3.45), (5.45, -.26, 9.4), (12, -.26, 9.4), (12, -.26, 3.45)], 'growth', paper, both=True, shade=False, name='paper')
    k.prop('wood_debris', s, shape=[(1, 0, 2, 15, 4, 14)])


# --- Marks on floors and walls -----------------------------------------------------------------------------------------


class Soft:
    """A picture whose half-clear parts stay so."""

    def __init__(self, p: Paint):
        self.p = p

    def image(self, **kw):
        return self.p.image(**{**kw, 'hard': False})


FLAT = {                                                                # where a mark lies: just off the floor, the wall behind (south), the ceiling
    'floor': ([0, .2, 0], [16, .2, 16], 'up'), 'wall': ([0, 0, 15.8], [16, 16, 15.8], 'north'), 'ceiling': ([0, 15.8, 0], [16, 15.8, 16], 'down')}


def mark(k, name: str, texture: str, on: str, joined: bool = False, turn: int = 0, see: bool = True, big: tuple[int, int] = (1, 1)) -> str:
    """The model of a mark: one face, seen from the room only. {@code joined}: its texture is a set of 4 by 4 pictures picked by which neighbours
    are the same. {@code big}: how many blocks wide and high it is, its own in the middle."""
    lo, hi, face = FLAT[on]
    if big != (1, 1):
        out = [(big[0] - 1) * 8, *((big[1] - 1) * 8 * q for q in ((1, 0) if on == 'wall' else (0, 1)))]
        lo, hi = [a - o for a, o in zip(lo, out)], [b + o for b, o in zip(hi, out)]
    m = {'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent' if see else 'minecraft:cutout', 'textures': {'particle': f'{k.ns}:block/{texture}', 'd': f'{k.ns}:block/{texture}'},
         'elements': [{'from': lo, 'to': hi, 'faces': {face: {'uv': [0, 0, 16, 16], 'texture': '#d', **({'rotation': turn} if turn else {})}}}]}
    if joined: m = {'loader': 'apoc_fx:kit', **m, 'sheets': {'d': 'joined'}}
    if big != (1, 1): m = {'parent': m['parent'], 'ambientocclusion': False, **m}       # corner shade is reckoned within the block, and turns black outside it
    k.json(f'models/block/{name}.json', m)
    return name


def surface(k, id: str, looks: dict[str, list[str]], joined: bool = False, places=('floor', 'wall', 'ceiling'), see: bool = True, read: bool = False, big: tuple[int, int] = (1, 1)) -> None:
    """A mark's models and states for each place it can be on. {@code looks}: its textures by state, several to pick from at random.
    {@code read}: it has a right way up; from a floor or a ceiling it is read from the side it faces."""
    out = {}
    for key, textures in looks.items():
        for place in places:
            names = [mark(k, t if len(places) == 1 else f'{t}_{place}', t, place, joined, 180 if read and place != 'wall' else 0, see, big) for t in textures]
            for f, y in FACINGS.items():
                state = ','.join(sorted(([f'face={place}'] if len(places) > 1 else []) + [f'facing={f}'] + ([key] if key else [])))
                v = [{'model': f'{k.ns}:block/{n}', **({'y': y} if y else {})} for n in names]
                out[state] = v if len(v) > 1 else v[0]
    k.raw_state(id, {'variants': out})


def blank(*key, w: float = 1, h: float = 1, colour='#5f6159') -> Paint:
    """A clear sheet to paint a mark on, of one colour under its clear parts."""
    p = Paint(w, h, *key, wrap=False).fill(colour)
    p.alpha[:] = 0
    return p


def over(p: Paint, tn, mask, t=.5) -> None:
    """Colour laid on a clear sheet: it is there as far as the mask says."""
    m = np.clip(np.broadcast_to(mask, p.alpha.shape), 0, 1)
    a = m + p.alpha * (1 - m)
    c = tn(np.broadcast_to(t, p.alpha.shape)) if isinstance(tn, Tone) else to_lab(np.array([[int(tn[i:i + 2], 16) / 255 for i in (1, 3, 5)]]))[0]
    w = (m / np.maximum(a, 1e-6))[..., None]
    p.lab, p.alpha = p.lab * (1 - w) + c * w, a


def joint_set(id: str, fn, *key) -> Paint:
    """The 4 by 4 pictures of a mark that goes on in its neighbours: {@code fn(paint, up, right, down, left)} paints one."""
    out = blank(id, 'set', w=4, h=4)
    for n in range(16):
        p = blank(id, n, *key)
        fn(p, *(bool(n & b) for b in (1, 2, 4, 8)))
        y, x = n // 4 * 32 * SS, n % 4 * 32 * SS
        out.lab[y:y + p.H, x:x + p.W], out.alpha[y:y + p.H, x:x + p.W] = p.lab, p.alpha
    return out


@makes('bullet_holes')
def bullet_holes(k):
    """Where rounds struck: a small deep hole, and round it the coat broken off in a few flat chips down to the pale stuff beneath; no two alike."""
    looks = []
    for n in range(6):
        p = blank('bullet_holes', n, colour='#8b887b')
        r = p.rng('at')
        count = (3, 5, 2, 4, 6, 1)[n]
        at_ = []
        while len(at_) < count:                                         # a burst climbs to one side
            i = len(at_)
            x, y = (r.uniform(5, 27), r.uniform(5, 27)) if n in (0, 2, 5) else (6 + 20 * (i + .5) / count + r.normal(0, 3), 24 - 15 * (i + .5) / count + r.normal(0, 3.4))
            if 4.6 < x < 27.4 and 4.6 < y < 27.4 and all(math.hypot(x - a, y - b) > 6 for a, b in at_): at_.append((x, y))
        for i, (x, y) in enumerate(at_):
            large = n == 5 or r.random() < .5
            big = (5.2 if n == 5 else 4.2 if large else 2.3) * r.uniform(.85, 1.15)
            ox, oy = x + big * r.uniform(-.24, .24), y + big * r.uniform(-.1, .34)      # more of the coat comes away below than above
            corners = [(6.283 * (j + r.uniform(-.34, .34)) / 6, big * r.uniform(.6, 1.2)) for j in range(6)]
            spall = p.draw(lambda d, to: d.polygon([to(ox + q * math.cos(a), oy + q * .86 * math.sin(a)) for a, q in corners], fill=255))
            over(p, '#a29e90', step(np.hypot(p.x - x, (p.y - y - big * .8) * .55), big * 1.5, big * .3) * step(p.y, y - big * .4, y + big * .6) * .22)      # dust that ran down under it
            if i % 2 == 0:
                a = r.random() * 360
                c = p.crack(x + big * .8 * math.cos(math.radians(a)), y + big * .8 * math.sin(math.radians(a)), big * r.uniform(1.0, 2.2), a, i, width=.42, wander=.35, fork=.0)
                over(p, '#55534a', c * .55)
            ang = np.arctan2(p.y - y, p.x - x)
            chip = np.floor((ang + 3.1416) / 1.35 + r.random())          # the chips it broke off in, each a little deeper or less deep
            level = np.array([r.uniform(-.13, .13) for _ in range(7)])[np.clip(chip, 0, 6).astype(int)]
            over(p, Tone('#7d776a', '#9a9486', '#b3ad9e', '#c8c2b2'), spall * .8, np.clip(.5 + level + (np.hypot(p.x - x, p.y - y) / big - .6) * .3, 0, 1))
            over(p, '#504e46', np.clip(spall - p.shift(spall, .5, .8), 0, 1) * .42)                    # the upper lip throws a shade
            over(p, '#cfc9ba', np.clip(spall - p.shift(spall, -.6, -.7), 0, 1) * .3)                     # and the lower one is lit
            hole = p.disc(x + .1, y - .05, 1.05 if n != 5 else 1.5, .5)
            over(p, '#4b4942', p.disc(x, y, 1.9 if n != 5 else 2.4, .9) * .5)
            over(p, Tone('#191918', '#2a2927', '#403e38'), hole, np.clip((p.y - y) / big + .35, 0, 1))
        k.picture(f'textures/block/bullet_holes_{n}.png', Soft(p))
        looks.append(f'bullet_holes_{n}')
    surface(k, 'bullet_holes', {'': looks})
    k.flat_item('bullet_holes', 'block/bullet_holes_1')
    k.show('bullet_holes', *[('bullet_holes[face=wall,facing=north]', x, y, 0) for x in range(2) for y in range(2)], *[('town_plaster_white', x, y, 1) for x in range(2) for y in range(2)])


@makes('surface_cracks')
def surface_cracks(k):
    """A crack in a wall or a floor: one main line that finds its way in short straight runs, finer ones that leave it, here and there a flake of the
    coat gone where they meet. Where the next block has it too it runs on into that one, up and down as the main line, sideways as a finer one."""
    looks = []
    CROSS = {'up': (17, -.5), 'right': (32.5, 11), 'down': (17, 32.5), 'left': (-.5, 11)}      # where it goes over into its neighbours: the same on both sides
    for v in range(4):
        def one(p, up, right, down, left, v=v, bold=1.0):
            r = np.random.default_rng(seed_of('cracks', v, 2))
            lines = []

            def walk(a, b, w0, w1, key, bend=.2):
                """From a to b, bent halfway, and each half bent again: straight runs that meet at an angle."""
                rr = np.random.default_rng(seed_of('walk', v, key))
                pts = [np.array(a, float), np.array(b, float)]
                for j in range(3):
                    new = [pts[0]]
                    for q, s_ in zip(pts, pts[1:]):
                        d = s_ - q
                        new += [q + d * rr.uniform(.35, .65) + np.array((-d[1], d[0])) * rr.uniform(-1, 1) * bend * (1.0, .85, .6)[j], s_]
                    pts = new
                n = len(pts) - 1
                for i in range(n): lines.append((tuple(pts[i]), tuple(pts[i + 1]), (w0 + (w1 - w0) * i / n) * (.8 + .4 * rr.random()) * bold))
                return pts
            on = [n for n, o in (('up', up), ('down', down), ('left', left), ('right', right)) if o]
            sides = [n for n in on if n in ('left', 'right')] if up or down else []      # these branch off and die before the border: else a patch of cracks would be a net
            on = [n for n in on if n not in sides]
            wide = {'up': .8, 'down': .8, 'left': .55, 'right': .55}
            loose = [(20 + r.uniform(-3, 5), 2 + r.uniform(0, 3)), (11 + r.uniform(-5, 3), 29 - r.uniform(0, 3))]
            if v % 2: loose = [(32 - x, y) for x, y in loose]
            if len(on) >= 2: a, b, w0, w1 = CROSS[on[0]], CROSS[on[1]], wide[on[0]], wide[on[1]]
            elif on:
                far = min(loose, key=lambda q: -math.dist(q, CROSS[on[0]]))
                a, b, w0, w1 = CROSS[on[0]], (far[0] * .85 + 2.4, far[1] * .85 + 2.4), wide[on[0]], .35
            else: a, b, w0, w1 = *loose, .4, .4
            main = walk(a, b, w0, w1, ('main', *on[:2]), .26 if len(on) != 1 else .2)
            if not on: lines[:] = [(q, s_, w + .5 * math.sin(math.pi * i / len(lines))) for i, (q, s_, w) in enumerate(lines)]
            for j, n in enumerate(sides):
                q, f_ = main[(2, 5)[j]], r.uniform(.6, .98)
                walk(q, (q[0] + (CROSS[n][0] - q[0]) * f_, q[1] + (CROSS[n][1] + r.uniform(-7, 9) - q[1]) * f_), .6, .28, ('side', n), .22)
            for j in range(1 if sides else 2):                           # finer ones that leave it
                i = int(r.integers(2, len(main) - 2))
                way = main[i + 1] - main[i - 1]
                a_ = math.atan2(way[1], way[0]) + (-1, 1)[(j + v) % 2] * r.uniform(.5, 1.2)
                ln = r.uniform(7, 14)
                end = (min(30, max(2, main[i][0] + math.cos(a_) * ln)), min(30, max(2, main[i][1] + math.sin(a_) * ln)))
                walk(main[i], end, .45, .28, ('twig', j), .16)
            at_node = main[len(main) // 2]
            if v in (1, 2):                                              # a flake is gone where the lines meet
                n, q = 6, r.uniform(2.6, 3.8)
                flake = p.draw(lambda d, to: d.polygon([to(at_node[0] + q * r.uniform(.7, 1.2) * math.cos(6.283 * (i + r.uniform(-.2, .2)) / n), at_node[1] + q * r.uniform(.6, 1.1) * math.sin(6.283 * (i + r.uniform(-.2, .2)) / n)) for i in range(n)], fill=255))
                over(p, Tone('#756e60', '#938b7b', '#ada594'), flake * .85, np.clip(.55 + (p.cloud(3, 'flake', octaves=2) - .5) * .6, 0, 1))
                over(p, '#46443c', np.clip(flake - p.shift(flake, .8, 1.1), 0, 1) * .75); over(p, '#cdc8ba', np.clip(flake - p.shift(flake, -.6, -.8), 0, 1) * .45)
            m = np.zeros_like(p.x)
            for w in sorted({round(w * SS) for *_, w in lines}):
                m = np.maximum(m, p.draw(lambda d, to: [d.line([to(*q), to(*s_)], fill=255, width=max(2, w), joint='curve') for q, s_, w_ in lines if round(w_ * SS) == w], .08))
            over(p, '#6d6a5e', step(p.draw(lambda d, to: [d.line([to(*q), to(*s_)], fill=255, width=12) for q, s_, _ in lines], 1.3), .15, .9) * .15)      # damp along it
            over(p, '#c0bbad', np.clip(p.shift(m, .75, .9) - m, 0, 1) * .34)      # its lower lip catches the light
            over(p, Tone('#3a372f', '#504b41'), np.clip(m, 0, min(.96, .72 * bold)), .4 / bold)
        k.picture(f'textures/block/surface_cracks_{v}.png', Soft(joint_set(f'surface_cracks_{v}', one)))
        looks.append(f'surface_cracks_{v}')
    surface(k, 'surface_cracks', {'': looks}, joined=True)
    p = blank('surface_cracks', 'icon')
    one(p, True, False, True, True, v=1, bold=1.9)                      # in a slot it has to be read against grey
    k.picture('textures/item/surface_cracks.png', Soft(p)); k.flat_item('surface_cracks', 'item/surface_cracks')
    k.show('surface_cracks', *[('surface_cracks[face=wall,facing=north]', x, y, 0) for x, y in ((0, 0), (1, 0), (1, 1), (2, 1), (2, 2))], *[('town_plaster_ochre', x, y, 1) for x in range(3) for y in range(3)])


@makes('ash_scorch_decal')
def ash_scorch_decal(k):
    """Where something burned: soot that is black in the middle and brown and thin at its rim, licked outwards, grey ash and a few charred sticks on it.
    Each block has a round of it; thin sheets over the borders, and over the corner where four meet, make one patch of several."""
    SOOT, ASH = Tone('#191817', '#262422', '#38342f', '#50463b'), Tone('#5f5c56', '#807c75', '#9d9990')

    def soot(p, key, rx, ry, much=1.0):
        x, y = p.x / p.w * 2 - 1, p.y / p.h * 2 - 1
        a, d = np.arctan2(y, x), np.hypot(x / rx, y / ry)
        r = p.rng('licks', key)
        licks = sum(r.uniform(.02, .07) * np.sin(a * f + r.random() * 6.283) for f in (2, 3, 5))      # tongues of it
        f = 1 - d + licks + (p.cloud(9, 'edge', key, octaves=5, rough=.62) - .5) * .56
        over(p, Tone('#3f362c', '#54493c', '#6a5d4d'), step(f, -.02, .4) * .4 * much, .4)
        over(p, SOOT, step(f, .06, .46) * .9 * much, np.clip(.72 - f * .7 + (p.cloud(4, 'soot', key, octaves=3) - .5) * .4, 0, 1))
        return f
    for v in range(2):
        s = Thin(f'ash_scorch_decal_{v}', see=True)

        def core(p, v=v):
            f = soot(p, v, .9, .87)
            grey = step(p.cloud(9, 'ash', octaves=5, rough=.66) + (f - .7) * .2, .56, .78) * step(f, .35, .6)
            over(p, ASH, grey * .5, np.clip(.2 + p.cloud(2, 'flake', octaves=2) * .7, 0, 1))
            r = p.rng('char')
            for i in range(6):                                           # charred sticks, cracked across, pale along the upper edge
                a, b, w, t_ = 16 + r.normal(0, 5), 16 + r.normal(0, 5), r.uniform(1.6, 3.6), r.random() * 3.1
                c, s_ = math.cos(t_), math.sin(t_)
                quad = [(a + c * w * i_ - s_ * .7 * j, b + s_ * w * i_ + c * .7 * j) for i_, j in ((-1, -1), (1, -.7), (1, .8), (-1, 1))]
                m = p.draw(lambda dr, to: dr.polygon([to(*q) for q in quad], fill=255))
                over(p, '#0d0d0d', np.clip(p.shift(m, .5, .8), 0, 1) * .6); over(p, Tone('#1f1d1b', '#312e2a', '#46423c'), m, .4 + r.normal(0, .2))
                over(p, '#6a665e', np.clip(m - p.shift(m, .4, .5), 0, 1) * .6)
        s.quad(flat(0, 0, 16, 16, .1), 'growth', soft(core), shade=False, name='core')
        with s.only(east=True): s.quad(flat(9, .8, 23, 15.2, .16), 'growth', soft(lambda p, v=v: soot(p, ('e', v), .98, .94)), shade=False, name='east')
        with s.only(south=True): s.quad(flat(.8, 9, 15.2, 23, .22), 'growth', soft(lambda p, v=v: soot(p, ('s', v), .94, .98)), shade=False, name='south')
        with s.only(east=True, south=True): s.quad(flat(10, 10, 22, 22, .28), 'growth', soft(lambda p, v=v: soot(p, ('c', v), .98, .98)), shade=False, name='corner')
        k.solid(f'ash_scorch_decal_{v}', s)
    k.state('ash_scorch_decal', {'': [f'ash_scorch_decal_{v}' for v in range(2)]})
    p = blank('ash_scorch_decal', 'icon')
    core(p)
    k.picture('textures/item/ash_scorch_decal.png', Soft(p)); k.flat_item('ash_scorch_decal', 'item/ash_scorch_decal')
    k.show('ash_scorch_decal', *[('ash_scorch_decal[facing=north]', x, 0, z) for x, z in ((0, 0), (1, 0), (0, 1), (1, 1), (3, 1))], *[('weathered_concrete', x, -1, z) for x in range(4) for z in range(2)])


def _tile(p: Paint, cell: float, key, **kw) -> np.ndarray:
    """Noise that wraps round the block and is the same in each picture of a set."""
    return noise(p.H, p.W, cell * SS, *key, **kw)


INK = {'white': Tone('#7e7f76', '#a3a398', '#c0bfb2', '#d3d1c4'), 'yellow': Tone('#75633a', '#94804c', '#ad9760', '#c1ac79')}


def _worn_paint(p: Paint, shape: np.ndarray, colour: str, seed, worn: float = .34) -> None:
    """Paint on a floor: rubbed off in patches where wheels and boots went, chipped at its edge, crazed; dirt has got into what is left."""
    f = p.cloud(9, 'rub', seed, octaves=5, rough=.62)
    fine_ = p.cloud(2.4, 'chip', seed, octaves=3)
    edge = np.clip(1 - np.asarray(Image.fromarray((shape * 255).astype('uint8')).resize((p.w, p.h), Image.BOX).resize((p.W, p.H), Image.BICUBIC), float) / 255, 0, 1)
    k = f * .72 + fine_ * .28 + edge * .12
    q = np.quantile(k, 1 - worn)
    left = shape * (1 - step(k, q - .05, q + .12) * .93)
    for i in range(3):                                                  # tyre and drag marks
        r = p.rng('drag', seed, i)
        a = r.uniform(-.25, .25) + (0 if i % 2 else 1.57)
        line = np.abs((p.x - r.uniform(4, 28)) * math.cos(a + 1.57) + (p.y - r.uniform(4, 28)) * math.sin(a + 1.57))
        left = left * (1 - step(line, 1.6, .3) * .4 * step(fine_, .35, .6))
    over(p, INK[colour], left * .9, np.clip(.62 + (p.cloud(12, 'dirt', seed, octaves=3) - .5) * .5 - (fine_ - .5) * .22, 0, 1))


def _shape(p: Paint, *polys, holes=()) -> np.ndarray:
    m = p.draw(lambda d, at: [d.polygon([at(*c) for c in q], fill=255) for q in polys])
    if holes: m = m * (1 - p.draw(lambda d, at: [d.polygon([at(*c) for c in q], fill=255) for q in holes]))
    return m


def _stroke(p: Paint, pts, width: float) -> np.ndarray:
    def fn(d, at):
        d.line([at(*c) for c in pts], fill=255, width=round(width * SS), joint='curve')
    return p.draw(fn)


@makes('stencil_decal')
def stencil_decal(k):
    """Marks sprayed through a stencil on the floor of a yard, a hall, a car park: 0 arrow, 1 arrow to the right, 2 to 5 the figures 1 to 4, 6 hatching
    (goes on in its neighbours), 7 the corner of a bay, 8 people walk here, 9 mind the overhead load. On a floor it is read from the side it faces."""
    bar = lambda x, y, w, h: [(x, y), (x + w, y), (x + w, y + h), (x, y + h)]

    def figure(ch):
        def fn(p):
            q = blank('figure', ch)
            text(q, ch, 16, 1.2, 33, 'white', anchor='middle', worn=0)
            g = blank('figure', ch)
            before = g.lab.copy()
            text(g, ch, 16, 1.2, 33, 'white', anchor='middle', worn=0, t=1.0)
            m = np.clip(np.abs(g.lab[..., 0] - before[..., 0]) / .25, 0, 1)
            return m * (1 - (p.box(-2, 15.6, 34, 17.2, .1) if ch in '14' else p.box(15.1, -2, 16.9, 40, .1)))      # the bridge that held the stencil together
        return fn
    man = lambda p: np.clip(p.disc(17, 5.4, 2.7, .3) + _stroke(p, [(16.6, 10), (15.4, 18.4)], 4.6) + _stroke(p, [(15.8, 18), (18.6, 23), (19.4, 29.6)], 2.7) + _stroke(p, [(15, 18), (13.2, 23.6), (9.4, 28.6)], 2.7)
                            + _stroke(p, [(16.6, 10.2), (21, 14), (23.4, 17.8)], 2.1) + _stroke(p, [(15.4, 10.6), (11.4, 13.4), (10.2, 18)], 2.1), 0, 1)
    looks = {
        0: ('white', lambda p: _shape(p, [(16, 1.6), (25, 13), (19.2, 13), (19.2, 30.4), (12.8, 30.4), (12.8, 13), (7, 13)])),
        1: ('white', lambda p: np.maximum(_stroke(p, [(10, 30.4), (10, 19), (11.4, 14.6), (15, 12.6), (19, 12.4)], 6), _shape(p, [(18.4, 3.4), (30, 12.4), (18.4, 21.4)]))),
        2: ('white', figure('1')), 3: ('white', figure('2')), 4: ('white', figure('3')), 5: ('white', figure('4')),
        6: ('yellow', lambda p: step(np.abs((p.x + p.y) % 16 - 8), 3.4, 3.1)),
        7: ('yellow', lambda p: _shape(p, bar(2, 2, 4.4, 28), bar(2, 2, 28, 4.4))),
        8: ('white', man),
        9: ('yellow', lambda p: np.clip(_shape(p, [(16, 2.6), (30.4, 28.6), (1.6, 28.6)], holes=[[(16, 8), (25.8, 25.8), (6.2, 25.8)]])
                                        + _shape(p, [(16.6, 10.4), (12.4, 18.2), (15.4, 18.2), (13.6, 24.6), (19.4, 16.2), (16.4, 16.2), (18.4, 10.4)]), 0, 1)),
    }
    for n, (colour, fn) in looks.items():
        p = blank('stencil', n, colour='#b0afa2' if colour == 'white' else '#a88e50')
        p.wrap = n == 6
        _worn_paint(p, fn(p), colour, n, worn=.3)
        k.picture(f'textures/block/stencil_decal_{n}.png', Soft(p))
    surface(k, 'stencil_decal', {f'kind={n}': [f'stencil_decal_{n}'] for n in looks}, read=True)
    k.flat_item('stencil_decal', 'block/stencil_decal_0')
    k.show('stencil_decal', *[(f'stencil_decal[face=floor,facing=north,kind={n}]', 4 - n % 5, 0, n // 5) for n in range(10)], *[('road_patched', x, -1, z) for x in range(5) for z in range(2)])


@makes('wall_number')
def wall_number(k):
    """A block's number on the gable end of a housing estate, as tall as a storey: one coat of blue put on with a roller, fifty years of rain since. It is two
    blocks wide and three high, and hangs from the block in its middle."""
    blue = Tone('#2f3b46', '#445763', '#5e727d', '#82939a')
    for n in range(1, 10):
        p = blank('wall number', n, w=2, h=3, colour='#4b6072')
        im = glyph(str(n))
        im = im.crop(im.getbbox())
        h = 82
        w = min(52, h * im.width / im.height * 1.06)
        m = Image.new('L', (p.W, p.H), 0)
        im = im.resize((round(w * SS), round(h * SS)), Image.LANCZOS).filter(ImageFilter.GaussianBlur(2.2 * SS))      # a roller has no sharp corners
        m.paste(im, (round((p.w - w) / 2 * SS), round((p.h - h) / 2 * SS)))
        m = step(np.asarray(m, float) / 255 + (p.cloud(3, 'edge', n, octaves=3) - .5) * .12, .46, .54)
        wash = p.cloud(5, 'wash', n, octaves=4, stretch=5)            # rain takes it off in streaks, damp in patches, and at the edges it was thin
        inner = np.asarray(Image.fromarray((m * 255).astype('uint8')).filter(ImageFilter.GaussianBlur(3 * SS)), float) / 255
        f = p.cloud(17, 'patch', n, octaves=5, rough=.62) * .55 + wash * .30 + p.cloud(3, 'chip', n, octaves=3) * .25 - inner * .16
        q = np.quantile(f[m > .5], .84)
        gone_ = step(f, q - .015, q + .015)
        thin = step(f, q - .16, q) * .35
        coat = m * (1 - gone_ * .78) * (1 - thin) * (.86 + (p.cloud(26, 'coat', n, octaves=2) - .5) * .25)
        over(p, blue, np.clip(coat, 0, .94), np.clip(.40 + (p.cloud(12, 'tone', n, octaves=4) - .5) * .7 + step(p.y, 60, 0) * .16 + thin * .5, 0, 1))
        r = p.rng('runs', n)                                            # some of it has run down the wall
        for x in np.arange(6, 58, 2.6):
            x, long, wide = x + r.random() * 2, 3 + 15 * r.random() ** 2, .7 + .9 * r.random()
            if r.random() < .45: continue
            fall = np.maximum.reduce([p.shift(m, 0, long * i / 5) * (1 - i / 7) for i in range(1, 6)])
            over(p, blue, fall * (1 - m) * step(np.abs(p.x - x), wide, wide - .5) * .42, .55)
        k.picture(f'textures/block/wall_number_{n}.png', Soft(p))
    surface(k, 'wall_number', {f'number={n}': [f'wall_number_{n}'] for n in range(1, 10)}, read=True, big=(2, 3))
    k.flat_item('wall_number', 'block/wall_number_1')
    k.show('wall_number', *[(f'wall_number[face=wall,facing=north,number={n}]', 14 - n * 2 % 10 * 2 % 20, 0, 0) for n in (1, 2, 3)])


@makes('rust_stain_decal')
def rust_stain_decal(k):
    """Rust that has run: down a wall from something that bled there, on through as many blocks as have it; a ring and a pool on a floor; round a drip on a ceiling."""
    OLD = Tone('#30271f', '#4a3a2c', '#64503c', '#806a51', '#9d876c')

    def wall(p, up, right, down, left):
        r = np.random.default_rng(seed_of('weep', 3))
        y = p.y / 32
        for i, x in enumerate((4.2, 8.6, 12.4, 16.8, 19.2, 24.4, 28)):  # the same columns in each picture, so that a run goes on
            wide, far, deep = (1.1, 2.6, .9, 3.4, 1.0, 2.0, .8)[i], r.uniform(.4, 1.0), (.4, .5, .62, .44, .7, .36, .5)[i]
            wob = (_tile(p, 9, ('weep', i), octaves=2, stretch=3) - .5) * 2.6
            thin_ = 1 if down else 1 - .55 * step(y, .1, far)
            fade = 1.0 if down else np.clip(1 - y / far, 0, 1) ** .8
            m = step(np.abs(p.x - x + wob), wide * thin_ + .5, wide * .25) * fade
            tone_ = np.clip(.55 + (_tile(p, 6, ('tone', i), octaves=3, stretch=2) - .5) * .5, 0, 1)
            if not up:                                                  # where each comes from: a blister of rust under the coat, some way down
                y0 = r.uniform(1.5, 6)
                m = m * step(p.y, y0 - .5, y0 + .8)
                d = np.hypot((p.x - x) / (wide * .8 + 1.1), (p.y - y0) / (wide * .4 + .9)) + (_tile(p, 4, ('blister', i), octaves=3) - .5) * .9
                over(p, OLD, step(d, 1.2, .7) * .85, .25 + tone_ * .3)
            over(p, OLD, m * deep, tone_)
        halo = step(np.abs(p.x - 16 + (_tile(p, 11, ('halo',), octaves=3) - .5) * 7), 15, 4) * (1.0 if up else step(p.y, 1, 8)) * (1.0 if down else step(p.y, 30, 6))
        over(p, OLD, halo * .14, .75)
    k.picture('textures/block/rust_stain_decal_wall.png', Soft(joint_set('rust_stain_wall', wall)))

    def pool(name, ring: bool):
        p = blank('rust_stain', name)
        f, g = p.cloud(12, 'edge', octaves=4), p.cloud(4, 'in', octaves=3)
        d = np.hypot(p.x - 16, (p.y - 16) * 1.08) / 13 + (f - .5) * .55
        over(p, OLD, step(d, 1.02, .5) * .42, np.clip(.62 + (g - .5) * .4, 0, 1))
        over(p, OLD, (step(np.abs(d - .84), .1, .02)) * step(g, .2, .6) * .55, .35)      # the tide line it dried to
        if ring:                                                        # what stood in it: a drum's foot
            e = np.hypot(p.x - 14.6, p.y - 15)
            over(p, OLD, step(np.abs(e - 7.4), 1.0, .4) * step(f, .2, .45) * .75, .2)
        else:
            over(p, OLD, step(np.hypot(p.x - 16, p.y - 15), 4.6 + (g - .5) * 3, 1) * .8, .15 + g * .3)
            over(p, Tone('#a09a8c', '#bdb7a8'), step(np.hypot(p.x - 16.4, p.y - 15.2), 1.3, .7) * .7, .5)      # lime at the drip
        k.picture(f'textures/block/rust_stain_decal_{name}.png', Soft(p))
    pool('floor', True); pool('ceiling', False)
    out = {}
    for place in ('floor', 'wall', 'ceiling'):
        mark(k, f'rust_stain_decal_{place}', f'rust_stain_decal_{place}', place, joined=place == 'wall')
        for f, y in FACINGS.items(): out[f'face={place},facing={f}'] = {'model': f'{k.ns}:block/rust_stain_decal_{place}', **({'y': y} if y else {})}
    k.raw_state('rust_stain_decal', {'variants': out})
    p = blank('rust_stain', 'icon')
    wall(p, False, False, False, False)
    k.picture('textures/item/rust_stain_decal.png', Soft(p)); k.flat_item('rust_stain_decal', 'item/rust_stain_decal')
    k.show('rust_stain_decal', *[('rust_stain_decal[face=wall,facing=north]', x, y, 0) for x, y in ((0, 2), (2, 2), (2, 1), (2, 0), (3, 1), (3, 2))], *[('town_plaster_white', x, y, 1) for x in range(4) for y in range(3)],
           ('rust_stain_decal[face=floor,facing=north]', 0, 0, 0), *[('weathered_concrete', x, -1, 0) for x in range(4)])


def _polygon(s: Solid, pts, fn, both: bool = False, name: str = 'piece') -> None:
    """A flat piece by its corners in x and z (as built, y = 0), painted by {@code fn(paint, far)}: {@code far} is each texel's distance to each side."""
    c = np.array([(x, 0, z) for x, z in pts], float)
    if (c[1, 2] - c[0, 2]) * (c[2, 0] - c[0, 0]) - (c[1, 0] - c[0, 0]) * (c[2, 2] - c[0, 2]) < 0: c = c[::-1]
    m, t = s.stack[-1]
    lo, size = c.min(0), np.ptp(c, 0)
    poly = [(float((q[0] - lo[0]) / size[0]), float((q[2] - lo[2]) / size[2])) for q in c]

    def on(p):
        at_ = np.array(poly) * (p.w, p.h)
        far = []
        for k in range(len(at_)):
            e = at_[k] - at_[k - 1]
            far.append(np.abs((p.x - at_[k][0]) * e[1] - (p.y - at_[k][1]) * e[0]) / max(1e-6, np.hypot(*e)))
        p.lab[:] = to_lab(np.array([[.5, .53, .51]]))[0]
        p.alpha[:] = 0
        fn(p, far)
        p.image = lambda **kw: Paint.image(p, **{**kw, 'hard': False})
    n = m @ np.array((0, 1.0, 0))
    p0, u, v = m @ lo + t, m @ np.array((size[0], 0, 0)), m @ np.array((0, 0, size[2]))
    s.patches.append(Patch(p0, u, v, n, 'growth', on, poly=poly, shade=False, name=name, cond=s.conds[-1]))
    if both:
        back = [(1 - a, b) for a, b in poly[::-1]]
        s.patches.append(Patch(p0 + u, -u, v, -n, 'growth', lambda p: (on(p), p.mirror()), poly=back, shade=False, name=name + ' back', cond=s.conds[-1]))


def soft(fn):
    """A painter whose half-clear parts stay so."""
    def on(p):
        p.lab[:] = to_lab(np.array([[.4, .4, .38]]))[0]
        p.alpha[:] = 0
        fn(p)
        p.image = lambda **kw: Paint.image(p, **{**kw, 'hard': False})
    return on


@makes('broken_glass_debris')
def broken_glass_debris(k):
    """A window that came down: a few long shards lying at a slant over each other, some stuck upright, small stuff between them; one edge of each catches the light."""
    for n in range(3):
        s = Thin(f'broken_glass_debris_{n}', see=True)
        r = np.random.default_rng(seed_of('glass', n))

        def shard(size, tone_, key, both=False, stands=False):
            m = int(r.integers(3, 6))
            a = (np.arange(m) + r.uniform(-.3, .3, m)) * 2 * math.pi / m
            pts = [(math.cos(t_) * size * r.uniform(.72, 1.05), math.sin(t_) * size * r.uniform(.5, .9)) for t_ in a]
            if stands: pts = [(-size * .1, -size * r.uniform(.3, .6)), (-size * .1, size * r.uniform(.3, .6)), (size * r.uniform(1.2, 1.7), size * r.uniform(-.4, .4))]
            lit = int(r.integers(m))

            def fn(p, far):
                over(p, Tone('#5f6b68', '#84908b', '#a9b2ac'), .34 + .16 * tone_, np.clip(tone_ + (p.cloud(12, 'sky', key, octaves=2) - .5) * .5, 0, 1))
                band = (p.x + p.y * .7 + 9 * tone_) % 19
                over(p, '#ccd6d0', step(band, 5, 5.6) * step(band, 9.5, 9) * .34)
                over(p, '#7f7a69', step(p.cloud(7, 'dirt', key, octaves=3), .55, .9) * .3)
                for i, d in enumerate(far):
                    if i == lit % len(far): over(p, '#e6ebe4', step(d, 1.1, .7) * .92)
                    elif i == (lit + 1) % len(far): over(p, '#a9bab5', step(d, 1.0, .6) * .8)
                    else: over(p, '#4a5753', step(d, 1.0, .6) * .5)
            _polygon(s, pts, fn, both, f'shard {key}')
        for i in range(7):
            x, z = 8 + r.uniform(-5, 5) * (i > 0), 8 + r.uniform(-5, 5) * (i > 0)
            size = r.uniform(1.7, 3.6) if i else 4.6
            tilt = r.uniform(.5, 5)
            with s.turned(('y', r.uniform(0, 360), (0, 0, 0)), ('x', tilt, (0, 0, 0)), move=(x, .22 + .1 * i + size * math.sin(math.radians(tilt)) * .5, z)): shard(size, r.uniform(.3, .8), i)
        for i in range(3):                                              # these stand
            x, z, size = 8 + r.uniform(-4.4, 4.4), 8 + r.uniform(-4.4, 4.4), r.uniform(1.8, 2.8)
            with s.turned(('z', r.uniform(48, 80), (0, 0, 0)), ('y', r.uniform(0, 360), (0, 0, 0)), move=(x, .1 + size * .1, z)): shard(size, .6, 20 + i, both=True, stands=True)

        def bits(p):
            q = p.rng('bits')
            over(p, '#4b5450', step(np.hypot(p.x - 16, p.y - 16) / 15 + (p.cloud(9, 'damp', octaves=3) - .5) * .6, .9, .4) * .16)
            for i in range(34):
                a, d, w = q.random() * 6.28, 14 * q.random() ** .7, q.uniform(.6, 1.7)
                x, y, t_ = 16 + d * math.cos(a), 16 + d * math.sin(a), q.random() * 6.28
                m = p.draw(lambda dr, to: dr.polygon([to(x + w * math.cos(t_ + j * 2.1) * (1 + .5 * (j == 0)), y + w * math.sin(t_ + j * 2.1)) for j in range(3)], fill=255))
                over(p, ('#d3ddd7', '#93a8a5', '#62797a')[i % 3], m * (.9, .75, .7)[i % 3])
        s.quad(flat(0, 0, 16, 16, .1), 'growth', soft(bits), shade=False, name='bits')
        k.solid(f'broken_glass_debris_{n}', s)
    k.state('broken_glass_debris', {'': [f'broken_glass_debris_{n}' for n in range(3)]})
    p = blank('glass', 'icon')
    for i, (pts, a) in enumerate((([(3, 20), (15, 5), (18, 22)], .7), ([(13, 27), (19, 9), (29, 17), (25, 28)], .5), ([(5, 28), (9, 22), (15, 29)], .85), ([(20, 4), (27, 6), (22, 10)], .9))):
        m = _shape(p, pts)
        over(p, Tone('#53686a', '#758b8b', '#9bb0ae'), m * .8, a)
        over(p, '#c5d2cd', m * step((p.x + p.y * .7 + i * 5) % 17, 5, 6) * step((p.x + p.y * .7 + i * 5) % 17, 10, 9) * .5)
        over(p, '#e3eae4', _stroke(p, pts[:2], 1.1)); over(p, '#4a605e', _stroke(p, pts[1:], .9) * .8)
    k.picture('textures/item/broken_glass_debris.png', Soft(p)); k.flat_item('broken_glass_debris', 'item/broken_glass_debris')
    k.show('broken_glass_debris', *[('broken_glass_debris[facing=north]', x, 0, 0) for x in range(1)], ('weathered_concrete', 0, -1, 0))


def _print(p: Paint, kind: str, seed) -> None:
    """What a sheet of paper has on it; print, not words."""
    r = p.rng('print', seed)
    ink, w, h = '#4a4a48', p.w, p.h
    if kind == 'letter':
        p.lay(ink, p.box(2, 2.4, 2 + w * .34, 3.5, .2) * .8)
        for y in np.arange(6.2, h - 5, 1.75): p.lay(ink, p.box(2, y, 2 + (w - 4) * r.uniform(.55, 1), y + .8, .3) * .5)
        p.lay('#8a443b', (step(np.hypot(p.x - w + 3.6, p.y - h + 3.4), 1.75, 1.4) - step(np.hypot(p.x - w + 3.6, p.y - h + 3.4), 1.0, .7) * .6) * .75)      # a seal
    if kind == 'form':
        for y in np.linspace(5, h - 2, 7): p.lay(ink, p.box(1.6, y - .3, w - 1.6, y + .3, .2) * .55)
        for x in (1.8, w * .36, w * .7, w - 1.8): p.lay(ink, p.box(x - .3, 5, x + .3, h - 2, .2) * .5)
        p.lay('#5a6d73', p.box(1.6, 5, w - 1.6, 7.2, .2) * .5); p.lay(ink, p.box(w * .28, 1.8, w * .72, 3.2, .2) * .75)
    if kind == 'plan':
        p.lay('#6d8089', .32)
        for q in (((2, 3), (w - 3, 3), (w - 3, h * .55), (w * .5, h * .55), (w * .5, h * .8), (2, h * .8), (2, 3)), ((w * .5, 3), (w * .5, h * .4)), ((2, h * .45), (w * .32, h * .45))):
            p.lay('#e1dfd2', p.draw(lambda d, at: d.line([at(*c) for c in q], fill=255, width=3)) * .85)
    if kind == 'photo':
        m = p.box(1.6, 1.6, w - 1.6, h * .62, .1)
        p.lay('#6a7472', m); p.lay('#454d48', m * step(p.y + 3 * np.sin(p.x * .5), h * .38, h * .4)); p.lay('#a3aba6', m * step(p.y, h * .3, 2) * .5)
        for y in np.arange(h * .7, h - 2, 1.75): p.lay(ink, p.box(2, y, 2 + (w - 4) * r.uniform(.5, 1), y + .8, .3) * .5)


@makes('scattered_papers')
def scattered_papers(k):
    """Papers off a desk: letters, forms, a plan, with the fold still in them and a corner up; one crumpled into a ball. They throw a little shade."""
    for n in range(3):
        s = Thin(f'scattered_papers_{n}', see=True)
        r = np.random.default_rng(seed_of('papers', n, 4))
        kinds = [('letter', 'form', 'plan', 'letter', 'photo'), ('form', 'letter', 'letter', 'form'), ('photo', 'letter', 'form', 'letter', 'letter', 'plan')][n]
        shades = []
        for i, kind in enumerate(kinds):
            a = 2 * math.pi * i / len(kinds) + r.uniform(-.4, .4)
            d = r.uniform(2.2, 4.7)
            x, z, yaw = 8 + d * math.cos(a), 8 + d * math.sin(a), r.uniform(0, 360)
            w, h = (4.7, 6.6) if kind != 'photo' else (4.2, 5)
            low, up = .16 + .13 * i, r.uniform(.3, 1.2)
            across = i % 2 == 0                                         # folded across, or its upper part curls
            shades.append((x, z, yaw, w, h))
            tint_ = ('#c4bfab', '#b9b29a', '#c9c5b4', '#b3a987')[int(r.integers(4))]

            def half(top, kind=kind, i=i, tint_=tint_, part=.5 if across else .3, w=w, h=h):
                def on(p):
                    q = Paint(w / 16, h / 16, 'sheet', i, n, res=64, wrap=False)      # print is finer than a wall
                    paper = mat('paper').paint().crop(i * 13, i * 29, q.w, q.h)
                    q.lab = paper.lab.copy()
                    q.lay(tint_, .55)
                    _print(q, kind, i)
                    q.lay('#7d6c4c', q.patches(.3, 8, 'damp', edge=.3) * .28)
                    q.lift(-step(np.minimum(np.minimum(q.x, q.w - q.x), np.minimum(q.y, q.h - q.y)), .9, .2) * .07)
                    # Of the sheet the upper or the lower part, taken over as it lies.
                    cut_ = h * (part if top else 1 - part)
                    ys = (p.y / p.h * cut_ + (0 if top else h * part)) / h * q.H
                    xs = p.x / p.w * q.W
                    p.lab = q.lab[np.clip(ys.astype(int), 0, q.H - 1), np.clip(xs.astype(int), 0, q.W - 1)]
                    p.lift((.025 if top else -.03) + (step(p.y / p.h, .8, 1) if top else step(p.y / p.h, .2, 0)) * -.05)
                return on
            part = .5 if across else .3
            z0, z1, z2 = -h / 2, -h / 2 + h * part, h / 2
            y0, y1, y2 = (low, low + up * .7, low) if across else (low + up * 1.3, low, low)
            with s.turned(('y', yaw, (0, 0, 0)), move=(x, 0, z)):
                for name, q, top in (('upper', [(-w / 2, y0, z0), (-w / 2, y1, z1), (w / 2, y1, z1), (w / 2, y0, z0)], True), ('lower', [(-w / 2, y1, z1), (-w / 2, y2, z2), (w / 2, y2, z2), (w / 2, y1, z1)], False)):
                    s.quad(q, 'growth', half(top), both=not across and top, detail=2, shade=False, name=f'{name} {i}')
        if n != 1:                                                      # one that somebody crumpled
            x, z = r.uniform(3, 13), r.uniform(3, 13)
            planes = [((math.cos(a) * math.cos(b), math.sin(b), math.sin(a) * math.cos(b)), 1.25 * r.uniform(.75, 1)) for a, b in zip(np.arange(11) * 2.4, np.linspace(-1.1, 1.3, 11))]
            with s.turned(move=(x, 1.9, z)): lump(s, planes, 'paper', lambda i: (lambda p: p.lift(.1 * p.up - .04)), name='ball', solid=False)

        def shade(p):
            for x, z, yaw, w, h in shades:
                c, d = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
                dx, dz = p.x / 2 - x - .35, p.y / 2 - z - .45
                a, b = np.abs(dx * c - dz * d), np.abs(dx * d + dz * c)
                over(p, '#23241f', step(a, w / 2 + .6, w / 2 - .4) * step(b, h / 2 + .6, h / 2 - .4) * .3)
        s.quad(flat(0, 0, 16, 16, .08), 'growth', soft(shade), shade=False, name='shade')
        k.solid(f'scattered_papers_{n}', s)
    k.state('scattered_papers', {'': [f'scattered_papers_{n}' for n in range(3)]})
    p = blank('papers', 'icon')
    for i, (x, y, a, kind) in enumerate(((11, 13, -18, 'form'), (20, 18, 14, 'letter'))):
        q = Paint(17 / 32, 23 / 32, 'icon', i, wrap=False)
        q.lab = mat('paper').paint().crop(i * 9, 3, q.w, q.h).lab.copy()
        q.lay('#c6c1ae', .5); _print(q, kind, i)
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        u, v = (p.x - x) * c + (p.y - y) * d + 8.5, -(p.x - x) * d + (p.y - y) * c + 11.5
        inside = step(u, 0, .3) * step(u, 17, 16.7) * step(v, 0, .3) * step(v, 23, 22.7)
        over(p, '#33342e', np.clip(p.shift(inside, .8, 1.2), 0, 1) * .45)
        w = inside[..., None]
        p.lab = p.lab * (1 - w) + q.lab[np.clip((v * SS).astype(int), 0, q.H - 1), np.clip((u * SS).astype(int), 0, q.W - 1)] * w
        p.alpha = np.maximum(p.alpha, inside)
    k.picture('textures/item/scattered_papers.png', Soft(p)); k.flat_item('scattered_papers', 'item/scattered_papers')
    k.show('scattered_papers', ('scattered_papers[facing=north]', 0, 0, 0), ('weathered_concrete', 0, -1, 0))


@makes('blood_decal')
def blood_decal(k):
    """The dried blood is medical_facility_kit.py's and stays as it is; its spots lay in one plane and flickered, so here they are laid one over another with
    room between. What runs on to the north and south lies at other heights than what runs on to the east and west: they cross in the corners."""
    path = k.assets / 'models/block'
    read = lambda name: json.loads((path / f'{name}.json').read_text(encoding='utf-8'))

    def lay(model, first: float, by: float = .05):
        for i, e in enumerate(model['elements']):
            y = round(first + by * i, 3)
            e['from'][1] = e['to'][1] = y
            if 'rotation' in e: e['rotation']['origin'][1] = y
            e['faces'].pop('down', None)
        return model
    for n in (1, 2, 3):
        for v in 'abc': k.json(f'models/block/blood_decal_core_{n}_{v}.json', lay(read(f'blood_decal_core_{n}_{v}'), .05))
    for v in 'abc':
        edge = read(f'blood_decal_edge_{v}')
        k.json(f'models/block/blood_decal_edge_{v}.json', lay(edge, .40))
        k.json(f'models/block/blood_decal_edge_{v}_side.json', lay(edge, .55))
    ref = lambda name, y: {'model': f'{k.ns}:block/{name}', **({'y': y} if y else {})}
    k.raw_state('blood_decal', {'multipart': [
        *[{'when': {'amount': str(n)}, 'apply': [ref(f'blood_decal_core_{n}_{v}', y) for v in 'abc' for y in (0, 90, 180, 270)]} for n in (1, 2, 3)],
        *[{'when': {f: 'true'}, 'apply': [ref(f'blood_decal_edge_{v}{"_side" if y % 180 else ""}', y) for v in 'abc']} for f, y in FACINGS.items()]]})
