"""A road in the snow country that was shut for the winter and never opened again: asphalt under blown snow, the plough that stuck fast on it, cars that wait behind
it, the fences that were to keep the wind off, and two signs: shut for the winter, and the hot springs twelve kilometres on.

What lies on the road is the land's own snow, texel for texel ({@code snow_ground}'s sheet, which goes twice into this one's sixteen blocks), so that nobody sees where
the one block ends and the other begins; how much of it there is comes from one field of tongues, cut higher or lower."""
from __future__ import annotations

import math

import numpy as np
from PIL import Image

from .. import materials
from ..few import flat as in_few, save
from ..marks import bolt, bolts, frame, panel, seam
from ..marks import runs as weep
from ..materials import tone
from ..solid import Mat
from ..surface import SS, Paint, Tone, step
from . import makes
from .barriers import prism
from .medical import Solid
from .signs import letters
from .signs import worn as gone
from .snow import SNOW, swept
from .surfaces import worley
from .vehicles import GREEN_PLATE, UP, Skin, Wreck, _arch_rust, _glass, _handle, _lamp, arches, cab_inside, coat, dent, doorway, rust, splash, steel_hub, swell, window, words

OLD = Tone('#34393b', '#4a5052', '#616666', '#797d7b', '#939693', of='asphalt')      # asphalt gone grey, cold and a little wet; no brown in it, and nothing green
WHITE = Tone('#7b807f', '#9a9e9b', '#b5b8b3', '#cbcdc7', '#d9dad5', of='paint')
MUCH, LITTLE = .53, .13                                                 # how much of the road the snow has taken for good, and of the middle of it
N = 16                                                                  # blocks in the road's sheet, each way


# --- The road ----------------------------------------------------------------------------------------------------------------


def _tarmac() -> Paint:
    """The road itself: worn down to its stones here, black there, in a few great plates with cracks between them."""
    p = Paint(N, N, 'snowed road')
    p.fill(OLD, .47)
    p.lift((p.cloud(120, 'broad', octaves=2) - .5) * .05 + (p.cloud(30, 'mid', octaves=4) - .5) * .06, flat=True)
    b, r = worley(p, 2.0, 'gravel')
    p.lift((r(1) - .5) * .045 + (r(2) > .97) * .07 * step(b, .1, .5), flat=True)
    big, own = worley(p, 104, 'plates', warp=22, warp_cell=46, jitter=.95, ragged=1.6)
    wide = step(p.cloud(40, 'open', octaves=3), .3, .66) * (.6 + .9 * p.cloud(9, 'wide', octaves=2))
    m = step(big, wide + .01, wide * .4) * step(wide, .1, .3)
    p.lift((own(1) - .5) * .03, flat=True)
    p.joint(m, .17, .7)
    p.lift(np.clip(p.shift(m, .9, .9) - m, 0, 1) * .05, flat=True)
    for i, (x, y, a) in enumerate(((70, 120, 20), (330, 60, 74), (210, 390, -18), (460, 300, 98))):   # and a few that wander off by themselves
        p.joint(p.crack(x, y, 110, a, i, width=.9, wander=.22, fork=.07), .16, .6)
    return p


def _even(a: np.ndarray) -> np.ndarray:
    """The same picture with every value from 0 to 1 as common as every other: so much of it lies above 1 - so much."""
    order = np.empty(a.size)
    order[np.argsort(a, axis=None, kind='stable')] = np.linspace(0, 1, a.size)
    return order.reshape(a.shape)


def _tongues(p: Paint) -> np.ndarray:
    """How early each spot of the road goes under when it begins to drift: low tongues that the wind has drawn out, frayed at their ends. They are short, a block or two: along the
    border of two blocks with more and with less snow one of them is always just beginning or ending."""
    return _even(p.cloud(84, 'tongues', octaves=2, stretch=.6) + .85 * p.cloud(32, 'ends', octaves=2, stretch=.42) + .42 * p.cloud(11, 'frayed', octaves=3, stretch=.36))


def _under(p: Paint, field: np.ndarray, much: float, snow: np.ndarray) -> np.ndarray:
    """Lays the snow on: whole where the field says so; round that a film the asphalt shows through, and beyond it streaks, ever fewer. Returns where it is whole."""
    lies = step(field, 1 - much - .003, 1 - much + .003)
    off = np.maximum(0, 1 - much - field) * (1 - lies)                  # how far from going under
    grain = _even(p.cloud(9, 'blown', octaves=4, stretch=.30, rough=.6))
    cover = np.interp(off, (0, .10, .17, .34), (1.0, .74, .26, 0))
    film = step(grain, 1 - cover - .02, 1 - cover + .02) * (1 - lies)
    white = step(grain, 1.02 - cover * .62, 1.06 - cover * .62) * film
    p.lay(SNOW, film * .93, np.interp(off, (0, .17, .34), (.30, .12, .05)))
    p.lay(SNOW, white * .95, .52)
    p.raise_(-.75 * (1 - lies) + .4 * film)
    p.lab = p.lab * (1 - lies[..., None]) + snow * lies[..., None]
    p.lift(-np.clip(lies - p.shift(lies, -.6, -1.0), 0, 1) * .04, flat=True)
    return lies


def _stroke(p: Paint, axis: str) -> None:
    """The line in the middle of the road: three strokes of three blocks to a sheet's sixteen, down the middle of every row of blocks. Worn through to the stones."""
    a, b = (p.x, p.y) if axis == 'z' else (p.y, p.x)
    of = p.w / 3
    at_ = (b + 8) % of
    a = a + (p.cloud(6, 'hand', axis, octaves=2) - .5) * .6
    m = step(np.abs(a % 32 - 16), 2.9, 2.5) * step(at_, 0, .4) * step(at_, 96, 95.6)
    was = p.lab[..., 0] - np.median(p.lab[..., 0])
    left = 1 - step(p.cloud(6, 'gone', axis, octaves=4, rough=.6) * .7 + p.cloud(30, 'gone', axis, 'b', octaves=2) * .5 - np.clip(was, -.2, 0) * 2, .66, .72)
    p.lay(WHITE, m * left * .95, np.clip(.62 + (p.cloud(14, 'faded', axis, octaves=2) - .5) * .4, 0, 1))
    p.lay(WHITE, m * (1 - left) * .3, .3)


def _write(k, name: str, p: Paint, lies: np.ndarray, ground: Image.Image) -> None:
    """In few colours; and where the snow is whole, the very texels the land beside it has."""
    im = np.array(in_few([p.image(colours=0)], of='sheet', wrap=(True, True))[0])
    whole = lies.reshape(p.h, SS, p.w, SS).mean((1, 3))
    inner = whole
    for dx, dy in ((1, 1), (0, 1), (1, 0), (-1, 0), (0, -1)): inner = np.minimum(inner, np.roll(whole, (-dy, -dx), (0, 1)))
    im[inner > .999] = np.tile(np.array(ground), (N * 32 // ground.height, N * 32 // ground.width, 1))[inner > .999]
    path = f'textures/block/{name}.png'
    (k.assets / path).parent.mkdir(parents=True, exist_ok=True)
    save(Image.fromarray(im, 'RGBA'), k.assets / path)
    k.made.append(k.assets / path)
    k.maps(path, p.maps())


def _road(k, name: str) -> None:
    b = f'{k.ns}:block/'
    faces = {**{f: {'texture': '#side', 'cullface': f} for f in ('north', 'south', 'west', 'east', 'down')}, 'up': {'texture': '#up', 'cullface': 'up'}}
    k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {'particle': b + name, 'up': b + name, 'side': b + 'asphalt_road'}, 'sheets': {'up': [N, N], 'side': [8, 8]},
                                         'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]})


def road_bit(wide: int = 7, long: int = 12) -> list[tuple]:
    """A stretch of it as it is meant to lie."""
    of = lambda x: 'snowed_road_line[axis=z]' if x == wide // 2 else 'snowed_road_bare' if abs(x - wide // 2) < 2 + (wide > 6) * 0 else 'snowed_road' if 0 <= x < wide else 'snow_ground'
    return [(of(x), x, 0, z) for x in range(-2, wide + 2) for z in range(long)]


@makes('snowed_road', 'snowed_road_bare', 'snowed_road_line')
def snowed_road(k):
    """The road in three: snow with a little road in it, road with a little snow on it, and that with the line. One picture, so that they have the same colours, and lie beside each other
    without a border."""
    land = Paint(8, 8, 'snow_ground')
    swept(land, 'top')
    ground = in_few([land.image(colours=0)], of='sheet', wrap=(True, True))[0]
    snow = np.tile(land.lab, (N // 8, N // 8, 1))
    road = _tarmac()
    field = _tongues(road)
    for name, much, axis in (('snowed_road', MUCH, None), ('snowed_road_bare', LITTLE, None), ('snowed_road_line', LITTLE, 'z'), ('snowed_road_line_x', LITTLE, 'x')):
        p = Paint(N, N, 'snowed road')
        p.lab = road.lab.copy()
        if axis: _stroke(p, axis)
        lies = _under(p, field, much, snow)
        _write(k, name, p, lies, ground)
        _road(k, name)
        if axis: continue
        k.raw_state(name, {'variants': {'': k._variant(name)}})
        k.json(f'models/item/{name}.json', {'parent': f'{k.ns}:block/{name}'})
    k.raw_state('snowed_road_line', {'variants': {f'axis={a}': k._variant('snowed_road_line' + ('_x' if a == 'x' else '')) for a in 'xyz'}})     # stood on end it has the line on top
    k.json('models/item/snowed_road_line.json', {'parent': f'{k.ns}:block/snowed_road_line'})
    k.show('snowed_road', *[('snowed_road', x, 0, z) for x in range(4) for z in range(4)])
    k.show('snowed_road_bare', *[('snowed_road_bare', x, 0, z) for x in range(4) for z in range(4)])
    k.show('snowed_road_line', *[('snowed_road_line[axis=z]' if x == 1 else 'snowed_road_bare', x, 0, z) for x in range(4) for z in range(6)])
    k.show('snowed road whole', *road_bit())


# --- Snow on things, and against them ------------------------------------------------------------------------------------------


materials.PLAIN.setdefault('drifted', lambda: Mat(lambda: Paint(2, 2, 'drifted').fill(SNOW, .74), edge=0, grime=0, ao=.24, of='snow'))      # light gets into it: hardly darker in a corner, and at its foot not at all


def _white(n: np.ndarray, key):
    """A facet of a heap by which way it looks: as light as the ground when it looks up, bluer the steeper it is; it does not go grey by the side it faces, as a stone does."""
    t = .47 + .29 * max(0., n[1]) ** 1.3 + .05 * (abs(n[2]) - abs(n[0])) * (1 - abs(n[1]))
    return lambda p: p.lay(SNOW, 1, np.clip(t + (p.cloud(7, 'soft', key, octaves=3) - .5) * .075 + (p.cloud(1.6, 'grain', key, octaves=2) - .5) * .05, 0, 1))


def _facet(s: Wreck, pts, out, key) -> None:
    pts = [np.array(q, float) for i, q in enumerate(pts) if np.abs(np.subtract(q, pts[i - 1])).max() > 1e-6]
    if len(pts) < 3: return
    n = sum(np.cross(a, b) for a, b in zip(pts, pts[1:] + pts[:1]))
    if np.linalg.norm(n) < .4: return
    n = n / np.linalg.norm(n)
    if n @ np.array(out, float) < 0: n = -n
    if len(pts) == 4 and max(abs((q - pts[0]) @ n) for q in pts) > .015:    # bent: along the ridge, not across it
        a, b, c, d = pts
        for tri in (([a, b, c], [a, c, d]) if a[1] + c[1] >= b[1] + d[1] else ([a, b, d], [b, c, d])): _facet(s, tri, out, key)
        return
    s.face(pts, _white(n, key), n, 'drifted', shade=False, cut=False, detail=.5)


def bank(s: Wreck, rows, key: str) -> None:
    """Snow heaped up in great facets: {@code rows} of points one behind the other, as many in each."""
    for i, (a, b) in enumerate(zip(rows, rows[1:])):
        for j in range(len(a) - 1): _facet(s, [a[j], a[j + 1], b[j + 1], b[j]], UP, (key, i, j))


def loaf(s: Wreck, outline, y: float, tiers, key: str, under: float = 0, slope=(0, 0)) -> None:
    """What lies on a roof: a thick slab over an outline (x, z) at {@code y}, its shoulders cut off: {@code tiers} of (how much higher, how much further in). No two sides alike.
    {@code under}: how far it hangs over what it lies on. {@code slope}: how much lower its top gets to the east and to the south, for each sixteenth."""
    r = np.random.default_rng([19, *map(ord, key)])
    mid = np.mean(outline, 0)
    at_ = lambda q, h: (q[0], h - (q[0] - mid[0]) * slope[0] - (q[1] - mid[1]) * slope[1], q[1])
    ring, h = [tuple(q) for q in outline], y
    if under: _facet(s, [at_(q, y) for q in ring], (0, -1, 0), (key, 'under'))
    for t, (up, in_) in enumerate(tiers):
        lines = []
        for a, b in zip(ring, ring[1:] + ring[:1]):                     # each side goes in by its own much, along itself: all stay flat
            n = np.array([b[1] - a[1], a[0] - b[0]]) / math.hypot(b[0] - a[0], b[1] - a[1])
            n = n if n @ (np.array(a) - np.mean(ring, 0)) > 0 else -n
            wide = r.uniform(.7, 1.3) if min(abs(n)) < .2 else r.uniform(1.15, 1.4)      # a cut corner by more, or it would be drawn to a point
            lines.append((n, n @ np.array(a) - (in_ * wide if in_ > 0 else in_)))
        new = [tuple(np.linalg.solve(np.stack([l[0], m[0]]), [l[1], m[1]])) for l, m in zip(lines[-1:] + lines[:-1], lines)]
        for i in range(len(ring)):
            j = (i + 1) % len(ring)
            if np.subtract(new[j], new[i]) @ np.subtract(ring[j], ring[i]) <= 0: raise ValueError(f'{s.name}: {key} is drawn in too far at its side {i}')
            away = np.mean([ring[i], ring[j]], 0) - np.mean(ring, 0)
            _facet(s, [at_(ring[i], h), at_(ring[j], h), at_(new[j], h + up), at_(new[i], h + up)], (away[0], .3, away[1]), (key, t, i))
        ring, h = new, h + up
    _facet(s, [at_(q, h) for q in ring], UP, (key, 'top'))
    lo, hi = np.min(outline, 0) + 6, np.max(outline, 0) - 6
    if (hi - lo).min() > 4: s.body((lo[0], y, lo[1]), (hi[0], y + tiers[0][0], hi[1]))


def rect(x0: float, z0: float, x1: float, z1: float, c: float = 0) -> list:
    """An outline, its corners cut by so much."""
    return [(x0, z0), (x1, z0), (x1, z1), (x0, z1)] if not c else [(x0 + c, z0), (x1 - c, z0), (x1, z0 + c), (x1, z1 - c), (x1 - c, z1), (x0 + c, z1), (x0, z1 - c), (x0, z0 + c)]


def cones(s, at_, key: int, long=(2, 6.5), mat: str = 'plastic:#c3d2d8') -> None:
    """Icicles from these spots (x, y, z), no two as long."""
    r = np.random.default_rng([41, key])
    for x, y, z in at_:
        n, w = r.uniform(*long), r.uniform(.4, .7)
        s.cyl('y', (x + r.uniform(-.2, .2), z), .06, y - n, y + .2, mat, sides=3, r2=w, caps=(False, True))


def blown(p: Paint, much: float, foot: float, key: str = 'blown') -> None:
    """What the wind has thrown at it and what stayed: thick from the foot up ({@code foot} texels), in patches above."""
    low = step(p.y + (p.cloud(15, key, 'edge', octaves=3) - .5) * foot * .9, p.h - foot, p.h - foot * .55) if foot else 0
    spray = p.patches(much, 13, key, 'spray', edge=.04, octaves=4) if much else 0
    p.lay(SNOW, np.maximum(low, spray) * .96, np.clip(.60 + (p.cloud(4, key, 'lit', octaves=3) - .5) * .34, 0, 1), up=.4)


def iced(state: str, seed: int, much: float = 1, low: float = .3, behind=()):
    """A pane that nobody has scraped: ferns of frost from its edges in, and what the wind has left on its foot."""
    def on(p: Paint) -> None:
        _glass(p, state, seed, behind, .2)
        edge = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y * 1.4, (p.h - p.y) * .8))
        f = step(edge + 11 * (p.cloud(8, 'fern', seed, octaves=4) - .5), 8 * much, 3.4 * much)
        p.lay(SNOW, f * .62, .34)
        p.lay(SNOW, step(p.cloud(2.6, 'fern', seed, 'b', octaves=2), .5, .7) * f * .7, .62)
        lies = step(p.y + (p.cloud(16, 'lies', seed, octaves=2) - .5) * p.h * .4, p.h * (1 - low) - .4, p.h * (1 - low) + .4)
        p.lay(SNOW, lies, np.clip(.68 + (p.cloud(4, 'l', seed, octaves=2) - .5) * .2, 0, 1))
    return on


def glazed(cab, name: str, pts, on, by: float = -.35, both: bool = False, wide: float = .94) -> None:
    """Glass in a cabin's window, as {@code pane3} has it, but painted by {@code on}."""
    q, out = [cab.lift(name, a, b, by) for a, b in swell(pts, wide)], np.array(cab.sides[name][1], float)
    cab.s.face(q, on, out, 'glass', cut=False)
    if both: cab.s.face(q, lambda p: (p.mirror(), on(p), p.mirror()), -out, 'glass', cut=False, detail=cab.s.dim)


# --- The plough ----------------------------------------------------------------------------------------------------------------

ORANGE, BELT, SANDY = '#a96c45', '#c3bfae', Tone('#5a4f40', '#75684f', '#8f8064', '#a5967a', of='soil')
NOSE, TIP = 15.5, 28.0                                                  # how high the blade is where it splits the snow, and at its two ends


@makes('snowplough')
def snowplough(k):
    """The one that never came: a road plough of the eighties, stuck in front of what it could not get through. A blade like a ship's bow, an orange cab with one door left open,
    behind it the sand for the road, frozen; chains on the wheels."""
    s = Wreck('snowplough', (48, 64, 128), cuts=((), (32, 64, 96)), dim=.5)
    with s.turned(): _plough(s)                                         # turned by nothing: its boxes stay whole, or each would be cut in every block it goes through
    k.big('snowplough', (3, 4, 8), s, shape=[(0, 0, 7, 15, 28, 19), (33, 0, 7, 48, 28, 19), (12, 0, 0, 36, 16, 13), (4, 9, 24, 44, 53, 54), (3, 19, 57, 45, 51, 123), (5, 0, 30, 43, 19, 126), (0, 0, 19, 5, 10, 60), (43, 0, 19, 48, 9, 60)])


def _blade(s: Wreck) -> None:
    look = Skin('snowplough blade', 'front', s.size)
    X, Y = look.X, look.Y
    coat(look, ORANGE, 'bl', 1)
    high = lambda x: NOSE + (TIP - NOSE) * np.abs(x - 24) / 23.4
    across = (look.x / 2 - 4)
    up = (68 - look.y / 2 - 4) + 0.                                     # sixteenths over the ground, there
    part = np.clip(up / high(across), 0, 1.2)
    # Scoured by ten winters up to where the snow leaves it, along the way it went; brown since.
    drag = look.cloud(4, 'drag', octaves=3, stretch=.22)
    bare = step(part + (look.cloud(26, 'worn', octaves=3) - .5) * .26 + (drag - .5) * .14, .60, .54)
    look.lay(Tone('#4a4643', '#66615c', '#827d76', '#9c978e', of='steel'), bare, np.clip(.46 + (drag - .5) * .55, 0, 1))
    rust(look, bare * .60, 'bare', .5, 13)
    rust(look, np.maximum(step(np.abs(part - .97), .06, 0) * .7, step(np.abs(part - .56), .08, 0) * .8), 'lip', .5)
    for a in (-1, 1):                                                   # the plates it is welded of, and the edge that is changed each winter
        look.line([(24 + a * 12, 0), (24 + a * 12, 30)], 1, .16)
    edge = step(up, 4.2, 3.9)
    look.lay(Tone('#3b3836', '#55504c', '#716b64', of='iron'), edge * .9, np.clip(.5 + (drag - .5) * .6, 0, 1))
    look.lift(-step(np.abs(up - 4.1), .4, .15) * .14)
    for x in np.arange(3, 48, 6): bolt(look, X(x), Y(2.6), 1.2)
    look.lay(SNOW, look.patches(.16, 9, 'packed', edge=.04, octaves=4) * step(part, .62, .5) * .94, np.clip(.60 + (look.cloud(4, 'p', octaves=2) - .5) * .3, 0, 1), up=.4)
    back = lambda p: (p.fill(tone('#54504a'), .5), p.lift((p.cloud(9, 'b', octaves=3) - .5) * .1), rust(p, np.full_like(p.x, .5), 'back', .5))
    prof = ((0, 0), (.24, 1.7), (.62, 2.2), (1, -1.6))                  # its belly lies back, its lip curls forward: (part of its height, further back)
    for way in (-1, 1):
        at_ = lambda f, r: (24 + way * 23.4 * f, prof[r][0] * (NOSE + (TIP - NOSE) * f) - .2 * (r == 0), 2.4 + 15 * f + prof[r][1])
        for f0, f1 in ((0, .5), (.5, 1)):
            for r in range(3):
                a, b, c, d = at_(f0, r), at_(f0, r + 1), at_(f1, r + 1), at_(f1, r)
                for tri in ((a, b, c), (a, c, d)):
                    s.face(tri, look, (way * .5, 0, -1), 'enamel:white', cut=False, lift=(-.03, 0, .02)[r])
                    s.face(tri, back, (-way * .5, 0, 1), 'iron', cut=False, detail=.5)
        s.tube([at_(0, 3), at_(1, 3)], .75, 'rust_old')
        for f in (.42, .94):                                        # what holds it from behind
            x, _, z = at_(f, 1)
            s.box((x - .6, 1, z + 1.3), (x + .6, .8 * (NOSE + (TIP - NOSE) * f), z + 4.2), 'iron', skip=('down',), detail=.5)
        # Poles on its ends, by which the driver saw where it was.
        x, y, z = at_(.94, 3)
        s.tube([(x, y - .5, z + .6), (x, 45, z + .6)], .42, 'enamel:#c9c5b4', sides=4)
        for h in (35, 41): s.box((x - .55, h, z + .05), (x + .55, h + 2.6, z + 1.15), 'enamel:#94483a')
    s.body((19, 0, 11), (29, 12, 18)); s.body((8, 0, 18), (40, 18, 20))
    for x in (13, 32): s.box((x, 4.6, 13.6), (x + 3, 8, 26), 'iron', on=lambda p: rust(p, np.full_like(p.x, .5), 'push', .5), detail=.5)
    s.box((19, 12, 9), (29, 15.4, 22), 'paint:#54504a', detail=.5)
    s.tube([(21, 14, 14), (17, 21, 24.4)], .9, 'zinc', sides=6); s.tube([(27, 14, 14), (31, 21, 24.4)], .9, 'zinc', sides=6)     # that lift it


def _chained(hub):
    """A wheel with a chain on it: a ring on the tyre's wall, links from that over the tread."""
    def on(p: Paint, cx: float, cy: float, r: float) -> None:
        hub(p, cx, cy, r)
        d, a = np.hypot(p.x - cx, p.y - cy), np.arctan2(p.y - cy, p.x - cx)
        ring = step(np.abs(d - r * .80 - np.cos(a * 5) * r * .012), 1.0, .6) * step(np.sin(a * 30), -.75, -.45)
        spoke = step(np.abs((a / (2 * math.pi) * 10 + .5) % 1 - .5) * 2 * math.pi / 10 * d, 1.1, .7) * step(d, r * .78, r * .82) * step(np.sin(d * 2.1), -.75, -.45)
        m = np.maximum(ring, spoke)
        p.lift(-np.clip(p.shift(m, .7, .8) - m, 0, 1) * .08)
        p.lay(Tone('#5b4a3c', '#857868', '#a39d90', of='steel'), m, np.clip(.62 + (p.cloud(5, 'chain', octaves=2) - .5) * .7, 0, 1))
        p.lay(SNOW, p.patches(.13, 9, 'packed', edge=.04) * step(d, r * .3, r * .5) * .9, .6)
    return on


def _inside(s: Wreck, x: float, z: float, r: float, way: int, n: int = 12) -> None:
    """The other side of the wheel just made, all of it: here one looks in under the body from behind."""
    s.patches.pop()
    for pa in s.patches[-n - 1:]: pa.keep = True                        # its mass stands for more than is drawn, and would hide the tread next to the ground
    s.face([(x, r + r * math.sin(a), z + r * math.cos(a)) for a in (2 * math.pi * (i + .5) / n for i in range(n))], lambda p: p.lift(-.05), (way, 0, 0), 'rubber', cut=False, detail=.5)


def _links(s: Wreck, x0: float, x1: float, z: float, r: float, turns, out: int) -> None:
    """The chain where it goes over the tread."""
    a, b = min(x0, x1), max(x0, x1)
    for t in turns:
        with s.turned(('x', t, (0, r, z))):
            s.box((a - .1, 2 * r - .5, z - .5), (b + .1, 2 * r + .35, z + .5), 'rust_old', skip=('down', 'east' if out < 0 else 'west'))


def _plough(s: Wreck) -> None:
    X0, X1, A, B, R = 4, 44, 43.0, 103.0, 8.6
    nose = [(24.6, 11.5), (23.8, 20), (25.0, 31.6)]
    rear = 54.0
    door_low, door_w = [(29.4, 31.6), (28.8, 19.6), (46.6, 19.6), (46.6, 31.6)], [(31.4, 33.2), (33.0, 44.2), (45.2, 44.2), (45.2, 33.2)]
    door_high = [(29.4, 31.6), (31.4, 45.4), (46.6, 45.4), (46.6, 31.6)]
    screen = [(7.6, 33.4), (9.0, 44.8), (39.0, 44.8), (40.4, 33.4)]
    H0, H1, LOW, KNEE, RIM = 58.0, 122.0, 18.6, 27.0, 45.0               # the body: from, to, its foot, where its sides stand up, its rim
    bay = (H1 - H0) / 4
    doors = {}

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, ORANGE, 'c', 1)
        belt = p.box(-9, y(30.6), p.w + 9, y(27.4), .2) * (1 - p.patches(.20, 13, 'belt', edge=.08) * .9)
        p.lay(BELT, belt * .92, np.clip(.5 + (p.cloud(14, 'belt', octaves=2) - .5) * .4, 0, 1))
        p.lift(p.box(0, y(26.0), X(rear), y(25.4), .4) * .06 - p.box(0, y(25.4), X(rear), y(24.6), .4) * .05)
        p.line(door_low + [(46.6, 45.4), (31.4, 45.4)], 1.2, .22, True)
        _handle(p, 44.6, 24.2, ORANGE)
        for v in (28.8, 21.2): panel(p, *p.R(28.0, v + .8, 29.4, v - .8), ORANGE, .1)
        p.lay('#a4623a', p.box(*p.R(25.8, 24.0, 27.4, 21.8), .3) * .9)
        w = np.maximum(_arch_rust(p, (A,), 10.4, 8.4), p.near([(25, 11.5), (54, 11.5)], 3) * .9)
        w = np.maximum(w, np.maximum(p.near([(26, 31.8), (54, 31.8)], 1.6) * .75, p.near([(46.8, 45), (46.8, 20)], 1.5) * .7))
        w = np.maximum(w, np.maximum(p.near([(H0, KNEE + .4), (H1, KNEE + .4)], 2.6) * .85, p.near([(H0, LOW), (H1, LOW)], 4) * .95))
        rust(p, w, 'l' if left else 'r', .5)
        weep(p, [X(v) for v in (31, 36, 41, 45, 51)], y(32), (6, 20), (.8, 2.4), strength=.4)
        weep(p, [X(v) for v in np.arange(H0 + 3, H1, 6.7)], y(44), (8, 30), (.8, 2.6), strength=.4)
        for i, c in enumerate('除雪車' if left else '車雪除'):            # a letter to a bay
            words(p, c, X(H0 + bay * (i + (.5 if left else 1.5))), y(44.3), 26, '#2a2827', not left, worn=.14, strength=.9)
        splash(p, 17, 8)
        if left: dent(p, X(37), y(23), 9, .1)
        held = np.maximum(step(p.y + (p.cloud(12, 'lies', octaves=3) - .5) * 11, y(30.6), y(29.4)) * step(p.y, y(26.2), y(26.6)), step(p.y + (p.cloud(12, 'lies', octaves=3) - .5) * 9, y(16), y(14)))
        p.lay(SNOW, held * step(p.cloud(17, 'here', p.view, octaves=2), .62 if left else .80, .66 if left else .84) * .95, np.clip(.6 + (p.cloud(4, 'lit', octaves=3) - .5) * .34, 0, 1), up=.4)
        arches(p, (A,), 10.0, 8.4)
        window(p, door_w, gone=not left)
        if not left: doors[1] = doorway(p, door_low[:1] + door_low[1:3] + [(46.6, 45.4), (31.4, 45.4)], .4)

    def front(p):
        X, Y = p.X, p.Y
        coat(p, ORANGE, 'f', 1)
        p.lay(BELT, p.box(-9, Y(30.6), p.w + 9, Y(27.4), .2) * (1 - p.patches(.20, 13, 'belt', edge=.08) * .9) * .92, .5)
        p.lay('#262a2a', p.area([(13, 26), (35, 26), (35, 19.4), (13, 19.4)], .5))
        for v in (25, 23.4, 21.8, 20.4): p.lay(tone('silver'), p.box(*p.R(13.6, v + .4, 34.4, v - .3), .2) * .9, .34)
        rust(p, np.maximum(p.near([(13, 26), (35, 26)], 1.8) * .75, np.maximum(p.near([(5, 31.8), (43, 31.8)], 1.8) * .75, p.near([(4, 13), (44, 13)], 4) * .9)), 'f', .5)
        for a, b in ((5.4, 11.4), (42.6, 36.6)): _lamp(p, [(a, 25.2), (b, 25.2), (b, 20.6), (a, 20.6)], (a + b) / 2, 22.9, broken=b > 24, r=1.9)
        weep(p, [X(v) for v in (8, 14, 22, 29, 38)], Y(31), (6, 18), (1, 2.6), strength=.42)
        p.lay(SNOW, p.patches(.12, 13, 'spray', edge=.04) * step(p.y, Y(36), Y(26)) * .95, .62, up=.4)
        window(p, screen, seal=1.7)

    def back(p):
        X, Y = p.X, p.Y
        coat(p, ORANGE, 'b', .8)
        for x in (11, 24, 37): p.emboss(p.box(*p.R(x - 1, 44, x + 1, 20), .3), .06, .08)
        rust(p, np.maximum(p.near([(4, 27), (44, 27)], 2) * .7, p.near([(6, 19), (42, 19)], 5) * .95), 'b', .5)
        weep(p, [X(v) for v in (7, 13, 19, 28, 33, 41)], Y(44), (10, 40), (1, 3), strength=.42)
        p.lay(SNOW, step(p.y + (p.cloud(12, 'lies', octaves=3) - .5) * 14, Y(24), Y(22)) * step(p.cloud(9, 'lies', 'b', octaves=2), .3, .36) * .95, .62, up=.4)

    def top(p):
        coat(p, ORANGE, 't', 1.4)
        rust(p, p.near([(6, 27), (42, 27), (42, 53), (6, 53)], 2, True) * .8, 't', .5)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)): s.skin(v, fn)

    # -- the cab ------------------------------------------------------------------------------------------------------
    for x, way in ((X0, -1), (X1, 1)): s.face([(x, y, z) for z, y in nose + [(rear, 31.6), (rear, 11.5)]], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(nose, (1.1, .9), X0, X1, 3.0, ('front', 'front'))
    s.face([(X0, 31.6, 25.0), (X0 + 3, 31.6, 24.1), (X1 - 3, 31.6, 24.1), (X1, 31.6, 25.0)], lambda p: p.lay(SNOW, 1, .7), UP, 'enamel:white', cut=False)
    s.face([(X0, 11.5, rear), (X0, 31.6, rear), (X1, 31.6, rear), (X1, 11.5, rear)], 'back', (0, 0, 1), detail=.5)
    cab = s.cabin((X0, 25.0, X1, rear), (X0 + 1.8, 28.0, X1 - 1.8, rear - .5), 31.6, 46.4, (2.2, 2.2), (0, 0), looks=('left', 'right', 'front', 'back'))
    s.roof(cab, 1.3, 3)
    s.lined(cab, '#5d5a50')
    glazed(cab, 'left', door_w, iced('whole', 5, 1.1, .16, ((.4, .3, .8, 1),)), by=-.2, wide=1.6)
    glazed(cab, 'front', screen, iced('whole', 8, 1.5, .30, ((.12, .42, .34, 1), (.64, .42, .88, 1), (.60, .5, .72, .8))), by=-.12, wide=1.1)
    s.body((X0 + 1.5, 11, 26), (X1 - 1.5, 19, rear - 1)); s.body((X0 + 2, 19, 26), (X1 - 2, 29, 30))
    s.box((X0 + .4, 18.95, 27), (X1 - .4, 19.2, rear - .4), {'up': 'rubber', 'all': 'iron'}, only=('up', 'east', 'west'), detail=.5, on={'up': lambda p: p.lay(SNOW, step(p.x + (p.cloud(12, 'in', octaves=2) - .5) * 14, p.w - 11, p.w - 10) * step(p.y, p.h * .06, p.h * .1) * .95, .66)})
    for x, view, way in ((X0 + .9, 'left', 1), (X1 - .9, 'right', -1)):
        s.face([(x, 19.1, 26.4), (x, 32, 26.4), (x, 32, rear - .5), (x, 19.1, rear - .5)], s.lining(view, '#4d4a42'), (way, 0, 0), 'plastic:dark', detail=.5)
    s.face([(X0 + .9, 18, rear - .7), (X0 + .9, 32.4, rear - .7), (X1 - .9, 32.4, rear - .7), (X1 - .9, 18, rear - .7)], lambda p: p.fill('#4d4a42'), (0, 0, -1), 'plastic:dark', cut=False, detail=.5)
    with s.turned(move=(X0, 0, 0)): cab_inside(s, 40, 26.6, 25.4, 32.6, 44, deep=6, wheel_y=33.4, colour='#4f5557', wide=10)
    s.face([(X0 + .9, 18.6, 26.5), (X0 + .9, 31.8, 26.5), (X1 - .9, 31.8, 26.5), (X1 - .9, 18.6, 26.5)], lambda p: p.fill('#33342f'), (0, 0, 1), 'plastic:dark', cut=False, detail=.25)
    for x in (X0 + 11, X0 + 29): s.box((x - 4.7, 19.2, 35), (x + 4.7, 25.2, 42.0), 'iron', detail=.5)      # what a seat stands on
    s.box((X0 + 1.5, 24.5, 27.2), (X1 - 1.5, 32.5, 32.5), 'plastic:dark', only=('west', 'east', 'down'), detail=.5)
    s.face([(X1 - 1.1, 19.2, 26.6), (X1 - 1.1, 31.6, 26.6), (X1 - 1.1, 31.6, 31.2), (X1 - 1.1, 19.2, 31.2)], lambda p: p.fill('#33342f'), (1, 0, 0), 'plastic:dark', cut=False, detail=.5)      # what one sees through the gap of the hinge
    s.face([cab.lift('right', z, y, by=-1.15) for z, y in ((27.6, 31.6), (29.4, 45.6), (33.4, 45.6), (31.4, 31.6))], lambda p: p.fill('#33342f'), (1, 0, 0), 'plastic:dark', cut=False, detail=.5)
    # The driver's door, as he left it.
    with s.turned(('y', 21, (X1, 0, 29.0))):
        s.door(doors[1], 'right', door_low, X1, cab, door_high, trim='#54504a')
        glazed(cab, 'right', door_w, iced('whole', 3, .9, .2), by=-.2, both=True, wide=1.6)
        s.box((X1 - .9, 31.7, 32), (X1 + .5, 32.9, 45.6), 'drifted', shade=False)
    s.rim([(X1, y, z) for z, y in door_low], [(X1 - .9, y, z) for z, y in door_low], '#54504a', skip=(3,))
    s.rim([cab.lift('right', *q) for q in door_high], [cab.lift('right', *q, by=-1) for q in door_high], '#4a4642', skip=(3,))
    # A step under each door; wipers; the lamps that look over the blade; mirrors.
    for x, way in ((X0, -1), (X1, 1)):
        a, b = sorted((x - way * 4, x + way * .6))
        s.box((a, 12.4, 27.2), (b, 13.6, 31.8), 'steel', detail=.5); s.box((a - .1, 13.6, 27.0), (b + .1, 15.0, 32.0), 'drifted', shade=False)
        a, b = sorted((x - way * 1.2, x - way * 7.4))
        s.box((a, 32.4, 19.6), (b, 37.2, 22.8), 'iron', on={'north': lambda p: (p.lay(Tone('#6e7a78', '#a3ada7', '#d3d5c8', of='glass'), p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, 1), np.clip(.8 - p.y / p.h * .6, 0, 1)), p.lay(SNOW, step(p.y + (p.cloud(6, 'l', octaves=2) - .5) * 4, p.h * .58, p.h * .64) * .95, .62))})
        s.box((a - .2, 37.2, 19.4), (b + .2, 38.9, 23), 'drifted', shade=False)
        s.tube([((a + b) / 2, 32.4, 21.6), ((a + b) / 2, 28.6, 25)], .5, 'iron', ends=False)
        s.tube([(x - way * .8, 44.0, 28.6), (x + way * 3.2, 43.4, 24.4), (x + way * 3.2, 33.4, 24.0), (x - way * .2, 30.6, 25.8)], .34, 'iron', sides=3, ends=False)
        a, b = sorted((x + way * 1.4, x + way * 4.6))
        s.box((a, 34.6, 23.4), (b, 42.4, 24.7), 'plastic:dark', on={'south': lambda p: (p.lay('#7f9092', p.box(.8, .8, p.w - .8, p.h - .8, .3), of='glass'), p.lay(SNOW, step(p.y + p.x * .5, p.h * .8, p.h * .84) * .9, .6))})
        s.box((a - .1, 42.4, 23.2), (b + .1, 43.4, 24.9), 'drifted', shade=False)
    for x0, x1 in ((11, 22), (26, 37)):
        a, b = np.array(cab.lift('front', x0, 35.4, .16)), np.array(cab.lift('front', x1, 33.9, .16))
        s.face([a, a + (0, .7, .16), b + (0, .7, .16), b], lambda p: None, (0, 0, -1), 'plastic:black')
    # Bumper with its plate, behind the blade.
    s.box((X0 - .6, 7.4, 22), (X1 + .6, 12.6, 25.4), 'paint:#5a5a55', on={'north': lambda p: (rust(p, step(p.y, p.h * .3, p.h) * .9, 'bm', .5), blown(p, .1, 4)), 'side': lambda p: rust(p, np.full_like(p.x, .5), 'be', .5)}, detail=.75)
    s.plate([(20.4, 8.4, 21.8), (20.4, 11.8, 21.8), (27.6, 11.8, 21.8), (27.6, 8.4, 21.8)], (0, 0, -1), '汐見 800', 'す 34-07', **GREEN_PLATE)
    # On the roof: a lamp that turned, and what fell all winter.
    loaf(s, rect(X0 + .8, 26.8, X1 - .6, rear - .6, 5), 47.2, ((2.0, -.5), (2.4, 1.5), (1.6, 3.6)), 'roof', under=1)
    s.cyl('y', (14, 33), 2.9, 47.4, 54.6, 'plastic:#2c2f2f', sides=8)
    s.cyl('y', (14, 33), 2.9, 54.6, 59.0, 'plastic:#96602d', sides=8, r2=2.2, on=lambda p: (p.lift(-p.every(3.2, .8, 'x') * .07), p.lay(SNOW, p.patches(.16, 7, 'f', edge=.05) * .8, .55)))
    s.cyl('y', (14, 33), 2.5, 58.9, 60.6, 'drifted', sides=8, r2=1.2, shade=False, caps=(False, True))

    # -- the body ------------------------------------------------------------------------------------------------------
    s.body((12, LOW + .1, H0 + 1), (36, KNEE, H1 - 1)); s.body((4, KNEE, H0), (44, RIM - 1, H1))
    XA, XB = 3.4, 44.6
    for x, foot, view, way in ((XA, 11.0, 'left', -1), (XB, 37.0, 'right', 1)):
        s.face([(x, KNEE, H0), (x, RIM, H0), (x, RIM, H1), (x, KNEE, H1)], view, (way, 0, 0))
        s.face([(foot, LOW, H0), (x, KNEE, H0), (x, KNEE, H1), (foot, LOW, H1)], view, (way, -1, 0), lift=-.06)
        for i in range(5):
            z = H0 + bay * i
            z0, z1 = max(H0 - .2, z - .9), min(H1 + .2, z + .9)
            a, b = sorted((x - way * .5, x + way * .9))
            s.box((a, KNEE - .6, z0), (b, RIM + .1, z1), f'paint:{ORANGE}', skip=('up', 'east' if way < 0 else 'west') if 0 < i < 4 else ('up',), on=lambda p: rust(p, step(p.y, p.h * .6, p.h) * .8, 'rib', .5))
        a, b = sorted((x - way * 1.0, x + way * 1.1))
        for za, zb, end in ((H0 - .4, 90, 'south'), (90, H1 + .4, 'north')): s.box((a, RIM, za), (b, RIM + 1.4, zb), f'paint:{ORANGE}', on={'side': lambda p: rust(p, step(p.y, p.h * .3, p.h) * .7, 'rim', .5)}, skip=(end,), detail=.75)
    ends = [(11.0, LOW), (XA, KNEE), (XA, RIM), (XB, RIM), (XB, KNEE), (37.0, LOW)]
    for z, way in ((H0, -1), (H1, 1)):
        s.face([(x, y, z) for x, y in ends], 'back', (0, 0, way), detail=.5 if way < 0 else 1)
        a, b = sorted((z - way * .6, z + way * .5))
        s.box((XA + 1.1, RIM, a), (XB - 1.1, RIM + 1.4, b), f'paint:{ORANGE}', skip=('west', 'east'), detail=.75)
    s.face([(11.0, LOW, H0), (37.0, LOW, H0), (37.0, LOW, H1), (11.0, LOW, H1)], lambda p: p.fill('#35322d'), (0, -1, 0), 'iron', cut=False, detail=.25)
    # Its load: a heap of sand that froze as it was, bare at the back where the snow has slid off; snow over the rest.
    grit = lambda p: (p.fill(SANDY, np.clip(.5 + (p.cloud(9, 'lumps', octaves=4) - .5) * .5, 0, 1)), p.lift((p.cloud(1.8, 'grit', octaves=2) - .5) * .09, flat=True), p.lay(SNOW, p.patches(.30, 12, 'on it', edge=.04, octaves=4), .66, up=.4))
    ridge = [(24, 50.4, 100), (24, 49.2, 113)]
    foot_ = [(XA + .9, RIM + .7, 96), (XA + .9, RIM + .7, H1 - .5), (XB - .9, RIM + .7, H1 - .5), (XB - .9, RIM + .7, 96)]
    for q, out in (((foot_[0], foot_[1], ridge[1]), (-1, 1, 0)), ((foot_[0], ridge[1], ridge[0]), (-1, 1, 0)), ((foot_[1], foot_[2], ridge[1]), (0, 1, 1)), ((foot_[2], foot_[3], ridge[0]), (1, 1, 0)), ((foot_[2], ridge[0], ridge[1]), (1, 1, 0))):
        s.face(q, grit, out, 'soil', cut=False)
    loaf(s, rect(XA - .8, H0 + .3, XB + .6, 84), RIM + 1.5, ((1.7, -.4), (2.6, 2.2), (1.4, 6)), 'load', under=1)
    loaf(s, rect(XA + .2, 81, XB + .9, 103), RIM + 1.45, ((1.3, -.3), (2.2, 2.4), (1.0, 5)), 'load b', under=1)

    # -- under it ------------------------------------------------------------------------------------------------------
    s.box((13.1, 6.4, 27), (34.9, 18.5, 54.25), 'iron', on={'down': lambda p: rust(p, np.full_like(p.x, .4), 'pan', .5)}, detail=.5)      # engine and gearbox
    for x in (13, 32):
        for za, zb, end in ((54.5, 90, 'south'), (90, 124, 'north')): s.box((x, 12.4, za), (x + 3, LOW, zb), 'iron', skip=(end,), detail=.5)
    s.box((6, 7, 60), (15, 15.6, 78), 'zinc', on={'west': lambda p: ([seam(p, p.w * v, 0, p.w * v, p.h, 2, .14) for v in (.25, .75)], rust(p, step(p.y, p.h * .5, p.h) * .8, 'tank', .5), blown(p, .06, 5))}, detail=.75)
    s.box((33, 7, 60), (42, 15.6, 72), f'paint:{ORANGE}', on={'east': lambda p: (frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2), bolts(p, 3), rust(p, step(p.y, p.h * .4, p.h) * .9, 'box', .5), blown(p, .06, 5))}, detail=.75)
    for x0, x1 in ((6, 15), (33, 42)): s.box((x0 - .2, 15.6, 59.8), (x1 + .2, 17.0, 78.2 if x0 < 9 else 72.2), 'drifted', shade=False)
    hub = _chained(steel_hub('#8a8577', 8, '#6b665c', .7))
    for x, way in ((X0, -1), (X1, 1)):
        s.well(x - way * 9, x, A - 10.6, A + 10.6, 6, 19)
        s.wheel(x - way * 8, x - way * .3, A, R, hub, 0, 12); _inside(s, x - way * 8, A, R, -way)
        for z, low in ((A - 10.8, 8), (rear + .3, 4.6)): s.face([(x - way * 9.2, low, z), (x - way * 9.2, 12.6, z), (x, 12.6, z), (x, low, z)], lambda p: p.lift(-.02), (0, 0, 1), 'rubber', both=True, cut=False, detail=.5)
        s.wheel(x - way * 10, x + way * .3, B, R, hub, 0, 12); _inside(s, x - way * 10, B, R, -way)
        _links(s, x - way * 8, x - way * .3, A, R, (-40, 0, 40), way)
        _links(s, x - way * 10, x + way * .3, B, R, (-75, -25, 25, 75), way)
        s.box((min(x - way * 10, x + way * .5), 17.4, B - 9.6), (max(x - way * 10, x + way * .5), 18.0, B + 9.6), 'iron', detail=.5)      # mudguard
        for z, a in ((B - 10, -1), (B + 10, 1)):
            s.face([(x - way * 10, 5, z), (x - way * 10, 18, z), (x + way * .5, 18, z), (x + way * .5, 5, z)], lambda p: blown(p, 0, 2), (0, 0, a), 'rubber', both=True, detail=.5)
    s.box((13, 7.4, B - 1.4), (35, 10, B + 1.4), 'iron', skip=('west', 'east'), detail=.5); s.box((21, 6.4, B - 3), (27, 11.6, B + 3), 'iron', detail=.5)
    # What threw the sand: a chute, a plate that turned.
    s.box((18, 9.4, 119), (30, LOW, 125.6), f'paint:{ORANGE}', on={'south': lambda p: (rust(p, step(p.y, p.h * .4, p.h) * .9, 'chute', .5), blown(p, .1, 0))}, detail=.75)
    s.cyl('y', (24, 122.4), 5.2, 7.0, 7.8, 'rust_old', sides=10); s.cyl('y', (24, 122.4), 1.2, 7.8, 9.6, 'iron', sides=6, caps=(False, False))
    s.box((X0 + .4, 11.4, 124.4), (X1 - .4, 16.4, 126), 'paint:#5a5a55', on={'south': lambda p: ([p.lay(tone(c), step((p.x - (p.y * w)) % 14, .2, .6) * step((p.x - (p.y * w)) % 14, 7.2, 6.8) * p.box(*b, .2) * (1 - p.patches(.2, 9, 'st', edge=.1) * .85)) for c, w, b in (('#b79a4b', 1, (0, 0, p.w * .22, p.h)), ('#b79a4b', -1, (p.w * .78, 0, p.w, p.h)))], rust(p, step(p.y, p.h * .5, p.h) * .8, 'tb', .5))})
    s.box((X0 + .3, 16.4, 124.2), (X1 - .3, 18.2, 126.2), 'drifted', shade=False)
    for x in (X0 + 1.4, X1 - 7.4):
        s.box((x, 8.4, 124.8), (x + 6, 11.4, 126), 'plastic:#7d3a30', on={'south': lambda p, x=x: (p.lay('#b77b46', p.box(*((0, 0, 3.6, 9) if x < 9 else (p.w - 3.6, 0, p.w, 9)), .2) * .8), frame(p, .3, .3, p.w - .3, p.h - .3))})
    s.plate([(31.4, 12.2, 126.2), (31.4, 15.4, 126.2), (24.6, 15.4, 126.2), (24.6, 12.2, 126.2)][::-1], (0, 0, 1), '汐見 800', 'す 34-07', **GREEN_PLATE)
    _blade(s)

    # -- what it could not get through ---------------------------------------------------------------------------------------
    for way, W, hs in ((-1, 0, ((-4, 0, 0), (1, 7.0, 10), (8, 15, 17), (16, 19, 18), (25, 13, 12), (35, 9.4, 9), (56, 6.6, 6), (80, 5.2, 4.4), (112, 4.4, 3.4), (131, 0, 0))),
                       (1, 48, ((-4, 0, 0), (2, 4, 5), (9, 6, 7.4), (16, 9.6, 9), (27, 8.6, 8.8), (45, 8.8, 7), (64, 4.6, 4.6), (92, 4.8, 3.8), (116, 3.0, 2.6), (131, 0, 0)))):
        r = np.random.default_rng(7 + way)
        rows = []
        for z, a, b in hs:
            i, j = r.uniform(-1, 1, 2)
            wing = z < 19                                               # there it lies on the blade, farther back only beside the wheels
            inner = max(9., 24 - (4 if z < 3 else 2 + (z - 2.4) / 15 * 20)) if wing else 13
            X = lambda d: W - way * d                                   # so far in from the side
            rows.append([(X(-6 - j), -.3, z), (X(-2.4 + .8 * i), a * (.40 + .12 * j), z + i), (X(1.2 + .6 * j), a, z + j * .6), (X(inner * .62), b, z), (X(inner + 1), -.3, z + (4 if wing else 0))])
        rows[0], rows[-1] = ([(x, -.3, z) for x, _, z in rows[i]] for i in (0, -1))
        bank(s, rows, f'bank{way}')
    bank(s, [[(6, -.3, -5), (16, -.3, -6), (26, -.3, -5.4), (36, -.3, -5), (44, -.3, -4)], [(6.6, 7.4, 1.6), (16, 6, .6), (24, 3.6, .2), (33, 3.2, 1), (44, 4.4, 2)], [(6, 13, 9), (16, 7.6, 7.4), (24, 4, 4), (33, 4.6, 7.6), (44, 6.4, 10)]], 'bow')
    loaf(s, [(-1.6, 15.2), (9, 8.4), (12.4, 12.2), (2, 20.6), (-1.6, 20.6)], 25.0, ((1.8, -.3), (2.0, 1.8)), 'on the blade', under=1)
    # -- ice at its edges ------------------------------------------------------------------------------------------------
    r = np.random.default_rng(9)
    cones(s, [(x, KNEE - .4, z) for x in (XA - .1, XB + .1) for z in np.linspace(H0 + 4, H1 - 4, 6) + r.uniform(-3, 3, 6)], 1, (2, 7))
    cones(s, [(x, 11.5, 126) for x in (12, 14.6, 34, 37.4)], 3, (2, 4.6)); cones(s, [(x, 32.4, 19.8) for x in (6.2, 9.4, 37.8, 41)], 4, (1.4, 4))


# --- Cars that waited behind it ------------------------------------------------------------------------------------------------


@makes('snowed_car')
def snowed_car(k):
    """A small car, its wipers lifted off the glass as one does up there when it snows: whoever left it meant to come back. {@code windows}: the snow has got to them; {@code roof}: a long
    hump, a strip of red roof, a mirror, the aerial with a rag on it, by which one was to find it again."""
    k.big('snowed_car', (2, 2, 4), None, states={f'snow={v}': _car(v) for v in ('windows', 'roof')}, shape={'snow=windows': [(1, 0, 2, 31, 14, 62), (5, 14, 18, 27, 30, 57)], 'snow=roof': [(0, 0, 4, 32, 12, 64), (4, 12, 18, 28, 22, 59)]})


def _car(deep: str) -> Wreck:
    W, L, up = 22, 53, deep == 'windows'
    s = Wreck(f'snowed_car_{deep}', (W, 28, L), cuts=((), (27,)))
    colour = '#7390a0' if up else '#8d4f44'
    path, tail = [(1.8, 4), (1.3, 11.6), (2.8, 14.0), (12.4, 16.2)], [(52.0, 16.2), (51.7, 12), (51.7, 4)]
    front_w, rear_w = [(18.6, 17.2), (23.0, 24.0), (32.0, 24.0), (32.0, 17.2)], [(33.8, 17.2), (33.8, 24.0), (46.2, 24.0), (48.4, 17.2)]
    screen, behind = [(2.6, 17.2), (3.8, 24.2), (18.2, 24.2), (19.4, 17.2)], [(3.0, 17.4), (3.8, 23.8), (18.2, 23.8), (19.0, 17.4)]

    def side(p):
        coat(p, colour, 'c', .8)
        X, y = p.X, p.Y
        p.lift(step(p.y, y(16), y(14.8)) * step(p.y, y(12.8), y(14)) * .06)
        for q in ([(16.4, 16.4), (16.4, 5)], [(32.9, 24.8), (32.9, 5)], [(48.6, 16.4), (47, 9)]): p.line(q, .9, .18)
        for z in (30.6, 45.2): _handle(p, z, 13.8, colour)
        w = np.maximum(p.near([(16, 16.6), (50, 16.6)], 1.3) * .7, p.near([(22, 24.8), (47, 24.8)], 1.5) * .7)
        rust(p, w, 'side' + p.view, .45)
        weep(p, [X(v) for v in (21, 27, 36, 44)], y(16.8), (4, 12), (.8, 2), strength=.35)
        window(p, front_w); window(p, rear_w)

    def front(p):
        coat(p, colour, 'f', .8)
        X, Y = p.X, p.Y
        p.lay('#1f2425', p.area([(6.4, 12.4), (15.6, 12.4), (15.6, 9.6), (6.4, 9.6)], .5))
        for a, b in ((.8, 5.8), (21.2, 16.2)): _lamp(p, [(a, 13.2), (b, 13.2), (b, 9.2), (a, 9.2)], (a + b) / 2, 11.2, r=1.7)
        rust(p, p.near([(2, 14), (20, 14)], 1.4) * .8, 'f', .45)
        window(p, screen, seal=1.4)

    def back(p):
        coat(p, colour, 'b', .8)
        rust(p, p.near([(2, 16.8), (20, 16.8)], 1.5) * .8, 'b', .45)
        window(p, behind, seal=1.2)

    def top(p):
        coat(p, colour, 't', 1.2)
        for x in (7, 15): p.emboss(p.box(*p.R(x - .7, 23, x + .7, 48), .4), .05, .07)
        rust(p, np.maximum(p.near([(2.4, 21), (2.4, 50), (19.6, 50), (19.6, 21)], 1.6, True) * .85, p.near([(16, 31), (18, 36)], 3) * .7), 't', .5)
        p.lay(SNOW, p.patches(.16, 9, 'left', edge=.04, octaves=4) * .95, .62, up=.4)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)): s.skin(v, fn)
    base = (5, 0 if up else -7, 5)
    with s.turned(move=base):
        if up:
            for x, way in ((0, -1), (W, 1)): s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
            s.ring(path, (1.3, 1.0, .6), 0, W, 2.4, ('front', 'front', 'top'))
            s.ring(tail, (.8, .8), 0, W, 2.0, ('back', 'back'))
        cab = s.cabin((0, 12.4, W, 52.4), (1.7, 20.4, W - 1.7, 50.6), 16.2, 25.0, (1.8, 1.8), (1.8, 1.4), inner=False)
        s.roof(cab, 1.2, 2.6)
        for n, (name, pts, low) in enumerate((('left', front_w, .22), ('left', rear_w, .30), ('right', front_w, .16), ('right', rear_w, .22), ('front', screen, .34), ('back', behind, .36))):
            glazed(cab, name, pts, iced('whole', 3 + 2 * n, 1.3, low), by=(-.15 if name in ('front', 'back') else -.3 - .15 * (n % 2)), wide=1.3)      # wide enough that nobody sees past it: there is nothing inside
        s.body((1.5, 1, 4), (W - 1.5, 13, L - 3)); s.body((3, 13, 22), (W - 3, 25, 49))
    if up:
        with s.turned(move=base):
            for x, way in ((.3, -1), (W - .3, 1)):
                s.mirror(x, 17.0, 16.4, way, 2.6, 2.4)
                a, b = sorted((x + way * .5, x + way * 3.1))
                s.box((a - .1, 19.4, 16.2), (b + .1, 20.8, 17.9), 'drifted', shade=False)
            for x in (6.4, 13.6):                                       # the wipers, stood up
                a, b = np.array(cab.lift('front', x, 18.2, .2)), np.array(cab.lift('front', x + 1.2, 18.6, 5.4)) + (0, 2.6, 0)
                s.tube([a, b], .22, 'plastic:black', sides=3, ends=False)
                d = (b - a) / np.linalg.norm(b - a)
                s.tube([b - d * 4.6 + (-.3, .5, -.35), b + d * 1.4 + (-.3, .5, -.35)], .3, 'plastic:black', sides=3)
        loaf(s, rect(6.4, 24.4, 25.6, 56.4, 3.2), 25.6, ((1.8, -.5), (2.4, 1.3), (1.2, 2.6)), 'on the roof', under=1)
        s.tube([(22.6, 28.6, 29), (23.4, 34.2, 34)], .18, 'iron', sides=3, ends=False)
        cones(s, [(x, 25.9, z) for x, z in ((6.4, 31), (6.2, 37.4), (6.4, 46), (25.6, 34), (25.7, 43), (25.6, 50))], 5, (1.6, 4.4))
        xs, zs = (-6, -1.4, 3, 7.6, 16, 24.4, 29, 33.4, 38), (-5, 0, 5, 12, 23, 31, 42, 54, 59, 64, 70)
        hs = ((0,) * 9, (0, 4.4, 7.6, 9.4, 8.4, 8.6, 6.4, 3.6, 0), (0, 8.4, 14.6, 18.6, 18, 17.4, 12.6, 6.4, 0), (0, 9.6, 16.2, 20.2, 20.8, 19.4, 13.4, 6.0, 0), (0, 10.4, 17, 19.6, 20.4, 18.5, 13.0, 6.8, 0),
              (0, 9.4, 16.2, 18.2, None, 15.8, 11.2, 5.2, 0), (0, 10.6, 17.2, 18.8, None, 15.4, 12.2, 6.2, 0), (0, 9.2, 15.6, 18.0, 18.4, 17.2, 13.2, 6.8, 0), (0, 6.6, 12.2, 14.4, 15.2, 13.8, 10.4, 5.6, 0), (0, 3.4, 6, 7.2, 6.6, 6.4, 4.8, 2.4, 0), (0,) * 9)
    else:
        s.mirror(27.1, 12.8, 21.0, 1, 2.8, 2.6)
        s.box((27.5, 15.4, 20.8), (30.5, 16.9, 22.6), 'drifted', shade=False)
        s.tube([(24.0, 19.0, 27.4), (24.6, 21.2, 29), (25.2, 34.8, 33.4)], .2, 'iron', sides=3, ends=False)
        s.quad([(25.2, 34.4, 33.6), (25.0, 30.8, 32.6), (25.5, 29.4, 37.6), (25.9, 33.0, 38.2)], 'cloth:#8f3f35', on=lambda p: p.cut(step(p.x + (p.cloud(3, 'torn', octaves=2) - .5) * 5, p.w - 2.2, p.w - 1.8)), both=True)
        xs, zs = (-7, -1.2, 5, 11, 16, 21, 27.4, 33.2, 39), (-7, 0, 8, 18, 29, 39, 49, 58, 65, 72)
        hs = ((0,) * 9, (0, 5.0, 9.2, 11.4, 12.2, 11.4, 8.4, 4.2, 0), (0, 7.6, 14.4, 17.6, 18.0, 16.0, 12.0, 6.2, 0), (0, 9.4, 18.2, 21.6, 22.0, 19.6, 13.0, 7.0, 0), (0, 10.6, 19.6, 23.6, 23.8, 18.2, 12.6, 6.2, 0),
              (0, 11.2, 20.4, 24.2, 24.0, 17.8, 12.0, 6.8, 0), (0, 10.4, 19.8, 23.4, 23.6, 18.8, 13.6, 7.2, 0), (0, 9.4, 18.4, 21.6, 22.0, 20.4, 16.0, 7.6, 0), (0, 6.0, 11.6, 13.4, 13.0, 12.2, 9.0, 4.6, 0), (0,) * 9)
    r = np.random.default_rng(5 + up)
    j = r.uniform(-1, 1, (len(zs), len(xs), 2))
    at_ = lambda i, n: None if hs[i][n] is None else (xs[n] + 1.0 * j[i, n, 0], hs[i][n] or -.3, zs[i] + 1.4 * j[i, n, 1])
    for i in range(len(zs) - 1):
        for n in range(len(xs) - 1):
            q = [at_(i, n), at_(i, n + 1), at_(i + 1, n + 1), at_(i + 1, n)]
            if None not in q: _facet(s, q, UP, ('hump', i, n))
    return s


# --- Beside it ---------------------------------------------------------------------------------------------------------------


def lying(t: float = .74):
    """Snow on something narrow."""
    return lambda p: p.lay(SNOW, 1, np.clip(t + (p.cloud(5, 'l', octaves=2) - .5) * .12, 0, 1))


def cushion(s, lo, hi, side: float = .60, **kw) -> None:
    """A strip of snow on an edge: a box of it that is light all round."""
    s.box(lo, hi, 'drifted', on={'up': lying(.76), 'side': lying(side), 'down': lying(.44)}, shade=False, **kw)


def foot(s, x: float, z: float, r: float, high: float, sides: int = 8) -> None:
    """The snow a post stands in."""
    s.cyl('y', (x, z), r, -.2, high * .5, 'drifted', sides=sides, r2=r * .66, caps=(False, False), on=lying(.66), shade=False, name='foot')
    s.cyl('y', (x, z), r * .66, high * .5, high, 'drifted', sides=sides, r2=r * .3, caps=(False, True), on=lying(.72), cap=lying(.76), shade=False, name='foot top')


ZINC = Tone('#535d62', '#727c81', '#8f999c', '#a9b0b1', '#bfc4c2', of='zinc')


def _old_zinc(key, much: float = .5, ribs: bool = False):
    """Galvanised, gone dull, in the great pale flowers that has; two ribs pressed along it; rust only where a bolt went through, or something struck it."""
    def on(p: Paint) -> None:
        p.fill(ZINC, np.clip(.56 + (step(p.cloud(7, 'flowers', key, octaves=1), .42, .58) - .5) * .13 + (p.cloud(40, 'broad', key, octaves=2) - .5) * .16, 0, 1))
        if ribs:
            for v in (.30, .70): p.emboss(p.box(-9, p.h * v - .8, p.w + 9, p.h * v + .8, .1), .09, .11)
            p.lift(-p.box(-9, p.h - 1, p.w + 9, p.h, .1) * .10)
        p.lay('#7d6350', p.patches(.05 * much, 7, 'stain', key, edge=.10) * .6)
    return on


def _fence(variant: int) -> Solid:
    """Slats like those of a blind, each aslant, and the whole of it leaning back: the wind goes through and under it faster, and takes the snow along over the road."""
    s = Solid(f'snow_fence_{variant}', along='x', span=32)
    ys = [8.4 + 6.1 * i for i in range(7)]
    def slat(i, x0, x1, key='', torn=None):
        def on(p):
            _old_zinc((i, key), .8, True)(p)
            for x in (14.4, 17.6):
                if not x0 < x < x1: continue
                u = (x - x0 if p.flips else x1 - x) * p.k
                p.lay('#70503c', p.disc(u, p.h * .5, 1.9, 1.4) * .6); bolt(p, u, p.h * .5, 1.1)
                weep(p, [u], p.h * .5, (3, 5), (1, 2), strength=.8)
            if (i * 3 + variant) % 4 == 1: rust(p, step(np.abs(p.x - p.w * (.2 + .11 * i)), 9, 2) * step(p.y, p.h * .5, p.h) * .95, ('struck', i), .6, 6)
            if torn: p.cut(step((p.x if p.flips else p.w - p.x) + (p.cloud(3, 'torn', i, octaves=2) - .5) * 7, p.w - 1.6, p.w - 1.2))
        def side(flips):
            def fn(p): p.flips = flips; on(p)
            return fn
        with s.turned(('x', 24, (0, ys[i], 6.4))):
            s.box((x0, ys[i] - 2.2, 6.1), (x1, ys[i] + 2.2, 6.75), 'zinc', on={'north': side(False), 'south': side(True)}, name=f'slat {i}{key}')
    with s.turned(('x', 4, (0, 0, 6)), move=(0, 0, -3)):
        for i in range(7):
            if variant and i in (2, 5): continue
            slat(i, 0, 32)
            for x0, x1 in ((((2, 13), (18, 30)), ((0, 9),), ((20, 32),), ((4, 27),), ((0, 14), (19, 28)), ((11, 32),), ((0, 32),))[i]):
                z = 6.42 + 2.2 * math.sin(math.radians(24))
                cushion(s, (max(x0, .12), ys[i] + 1.7, z - .7), (min(x1, 31.88), ys[i] + 2.9 + .5 * (i % 2), z + .8), .62, skip=('down',))
        # The post: an I beam, a stay behind it.
        s.box((14.6, 0, 8.6), (17.4, 47.4, 9.3), 'zinc', on=_old_zinc('post')); s.box((15.6, 0, 9.3), (16.4, 47.4, 11.2), 'zinc', on=_old_zinc('web'), skip=('north', 'south')); s.box((14.6, 0, 11.2), (17.4, 47.4, 11.9), 'zinc', on=lambda p: (_old_zinc('back')(p), rust(p, step(p.y, p.h * .80, p.h) * .9, 'low', .5)))
        for y in ys: s.box((15.2, y - .8, 7.2), (16.8, y + .8, 8.6), 'rust_old', skip=('north', 'south'), detail=.5)
        cushion(s, (14.3, 47.4, 8.3), (17.7, 49.0, 12.2), skip=())
        if variant:
            # One has come off at one end and hangs from the other; of the other half is gone, and what is left bent out.
            with s.turned(('z', -52, (15.4, ys[5], 6.4)), move=(0, 0, -1.2)): slat(5, 15.0, 32, 'hangs', torn=True)
            slat(5, 0, 6.4, 'stub', torn=False)
            slat(2, 0, 15.6, 'left')
            with s.turned(('y', 27, (15.6, 0, 6.4)), ('z', 9, (15.6, ys[2], 6.4))): slat(2, 15.7, 27, 'bent')
    s.tube([(16, 31, 10.4), (16, .6, 15.0)], .8, 'zinc', sides=6, ends=False)
    s.box((14.2, 29.6, 9.4), (17.8, 32.4, 11.4), 'rust_old', detail=.5)
    prism(s, 'x', [(.1, -.2), (3.2, 2.2), (7.6, 3.2), (12.4, 2.2), (15.9, -.2)], 0, 32, 'drifted', on={i: lying(t) for i, t in enumerate((.70, .75, .75, .70))}, skip=(4,), detail=.5)
    for pa in s.patches:
        if pa.mat == 'drifted': pa.shade = False
    return s


@makes('snow_fence')
def snow_fence(k):
    """Two blocks of the fences up there along every open road: steel slats on a post in their middle; as many side by side as one likes. 1: two slats torn off."""
    # Each slat for itself, leaning as they do: one shoots through between them, and where two are gone.
    slats = [(0, 8.5 + 6 * i - 2, 2.5 + .4 * i, 32, 8.5 + 6 * i + 2, 5.5 + .4 * i) for i in range(7)]
    rest = [(0, 0, 0, 32, 3, 16), (14, 0, 5, 18, 48, 10), (15, 3, 10, 17, 31, 15)]
    k.big('snow_fence', (2, 3, 1), None, states={f'variant={v}': _fence(v) for v in (0, 1)}, shape={'': slats + rest, 'variant=1': [s for i, s in enumerate(slats) if i not in (2, 5)] + rest})
    k.show('snow_fence row', *[(f'snow_fence[facing=north,variant={int(x == 2)},part={n}]', 2 * x + n % 2, n // 2, 0) for x in range(4) for n in range(6)])


RED, BLUE, PALE = '#87392f', '#3f607c', Tone('#8f938f', '#b3b6b0', '#cfd0c8', '#dedfd8', of='paint')


def _plate(p: Paint, says: str) -> None:
    """The face of a board: its ground, a line round it, what it says; faded, rust from its edge, and snow where the wind has pressed it on."""
    w, h = p.w, p.h
    p.lay(tone(RED if says == 'closed' else BLUE), 1, np.clip(.5 + (p.cloud(60, 'faded', octaves=2) - .5) * .4 + (p.cloud(9, 'chalk', octaves=3) - .5) * .14, 0, 1), of='paint')
    white = lambda m, key, amount=.05: p.lay(PALE, gone(p, m, amount, key), np.clip(.66 + (p.cloud(20, 'pale', key, octaves=2) - .5) * .4, 0, 1))
    white(p.box(3, 3, w - 3, h - 3, 6) - p.box(5, 5, w - 5, h - 5, 5), 'rim', .10)
    if says == 'closed':
        white(letters(p, '冬期通行止', w / 2, 12, 37, 'k', fit=w - 24), 'a', .03)
        white(p.box(12, 55.5, w - 12, 57.5, .2), 'line', .12)
        white(letters(p, 'ゲート閉鎖中', w / 2, 62.5, 21, 'k', fit=118), 'b', .03)
    else:
        x = 27
        white(p.box(x - 5.5, 40, x + 5.5, h - 14, .2) + p.draw(lambda d, at: d.polygon([at(x, 14), at(x + 16, 42), at(x - 16, 42)], fill=255)), 'arrow', .05)
        white(letters(p, '狐沢温泉', w / 2 + 23, 11, 36, 'k', fit=118), 'a', .03)
        white(p.box(54, 51.5, w - 11, 53, .2), 'line', .12)
        white(letters(p, '12', w - 72, 57.5, 30, 'k', gap=1, anchor='right'), 'n', .03)
        white(letters(p, 'km', w - 67, 64.5, 21, 'k', anchor='left'), 'km', .0)
    edge = np.minimum(np.minimum(p.x, w - p.x), np.minimum(p.y, h - p.y))
    rust(p, step(edge, 4, .5) * .74, says, .5, 9)
    for x in (30, w - 30):
        for y in (8.5, h - 8.5): bolt(p, x, y, 1.6, 'grey')
        weep(p, [x], 10, (14, 40), (1.4, 3), strength=.4)
    # It has come from one side: a wedge in the low corner, streaks along the foot, a little in the corner across from it. The words stay clear.
    n = (p.cloud(26, 'pressed', octaves=3) - .5) * 26
    low = step(h - p.y + n * .55 + p.x * .10, 13.5, 12.5)
    wedge = step(p.x * .82 + (h - p.y) * .78 + n * .7, 30, 29) if says == 'closed' else step((w - p.x) * .80 + (h - p.y) * .70 + n * .7, 27, 26)
    high = step((w - p.x if says == 'closed' else p.x) * .9 + p.y * 1.1 + n * .8, 22, 21)
    snow = np.maximum(np.maximum(low, wedge), high)
    p.lift(-np.clip(p.shift(snow, -.5, -1.2) - snow, 0, 1) * .09, flat=True)
    p.lay(SNOW, snow, np.clip(.86 + (p.cloud(7, 'lit', octaves=3) - .5) * .24, 0, 1), up=.6)


def _board(says: str) -> Solid:
    s = Solid(f'winter_sign_{says}')
    x0, x1, y0, y1 = 1.5, 46.5, 21.0, 45.0
    s.box((x0, y0, 6.2), (x1, y1, 6.9), 'zinc', on={'north': lambda p: _plate(p, says), 'south': lambda p: (rust(p, step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 5, .5) * .8, 'back', .5), [weep(p, [x], 4, (10, 40), (1, 3), strength=.4) for x in (15, 40, 76)])}, detail=1, name='board')
    s.patches[-6].detail = 2                                            # its face: letters
    for y in (25.4, 39.8): s.box((3, y, 6.9), (45, y + 1.6, 7.9), 'zinc', skip=('north',), on={'south': _old_zinc(y)})
    r = np.random.default_rng(len(says))
    for x in (9, 39):
        s.cyl('y', (x, 9.4), 1.5, 0, 46.4, 'zinc', sides=8, on=lambda p: (rust(p, np.maximum(step(p.y, p.h - 14, p.h) * .9, step(p.y, 4, 0) * .5), 'pole', .5), p.lift((p.cloud(7, 's', octaves=2) - .5) * .05)), name='pole')
        for y in (26.2, 40.6): s.box((x - 2.2, y - .6, 7.9), (x + 2.2, y + .8, 11.4), 'rust_old', detail=.5)
        foot(s, x, 9.4, 7.0, 3.0); s.cyl('y', (x, 9.4), 1.7, 46.4, 48.0, 'drifted', sides=8, r2=.8, caps=(True, True), on=lying(.62), cap=lying(.76), shade=False)
    # On its upper edge: a long cushion, thickest where the wind came from.
    cut = [x0 - .2, 13.5, 27.0, 38.2, x1 + .2]
    high = (1.5, 2.6, 2.0, 1.1) if says == 'closed' else (1.0, 1.8, 2.7, 1.9)
    for a, b, h in zip(cut, cut[1:], high): cushion(s, (a, y1, 5.4), (b, y1 + h, 7.9), .62)
    return s


@makes('winter_sign')
def winter_sign(k):
    """The first thing of it that one comes to, and the last: a red board that says the road is shut for the winter and the gate closed, and a blue one: the hot springs, straight on, twelve kilometres."""
    k.big('winter_sign', (3, 3, 1), None, states={f'says={v}': _board(v) for v in ('closed', 'route')}, shape=[(1, 21, 5, 47, 47, 8), (7, 0, 7, 11, 47, 12), (37, 0, 7, 41, 47, 12)])
