"""The roofs of the hot spring inns under a winter's snow: grey tiles, of which only the edges look out, dark rafters below, and one soft white sheet over all of it.

Three blocks, that go together:

  a gentle roof   {@code roof_snow_slope}, one up for two along: a low piece and a high one make a step. It is thin, boards on rafters, so that an eave or a gable
                  that stands out over a wall is a roof there too and no staircase. Let it stand out by one block at least where it ends beside a gable
  a steep one     {@code roof_snow_stairs[half=bottom]}, at 45 degrees, facing the way it climbs; its eave is {@code half=top}, one lower and one further out than the
                  lowest of them, facing the same way: that climbs half as steeply, which makes the curve
  flat            {@code roof_snow}

All is first made climbing south (z grows with the height), then turned ({@code Face} in town.py). A piece knows only whether the same block facing the same way lies
beside it. So the slope that runs into a hip, which faces another way, has the finished edge of a gable there as well: all of that lies inside the hip, and what hangs
below the boards looks like one more rafter. Nor does it know what stands under it: over a gable's wall, that climbs in steps, lay {@code slope=*_gable}, which is boarded
up to the roof on both sides; the steep one does that by itself."""
from __future__ import annotations

import math

import numpy as np

from ..surface import Paint, Tone, from_lab, step
from . import makes
from .shrine import OLDWOOD, planar
from .snow import SNOW, swept
from .town import BY, KAWARA, Face, at, bar, grouped, tex

RING = ('south', 'west', 'north', 'east')                               # each is the next one's left
FRONT = 'west'                                                          # climbing that way, a piece shows its covering in a slot


def dimmed(lo: float, hi: float) -> Tone:
    """SNOW with its own hues, from its shadows to what lies in plain light, its lightness from {@code lo} to {@code hi}."""
    lab = SNOW(np.linspace(0, .6, 6))
    lab[:, 0] = lo + (hi - lo) * (lab[:, 0] - lab[0, 0]) / (lab[-1, 0] - lab[0, 0])
    return Tone(*('#%02x%02x%02x' % tuple(int(round(v * 255)) for v in c) for c in from_lab(lab)), of='snow')


BRIGHT = .85                                                            # no snow up here is lighter: two steps under the ground's, as light as most of the porch's
DUSK = .73
LAIN = dimmed(DUSK, BRIGHT)
TILES, FOOT = 3.0, .2                                                   # how high the tiles reach over the boards, and where they begin
OFF = .1                                                                # how far inside of the block's border a gable's boards stand
HAIR = .08                                                              # so far apart two faces lie that would flicker in one plane
DEEP, WIDE, BEAMS = 2.4, 1.8, (4.0, 12.0)                               # the rafters: how far they hang below the boards, how wide, where
ROLL = ((3.0, 1.8), (3.7, 3.1), (2.5, 4.8), (0, 5.4))                   # the snow on the ridge: how far from its middle, how high over the slopes' snow
COMB = 3.0                                                              # half the width of the ridge's courses of tiles, under it


# --- Shapes ------------------------------------------------------------------------------------------------------------


class Roof:
    """A piece whose boards go from {@code base} at z = 0 up by {@code rise} a sixteenth; {@code high}: how far over them the snow's face lies, at the low edge and at the
    high one."""
    hair = HAIR                                                         # how high over the boards what closes the piece ends
    roll = property(lambda self: 'low' if self.base < 8 else 'high')    # which part of the snow on a hip

    def __init__(self, rise: float, base: float, high=(7.5, 7.5)):
        self.rise, self.base, self.high = rise, base, high

    def line(self, t: float, up: float = 0.0) -> float:
        return self.base + self.rise * t + up

    def top(self, t: float, up: float = 0.0) -> float:
        a, b = self.high
        return self.line(t, a + (b - a) * t / 16 + up)

    # -- its parts, from x0 to x1
    def snow(self, x0=0.0, x1=16.0) -> list[Face]:
        return [Face([(x0, self.top(16), 16), (x0, self.top(0), 0), (x1, self.top(0), 0), (x1, self.top(16), 16)], '@', (0, 1, -self.rise))]

    def lip(self) -> list[tuple]:
        """The eave's outline (z, y), from the snow's face round to the boards. All of it lies under that face drawn on, so the course below hides it."""
        r, t = self.rise, self.top(0)
        return [(0, t), (-1.3, t - 1.3 * r - .5), (-2.0, t - 2 * r - 2.3), (-1.0, self.line(0, TILES)), (-1.0, self.line(0, FOOT)), (0, self.line(0, self.hair))]

    def eave(self, x0=0.0, x1=16.0) -> list[Face]:
        p = self.lip()
        front = 'front' if self.base < 8 else 'front_high'
        return [Face([(x1, y0, z0, U(x1 + 4), .6), (x1, y1, z1, U(x1 + 4), 3), (x0, y1, z1, U(x0 + 4), 3), (x0, y0, z0, U(x0 + 4), .6)], look, (0, z0 - z1, y1 - y0)) for (z0, y0), (z1, y1), look in zip(p, p[1:], ('brow', front, front, front, '%'))]

    def boards(self, x0=0.0, x1=16.0) -> list[Face]:
        """With a cullface they are lit as the room below, not as the sky above; but on a wall they are not there, so there is a second face a hair higher, on which
        all that closes the piece ends."""
        return [Face([(x0, self.line(16, up), 16), (x0, self.line(0, up), 0), (x1, self.line(0, up), 0), (x1, self.line(16, up), 16)], '%', (0, -1, self.rise), cull) for up, cull in ((0, 'down'), (HAIR, None))]

    def beams(self, end: bool, at_=BEAMS) -> list[Face]:
        out, z = [], .1 if end else 0                                   # on a wall their ends are inside of it
        a, b, w = self.line(z), self.line(16), WIDE / 2
        for x in at_:
            for s in (-1, 1):
                out.append(Face([(x + s * w, b, 16, 0, U(12)), (x + s * w, a, z, U(16 - z), U(12)), (x + s * w, a - DEEP, z, U(16 - z), U(12 + DEEP)), (x + s * w, b - DEEP, 16, 0, U(12 + DEEP))], 'trim', (s, 0, 0), 'down'))
            out.append(Face([(x - w, b - DEEP, 16, U(16), U(12.2)), (x - w, a - DEEP, z, U(32 - z), U(12.2)), (x + w, a - DEEP, z, U(32 - z), U(12.2 + WIDE)), (x + w, b - DEEP, 16, U(16), U(12.2 + WIDE))], 'trim', (0, -1, self.rise), 'down'))
            if end:
                out.append(Face([(x + w, a, z, U(1), U(15.5)), (x + w, a - DEEP, z, U(1), U(15.5 + DEEP)), (x - w, a - DEEP, z, U(1 + WIDE), U(15.5 + DEEP)), (x - w, a, z, U(1 + WIDE), U(15.5))], 'trim', (0, 0, -1), 'down'))
        return out

    def section(self, pts, axis: str, at_: float, out, top) -> list[Face]:
        """A cut through it: snow, tiles, wood, by how deep a corner lies under the snow's face there ({@code top}). Points are (along, y)."""
        scale, first = 10.2 / (self.high[0] + DEEP), min(a for a, _ in pts)
        return [Face([(*((at_, y, a) if axis == 'x' else (a, y, at_)), U(a - first), U(min(10.4, max(0, top(a) - y) * scale))) for a, y in pts], 'trim', out)]

    def front(self, x0=0.0, x1=16.0) -> list[Face]:
        """The low edge cut off, where it is no eave."""
        return [Face([(x1, self.top(0), 0), (x1, self.line(0, self.hair), 0), (x0, self.line(0, self.hair), 0), (x0, self.top(0), 0)], 'front' if self.base < 8 else 'front_high', (0, 0, -1))]

    def back(self, ridge: float = 0.0) -> list[Face]:
        """The high edge, with the ends of the rafters."""
        t = self.top(16)
        out = self.section([(0, t + ridge), (0, self.line(16, self.hair)), (16, self.line(16, self.hair)), (16, t + ridge)], 'z', 16, (0, 0, 1), lambda a: t)
        y, w = self.line(16), WIDE / 2
        return out + [Face([(x - w, y, 16, U(1), U(15.5)), (x - w, y - DEEP, 16, U(1), U(15.5 + DEEP)), (x + w, y - DEEP, 16, U(1 + WIDE), U(15.5 + DEEP)), (x + w, y, 16, U(1 + WIDE), U(15.5))], 'trim', (0, 0, 1), 'down') for x in BEAMS]

    def side(self, west: bool, eave: bool = False) -> list[Face]:
        """The cut through a corner piece beside which nothing goes on."""
        x, s = (0, -1) if west else (16, 1)
        cut = self.section([(0, self.top(0)), (0, self.line(0, self.hair)), (16, self.line(16, self.hair)), (16, self.top(16))], 'x', x, (s, 0, 0), self.top)
        return cut + (self.nose(x, s) if eave else [])

    def nose(self, x: float, s: int, z1: float = 0) -> list[Face]:
        """The eave's end, up to {@code z1}: in two, for it is hollow between snow and tiles."""
        p = [(z or z1, y) for z, y in self.lip()]
        return [f for q in (p[:4], [p[0], *p[3:]]) for f in self.section(q, 'x', x, (s, 0, 0), lambda a: self.top(0))]

    def verge(self, west: bool, low: bool) -> list[Face]:
        """The finished edge over a gable: the snow rolls over it, under that a barge board as deep as the rafters. {@code low}: its end is over an eave."""
        x, s = (0.0, -1) if west else (16.0, 1)
        out, plank, in_, d = x + 1.6 * s, x + 1.08 * s, x - .5 * s, 1.35     # in_: well behind where such an edge ends, for on a hip one may cross another's, and before the timbers of a wall it dies against (inn_walls.POST)
        u = (lambda z: U(z)) if west else (lambda z: U(16 - z))
        t, l = self.top, self.line
        along = lambda xa, ya, xb, yb, look, n, va=0.0, vb=0.0: Face([(xa, ya(0), 0, u(0), va), (xb, yb(0), 0, u(0), vb), (xb, yb(16), 16, u(16), vb), (xa, ya(16), 16, u(16), va)], look, n)
        faces = [along(x, t, out, lambda z: t(z, -d), 'trim', (s * .5, 1, 0), U(.2), U(1.6)),
                 along(out, lambda z: t(z, -d), plank, lambda z: l(z, TILES - .2), 'trim', (s, -.1, 0), U(19), U(22.6)),
                 along(plank, lambda z: l(z, TILES - .2), plank, lambda z: l(z, -DEEP), 'trim', (s, 0, 0), U(23), U(28.2)),
                 along(plank, lambda z: l(z, -DEEP), in_, lambda z: l(z, -DEEP), 'trim', (0, -1, self.rise), U(27.2), U(28.2)),
                 along(in_, lambda z: l(z, HAIR), in_, lambda z: l(z, -DEEP), 'trim', (-s, 0, 0), U(12), U(12 + DEEP))]
        end = lambda z: [(in_, t(z)), (out, t(z, -d)), (plank, l(z, TILES - .2)), (plank, l(z, -DEEP)), (in_, l(z, -DEEP))]
        for z, w in ((-.05, -1), (16.05, 1)):                           # a hair out, for a wall or a hip may have a face in line with where it ends
            faces += self.section(end(z), 'z', z, (0, 0, w), lambda a, z=z: t(z))
        return [g for f in faces for g in planar(f)] + (self.nose(x - .06 * s, s, -.05) if low else [])

    def gable(self) -> list[Face]:
        """What a piece on a gable's wall has instead of its boards and rafters: it is closed all round, from the wall up to the roof's own, with boards on both sides. On a wall
        its floor is not drawn, nor what the next step of that hides. The boards at its sides have no cullface: the game would take them for hidden by the piece that stands out
        beside it, which has the same outline and is thin."""
        a, b = self.line(0, self.hair), self.line(16, self.hair)
        faces = [Face([(x, 0, 0), (x, 0, 16), (x, b, 16), (x, a, 0)], 'gable', (s, 0, 0)) for x, s in ((OFF, -1), (16 - OFF, 1))]
        ends = [Face([(0, 0, z), (16, 0, z), (16, y, z), (0, y, z)], 'gable', (0, 0, s), side) for z, y, s, side in ((0, a, -1, 'north'), (16, b, 1, 'south')) if y > 1]
        return faces + ends + [Face([(0, 0, 16), (0, 0, 0), (16, 0, 0), (16, 0, 16)], '%', (0, -1, 0), 'down')]

    def comb(self, z: float, half: bool) -> list[Face]:
        """The ridge along x over z: courses of flat tiles, snow over them; and where it ends the tile that closes it, a thick plate with a boss."""
        y, out = self.top(z), []
        low = y - COMB * self.rise - .4
        rows = [(COMB, low - y, *ROLL[0], 'trim', (28.4, 32)), (*ROLL[0], *ROLL[1], 'trim', (19, 21.8)), (*ROLL[1], *ROLL[2], '@', (0, 0)), (*ROLL[2], *ROLL[3], '@', (0, 0))]
        for turn in (0,) if half else (0, 2):
            side = [Face([(16, y + h1, z - a1, 0, U(v0)), (16, y + h0, z - a0, 0, U(v1)), (0, y + h0, z - a0, U(16), U(v1)), (0, y + h1, z - a1, U(16), U(v0))], look, (0, a0 - a1, h0 - h1)) for a0, h0, a1, h1, look, (v0, v1) in rows]
            for x, s, name in ((0, -1, 'west'), (16, 1, 'east')):
                a, b, w, h, g = x + 1.2 * s, x - .5 * s, 4.4, y + 6.4, low - .8
                f = [Face([(c, h, z - w, 8 - w, 0), (c, g, z - w, 8 - w, h - g), (c, g, z, 8, h - g), (c, h, z, 8, 0)], 'boss', (o, 0, 0)) for c, o in ((a, s), (b, -s))]
                f += [Face([(a, h, z - w, .5, 0), (a, g, z - w, .5, h - g), (b, g, z - w, 2.2, h - g), (b, h, z - w, 2.2, 0)], 'boss', (0, 0, -1)), Face([(a, h, z - w), (a, h, z), (b, h, z), (b, h, z - w)], '@', (0, 1, 0))]
                if half: f.append(Face([(a, h, z - .1, .5, 0), (a, g, z - .1, .5, h - g), (b, g, z - .1, 2.2, h - g), (b, h, z - .1, 2.2, 0)], 'boss', (0, 0, 1)))
                side += when({name: False}, f)
            out += [f.turned(turn) for f in side]
        return out

    # -- whole pieces
    def straight(self, last: str = '', eave: bool | None = None, gable: bool = False) -> list[Face]:
        """{@code last}: '_edge', at the top, half the ridge with it; '_ridge': both slopes and the whole of it. {@code gable}: it lies on a gable's wall."""
        low = self.base < 8 if eave is None else eave
        faces = self.snow() + (self.eave() if low else self.front()) + (self.gable() if gable else self.boards() + self.beams(low))
        for name in ('west', 'east'): faces += when({name: False}, self.verge(name == 'west', low))
        if last == '_ridge':
            half = [g for f in faces if (g := f.cut((0, 1), 8))]
            return half + [f.turned(2) for f in half] + self.comb(8, False)
        back = self.back(ROLL[-1][1] if last else 0)[:1 if gable else None]
        return faces + back + (self.comb(16, True) if last else [])

    def corner(self, inner: bool, eave: bool | None = None) -> list[Face]:
        """Two slopes, one climbing south and one east, that meet along the diagonal: a hip, or a valley if {@code inner}."""
        low = self.base < 8 if eave is None else eave
        far = (-3, 19)
        k = -1 if inner else 1
        long = BEAMS[:1] if inner else BEAMS[1:]
        south = self.snow() + ([] if inner else self.eave(*far) if low else self.front(*far)) + self.boards(*(far if not inner else ()))
        east = [f.turned(3) for f in south + self.beams(low and not inner, BEAMS[1:] if inner else BEAMS[:1])]
        south = south + self.beams(low and not inner, long)
        faces = [h for g in south if (h := g.cut((-k, k))) and (h := h.cut((1, 0), 16))] + [h for g in east if (h := g.cut((k, -k))) and (h := h.cut((0, 1), 16))]
        for f in faces: f.look = f.look.replace('@', 'south').replace('%', 'ns')
        side = lambda a, b: self.side(a, low and not inner) + [f.turned(3) for f in self.side(b, low and not inner)]
        if inner:
            back = self.back()
            faces += back + [f.turned(3) for f in back] + side(True, False)
        else:
            faces += side(False, True) + self.hip()
        return faces + self.spine()

    def hip(self) -> list[Face]:
        """The snow over a hip, a low soft roll. A low piece may be the lowest: there it grows out of a point. The roll of the high piece below any other low one goes on over
        that and runs out in its turn."""
        wide, slim, up, c = 3.2, .8, .7, math.sqrt(.5)
        fall = (self.top(16) - self.top(0)) / 16
        foot = -wide * c * fall - .25                                   # a little under the slopes
        at_ = lambda z, w, y: (z + w * c, self.top(0) + fall * z + y, z - w * c)
        ring = lambda z: [at_(z, wide, foot), at_(z, slim, up), at_(z, -slim, up), at_(z, -wide, foot)]
        tip = lambda z: [at_(z, 0, -.25)] * 4
        rows = {'low': [(.4, tip), (4.4, ring), (16, ring)], 'high': [(0, ring), (20.4, ring), (25, tip)], 'all': [(0, ring), (16, ring)]}[self.roll]
        out = []
        for (z0, a), (z1, b) in zip(rows, rows[1:]):
            p, q = a(z0), b(z1)
            for i, j, look, n, v0, v1 in ((0, 1, 'flank', (0, 1, -1), 3.4, .6), (1, 2, 'crest', (0, 1, 0), .5, 1.1), (3, 2, 'flank', (-1, 1, 0), 3.4, .6), (0, 3, 'flank', (0, -1, 0), .5, 1.1)):
                corners = [(*q[i], U(z1), v0), (*p[i], U(z0), v0), (*p[j], U(z0), v1), (*q[j], U(z1), v1)]
                if a is tip: corners.pop(2)
                if b is tip: corners.pop(3)
                out.append(Face(corners, look, n))
        for (z, r), s in ((rows[0], -1), (rows[-1], 1)):
            if r is ring: out.append(Face([(*q, U(8 + 2 * i), v) for i, (q, v) in enumerate(zip(r(z), (3.4, .6, .6, 3.4)))], 'flank', (s, 0, s)))
        return out

    def spine(self) -> list[Face]:
        """The rafter under the joint."""
        d = -DEEP - .3
        faces = bar((0, self.line(0), 0), (16, self.line(16), 16), [(1.2, .4), (1.2, d), (-1.2, d), (-1.2, .4)], 'trim', ends=(False, False))
        for f in faces:
            f.cull, first = 'down', min(q[3] for q in f.p)
            for q in f.p: q[3], q[4] = U(q[4]), U(12 + (DEEP if q[3] > first + .1 else 0))
        return faces


class Eave(Roof):
    """The stairs upside down: half as steep, up to where the lowest of the others begins. To the game the upper half of such stairs is a slab that keeps the light out of the
    whole block, so its snow is lit as the block above."""

    roll = 'low'

    def __init__(self):
        super().__init__(.5, 8, (7.5, 9.0))

    def snow(self, x0=0.0, x1=16.0) -> list[Face]:
        faces = super().snow(x0, x1)
        for f in faces: f.cull = 'up'
        return faces


class Steep(Roof):
    """The stairs. In the middle of a roof one is filled down to the ground, for the game leaves out what stands behind and below stairs; where a row ends it is a roof of
    boards on rafters, and what is filled beside it has its side boarded."""
    hair, roll = 0.0, 'all'

    def __init__(self):
        super().__init__(1.0, 0.0, (9.0, 9.0))

    def under(self) -> list[Face]:
        return [Face([(0, 0, 16), (0, 0, 0), (16, 0, 0), (16, 0, 16)], '%', (0, -1, 0), 'down')]

    def wall(self, west: bool) -> list[Face]:
        """The filled part's side, to the west or to the east."""
        x, s = (0, -1) if west else (16, 1)
        u = (lambda z: z) if west else (lambda z: 16 - z)
        return [Face([(x, y, z, u(z), 16 - y) for z, y in ((0, 0), (16, 0), (16, 16))], 'gable', (s, 0, 0))]

    def tall(self) -> list[Face]:
        return [Face([(0, 16, 16), (0, 0, 16), (16, 0, 16), (16, 16, 16)], 'gable', (0, 0, 1), 'south')]

    def straight(self, last: str = '', eave: bool | None = None) -> list[Face]:
        faces = self.snow() + self.eave() + self.back()[:1] + when({'west': True, 'east': True}, self.under() + self.tall())
        thin = lambda: self.boards() + self.beams(False) + self.back()[1:]
        faces += when({'west': False}, thin() + self.verge(True, True)) + when({'west': True, 'east': False}, thin()) + when({'east': False}, self.verge(False, True))
        # the side of the next one, which is filled
        plug = lambda west: [Face([(16 - q[0], q[1], min(q[2], 15.95), *q[3:]) for q in f.p], f.look, f.out) for f in self.wall(west)]
        return faces + when({'west': False, 'east': True}, plug(True)) + when({'west': True, 'east': False}, plug(False))

    def corner(self, inner: bool, eave: bool | None = None) -> list[Face]:
        k = -1 if inner else 1
        south = self.snow() + ([] if inner else self.eave(-3, 19))
        east = [f.turned(3) for f in south]
        faces = [h for g in south if (h := g.cut((-k, k))) and (h := h.cut((1, 0), 16))] + [h for g in east if (h := g.cut((k, -k))) and (h := h.cut((0, 1), 16))]
        for f in faces: f.look = f.look.replace('@', 'south')
        whole = lambda a: self.side(a, not inner) + self.wall(a)
        if inner:
            back = self.back()[:1] + self.tall()
            faces += back + [f.turned(3) for f in back] + whole(True) + [f.turned(3) for f in whole(False)]
        else:
            faces += whole(False) + [f.turned(3) for f in whole(True)] + self.hip()
        return faces + [Face(f.p, 'ns', f.out, f.cull) for f in self.under()]


def when(where: dict, faces: list[Face]) -> list[Face]:
    for f in faces: f.when = {**f.when, **where}
    return faces


U = lambda v: v / 2                                                     # from sixteenths to the uv of the trim's sheet, two blocks wide and high
STRIPS = {'brow': 0, 'crest': 8, 'flank': 8}                            # where on the sheet of plain snow, on the sunny side; the lee one's lies four lower
LAID = {'ns': (4, 4), 'ew': (4, 4), 'gable': (8, 8), 'front': (8, 1), 'front_high': (8, 1), **{f'c_{w}': (8, 8) for w in RING}}


def put(k, name: str, faces: list[Face], textures: dict[str, str], way: str = '') -> str:
    """The model of these faces: each piece of the snow has the sheet for the way it climbs ({@code way}, or as it leans), the boards the one that runs across their
    rafters. Without corner shading: with it the game would light a face by where it lies in the block, and black where that is outside of it."""
    used = {'particle': textures['c_south']}
    for f in faces:
        if f.look in STRIPS:
            lee = f.look != 'crest' and max(RING, key=lambda w: -np.dot(f.out, BY[w])) in ('south', 'west')
            for q in f.p: q[4] += STRIPS[f.look] + 4 * lee
            f.look = 'lip'
        if f.look in RING: f.look = 'c_' + (way or max(RING, key=lambda w: -np.dot(f.out, BY[w])))
        elif f.look == '%': f.look = 'ns' if abs(f.out[2]) > abs(f.out[0]) or not f.out[0] and way in ('south', 'north') else 'ew'
        used[f.look] = textures[f.look]
    quads, parts = grouped(faces)
    for q in [*quads, *(q for part in parts for q in part['quads'])]:
        if q['texture'] == '#lip': q['shade'] = False                   # as light as the slope it lies on, or a soft roll of snow gets an edge like a plank
    k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': used, 'sheets': {t: list(LAID[t]) for t in used if t in LAID},
                                         'quads': quads, **({'parts': parts} if parts else {})})
    return name


# --- Paint ---------------------------------------------------------------------------------------------------------------


LIT = {'north': .85, 'east': .85, 'west': .817, 'south': .817}          # how light the snow is, by the way the slope climbs: one that climbs north looks to the sun
SOFFIT, RAFTER, BARGE = .25, .42, .44                                   # and the wood


def fallen(way: str) -> Paint:
    """The snow on a slope from above, as the wind left that on the ground ({@code swept}), its tongues along the eave. It lies a hand deep: of the rows of tiles there is only
    a faint step here and there."""
    flat = way in ('south', 'north')
    q = Paint(8, 8, 'roof snow')
    swept(q, 'lain')
    light = LIT[way] + (q.lab[..., 0] - SNOW(np.array([.74]))[0, 0]) * 1.25
    q.lab[..., :3] = LAIN(np.clip((light - DUSK) / (BRIGHT - DUSK), 0, 1))
    row = ((q.y if way in ('south', 'east') else q.h - q.y) % 16) / 16
    thin = step(q.cloud(30, 'thin', octaves=3, stretch=.4), .6, .68)
    q.lift(-step(np.abs(row - .97), .05, .02) * thin * .036, flat=True).raise_((step(row, .6, 1) - step(row, 0, .15)) * .25)
    if flat: return q
    p = Paint(8, 8, 'roof snow', way)
    p.lab = np.rot90(q.lab, 1 if way == 'west' else 3).copy()
    return p


def lumps(p: Paint, key: str, lo: float, hi: float, cell: float = 10, over=(.25, .75)) -> np.ndarray:
    """How far the snow hangs down at each place along the sheet, in texels: from {@code lo} to {@code hi}."""
    a = p.cloud(cell, key, 'lumps', octaves=3)[:1]
    return lo + (hi - lo) * step(a, *over)


def butts(p: Paint, y: np.ndarray, key: str, deep: float = 6) -> None:
    """The edge of a row of tiles, {@code y} down from its top, {@code deep} texels high: every quarter of a block the round end of a roll, a rim, a groove and a boss as on
    the porch; between them, in the dark, the lip of a pan."""
    a = np.abs((p.x - .5) % 8 - 4)
    own = (p.rng('own', key).random(64)[np.floor(p.x / 8).astype(int) % 64] - .5) * .14
    inside = step(y, -.05, .05) * step(y, deep + .05, deep - .05)
    p.lay(KAWARA, inside, np.clip(.17 - y * .01, 0, 1))
    p.lay(KAWARA, inside * step(np.abs(y - 5.5), .6, .4) * step(a, 2.4, 2.6), .32 + own * .5, up=.2)
    r = np.hypot(a, y - 2.5)
    p.lay(KAWARA, inside * step(r, 3.3, 2.7), .1)
    p.lay(KAWARA, inside * step(r, 2.6, 2.4), np.clip(.6 + own - (y - 2.5) * .03, 0, 1), up=.6)
    p.joint(inside * step(r, 1.7, 1.5) * step(r, .5, .7), .115, .35)


def eaves(high: bool) -> Paint:
    """The eave from the front, a block high: tiles, the snow's lip over them, lighter where it turns up to the sky, uneven at its foot."""
    p = Paint(8, 1, 'eaves', wrap=(True, False))
    y = p.y - 26                                                        # down from where the tiles begin
    p.fill(LAIN, np.clip(.76 - step(y, -6, 0) * .2 - step(y, -1.8, -.6) * .25 + (p.cloud(7, 'soft', octaves=3, stretch=.6) - .5) * .8, 0, .85))
    butts(p, y, 'eave')
    hang = lumps(p, 'eave', -.3, 3.0, 14, (.6, .86))                    # over most of its length one sees the tiles' ends whole
    s = step(y, hang + .2, hang - .2)
    p.lift(-step(y, hang + 1.6, hang + .2) * (1 - s) * .055, flat=True) # its shadow on them
    p.lay(LAIN, s * step(y, -.2, .1), np.clip(.42 + (p.cloud(4, 'low', octaves=2) - .5) * .2, 0, 1), up=.5)
    p.lift(-step(p.y, 1.2, .8) * .05, flat=True)                        # the sheet goes round: its first row is sharpened against the dark last one
    if high:
        p.lab = np.roll(p.lab, -p.lab.shape[0] // 2, 0).copy()
    return p


def stacked() -> Paint:
    """The side of a whole block: rows of tiles one on another, a thick lip of snow over them."""
    p = Paint(8, 1, 'stacked', wrap=(True, False))
    p.fill(KAWARA, .1)
    for n in range(3): butts(p, p.y - (11 + 7 * n), f'row {n}', 7)
    hang = lumps(p, 'lip', 8.4, 13.0, 13)
    s = step(p.y, hang + .25, hang - .25)
    p.lift(-step(p.y, hang + 3.2, hang + .3) * (1 - s) * .13, flat=True)
    p.lay(LAIN, s, np.clip(.85 - step(p.y, hang - 5, hang) * .4 + (p.cloud(4, 'soft', octaves=3) - .5) * .3, 0, 1), up=1.2)
    p.lift(-step(p.y, 1.2, .8) * .05, flat=True)
    return p


def wood(p: Paint, mask, t: float, key: str, along: str = 'x') -> None:
    p.lay(OLDWOOD, mask, np.clip(t + (p.cloud(4.5, key, octaves=4, stretch=.12 if along == 'x' else 8) - .5) * .5, 0, 1))


def ceiling(way: str) -> Paint:
    """The boards on the rafters from below, dark with smoke and damp, darkest along the rafters."""
    p = Paint(4, 4, 'under snow')
    a, b = (p.x, p.y) if way == 'ns' else (p.y, p.x)
    n = np.floor(b / 8).astype(int)
    own = p.rng('board').random(16)[n % 16]
    p.fill(OLDWOOD, np.clip(SOFFIT + (own - .5) * .16 + (p.cloud(5, 'grain', octaves=4, stretch=.12 if way == 'ns' else 8) - .5) * .3, 0, 1))
    p.joint(step(np.abs(b % 8 - .5), .6, .4), .07, .4)
    for c in BEAMS: p.lift(-step(np.abs(a % 32 - 2 * c), 5.5, 1.5) * .06, flat=True)
    return p


def trims() -> Paint:
    """The narrow pieces, one under another, each 32 sixteenths long. 0 to 10: a cut through the roof, snow, tiles, wood; 12 to 14.4: a rafter; 15.5 to 18: its end; 19 to
    22.6: snow from the side, its foot on something dark; 23 to 28.2: the barge board; 28.4 to 32: the ridge's courses of flat tiles."""
    p = Paint(2, 2, 'roof trim', wrap=(True, False))
    y = p.y / 2
    band = lambda a, b: step(y, a - .03, a + .03) * step(y, b + .03, b - .03)
    p.fill(OLDWOOD, .2)
    grain = (p.cloud(4, 'soft', octaves=3) - .5) * .3
    foot = 4.7 + (p.cloud(9, 'cut', octaves=2)[:1] - .5) * 1.4
    p.lay(KAWARA, band(4, 7.7), np.clip(.3 + .22 * (np.floor(y / .95) % 2) + (p.cloud(5, 'chips', octaves=3) - .5) * .4, 0, 1))
    p.lay(LAIN, band(-1, 7) * step(y, foot + .1, foot - .1), np.clip(.8 - step(y, 1, 5) * .3 - step(y, .6, .4) * .35 + grain, 0, 1), up=.4)
    wood(p, band(7.7, 11), .36, 'cut wood')
    wood(p, band(11.8, 14.8), RAFTER, 'rafter')
    p.lift(-band(13.9, 14.8) * .05, flat=True)
    wood(p, band(15.2, 18.4), .5, 'end', 'y')
    low = 21.6 + (p.cloud(8, 'side', octaves=2)[:1] - .5) * 1.8
    p.lay(KAWARA, band(18.6, 22.8), .22)
    p.lay(LAIN, band(18.6, 22.8) * step(y, low + .1, low - .1), np.clip(.75 - step(y, 19, 22) * .3 + grain, 0, 1), up=.4)
    wood(p, band(22.8, 28.3), BARGE, 'barge')
    p.lift(-band(22.8, 23.7) * .09 + band(24.0, 24.5) * .05 - band(27.0, 27.5) * .07)
    p.lay(KAWARA, band(28.3, 33), np.clip(.42 + (p.cloud(5, 'ridge', octaves=3) - .5) * .4, 0, 1))
    for at_ in (29.5, 30.75): p.joint(step(np.abs(y - at_ - .25), .3, .2), .13, .5)
    p.lift(-band(28.3, 28.9) * .07, flat=True)
    return p


def plain() -> Paint:
    """Snow as such, for what is too narrow or lies too much aslant for the slopes' sheets: four strips four sixteenths high, each a block long and there twice. The brow of the
    eave's lip on the sunny side and on the lee, a step darker than the slope; and again on both sides the flank of a hip's roll, which gets so dark only at its foot."""
    q = Paint(1, 1, 'plain snow')
    y, lee = q.y / 2 % 4, np.floor(q.y / 8).astype(int) % 2
    light = np.where(lee, LIT['south'], LIT['north'])
    low = step(y + (q.cloud(8, 'edge', octaves=2)[:1] - .5) * 1.6, 1.7, 2.1)
    light = light - np.where(q.y < 16, .033, low * .033)
    q.fill(LAIN, np.clip((light - DUSK) / (BRIGHT - DUSK), 0, 1))
    p = Paint(2, 1, 'plain snow')
    p.lab = np.tile(q.lab, (1, 2, 1)).copy()
    return p


def boss() -> Paint:
    """The ridge's end: a thick plate of smoked clay, a round boss in it, snow on its shoulders."""
    p = Paint(1, 1, 'boss', wrap=False)
    p.fill(KAWARA, np.clip(.36 + (p.cloud(6, 'clay', octaves=3) - .5) * .3, 0, 1))
    p.emboss(p.disc(16, 9.5, 5.4), .1, .14)
    p.lift(-np.clip(p.disc(16, 9.5, 4.0) - p.disc(16, 9.5, 2.6), 0, 1) * .1)
    p.lift(-p.box(4, 16.5, 28, 17.5, .2) * .12)
    hang = 1.6 + (p.cloud(7, 'cap', octaves=2)[:1] - .5) * 3
    p.lay(LAIN, step(p.y, hang + .3, hang - .3), .5, up=.8)
    return p


# --- The blocks ------------------------------------------------------------------------------------------------------------


def looks(k) -> dict[str, str]:
    """What all three are painted with: {@code roof_snow} writes it."""
    own = {**{f'c_{w}': f'roof_snow_{w}' for w in RING}, **{n: f'roof_snow_{n}' for n in ('front', 'front_high', 'lip', 'trim', 'boss')}, 'ns': 'roof_snow_boards_ns', 'ew': 'roof_snow_boards_ew', 'gable': 'town_wood_siding'}
    return {look: at(k, name) for look, name in own.items()}


@makes('roof_snow')
def roof_snow(k):
    """A block of it, for what is flat; and the sheets all three blocks are painted with."""
    for w in RING: tex(k, f'roof_snow_{w}', fallen(w))
    for name, p in (('front', eaves(False)), ('front_high', eaves(True)), ('lip', plain()), ('trim', trims()), ('boss', boss()), ('boards_ns', ceiling('ns')), ('boards_ew', ceiling('ew'))): tex(k, f'roof_snow_{name}', p)
    k.cube('roof_snow', {'up': fallen('north'), 'side': stacked(), 'down': ceiling('ns')}, {'up': (8, 8), 'side': (8, 1), 'down': (4, 4)})


def corner_ways(kind: str, made: dict) -> dict:
    """{@code made}: a corner's models by the way the first of its slopes climbs, the second climbing to the left of that; here by both ways."""
    return {(kind, frozenset((way, RING[n - 1]))): made[way] for n, way in enumerate(RING)}


@makes('roof_snow_stairs')
def roof_snow_stairs(k):
    """The steep roof, 45 degrees; upside down it is the eave, that climbs half as steeply."""
    id, textures, variants = 'roof_snow_stairs', looks(k), {}
    halves = {'bottom': ('', Steep(), None), 'top': ('_eave', Eave(), True)}
    for half, (name, roof, eave) in halves.items():
        for n, way in enumerate(RING): variants[f'facing={way},half={half},shape=straight'] = put(k, f'{id}{name}_{way}', [f.turned(n) for f in roof.straight(eave=eave)], textures, way)
        for kind in ('inner', 'outer'):
            made = corner_ways(kind, {way: put(k, f'{id}{name}_{kind}_{way}', [f.turned(n) for f in roof.corner(kind == 'inner', eave)], textures) for n, way in enumerate(RING)})
            for n, way in enumerate(RING):
                for side, other in (('left', RING[n - 1]), ('right', RING[(n + 1) % 4])): variants[f'facing={way},half={half},shape={kind}_{side}'] = made[kind, frozenset((way, other))]
    k.raw_state(id, {'variants': {key: {'model': at(k, name)} for key, name in variants.items()}})
    k.json(f'models/item/{id}.json', {'parent': at(k, f'{id}_{FRONT}')})
    one = lambda way, half, x, y, z, shape='straight': (f'{id}[facing={way},half={half},shape={shape}]', x, y, z)
    k.show(f'{id} gable', *[one(way, 'bottom' if n else 'top', n if way == 'east' else 7 - n, n, z) for z in range(5) for n in range(4) for way in ('east', 'west')])
    k.show(f'{id} hip', *[one('south', 'bottom' if n else 'top', x, n, n) for n in range(3) for x in range(n + 1, 6)], *[one('east', 'bottom' if n else 'top', n, n, z) for n in range(3) for z in range(n + 1, 6)],
           *[one('south', 'bottom' if n else 'top', n, n, n, 'outer_left') for n in range(3)])


def bumps() -> dict[str, list]:
    """What one bumps into, climbing north: about the tiles, for one sinks into the snow. No side of the block is full but the lowest, or the game would leave out the wall behind
    it, and the light over it."""
    out = {}
    for part, y in (('low', 6), ('high', 14)):
        box = (0, 0, 0, 16, y, 16)
        for on in ('', '_gable'):
            out[f'slope={part}{on}'] = out[f'slope={part}_edge{on}'] = [box, (0, y, 1, 16, y + 4, 8)]
            out[f'slope={part}_ridge{on}'] = [box, (0, y, 4, 16, y + 4, 12)]
        for side, x in (('left', 1), ('right', 8)):
            out[f'slope={part}_outer_{side}'] = [box, (x, y, 1, x + 7, y + 4, 8)]
            out[f'slope={part}_inner_{side}'] = [box, (1, y, 1, 15, y + 4, 8), (x, y, 8, x + 7, y + 4, 15)]
    out[''] = out.pop('slope=low')
    return out


@makes('roof_snow_slope')
def roof_snow_slope(k):
    """The gentle roof, one up for two along: a low piece and a high one to a step; the last of either ends in the ridge. {@code _gable}: the same on a gable's wall."""
    id, textures, variants = 'roof_snow_slope', looks(k), {}
    for part, base in (('low', 0), ('high', 8)):
        roof = Roof(.5, base)
        for n, way in enumerate(RING):
            for last in ('', '_edge', '_ridge'):
                for on in ('', '_gable'): variants[f'facing={way},slope={part}{last}{on}'] = put(k, f'{id}_{part}{last}{on}_{way}', [f.turned(n) for f in roof.straight(last, gable=bool(on))], textures, '' if last == '_ridge' else way)
        for kind in ('inner', 'outer'):
            made = corner_ways(kind, {way: put(k, f'{id}_{part}_{kind}_{way}', [f.turned(n) for f in roof.corner(kind == 'inner')], textures) for n, way in enumerate(RING)})
            for n, way in enumerate(RING):
                for side, other in (('left', RING[n - 1]), ('right', RING[(n + 1) % 4])): variants[f'facing={way},slope={part}_{kind}_{side}'] = made[kind, frozenset((way, other))]
    k.raw_state(id, {'variants': {key: {'model': at(k, name)} for key, name in variants.items()}})
    k.shape(id, bumps())
    k.json(f'models/item/{id}.json', {'parent': at(k, f'{id}_low_{FRONT}')})
    one = lambda way, slope, x, y, z: (f'{id}[facing={way},slope={slope}]', x, y, z)
    k.show(f'{id} gable', *[b for x in range(5) for n, slope in enumerate(('low', 'high')) for b in (one('south', slope, x, 0, n), one('north', slope, x, 0, 4 - n))], *[one('south', 'low_ridge', x, 1, 2) for x in range(5)])
    k.show(f'{id} hip', *[one('south', slope, x, 0, n) for n, slope in enumerate(('low', 'high')) for x in range(n + 1, 6)], *[one('east', slope, n, 0, z) for n, slope in enumerate(('low', 'high')) for z in range(n + 1, 6)],
           *[one('south', f'{slope}_outer_left', n, 0, n) for n, slope in enumerate(('low', 'high'))])
