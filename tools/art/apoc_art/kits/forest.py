"""The woods nobody has cut in: the great trees, whole, dead and burnt, their roots, what is left of them on the ground, and the fern below.

A great tree is a skin over a net of corners ({@link Grown#face}). Its bark is painted once, unrolled ({@link Skin}), and each face of the net shows its piece
of that, at 32 texels to a block however it lies; so the furrows run from the roots into the trunk and on into the top. Light, damp and moss are not on the
unrolled bark but are laid on face by face, by where a place is and which way it looks ({@link Place}). The game gives none of it a shade by side: sixteen
sides would come out as four, and the trunk as a box.
"""
from __future__ import annotations

import math

import numpy as np

from PIL import Image

from .. import materials
from ..few import flat
from ..materials import mat
from ..solid import Mat, Patch, Solid
from ..stuff import paste
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import makes

CRUST = Tone('#3a3d33', '#4d5145', '#64695b', '#7c8171', '#969a88', of='moss')                    # dry grey moss
CEDAR = Tone('#241b17', '#392c25', '#524036', '#6b5548', '#85705f', '#a08b79', of='wood')
INNER = Tone('#33221a', '#4c3327', '#654637', '#7d5c4a', '#927261', of='wood')                    # where a strip has come off: redder, younger
WEATHER = Tone('#5b554b', '#78715f', '#948c7a', of='wood')
SILVER = Tone('#35312b', '#4d483f', '#676156', '#807a6d', '#999385', '#aea899', of='wood')
HUSK = Tone('#211c18', '#332c26', '#483f37', '#5f554a', '#786d60', of='wood')                      # dead bark
LICHEN = Tone('#5f6557', '#7b8172', '#979c8b', '#aeb2a1', of='moss')
COAL = Tone('#121110', '#1f1c1b', '#2d2a28', '#3e3a37', '#514c48', '#68625c', of='char')
DUSTY = Tone('#5d5851', '#7d7870', '#9a958c', '#b3aea4', of='dust')
SCAR = Tone('#2c211b', '#443329', '#5f493b', '#776050', of='wood')
HEMP = Tone('#3b3427', '#574d3a', '#756a51', '#92866a', '#aca083', of='straw')
PAPER = Tone('#7d796b', '#a09b8a', '#bdb8a6', '#d0cbb9', of='paper')
MOSSY = Tone('#26291a', '#373c24', '#4a5030', '#5e653e', '#747b50', '#8c9167', of='moss')

for _n, _of in (('greatbark', 'wood'), ('greatwood', 'wood'), ('greatcoal', 'char'), ('greatmoss', 'moss'), ('greatrope', 'straw'), ('greatpaper', 'paper')):
    materials.PLAIN.setdefault(_n, lambda of=_of: Mat(lambda: Paint(1, 1, 'forest').fill('#5b4a3e'), edge=0, grime=0, ao=0, of=of))      # all of it painted by its own painter


SHEET = (16, 32, 64, 96, 128, 192, 256, 320, 384, 448, 512)               # how wide and high a sheet may be


# --- A net with a skin over it -----------------------------------------------------------------------------------------


class Place:
    """The texels of one face, H x W x SS: where on the unrolled skin each lies ({@code u}, {@code v}, in texels), where in the thing ({@code x}, {@code y},
    {@code z}, in sixteenths), which way it looks ({@code n}), and what more its corners say ({@code more})."""

    def __init__(self, uv, pos, n, more):
        self.u, self.v = uv[..., 0], uv[..., 1]
        self.x, self.y, self.z = pos[..., 0], pos[..., 1], pos[..., 2]
        self.n = n / np.maximum(np.linalg.norm(n, axis=-1, keepdims=True), 1e-6)
        self.more = more


class Bent(Patch):
    """A face of which the corners do not quite lie in one plane: they stay where they are, or there would be a crack beside the next one."""

    def corner(self, a: float, b: float) -> np.ndarray:
        near = min(range(len(self.poly)), key=lambda i: (self.poly[i][0] - a) ** 2 + (self.poly[i][1] - b) ** 2)
        return self.at[near]


class Grown(Solid):
    """What has grown: faces over a net of corners, each painted whole by its painter, light and all. A face that is bent comes out as two flat ones with one
    picture, and one that shows from behind has the same picture there too."""

    def __init__(self, name: str, **kw):
        super().__init__(name, **{'ground': False, 'dirt': 0, 'wear': 0, **kw})

    def face(self, pts, paint, uv=None, n=None, more=None, m: str = 'greatbark', both: bool = False, detail: float = 1.0, name: str = 'face', mark=None) -> None:
        """A face by its three or four corners; {@code paint(p, place)} paints it. {@code uv}: where they are on the unrolled skin; {@code n}: which way the
        surface looks there, which also says on which side the face is (else its corners go counter-clockwise from the front); {@code more}: numbers to be
        spread over it. {@code mark}: faces of this name in several looks are one picture ({@link share})."""
        turn, move = self.stack[-1]
        P = np.array([turn @ np.array(q, float) + move for q in pts])
        keep = [i for i in range(len(P)) if np.linalg.norm(P[i] - P[i - 1]) > 1e-3]
        if len(keep) < 3: return
        plane = lambda P: np.cross(P[2] - P[0], P[-1] - P[1]) if len(P) == 4 else np.cross(P[1] - P[0], P[2] - P[0])
        count = len(P)
        N = np.tile(plane(P), (count, 1)) if n is None else np.array([turn @ np.array(q, float) for q in n])
        uv = np.zeros((count, 2)) if uv is None else np.array(uv, float)
        more = np.zeros((count, 1)) if more is None else np.array(more, float).reshape(count, -1)
        if plane(P[keep]) @ N.mean(0) < 0: keep = keep[::-1]
        P, N, uv, more = P[keep], N[keep], uv[keep], more[keep]
        count, geo = len(P), plane(P[:])
        geo = geo / np.linalg.norm(geo)
        # The picture: an upright rectangle round it that lies along the grain, or the smallest that lies along one of its sides.
        best, along = None, [P[i] - P[i - 1] for i in range(count)]
        d = (uv[1:3] - uv[0]).T
        if abs(np.linalg.det(d)) > 1e-3: along = [(P[1:3] - P[0]).T @ np.linalg.inv(d) @ (0, 1)]
        for e in along:
            e = e - geo * (e @ geo)
            if np.linalg.norm(e) < 1e-6: continue
            e = e / np.linalg.norm(e)
            for u in (e, np.cross(geo, e)):
                v = np.cross(u, geo)
                if v[1] > 1e-6: u, v = -u, -v
                a, b = P @ u, P @ v
                size = np.ptp(a) * np.ptp(b) + (.02 if abs(u[1]) > .3 else 0)
                if best is None or size < best[0] - 1e-6: best = (size, u, v, a, b)
        _, u, v, a, b = best
        wide, high = np.ptp(a), np.ptp(b)
        ab = np.stack([(a - a.min()) / wide, (b - b.min()) / high], 1)
        off = (P - P.mean(0)) @ geo
        tris = [(0, 1, 2)] if count == 3 else [(0, 1, 2), (0, 2, 3)] if off[0] + off[2] >= off[1] + off[3] else [(1, 2, 3), (1, 3, 0)]
        solve = [np.linalg.inv(np.array([[*ab[i], 1] for i in t])) for t in tris]
        cut = (ab[tris[0][0]], ab[tris[0][2]]) if len(tris) == 2 else None

        def on(p: Paint) -> None:
            A, B = p.x / (wide * p.k), p.y / (high * p.k)
            g = np.stack([A, B, np.ones_like(A)], -1)
            w = np.zeros((*A.shape, count))
            part = None
            if cut:                                                     # which side of its fold
                d = cut[1] - cut[0]
                side = (A - cut[0][0]) * d[1] - (B - cut[0][1]) * d[0]
                part = (side > 0) == ((ab[tris[0][1]][0] - cut[0][0]) * d[1] - (ab[tris[0][1]][1] - cut[0][1]) * d[0] > 0)
            for i, (t, s) in enumerate(zip(tris, solve)):
                mine = g @ s                                            # how much of each corner
                where = 1 if part is None else part if i == 0 else ~part
                for j, c in enumerate(t): w[..., c] += mine[..., j] * where
            paint(p, Place(w @ uv, w @ P, w @ N, w @ more))
        first = None
        for t in ([None] if np.abs(off).max() < .06 else tris):
            corners = list(range(count)) if t is None else list(t)
            if t is None: p0, pu, pv, look = P.mean(0) + u * (a.min() - a.mean()) + v * (b.min() - b.mean()), u * wide, v * high, geo
            else:
                pu, pv, p0 = np.linalg.inv(np.array([[*ab[i], 1] for i in t])) @ P[list(t)]
                look = np.cross(P[t[1]] - P[t[0]], P[t[2]] - P[t[0]])
                look = look / np.linalg.norm(look)
            for back in (False, True)[:1 + both]:
                pa = Bent(p0, pu, pv, -look if back else look, m, None if first else on, poly=[tuple(map(float, ab[i])) for i in corners], detail=detail, round=True, shade=False,
                          name=name, cond=self.conds[-1])
                pa.at = [P[i] for i in corners]
                pa.twin, pa.mark, pa.long = first, mark, (wide, high)
                first = first or pa
                self.patches.append(pa)

    def bake(self, mats=None) -> 'Grown':
        share(self, mats=mats)
        return self

    def _seen(self) -> None:
        area = lambda pa: abs(sum(a[0] * b[1] - a[1] * b[0] for a, b in zip(pa.poly, pa.poly[1:] + pa.poly[:1]))) / 2
        all_, self.patches = self.patches, [pa for pa in self.patches if area(pa) > .3]          # a splinter has none of the places where it is looked for
        super()._seen()
        there = {id(pa) for pa in self.patches}
        self.patches = [pa for pa in all_ if id(pa) in there or area(pa) <= .3]

    def _bake(self, pa, mats) -> None:
        real = pa.u, pa.v                                               # of a bent face the picture lies as the whole of it does
        pa.u, pa.v = real[0] / np.linalg.norm(real[0]) * pa.long[0], real[1] / np.linalg.norm(real[1]) * pa.long[1]
        super()._bake(pa, mats)
        pa.u, pa.v = real

    def _pack(self) -> None:
        """As every {@link Solid}, but closer: what is not used of these large sheets would be a third."""
        by: dict[str, list[Patch]] = {}
        for pa in self.patches: by.setdefault(pa.mat, []).append(pa)
        for of, some in by.items():
            for pa, im in zip(some, flat([p.image for p in some], [p.corners for p in some], of)): pa.image = im
        todo = sorted(self.patches, key=lambda p: (-max(p.image.size), -min(p.image.size)))
        sizes = [p.image.size for p in todo]
        area = sum((w + 2) * (h + 2) for w, h in sizes)
        for w, h in sorted(((w, h) for w in SHEET for h in SHEET if h <= w <= 4 * h and w * h >= area), key=lambda q: q[0] * q[1]):
            at = packed(sizes, w, h)
            if at: break
        else: raise ValueError(f'{self.name}: {area} texels are too many for a sheet')
        self.clear = any(p.image.getchannel('A').getextrema()[0] < 255 for p in todo)
        mean = np.average([np.asarray(p.image.convert('RGB').resize((1, 1), Image.BOX), float)[0, 0] for p in todo], 0, [w * h for w, h in sizes])
        self.sheet = Image.new('RGBA', (w, h), (*map(round, mean), 0 if self.clear else 255))
        for p, (x, y) in zip(todo, at):
            for dx, dy in ((-1, -1), (1, -1), (-1, 1), (1, 1), (-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)): self.sheet.paste(p.image, (x + dx, y + dy))
            p.uv = (x, y, x + p.size[0], y + p.size[1])
        self.maps = tuple(paste([p.maps[i] for p in todo], at, (w, h)) for i in (0, 1))

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values(): m['ambientocclusion'] = False            # worked out from inside a block's cube: black outside of it, dark beside a full one
        return out


def packed(sizes: list[tuple[int, int]], wide: int, high: int) -> list[tuple[int, int]] | None:
    """Where each of these goes on a sheet, a texel between them, or None if they do not fit: each in the corner of a free place that it fills best."""
    free, out = [(0, 0, wide, high)], []
    for w, h in sizes:
        w, h = w + 2, h + 2
        best = min(((min(c - w, d - h), max(c - w, d - h), y, x) for x, y, c, d in free if c >= w and d >= h), default=None)
        if best is None: return None
        x, y = best[3], best[2]
        out.append((x + 1, y + 1))
        cut = []
        for a, b, c, d in free:
            if x >= a + c or x + w <= a or y >= b + d or y + h <= b:
                cut.append((a, b, c, d))
                continue
            if x > a: cut.append((a, b, x - a, d))
            if x + w < a + c: cut.append((x + w, b, a + c - x - w, d))
            if y > b: cut.append((a, b, c, y - b))
            if y + h < b + d: cut.append((a, y + h, c, b + d - y - h))
        cut = list(dict.fromkeys(q for q in cut if min(q[2:]) > 2))
        free = [q for i, q in enumerate(cut) if not any(j != i and o[0] <= q[0] and o[1] <= q[1] and o[0] + o[2] >= q[0] + q[2] and o[1] + o[3] >= q[1] + q[3] for j, o in enumerate(cut))]
    return out


def share(*looks: Grown, mats=None) -> None:
    """Bakes these on one sheet, for {@code k.big(..., texture='name')}. Faces with the same {@code mark} are painted once."""
    known, whole = {}, Grown(looks[0].name)
    for s in looks:
        s._seen()
        for pa in s.patches:
            if pa.twin is not None: continue
            if pa.mark is not None and (pa.mark, pa.name) in known:
                pa.twin = known[pa.mark, pa.name]
                continue
            known[pa.mark, pa.name] = pa
            s._bake(pa, mats or mat)
            whole.patches.append(pa)
    whole._pack()
    for s in looks:
        s.sheet, s.maps, s.clear = whole.sheet, whole.maps, whole.clear
        for pa in s.patches:
            root = pa
            while root.twin is not None: root = root.twin
            pa.uv = root.uv


# --- Bark, unrolled ----------------------------------------------------------------------------------------------------

ROUND, HIGH, FOLD = 296, 128, 16                                        # how many texels a great trunk is round, how high its bark is until it comes again, and
                                                                        # in how many like parts it is where it does: so it goes on however the next piece is turned
TWIST = ROUND / FOLD                                                    # and how far it has turned round the trunk by then


def folded(p: Paint, cell: float, *key, fold: int = 1, by: float = 20, **kw) -> np.ndarray:
    """A cloud that is the same in each {@code fold}th of the sheet where that begins and ends."""
    out = p.cloud(cell, *key, **kw)
    if fold == 1: return out
    part = np.tile(noise(p.H, p.W // fold, cell * SS, *p.key, *key, 'fold', **kw), (1, fold)) if cell * 2.5 < p.w / fold else .5
    w = step(np.minimum(p.y, p.h - p.y), 2, by)
    return part * (1 - w) + out * w


def even(a: np.ndarray) -> np.ndarray:
    """Its values spread evenly over 0..1: over 1 - q lies a share q of it."""
    out = np.empty(a.size)
    out[np.argsort(a, axis=None, kind='stable')] = np.linspace(0, 1, a.size)
    return out.reshape(a.shape)


class Strips:
    """Bark in long strips side by side, {@code n} round the sheet, each broken across {@code breaks} times. For each texel of the sheet: {@code f}, how far
    across its strip it is (0..1); {@code edge}, how far from the strip's side, in texels; {@code below}, {@code above}: how far below the break over it and
    above the one under it; {@code own}: a number of that piece's own, and {@code seam}: whether the piece goes on into the next sheet."""

    def __init__(self, p: Paint, n: int, breaks=(1, 3), fold: int = 1, key='strips', wander: float = 5, cell: float = 30, uneven: float = .32, jag: float = 5, slant: float = 5, free: float = 14):
        r = p.rng(key)
        like = np.arange(n) % (n // fold)
        w = step(np.minimum(p.y[:, 0], p.h - p.y[:, 0]), 2, 20) if fold > 1 else np.ones(p.H)
        side = r.uniform(-uneven, uneven, n)[like][:, None] * (1 - w) + r.uniform(-uneven, uneven, n)[:, None] * w
        t = (p.x + (folded(p, cell, key, 'wander', fold=fold, by=60, octaves=3, stretch=2) - .5) * 2 * wander) * n / p.w
        i, row = np.floor(t).astype(int), np.broadcast_to(np.arange(p.H)[:, None], t.shape)
        i = np.where(t - i < side[i % n, row], i - 1, np.where(t - i - 1 >= side[(i + 1) % n, row], i + 1, i))
        left, right = i + side[i % n, row], i + 1 + side[(i + 1) % n, row]
        self.f = (t - left) / (right - left)
        self.wide = (right - left) * p.w / n
        self.edge = np.minimum(self.f, 1 - self.f) * self.wide
        i = i % n
        most = breaks[1] + 1
        at, own, count = np.full((n, most), 1e9), r.random((n, most + 1)), r.integers(breaks[0], breaks[1] + 1, n)
        for k in range(n):
            if count[k]: at[k, :count[k]] = free + (p.h - 2 * free) * np.sort((np.arange(count[k]) + r.uniform(.08, .92, count[k])) / count[k])
        whole = r.random(n)[like]
        own[:, 0] = whole
        own[np.arange(n), count] = whole
        y = p.y + (p.cloud(3.4, key, 'jag', octaves=3) - .5) * jag + (self.f - .5) * r.uniform(-slant, slant, n)[i]
        gone = y[..., None] - at[i]
        j = (gone > 0).sum(-1)
        self.below = np.where(gone > 0, gone, 1e9).min(-1)
        self.above = np.where(gone <= 0, -gone, 1e9).min(-1)
        self.own, self.seam = own[i, j], (j == 0) | (j == count[i])
        self.i = i


def broad(p: Paint, cell: float, *key, fold: int = FOLD, **kw) -> np.ndarray:
    """A cloud of large patches, -.5..5, for bark that is to be {@link twisted}: too large for so many like parts, so it is alike in each quarter, however the bark turns."""
    if fold == 1: return p.cloud(cell, *key, **kw) - .5
    a = folded(p, cell, *key, fold=4, by=34, **kw) - .5
    shift = np.round(TWIST * p.y[:, :1] / p.h * SS).astype(int)
    return a[np.arange(p.H)[:, None], (np.arange(p.W)[None] - shift) % p.W]


def twisted(p: Paint, by: float) -> Paint:
    """The sheet turned round the trunk by {@code by} texels from its foot to its top."""
    shift = np.round(by * p.y[:, :1] / p.h * SS).astype(int)
    at = (np.arange(p.W)[None] + shift) % p.W
    p.lab, p.alpha = p.lab[np.arange(p.H)[:, None], at].copy(), p.alpha[np.arange(p.H)[:, None], at].copy()
    return p


class Skin:
    """A sheet of bark that has been painted, and what else is spread over it alike: clouds to lay moss and ash by."""

    def __init__(self, p: Paint, fold: int = 1):
        self.p, self.fold, self.w, self.h = p, fold, p.w, p.h
        self.moss = even(folded(p, 15, 'moss', fold=min(fold, 4), by=34, octaves=5, rough=.62, stretch=1.5))
        self.domes = folded(p, 4.2, 'domes', fold=fold, octaves=2)
        self.fine = folded(p, 1.7, 'fine', fold=fold, octaves=2)
        self.wide = even(folded(p, 40, 'wide', fold=fold, octaves=3))

    def at(self, a: np.ndarray, c: Place, du: float = 0, dv: float = 0) -> np.ndarray:
        """What of it lies at each texel of a face, or so far beside that."""
        return a[np.floor((c.v + dv) * SS).astype(int) % self.p.H, np.floor((c.u + du) * SS).astype(int) % self.p.W]

    def lay(self, p: Paint, c: Place) -> None:
        p.lab, p.alpha = self.at(self.p.lab, c).copy(), self.at(self.p.alpha, c).copy()


def cedar_bark(n: int = 48, wide: int = ROUND, fold: int = FOLD, twist: float = TWIST) -> Skin:
    """A cedar's: long shallow strips, grey outside and red where one has come off, that turn round the trunk; their lower ends stand off and throw a shade."""
    p = Paint(wide / 32, HIGH / 32, 'great_cedar', wide)
    s = Strips(p, n, (1, 3), fold, wander=2.6, cell=44)
    cloud = lambda cell, *key, **kw: folded(p, cell, *key, fold=fold, **kw) - .5
    grain, fine = cloud(1.5, 'grain', octaves=3, stretch=18), cloud(2.6, 'rough', octaves=3, stretch=3)
    loose = np.where(s.seam, 0, step(s.own, .80, .805))                 # here the strip is gone
    round_ = np.cos((s.f - .34) * math.pi)
    p.fill(CEDAR, np.clip(.5 + (s.own - .5) * .3 * np.where(s.seam, .4, 1) + broad(p, 30, 'broad', fold=fold, octaves=3, stretch=2) * .36 + grain * .5 + fine * .12 + (round_ - .5) * .12, 0, 1))
    p.lay(WEATHER, np.clip(broad(p, 18, 'grey', fold=fold, octaves=4, stretch=4) * 2.6 + .3, 0, 1) * .7 * (1 - loose), np.clip(.45 + (s.own - .5) * .5 + grain * 1.1 + (round_ - .5) * .3, 0, 1))
    p.lay(INNER, loose * .85, np.clip(.4 + grain * .8 + fine * .3, 0, 1)).raise_(-loose * .5)
    gape = np.clip(.35 + 2.6 * (cloud(15, 'gape', octaves=3, stretch=3.2) + .5) ** 1.8, 0, 2.2)       # between two strips a furrow gapes here and is a mere line there
    open_ = step(s.edge, gape, gape * .35)
    p.lay(CEDAR, open_ * .8, .06).raise_(-open_ * .9)
    p.lift(step(s.f * s.wide, gape + 1.5, gape + .3) * (1 - open_) * .05, flat=True)
    end = step(s.below, -.2, .5) * step(s.below, 4.2, .8)
    p.lift(-end * .13, flat=True).raise_(-end * .6)
    p.lift(step(s.above, 1.7, .5) * (1 - open_) * .055, flat=True)
    return Skin(twisted(p, twist), fold)


def dead_bark() -> Skin:
    """A tree that has stood dead for thirty years: silver wood, split along its grain, and what bark still holds to it, dark, in long shreds with lichen on them."""
    p = Paint(ROUND / 32, HIGH / 32, 'great_dead', ROUND)
    cloud = lambda cell, *key, **kw: folded(p, cell, *key, fold=FOLD, **kw) - .5
    s, w = Strips(p, 32, (1, 2), FOLD, wander=4, cell=40), Strips(p, 48, (0, 0), FOLD, key='splits', wander=3.4, cell=36)
    grain, fine = cloud(1.6, 'grain', octaves=3, stretch=20), cloud(2.4, 'rough', octaves=3, stretch=2)
    p.fill(SILVER, np.clip(.52 + grain * .62 + broad(p, 28, 'broad', octaves=3, stretch=2) * .42 + fine * .1, 0, 1))
    p.lay(INNER, np.clip(broad(p, 24, 'brown', octaves=4, stretch=2) * 2 - .25, 0, 1) * .5, np.clip(.62 + grain * .7, 0, 1))
    slit = step(w.edge, *(np.clip(cloud(11, "slit", octaves=3, stretch=4) * 5.4 - 1.1, .02, 1.9) * k for k in (1, .4)))
    p.lay(CEDAR, slit * .85, .1).raise_(-slit * .9)
    holds = even(broad(p, 20, 'holds', octaves=4, stretch=2.6) + np.where(s.seam, 0, (s.own - .5) * .42) + grain * .1)
    on = step(holds, .44, .47)
    inner = step(np.minimum(p.y, p.h - p.y), 1.6, 3)                    # where the sheet begins again it is not yet turned: no shade from over there
    p.lift(-np.clip(p.shift(on, 1.1, 1.5) - on, 0, 1) * .15 * inner, flat=True)
    round_ = np.cos((s.f - .34) * math.pi)
    p.lay(HUSK, on, np.clip(.42 + (s.own - .5) * .34 + grain * .5 + fine * .34 + (round_ - .5) * .2, 0, 1), up=1)
    gape = np.clip(.3 + 2.4 * (cloud(13, 'gape', octaves=3, stretch=3) + .5) ** 1.6, 0, 2.2)
    p.lay(HUSK, step(s.edge, gape, gape * .35) * on * .85, .02)
    p.lift(np.clip(on - p.shift(on, .9, .9), 0, 1) * .09 * inner, flat=True)
    crust = step(even(broad(p, 7, 'crust', octaves=5, rough=.7) + broad(p, 28, 'where', octaves=2) * .9 + fine * .16), .88, .895) * (.35 + .65 * on)
    p.lay(LICHEN, crust, np.clip(.5 + fine * 1.1, 0, 1), up=.3)
    return Skin(twisted(p, TWIST), FOLD)


def burnt_bark() -> Skin:
    """A tree that burnt: cracked in squares like the back of a crocodile, ash in the cracks; here and there the coal has fallen off and the wood below is brown."""
    p = Paint(ROUND / 32, HIGH / 32, 'great_burnt', ROUND)
    cloud = lambda cell, *key, **kw: folded(p, cell, *key, fold=FOLD, **kw) - .5
    s, w = Strips(p, 32, (7, 11), FOLD, wander=3, cell=30, jag=3.5, slant=4, free=5), Strips(p, 64, (12, 18), FOLD, key='small', wander=2, cell=20, jag=2.5, slant=3, free=3)
    grain, fine = cloud(1.6, 'grain', octaves=3, stretch=9), cloud(2, 'rough', octaves=3)
    rim, small = np.minimum(s.edge, np.minimum(s.below, s.above)), np.minimum(w.edge, np.minimum(w.below, w.above))
    p.fill(COAL, np.clip(.44 + (s.own - .5) * .34 + broad(p, 28, 'broad', octaves=3, stretch=2) * .36 + grain * .26 + fine * .16, 0, 1))
    p.lift(-step(small, .7, .25) * .05).lift(step(small, 1.6, .9) * step(small, .5, .9) * .02, flat=True)
    p.lift((step(s.f * s.wide, 2.6, .8) + step(s.below, 2.6, .8)) * step(rim, .4, .9) * .045, flat=True)
    gape = np.clip(.5 + 2.2 * (cloud(12, 'gape', octaves=3, stretch=1.6) + .5) ** 1.5, 0, 2)
    open_ = step(rim, gape, gape * .4)
    p.lay(COAL, open_, .02).raise_(-open_ * 1.2)
    dust = even(broad(p, 17, 'ash', octaves=4, stretch=1.4))
    p.lay(DUSTY, open_ * step(dust, .66, .8) * .8, .36, up=.5)
    p.lay(DUSTY, step(dust, .8, .97) * step(np.minimum(s.below, s.f * s.wide), 4, 1) * (1 - open_) * .62, np.clip(.36 + fine * .9, 0, 1))
    off = even(broad(p, 17, 'off', octaves=4, stretch=4.2) + np.where(s.seam, 0, (s.own - .5) * .2))
    bare = step(off, .905, .92)
    p.lift(-np.clip(p.shift(bare, -.8, -1) - bare, 0, 1) * .06 * step(np.minimum(p.y, p.h - p.y), 1.2, 3), flat=True)
    p.lay(SCAR, bare, np.clip(.46 + grain * 1.1 + fine * .3 + (step(off, .92, .97) - .5) * .4, 0, 1)).raise_(-bare * .9)
    p.lay(COAL, step(w.edge, .8, .3) * bare * .7, .15)
    return Skin(twisted(p, TWIST), FOLD)


# --- Light, damp and moss ------------------------------------------------------------------------------------------------

SKY = np.array((-.55, 0, -.83))                                         # from where a little more light comes, across


def lit(c: Place, side: float = .05, up: float = .2) -> np.ndarray:
    """How much light there is under a grey sky on what looks that way: more from above, a little more on one side."""
    y = c.n[..., 1]
    return .82 + up * np.clip(y, 0, 1) - .3 * np.clip(-y, 0, 1) + side * (c.n @ SKY)


def shaded(p: Paint, f) -> None:
    """Less light on it: darker, its hue as it was."""
    p.lab[..., :3] *= f[..., None]


def mossed(p: Paint, c: Place, skin: Skin, much: np.ndarray, tn: Tone = MOSSY, light: float = .5) -> None:
    """Moss over a share {@code much} of what is there, 0..1: in cushions, thick in the middle, with a shade on the bark below their rims."""
    lies = lambda du, dv: skin.at(skin.moss, c, du, dv) + (skin.at(skin.fine, c, du, dv) - .5) * .09 - (1 - much)
    here, over = lies(0, 0), lies(-.8, -1.4)
    m, m2 = step(here, -.012, .012), step(over, -.012, .012)
    p.lift(-np.clip(m2 - m, 0, 1) * .1, flat=True)
    deep = np.clip(here * 3.2, 0, .5)
    t = light - .22 + deep * .4 + (skin.at(skin.domes, c) - .5) * .5 + (skin.at(skin.fine, c) - .5) * .26 + .2 * np.clip(c.n[..., 1], -.6, 1)
    p.lay(tn, m, np.clip(t, 0, 1), up=.7)
    p.lift(np.clip(m - m2, 0, 1) * .05, flat=True)


# --- The great tree ------------------------------------------------------------------------------------------------------

SIDES = 16
FLAT = 23.2                                                             # from the middle of a great trunk to its sides, where one piece stands on the next


def way(i: float) -> np.ndarray:
    """Where the {@code i}th of the sixteen sides looks: north, then on by the east."""
    a = 2 * math.pi * i / SIDES
    return np.array((math.sin(a), 0, -math.cos(a)))


def ring(off, y: float, centre) -> np.ndarray:
    """The sixteen corners of a round whose sides lie so far from its middle: the i-th between side i and the next. Whatever {@code off} says the sides keep
    their directions, so what is between two rounds is flat."""
    out = []
    for i in range(SIDES):
        a, b = way(i), way(i + 1)
        x, z = np.linalg.solve([[a[0], a[2]], [b[0], b[2]]], [off[i], off[(i + 1) % SIDES]])
        out.append((centre[0] + x, y, centre[1] + z))
    return np.array(out)


def shell(s: Grown, rings, v, paint, name: str, skip=(), slope: float = 0, **kw) -> None:
    """The bark between each of these rounds (from below) and the next; {@code v}: where on the skin each lies. {@code skip}: (band, side) left open."""
    u = lambda i: -ROUND * i / SIDES
    for k, (a, b) in enumerate(zip(rings, rings[1:])):
        for i in range(SIDES):
            if (k, i) in skip: continue
            out = lambda j: way(j - .5) + (0, slope, 0)
            # The side i lies between the corners i - 1 and i.
            s.face([a[i], a[i - 1], b[i - 1], b[i]], paint, [(u(i + .5), v[k]), (u(i - .5), v[k]), (u(i - .5), v[k + 1]), (u(i + .5), v[k + 1])],
                   [out(i + 1), out(i), out(i), out(i + 1)], name=f'{name} {k} {i}', **kw)


def lid(s: Grown, corners: np.ndarray, paint, up: bool, name: str, **kw) -> None:
    """What closes a round: strips across it."""
    n = [(0, 1 if up else -1, 0)] * 4
    for i in range(SIDES // 2 - 1):
        s.face([corners[i], corners[i + 1], corners[SIDES - 2 - i], corners[SIDES - 1 - i]], paint, n=n, name=f'{name} {i}', m='greatwood', **kw)


def lumps(r, much: float, low: float = 0) -> np.ndarray:
    """How far each of the sixteen sides lies in from the round: a few broad hollows."""
    a = np.arange(SIDES) * 2 * math.pi / SIDES
    out = sum(r.random() * np.cos(k * a + r.random() * 6.283) / k ** .5 for k in (1, 2, 3))
    out = (out - out.min()) / np.ptp(out)
    return low + much * out


def heartwood(p: Paint, c: Place) -> None:
    """Broken across, or so rough that one need not say how: nobody looks at it from near."""
    p.fill(Tone('#3b3028', '#5a4a3d', '#77654f'), np.clip(.45 + (p.cloud(5, 'g', octaves=3) - .5) * .8, 0, 1), of='wood')


class Arm:
    """A root as it leaves the trunk, runs down and out over the ground and into it. {@code turn}: where it points as it leaves and where its end is seen from the
    middle of the tree, in degrees from north by east; {@code far}: how far its end is; {@code high}: how far up it begins; {@code stout}: how thick it is.
    {@code out}: over the edge of the thing it is as thick and as high as a {@code tree_root}, which may go on from there; where none does, it goes into the ground
    just beyond. {@code from_}: how far from the middle it begins, if it leaves another root."""

    def __init__(self, turn, far: float, high: float = 44, stout: float = 1.0, out: bool = False, sway: float = 0, from_: float = 0):
        self.turn, self.far, self.high, self.stout, self.out, self.sway, self.from_ = turn, far, high, stout, out, sway, from_

    def joints(self) -> list[tuple]:
        """At each of them: the middle of its back, across it to the right, half its width there and at its foot, how high that is and how much nearer to the tree."""
        z, r0, h = self.stout, self.from_ or 19.5, self.high
        if self.from_:
            r = r0 + (self.far - r0) * np.array((0, .36, .7, 1))
            y, c, b = h * np.array((1, .74, .4, 0)) + (0, 0, 0, -.5), np.array((1.2, 1.8, 1.6, .9)) * z, np.array((3, 3.8, 3.4, 2)) * z
        else:
            r = r0 + (self.far - r0) * np.array((0, .22, .47, .74, 1))
            y = np.array((h, h * .66, h * .37, h * .17 + 1.2 * z, -.5))
            c, b = np.array((2, 3.2, 3.4, 2.7, 1.3)) * z, np.array((6, 9.2, 9.2, 6.8, 3)) * z
        if self.out: y[-1], c[-1], b[-1] = ROOT_TOP, ROOT_BACK, ROOT_FOOT
        # Where it is steep its foot lies as far in as below, square to it, or its sides would be long slivers; from the middle on that is on the ground.
        low, in_ = np.maximum(y - 9, -.5), np.zeros(len(y))
        if not self.from_: low, in_ = np.array((y[0] - 4, y[1] - 7, -.5, -.5, -.5 if not self.out else -.5)), np.array((8, 9.5, 9, 3.2, 0))
        t = (r - r[0]) / (r[-1] - r[0])
        a = np.radians(self.turn[0] + (self.turn[1] - self.turn[0]) * t ** 1.3 + self.sway * np.sin(t * 2 * math.pi) * t)
        at = np.stack([r * np.sin(a), y, -r * np.cos(a)], 1)
        go = np.gradient(at, axis=0)
        go[:, 1] = 0
        if self.out:                                                    # square to the edge it goes over
            x, _, z_ = at[-1]
            go[-1] = (0, 0, np.sign(z_)) if abs(z_) > abs(x) else (np.sign(x), 0, 0)
        go = go / np.linalg.norm(go, axis=1, keepdims=True)
        out = [(p, np.array((-g[2], 0, g[0])), c_, b_, l, i) for p, g, c_, b_, l, i in zip(at, go, c, b, low, in_)]
        if self.out: out.append((at[-1] + go[-1] * 6 - (0, ROOT_TOP + .8, 0), out[-1][1], ROOT_BACK * .7, ROOT_FOOT * .6, -.9, 0))
        return out


ROOT_TOP, ROOT_BACK, ROOT_FOOT = 3.4, 1.5, 3.2                          # a root where it goes from one block into the next: how high, half its width on top and at its foot


def tube(s: Grown, joints: list[tuple], paint, name: str, u0: float, v0: float, middle=None, far=None, **kw) -> None:
    """A root over its {@code joints} ({@link Arm#joints}), three faces round. The first of what its corners say is how dark it is there, the second how far out along
    it. {@code middle}: the trunk it leans on, from which its steep part leans away."""
    rows, run = [], 0.0
    for k, (at, right, back, foot, low, near) in enumerate(joints):
        at = np.array(at, float)
        before, after = np.array(joints[max(k - 1, 0)][0]), np.array(joints[min(k + 1, len(joints) - 1)][0])
        if k: run += float(np.linalg.norm(at - before))
        go = after - before
        up = np.cross(right, go) if np.cross(right, go)[1] > 0 else np.cross(go, right)
        up = up / np.linalg.norm(up)
        in_ = (0, 0, 0) if middle is None else (at - middle) * (1, 0, 1) / np.linalg.norm((at - middle) * (1, 0, 1)) * near
        side = math.hypot(foot - back, at[1] - low, near)
        dark, t = .85 * (1 - min(1, max(0, low) / 44)), k / (len(joints) - 1) if far is None else far[k]
        rows.append([(at - right * foot - in_ + (0, low - at[1], 0), (u0 - (back + side) * 2, v0 + run * 2), -right * .9 + up * .3, (dark, t)),
                     (at - right * back, (u0 - back * 2, v0 + run * 2), -right * .42 + up, (0, t)), (at + right * back, (u0 + back * 2, v0 + run * 2), right * .42 + up, (0, t)),
                     (at + right * foot - in_ + (0, low - at[1], 0), (u0 + (back + side) * 2, v0 + run * 2), right * .9 + up * .3, (dark, t))])
    for k, (p, q) in enumerate(zip(rows, rows[1:])):
        for i in range(3):
            four = p[i], p[i + 1], q[i + 1], q[i]
            s.face([f[0] for f in four], paint, [f[1] for f in four], [f[2] for f in four], [f[3] for f in four], name=f'{name} {k} {i}', detail=.8 if k < 2 and i != 1 and middle is not None else 1, **kw)


ARMS = [Arm((-55, -21.8), 43.08, 40, .98, True, -3), Arm((55, 42), 44, 43, 1.1, sway=3), Arm((84, 90), 40, 47, 1.2, True, -4), Arm((125, 134), 47, 38, 1.0, sway=5),
        Arm((168, 180), 40, 47, 1.2, True, 4), Arm((212, 207), 41, 36, .95, sway=-4), Arm((256, 270), 40, 45, 1.12, True, 4), Arm((298, 311), 48, 41, 1.05, sway=-5),
        Arm((50, 66), 43, 11, 1.0, from_=29), Arm((131, 112), 44, 9, .95, from_=31), Arm((174, 158), 44, 11, 1.0, from_=30), Arm((303, 290), 43, 10, .9, from_=30), Arm((209, 226), 43, 8, .85, from_=30)]


def hollow(s: Grown, rings, bark, inside, **kw) -> None:
    """The hole between two roots at the front, a crooked one: round it the bark has grown a lip; behind it the trunk is empty as far as its middle, high enough
    for one who crouches."""
    def on(x, y):
        """Where that is on the outside."""
        k = min(range(3), key=lambda j: abs((rings[j][0][1] + rings[j + 1][0][1]) / 2 - y))
        t = np.clip((y - rings[k][0][1]) / (rings[k + 1][0][1] - rings[k][0][1]), 0, 1)
        edge = np.array([rings[k][i % SIDES] * (1 - t) + rings[k + 1][i % SIDES] * t for i in (1, 0, 15, 14)])
        return np.array((x, y, np.interp(x, edge[::-1, 0], edge[::-1, 2])))
    rim = [on(*q) for q in ((26.6, -.5), (28.2, 11), (33, 21.5), (39.5, 27), (48.6, 17), (52.6, -.5))]
    at = {(j, i): np.array(rings[j][i % SIDES]) for j in range(3) for i in (14, 15, 0, 1)}
    u = lambda q: -math.degrees(math.atan2(q[0] - 40, 40 - q[2])) / 360 * ROUND
    out = lambda q: np.array((q[0] - 40, 0, q[2] - 40)) / math.hypot(q[0] - 40, q[2] - 40)
    exact = {id(q): -ROUND * ((i + .5) - (SIDES if i > 8 else 0)) / SIDES for (_, i), q in at.items()}
    round_ = [(at[0, 14], at[1, 14], rim[1], rim[0]), (at[1, 14], at[2, 14], rim[2], rim[1]), (at[2, 14], at[2, 15], rim[2]), (at[2, 15], at[2, 0], rim[3], rim[2]),
              (at[2, 0], at[2, 1], rim[3]), (at[2, 1], at[1, 1], rim[4], rim[3]), (at[1, 1], at[0, 1], rim[5], rim[4])]
    for i, q in enumerate(round_):
        s.face(q, bark, [(exact.get(id(p), u(p)), (48 - p[1]) * 2) for p in q], [out(p) + (0, .12, 0) for p in q], [(float(np.interp(p[1], *DARK)), 0) for p in q], name=f'round it {i}', **kw)
    mid, n = np.array((39.5, 6, 0)), np.array((0, 0, -1.))
    away = [(p - mid) * (1, 1, 0) / np.linalg.norm((p - mid) * (1, 1, 0)) for p in rim]
    lip = lambda by, up: [p + w * by * e + n * up * e for p, w, e in zip(rim, away, (.7, 1.1, .8, 1.3, .9, .6))]
    outer, top, inner = lip(8.5, -2.2), lip(3.2, 2.2), lip(-1, .8)
    for i in range(5):
        for j, (a, b, up, low) in enumerate(((outer, top, .75, .15), (top, inner, .1, -.9))):
            q = [a[i], a[i + 1], b[i + 1], b[i]]
            look = [n + away[k] * e for k, e in ((i, up), (i + 1, up), (i + 1, low), (i, low))]
            s.face(q, bark, [(u(p), (48 - p[1]) * 2 + 3 * j) for p in q], look, [((.2, 0), (0, .5))[j][e] * np.array((1, 0)) for e in (0, 0, 1, 1)], name=f'lip {i} {j}', **kw)
    belly = [(27.4, -.5, 27), (27.6, 14, 27), (32.5, 25.5, 28), (43, 27.5, 28), (51.6, 17, 27), (52.6, -.5, 27)]
    end = [(31, -.5, 41), (31.4, 11, 42), (35, 19.5, 43), (41.5, 21.5, 43), (48.6, 12, 42), (49, -.5, 41)]
    for d, (a, b) in enumerate(((inner, belly), (belly, end))):
        for i in range(5):
            q = [a[i], a[i + 1], b[i + 1], b[i]]
            look = np.array((40, 8, 30)) - np.mean(q, 0)
            s.face(q, inside, [(0, 0)] * 4, [look] * 4, [(d / 2,), (d / 2,), (d / 2 + .5,), (d / 2 + .5,)], m='greatwood', name=f'inside {d} {i}', detail=.75, **kw)
    for i, q in enumerate(((end[0], end[1], end[4], end[5]), (end[1], end[2], end[3], end[4]))):
        s.face(q, inside, n=[n] * 4, more=[(1,)] * 4, m='greatwood', name=f'inside end {i}', detail=.75, **kw)


def rotten(tn: Tone, light: float = .5):
    """The inside of a hollow tree: crumbling, in long fibres and cubes, black further in."""
    def paint(p, c):
        x = p.cloud(2.2, 'fibre', octaves=3, stretch=9) - .5
        p.fill(tn, np.clip(light + x * .7 + (p.cloud(9, 'broad', octaves=3) - .5) * .5, 0, 1), of='wood')
        p.lift(-step(np.abs(p.cloud(7, 'check', octaves=3, stretch=.5) - .5), .035, .01) * .08)
        shaded(p, np.clip(.86 - .5 * c.more[..., 0] - .01 * np.clip(c.y - 8, 0, 30), .26, 1))
    return paint


DARK = (-.5, 13, 30, 39, 48), (.66, .46, .16, .04, 0)                    # how dark it is on the trunk between its roots, by the height


def roots(s: Grown, bark, inside, mark: str) -> None:
    """The foot of a great tree: it widens, eight roots leave it, and between two of them it is hollow."""
    r = np.random.default_rng(seed_of('great_roots'))
    wide = lumps(r, 2.2)
    rings = [ring(FLAT + (5.4 - wide, 3.2 - wide * .8, 1.1 - wide * .5, .3 - wide * .2, np.zeros(SIDES))[i], y, (40, 40)) for i, y in enumerate(DARK[0])]
    dark = DARK[1]
    for k in range(4):
        for i in range(SIDES):
            if k < 2 and i in (15, 0, 1): continue
            a, b = rings[k], rings[k + 1]
            u = lambda j: -ROUND * j / SIDES
            v = lambda y: (48 - y) * 2
            n = lambda j: way(j - .5) + (0, .12, 0)
            s.face([a[i], a[i - 1], b[i - 1], b[i]], bark, [(u(i + .5), v(a[0][1])), (u(i - .5), v(a[0][1])), (u(i - .5), v(b[0][1])), (u(i + .5), v(b[0][1]))],
                   [n(i + 1), n(i), n(i), n(i + 1)], [(dark[k], 0), (dark[k], 0), (dark[k + 1], 0), (dark[k + 1], 0)], name=f'foot {k} {i}', mark=mark)
    hollow(s, rings, bark, inside, mark=mark)
    mid = np.array((40, 0, 40))
    for i, a in enumerate(ARMS):
        joints = [(mid + p, *more) for p, *more in a.joints()]
        tube(s, joints, bark, f'root {i}', -ROUND * a.turn[0] / 360, (48 - a.high) * 2, None if a.from_ else mid, (0, .3, .6, .85, 1, 1) if not a.from_ else (.6, .75, .9, 1), mark=mark)
    lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark=mark)


ROOTS_SHAPE = [(16, 26, 32, 64, 48, 48), (32, 26, 16, 48, 48, 64), (23, 26, 23, 57, 48, 57),                                        # over the hollow
               (16, 0, 30, 29, 26, 50), (51, 0, 30, 64, 26, 50), (22, 0, 22, 29, 26, 30), (51, 0, 22, 58, 26, 30), (23, 0, 42, 57, 26, 58), (32, 0, 58, 48, 26, 64),      # and round it
               (8, 0, 36, 16, 12, 45), (0, 0, 37, 8, 6, 43), (64, 0, 35, 72, 12, 44), (72, 0, 37, 80, 6, 43), (35, 0, 64, 44, 12, 72), (37, 0, 72, 43, 6, 80),
               (20, 0, 8, 28, 7, 22), (57, 0, 14, 66, 9, 24), (61, 0, 55, 71, 8, 66), (12, 0, 16, 23, 8, 27), (22, 0, 58, 30, 8, 68)]


def coats() -> dict:
    """The three great trees: for each its skin and the painter of its bark. What the corners say first is how dark it is there, then how far out along a root."""
    cedar, dead, burnt = cedar_bark(), dead_bark(), burnt_bark()

    def light(p, c, side=.05, up=.2):
        shaded(p, lit(c, side, up) * (1 - .5 * c.more[..., 0]))
        return np.clip(-(c.n @ SKY), 0, 1), np.clip(c.n[..., 1], 0, 1), c.more[..., -1] if c.more.shape[-1] > 1 else 0

    def bark(p, c):
        cedar.lay(p, c)
        shady, up, far = light(p, c)
        low = np.clip(1 - c.y / 40, 0, 1) if c.more.shape[-1] > 1 else 0
        mossed(p, c, cedar, np.clip(.03 + .38 * shady ** 1.5 + .2 * low + .7 * up * (.3 + .7 * far) - .25 * c.more[..., 0], 0, .95))

    def grey(p, c):
        dead.lay(p, c)
        shady, up, far = light(p, c)
        low = np.clip(1 - c.y / 30, 0, 1) if c.more.shape[-1] > 1 else 0
        mossed(p, c, dead, np.clip(.16 * low * shady + .3 * up * far, 0, .5), CRUST, .42)

    def black(p, c):
        burnt.lay(p, c)
        shady, up, far = light(p, c, .035, .16)
        lies = burnt.at(burnt.moss, c) + (burnt.at(burnt.fine, c) - .5) * .12
        ash = step(lies, *(1 - np.clip(.55 * up * (.3 + .7 * far), 0, .8) + k for k in (0, .04)))
        p.lay(DUSTY, ash * .85, np.clip(.45 + (burnt.at(burnt.domes, c) - .5) * .7 + .15 * up, 0, 1), up=.4)
    return {'cedar': bark, 'dead': grey, 'burnt': black}


@makes('great_roots')
def great_roots(k):
    """What a great trunk stands on: five blocks wide, three high, eight roots that run out over the ground, and between two of them, at the front, a hollow."""
    looks, coat = {}, coats()
    for kind, tn, t in (('cedar', INNER, .42), ('dead', HUSK, .6), ('burnt', COAL, .4)):
        s = looks[f'kind={kind}'] = Grown(f'great_roots_{kind}')
        roots(s, coat[kind], rotten(tn, t), kind)
        s.bake()
    k.big('great_roots', (5, 3, 5), None, states=looks, shape=ROOTS_SHAPE, hollow=True)


def girdle(s: Grown) -> None:
    """The thick straw rope of a tree that is a god's, white paper and straw hanging from it: put on every new year, the last time thirty years ago."""
    turns = 32
    high = lambda a: 27.5 + 2.4 * math.cos(a + 2.6) + .7 * math.cos(3 * a)
    around = np.linspace(0, 2 * math.pi, SIDES + 1)
    profile = ((-1.4, 3.6), (2.7, 2.1), (2.9, -1.7), (-1.4, -3.4))
    out = lambda a: np.array((math.sin(a), 0, -math.cos(a)))
    at = lambda a, j: np.array((24, high(a), 24)) + out(a) * (24.3 / math.cos(math.pi / SIDES) * .985 + profile[j][0]) + (0, profile[j][1], 0)
    look = lambda a, j: out(a) * (.35, 1, 1, .3)[j] + (0, (.9, .45, -.45, -.9)[j], 0)

    def straw(p, c):
        """Two strands laid round each other, each of many straws."""
        across, along = c.v, c.u
        turn = (along / ROUND * turns + across / 34) % 1
        x = p.cloud(1.6, 'straw', octaves=2, stretch=1) - .5
        lines = np.sin((along / ROUND * turns * 5.2 + across / 6.4) * 2 * math.pi)
        p.fill(HEMP, np.clip(.5 + .24 * np.sin(turn * math.pi) + lines * .1 + x * .3, 0, 1))
        p.lift(-step(np.abs(turn - .5), .40, .47) * .15)
        shaded(p, lit(c, .04, .16))
        m = step(p.cloud(8, 'green', octaves=4), .68, .75) * step(c.n[..., 1], -.1, .5)
        p.lay(MOSSY, m * .8, .5)
    for i in range(SIDES):
        a, b = around[i], around[i + 1]
        for j in range(3):
            v = (0, 9, 17, 26)
            s.face([at(a, j), at(b, j), at(b, j + 1), at(a, j + 1)], straw, [(-a / 6.2832 * ROUND, v[j]), (-b / 6.2832 * ROUND, v[j]), (-b / 6.2832 * ROUND, v[j + 1]), (-a / 6.2832 * ROUND, v[j + 1])],
                   [look(a, j), look(b, j), look(b, j + 1), look(a, j + 1)], m='greatrope', name=f'rope {i} {j}')
    r = np.random.default_rng(seed_of('girdle'))

    def folded_(which: int):
        """A strip of paper cut and folded in a zigzag, gone yellow, its end torn."""
        def paint(p, c):
            u, v = p.x / p.w, p.y / p.h
            k = np.minimum((v * 4.2).astype(int), 3)
            left = np.array((.02, .3, .08, .4))[k] + (.5 - np.abs((v * 4.2) % 1 - .5)) * .0
            slope = ((v * 4.2) % 1) * .16
            there = step(u, left + slope, left + slope + .03) * step(u, left + slope + .5, left + slope + .47)
            ragged = v + (p.cloud(3, 'end', which, octaves=3) - .5) * .1
            there = there * step(ragged, (.98, .74, .93, .88)[which % 4], (.96, .72, .91, .86)[which % 4])
            p.fill(PAPER, np.clip(.62 - .22 * ((v * 4.2) % 1) + (p.cloud(5, 'stain', which, octaves=3) - .5) * .5 - .25 * step(v, .5, 1), 0, 1))
            shaded(p, .95 + .05 * (c.n @ SKY))
            p.cut(1 - there)
        return paint

    def tassel(p, c):
        x = p.cloud(1.3, 'straws', octaves=3, stretch=14) - .5
        p.fill(HEMP, np.clip(.56 + x * .9 - .3 * step(p.y, 5, 0) - .16 * p.y / p.h, 0, 1))
        shaded(p, lit(c, .08))
        p.cut(step(p.y + x * 16, p.h - 3, p.h - 2.4))
    for i, turn in enumerate((8, 41, 83, 128, 171, 214, 256, 300, 334)):
        a = math.radians(turn + r.uniform(-5, 5))
        side, foot = np.array((math.cos(a), 0, math.sin(a))), np.array((24, high(a) - 2.6, 24)) + out(a) * 25.6
        if i % 3 == 1:                                                  # straw
            for k in range(4):
                b0, b1 = a + 1.5708 * k + .785, a + 1.5708 * (k + 1) + .785
                ring_ = lambda q, wide, y: foot + out(a) * .8 + np.array((math.sin(q), 0, -math.cos(q))) * wide + (0, y, 0)
                s.face([ring_(b0, 1.0, 0), ring_(b1, 1.0, 0), ring_(b1, 2.0, -9.5), ring_(b0, 2.0, -9.5)], tassel, n=[np.array((math.sin(b0 + .785), 0, -math.cos(b0 + .785)))] * 4, m='greatrope', name=f'tassel {i} {k}', detail=1.5, both=True)
            continue
        wide, tall, lean = 3.6, r.uniform(11, 14), r.uniform(-.1, .1)
        top = foot + out(a) * .5
        down = np.array((0, -tall, 0)) + side * lean * tall + out(a) * r.uniform(.2, 1.6)
        s.face([top + side * wide, top - side * wide, top - side * wide + down, top + side * wide + down], folded_(i), n=[out(a)] * 4, m='greatpaper', name=f'paper {i}', detail=2, both=True)


@makes('great_trunk')
def great_trunk(k):
    """Four blocks of a trunk nearly three thick: a cedar's, the same with the rope of a god's tree round it, a dead one's, a burnt one's. One stands on the next, however each is turned."""
    looks = {}
    coat = coats()
    for kind in ('cedar', 'roped', 'dead', 'burnt'):
        s = looks[f'kind={kind}'] = Grown(f'great_trunk_{kind}')
        of = 'cedar' if kind == 'roped' else kind
        r = np.random.default_rng(seed_of('great_trunk', of))
        rings = [ring(FLAT - (np.zeros(SIDES) if y in (0, 64) else lumps(r, 1.7 if of == 'cedar' else 2.4)), y, (24, 24)) for y in (0, 16, 32, 48, 64)]
        shell(s, rings, [128, 96, 64, 32, 0], coat[of], 'bark', mark=of)
        with s.only(up=False): lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark='any')
        if kind == 'roped': girdle(s)
    share(*looks.values())
    k.big('great_trunk', (3, 4, 3), None, states=looks, shape=[(0, 0, 16, 48, 64, 32), (16, 0, 0, 32, 64, 48), (7, 0, 7, 41, 64, 41)], texture='great_trunk')


def snag(s: Grown, rings, v, bark, inside, tall, **kw) -> None:
    """A trunk that broke off over its topmost round: its outer wood stands up in long teeth, {@code tall} each, within them it is hollow and more splinters stand."""
    shell(s, rings, v, bark, 'bark', **kw)
    base, r = rings[-1], np.random.default_rng(seed_of('snag'))
    y0, u, mid = base[0][1], lambda i: -ROUND * i / SIDES, np.array((24, 0, 24))
    out = lambda p: (p - mid) * (1, 0, 1) / np.linalg.norm((p - mid) * (1, 0, 1))
    low = np.array([max(y0 + 1, min(tall[i], tall[(i + 1) % SIDES]) - r.uniform(4, 15)) for i in range(SIDES)])
    rim = np.array([(*(p * (1, 0, 1) - out(p) * (h - y0) * .05)[[0]], h, (p - out(p) * (h - y0) * .05)[2]) for p, h in zip(base, low)])
    inner = np.array([p - out(p) * 4.6 - (0, 3.5, 0) for p in rim])
    well = np.array([mid + out(p) * 11.5 + (0, y0 - 9, 0) for p in rim])
    v_ = lambda y: v[-1] - (y - y0) * 2
    for i in range(SIDES):
        h = i - 1
        m = (rim[i] + rim[h]) / 2
        peak = m - out(m) * (tall[i] - m[1]) * .07 + (0, tall[i] - m[1], 0) + np.cross(out(m), (0, 1, 0)) * r.uniform(-3, 3)
        n = [out(p) + (0, .1, 0) for p in (base[i], base[h], rim[h], rim[i])]
        s.face([base[i], base[h], rim[h], rim[i]], bark, [(u(i + .5), v[-1]), (u(i - .5), v[-1]), (u(i - .5), v_(rim[h][1])), (u(i + .5), v_(rim[i][1]))], n, [(0,)] * 4, name=f'tooth {i} foot', **kw)
        s.face([rim[i], rim[h], peak], bark, [(u(i + .5), v_(rim[i][1])), (u(i - .5), v_(rim[h][1])), (u(i), v_(peak[1]))], [n[3], n[2], out(m)], [(0,)] * 3, name=f'tooth {i}', **kw)
        split = [(0,), (0,), (0,)]
        s.face([inner[h], inner[i], peak], inside, n=[-out(m) + (0, .3, 0)] * 3, more=[(.5,), (.5,), (0,)], m='greatwood', name=f'tooth {i} in', detail=.75, **kw)
        for j, side in ((i, 1), (h, -1)):
            s.face([rim[j], inner[j], peak], inside, n=[np.cross((0, 1, 0), out(m)) * -side + (0, .4, 0)] * 3, more=[(0,), (.4,), (0,)], m='greatwood', name=f'tooth {i} side {side}', detail=.75, **kw)
        s.face([inner[i], inner[h], well[h], well[i]], inside, n=[-out(m) + (0, .3, 0)] * 4, more=[(.5,), (.5,), (1.1,), (1.1,)], m='greatwood', name=f'well {i}', detail=.75, **kw)
    lid(s, well, lambda p, c: inside(p, Place(np.stack([c.u, c.v], -1), np.stack([c.x, c.y, c.z], -1), c.n, np.full((*c.u.shape, 1), 1.1))), True, 'floor', detail=.5, **kw)
    for i in range(6):                                                  # splinters of the heart
        a, far = i * 1.05 + r.uniform(-.3, .3), r.uniform(3, 9)
        foot, wide = mid + (math.sin(a) * far, y0 - 9.5, -math.cos(a) * far), r.uniform(2.6, 4)
        top = foot + (r.uniform(-3, 3), r.uniform(20, 34) + (tall.max() - 52) * .5, r.uniform(-3, 3))
        three = [foot + np.array((math.sin(a + q), 0, -math.cos(a + q))) * wide for q in (0, 2.1, 4.2)]
        for j in range(3):
            q = [three[j], three[j - 1], top]
            s.face(q, inside, n=[(np.mean(q[:2], 0) - foot) * (1, 0, 1) + (0, .2, 0)] * 3, more=[(.8,), (.8,), (0,)], m='greatwood', name=f'splinter {i} {j}', detail=.75, **kw)


def stub(s: Grown, at, way_, long: float, thick: float, bark, inside, name: str, **kw) -> None:
    """What is left of a dead limb: six sides, thinner outwards, broken across."""
    d = np.array(way_, float) / np.linalg.norm(way_)
    a = np.cross(d, (0, 1, 0))
    a = a / np.linalg.norm(a)
    b = np.cross(a, d)
    ring_ = lambda t, wide: [np.array(at) + d * t + (a * math.cos(q) + b * math.sin(q)) * wide for q in np.arange(6) * math.pi / 3]
    p, q = ring_(-3, thick * 1.35), ring_(long, thick * .72)
    q = [e + d * (1.6 if i % 2 else -.9) for i, e in enumerate(q)]
    for i in range(6):
        n = lambda e, o: e - (np.array(at) + d * ((e - np.array(at)) @ d))
        four = [p[i], p[i - 1], q[i - 1], q[i]]
        s.face(four, bark, [(i * 5, 0), (i * 5 - 5, 0), (i * 5 - 5, long * 2), (i * 5, long * 2)], [n(e, 0) for e in four], [(.2,), (.2,), (0,), (0,)], name=f'{name} {i}', **kw)
    end = np.array(at) + d * (long - 1.5)
    for i in range(6): s.face([q[i], q[i - 1], end], inside, n=[d] * 3, more=[(0,), (0,), (.5,)], m='greatwood', name=f'{name} end {i}', **kw)


@makes('great_trunk_top')
def great_trunk_top(k):
    """Where a great trunk ends: a cedar's thins until a trunk of the common thickness goes on from it; a dead or a burnt one is broken off in long splinters."""
    coat, looks = coats(), {}
    s = looks['kind=cedar'] = Grown('great_trunk_top_cedar')
    r = np.random.default_rng(seed_of('great_trunk_top'))
    rings = [ring(np.full(SIDES, far) - lumps(r, much), y, (24, 24)) for y, far, much in ((0, FLAT, 0), (16, 21.8, 1.6), (32, 18.6, 1.6), (48, 14.4, 1.2), (64, 10.2, .4))]
    shell(s, rings, [128, 96, 64, 32, 0], coat['cedar'], 'bark', slope=.22, mark='cedar')
    lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark='any')
    for i, (y, turn, far, long, thick, up) in enumerate(((11, 70, 21, 9, 2.6, .25), (25, 205, 19, 7, 2.2, -.1), (37, 318, 16, 10, 2.1, .35), (52, 140, 12.5, 8, 1.7, .5))):
        d = np.array((math.sin(math.radians(turn)), up, -math.cos(math.radians(turn))))
        stub(s, np.array((24, y, 24)) + d * (1, 0, 1) * far, d, long, thick, coat['cedar'], rotten(INNER, .55), f'stub {i}', mark='cedar')
    for kind, tn in (('dead', SILVER), ('burnt', COAL)):
        s = looks[f'kind={kind}'] = Grown(f'great_trunk_top_{kind}')
        r = np.random.default_rng(seed_of('great_trunk_top', kind))
        a = np.arange(SIDES) / SIDES * 2 * math.pi - (2.4 if kind == 'dead' else 4.4)
        tall = 31 + 28 * np.clip(np.cos(a), 0, 1) ** 2 + 7 * np.clip(np.cos(3 * a + 1), 0, 1) + r.uniform(-7, 5, SIDES)
        rings = [ring(FLAT - lumps(r, much), y, (24, 24)) for y, much in ((0, 0), (12, 2.4), (23, 3))]
        snag(s, rings, [128, 104, 82], coat[kind], rotten(tn, .55 if kind == 'dead' else .5), np.clip(tall, 30, 63), mark=kind)
    for s in looks.values(): s.bake()
    k.big('great_trunk_top', (3, 4, 3), None, states=looks, shape=[(0, 0, 16, 48, 28, 32), (16, 0, 0, 32, 28, 48), (6, 0, 6, 42, 28, 42), (10, 28, 10, 38, 44, 38), (15, 44, 15, 33, 62, 33)],
          hollow=True)
