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
from ..few import flat as in_few, save
from ..marks import glyph, text
from ..materials import DUST, RUST, mat
from ..solid import Mat, Patch, Solid, num
from ..stuff import paste
from ..surface import SS, STROKES, Paint, Tone, from_lab, noise, seed_of, step, to_lab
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
for _n, _of in (('crumbs', 'concrete'), ('clay', 'kawara'), ('chips', 'wood'), ('soot', 'char'), ('shards', 'glass'), ('sheet', 'paper')):
    materials.PLAIN.setdefault(_n, lambda of=_of: Mat(lambda: Paint(1, 1, 'growth').fill('#4b5a3b'), edge=0, grime=0, ao=0, of=of))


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
        p.lab[..., STROKES] = p.lab[..., 0]                         # what is dark between the leaves lies behind them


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


# --- Trees and hedges -------------------------------------------------------------------------------------------------

# Leaves of trees as in the pictures: greyer than the ivy, the pine's bluer, the hedge's yellower; what dies goes brown from its tips.
TREE = Tone('#2a3122', '#3b4431', '#4e5a41', '#637051', '#7b8765', '#959f7b', '#adb393')
PINE = Tone('#1f261e', '#2e382b', '#3f4b38', '#526048', '#69765a', '#848f70', '#9ca487')
HEDGE = Tone('#282d1e', '#39412b', '#4d573a', '#646e4b', '#7e8761', '#999e79', '#b1b291')
WITHERED = Tone('#2f3223', '#434833', '#5a5f46', '#73775b', '#8f9173', '#a9aa8d')
TWIG = Tone('#2f2b25', '#4a443a', '#676054', '#857d6f')

# A side of a block as one looks at it from outside: what is to its right, what is up on it, and out of it.
SIDE = {'north': ((-1, 0, 0), (0, 1, 0), (0, 0, -1)), 'south': ((1, 0, 0), (0, 1, 0), (0, 0, 1)), 'west': ((0, 0, 1), (0, 1, 0), (-1, 0, 0)),
        'east': ((0, 0, -1), (0, 1, 0), (1, 0, 0)), 'up': ((1, 0, 0), (0, 0, -1), (0, 1, 0)), 'down': ((1, 0, 0), (0, 0, 1), (0, -1, 0))}


def card(side: str, a: float, b: float, out: float, w: float, h: float, roll: float = 0, yaw: float = 0, pitch: float = 0) -> list:
    """Corners (top left, bottom left, bottom right, top right) of a sheet on a side of the block: its middle {@code a} to the right and {@code b} up on
    the side, {@code out} of it. {@code yaw}: its right edge turned away from the block; {@code pitch}: its foot."""
    turn = _turn(1, -yaw) @ _turn(0, -pitch) @ _turn(2, roll)
    frame = np.array(SIDE[side], float).T
    mid = np.array([8, 8, 8]) + frame @ np.array([a - 8, b - 8, 8 + out])
    return [mid + frame @ (turn @ np.array([x * w / 2, y * h / 2, 0])) for x, y in ((-1, 1), (-1, -1), (1, -1), (1, 1))]


def _turn(axis: int, degrees: float) -> np.ndarray:
    i, j = [(1, 2), (2, 0), (0, 1)][axis]
    c, s, m = math.cos(math.radians(degrees)), math.sin(math.radians(degrees)), np.eye(3)
    m[i, i], m[i, j], m[j, i], m[j, j] = c, -s, s, c
    return m


class Album:
    """Pictures of one plant's bunches, side by side on one texture: a crown needs many sheets, but few that differ."""

    def __init__(self, id: str, tall: int, wide: int = 3, high: int = 3, size: tuple[int, int] = (256, 256)):
        self.id, self.n, self.wide, self.size = id, 0, wide, size
        self.cell, self.px = (size[0] // wide, size[1] // high), tall
        self.sheet, self.two = Image.new('RGBA', size), []
        self.at: list[tuple] = []

    def add(self, fn, w: float = 0, h: float = 0) -> int:
        """A picture {@code w} by {@code h} sixteenths, drawn by {@code fn(growth, random)}; which one it is."""
        w, h = w or (self.cell[0] - 2) * 16 / self.px, h or (self.cell[1] - 2) * 16 / self.px
        p = Paint(w / 16, h / 16, self.id, self.n, res=self.px, wrap=False)
        p.k = self.px / 16
        grow(self.id, self.n)(fn)(p)
        im = p.image(colours=0, sharpen=.15)
        x, y = self.n % self.wide * self.cell[0] + 1, self.n // self.wide * self.cell[1] + 1
        self.sheet.paste(im, (x, y))
        self.two.append((p.maps(), (x, y)))
        a, b = 16 / self.size[0], 16 / self.size[1]
        self.at.append((x * a, y * b, (x + im.width) * a, (y + im.height) * b))
        self.n += 1
        return self.n - 1

    def size_of(self, n: int) -> tuple[float, float]:
        """How wide and high a picture is, in sixteenths."""
        u0, v0, u1, v1 = self.at[n]
        return (u1 - u0) * self.size[0] / self.px, (v1 - v0) * self.size[1] / self.px

    def quads(self, corners, n: int, flip: bool = False, both: bool = True, cull: str | None = None) -> list[dict]:
        """The sheet with picture {@code n} on it, left for right if {@code flip}, seen from both sides."""
        u0, v0, u1, v1 = self.at[n]
        if flip: u0, u1 = u1, u0
        pts = [[*(num(c) for c in q), num(u), num(v)] for q, (u, v) in zip(corners, ((u0, v0), (u0, v1), (u1, v1), (u1, v0)))]
        more = {**({'cullface': cull} if cull else {}), 'shade': False, 'ambientocclusion': False}
        return [{'texture': '#all', 'points': q, **more} for q in ([pts, pts[::-1]] if both else [pts])]

    def save(self, k) -> None:
        rgb = np.asarray(self.sheet, float)
        a = rgb[..., 3] > 0
        mean = rgb[a][:, :3].mean(0).round().astype(int)
        full = Image.new('RGBA', self.sheet.size, (*(int(c) for c in mean), 0))
        full.paste(self.sheet, (0, 0), self.sheet)
        to = k.assets / f'textures/block/{self.id}.png'
        save(in_few([full], of='sheet')[0], to)
        k.maps(f'textures/block/{self.id}.png', [paste([m[i] for m, _ in self.two], [at for _, at in self.two], self.sheet.size, False) for i in (0, 1)])
        k.made.append(to)


def deep(inset: float = .1) -> list[dict]:
    """What is behind the bunches: a dark sheet ({@link shell}) on each side where the crown ends."""
    return [{'when': {side: False}, 'quads': [{'texture': '#deep', 'points': [[*(num(c) for c in p), u, v] for p, (u, v) in zip(card(side, 8, 8, -inset, 16, 16), ((0, 0), (0, 16), (16, 16), (16, 0)))],
                                               'cullface': side, 'shade': False, 'ambientocclusion': False}]} for side in SIDE]


def shell(k, id: str, fn) -> None:
    """The dark sheet behind a crown's bunches, as a joined set: it goes on into the next block's, and is ragged where the crown ends, or one would see
    that it is made of cubes. {@code fn(paint, edge)} paints one; it leaves out what {@code edge} (0 to 1) covers."""
    out = Paint(4, 4, id, 'shell', res=64)
    for n in range(16):
        p = Paint(1, 1, id, 'shell', res=64)
        p.k = 4
        rag = 1.2 + 6.5 * p.cloud(9, 'rag', n, octaves=3)
        edge = np.zeros((p.H, p.W))
        for bit, d in ((1, p.y), (2, p.w - p.x), (4, p.h - p.y), (8, p.x)):
            if not n & bit: edge = np.maximum(edge, step(d / 2, rag + .2, rag - .2))
        fn(p, edge)
        y, x = n // 4 * p.H, n % 4 * p.W
        out.lab[y:y + p.H, x:x + p.W], out.alpha[y:y + p.H, x:x + p.W] = p.lab, p.alpha
    k.picture(f'textures/block/{id}_deep.png', out)


def bunch(tn: Tone, kind: str, lo: float, hi: float, size=(2.5, 4.1), blobs: int = 9, twigs: int = 12, dead: float = .002, hang: float = 80, open_: float = 70, fill: float = 1.0, sky: bool = True, limbs: int = 0):
    """A bunch of leaves by itself: sprigs all round that end in single leaves, then clumps one before another with the dark between them, each light above and
    dark below. What reaches up is light to its ends and what hangs is dark, for the light is the sky's; without {@code sky} it is seen from right above or below
    and as light on all sides. {@code limbs}: so many bare branches run through it and are seen in part, as from under a tree."""
    def fn(g, r):
        w, h = g.w / 2, g.h / 2
        lit = lambda y, f: lo + (hi - lo) * (.5 * (1 - min(1, max(0, y / g.h)) if sky else .5) + .5 * f)
        wave = r.random(3) * 6.283
        rim = lambda a: 1 + .14 * math.sin(2 * a + wave[0]) + .1 * math.sin(3 * a + wave[1]) + .08 * math.sin(5 * a + wave[2])     # no two are round

        def branch(a, q, wide, depth=0, x=w, y=h):
            pts = [(x, y)]
            for i in range(4):
                a += r.normal(0, .2)
                x, y = x + w * q / 4 * math.cos(a), y + h * q / 4 * math.sin(a)
                pts.append((x, y))
                if depth < 2 and i in (1, 2): branch(a + r.choice((-1, 1)) * r.uniform(.5, .9), q * r.uniform(.4, .6), wide * .6, depth + 1, x, y)
            g.stalk(pts, wide, TWIG, .1 + .12 * r.random())
        for j in range(twigs):
            a = 6.283 * (j + r.uniform(.1, .9)) / twigs
            q = min(.97, rim(a) * r.uniform(.74, .94))
            x, y = w + w * q * math.cos(a), h + h * q * math.sin(a)
            v = lit(y, .1)
            shoot(g, r, [(w + (x - w) * .3, h + (y - h) * .3), (w + (x - w) * .7 + r.normal(0, 1), h + (y - h) * .7 + r.normal(0, 1)), (x, y)], size=(size[1] * .9, size[0] * .9), t=(v, v + (hi - lo) * .22), tn=tn, kind=kind, every=1.5)
        n = int(w * h * .5 * fill)
        for i in range(n):
            a, q = r.random() * 6.283, math.sqrt(r.random())
            x, y = w + w * .7 * rim(a) * q * math.cos(a), h + h * .68 * rim(a) * q * math.sin(a)
            g.leaf(x, y, hang - open_ * q * math.cos(a) + r.normal(0, 30), r.uniform(*size), tn, lit(y, .16 * i / n) - .05 + r.normal(0, .04), kind)
        spots = [(w + w * .62 * q * rim(a) * math.cos(a), h + h * .6 * q * rim(a) * math.sin(a)) for a, q in zip(np.arange(blobs) * 2.4 + r.random() * 6, np.sqrt((np.arange(blobs) + .5) / blobs))]
        spots.sort(key=(lambda c: c[1]) if sky else (lambda c: -math.dist(c, (w, h))))
        for i, (x, y) in enumerate(spots):
            if i == len(spots) // 3:
                for j in range(limbs): branch(6.283 * (j + r.uniform(.2, .8)) / limbs, r.uniform(.8, 1.0), 1.7)
            a, b, up = w * r.uniform(.22, .36), h * r.uniform(.17, .27), r.normal(0, .05)
            # Its shadow on what is behind it, then the clump.
            mass(g, r, x, y + b * .6, a, b * .9, int(w * h * .06 * fill), size=size, t=(lit(y, 0) - .1, lit(y, .1)), tn=tn, kind=kind, hang=hang, open_=open_)
            mass(g, r, x, y, a, b, int(w * h * .115 * fill), size=size, t=(lit(y, .1) + up, lit(y, 1) + up), tn=tn, kind=kind, hang=hang, open_=open_, dead=dead)
    return fn


def thicket(p: Paint, tn: Tone, kind: str, holes: float, t=(.0, .34), size=(2.4, 3.8), count: int = 1500, cell: float = 11, clumps: int = 0, light=(.1, .5), wide=(5, 9), one=None, edge=None) -> None:
    """A wall of leaves over the whole sheet, which wraps: all in its own shade, with gaps where the sky comes through, and {@code clumps} that stand out
    of it in the light. {@code one(g, r, x, y, size, t)}: draws a leaf, if it is not a plain one."""
    gap = p.patches(holes, cell, 'gaps', edge=.02, octaves=2) if holes else np.zeros((p.H, p.W))
    if edge is not None: gap = np.maximum(gap, edge)
    g = Growth(p, 'thicket')
    r = g.r
    one = one or (lambda g, q, x, y, z, v: g.leaf(x, y, 90 + q.normal(0, 60), z, tn, v, kind))
    s = g.u

    def put(x, y, z, v):
        if gap[int(y * s) % p.H, int(x * s) % p.W] > .5: return
        seed = int(r.integers(1 << 30))
        for dx in (-g.w, 0, g.w):
            for dy in (-g.h, 0, g.h):
                if -8 < x + dx < g.w + 8 and -8 < y + dy < g.h + 8: one(g, np.random.default_rng(seed), x + dx, y + dy, z, v)
    for i in range(count): put(r.random() * g.w, r.random() * g.h, r.uniform(*size), t[0] + (t[1] - t[0]) * (i / count) + r.normal(0, .05))
    for _ in range(clumps):
        x, y, a = r.random() * g.w, r.random() * g.h, r.uniform(*wide)
        b, up = a * r.uniform(.5, .8), r.normal(0, .05)
        n = int(a * b * .75)
        for i in range(n):
            f, q, c = i / n, math.sqrt(r.random()), r.random() * 6.283
            py = b * q * math.sin(c)
            v = light[0] + (light[1] - light[0]) * (.5 * f + .5 * (.5 - .5 * py / b)) + up + r.normal(0, .04)
            put(x + a * q * math.cos(c), y + py - .2 * b * f, r.uniform(*size), v)
    g.done()
    p.lab[..., :3] = np.where((p.alpha > .5)[..., None], p.lab[..., :3], tn(np.full((p.H, p.W), t[0])))
    p.lab[..., STROKES] = p.lab[..., 0]
    p.alpha = np.maximum(p.alpha, gap < .5)


@makes('town_leaves')
def town_leaves(k):
    """A crown of a street's zelkova or camphor. Where the crown ends each block has a dark sheet a little within, and before it bunches of leaves that
    stand out of it and over its edges: a crown of a few blocks is ragged and round. Within there is nothing to draw."""
    a = Album('town_leaves', 64, 6, 3, (512, 256))
    of = lambda n, *t, **kw: [a.add(bunch(TREE, 'oval', *t, **kw)) for _ in range(n)]
    pics = {'top': of(4, .34, .82, sky=False), 'light': of(4, .2, .86), 'mid': of(4, .13, .68), 'dark': of(3, .06, .5), 'below': of(3, .02, .36, sky=False, limbs=3, blobs=8, fill=.85)}
    a.save(k)
    shell(k, 'town_leaves', lambda p, edge: thicket(p, TREE, 'oval', .1, (.0, .3), count=170, clumps=4, light=(.06, .42), edge=edge))
    crown(k, 'town_leaves', a, pics)


def crown(k, id: str, a: Album, pics: dict, looks: int = 5, w: float = 21, h: float = 1.0, tip: float = 22, spin: float = 180) -> None:
    """The models of a block of leaves from pictures of bunches: on each free side one lies and one stands out of it. On a crown's flanks they tip back where it
    ends above or below, so that its edges are round; on its top they lie nearly flat, seen from a roof or not at all; under it two hang like a tent, for one
    looks up at them aslant and a flat one would be drawn out into streaks. What stands out has a darker back. Between two blocks there is nothing."""
    names = []
    for n in range(looks):
        r = np.random.default_rng(seed_of(id, 'crown', n))
        parts = deep()
        pick = lambda of: pics[of][int(r.random() * len(pics[of]))]

        def lay(*at_, of, high=h, back=None):
            points = card(at_[0], *at_[1:4], at_[4], at_[4] * high, *at_[5:])
            quads = a.quads(points, pick(of), r.random() < .5, both=False)
            return quads + (a.quads([points[i] for i in (3, 2, 1, 0)], pick(back), r.random() < .5, both=False) if back else [])

        def flank(side, of, when, up: float = 0, tip: float = 0):
            s = -1 if r.random() < .5 else 1
            parts.append({'when': when, 'quads': lay(side, 8 + r.uniform(-3, 3), 8 + up + r.uniform(-2, 2), 1.9 + r.uniform(-.6, .7), w * r.uniform(.9, 1.14), r.uniform(-20, 20), s * r.uniform(5, 13), tip + r.uniform(-6, 6), of=of)
                          + lay(side, 8 + r.uniform(-4, 4), 8 + up + r.uniform(-3, 3), 1.9 + r.uniform(-1.4, 0), w * r.uniform(.78, 1.02), r.uniform(-28, 28), -s * r.uniform(32, 50), tip * .5 + r.uniform(-14, 14), of=of, back={'light': 'mid', 'mid': 'dark', 'dark': 'below'}[of])})
        around = lambda: r.uniform(-spin, spin)
        s = -1 if r.random() < .5 else 1
        parts.append({'when': {'up': False}, 'quads': lay('up', 8 + r.uniform(-2, 2), 8 + r.uniform(-2, 2), .8 + r.uniform(-.5, .5), w * r.uniform(1, 1.12), around(), r.uniform(4, 11), r.uniform(-8, 8), of='top', high=1)
                      + lay('up', 8 + r.uniform(-4, 4), 8 + r.uniform(-4, 4), 1.5 + r.uniform(-.5, 1), w * r.uniform(.74, .9), around(), s * r.uniform(20, 34), r.uniform(-12, 12), of='top', high=1, back='below')})
        x, z = r.uniform(24, 36), r.uniform(-14, 14)
        parts.append({'when': {'down': False}, 'quads': [q for i in (-1, 1) for q in lay('down', 8 + i * r.uniform(2, 4.5), 8 + r.uniform(-3, 3), 1.4 + r.uniform(-.6, .6), w * r.uniform(.9, 1.06), around(), i * x, z, of='below', high=1)]})
        for side in ('north', 'south', 'west', 'east'):
            flank(side, 'light', {side: False, 'up': False}, 1, -tip)
            flank(side, 'mid', {side: False, 'up': True, 'down': True})
            flank(side, 'dark', {side: False, 'up': True, 'down': False}, -.5, tip)
        name = f'{id}_{n}'
        k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout_mipped', 'ambientocclusion': False,
                                            'textures': {'particle': f'{k.ns}:block/{id}_deep', 'all': f'{k.ns}:block/{id}', 'deep': f'{k.ns}:block/{id}_deep'}, 'sheets': {'deep': 'joined'}, 'parts': parts})
        names.append(name)
    k.state(id, {'': names}, False)
    k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show(id, *[(id, x, y, z) for x in range(-2, 3) for y in range(3) for z in range(-2, 3) if abs(x) + abs(z) + abs(y - 1) * 2 < 5], *[('town_trunk[axis=y]', 0, y, 0) for y in (-3, -2, -1)], ('town_turf', 0, -4, 0))


def tuft_(g, r, x, y, z, t, tn: Tone, open_: float = 72, way: float = 0) -> None:
    """A tuft of needles that stands up from the end of a twig, or leans {@code way} degrees to the right."""
    for a in way + np.linspace(-open_, open_, 9)[r.permutation(9)] + r.normal(0, 5, 9):
        q, c, d, v = z * r.uniform(.8, 1.15) * (1 - abs(a - way) / 320), math.sin(math.radians(a)), -math.cos(math.radians(a)), r.normal(0, .06)
        mx, my, tx, ty = x + q * .5 * c, y + q * .5 * d, x + q * c, y + q * d
        g.poly([(x - d * .28, y + c * .28), (mx - d * .28, my + c * .28), (mx + d * .28, my - c * .28), (x + d * .28, y - c * .28)], g.colour(tn, t - .1 + v))
        g.poly([(mx - d * .28, my + c * .28), (tx, ty), (mx + d * .28, my - c * .28)], g.colour(tn, t + .13 + v))


def needles(tn: Tone, lo: float, hi: float, blobs: int = 9, twigs: int = 11, fill: float = 1.0, dead: float = .006, sky: bool = True, limbs: int = 0):
    """A bunch of a pine: tufts of needles at the ends of its twigs, in flat pads one over another, each light on top with its shadow under it; at a pad's
    ends the tufts lean outwards. Between the pads one looks into the dark, and round it all twigs stand out by themselves. {@code sky}, {@code limbs}: as for {@link bunch}."""
    def fn(g, r):
        w, h = g.w / 2, g.h / 2
        high = lambda y: 1 - min(1, max(0, y / g.h)) if sky else .5
        for j in range(twigs):
            a = 6.283 * (j + r.uniform(.2, .8)) / twigs
            q = r.uniform(.7, .92)
            x, y = w + w * q * math.cos(a), h + h * q * math.sin(a)
            g.stalk([(w, h), (w + (x - w) * .6, h + (y - h) * .7), (x, y)], .7, STEM, .35)
            for f in (.6, .73, .86, 1): tuft_(g, r, w + (x - w) * f, h + (y - h) * f, r.uniform(3.4, 5.2), lo + (hi - lo) * (.36 * f + .4 * high(y) * f), tn, 60, 70 * math.cos(a) * f)
        spots = [(w + w * .6 * q * math.cos(a), h + h * .62 * q * math.sin(a)) for a, q in zip(np.arange(blobs) * 2.4 + r.random() * 6, np.sqrt((np.arange(blobs) + .5) / blobs))]
        spots.sort(key=(lambda c: c[1]) if sky else (lambda c: -math.dist(c, (w, h))))
        for k, (x, y) in enumerate(spots):
            if k == blobs // 3:
                for j in range(limbs):
                    a = 6.283 * (j + r.uniform(.2, .8)) / limbs
                    g.stalk([(w, h), (w + w * .5 * math.cos(a), h + h * .5 * math.sin(a)), (w + w * .95 * math.cos(a + .2), h + h * .95 * math.sin(a + .2))], 1.5, TWIG, .15)
            up, a, b = (hi - lo) * .34 * (high(y) - .5), w * r.uniform(.24, .4), h * r.uniform(.1, .15) * (1 if sky else 1.7)
            for n, (t0, t1, dy, c) in enumerate(((lo - .1, lo, .9, 1.0), (lo + .06, hi + .08, 0, 1))):
                count = int(w * h * (.045, .06)[n] * fill)
                for i in range(count):
                    f = i / count
                    t, q = r.random() * 6.283, math.sqrt(r.random())
                    px, py = x + a * c * q * math.cos(t), y + b * dy + b * c * q * math.sin(t)
                    v = t0 + (t1 - t0) * min(1, .3 * f + .7 * (.5 - .5 * (py - y - b * dy) / b)) + up + r.normal(0, .04)
                    tuft_(g, r, px, py + 1, r.uniform(3.4, 5.4), v, BROWN if n and r.random() < dead else tn, 62, 80 * q * math.cos(t))
    return fn


@makes('town_leaves_pine')
def town_leaves_pine(k):
    """A garden pine's or a cedar's: darker and bluer, needles in tufts, its bunches flat pads."""
    a = Album('town_leaves_pine', 64, 6, 3, (512, 256))
    of = lambda n, *t, **kw: [a.add(needles(PINE, *t, **kw)) for _ in range(n)]
    pics = {'top': of(4, .22, .68, sky=False), 'light': of(4, .15, .7), 'mid': of(4, .1, .58), 'dark': of(3, .04, .44), 'below': of(3, .0, .32, sky=False, limbs=3)}
    a.save(k)
    needle = lambda g, r, x, y, z, v: tuft_(g, r, x, y, z, v, PINE)
    shell(k, 'town_leaves_pine', lambda p, edge: thicket(p, PINE, 'long', .08, (.0, .26), size=(3.2, 4.8), count=90, clumps=3, light=(.06, .4), one=needle, edge=edge))
    crown(k, 'town_leaves_pine', a, pics, w=22, h=.86, tip=15, spin=40)


def spray(leaves: float, lo: float, hi: float, live: float):
    """A dying bunch: bare twigs that fork outwards from its middle, a few leaves still on them, curled and brown or a thin grey green."""
    def fn(g, r):
        w, h = g.w / 2, g.h / 2

        def walk(x, y, a, left, wide, depth):
            pts = [(x, y)]
            while left > 0:
                a += r.normal(0, .22)
                x, y = x + math.cos(a) * 1.7, y + math.sin(a) * 1.7
                pts.append((x, y))
                left -= 1.7
                if depth < 3 and r.random() < .42: walk(x, y, a + r.choice([-1, 1]) * r.uniform(.45, 1.0), left * r.uniform(.5, .8), wide * .72, depth + 1)
                if r.random() < leaves:
                    side = r.choice([-1, 1])
                    todo.append((x, y, math.degrees(a) + side * r.uniform(40, 80), r.uniform(1.9, 3.4)))
            lines.append((pts, wide))
        lines, todo = [], []
        for j in range(8): walk(w, h, 6.283 * (j + r.random() * .8) / 8, min(w, h) * r.uniform(.62, .92), 1.05, 0)
        for pts, wide in lines: g.stalk(pts, wide, TWIG, .34 + .2 * r.random())
        for i, (x, y, a, z) in enumerate(todo):
            t = lo + (hi - lo) * (.5 * i / len(todo) + .5 * (1 - y / g.h)) + r.normal(0, .05)
            q = r.random()
            g.leaf(x, y, a, z, WITHERED if q < live else BROWN if q < live + (1 - live) * .85 else STRAW, t if q < live else t * .8, 'oval')
    return fn


@makes('town_leaves_withered')
def town_leaves_withered(k):
    """The crown of a tree that is dying: half its leaves are gone and most of the rest brown; one sees its twigs, and the sky through them."""
    a = Album('town_leaves_withered', 64, 6, 3, (512, 256))
    of = lambda *t: [a.add(spray(q, *t, live)) for q, live in ((.56, .8), (.28, .3), (.48, .62), (.4, .5))[:3 if t[1] < .5 else 4]]
    pics = {'top': of(.26, .76), 'light': of(.22, .74), 'mid': of(.16, .62), 'dark': of(.08, .48), 'below': of(.04, .4)}
    a.save(k)

    def bare(p, edge):
        g = Growth(p, 'twigs')
        r = g.r
        around = [(i * g.w, j * g.h) for i in (-1, 0, 1) for j in (-1, 0, 1)]
        for _ in range(11):
            x, y, t = r.random() * g.w, r.random() * g.h, r.random() * 6.283
            pts = [(x, y)]
            for _ in range(int(r.integers(4, 12))):
                t += r.normal(0, .3)
                x, y = x + math.cos(t) * 2.6, y + math.sin(t) * 2.6
                pts.append((x, y))
            z, v = r.uniform(.6, 1.3), r.uniform(.05, .4)
            for dx, dy in around: g.stalk([(u + dx, w + dy) for u, w in pts], z, TWIG, v)
        none = np.maximum(p.patches(.58, 15, 'bare', edge=.02, octaves=3), edge)
        for i in range(110):
            x, y, t, z, q, v = r.random() * g.w, r.random() * g.h, 90 + r.normal(0, 60), r.uniform(2.0, 3.4), r.random(), .02 + .3 * i / 110 + r.normal(0, .05)
            if none[min(p.H - 1, int(y * g.u)), min(p.W - 1, int(x * g.u))] > .5 and r.random() < .9: continue
            for dx, dy in around:
                if -8 < x + dx < g.w + 8 and -8 < y + dy < g.h + 8: g.leaf(x + dx, y + dy, t, z, WITHERED if q < .62 else BROWN, v, 'oval')
        g.done()
        p.cut(edge * .8)
    shell(k, 'town_leaves_withered', bare)
    crown(k, 'town_leaves_withered', a, pics)


BARK = Tone('#2f2b26', '#49443b', '#686256', '#878071', '#a39d8d', '#bab5a6')
LICHEN = Tone('#5d6455', '#7c8472', '#9aa08c', '#b4b8a4')
EARTH = Tone('#23201a', '#332e26', '#454034', '#595244', '#706858', '#8b8370')
PEBBLE = Tone('#45443e', '#625f56', '#807c70', '#a09b8c')
SWARD = Tone('#2f3424', '#414831', '#565e41', '#6e7453', '#888b67', '#a5a47f', '#bcb896')


def plates(p: Paint, wide: float, high: float, dx, dy, *key) -> tuple[np.ndarray, np.ndarray]:
    """Cells about {@code wide} by {@code high} texels that fill the sheet and wrap: how far each place lies from the edge of its own (0 on it, about 1 in its
    middle), and a number of its own for each. {@code dx}, {@code dy}: how far the sheet is bent there."""
    nx, ny = max(2, round(p.w / wide)), max(2, round(p.h / high))
    r = p.rng('plates', *key)
    jx, jy, own = r.uniform(.12, .88, (ny, nx)), r.uniform(.05, .95, (ny, nx)), r.random((ny, nx))
    x, y = (p.x + dx) * nx / p.w, (p.y + dy) * ny / p.h
    cx, cy = np.floor(x).astype(int), np.floor(y).astype(int)
    one, two, mine = np.full(x.shape, 9.0), np.full(x.shape, 9.0), np.zeros(x.shape)
    for i in (-1, 0, 1):
        for j in (-1, 0, 1):
            a, b = (cx + i) % nx, (cy + j) % ny
            d = np.hypot(cx + i + jx[b, a] - x, cy + j + jy[b, a] - y)
            near = d < one
            two = np.where(near, one, np.minimum(two, d))
            one, mine = np.where(near, d, one), np.where(near, own[b, a], mine)
    return np.clip((two - one) * 1.4, 0, 1), mine


def bark(p: Paint) -> None:
    """Old grey bark: long plates, each a little lighter or darker, lit along their left edge; between them furrows that fork and close again. Lichen in pale spots,
    green on what stays damp. The sheet wraps; it may be drawn finer than a wall."""
    u = p.res / 32
    edge, own = plates(p, 3.7 * u, 21 * u, (p.cloud(13 * u, 'bend', octaves=4, stretch=2) - .5) * 7.5 * u, (p.cloud(8 * u, 'slip', octaves=3) - .5) * 11 * u, 'long')
    grain, fine = p.cloud(2.4 * u, 'grain', octaves=3, stretch=6) - .5, p.cloud(1.8 * u, 'fine', octaves=3, stretch=1.6) - .5
    edge = np.clip(edge + grain * .34 + fine * .3, 0, 1)
    open_ = .04 + .4 * p.cloud(9 * u, 'open', octaves=3, stretch=2)          # here a furrow gapes, there it is a mere line
    p.fill(BARK, np.clip(.5 + (own - .5) * .2 + (p.cloud(24 * u, 'broad', octaves=3, stretch=2) - .5) * .42 + grain * .26 + fine * .3 + (edge - .5) * .12, 0, 1))
    top = step(edge, open_ * .5, open_ + .06)
    p.lift(np.clip(top - p.shift(top, .5 * u, .2 * u), 0, 1) * .085 - np.clip(p.shift(top, .6 * u, .3 * u) - top, 0, 1) * .05)
    cross = p.cloud(5 * u, 'cross', octaves=3, stretch=.4)
    p.lift(-step(np.abs(cross - .5), .03, .006) * step(p.cloud(10 * u, 'where', octaves=2), .45, .6) * top * .09)
    p.lay(BARK, (1 - top) * .66, .17)
    p.lay(LICHEN, p.patches(.08, 8 * u, 'lichen', edge=.05, octaves=5) * .55 * top, np.clip(.42 + (p.cloud(2.2 * u, 'l', octaves=3) - .5) * .9, 0, 1))
    p.lay(CUSHION, p.patches(.12, 15 * u, 'green', edge=.14, octaves=5) * .42, np.clip(.36 + (p.cloud(2 * u, 'g', octaves=2) - .5) * .7, 0, 1))


def turned(p: Paint, *key) -> Paint:
    """The sheet with its grain across."""
    q = Paint(p.h / p.res, p.w / p.res, *key, res=p.res)
    q.lab, q.alpha = p.lab.transpose(1, 0, 2).copy(), p.alpha.T.copy()
    return q


def ring(cx: float, cy: float, rx: float, ry: float, cut: float = .586) -> list[tuple]:
    """Eight corners of a round, by its halves; {@code cut}: how much of each corner is off."""
    a, b = 1 - cut, 1
    return [(cx + rx * u, cy + ry * v) for u, v in ((-a, -b), (a, -b), (b, -a), (b, a), (a, b), (-a, b), (-b, a), (-b, -a))]


@makes('town_trunk')
def town_trunk(k):
    """A trunk ten sixteenths thick, with roots where it comes out of the ground, and thinner boughs along x and z. Four upright ones in a square are
    one old trunk; an upright one reaches out to a bough beside it."""
    p = Paint(2, 4, 'town_trunk', res=64)
    bark(p)
    k.picture('textures/block/town_trunk.png', p)
    k.picture('textures/block/town_trunk_side.png', turned(p, 'town_trunk', 'side'))
    e = Paint(1, 1, 'town_trunk_end', wrap=False)
    d = np.hypot(e.x - 15.2, e.y - 16.6) + (e.cloud(9, 'out', octaves=3) - .5) * 3
    e.fill(Tone('#5a4f3f', '#7a6d58', '#978a72', '#aea28a'), np.clip(.5 + .16 * np.sin(d * 2.1) + (e.cloud(4, 'g', octaves=3) - .5) * .5 - step(d, 6, 0) * .25, 0, 1))
    for i in range(5): e.lay(BARK, e.crack(15.2, 16.6, 9, i * 72 + 20, i, width=.5, fork=0) * .8, .1)
    e.lay(BARK, step(d, 8.4, 9.4), .35)
    e.lay(BARK, step(e.cloud(9, 'damp', octaves=3), .55, .7) * .5, .2)
    k.picture('textures/block/town_trunk_end.png', e)
    m = Paint(4, 1, 'town_trunk_foot')
    h = m.cloud(11, 'how high', octaves=5, rough=.7) * 26 + m.cloud(2.5, 'edge', octaves=3) * 9
    m.fill(CUSHION, np.clip(.42 + (m.cloud(2.2, 'moss', octaves=3) - .5) * 1.1 + (h - (32 - m.y)) * .012, 0, 1))
    m.lay(EARTH, step(m.y + (m.cloud(4, 'mud', octaves=3) - .5) * 9, 27.5, 30), .45)
    m.cut(1 - step(h - (32 - m.y) + 1, 0, .6))
    k.picture('textures/block/town_trunk_foot.png', m)
    w = Paint(2, 1, 'town_trunk_root', res=64)
    bark(w)
    w.lift(-.07)
    w.lay(CUSHION, step(w.cloud(14, 'moss', octaves=5), .46, .56) * .85, np.clip(.42 + (w.cloud(4.4, 'ml', octaves=4) - .5) * 1.1, 0, 1))
    w.lay(EARTH, step(w.y / 2 + (w.cloud(8, 'mud', octaves=4) - .5) * 9, 27, 33) * .7, .5)
    k.picture('textures/block/town_trunk_root.png', w)
    q = lambda pts, tex='#bark', uv=None, **more: {'texture': tex, 'points': [[*(num(c) for c in c_), *(uv[i] if uv else (0, 0))] for i, c_ in enumerate(pts)], **more}
    small = ring(8, 8, 5, 5)

    def tube(ring_, y0=0, y1=16, tex='#bark', out: float = 0, skip=()):
        """The sides of an upright one, seen from outside."""
        c = [(8 + (x - 8) * (1 + out / 5), 8 + (z - 8) * (1 + out / 5)) for x, z in ring_]
        return [q([(*(b[0], y1), b[1]), (b[0], y0, b[1]), (a[0], y0, a[1]), (a[0], y1, a[1])], tex) for i, (a, b) in enumerate(zip(c, c[1:] + c[:1])) if i not in skip]

    def lid(ring_, at_, face, **more):
        """The end of one: its eight corners in three pieces."""
        pts = [at_(u, v) for u, v in ring_]
        uv = [(num(u), num(v)) for u, v in ring_]
        out = []
        for i in ((0, 1, 2, 7), (7, 2, 3, 6), (6, 3, 4, 5)):
            i = i if face else i[::-1]
            out.append(q([pts[j] for j in i], '#end', [uv[j] for j in i], **more))
        return out
    bough = ring(8, 8, 3.3, 3.9, .5)                                    # (across, up); higher than wide: its slanting faces look to the side

    def limb(axis, a0, a1):
        """A stretch of a bough. Its sides take the bark whose grain runs along it."""
        out = []
        put = (lambda a, u, v: (a, v, u)) if axis == 'x' else (lambda a, u, v: (u, v, a))
        for i, (a, b) in enumerate(zip(bough, bough[1:] + bough[:1])):
            pts = [put(a0, *a), put(a1, *a), put(a1, *b), put(a0, *b)]
            flat_ = a[1] == b[1]
            n = np.cross(np.subtract(pts[1], pts[0]), np.subtract(pts[2], pts[0]))
            mid = np.mean(pts, 0) - np.array(put((a0 + a1) / 2, 8, 8))
            if n @ mid < 0: pts = pts[::-1]
            out.append(q(pts, '#bark' if flat_ and axis == 'z' else '#along'))
        return out

    def roots(r):
        """Six roots, each a ridge that comes out of the trunk, bends down and goes into the ground; four flat pieces, and two below."""
        out = []
        for i in range(6):
            t = 6.283 * (i + r.uniform(-.24, .24)) / 6
            high, far, wide, bend = r.uniform(5, 9.5), r.uniform(8, 10.2), r.uniform(.46, .6), t + r.uniform(-.24, .24)
            at_ = lambda rr, a, y: np.array((8 + rr * math.cos(a), y, 8 + rr * math.sin(a)))
            top, tip, left, right, mid = at_(4.4, t, high), at_(far, bend, -.2), at_(4.5, t - wide, -.2), at_(4.5, t + wide, -.2), at_(6.4, (t + bend) / 2, high * .36)
            for tri in ((top, mid, left), (left, mid, tip), (top, right, mid), (mid, right, tip)):
                n = np.cross(tri[1] - tri[0], tri[2] - tri[0])
                if n @ (sum(tri) / 3 - np.array((8, -4, 8))) < 0: tri = tri[::-1]
                out.append(q([*tri, tri[2]], '#root', shade=False, ambientocclusion=False))
            for sole in ((left, tip, right), (right, at_(3.3, t, .1), left)):      # the second goes on up to the trunk's own end
                if np.cross(sole[1] - sole[0], sole[2] - sole[0])[1] > 0: sole = sole[::-1]
                out.append(q([*sole, sole[2]], '#root', cullface='down', ambientocclusion=False))
        return out
    names = []
    for n in range(3):
        r = np.random.default_rng(seed_of('town_trunk', n))
        quads = tube(small)
        # Its lower end and its roots' undersides are for where it hangs in the air: a whole block below hides them.
        parts = [{'when': {'down': False}, 'quads': tube(small, 0, 16, '#foot', .1) + roots(r) + lid(ring(8, 8, 5.1, 5.1), lambda u, v: (u, 0, v), True, cullface='down')},
                 {'when': {'up': False}, 'quads': lid(small, lambda u, v: (u, 16, v), False)},
                 {'when': {'east': True}, 'quads': limb('x', 12.4, 16)}, {'when': {'west': True}, 'quads': limb('x', 0, 3.6)},
                 {'when': {'south': True}, 'quads': limb('z', 12.4, 16)}, {'when': {'north': True}, 'quads': limb('z', 0, 3.6)}]
        for ew, ns in (('east', 'south'), ('east', 'north'), ('west', 'south'), ('west', 'north')):
            # Four in a square: what lies between their outer sides is wood too.
            x0, x1 = (10.07, 16) if ew == 'east' else (0, 5.93)
            z0, z1 = (10.07, 16) if ns == 'south' else (0, 5.93)
            z, x = (3, 13)[ns == 'north'], (3, 13)[ew == 'west']
            a = [(x1, 16, z), (x1, 0, z), (x0, 0, z), (x0, 16, z)] if ns == 'south' else [(x0, 16, z), (x0, 0, z), (x1, 0, z), (x1, 16, z)]
            b = [(x, 16, z0), (x, 0, z0), (x, 0, z1), (x, 16, z1)] if ew == 'east' else [(x, 16, z1), (x, 0, z1), (x, 0, z0), (x, 16, z0)]
            when = {ew: True, ns: True, 'west' if ew == 'east' else 'east': False, 'north' if ns == 'south' else 'south': False}
            parts.append({'when': when, 'quads': [q(a), q(b)]})
            lo, hi = (3 if ew == 'east' else 0, 3 if ns == 'south' else 0), (16 if ew == 'east' else 13, 16 if ns == 'south' else 13)
            top = [(lo[0], 15.9, lo[1]), (lo[0], 15.9, hi[1]), (hi[0], 15.9, hi[1]), (hi[0], 15.9, lo[1])]
            # Both ends from within as well: with one of the four gone one sees in there.
            level = lambda y_, order, **more: q([(x_, y_, z_) for x_, _, z_ in top[::order]], '#end', [(num(c[0]), num(c[2])) for c in top[::order]], **more)
            parts.append({'when': {**when, 'up': False}, 'quads': [level(15.9, 1), level(15.9, -1)]})
            parts.append({'when': {**when, 'down': False}, 'quads': [level(.1, o, cullface='down') for o in (-1, 1)]})
        names.append(f'town_trunk_{n}')
        save_kit(k, names[-1], {'particle': 'town_trunk', 'bark': 'town_trunk', 'along': 'town_trunk_side', 'end': 'town_trunk_end', 'foot': 'town_trunk_foot', 'root': 'town_trunk_root'}, {'bark': [2, 4], 'along': [4, 2], 'foot': [4, 1], 'root': [2, 1]}, quads, parts)
    for axis, (lo, hi) in (('x', ('west', 'east')), ('z', ('north', 'south'))):
        at_ = lambda a: (lambda u, v: (a, 16 - v, u)) if axis == 'x' else (lambda u, v: (u, 16 - v, a))
        across = [(u, 16 - v) for u, v in bough]
        parts = [{'when': {lo: False}, 'quads': lid(across, at_(0), axis == 'x')}, {'when': {hi: False}, 'quads': lid(across, at_(16), axis != 'x')}]
        for part in parts:
            for f in part['quads']:
                pts = np.array([c[:3] for c in f['points']], float)
                n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
                if n[0 if axis == 'x' else 2] * (-1 if part['when'].get(lo) is False else 1) < 0: f['points'] = f['points'][::-1]
        save_kit(k, f'town_trunk_{axis}', {'particle': 'town_trunk', 'bark': 'town_trunk', 'along': 'town_trunk_side', 'end': 'town_trunk_end'}, {'bark': [2, 4], 'along': [4, 2]}, limb(axis, 0, 16), parts, alike=('axis',))     # beside one that goes another way it ends
    k.state('town_trunk', {'axis=y': names, 'axis=x': 'town_trunk_x', 'axis=z': 'town_trunk_z'}, False)
    k.json('models/item/town_trunk.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show('town_trunk', *[('town_trunk[axis=y]', 0, y, 0) for y in range(3)], ('town_trunk[axis=x]', 1, 1, 0), ('town_turf', 0, -1, 0), *[('town_trunk[axis=y]', x, y, z) for x in (3, 4) for y in range(3) for z in (0, 1)])
    k.shape('town_trunk', {'axis=y': [[3, 0, 3, 13, 16, 13]], 'axis=x': [[0, 4, 4, 16, 12, 12]], 'axis=z': [[4, 4, 0, 12, 12, 16]]})


def save_kit(k, name: str, textures: dict, sheets: dict, quads=(), parts=(), elements=(), soft: bool = True, alike=()) -> None:
    """A model of our own from cut-out textures; {@code soft}: with the game's soft corners; {@code alike}: what of its state a neighbour must share to be the same."""
    k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout_mipped', **({} if soft else {'ambientocclusion': False}), 'textures': {n: f'{k.ns}:block/{t}' for n, t in textures.items()},
                                        'sheets': sheets, **({'alike': list(alike)} if alike else {}), **({'elements': list(elements)} if elements else {}), **({'quads': list(quads)} if quads else {}), **({'parts': list(parts)} if parts else {})})


@makes('garden_hedge')
def garden_hedge(k):
    """A hedge that was clipped for years and then no more: its sides are still flat, small leaves close together, but shoots stand up from its top and lean out of
    it, its corners and rims have gone ragged, and near the ground it is bare: one sees its stems, and between them the light on the other side."""
    a = Album('garden_hedge', 64, 6, 3, (512, 256))
    small = (1.8, 2.9)
    of = lambda n, w, h, fn: [a.add(fn(), w, h) for _ in range(n)]

    def shoots(count, tall):
        def fn(g, r):
            for j in range(count):
                x = g.w * r.uniform(.14, .86)
                h = g.h * r.uniform(.3, 1) * tall
                lean = (x / g.w - .5) * 7 + r.normal(0, 2)
                shoot(g, r, [(x, g.h), (x + lean * .3, g.h - h * .55), (x + lean, g.h - h)], size=(2.9, 1.7), t=(.2, .7), tn=HEDGE, kind='oval', every=1.7)
            for _ in range(6): mass(g, r, g.w * r.uniform(.12, .88), g.h * r.uniform(.84, .98), g.w * r.uniform(.1, .2), g.h * r.uniform(.1, .22), 44, size=small, t=(.18, .62), tn=HEDGE, kind='oval', hang=-90, open_=70)
        return fn

    def strip(lo, hi, stem=False):
        """A strip of leaves with ragged rims, dark at its foot; {@code stem}: it thins out downwards round a stem that stands on the ground."""
        def fn(g, r):
            cx, wave = g.w / 2, r.random(4) * 6.283
            if stem:
                for _ in range(3): g.stalk([(cx + r.normal(0, 1.6), g.h), (cx + r.normal(0, 1.4), g.h * .7), (cx + r.normal(0, 3), g.h * .35)], r.uniform(.9, 1.6), TWIG, r.uniform(.15, .4))
            upright_ = g.h > g.w
            n = int(g.w * g.h * (.42 if stem else .5))
            for i in range(n):
                x, y, f = r.random(), r.random(), i / n
                if stem: y = y ** 1.5 * .9
                u, v = (x, y) if upright_ else (y, x)                    # across it, along it
                half = .3 + .1 * math.sin(v * 9 + wave[0]) + .06 * math.sin(v * 21 + wave[1]) - (.16 * y if stem else 0)
                if abs(u - .5) > half * (1.05 - .3 * f) or not .05 < v < .95: continue
                t = lo + (hi - lo) * (.45 * f + .55 * (1 - y)) + r.normal(0, .05)
                g.leaf(x * g.w, y * g.h, 90 + 80 * (.5 - x) + r.normal(0, 36), r.uniform(*small), BROWN if r.random() < .004 else HEDGE, t, 'oval')
        return fn
    side = of(4, 18, 12, lambda: bunch(HEDGE, 'oval', .1, .66, size=small, blobs=7, twigs=12, fill=1.5, open_=90))
    top = of(4, 20, 20, lambda: bunch(HEDGE, 'oval', .3, .78, size=small, blobs=11, twigs=12, fill=1.6, open_=100, sky=False))
    wild = [a.add(shoots(n, t), 20, 15) for n, t in ((4, .95), (5, .5), (3, .7))]
    corner, foot = of(2, 9, 19, lambda: strip(.06, .62)), of(2, 9, 19, lambda: strip(.02, .6, True))
    rim = of(3, 20, 9, lambda: strip(.2, .76))
    a.save(k)
    p = Paint(4, 4, 'garden_hedge_deep', res=64)
    p.k = 4
    thicket(p, HEDGE, 'oval', 0, (.04, .36), size=(1.6, 2.6), count=3200, clumps=130, light=(.16, .66), wide=(4, 8))
    k.picture('textures/block/garden_hedge_deep.png', p)
    f = Paint(4, 1, 'garden_hedge_foot', res=64)                        # the lowest block: stems and twigs, leaves only above
    f.k = 4
    g = Growth(f, 'foot')
    r = g.r
    for _ in range(46):
        x, h = r.random() * g.w, r.uniform(16, 31)
        bend = [r.normal(0, 1), r.normal(0, 3.4)]
        width, t = r.uniform(.7, 1.7), r.uniform(.12, .5)
        for dx in (-g.w, 0, g.w): g.stalk([(x + dx, g.h + 1), (x + dx + bend[0], g.h - h * .5), (x + dx + bend[1], g.h - h)], width, TWIG, t)
    for i in range(1300):
        x, y, a_, z, t = r.random() * g.w, g.h * r.random() ** 1.7 * .86, 90 + r.normal(0, 70), r.uniform(1.6, 2.6), .04 + .36 * (i / 1300) + r.normal(0, .05)
        for dx in (-g.w, 0, g.w):
            if -6 < x + dx < g.w + 6: g.leaf(x + dx, y, a_, z, HEDGE, t, 'oval')
    for _ in range(26):
        x, y, a_, up = r.random() * g.w, g.h * r.random() ** 1.5 * .58, r.uniform(4, 8), r.normal(0, .05)
        seed = int(r.integers(1 << 30))
        for dx in (-g.w, 0, g.w): mass(g, np.random.default_rng(seed), x + dx, y, a_, a_ * .7, int(a_ * a_ * .6), size=(1.6, 2.6), t=(.1, .58 + up), tn=HEDGE, kind='oval', open_=90)
    g.done()
    # Behind the leaves it is dark down to where they end; below that one sees through between the stems.
    ends = step(f.y / 2 + (f.cloud(14, 'ends', octaves=4) - .5) * 15, 22.5, 21.5)
    f.lab[..., :3] = np.where((f.alpha > .5)[..., None], f.lab[..., :3], HEDGE(np.full((f.H, f.W), .02)))
    f.lab[..., STROKES] = f.lab[..., 0]
    f.alpha = np.maximum(f.alpha, ends)
    f.lift(-step(f.y, 20, 64) * .06)
    k.picture('textures/block/garden_hedge_foot.png', f)
    names = []
    low = 1.6                                                           # its top is a little under a full block, the leaves reach over it
    bare = 4.7                                                          # and from below it is closed where its leaves end, over the stems
    for n in range(4):
        r = np.random.default_rng(seed_of('garden_hedge', n))
        parts = []

        def flat_(s_, tex, when, out=1.3, b1=16):
            q = [[*(num(c) for c in c_), u, v] for c_, (u, v) in zip(card(s_, 8, b1 / 2, -out, 16, b1), ((0, 0), (0, 16), (16, 16), (16, 0)))]
            return {'when': {s_: False, **when}, 'quads': [{'texture': tex, 'points': q, **({'cullface': s_} if s_ != 'up' else {}), 'shade': False, 'ambientocclusion': False}]}
        pick = lambda of_: of_[int(r.random() * len(of_))]
        put = lambda of_, *at_, both=False: (lambda i: a.quads(card(at_[0], *at_[1:4], *a.size_of(i), *at_[4:]), i, r.random() < .5, both=both))(pick(of_))
        # Its top ends where its sides stand; only towards more of the hedge does it go on to the block's edge.
        spans = {'west': (0, 1.3), 'east': (14.7, 16), None: (1.3, 14.7), 'north': (0, 1.3), 'south': (14.7, 16)}
        for i in ('west', None, 'east'):
            for j in ('north', None, 'south'):
                (x0, x1), (z0, z1) = spans[i], spans[j]
                parts.append({'when': {'up': False, **{s_: True for s_ in (i, j) if s_}}, 'quads': [{'texture': '#deep', 'points': [[x, 16 - low, z, x, z] for x, z in ((x0, z0), (x0, z1), (x1, z1), (x1, z0))], 'shade': False, 'ambientocclusion': False}]})
                parts.append({'when': {'down': False, **{s_: True for s_ in (i, j) if s_}}, 'quads': [{'texture': '#deep', 'points': [[x, bare, z, x, z] for x, z in ((x1, z0), (x1, z1), (x0, z1), (x0, z0))], 'cullface': 'down', 'shade': False, 'ambientocclusion': False}]})
        parts.append({'when': {'up': False}, 'quads': put(top, 'up', 8 + r.uniform(-1, 1), 8 + r.uniform(-1, 1), r.uniform(-.7, .1), r.uniform(0, 360), r.uniform(-6, 6), r.uniform(-6, 6))
                      + put(wild, 'north', 8 + r.uniform(-2, 2), 20.6 + r.uniform(-2, .6), -8 + r.uniform(-3, 3), r.uniform(-5, 5), r.uniform(-38, 38), r.uniform(-8, 8), both=True)
                      + put(wild, 'west', 8 + r.uniform(-2, 2), 20.2 + r.uniform(-2, .6), -8 + r.uniform(-3, 3), r.uniform(-5, 5), r.uniform(-38, 38), r.uniform(-8, 8), both=True)})
        for s_ in ('north', 'south', 'west', 'east'):
            for up in (True, False):
                for down in (True, False): parts.append(flat_(s_, '#deep' if down else '#foot', {'up': up, 'down': down}, b1=16 if up else 16 - low))
            parts.append({'when': {s_: False}, 'quads': put(side, s_, r.uniform(3, 13), r.uniform(8.5, 13), r.uniform(-.6, .1), r.uniform(-14, 14), r.uniform(-8, 8), r.uniform(-5, 11))})
            parts.append({'when': {s_: False, 'up': False}, 'quads': put(rim, s_, 8 + r.uniform(-1, 1), 14.6 + r.uniform(-.5, .5), -1.1 + r.uniform(-.2, .3), r.uniform(-4, 4), (-1 if r.random() < .5 else 1) * r.uniform(3.5, 6), -r.uniform(38, 54))})   # askew: two alike side by side would flicker
        for side_, of_ in ((True, corner), (False, foot)):
            for s_, turn, other in (('north', 45, 'west'), ('north', -45, 'east'), ('south', 45, 'east'), ('south', -45, 'west')):
                # A side's right is where {@link SIDE} says: west of the north side, east of the south.
                at_ = 14.6 if turn > 0 else 1.4
                parts.append({'when': {s_: False, other: False, 'down': side_}, 'quads': put(of_, s_, at_, 9.3 + r.uniform(-.4, .4) if not side_ else 8 + r.uniform(-.5, .5), -1.2 + r.uniform(-.2, .3), r.uniform(-4, 4), turn + r.uniform(-9, 9), r.uniform(-4, 4))})
        names.append(f'garden_hedge_{n}')
        save_kit(k, names[-1], {'particle': 'garden_hedge_deep', 'all': 'garden_hedge', 'deep': 'garden_hedge_deep', 'foot': 'garden_hedge_foot'}, {'deep': [4, 4], 'foot': [4, 1]}, parts=parts, soft=False)
    k.state('garden_hedge', {'': names}, False)
    k.json('models/item/garden_hedge.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show('garden_hedge', *[('garden_hedge', x, 0, z) for x, z in ((0, 0), (1, 0), (2, 0), (3, 0), (3, 1), (3, 2))], ('garden_hedge', 0, 1, 0))


# --- Ground ------------------------------------------------------------------------------------------------------------


def pebbles(p: Paint, key: str, count: int, size, tn: Tone = PEBBLE, t=(.2, .9), shadow: float = .12, where=None) -> np.ndarray:
    """Loose stones, each with its own shade, a lit edge and a shadow; {@code where}: a mask they keep to."""
    r = p.rng('pebbles', key)
    out = np.zeros((p.H, p.W))
    for band in range(5):
        at_ = [(r.random() * p.w, r.random() * p.h, r.uniform(*size), r.random() * 6.3, r.random(5)) for _ in range(count // 5)]
        if where is not None: at_ = [c for c in at_ if where[int(c[1] * SS) % p.H, int(c[0] * SS) % p.W] > r.random()]
        m = p.draw(lambda d, to: [d.polygon([to(x + math.cos(a + i * 1.2566) * z * (.7 + e[i] * .5), y + math.sin(a + i * 1.2566) * z * (.55 + e[i] * .4)) for i in range(5)], fill=255) for x, y, z, a, e in at_])
        p.lift(-np.clip(p.shift(m, .4, .7) - m, 0, 1) * shadow)
        p.lay(tn, m, t[0] + (t[1] - t[0]) * band / 4)
        p.lift(np.clip(m - p.shift(m, .5, .6), 0, 1) * .07)
        out = np.maximum(out, m)
    return out


def fibres(p: Paint, key: str, count: int, length=(6, 26), width=(.35, 1.0), tn: Tone = BROWN, t=(.45, .85), down: float = 0.0, top=None) -> None:
    """Roots that come out of the earth and go back in, thin and pale; {@code down}: how much they hang."""
    r = p.rng('fibres', key)
    for band in range(3):
        lines = []
        for _ in range(count // 3):
            x, y = r.random() * p.w, r.random() * p.h if top is None else r.random() * top
            a, left, pts = r.random() * 6.283 if not down else 1.57 + r.normal(0, .7), r.uniform(*length), [(x, y)]
            while left > 0:
                a += r.normal(0, .42) + (1.57 - a) * down * .2
                x, y = x + math.cos(a) * 1.8, y + math.sin(a) * 1.8
                pts.append((x, y))
                left -= 1.8
            lines.append((pts, r.uniform(*width)))
        m = p.draw(lambda d, to: [d.line([to(*c) for c in pts], fill=255, width=max(2, round(w * SS)), joint='curve') for pts, w in lines])
        p.lift(-np.clip(p.shift(m, .3, .7) - m, 0, 1) * .1)
        p.lay(tn, m * .85, t[0] + (t[1] - t[0]) * band / 2)


def earth(p: Paint, key: str = 'earth', tn: Tone = EARTH, t: float = .46, wide: float = .5) -> None:
    """Dull dark garden earth: clods, crumbs, damp and dry places. {@code tn}: of what; {@code t}: how light; {@code wide}: how much damp and dry differ."""
    n = p.cloud(6, key, 'clods', octaves=5, rough=.66)
    p.fill(tn, np.clip(t + (p.cloud(44, key, 'broad', octaves=3) - .5) * wide + (n - .5) * .55, 0, 1))
    e = step(np.abs(p.cloud(9, key, 'gap', octaves=4) - .5), .035, .005) * step(p.cloud(24, key, 'gaps', octaves=2), .42, .58)
    p.lift(-e * .07)
    p.lift((p.cloud(1.6, key, 'fine', octaves=2) - .5) * .07)


def sward(p: Paint, where: np.ndarray, count: int, key: str, size=(1.6, 3.8), tn: Tone = SWARD, t=(.3, .68), blades: int = 6, dry: float = .06) -> None:
    """Grass trodden flat, seen from above: short blades in tufts, the lowest dark, some gone to straw."""
    r = p.rng('sward', key)
    ys, xs = np.nonzero(where[::SS * 2, ::SS * 2] > .5)
    if not len(ys): return
    at_ = [(xs[i] * 2 + r.random() * 2, ys[i] * 2 + r.random() * 2, r.uniform(*size), r.random() * 6.283) for i in r.integers(0, len(ys), count)]
    light = np.clip(.5 + (p.cloud(26, key, 'light', octaves=3) - .5) * 1.5, 0, 1)
    for band in range(5):
        f = band / 4
        some = [(x, y, a + r.normal(0, 1.1), z * r.uniform(.6, 1.2) * (1.1 - .3 * f)) for x, y, z, a in at_[band::5] for _ in range(blades)]
        for q, tone_, s in ((some[int(len(some) * dry * .5):], tn, 0), (some[:int(len(some) * dry * .5)], STRAW, .0)):
            m = p.draw(lambda d, to: [d.polygon([to(x - math.sin(a) * .42, y + math.cos(a) * .42), to(x + math.cos(a) * z, y + math.sin(a) * z), to(x + math.sin(a) * .42, y - math.cos(a) * .42)], fill=255) for x, y, a, z in q])
            p.lift(-np.clip(p.shift(m, .3, .7) - m, 0, 1) * .085)
            p.lay(tone_, m * (.9 if tone_ is tn else .6), np.clip(t[0] + (t[1] - t[0]) * f + (light - .5) * .3, 0, 1) + s)


def turf(p: Paint) -> None:
    """A yard nobody has mown or walked on for years, seen from above. It repeats: what one would know again (bare spots, tussocks) lies on single blocks instead."""
    earth(p)
    pebbles(p, 'few', 220, (.5, 1.3), t=(.1, .7))
    bare = p.patches(.035, 11, 'bare', edge=.09, octaves=5)
    p.lay(SWARD, (1 - bare * .8) * .8, np.clip(.38 + (p.cloud(4, 'mat', octaves=3) - .5) * .5, 0, 1))
    moss = p.patches(.22, 20, 'moss', edge=.14, octaves=5) * (1 - bare * .5)
    p.lay(CUSHION, moss * .85, np.clip(.56 + (p.cloud(2.4, 'moss light', octaves=3) - .5) * 1.0, 0, 1))
    thin = step(p.cloud(15, 'thin', octaves=4) + bare * .4 + moss * .24, .76, .54)
    sward(p, thin, int(p.w * p.h * .066), 'grass', t=(.3, .75))
    sward(p, 1 - bare * .8, int(p.w * p.h * .011), 'stray', (2.2, 4.8), t=(.4, .8), blades=7, dry=.2)
    r = p.rng('leaves')
    for tn, t, n in ((BROWN, .5, 50), (STRAW, .3, 16), (RED, .5, 10)):
        some = [(r.random() * p.w, r.random() * p.h, r.random() * 6.283, r.uniform(1.0, 1.8)) for _ in range(n)]
        m = p.draw(lambda d, to: [d.polygon([to(x + math.cos(a) * z * 1.3, y + math.sin(a) * z * 1.3), to(x - math.sin(a) * z * .6, y + math.cos(a) * z * .6), to(x - math.cos(a) * z * 1.2, y - math.sin(a) * z * 1.2), to(x + math.sin(a) * z * .6, y - math.cos(a) * z * .6)], fill=255) for x, y, a, z in some])
        p.lift(-np.clip(p.shift(m, .4, .7) - m, 0, 1) * .12)
        p.lay(tn, m * .9, t)


# How high above the ground (sixteenths) lies what is on it, and what goes over its edge to the north, south, west and east. These cross each other and those of the
# ground beside them, and moss and dead leaves lie on them all (.4, .5, .9): each has a height of its own, or they would flicker.
ON_IT = .45
LINE = 6
FRINGE = {'burnt_soil': (.1, .15, .2, .25), 'town_soil': (.55, .6, .65, .7), 'town_turf': (.75, .8, .85, .95)}


def fringe(k, id: str, paint, hang, out_: float = 8, in_: float = 12) -> list[dict]:
    """What lies over the next ground where this one ends: strips four blocks long and {@code out_ + in_} sixteenths deep, painted by {@code
    paint(sheet)}, whose inner side lies far in on this ground itself, so that one never looks in under them. They lie flat and take their light from above the edge;
    under a wall they are left out. Where the ground falls away, {@code hang(sheet)} hangs down over its edge: a strip whose line {@code LINE} texels from its top
    is the edge. It stands upright and shows its front only: a sheet at a slant, or its back, would take its light from inside the block, where there is none.
    Beside a full block it is left out."""
    p = Paint(4, (out_ + in_) / 16, id, 'fringe')
    paint(p)
    sheet_ = Paint(4, 4, id, 'fringe', 'all')
    sheet_.cut(1)
    sheet_.lab[:] = p.lab[p.alpha > .5].mean(0)
    sheet_.lab[:p.H], sheet_.alpha[:p.H] = np.where((p.alpha > .5)[..., None], p.lab, sheet_.lab[:p.H]), p.alpha
    h = Paint(4, 1, id, 'hang')
    hang(h)
    row = slice(p.res * 2 * SS, p.res * 3 * SS)
    sheet_.lab[row], sheet_.alpha[row] = np.where((h.alpha > .5)[..., None], h.lab, h.lab[h.alpha > .5].mean(0)), h.alpha
    k.picture(f'textures/block/{id}_fringe.png', sheet_)
    parts = []
    for side, high in zip(('north', 'south', 'west', 'east'), FRINGE[id]):
        y = num(16 + high)
        (rx, _, rz), _, (ox, _, oz) = SIDE[side]
        for i in range(4):
            # From the block's edge outwards; which piece of the strip goes by where the block stands, so that they go on into one another.
            at_ = lambda a, o: (8 + rx * (a - 8) + ox * (8 + o), y, 8 + rz * (a - 8) + oz * (8 + o))
            q = [[*(num(c) for c in at_(a, o)), num((i * 16 + a) / 4), num(v)] for a, o, v in ((16, out_, 0), (16, -in_, (out_ + in_) / 4), (0, -in_, (out_ + in_) / 4), (0, out_, 0))]
            every = ['x' if rx else 'z', 4, (i if rx + rz > 0 else -i - 1) % 4]
            parts.append({'when': {side: False}, 'every': every, 'quads': [{'texture': '#fringe', 'points': q, 'cullface': 'up', 'shade': False, 'ambientocclusion': False}]})
            top = 16 + LINE / 2
            q = [[num(8 + rx * (a - 8) + ox * (8 + o)), num(top - 16 * d), num(8 + rz * (a - 8) + oz * (8 + o)), num((i * 16 + a) / 4), num(8 + 4 * d)] for a, o, d in ((0, 1.1, 0), (0, 1.1, 1), (16, 1.1, 1), (16, 1.1, 0))]
            if np.cross(np.subtract(q[1][:3], q[0][:3]), np.subtract(q[2][:3], q[0][:3])) @ (ox, 0, oz) < 0: q = q[::-1]
            parts.append({'when': {side: False, 'up': False}, 'every': every, 'quads': [{'texture': '#fringe', 'points': q, 'cullface': side, 'shade': False, 'ambientocclusion': False}]})
    return parts


def ragged(p: Paint, reach=(1.5, 11), in_: float = 24) -> tuple[np.ndarray, np.ndarray]:
    """For a strip of a fringe: how far (texels) each place lies within its outer edge, and within the inner one."""
    d = p.h - in_ - p.y                                                 # outwards from the ground's own edge
    far = reach[0] + (reach[1] - reach[0]) * np.clip((p.cloud(18, 'far', octaves=2) - .5) * 1.7 + .5, 0, 1) + (p.cloud(3.5, 'rag', octaves=3) - .5) * 4
    return far - d, d + in_ - 14 * p.cloud(6, 'in', octaves=3)


def ground(k, id: str, top: Paint, side: Paint, under: Paint, edge: list[dict], over_: list, textures: dict) -> list[str]:
    """The models of a full block of earth: its top and sides, {@code edge} (see {@link fringe}), and on each what one of {@code over_} paints (None: nothing), so
    that no pattern shows. With {@code under} its sides are that where the same ground is on it."""
    k.picture(f'textures/block/{id}.png', top)
    k.picture(f'textures/block/{id}_side.png', side)
    faces = lambda tex: {f: {'texture': tex, 'cullface': f} for f in ('north', 'south', 'west', 'east')}
    box = {'from': [0, 0, 0], 'to': [16, 16, 16]}
    names, up = [], num(16 + ON_IT)
    for n, fn in enumerate(over_):
        quads = []
        if fn:
            sheet_ = f'{id}_over_{n}'
            p = Paint(1, 1, sheet_, wrap=False)
            fn(p)
            k.picture(f'textures/block/{sheet_}.png', p)
            quads = [{'texture': '#over', 'points': [[0, up, 0, 0, 0], [0, up, 16, 0, 16], [16, up, 16, 16, 16], [16, up, 0, 16, 0]], 'cullface': 'up', 'shade': False, 'ambientocclusion': False}]
        more = {'over': f'{id}_over_{n}'} if fn else {}
        parts = [{'when': {'up': False}, 'elements': [{**box, 'faces': faces('#side')}]}, {'when': {'up': True}, 'elements': [{**box, 'faces': faces('#under')}]}] if under else []
        elements = [{**box, 'faces': {'up': {'texture': '#up', 'cullface': 'up'}, 'down': {'texture': '#under' if under else '#side', 'cullface': 'down'}, **({} if under else faces('#side'))}}]
        names.append(f'{id}_{n}')
        save_kit(k, names[-1], {'particle': f'{id}', 'up': id, 'side': f'{id}_side', 'fringe': f'{id}_fringe', **textures, **more}, {'up': [8, 8], 'side': [8, 1 if under else 4], **({'under': [8, 4]} if under else {})}, quads, parts + edge, elements)
    return names


def dug(p: Paint) -> None:
    """Earth cut through: layers, stones, roots. The game takes a fifth to two fifths of the light off a side, and the corner under a step takes more: so it
    is painted lighter than the top by as much, and with less of the dark, or a slope of steps comes out black."""
    earth(p, t=.78, wide=.26)
    p.lift(.045, flat=True)
    p.lift((p.cloud(20, 'layers', octaves=3, stretch=.2) - .5) * .1)
    pebbles(p, 'in it', 300, (.8, 2.2), t=(.1, .75))
    fibres(p, 'roots', 90, down=.5)


@makes('town_soil')
def town_soil(k):
    """Bare garden earth, dark and dull: clods, pebbles, roots, a little moss, some leaves."""
    p = Paint(8, 8, 'town_soil')
    earth(p)
    p.lay(CUSHION, p.patches(.07, 24, 'moss', edge=.1, octaves=5) * .7, np.clip(.36 + (p.cloud(2.4, 'ml', octaves=3) - .5) * .9, 0, 1))
    some = step(p.cloud(30, 'stony', octaves=3), .35, .75)
    pebbles(p, 'grit', 1500, (.4, .9), t=(.1, .7), shadow=.07, where=some)
    pebbles(p, 'pebbles', 420, (.9, 2.1), where=some)
    pebbles(p, 'clods', 500, (.9, 2.4), EARTH, (.35, .8), .1)
    fibres(p, 'roots', 70, (8, 34))
    sward(p, p.patches(.05, 18, 'green', edge=.05, octaves=4), 160, 'few', (1.8, 4.2))
    side = Paint(8, 4, 'town_soil_side')
    dug(side)

    def crumbs_(q):
        earth(q)
        r = q.rng('bits')
        a, b = ragged(q, (.3, 5.5))
        far_ = (q.h - 24 - np.argmin(np.abs(a[:, ::SS]), 0) / SS)
        pebbles(q, 'grit', 120, (.4, .9), t=(.1, .7), shadow=.07)
        some = [(x, q.h - 24 - max(0, far_[int(x)] + r.uniform(-1, 3.2)), r.uniform(.35, 1.0)) for x in r.random(150) * q.w]
        bits = q.draw(lambda d, to: [d.ellipse([*to(x - z, y - z * .8), *to(x + z, y + z * .8)], fill=255) for x, y, z in some])
        q.lift(np.clip(bits - q.shift(bits, .4, .5), 0, 1) * .08)
        q.cut(1 - np.maximum(step(np.minimum(a, b), 0, .5), bits))

    def lumps(q):
        """What crumbles over the edge of a bank: clods, and roots that hang free."""
        earth(q)
        q.lift(.02 - step(q.y, LINE, LINE + 9) * .1)
        r = q.rng('lumps')
        some = [(r.random() * q.w, LINE + abs(r.normal(0, 1.8)) - .6, r.uniform(.6, 2.0)) for _ in range(170)]
        bits = q.draw(lambda d, to: [d.ellipse([*to(x - z, y - z * .7), *to(x + z, y + z * .7)], fill=255) for x, y, z in some])
        q.lift(np.clip(bits - q.shift(bits, .4, .6), 0, 1) * .1)
        rest = step(q.y, LINE - .5, LINE) * step(q.y - 5 * q.cloud(7, 'low', octaves=4), LINE + 1, LINE)
        some = []
        for _ in range(18):
            x, z, b, c = r.random() * q.w, r.uniform(4, 13), r.normal(0, 2), r.normal(0, 1.5)
            some.append(((x, LINE), (x + b, LINE + z * .5), (x + b * .4 + c, LINE + z)))
        roots = q.draw(lambda d, to: [d.line([to(*c) for c in line], fill=255, width=SS) for line in some])
        q.lay(TWIG, roots, .3)
        q.cut(1 - np.maximum(np.maximum(bits, rest), roots))
    edge = fringe(k, 'town_soil', crumbs_, lumps)
    names = ground(k, 'town_soil', p, side, None, edge, [None, _litter(.1, 0), _litter(.5, 4)], {})
    k.state('town_soil', {'': [names[0], names[0], names[1], names[0], names[2]]}, False)
    k.json('models/item/town_soil.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show('town_soil', *[('town_soil', x, y, z) for x in range(3) for z in range(3) for y in range(2) if x + z < 4 - y], *[('weathered_concrete', x, 0, z) for x in range(4) for z in range(4) if x + z >= 4])


def _litter(amount: float, twigs: int, tn=(BROWN, BROWN, STRAW, RED)):
    """A few dead leaves and twigs that lie on the ground."""
    def fn(p):
        g = Growth(p, 'litter')
        r = g.r
        for _ in range(twigs):
            x, y, a, z = r.uniform(6, 26), r.uniform(6, 26), r.random() * 3.14, r.uniform(4, 9)
            bend = r.normal(0, 1.4)
            g.stalk([(x - math.cos(a) * z, y - math.sin(a) * z), (x + bend, y + bend), (x + math.cos(a) * z, y + math.sin(a) * z)], .8, TWIG, .4)
        for _ in range(int(amount * 40)):
            c = tn[int(r.integers(len(tn)))]
            g.leaf(r.uniform(3, 27), r.uniform(3, 27), r.random() * 360, r.uniform(2.2, 3.8), c, r.uniform(.3, .6), 'oval')
        g.done()
    return fn


def _tussock(count: int, tn: Tone = GRASS, straw: float = .15, size=(4.5, 8.5), clover: int = 0):
    """Longer tufts that lie in the lawn, seen from above, each a star of bent blades; clover between them."""
    def fn(p):
        g = Growth(p, 'tussock')
        r = g.r
        for _ in range(clover):
            x, y = 16 + r.normal(0, 5), 16 + r.normal(0, 5)
            if not 3 < x < 29 or not 3 < y < 29: continue
            for i in range(3): g.leaf(x, y, i * 120 + r.random() * 60, r.uniform(1.4, 2.0), CUSHION, r.uniform(.45, .85), 'heart')
        spots = [(r.uniform(9, 23), r.uniform(9, 23), r.uniform(*size)) for _ in range(count)]
        for band in range(4):
            for x, y, z in spots:
                for _ in range(7):
                    a, q = r.random() * 6.283, z * r.uniform(.6, 1.05) * (1.1 - .16 * band)
                    c, d = math.cos(a), math.sin(a)
                    tx, ty = x + c * q, y + d * q * .95
                    if not 1 < tx < 31 or not 1 < ty < 31: continue
                    col = STRAW if r.random() < straw else tn
                    t = .26 + .1 * band + r.normal(0, .04)
                    mx, my = x + c * q * .5, y + d * q * .5
                    g.poly([(x, y), (mx - d * .55, my + c * .55), (tx, ty)], g.colour(col, t))
                    g.poly([(x, y), (mx + d * .55, my - c * .55), (tx, ty)], g.colour(col, t + .07))
        g.done()
    return fn


def _worn(p: Paint) -> None:
    """A spot where the turf is gone: earth and a few stones, the grass round it leaning in over its rim."""
    earth(p)
    pebbles(p, 'grit', 60, (.4, 1.2), t=(.1, .75), shadow=.08)
    p.lift(.035)
    r = p.rng('rim')
    wave = r.random(4) * 6.283
    a = np.arctan2(p.y - 16, p.x - 16)
    far = np.hypot(p.x - 16, (p.y - 16) * 1.1) - (8.4 + 2.2 * np.sin(2 * a + wave[0]) + 1.3 * np.sin(3 * a + wave[1]) + .9 * np.sin(5 * a + wave[2])) - (p.cloud(4, 'rag', octaves=4) - .5) * 7
    for band in range(3):
        some = []
        for _ in range(60):
            t, i = r.random() * 6.283, 0
            c, d = math.cos(t), math.sin(t)
            while i < 13 and far[int((16 + d * i) * SS), int((16 + c * i) * SS)] < -.5: i += .5
            z, w = r.uniform(1.6, 4), t + math.pi + r.normal(0, .7)
            some.append((16 + c * (i + .4), 16 + d * (i + .4), w, z))
        m = p.draw(lambda d_, to: [d_.polygon([to(x - math.sin(q) * .45, y + math.cos(q) * .45), to(x + math.cos(q) * z, y + math.sin(q) * z), to(x + math.sin(q) * .45, y - math.cos(q) * .45)], fill=255) for x, y, q, z in some])
        p.lift(-np.clip(p.shift(m, .3, .7) - m, 0, 1) * .09)
        p.lay(SWARD, m * .95, .34 + .16 * band)
        far = np.where(m > .5, np.minimum(far, -.6), far)
    p.cut(step(far, -.6, 0))


@makes('town_turf')
def town_turf(k):
    """Ground gone to grass: trodden and grey green, mossy where it is damp, bare in spots; at its edge the grass lies over what is next to it."""
    p = Paint(8, 8, 'town_turf')
    turf(p)
    under = Paint(8, 4, 'town_soil_side')
    dug(under)
    side = under.crop(0, 0, 256, 32, 'town_turf', 'side')
    side.wrap = True
    high = 11 + side.cloud(9, 'rim', octaves=4, rough=.6) * 17
    fibres(side, 'under the grass', 90, (5, 16), (.3, .7), t=(.4, .8), down=1, top=8)
    side.lay(EARTH, step(high + 3.5 - side.y, 0, 3) * .6, .36)
    side.lay(SWARD, step(high - side.y, 0, .8), np.clip(.34 + (side.cloud(2, 'g', octaves=2, stretch=3) - .5) * .8 - side.y * .012, 0, 1))
    r = side.rng('blades')
    for band in range(4):
        some = [(r.random() * side.w, r.uniform(-1, 15), r.normal(0, 1.8), r.uniform(5, 11)) for _ in range(300)]
        m = side.draw(lambda d, to: [d.polygon([to(x - .5, y), to(x + dx, y + z), to(x + .5, y)], fill=255) for x, y, dx, z in some])
        m = m * (side.y < 30)
        side.lift(-np.clip(side.shift(m, .4, .8) - m, 0, 1) * .1)
        side.lay(SWARD, m * .95, .28 + .15 * band)

    def over_edge(q):
        q.fill(SWARD, np.clip(.38 + (q.cloud(4, 'mat', octaves=3) - .5) * .5, 0, 1))
        moss = q.patches(.25, 20, 'moss', edge=.12, octaves=5)
        q.lay(CUSHION, moss * .85, np.clip(.56 + (q.cloud(2.4, 'moss light', octaves=3) - .5) * 1.0, 0, 1))
        a, b = ragged(q)
        m = np.minimum(a, b)
        sward(q, np.ones_like(m), int(q.w * q.h * .07), 'grass', t=(.3, .75))
        keep = step(m, 0, .5)
        # Blades that lie out over the edge.
        r = q.rng('blades')
        rim_ = np.argmin(np.abs(a[:, ::SS]), 0) / SS
        for band in range(4):
            some = []
            for _ in range(150):
                x, t = r.random() * q.w, -1.5708 + r.normal(0, .75)
                y, z = rim_[int(x)] + r.uniform(0, 2.5), r.uniform(1.8, 4.6)
                some.append((x, y, x + math.cos(t) * z, max(.4, y + math.sin(t) * z), math.sin(t) * .45, math.cos(t) * .45))
            c = q.draw(lambda d, to: [d.polygon([to(x - u, y + v), to(tx, ty), to(x + u, y - v)], fill=255) for x, y, tx, ty, u, v in some]) * (q.y < q.h - 24)
            q.lift(-np.clip(q.shift(c, .3, .7) - c, 0, 1) * .08)
            q.lay(SWARD, c * .95, .36 + .12 * band)
            keep = np.maximum(keep, c)
        q.cut(1 - keep)

    def blades(q):
        """Grass that hangs over the edge of a bank, in tufts, long and short; a little of it stands up above the edge."""
        q.fill(SWARD, .2)
        q.cut(1)
        r = q.rng('blades')
        long_ = lambda x, c=q.cloud(13, 'long', octaves=3)[0]: .35 + 1.3 * step(c[int(x * SS) % c.size], .3, .7)
        for band in range(12):
            some = []
            for _ in range(74):
                x, up = r.random() * q.w, band > 3 and r.random() < .2
                z = r.uniform(1.6, LINE - .5) if up else r.uniform(4, 13) * long_(x) * (1 - .035 * band)
                bend, y = r.normal(0, .34) * z, LINE + (r.uniform(-.7, .9) if up or r.random() < .5 else r.uniform(0, 4) * long_(x))
                some.append((x, y, x + bend * .3, y + (-z if up else z) * .55, x + bend, max(.5, min(q.h - .5, y + (-z if up else z))), r.uniform(.4, .7)))
            m = q.draw(lambda d, to: [d.polygon([to(x - w, y), to(mx - w * .8, my), to(tx, ty), to(mx + w * .8, my), to(x + w, y)], fill=255) for x, y, mx, my, tx, ty, w in some])
            q.lift(-np.clip(q.shift(m, .5, .5) - m, 0, 1) * .13)
            q.lay(SWARD, m, np.clip(.14 + .045 * band + r.uniform(-.13, .13) - np.clip(q.y - LINE, 0, 20) * .01, 0, 1))
            q.alpha = np.maximum(q.alpha, m)
    edge = fringe(k, 'town_turf', over_edge, blades)
    names = ground(k, 'town_turf', p, side, under, edge, [None, _tussock(3, SWARD, .06), _tussock(2, SEDGE, .2), _tussock(1, SWARD, .06, clover=26), _litter(.22, 1), _worn, _worn], {'under': 'town_soil_side'})
    k.state('town_turf', {'': [names[i] for i in (0, 1, 0, 2, 3, 1, 4, 0, 5, 2, 0, 1, 0, 3, 6, 4, 2)]}, False)
    k.json('models/item/town_turf.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show('town_turf', *[('town_turf', x, y, z) for x in range(3) for z in range(3) for y in range(2) if x + z < 4 - y], *[('weathered_concrete' if x > z else 'town_soil', x, 0, z) for x in range(4) for z in range(4) if x + z >= 4])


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
    s.quad(flat(x0, z0, x1, z1, y), seed if seed in ('clay', 'chips') else 'crumbs', on, name=f'crumbs {seed}')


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
    s.quad([(16, 16, 15.9), (16, 0, 15.9), (0, 0, 15.9), (0, 16, 15.9)], 'crumbs', spall, shade=False, name='spall')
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
        s.quad([(5.45, -.26, 3.45), (5.45, -.26, 9.4), (12, -.26, 9.4), (12, -.26, 3.45)], 'sheet', paper, both=True, shade=False, name='paper')
    k.prop('wood_debris', s, shape=[(1, 0, 2, 15, 4, 14)])


# --- Marks on floors and walls -----------------------------------------------------------------------------------------


class Soft:
    """A picture whose half-clear parts stay so."""

    def __init__(self, p: Paint):
        self.p = p

    def image(self, **kw):
        return self.p.image(**{**kw, 'hard': False})

    def maps(self, dark=None):
        return self.p.maps(dark)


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
    p.lab, p.alpha = p.lab[..., :3] * (1 - w) + c * w, a
    p.be(getattr(tn, 'of', None), m)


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
        s.quad(flat(0, 0, 16, 16, .1), 'soot', soft(core), shade=False, name='core')
        with s.only(east=True): s.quad(flat(9, .8, 23, 15.2, .16), 'soot', soft(lambda p, v=v: soot(p, ('e', v), .98, .94)), shade=False, name='east')
        with s.only(south=True): s.quad(flat(.8, 9, 15.2, 23, .22), 'soot', soft(lambda p, v=v: soot(p, ('s', v), .94, .98)), shade=False, name='south')
        with s.only(east=True, south=True): s.quad(flat(10, 10, 22, 22, .28), 'soot', soft(lambda p, v=v: soot(p, ('c', v), .98, .98)), shade=False, name='corner')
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
        p.fill('#808782').be('glass')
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
        p.fill('#666661')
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
        s.quad(flat(0, 0, 16, 16, .1), 'shards', soft(bits), shade=False, name='bits')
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
        s.quad(flat(0, 0, 16, 16, .08), 'sheet', soft(shade), shade=False, name='shade')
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
