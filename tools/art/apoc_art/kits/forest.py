"""The woods nobody has cut in: the great trees, whole, dead and burnt, their roots, what is left of them on the ground, and the fern below.

A great tree is a skin over a net of corners ({@link Grown#face}). Its bark is painted once, unrolled ({@link Skin}), and each face of the net shows its piece
of that, at 32 texels to a block however it lies; so the furrows run from the roots into the trunk and on into the top. Light, damp and moss are not on the
unrolled bark but are laid on face by face, by where a place is and which way it looks ({@link Place}). The game gives none of it a shade by side: sixteen
sides would come out as four, and the trunk as a box.

MISSING: cedar_trunk and a bough in the cedar's bark (they come later). Until then town_trunk and town_branch go on from great_trunk_top; they are greyer.
"""
from __future__ import annotations

import functools
import math

import numpy as np

from PIL import Image

from .. import materials
from ..few import flat, fresh
from ..materials import mat
from ..solid import Mat, Patch, Solid
from ..stuff import paste
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import makes
from .land import apart
from .nature import Growth, icon

CRUST = Tone('#3a3d33', '#4d5145', '#64695b', '#7c8171', '#969a88', of='moss')                    # dry grey moss
CEDAR = Tone('#251d17', '#3a2e25', '#544437', '#6e5b4a', '#887461', '#a38f7b', of='wood')
INNER = Tone('#34251b', '#4e382a', '#684c3a', '#80634d', '#957963', of='wood')                    # where a strip has come off: redder, younger
ROT = Tone('#29211a', '#413328', '#5a4838', '#756049', '#91795f', of='wood')                          # the wood inside
WEATHER = Tone('#5b554b', '#78715f', '#948c7a', of='wood')
SILVER = Tone('#35312b', '#4d483f', '#676156', '#807a6d', '#999385', '#aea899', of='wood')
HUSK = Tone('#211c18', '#332c26', '#483f37', '#5f554a', '#786d60', of='wood')                      # dead bark
LICHEN = Tone('#5f6557', '#7b8172', '#979c8b', '#aeb2a1', of='moss')
COAL = Tone('#121110', '#1f1c1b', '#2d2a28', '#3e3a37', '#514c48', '#68625c', of='char')
DUSTY = Tone('#5d5851', '#7d7870', '#9a958c', '#b3aea4', of='dust')
SCAR = Tone('#2c211b', '#443329', '#5f493b', '#776050', of='wood')
HEMP = Tone('#3b3427', '#574d3a', '#756a51', '#92866a', '#aca083', of='straw')
PAPER = Tone('#7d796b', '#a09b8a', '#bdb8a6', '#d0cbb9', of='paper')
FRESH = Tone('#4d3f30', '#6c5a46', '#8b765d', '#a69076', '#bba68c', of='wood')                      # sawn not long ago
HEART = Tone('#3e2d22', '#594333', '#745846', '#8a6e5a', '#9e826b', of='wood')
EARTH = Tone('#26221b', '#393329', '#4d4538', '#635a49', of='soil')
FROND = Tone('#242918', '#363f23', '#4d5635', '#646f4b', '#7d8660', '#989e78', of='leaf')
WITHER = Tone('#2d271a', '#453c28', '#5e5338', '#796c4b', '#94875f', of='leaf')
MOSSY = Tone('#26291a', '#373c24', '#4a5030', '#5e6542', '#747a57', '#8c916c', of='moss')

for _n, _of in (('greatbark', 'wood'), ('greatwood', 'wood'), ('greatcoal', 'char'), ('greatmoss', 'moss'), ('greatrope', 'straw'), ('greatpaper', 'paper'), ('greatchips', 'wood'), ('greatleaf', 'leaf')):
    materials.PLAIN.setdefault(_n, lambda of=_of: Mat(lambda: Paint(1, 1, 'forest').fill('#5b4a3e'), edge=0, grime=0, ao=0, of=of))      # all of it painted by its own painter


SOLE = -.5                                                              # how deep in the ground what stands on it ends

SHEET = (16, *range(32, 513, 32))                                                      # how wide and high a sheet may be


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
    """A face of which the corners do not quite lie in one plane: they stay where they are, or there would be a crack beside the next one. {@code places}: where on
    its picture (0..1) each corner is that it was given by."""

    def corner(self, a: float, b: float) -> np.ndarray:
        near = min(range(len(self.poly)), key=lambda i: (self.poly[i][0] - a) ** 2 + (self.poly[i][1] - b) ** 2)
        return self.at[near]


class Grown(Solid):
    """What has grown: faces over a net of corners, each painted whole by its painter, light and all. A face that is bent comes out as two flat ones with one
    picture, and one that shows from behind has the same picture there too."""

    def __init__(self, name: str, **kw):
        super().__init__(name, **{'ground': False, 'dirt': 0, 'wear': 0, **kw})
        self.soles: list[np.ndarray] = []

    def face(self, pts, paint, uv=None, n=None, more=None, m: str = 'greatbark', both: bool = False, detail: float = 1.0, name: str = 'face', mark=None, bend: float = .06) -> Bent | None:
        """A face by its three or four corners; {@code paint(p, place)} paints it. {@code uv}: where they are on the unrolled skin; {@code n}: which way the
        surface looks there, which also says on which side the face is (else its corners go counter-clockwise from the front); {@code more}: numbers to be
        spread over it. {@code mark}: faces of this name in several looks are one picture ({@link share}).
        {@code bend}: how far its corners may be from one plane before it is split."""
        turn, move = self.stack[-1]
        P = np.array([turn @ np.array(q, float) + move for q in pts])
        keep = [i for i in range(len(P)) if np.linalg.norm(P[i] - P[i - 1]) > 1e-3]
        if len(keep) < 3: return None
        given = len(P)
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
        for t in ([None] if np.abs(off).max() < bend else tris):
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
        first.places = [ab[keep.index(i if i in keep else i - 1)] for i in range(given)]      # one left out lies where the one before it does
        return first

    def under(self, pts, of: Bent, places, look=(0, -1, 0), name: str = 'under', lent: tuple | None = None, cell=None) -> None:
        """Closes it from below, for where it hangs in the air: a face by its corners that looks down, or on the side to {@code look}. It is not painted but shows
        of the picture of {@code of} what is at {@code places} there (0..1 across and down), one to a corner; {@code lent}: whose that is, if not its own
        ({@link Patch#lent}). It goes with the block {@code of} is in, or that below it, or with the one round {@code cell}; on a whole block it is not drawn."""
        turn, move = self.stack[-1]
        P, places = np.array([turn @ np.array(q, float) + move for q in pts]), np.clip(np.array(places, float), .02, .98)
        keep = [i for i in range(len(P)) if np.linalg.norm(P[i] - P[i - 1]) > 1e-3]
        P, places = P[keep], places[keep]
        if len(P) < 3: return
        where = np.array(of.p + (of.u + of.v) / 2 if cell is None else cell) * (1, 0, 1)
        for i in ([list(range(len(P)))] if len(P) == 3 or np.abs((P - P.mean(0)) @ np.linalg.svd(P - P.mean(0))[2][2]).max() < .03 else [[0, 1, 2], [0, 2, 3]]):
            at, ab = P[i], places[i]
            n = sum(np.cross(a - at[0], b - at[0]) for a, b in zip(at[1:], at[2:]))
            if np.linalg.norm(n) < .05: continue
            if n @ look < 0: at, ab, n = at[::-1], ab[::-1], -n
            n = n / np.linalg.norm(n)
            u = (at[1] - at[0]) / np.linalg.norm(at[1] - at[0])
            v = np.cross(u, n)
            a, b = at @ u, at @ v
            on = [((s - a.min()) / np.ptp(a), (t - b.min()) / np.ptp(b)) for s, t in zip(a, b)]
            pa = Bent(at[0] + u * (a.min() - a[0]) + v * (b.min() - b[0]), u * np.ptp(a), v * np.ptp(b), n, of.mat, poly=on, round=True, name=name, cond=self.conds[-1], twin=of,
                      near=where, against='down', lent=lent, shows=[tuple(map(float, q)) for q in ab])
            pa.at = list(at)
            self.patches.append(pa)

    def sole(self, pts, of: Bent, places, name: str = 'sole') -> None:
        """{@link #under} of what lies flat on the ground, {@code SOLE} high: only as much of it as those before it have not covered, or two would lie in one plane and flicker."""
        at = np.array(pts, float)[:, [0, 2]]
        put = np.linalg.lstsq(np.c_[at, np.ones(len(at))], np.array(places, float), rcond=None)[0]
        mine = hull(at)
        if mine is None: return
        for piece in functools.reduce(lambda left, had: [q for one in left for q in less(one, had)], self.soles, [mine]):
            for i in range(1, len(piece) - 1, 2):
                q = piece[[0, *range(i, min(i + 3, len(piece)))]]
                self.under([(x, SOLE, z) for x, z in q], of, np.c_[q, np.ones(len(q))] @ put, name=name)
        self.soles.append(mine)

    def bake(self, mats=None) -> 'Grown':
        share(self, mats=mats)
        return self

    def _seen(self) -> None:
        area = lambda pa: 1 if not pa.poly else abs(sum(a[0] * b[1] - a[1] * b[0] for a, b in zip(pa.poly, pa.poly[1:] + pa.poly[:1]))) / 2
        all_, self.patches = self.patches, [pa for pa in self.patches if area(pa) > .3]          # a splinter has none of the places where it is looked for
        super()._seen()
        there = {id(pa) for pa in self.patches}
        self.patches = [pa for pa in all_ if id(pa) in there or area(pa) <= .3]

    def _bake(self, pa, mats) -> None:
        if not isinstance(pa, Bent): return super()._bake(pa, mats)     # a plain Solid's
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


def hull(at: np.ndarray) -> np.ndarray | None:
    """The corners of what is spanned by these points (x, z), one way round; None if that is next to nothing."""
    def half(pts) -> list:
        out = []
        for q in pts:
            while len(out) > 1 and cross(out[-2], out[-1], q) < 1e-6: out.pop()
            out.append(q)
        return out[:-1]
    at = sorted(map(tuple, np.round(at, 6)))
    out = np.array(half(at) + half(at[::-1]))
    return out if len(out) > 2 and ground_of(out) > .05 else None


def cross(a, b, c) -> float:
    return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])


def ground_of(at: np.ndarray) -> float:
    """How much ground it covers."""
    return abs(sum(cross(at[0], a, b) for a, b in zip(at[1:], at[2:]))) / 2


def less(one: np.ndarray, had: np.ndarray) -> list[np.ndarray]:
    """What is left of {@code one} without {@code had}, both corners of a convex shape in the order of {@link hull}: convex pieces of it."""
    out, left = [], one
    for a, b in zip(had, np.roll(had, -1, 0)):
        side = np.array([cross(a, b, q) for q in left])                 # over 0: within
        parts = []
        for sign in (1, -1):
            keep = []
            for i in range(len(left)):
                p, q, s, t = left[i], left[(i + 1) % len(left)], side[i] * sign, side[(i + 1) % len(left)] * sign
                if s >= 0: keep.append(p)
                if s * t < 0: keep.append(p + (q - p) * s / (s - t))
            parts.append(np.array(keep))
        within, beyond = parts
        if len(beyond) > 2 and ground_of(beyond) > .02: out.append(beyond)
        if len(within) < 3 or ground_of(within) < .02: break
        left = within
    else: return out
    return [one]                                                        # they do not meet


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
            mark = getattr(pa, 'mark', None)
            if mark is not None and (mark, pa.name) in known:
                pa.twin = known[mark, pa.name]
                continue
            known[mark, pa.name] = pa
            s._bake(pa, mats or mat)
            whole.patches.append(pa)
    whole._pack()
    for s in looks:
        s.sheet, s.maps, s.clear = whole.sheet, whole.maps, whole.clear
        for pa in s.patches:
            root = pa
            while root.twin is not None: root = root.twin
            pa.uv = root.uv


def on_one(k, id: str, looks: dict[str, Grown], shape) -> None:
    """A block of one cell with these looks by its state, all of them on one sheet."""
    share(*looks.values())
    names = {key: f'{id}_{key.split("=")[1]}' for key in looks}
    for key, s in looks.items():
        k.solid(names[key], s, id)
        k._row(id, key, True, s)
    k.shape(id, shape)
    k.state(id, names)
    first = next(iter(looks))
    k.item(id, looks[first], names[first])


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

    def __init__(self, p: Paint, fold: int = 1, moss: float = 15):
        self.p, self.fold, self.w, self.h = p, fold, p.w, p.h
        self.moss = even(folded(p, moss, 'moss', fold=min(fold, 4), by=34, octaves=5, rough=.62, stretch=1.5 if moss > 10 else 1))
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


def dead_bark(wide: int = ROUND, fold: int = FOLD, twist: float = TWIST) -> Skin:
    """A tree that has stood dead for thirty years: silver wood, split along its grain, and what bark still holds to it, dark, in long shreds with lichen on them."""
    p, n = Paint(wide / 32, HIGH / 32, 'great_dead', wide), round(wide / ROUND * 2 * 8) * 2
    cloud = lambda cell, *key, **kw: folded(p, cell, *key, fold=fold, **kw) - .5
    s, w = Strips(p, n, (1, 2), fold, wander=4, cell=40), Strips(p, n // 2 * 3, (0, 0), fold, key='splits', wander=3.4, cell=36)
    grain, fine = cloud(1.6, 'grain', octaves=3, stretch=20), cloud(2.4, 'rough', octaves=3, stretch=2)
    p.fill(SILVER, np.clip(.52 + grain * .62 + broad(p, 28, 'broad', octaves=3, stretch=2, fold=fold) * .42 + fine * .1, 0, 1))
    p.lay(INNER, np.clip(broad(p, 24, 'brown', octaves=4, stretch=2, fold=fold) * 2 - .25, 0, 1) * .5, np.clip(.62 + grain * .7, 0, 1))
    slit = step(w.edge, *(np.clip(cloud(11, "slit", octaves=3, stretch=4) * 5.4 - 1.1, .02, 1.9) * k for k in (1, .4)))
    p.lay(CEDAR, slit * .85, .1).raise_(-slit * .9)
    holds = even(broad(p, 20, 'holds', octaves=4, stretch=2.6, fold=fold) + np.where(s.seam, 0, (s.own - .5) * .42) + grain * .1)
    on = step(holds, .44, .47)
    inner = step(np.minimum(p.y, p.h - p.y), 1.6, 3)                    # where the sheet begins again it is not yet turned: no shade from over there
    p.lift(-np.clip(p.shift(on, 1.1, 1.5) - on, 0, 1) * .15 * inner, flat=True)
    round_ = np.cos((s.f - .34) * math.pi)
    p.lay(HUSK, on, np.clip(.42 + (s.own - .5) * .34 + grain * .5 + fine * .34 + (round_ - .5) * .2, 0, 1), up=1)
    gape = np.clip(.3 + 2.4 * (cloud(13, 'gape', octaves=3, stretch=3) + .5) ** 1.6, 0, 2.2)
    p.lay(HUSK, step(s.edge, gape, gape * .35) * on * .85, .02)
    p.lift(np.clip(on - p.shift(on, .9, .9), 0, 1) * .09 * inner, flat=True)
    crust = step(even(broad(p, 7, 'crust', octaves=5, rough=.7, fold=fold) + broad(p, 28, 'where', octaves=2, fold=fold) * .9 + fine * .16), .88, .895) * (.35 + .65 * on)
    p.lay(LICHEN, crust, np.clip(.5 + fine * 1.1, 0, 1), up=.3)
    return Skin(twisted(p, twist), fold)


def burnt_bark(wide: int = ROUND, fold: int = FOLD, twist: float = TWIST) -> Skin:
    """A tree that burnt: cracked in squares like the back of a crocodile, ash in the cracks; here and there the coal has fallen off and the wood below is brown."""
    p, n = Paint(wide / 32, HIGH / 32, 'great_burnt', wide), round(wide / ROUND * 2 * 8) * 2
    cloud = lambda cell, *key, **kw: folded(p, cell, *key, fold=fold, **kw) - .5
    s, w = Strips(p, n, (7, 11), fold, wander=3, cell=30, jag=3.5, slant=4, free=5), Strips(p, n * 2, (12, 18), fold, key='small', wander=2, cell=20, jag=2.5, slant=3, free=3)
    grain, fine = cloud(1.6, 'grain', octaves=3, stretch=9), cloud(2, 'rough', octaves=3)
    rim, small = np.minimum(s.edge, np.minimum(s.below, s.above)), np.minimum(w.edge, np.minimum(w.below, w.above))
    p.fill(COAL, np.clip(.44 + (s.own - .5) * .34 + broad(p, 28, 'broad', octaves=3, stretch=2, fold=fold) * .36 + grain * .26 + fine * .16, 0, 1))
    p.lift(-step(small, .7, .25) * .05).lift(step(small, 1.6, .9) * step(small, .5, .9) * .02, flat=True)
    p.lift((step(s.f * s.wide, 2.6, .8) + step(s.below, 2.6, .8)) * step(rim, .4, .9) * .045, flat=True)
    gape = np.clip(.5 + 2.2 * (cloud(12, 'gape', octaves=3, stretch=1.6) + .5) ** 1.5, 0, 2)
    open_ = step(rim, gape, gape * .4)
    p.lay(COAL, open_, .02).raise_(-open_ * 1.2)
    dust = even(broad(p, 17, 'ash', octaves=4, stretch=1.4, fold=fold))
    p.lay(DUSTY, open_ * step(dust + fine * .3, .7, .9) * .5, .22, up=.5)
    p.lay(DUSTY, step(dust, .8, .97) * step(np.minimum(s.below, s.f * s.wide), 4, 1) * (1 - open_) * .62, np.clip(.36 + fine * .9, 0, 1))
    off = even(broad(p, 17, 'off', octaves=4, stretch=4.2, fold=fold) + np.where(s.seam, 0, (s.own - .5) * .2))
    bare = step(off, .905, .92)
    p.lift(-np.clip(p.shift(bare, -.8, -1) - bare, 0, 1) * .06 * step(np.minimum(p.y, p.h - p.y), 1.2, 3), flat=True)
    p.lay(SCAR, bare, np.clip(.46 + grain * 1.1 + fine * .3 + (step(off, .92, .97) - .5) * .4, 0, 1)).raise_(-bare * .9)
    p.lay(COAL, step(w.edge, .8, .3) * bare * .7, .15)
    return Skin(twisted(p, twist), fold)


# --- Light, damp and moss ------------------------------------------------------------------------------------------------

SKY = np.array((-.55, 0, -.83))                                         # from where a little more light comes, across


def lit(c: Place, side: float = .075, up: float = .2) -> np.ndarray:
    """How much light there is under a grey sky on what looks that way: more from above, a little more on one side."""
    y = c.n[..., 1]
    return .86 + up * np.clip(y, 0, 1) - .3 * np.clip(-y, 0, 1) + side * (c.n @ SKY)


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


def way(i: float, n: int = SIDES) -> np.ndarray:
    """Where the {@code i}th of its sides looks: north, then on by the east."""
    a = 2 * math.pi * i / n
    return np.array((math.sin(a), 0, -math.cos(a)))


def ring(off, y: float, centre) -> np.ndarray:
    """The corners of a round whose sides lie so far from its middle: the i-th between side i and the next. Whatever {@code off} says the sides keep their
    directions, so what is between two rounds is flat."""
    out, n = [], len(off)
    for i in range(n):
        a, b = way(i, n), way(i + 1, n)
        x, z = np.linalg.solve([[a[0], a[2]], [b[0], b[2]]], [off[i], off[(i + 1) % n]])
        out.append((centre[0] + x, y, centre[1] + z))
    return np.array(out)


def shell(s: Grown, rings, v, paint, name: str, skip=(), slope: float = 0, round_: float = ROUND, dark=None, coarse=None, **kw) -> None:
    """The bark between each of these rounds (from below) and the next; {@code v}: where on the skin each lies, which is {@code round_} texels round. {@code skip}:
    (band, side) left open; {@code coarse(side)}: how fine that is drawn."""
    n = len(rings[0])
    u = lambda i: -round_ * i / n
    for k, (a, b) in enumerate(zip(rings, rings[1:])):
        for i in range(n):
            if (k, i) in skip: continue
            out = lambda j: way(j - .5, n) + (0, slope, 0)
            if callable(coarse): kw['detail'] = coarse(i)
            # The side i lies between the corners i - 1 and i.
            s.face([a[i], a[i - 1], b[i - 1], b[i]], paint, [(u(i + .5), v[k]), (u(i - .5), v[k]), (u(i - .5), v[k + 1]), (u(i + .5), v[k + 1])],
                   [out(i + 1), out(i), out(i), out(i + 1)], None if dark is None else [(dark[k],), (dark[k],), (dark[k + 1],), (dark[k + 1],)], name=f'{name} {k} {i}', **kw)


def slices(corners: np.ndarray) -> list[list]:
    """A round in strips."""
    n = len(corners)
    return [[corners[i], corners[i + 1], corners[n - 2 - i], corners[n - 1 - i]] for i in range(n // 2 - 1)]


def lid(s: Grown, corners: np.ndarray, paint, up: bool, name: str, **kw) -> list[Bent]:
    """What closes a round: strips across it."""
    return [s.face(q, paint, n=[(0, 1 if up else -1, 0)] * 4, name=f'{name} {i}', m='greatwood', **kw) for i, q in enumerate(slices(corners))]


def closed_below(s: Grown, corners: np.ndarray, ends: list[Bent], lent: tuple | None = None) -> None:
    """The lower end of a trunk, over this round, with the pictures of an upper one ({@code lent}: of the thing whose sheet has this name)."""
    for q, of in zip(slices(corners), ends): s.under(q, of, of.places, name='end below', lent=lent, cell=corners.mean(0))


def lumps(r, much: float, low: float = 0, n: int = SIDES) -> np.ndarray:
    """How far each of its sides lies in from the round: a few broad hollows."""
    a = np.arange(n) * 2 * math.pi / n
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
    just beyond. {@code from_}: how far from the middle it begins, if it leaves another root. {@code wall}: all
    of its foot is on the ground, for there is no trunk behind it."""

    def __init__(self, turn, far: float, high: float = 44, stout: float = 1.0, out: bool = False, sway: float = 0, from_: float = 0, wall: bool = False):
        self.turn, self.far, self.high, self.stout, self.out, self.sway, self.from_, self.wall = turn, far, high, stout, out, sway, from_, wall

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
        if self.wall: low, in_ = np.full(len(y), -.5), np.array((2, 3, 4, 2, 0))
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


ROOT_TOP, ROOT_BACK, ROOT_FOOT = 3.4, 1.4, 2.9                          # a root where it goes from one block into the next: how high, half its width on top and at its foot


def tube(s: Grown, joints: list[tuple], paint, name: str, u0: float, v0: float, middle=None, far=None, **kw) -> None:
    """A root over its {@code joints} ({@link Arm#joints}), three faces round, and closed from below, but for its steep part: there its foot is within the trunk. The first
    of what its corners say is how dark it is there, the second how far out along it. {@code middle}: the trunk it leans on, from which its steep part leans away."""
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
        sides = []
        for i in range(3):
            four = p[i], p[i + 1], q[i + 1], q[i]
            sides.append(s.face([f[0] for f in four], paint, [f[1] for f in four], [f[2] for f in four], [f[3] for f in four], name=f'{name} {k} {i}', detail=.72 if i != 1 and middle is not None else 1, **kw))
        foot, of = [p[0][0], p[3][0], q[3][0], q[0][0]], sides[0]
        if max(f[1] for f in foot) > 2: continue
        (s.sole if all(abs(f[1] - SOLE) < 1e-6 for f in foot) else s.under)(foot, of, of.places)


ARMS = [Arm((-59, -21.8), 43.08, 40, .98, True, -2, wall=True), Arm((57, 42), 44, 43, 1.1, sway=3, wall=True), Arm((84, 90), 40, 47, 1.2, True, -4), Arm((125, 134), 47, 38, 1.0, sway=5),
        Arm((168, 180), 40, 47, 1.2, True, 4), Arm((212, 207), 41, 36, .95, sway=-4), Arm((256, 270), 40, 45, 1.12, True, 4), Arm((298, 311), 48, 41, 1.05, sway=-5),
        Arm((52, 68), 43, 10.4, 1.0, from_=29), Arm((131, 112), 44, 9, .95, from_=31), Arm((174, 158), 44, 11, 1.0, from_=30), Arm((303, 290), 43, 10, .9, from_=30), Arm((209, 226), 43, 8, .85, from_=30)]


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
    outer, top, inner = lip(8.5, 0), lip(3.2, 2.2), lip(-1, .8)
    outer = [np.array((x, y, 41.4 - math.sqrt(np.interp(y, (-.5, 13, 30), (27.4, 25.4, 24)) ** 2 - (x - 40) ** 2))) for x, y, _ in outer]      # just within the bark all round
    lips = []
    for i in range(5):
        for j, (a, b, up, low) in enumerate(((outer, top, .75, .15), (top, inner, .1, -.9))):
            q = [a[i], a[i + 1], b[i + 1], b[i]]
            look = [n + away[k] * e for k, e in ((i, up), (i + 1, up), (i + 1, low), (i, low))]
            lips.append(s.face(q, bark, [(u(p), (48 - p[1]) * 2 + 3 * j) for p in q], look, [((.2, 0), (0, .5))[j][e] * np.array((1, 0)) for e in (0, 0, 1, 1)], name=f'lip {i} {j}', detail=.8, **kw))
    belly = [(27.4, -.5, 27), (27.6, 14, 27), (32.5, 25.5, 28), (43, 27.5, 28), (51.6, 17, 27), (52.6, -.5, 27)]
    end = [(31, -.5, 41), (31.4, 11, 42), (35, 19.5, 43), (41.5, 21.5, 43), (48.6, 12, 42), (49, -.5, 41)]
    for d, (a, b) in enumerate(((inner, belly), (belly, end))):
        for i in range(5):
            q = [a[i], a[i + 1], b[i + 1], b[i]]
            look = np.array((40, 8, 30)) - np.mean(q, 0)
            s.face(q, inside, [(0, 0)] * 4, [look] * 4, [(d / 2,), (d / 2,), (d / 2 + .5,), (d / 2 + .5,)], m='greatwood', name=f'inside {d} {i}', detail=.6, **kw)
    low, _ = [s.face(q, inside, n=[n] * 4, more=[(1,)] * 4, m='greatwood', name=f'inside end {i}', detail=.6, **kw) for i, q in enumerate(((end[0], end[1], end[4], end[5]), (end[1], end[2], end[3], end[4])))]
    for a, b in ((end, belly), (belly, inner), (inner, [at[0, 15], *[at[0, 0]] * 5])): s.under([a[0], b[0], b[5], a[5]], low, low.places, look=(0, 1, 0), name='inside floor')
    for i, on, of in ((0, 1, lips[0]), (5, 4, lips[-2])):               # the lip goes on down past the bark: there one would see its back
        up = outer[i] + (outer[on] - outer[i]) * (1 - outer[i][1]) / (outer[on][1] - outer[i][1])
        s.under([outer[i], top[i], inner[i]], of, of.places[:3], name='lip below')
        s.under([outer[i], inner[i], up], of, of.places[:3], look=inner[i] - top[i], name='lip behind')


def rotten(tn: Tone, light: float = .5):
    """The inside of a hollow tree: crumbling, in long fibres and cubes, black further in."""
    def paint(p, c):
        x = p.cloud(2.2, 'fibre', octaves=3, stretch=9) - .5
        p.fill(tn, np.clip(light + x * .7 + (p.cloud(9, 'broad', octaves=3) - .5) * .5, 0, 1), of='wood')
        p.lift(-step(np.abs(p.cloud(7, 'check', octaves=3, stretch=.5) - .5), .035, .01) * .08)
        shaded(p, np.clip(.86 - .5 * c.more[..., 0] - .01 * np.clip(c.y - 8, 0, 30), .26, 1))
    return paint


DARK = (-.5, 13, 30, 39, 48), (.66, .46, .16, .04, 0)                    # how dark it is on the trunk between its roots, by the height


def crumbled(tn: Tone, light: float = .5):
    """The inside of a fallen trunk after thirty years: brown rot that falls apart in cubes, a little moss where it is damp, darker towards the rim that stands over it."""
    def paint(p, c):
        x = p.cloud(2.6, 'fibre', octaves=3, stretch=5) - .5
        p.fill(tn, np.clip(light + x * .5 + (p.cloud(8, 'broad', octaves=3) - .5) * .5, .2, 1), of='wood')
        p.lift(-step(np.minimum(np.abs(p.cloud(6, 'check', octaves=3) - .5), np.abs(p.cloud(7, 'cross', octaves=3) - .5)), .03, .01) * .07)
        shaded(p, np.clip(1 - .5 * c.more[..., 0], .4, 1))
    return paint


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
                   [n(i + 1), n(i), n(i), n(i + 1)], [(dark[k], 0), (dark[k], 0), (dark[k + 1], 0), (dark[k + 1], 0)], name=f'foot {k} {i}', detail=.8 if k < 2 else 1, mark=mark)
    hollow(s, rings, bark, inside, mark=mark)
    s.soles.append(hull(rings[0][:, [0, 2]]))
    mid = np.array((40, 0, 40))
    for i, a in enumerate(ARMS):
        joints = [(mid + p, *more) for p, *more in a.joints()]
        tube(s, joints, bark, f'root {i}', -ROUND * a.turn[0] / 360, (48 - a.high) * 2, None if a.from_ else mid, (0, .3, .6, .85, 1, 1) if not a.from_ else (.6, .75, .9, 1), mark=mark)
    closed_below(s, rings[0], lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark=mark))


ROOTS_SHAPE = [(16, 26, 32, 64, 48, 48), (32, 26, 16, 48, 48, 64), (23, 26, 23, 57, 48, 57),                                        # over the hollow
               (16, 0, 30, 29, 26, 50), (51, 0, 30, 64, 26, 50), (22, 0, 22, 29, 26, 30), (51, 0, 22, 58, 26, 30), (23, 0, 42, 57, 26, 58), (32, 0, 58, 48, 26, 64),      # and round it
               (8, 0, 36, 16, 12, 45), (0, 0, 37, 8, 6, 43), (64, 0, 35, 72, 12, 44), (72, 0, 37, 80, 6, 43), (35, 0, 64, 44, 12, 72), (37, 0, 72, 43, 6, 80),
               (20, 0, 8, 28, 7, 22), (57, 0, 14, 66, 9, 24), (61, 0, 55, 71, 8, 66), (12, 0, 16, 23, 8, 27), (22, 0, 58, 30, 8, 68)]


def coats() -> dict:
    """The three great trees: for each its skin and the painter of its bark. What the corners say first is how dark it is there, then how far out along a root."""
    cedar, dead, burnt = cedar_bark(), dead_bark(), burnt_bark()

    def light(p, c, side=.075, up=.2):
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
    for kind, tn, t in (('cedar', ROT, .42), ('dead', HUSK, .6), ('burnt', COAL, .4)):
        s = looks[f'kind={kind}'] = Grown(f'great_roots_{kind}')
        roots(s, coat[kind], rotten(tn, t), kind)
        s.bake()
    k.big('great_roots', (5, 3, 5), None, states=looks, shape=ROOTS_SHAPE, hollow=True)


def straw(turns: float, round_: float):
    """A rope of two strands laid round each other, each of many straws; its corners' u runs along it, {@code round_} texels in all, their v across."""
    def paint(p, c):
        turn = (c.u / round_ * turns + c.v / 34) % 1
        lines = np.sin((c.u / round_ * turns * 5.2 + c.v / 6.4) * 2 * math.pi)
        p.fill(HEMP, np.clip(.56 + .26 * np.sin(turn * math.pi) + lines * .1 + (p.cloud(1.6, 'straw', octaves=2) - .5) * .3, 0, 1))
        p.lift(-step(np.abs(turn - .5), .40, .47) * .16)
        shaded(p, lit(c, .04, .16))
        p.lay(MOSSY, step(p.cloud(8, 'green', octaves=4), .7, .77) * step(c.n[..., 1], -.1, .5) * .8, .5)
    return paint


def rope(s: Grown, n: int, far: float, middle, high, profile, turns: float, name: str = 'rope') -> None:
    """A rope laid round something of {@code n} sides, {@code far} from its middle; {@code high(a)}: how high it lies at that angle."""
    round_ = 2 * math.pi * far * 2
    out = lambda a: np.array((math.sin(a), 0, -math.cos(a)))
    at = lambda a, j: np.array(middle) + (0, high(a) + profile[j][1], 0) + out(a) * (far / math.cos(math.pi / n) + profile[j][0])
    look = lambda a, j: out(a) * (.35, 1, 1, .3)[j] + (0, (.9, .45, -.45, -.9)[j], 0)
    paint = straw(turns, round_)
    for i in range(n):
        a, b = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n
        for j in range(3):
            v = (0, 9, 17, 26)
            s.face([at(a, j), at(b, j), at(b, j + 1), at(a, j + 1)], paint, [(-a / 6.2832 * round_, v[j]), (-b / 6.2832 * round_, v[j]), (-b / 6.2832 * round_, v[j + 1]), (-a / 6.2832 * round_, v[j + 1])],
                   [look(a, j), look(b, j), look(b, j + 1), look(a, j + 1)], m='greatrope', bend=.02, name=f'{name} {i} {j}')


def zigzag(which: int):
    """A strip of paper cut and folded in a zigzag, gone yellow, its end torn."""
    def paint(p, c):
        u, v = p.x / p.w, p.y / p.h
        k, f = np.minimum((v * 4.2).astype(int), 3), (v * 4.2) % 1
        left = np.array((.02, .3, .08, .4))[k] + f * .16
        there = step(u, left, left + .03) * step(u, left + .5, left + .47)
        ragged = v + (p.cloud(3, 'end', which, octaves=3) - .5) * .1
        there = there * step(ragged, (.98, .74, .93, .88)[which % 4], (.96, .72, .91, .86)[which % 4])
        p.fill(PAPER, np.clip(.62 - .22 * f + (p.cloud(5, 'stain', which, octaves=3) - .5) * .5 - .25 * step(v, .5, 1), 0, 1))
        shaded(p, .95 + .05 * (c.n @ SKY))
        p.cut(1 - there)
    return paint


def tassel(s: Grown, at, way_, name: str, long: float = 9.5) -> None:
    """Straw tied to a rope, its ends hanging."""
    def paint(p, c):
        x = p.cloud(1.3, 'straws', octaves=3, stretch=14) - .5
        p.fill(HEMP, np.clip(.6 + x * .9 - .3 * step(p.y, 5, 0) - .16 * p.y / p.h, 0, 1))
        shaded(p, lit(c, .08))
        p.cut(step(p.y + x * 16, p.h - 3, p.h - 2.4))
    a = math.atan2(way_[0], -way_[2])
    out = lambda q: np.array((math.sin(q), 0, -math.cos(q)))
    for k in range(4):
        b0, b1 = a + 1.5708 * k + .785, a + 1.5708 * (k + 1) + .785
        s.face([at + out(b0), at + out(b1), at + out(b1) * 2 - (0, long, 0), at + out(b0) * 2 - (0, long, 0)], paint, n=[out(b0 + .785)] * 4, m='greatrope', name=f'{name} {k}', detail=1.5, both=True)


def girdle(s: Grown) -> None:
    """The thick straw rope of a tree that is a god's, white paper and straw hanging from it: put on every new year, the last time thirty years ago."""
    high = lambda a: 27.5 + 2.4 * math.cos(a + 2.6) + .7 * math.cos(3 * a)
    rope(s, SIDES, 24.12, (24, 0, 24), high, ((-3.6, 4.2), (2.9, 2.2), (3.1, -1.8), (-3.6, -4)), 32)
    r = np.random.default_rng(seed_of('girdle'))
    for i, turn in enumerate((8, 41, 83, 128, 171, 214, 256, 300, 334)):
        a = math.radians(turn + r.uniform(-5, 5))
        out, side = np.array((math.sin(a), 0, -math.cos(a))), np.array((math.cos(a), 0, math.sin(a)))
        foot = np.array((24, high(a) - 2.7, 24)) + out * 26
        if i % 3 == 1:
            tassel(s, foot + out * .8, out, f'tassel {i}')
            continue
        wide, tall, lean = 3.6, r.uniform(11, 14), r.uniform(-.1, .1)
        top, down = foot + out * .6, np.array((0, -tall, 0)) + side * lean * tall + out * r.uniform(.2, 1.6)
        s.face([top + side * wide, top - side * wide, top - side * wide + down, top + side * wide + down], zigzag(i), n=[out] * 4, m='greatpaper', name=f'paper {i}', detail=2, both=True)


def shreds(s: Grown, rings, bark, some) -> None:
    """Bark that hangs from a dead trunk by its upper end: (side, height, length, width) each."""
    r = np.random.default_rng(seed_of('shreds'))
    for n, (i, y, long, wide) in enumerate(some):
        k = next(j for j in range(len(rings) - 1) if rings[j + 1][0][1] >= y)
        low, t = rings[k], (y - rings[k][0][1]) / (rings[k + 1][0][1] - rings[k][0][1])
        at = (low[i] + low[i - 1]) / 2 * (1 - t) + (rings[k + 1][i] + rings[k + 1][i - 1]) / 2 * t
        out, side = way(i), way(i + 4)
        bend, twist = r.uniform(1.6, 3.6), r.uniform(-.3, .3)
        rows = [(0, .12, 1.0), (.5, .9 + .3 * bend, .96), (1, .6 + bend, .8)]
        pts = [[at + out * off - (0, long * f, 0) + side * (w * wide / 2 * e + twist * long * f * .4) + out * twist * e * f * 2 for e in (1, -1)] for f, off, w in rows]

        def hang(p, c, n=n):
            bark(p, c)
            p.lay(HUSK, .75, np.clip(.5 + (p.cloud(1.6, 'fibre', n, octaves=3, stretch=12) - .5) * .9, 0, 1))
            f = c.more[..., 1]
            shaded(p, 1.02 - .2 * f)
            across = np.abs(c.more[..., 2])
            jag = p.cloud(2.2, 'ragged', n, octaves=3) - .5
            p.cut(np.maximum(step(across + jag * .5, .86, .92), step(f + jag * .5 + np.abs(across - .2) * .16, .9, .94)))
        for j in range(2):
            a, b = pts[j], pts[j + 1]
            s.face([a[0], a[1], b[1], b[0]], hang, [(e * wide - i * 18.5, -y * 2 + rows[q][0] * long * 2) for q, e in ((j, -1), (j, 1), (j + 1, 1), (j + 1, -1))], [out] * 4,
                   [(0, rows[q][0], e) for q, e in ((j, 1), (j, -1), (j + 1, -1), (j + 1, 1))], both=True, name=f'shred {n} {j}')


@functools.cache
def great_trunks() -> dict[str, Grown]:
    """All of {@link great_trunk} on one sheet: other things end as it does."""
    looks = {}
    coat = coats()
    for kind in ('cedar', 'roped', 'dead', 'burnt'):
        s = looks[f'kind={kind}'] = Grown(f'great_trunk_{kind}')
        of = 'cedar' if kind == 'roped' else kind
        r = np.random.default_rng(seed_of('great_trunk', of))
        rings = [ring(FLAT - (np.zeros(SIDES) if y in (0, 64) else lumps(r, 1.7 if of == 'cedar' else 2.4)), y, (24, 24)) for y in (0, 16, 32, 48, 64)]
        shell(s, rings, [128, 96, 64, 32, 0], coat[of], 'bark', mark=of)
        with s.only(up=False): s.ends = lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark='any')
        with s.only(down=False): closed_below(s, rings[0], s.ends)
        if kind == 'roped': girdle(s)
        if kind == 'dead': shreds(s, rings, coat[of], ((1, 58, 22, 7), (4, 47, 17, 5), (6, 61, 25, 6), (9, 36, 20, 7), (11, 55, 14, 5), (14, 30, 18, 6)))
    share(*looks.values())
    fresh()                                                             # who asks for these has tints of its own
    return looks


def great_end(s: Grown, corners: np.ndarray) -> None:
    """The lower end of a great tree's trunk over this round, as {@link great_trunk} has it."""
    of = great_trunks()['kind=cedar']
    closed_below(s, corners, of.ends, ('great_trunk', of))


@makes('great_trunk')
def great_trunk(k):
    """Four blocks of a trunk nearly three thick: a cedar's, the same with the rope of a god's tree round it, a dead one's, a burnt one's. One stands on the next, however each is turned."""
    k.big('great_trunk', (3, 4, 3), None, states=great_trunks(), shape=[(0, 0, 16, 48, 64, 32), (16, 0, 0, 32, 64, 48), (7, 0, 7, 41, 64, 41)], texture='great_trunk')


def snag(s: Grown, base, v0: float, bark, inside, tall, r, name: str = 'tooth', round_: float = ROUND, deep: float = 9, within: float = .5, splinters: int = 6, fine: float = .75, rot: str = '', dim: float = 1, low=None, **kw) -> None:
    """Where a trunk broke off over the round {@code base}: its outer wood stands up in long teeth, {@code tall} each, within them it is hollow and more splinters stand.
    {@code rot}: what its inside is called, where two such ends have the same pictures there. {@code dim}: how much darker it grows inwards;
    {@code low}: how high it stands between one tooth and the next, if not by chance."""
    n = len(base)
    y0, mid = base[0][1], base.mean(0) * (1, 0, 1)
    wide = float(np.linalg.norm((base - mid) * (1, 0, 1), axis=1).mean())
    u, v_ = lambda i: -round_ * i / n, lambda y: v0 - (y - y0) * 2
    out = lambda p: (p - mid) * (1, 0, 1) / np.linalg.norm((p - mid) * (1, 0, 1))
    if low is None: low = np.array([max(y0 + 1, min(tall[i], tall[(i + 1) % n]) - r.uniform(*((1, 5) if r.random() < .45 else (7, 19))) * wide / 23) for i in range(n)])
    rim = np.array([p - out(p) * (h - y0) * .05 + (0, h - y0, 0) for p, h in zip(base, low)])
    inner = np.array([p - out(p) * wide * .2 - (0, wide * .15, 0) for p in rim])
    well = np.array([mid + out(p) * wide * within + (0, y0 - deep, 0) for p in rim])
    for i in range(n):
        h = i - 1
        m = (rim[i] + rim[h]) / 2
        peak = m - out(m) * (tall[i] - m[1]) * .07 + (0, max(1, tall[i] - m[1]), 0) + np.cross(out(m), (0, 1, 0)) * r.uniform(-.13, .13) * wide
        look = [out(p) + (0, .1, 0) for p in (base[i], base[h], rim[h], rim[i])]
        s.face([base[i], base[h], rim[h], rim[i]], bark, [(u(i + .5), v0), (u(i - .5), v0), (u(i - .5), v_(rim[h][1])), (u(i + .5), v_(rim[i][1]))], look, name=f'{name} {i} foot', **kw)
        s.face([rim[i], rim[h], peak], bark, [(u(i + .5), v_(rim[i][1])), (u(i - .5), v_(rim[h][1])), (u(i), v_(peak[1]))], [look[3], look[2], out(m)], name=f'{name} {i}', **kw)
        s.face([inner[h], inner[i], peak], inside, n=[-out(m) + (0, .3, 0)] * 3, more=[(.5 * dim,), (.5 * dim,), (0,)], m='greatwood', name=f'{rot or name} {i} in', detail=fine, **kw)
        for j, side in ((i, 1), (h, -1)):
            s.face([rim[j], inner[j], peak], inside, n=[np.cross((0, 1, 0), out(m)) * -side + (0, .4, 0)] * 3, more=[(0,), (.4 * dim,), (0,)], m='greatwood', name=f'{rot or name} {i} side {side}', detail=fine, **kw)
        s.face([inner[i], inner[h], well[h], well[i]], inside, n=[-out(m) + (0, .3, 0)] * 4, more=[(.5 * dim,), (.5 * dim,), (1.1 * dim,), (1.1 * dim,)], m='greatwood', name=f'{rot or name} well {i}', detail=fine, **kw)
    lid(s, well, lambda p, c: inside(p, Place(np.stack([c.u, c.v], -1), np.stack([c.x, c.y, c.z], -1), c.n, np.full((*c.u.shape, 1), 1.1 * dim))), True, f'{rot or name} floor', detail=.5 if dim == 1 else 1, **kw)
    for i in range(splinters):                                          # of the heart
        a, far = i * 6.283 / splinters + r.uniform(-.3, .3), r.uniform(.13, .4) * wide
        foot, thick = mid + (math.sin(a) * far, y0 - deep - .5, -math.cos(a) * far), r.uniform(.14, .22) * wide
        top = foot + (r.uniform(-.13, .13) * wide, r.uniform(.35, .8) * (tall.max() - y0) + deep, r.uniform(-.13, .13) * wide)
        three = [foot + np.array((math.sin(a + q), 0, -math.cos(a + q))) * thick for q in (0, 2.1, 4.2)]
        for j in range(3):
            q = [three[j], three[j - 1], top]
            s.face(q, inside, n=[(np.mean(q[:2], 0) - foot) * (1, 0, 1) + (0, .2, 0)] * 3, more=[(.8 * dim,), (.8 * dim,), (0,)], m='greatwood', name=f'{rot or name} splinter {i} {j}', detail=fine, **kw)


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
    rings = [ring(np.full(SIDES, far) - lumps(r, much), y, (24, 24)) for y, far, much in ((0, FLAT, 0), (16, 21.8, 1.6), (32, 18.6, 1.6), (48, 13, .8), (64, 9.4, .3))]
    shell(s, rings, [128, 96, 64, 32, 0], coat['cedar'], 'bark', slope=.22, mark='cedar')
    lid(s, rings[-1], heartwood, True, 'top', detail=.5, mark='any')
    great_end(s, rings[0])
    for i, (y, turn, far, long, thick, up) in enumerate(((11, 70, 21, 9, 2.6, .25), (25, 205, 19, 7, 2.2, -.1), (37, 318, 16, 10, 2.1, .35), (53, 182, 11, 8, 1.7, .5))):
        d = np.array((math.sin(math.radians(turn)), up, -math.cos(math.radians(turn))))
        stub(s, np.array((24, y, 24)) + d * (1, 0, 1) * far, d, long, thick, coat['cedar'], rotten(ROT, .55), f'stub {i}', mark='cedar')
    for kind, tn in (('dead', SILVER), ('burnt', COAL)):
        s = looks[f'kind={kind}'] = Grown(f'great_trunk_top_{kind}')
        r = np.random.default_rng(seed_of('great_trunk_top', kind))
        a = np.arange(SIDES) / SIDES * 2 * math.pi - math.pi * (1 if kind == 'dead' else 1.5)
        tall = 31 + 28 * np.clip(np.cos(a), 0, 1) ** 2 + 7 * np.clip(np.cos(3 * a + 1), 0, 1) + r.uniform(-7, 5, SIDES)
        tall = np.where(np.arange(SIDES) % 4 == 0, tall, np.minimum(tall, 50 - 5 * (np.arange(SIDES) % 4 == 2)))      # none of it in the uppermost corners: branches and leaves may be there
        rings = [ring(FLAT - lumps(r, much), y, (24, 24)) for y, much in ((0, 0), (12, 2.4), (23, 3))]
        shell(s, rings, [128, 104, 82], coat[kind], 'bark')
        great_end(s, rings[0])
        snag(s, rings[-1], 82, coat[kind], rotten(tn, .55 if kind == 'dead' else .5), np.clip(tall, 30, 63), np.random.default_rng(seed_of('snag', kind)))
    for s in looks.values(): s.bake()
    k.big('great_trunk_top', (3, 4, 3), None, states=looks, shape=[(0, 0, 16, 48, 28, 32), (16, 0, 0, 32, 28, 48), (6, 0, 6, 42, 28, 42), (10, 28, 10, 38, 44, 38), (16, 44, 16, 32, 62, 32)],
          hollow=True)


# --- What lies on the ground ---------------------------------------------------------------------------------------------


LOG, LOG_SIDES = 160, 12                                                # how many texels a fallen trunk is round, and how many sides it has


def year_rings(p: Paint, c: Place, x, z, r: float = FLAT, green: float = 1.0) -> None:
    """Sawn across by hand. Pale still where all round it is old: narrow rings, wide ones from when the tree was young, the red heart, cracks from the middle outwards, and
    the marks of the saw. {@code x}, {@code z}: how far a place is from the middle of the trunk, which is {@code r} thick; its heart lies off that."""
    k, edge = r / FLAT, np.hypot(x, z)
    x, z = x - 2.5 * k, z + 1.8 * k
    a = np.arctan2(z, x)
    wob = 1 + .035 * np.sin(3 * a + 1) + .03 * np.sin(5 * a) + .05 * np.cos(a - .6)
    far = np.hypot(x, z) * wob + (p.cloud(16, 'wave', octaves=3) - .5) * .9
    k_ = np.maximum(far, 0) ** .86 * 1.24
    line = .5 + .5 * np.cos(k_ * 2 * math.pi)
    year = np.sin(np.floor(k_) * 12.9898) * 43758.5453 % 1              # good years and bad ones
    red = step(far + (p.cloud(12, 'heart', octaves=3) - .5) * 2.4, 14.4 * k, 12.6 * k)
    t_ = np.clip(.64 + (year - .5) * .2 - .32 * line ** 3 + (p.cloud(2, 'fine', octaves=2) - .5) * .12 + (p.cloud(30, 'broad', octaves=3) - .5) * .22, 0, 1)
    p.fill(FRESH, t_)
    p.lay(HEART, red * .85, t_)
    saw = c.x * .93 + (c.z if green == 1 else c.y) * .37 + (p.cloud(40, 'saw', octaves=2) - .5) * 3
    p.lift((np.sin(saw * 5.2) * .5 + np.sin(saw * 2.3 + 1) * .5) * .022 * (.4 + p.cloud(9, 'where', octaves=2)))
    for i, (turn, long, wide) in enumerate(((.5, 21, .7), (2.3, 16, .5), (3.5, 22, .85), (4.6, 12, .4), (5.5, 18, .5))):
        long = long * k
        off = (a - turn - (p.cloud(12, 'crack', i, octaves=3) - .5) * .16 + math.pi) % (2 * math.pi) - math.pi
        open_ = step(np.abs(off) * far, wide * (1.2 - .5 * far / long), wide * .3) * step(far, long, long - 3) * step(far, 1, 3)
        p.lay(ROT, open_ * .9, .04).raise_(-open_ * 1.4)
    p.lay(ROT, step(edge + (p.cloud(5, 'rot', octaves=3) - .5) * 3, r - 2, r - .6) * .8, .45)
    grey = p.patches(.34, 26, 'grey', edge=.4, octaves=4)
    p.lay(SILVER, grey * .42, t_)
    lies = even(p.cloud(9, 'moss', octaves=4))
    q = (np.clip((edge - 14 * k) / 26, 0, .5) + .02) * green
    m, m2 = (step(np.roll(lies, (d * SS, d * SS), (0, 1)), 1 - q - .01, 1 - q + .02) for d in (0, 1))
    p.lift(-np.clip(m2 - m, 0, 1) * .1, flat=True)
    p.lay(MOSSY, m, np.clip(.46 + (p.cloud(3, 'm', octaves=2) - .5) * .7, 0, 1), up=.6)
    shaded(p, np.full(c.x.shape, .97))


def torn(p: Paint, c: Place) -> None:
    """Wood that tore along its fibres, where a saw had not gone through."""
    x = p.cloud(1.5, 'fibre', octaves=3, stretch=5) - .5
    p.fill(FRESH, np.clip(.5 + x * .9, 0, 1))
    shaded(p, np.full(c.x.shape, .8))


@makes('great_log')
def great_log(k):
    """A fallen trunk one can walk along: laid end to end it goes on, and where it ends it is broken. Moss has closed over it; on the one that was a god's the straw rope is still tied.

    {@code sawn}: moss too, but cut off with a hand saw at both ends; {@code butt}: at its front, and broken at its back. {@code roped} is the foot of its tree: sawn at its front,
    where it widens as the stump does that it came from."""
    looks = {}
    skins = {'mossy': cedar_bark(26, LOG, 1, 0), 'grey': dead_bark(LOG, 1, 0), 'burnt': burnt_bark(LOG, 1, 0)}
    for skin in skins.values(): skin.moss = Skin(skin.p, 1, 7).moss     # in small patches: one lies behind the other, and a large one would come again in each
    n = LOG_SIDES

    def painter(kind):
        skin = skins[kind]

        def paint(p, c):
            skin.lay(p, c)
            up, under = np.clip(c.n[..., 1], -1, 1), step(c.y, 9, 0)
            shaded(p, lit(c, .04, .16) * (1 - .34 * under) * (1 - .4 * c.more[..., 0]))
            if kind == 'mossy': mossed(p, c, skin, np.clip(.16 + 1.1 * up + .1 * under, 0, .95))
            if kind == 'grey': mossed(p, c, skin, np.clip(.5 * up - .1, 0, .5), CRUST, .46)
            if kind == 'burnt':
                lies = skin.at(skin.moss, c) + (skin.at(skin.fine, c) - .5) * .12
                p.lay(DUSTY, step(lies, *(1 - np.clip(.75 * up - .1, 0, .7) + e for e in (0, .04))) * .85, np.clip(.4 + (skin.at(skin.domes, c) - .5) * .7 + .2 * up, 0, 1), up=.4)
        return paint
    lies = (16, 12.3)                                                   # its middle

    def cut(s, base, way_, tip, v0, paint, of, up=0.0, name='cut'):
        """The end of it, from the round {@code base} on to where it was sawn off, {@code tip} thick there and so much higher ({@code up}); {@code way_}: 1 at its back, -1
        at its front. Sawn from above and from below: the cuts missed each other by a finger's breadth or two, and on the other side of the saw it is the other way round."""
        y0, end = base[0][1], 63.4 if way_ > 0 else .6
        far = [end - way_ * (0 if (i in (9, 10, 11, 0, 1, 2)) == (way_ < 0) else 1.9) for i in range(n)]
        rim = ring(tip, end - way_ * 3.5, (0, -up))
        v = lambda y: v0 - (y - y0) * 2
        for i in range(n):
            for part, (a, b, ya, yb) in enumerate(((base, rim, y0, rim[0][1]), (rim, rim, rim[0][1], far[i]))):
                q = [np.array((a[j][0], ya, a[j][2])) for j in (i, i - 1)] + [np.array((b[j][0], yb, b[j][2])) for j in (i - 1, i)]
                out = [way(j - .5, n) for j in (i + 1, i, i, i + 1)]
                u = lambda j: -LOG * j / n
                s.face(q, paint, [(u(i + .5), v(ya)), (u(i - .5), v(ya)), (u(i - .5), v(yb)), (u(i + .5), v(yb))], out, name=f'{name} bark {part} {i}', mark=of)
        at = lambda j, y: np.array((rim[j % n][0], y, rim[j % n][2]))
        size = float(np.linalg.norm((rim - rim.mean(0)) * (1, 0, 1), axis=1).mean())
        middle = (lies[0] + rim[:, 0].mean(), lies[1] - rim[:, 2].mean())
        saw = lambda p, c: (year_rings(p, c, c.x - middle[0], c.y - middle[1], size, .45), shaded(p, .93 + .1 * np.clip((c.y - middle[1]) / size, -1, 1)))
        for part, order in enumerate(([8, 9, 10, 11, 0, 1, 2], [2, 3, 4, 5, 6, 7, 8])):
            y = far[(order[0] + 1) % n]
            for i in range(3):
                q = [at(order[j], y) for j in (i, i + 1, 5 - i, 6 - i)]
                s.face(q if i < 2 else q[:2] + q[3:], saw, n=[(0, way_, 0)] * (4 if i < 2 else 3), m='greatwood', name=f'{name} saw {part} {i}', detail=1.5, mark=of)
        low, high = sorted((far[0], far[6]))
        s.face([at(8, high), at(2, high), at(2, low), at(8, low)], torn, n=[(0, 0, 1 if (far[0] == high) == (way_ > 0) else -1)] * 4, m='greatwood', name=f'{name} step', detail=1.5, mark=of)

    # What each end is: broken, or sawn; at its front, at its back.
    ends = {'mossy': 'BB', 'roped': 'SB', 'grey': 'BB', 'burnt': 'BB', 'sawn': 'SS', 'butt': 'SB'}
    for kind, inner in (('mossy', crumbled(ROT, .62)), ('roped', crumbled(ROT, .62)), ('grey', crumbled(SILVER, .5)), ('burnt', crumbled(COAL, .5)), ('sawn', crumbled(ROT, .62)), ('butt', crumbled(ROT, .62))):
        s = looks[f'kind={kind}'] = Grown(f'great_log_{kind}')
        of = kind if kind in ('grey', 'burnt') else 'mossy'
        paint, r = painter(of), np.random.default_rng(seed_of('great_log', of))
        full = np.full(n, 12.7)
        # Built standing on its end and laid down: what was up lies to the south.
        with s.turned(('x', 90, (0, 0, 0)), move=(16, 12.3, 0)):
            rings = [ring(full - (0 if y in (0, 64) else lumps(r, 1.5, n=n)), y, (0, 0)) for y in (0, 11, 32, 53, 64)]
            foot = ring(full + .9 - lumps(np.random.default_rng(seed_of('great_log', 'foot')), 1.2, n=n), 11, (0, -1.1)) if kind == 'roped' else rings[1]
            v = [128, 106, 64, 22, 0]
            below = lambda i: .5 if i in (5, 6, 7) else .86              # on the ground nobody sees it
            shell(s, [foot, rings[2]], v[1:3], paint, 'bark', round_=LOG, coarse=below, mark=of if foot is rings[1] else kind)
            shell(s, rings[2:4], v[2:4], paint, 'bark on', round_=LOG, coarse=below, mark=of)
            for side, (a, b) in (('north', (0, 1)), ('south', (3, 4))):
                with s.only(**{side: True}): shell(s, [rings[0], foot] if a == 0 else rings[a:b + 1], v[a:b + 1], paint, f'on {side}', round_=LOG, coarse=below, mark=of if side == 'south' or foot is rings[1] else kind)
            for side in ('north', 'south'):
                r = np.random.default_rng(seed_of('great_log', of, side))
                # It broke towards one side: there two or three long splinters stand, the others are short. What is behind them has rotted to brown crumbs.
                tall = 1 + 12.5 * np.clip(np.cos(np.arange(n) / n * 6.2832 - r.uniform(0, 6)), 0, 1) ** 7 + 3.6 * r.random(n) ** 2
                low = .4 + 3 * r.random(n)
                with s.only(**{side: False}):                           # all of it within the last cell, or it would not know where the log ends
                    if ends[kind][side == 'south'] == 'S':
                        if side == 'south': cut(s, rings[3], 1, full, 22, paint, of, name='cut end')
                        elif kind == 'roped': cut(s, foot, -1, 15.4 - lumps(r, 2.2, n=n), 106, paint, of, 2.5, 'foot')
                        else: cut(s, rings[1], -1, full, 106, paint, of, name='cut head')
                    elif side == 'south': snag(s, rings[3], 22, paint, inner, 53 + tall, r, 'end', LOG, 1.2, .72, 2, .55, 'rot', .3, 53 + low, mark=of)
                    else:                                               # the same upside down: turned about, so that nothing is seen from behind
                        with s.turned(('x', 180, (0, 0, 0)), move=(0, 22, 0)):
                            turned = np.array([(x, 11, -z) for x, _, z in rings[1]])[::-1]
                            snag(s, np.roll(turned, 1, 0), 22, paint, inner, 11 + tall, r, 'head', LOG, 1.2, .72, 2, .55, 'rot', .3, 11 + low, mark=of)
        if kind == 'roped':
            with s.turned(('x', 90, (0, 0, 0)), move=(16, 12.3, 0)):
                rope(s, n, 11.9, (0, 0, 0), lambda a: 33 + 2.2 * math.sin(a) + 1.5 * math.cos(a), ((-2.2, 3.5), (2.4, 1.9), (2.4, -1.7), (-2.2, -3.5)), 17)
            for i, (x, y, z, turn, tall, lean) in enumerate(((1.2, 14, 32, -90, 11.5, .1), (30.9, 13.5, 35, 90, 12, -.12))):
                a = math.radians(turn)
                out, side = np.array((math.sin(a), 0, -math.cos(a))), np.array((math.cos(a), 0, math.sin(a)))
                top, down = np.array((x, y, z)), np.array((0, -tall, 0)) + side * lean * tall + out * .5
                s.face([top + side * 3.4, top - side * 3.4, top - side * 3.4 + down, top + side * 3.4 + down], zigzag(i), n=[out] * 4, m='greatpaper', name=f'paper {i}', detail=2, both=True)
            s.face([(12, 26.3, 40.5), (18.6, 26.4, 41.6), (20.4, 25.7, 53.4), (13.8, 25.6, 52.4)], zigzag(2), m='greatpaper', name='paper on it', detail=2, both=True)
            tassel(s, np.array((-.4, 12, 28)), (-1, 0, 0), 'tassel', 8)
    share(*looks.values())
    k.big('great_log', (2, 2, 4), None, states=looks, shape=[(3, 0, 0, 29, 25, 64)], texture='great_log')


@makes('great_stump')
def great_stump(k):
    """What is left of the oldest tree: sawn by hand from two sides, a step where the cuts missed each other, and splinters where the last of it tore."""
    s, skin = Grown('great_stump'), cedar_bark()
    r = np.random.default_rng(seed_of('great_stump'))
    mid = np.array((24, 0, 24.))

    def bark(p, c):
        skin.lay(p, c)
        shady, up = np.clip(-(c.n @ SKY), 0, 1), np.clip(c.n[..., 1], 0, 1)
        shaded(p, lit(c) * (1 - .5 * c.more[..., 0]))
        mossed(p, c, skin, np.clip(.1 + .3 * shady ** 1.5 + .7 * up + .3 * np.clip(1 - c.y / 12, 0, 1) - .2 * c.more[..., 0], 0, .9))

    def rings_(p, c):
        year_rings(p, c, c.x - mid[0], c.z - mid[2])
    ground, low = ring(26.4 - lumps(r, 2.4), -.5, (24, 24)), ring(24 - lumps(r, 1.2), 5.5, (24, 24))
    great_end(s, ground)
    s.soles.append(hull(ground[:, [0, 2]]))
    front = [12, 13, 14, 15, 0, 1, 2, 3]                                # the sides below the lower cut
    top = ring(FLAT - lumps(r, .7), 0, (24, 24))
    high = {i: (11.2 if i in front else 14.3) for i in range(SIDES)}
    u = lambda i: -ROUND * i / SIDES
    for i in range(SIDES):
        for kk, (a, b, ya, yb, da, db) in enumerate(((ground, low, -.5, 5.5, .6, .25), (low, top, 5.5, high[i], .25, 0))):
            p_, q_ = [np.array((a[j][0], ya, a[j][2])) for j in (i, i - 1)], [np.array((b[j][0], yb, b[j][2])) for j in (i - 1, i)]
            n = [way(i + .5) + (0, .1, 0), way(i - .5) + (0, .1, 0), way(i - .5) + (0, .1, 0), way(i + .5) + (0, .1, 0)]
            s.face([*p_, *q_], bark, [(u(i + .5), 128 - ya * 2), (u(i - .5), 128 - ya * 2), (u(i - .5), 128 - yb * 2), (u(i + .5), 128 - yb * 2)], n, [(da, 0), (da, 0), (db, 0), (db, 0)], name=f'bark {kk} {i}')
    at = lambda j, y: np.array((top[j % SIDES][0], y, top[j % SIDES][2]))
    for name, order, y in (('lower', [11, 12, 13, 14, 15, 0, 1, 2, 3], 11.2), ('upper', [3, 4, 5, 6, 7, 8, 9, 10, 11], 14.3)):
        for i in range(4):
            q = [at(order[j], y) for j in (i, i + 1, 7 - i, 8 - i)]
            s.face(q if i < 3 else q[:2] + q[3:], rings_, n=[(0, 1, 0)] * (4 if i < 3 else 3), m='greatwood', name=f'{name} {i}', detail=1.5)

    def hinge(p, c):
        x = p.cloud(1.5, 'fibre', octaves=3, stretch=5) - .5
        p.fill(FRESH, np.clip(.5 + x * .9 - .3 * step(c.y, 12.6, 11.2), 0, 1))
        shaded(p, np.full(c.x.shape, .86))
    e, w = at(3, 0), at(11, 0)
    s.face([w + (0, 14.3, 0), e + (0, 14.3, 0), e + (0, 11.2, 0), w + (0, 11.2, 0)], hinge, n=[(0, 0, -1)] * 4, m='greatwood', name='step', detail=1.5)
    along = (e - w) / np.linalg.norm(e - w)
    across = np.cross(along, (0, 1, 0))
    across = across if across[2] < 0 else -across
    for i in range(11):                                                 # the hinge that tore last
        f = .3 + .044 * i + r.uniform(-.012, .012)
        foot, wide, tall = w + (e - w) * f + across * r.uniform(.1, .8), r.uniform(.8, 1.7), r.uniform(4, 9.5) if i % 3 else r.uniform(10, 13)
        lean = across * r.uniform(-1.6, 1.2) + along * r.uniform(-1.5, 1.5)
        a, b, c_, tip = foot - along * wide + (0, 11.1, 0), foot + along * wide + (0, 11.1, 0), foot - across * 1.3 + (0, 11.1, 0), foot + lean + (0, 11.1 + tall * .8, 0)
        for j, (q, n) in enumerate((((a, b, tip), across), ((b, c_, tip), along - across), ((c_, a, tip), -along - across))):
            s.face(q, hinge, n=[n + (0, .2, 0)] * 3, m='greatwood', name=f'splinter {i} {j}')
    for i, (turn, end, far, high_, stout) in enumerate(((20, 12, 33, 8.5, .8), (75, 84, 34, 9.5, .95), (137, 128, 35, 9, .9), (188, 199, 33, 7.5, .75), (244, 238, 35, 10, 1), (305, 318, 34, 8.5, .85))):
        a = Arm((turn, end), far, high_, stout, from_=20)
        joints = [(mid + p_, *more) for p_, *more in a.joints()]
        tube(s, joints, bark, f'root {i}', -ROUND * turn / 360, 128, None, (.4, .7, 1, 1), bend=.015)

    def chips(which: int):
        def paint(p, c):
            g = p.rng('chips', which)
            p.fill(FRESH, .6)
            there = np.zeros_like(p.x)
            for j in range(26):
                q, z = g.random() * 6.283, abs(g.normal(0, .42))
                x_, y_, turn, long, wide = p.w * (.5 + .5 * z * math.cos(q)), p.h * (.5 + .5 * z * math.sin(q)), g.random() * 3.14, g.uniform(1.4, 3.6), g.uniform(.6, 1.2)
                dx, dy = (p.x - x_) * math.cos(turn) + (p.y - y_) * math.sin(turn), -(p.x - x_) * math.sin(turn) + (p.y - y_) * math.cos(turn)
                m = step(np.maximum(np.abs(dx) / long, np.abs(dy) / wide), 1.05, .95)
                p.lift(-np.clip(np.roll(m, (3, 2), (0, 1)) - m, 0, 1) * .12, flat=True)
                p.lay(FRESH, m, np.clip(g.uniform(.42, .98) + dy / wide * .12, 0, 1))
                there = np.maximum(there, m)
            shaded(p, np.full(c.x.shape, .92))
            p.cut(1 - there)
        return paint
    for i, (x, z, wide, y, turn) in enumerate(((3, 4, 17, .16, 12), (44, 1, 15, .2, 40), (24, -4, 19, .12, -6), (-3, 22, 14, .24, 70), (47, 41, 15, .18, 25))):
        with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
            w2 = wide / 2
            s.face([(-w2, 0, -w2), (-w2, 0, w2), (w2, 0, w2), (w2, 0, -w2)], chips(i), n=[(0, 1, 0)] * 4, m='greatchips', name=f'chips {i}', both=True)
        s.patches[-1].against = 'down'
    k.big('great_stump', (3, 1, 3), s, shape=[(1, 0, 14, 47, 11, 24), (1, 0, 24, 47, 14, 34), (8, 0, 5, 40, 11, 14), (8, 0, 34, 40, 14, 43), (14, 0, 1, 34, 11, 5), (14, 0, 43, 34, 14, 47)])


@makes('tree_root')
def tree_root(k):
    """A root that comes out of the ground and goes back into it. Over the edge of its block it is always in the middle of it, as thick and as high as every other, so
    that pieces join; where none follows it dives into the ground just beyond. It enters at the front; a bend leaves by the right, a fork by both."""
    skin = cedar_bark(16, 96, 1, 0)
    skin.p.lab[..., 1:3] *= .72                                         # of any tree: neither the cedar's red nor another's grey

    def bark(p, c):
        skin.lay(p, c)
        up = np.clip(c.n[..., 1], 0, 1)
        shaded(p, lit(c, .03, .2) * (1 - .5 * c.more[..., 0]))
        mossed(p, c, skin, np.clip(.1 + .5 * up ** 2 - .2 * c.more[..., 0], 0, .8))
        p.lay(EARTH, step(c.y + (p.cloud(4, 'mud', octaves=3) - .5) * 1.6, .9, .1) * .7, .45)

    def run(s, name, pts, thick, u=20, entry=True, leave=True, dive=5.2) -> None:
        """Along these points (x, y, z), {@code thick} of it at each; {@code entry}, {@code leave}: its ends are at an edge, square to it."""
        pts = [np.array(q, float) for q in pts]
        go = [pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)] for i in range(len(pts))]
        go = [g * (1, 0, 1) / np.linalg.norm(g * (1, 0, 1)) for g in go]
        square = lambda g: np.array((np.sign(g[0]), 0, 0.) if abs(g[0]) > abs(g[2]) else (0, 0, np.sign(g[2])))
        if entry: go[0] = square(go[0])
        if leave: go[-1] = square(go[-1])
        joints = [(p_, np.array((-g[2], 0, g[0])), ROOT_BACK * w, ROOT_FOOT * w, -.5, 0) for p_, g, w in zip(pts, go, thick)]
        end = lambda j, g: (j[0] + g * dive - (0, ROOT_TOP + .8, 0), j[1], ROOT_BACK * .7, ROOT_FOOT * .6, -.9, 0)
        if entry: joints = [end(joints[0], -go[0])] + joints
        if leave: joints.append(end(joints[-1], go[-1]))
        tube(s, joints, bark, name, u, 0, mark=s.name[:-2], bend=.015)  # looks of one kind share their pictures

    def finger(s, name, at, way_, long, thick=.42, high=2.4) -> None:
        a, g = np.array(at, float), np.array((math.sin(math.radians(way_)), 0, -math.cos(math.radians(way_))))
        side = np.array((-g[2], 0, g[0]))
        run(s, name, [a + (0, high, 0), a + g * long * .5 + side * long * .1 + (0, high * .7, 0), a + g * long - (0, .6, 0)], (thick, thick * .8, thick * .4), 50, False, False)
    front, back, right = (8, ROOT_TOP, 0), (8, ROOT_TOP, 16), (16, ROOT_TOP, 8)
    looks: dict[str, list[Grown]] = {}

    def look(kind: str) -> Grown:
        some = looks.setdefault(f'run={kind}', [])
        some.append(Grown(f'tree_root_{kind}_{len(some)}'))
        return some[-1]
    for one, two, thick, out in ((7.2, 7.9, (1, 1.15, 1, 1.05, 1), ((9, 0, 4), 118, 7.4)), (8.9, 8.4, (1, .96, 1.12, .98, 1), ((7.6, 0, 10), 236, 6.4)), (8.3, 6.9, (1, 1.06, .9, 1.14, 1), ((8.4, 0, 12), 62, 5.8))):
        s = look('straight')
        run(s, 'root', [front, (one * .6 + 3.2, 4.2, 3.8), (one, 3.9, 7.6), (two, 4.4, 12), back], thick)
        finger(s, 'one', *out)
    for mid, thick, out in (((10, 4.5, 6.6), (1, 1.1, 1.08, 1), ((8.4, 0, 6.2), 205, 7.6, .5)), ((10.4, 4.0, 5.4), (1, .98, 1.1, 1), ((7.6, 0, 2.8), 262, 6))):
        s = look('bend')
        run(s, 'root', [front, (8.2, 4.2, 3.6), mid, right], thick)
        finger(s, 'one', *out)
    for bow, out in ((7.3, ((6.8, 0, 7.4), 252, 6.4)), (8.5, ((7.4, 0, 11), 214, 5.6))):
        s = look('fork')
        run(s, 'root', [front, (bow + .3, 4.7, 5), (bow, 4.1, 10.6), back], (1, 1.25, .95, 1))
        run(s, 'arm', [(bow + .5, 4.3, 5.2), (11.6, 4.1, 7 if bow < 8 else 8.4), right], (.95, .95, 1), 55, entry=False)
        finger(s, 'one', *out)
    for one, two, end_, out in ((8.4, 7.4, 8.7, (((8.6, 0, 4.4), 62, 6.4, .45), ((7.6, 0, 7.6), 226, 6, .45, 2.2))), (7.5, 8.8, 7.6, (((7.6, 0, 3.6), 292, 5.8, .45), ((8.8, 0, 8), 132, 6.2, .45, 2.2)))):
        s = look('tip')
        run(s, 'root', [front, (one, 3.9, 4.8), (two, 2.8, 9.4), (end_, -.7, 14)], (1, .95, .68, .35), leave=False)
        for i, f_ in enumerate(out): finger(s, ('one', 'two')[i], *f_)
    share(*(s for some in looks.values() for s in some))
    names = {key: [s.name for s in some] for key, some in looks.items()}
    for some in looks.values():
        for s in some: k.solid(s.name, s, 'tree_root')
    k.shape('tree_root', {'run=straight': [(5, 0, 0, 11, 4, 16)], 'run=bend': [(5, 0, 0, 11, 4, 11), (11, 0, 5, 16, 4, 11)], 'run=fork': [(5, 0, 0, 11, 4, 16), (11, 0, 5, 16, 4, 11)], 'run=tip': [(5, 0, 0, 11, 4, 10)]})
    k.state('tree_root', names)
    for key in looks: k._row('tree_root', key, True, looks[key][0])
    k.item('tree_root', looks['run=fork'][0], names['run=fork'][0])


# --- What grows below ----------------------------------------------------------------------------------------------------


class Leafy(Grown):
    """A plant of cut-out sheets."""

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values(): m['render_type'] = 'minecraft:cutout'
        return out


def frond(g: Growth, r, pts, wide: float, tn: Tone, t=(.2, .8), back: float = 0, every: float = 2.35) -> None:
    """A fern's leaf along a curve of the sheet, from its stalk to its tip: leaflets in pairs, longest a third of the way up, each toothed and drooping a little, those on the
    side to the light the lighter ones. {@code wide}: how far the longest reach; {@code every}: from one pair to the next."""
    pts = np.array(pts, float)
    f = np.linspace(0, 1, 40)[:, None]
    line = (1 - f) ** 2 * pts[0] + 2 * f * (1 - f) * pts[1] + f ** 2 * pts[2]
    run = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(line, axis=0), axis=1))])
    long = run[-1]
    at = lambda q: np.array([np.interp(q * long, run, line[:, i]) for i in (0, 1)])
    go = np.gradient(line, axis=0)
    way_ = lambda q: math.atan2(np.interp(q * long, run, go[:, 1]), np.interp(q * long, run, go[:, 0]))
    g.stalk([tuple(at(q)) for q in np.linspace(0, .97, 9)], .75, tn, .22 - back * .1)
    n = max(6, round(long / every))
    for i in range(n):
        q = .13 + .86 * (i + .3) / n
        o, a = at(q), way_(q)
        reach = wide * min(1, .3 + 2.6 * (q - .1)) * (1 - ((q - .1) / .9) ** 1.7) ** .8 + .7
        for side in (-1, 1):
            b = a + side * (1.18 - .42 * q) + r.normal(0, .05)
            z = reach * r.uniform(.9, 1.06)
            tone_ = t[0] + (t[1] - t[0]) * (.2 + .8 * q) + (.09 if side * math.cos(a) > 0 else -.07) + r.normal(0, .035) - back
            c, d = math.cos(b), math.sin(b)
            hang = np.array((0, .13 * z))
            w = .47 * every * min(1, z / 4 + .35)
            p, m, e = o, o + np.array((c, d)) * z * .5 + hang * .2, o + np.array((c, d)) * z + hang
            across = np.array((-d, c)) * w
            g.poly([tuple(p + across * .8), tuple(m + across), tuple(e), tuple(m)], g.colour(tn, tone_ + .06))
            g.poly([tuple(p - across * .8), tuple(m - across), tuple(e), tuple(m)], g.colour(tn, tone_ - .06))
    g.stalk([tuple(at(q)) for q in np.linspace(.08, .95, 9)], .4, tn, .72 - back)


@makes('fern')
def fern(k):
    """A fern as high as a knee: leaves that rise from one crown, arch and hang over, a bunch of them to each sheet; every sheet folds once, where they bend. One of last year lies brown below."""
    pictures = {'a': (((14, 46), (12, 24), (10, 1)), ((14.4, 46), (20, 26), (24, 8))),
                'b': (((13.6, 46), (15, 22), (18, .5)), ((13.2, 46), (6, 28), (3.4, 12))),
                'c': (((14, 46), (13, 24), (15, 1)),),
                'd': (((14, 46), (17, 26), (19, 2)), ((13.6, 46), (7, 30), (4, 16))),
                'old': (((14, 46), (11, 24), (9, 4)), ((14.4, 46), (20, 28), (24, 16)))}
    wide, tall = 28, 46                                                 # of a picture, in the texels of a wall

    def painter(name: str, part: tuple[float, float], light: float):
        """A part of a picture, from so far down to so far."""
        def on(p, c):
            q = Paint(wide / 32, tall / 32, 'fern', name, res=64, wrap=False)
            q.k = 4
            g = Growth(q, name)
            old = name == 'old'
            for i, pts in enumerate(pictures[name][::-1]):
                last = i == len(pictures[name]) - 1
                frond(g, g.r, pts, 7.8 if last else 6.6, WITHER if old else FROND, (.2, .7) if old else (.1, .95), back=0 if last else .1)
            g.done()
            u, v = np.clip(c.u / wide * q.W, 0, q.W - 1).astype(int), np.clip(c.v / tall * q.H, 0, q.H - 1).astype(int)
            p.lab, p.alpha = q.lab[v, u].copy(), q.alpha[v, u].copy()
            p.be('leaf')
            shaded(p, light * (.8 + .28 * (1 - c.v / tall)))             # light reaches down among them less and less
        return on
    looks = {}
    for n in range(4):
        s = looks[f'variant={n}'] = Leafy(f'fern_{n}')
        r = np.random.default_rng(seed_of('fern', n))
        turn, some = r.uniform(0, 60), ('abdacb', 'bdabac', 'cabda', 'dbacbd')[n]
        grows = (1, 1.14, .84, 1.04)[n]
        fans = [(turn + 360 * i / len(some) + r.uniform(-10, 10), name, r.uniform(.88, 1.1) * grows, r.uniform(52, 68), r.uniform(-46, -14)) for i, name in enumerate(some)]
        fans.append((turn + r.uniform(20, 50), 'c', .84 * grows, 82, 48))          # the young one in the middle
        fans.append((turn + 36 + 72 * n + r.uniform(-8, 8), 'old', .92, 27, -19))
        for i, (a, name, size, rise, then) in enumerate(fans):
            a = math.radians(a)
            out, side = np.array((math.sin(a), 0, -math.cos(a))), np.array((math.cos(a), 0, math.sin(a)))
            foot = np.array((8 + r.uniform(-1, 1), .1 + .06 * i, 8 + r.uniform(-1, 1))) + out * .8
            bend, w = .56, wide / 4 * size
            one = foot + (out * math.cos(math.radians(rise)) + (0, math.sin(math.radians(rise)), 0)) * tall / 2 * bend * size
            two = one + (out * math.cos(math.radians(then)) + (0, math.sin(math.radians(then)), 0)) * tall / 2 * (1 - bend) * size
            fold_ = tall * (1 - bend)
            for j, (p, q, v0, v1) in enumerate(((foot, one, tall, fold_), (one, two, fold_, 0))):
                up = np.cross(side, q - p)
                up = up if up @ (0, 1, 0) > 0 else -up
                s.face([p - side * w, p + side * w, q + side * w, q - side * w], painter(name, (v1, v0), 1 if name != 'old' else .95), [(0, v0), (wide, v0), (wide, v1), (0, v1)], [up] * 4,
                       m='greatleaf', both=True, detail=2 / size, name=f'{name} {j}', mark='fern')
    apart(list(looks.values()))
    on_one(k, 'fern', looks, [])

    def held(g, r):
        g.p.be('leaf')
        frond(g, r, ((11, 34), (5, 22), (3, 9)), 6, FROND, (.1, .6), .08, 4.2)
        frond(g, r, ((13, 34), (16, 16), (29, 3)), 10.5, FROND, (.16, .9), every=4.2)
    icon(k, 'fern', held)
