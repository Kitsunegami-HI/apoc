"""apoc-raid's ark supply pod (design doc: apoc-raid, supply drops), an entity, and the icons of the ark's three supply
flares.

The ark's things are clean and cared for beside those of the wastes (pod.py): an eight-sided can of pale plates with
copper ribs on four legs, four rockets under it, black where they burnt it, a cap hinged at the back. Round it goes a
band painted in greys, which the game tints in its kit's colour. Everything is in "up" space (see partmodel).
"""
from __future__ import annotations

import math

from . import palette as P
from .icons import art, write_items
from .palette import Ramp, ramp
from .partmodel import TOP, Model, Texel, Vec
from .px import Canvas, Colour, h01
from .supply import model_class

SIZE = 128
FLARES: dict[str, Ramp] = {
    'green': ramp('flare_green', '#17401f', '#26662f', '#3fa34d', '#74cb7f', '#b6ecbc', '#eefff0'),
    'blue': ramp('flare_blue', '#162c52', '#25508c', '#3a78c9', '#6ba4ea', '#acd0fb', '#eef6ff'),
    'gold': ramp('flare_gold', '#5a3c0c', '#966818', '#e0a92e', '#f3c95c', '#fde59c', '#fffbe6'),
}

FLOOR, RIM, CAP = 5, 18, 23
"""How high the can begins and ends, and its cap ends."""


def octagon(half: float, cut: float) -> list[tuple[float, float]]:
    """Its corners (x, z), from the front face's left one round."""
    s = half - cut
    return [(-s, -half), (s, -half), (half, -s), (half, s), (s, half), (-s, half), (-half, s), (-half, -s)]


# --- Surfaces ----------------------------------------------------------------------------------------------------------

def hull(tx: Texel) -> Colour:
    """Pale plates, a seam across, rivets along the edges, soot from the rockets low down."""
    k = 5 - (h01('hull', tx.i // 3, tx.j // 2) > 0.82)
    if tx.j == tx.h - 6:
        return P.CALCITE[2]
    if tx.j == tx.h - 7:
        k = 6
    if tx.i in (2, tx.w - 3) and tx.j % 4 == 2:
        return P.CALCITE[2]
    soot = (tx.up - FLOOR) / 6 + 0.5 * h01('soot', tx.i, tx.j // 2)
    if soot < 0.45:
        return P.CHARCOAL[4]
    if soot < 0.8:
        return P.CALCITE[2 if h01('soot2', tx.i, tx.j) > 0.4 else 1]
    return P.CALCITE[max(0, min(6, k))]


def front(tx: Texel) -> Colour:
    """The same with the lock of the cap: a lens of amethyst in a copper ring."""
    r = math.hypot(tx.x, tx.up - 10.2)
    if r < 1.1:
        return P.AMETHYST[6]
    if r < 2.0:
        return P.AMETHYST[4]
    if r < 3.1:
        return P.COPPER[5 if tx.x + 10.2 - tx.up < 0 else 3]
    return hull(tx)


def inside(tx: Texel) -> Colour:
    return P.CHARCOAL[2 + (tx.j % 4 == 0) + (h01('in', tx.i, tx.j) > 0.8)]


def belly(tx: Texel) -> Colour:
    return P.CHARCOAL[2 + (h01('belly', tx.i, tx.j) > 0.6) + (tx.j == 0)]


def rib(tx: Texel) -> Colour:
    if tx.up < FLOOR + 2.5:
        return P.COPPER[1 + (h01('rib', tx.i, tx.j) > 0.5)]
    return P.COPPER[4 + (tx.i == 0) - (tx.j % 5 == 0)]


def rim(tx: Texel) -> Colour:
    return P.COPPER[5 if tx.face == TOP or tx.j == 0 else 3]


def cap(tx: Texel) -> Colour:
    k = 5 + (tx.j == 0) - (h01('cap', tx.i // 2, tx.j // 2) > 0.8)
    return P.CALCITE[max(3, min(6, k))]


def plate_top(tx: Texel) -> Colour:
    r = max(abs(tx.x), abs(tx.z))
    return P.CALCITE[6 if r < 3.5 else 5] if r < 5 else P.COPPER[4]


def band(tx: Texel) -> Colour:
    """In greys: it is tinted."""
    k = 6 - (tx.j == tx.h - 1) - (h01('band', tx.i, tx.j) > 0.85)
    return P.CALCITE[k]


def leg(tx: Texel) -> Colour:
    return P.IRON[4 + (tx.i == 0) - (tx.j % 6 == 3)]


def foot(tx: Texel) -> Colour:
    return P.IRON[5 if tx.face == TOP else 3]


def nozzle(tx: Texel) -> Colour:
    if tx.face not in (TOP,) and tx.j >= tx.h - 1:
        return P.CHARCOAL[1]
    return P.IRON[3 + (tx.i % 3 == 0)]


def packed(ramp_: Ramp, seed: str):
    def paint(tx: Texel) -> Colour:
        edge = tx.i in (0, tx.w - 1) or tx.j in (0, tx.h - 1)
        return ramp_[3 if edge else 4 + (h01(seed, tx.i, tx.j) > 0.8)]
    return paint


def medicine(tx: Texel) -> Colour:
    if tx.face == TOP:
        x, y = abs(tx.i + 0.5 - tx.w / 2), abs(tx.j + 0.5 - tx.h / 2)
        if min(x, y) < 1 and max(x, y) < 2.6:
            return P.VERDIGRIS[4]
    return P.CALCITE[5 if tx.face == TOP else 4]


# --- Shapes ------------------------------------------------------------------------------------------------------------

def build() -> Model:
    m = Model()
    pod = m.group('pod')
    wall, low = octagon(11, 4), octagon(8, 3)
    for k in range(8):
        (ax, az), (bx, bz) = wall[k], wall[(k + 1) % 8]
        side = [(ax, FLOOR, az), (bx, FLOOR, bz), (bx, RIM, bz), (ax, RIM, az)]
        m.plate(pod, side, (0, 12, 0), front if k == 0 else hull, grow=0.1)
        # Its inside is a sheet of its own, a little behind the inner sides of the rim's bars and not in one plane with them.
        m.plate(pod, side, (0, 12, 0), None, inside, grow=0.1, proud=0.3)
        (cx, cz), (dx, dz) = low[k], low[(k + 1) % 8]
        m.plate(pod, [(ax, FLOOR, az), (bx, FLOOR, bz), (dx, 2, dz), (cx, 2, cz)], (0, 12, 0), belly, grow=0.3)
        m.beam(pod, (ax, FLOOR - 0.5, az), (ax, RIM, az), 2, 2, rib, towards=(ax, 0, az), share='rib')
        h = RIM - 0.5 + 0.3 * (k % 2)              # every other bar a little higher, for they cross at the corners
        m.beam(pod, (ax, h, az), (bx, h, bz), 2, 2, rim, share='rim' if k % 2 else 'rim_flat')
    m.plate(pod, [(x, 2, z) for x, z in low], (0, 12, 0), belly, grow=0.3)
    m.plate(pod, [(x, 9, z) for x, z in wall], (0, 0, 0), inside, grow=0)
    # What is seen of its load with the cap up: ammunition, a case of medicine, rations.
    m.box(pod, (-9, 0), (9, 15), (-7, 1), packed(P.OLIVE, 'ammo'), faces=(TOP, 'NORTH', 'EAST', 'SOUTH', 'WEST'))
    m.box(pod, (1, 9), (9, 14), (-7, 0), medicine, faces=(TOP, 'NORTH', 'EAST', 'SOUTH', 'WEST'))
    m.box(pod, (-6, 7), (9, 13), (2, 9), packed(P.WORK, 'food'), faces=(TOP, 'NORTH', 'EAST', 'SOUTH', 'WEST'))
    for x in (-1, 1):
        for z in (-1, 1):
            m.beam(pod, (x * 7.5, 5.5, z * 7.5), (x * 11.5, 1, z * 11.5), 2, 2, leg, towards=(x, 0, z), share='leg')
            m.box(pod, (x * 11.5 - 2, x * 11.5 + 2), (0, 1), (z * 11.5 - 2, z * 11.5 + 2), foot, share='foot')
            m.box(pod, (x * 5 - 1.5, x * 5 + 1.5), (0.5, 3), (z * 5 - 1.5, z * 5 + 1.5), nozzle, share='nozzle')
    ring = m.group('band')
    out = octagon(11.6, 4.25)
    for k in range(8):
        (ax, az), (bx, bz) = out[k], out[(k + 1) % 8]
        m.plate(ring, [(ax, 13.5, az), (bx, 13.5, bz), (bx, 16.5, bz), (ax, 16.5, az)], (0, 15, 0), band, grow=0.05)
    top = m.group('lid', (0, RIM, 11))
    wide, small = octagon(12.4, 4.55), octagon(6.5, 2.5)
    for k in range(8):
        (ax, az), (bx, bz) = wide[k], wide[(k + 1) % 8]
        (cx, cz), (dx, dz) = small[k], small[(k + 1) % 8]
        m.plate(top, [(ax, RIM + 0.7, az), (bx, RIM + 0.7, bz), (dx, CAP, dz), (cx, CAP, cz)], (0, 10, 0), cap, inside, grow=0.5)
    m.plate(top, [(x, CAP, z) for x, z in small], (0, 10, 0), plate_top, inside, grow=0.2)
    m.box(top, (-1.5, 1.5), (CAP, CAP + 2), (-1.5, 1.5), lambda t: P.AMETHYST[6 if t.face == TOP else 4 + (t.j == 0)])
    m.beam(top, (4.5, CAP, 4.5), (4.5, CAP + 8, 4.5), 1, 1, leg, share='mast')
    return m


# --- The flares' icons -------------------------------------------------------------------------------------------------

def flare(colour: Ramp) -> Canvas:
    """The ark's make: a pale tube in copper fittings, its colour on the cap and in the spark."""
    c, w, k = colour, P.CALCITE, P.COPPER
    return art("""
.....g..e.......
.......eYe.g....
....e.eYXYe.....
.......eYe......
......eGe.......
.....ggGhh......
.....gGghd......
.....KKkkj......
.....WWwwv......
.....WWwwv......
.....gGghd......
.....gGghd......
.....WWwwv......
.....WWwwv......
.....KKkkj......
......kkj.......
""", {'g': c[2], 'G': c[3], 'h': c[1], 'd': c[0], 'e': c[3], 'Y': c[4], 'X': c[5],
      'w': w[4], 'W': w[6], 'v': w[2], 'k': k[3], 'K': k[5], 'j': k[2]})


def export(root) -> list:
    from .export import assets
    m = build()
    texture, _ = m.paint(SIZE)
    out = assets(root, 'raid', 'apoc_raid')
    java = model_class(root, 'SupplyPodModel', m, SIZE, '''The ark's supply pod. Written by tools/art (supply_pod.py): change that, not this.
 *
 * <p>As {@link SupplyCrateModel} is: {@code pod}; {@code band}, painted in greys, to be tinted; {@code lid}, hinged at the
 * back ({@code xRot}).''')
    return [texture.save(out / 'textures/entity/supply_pod.png'), java,
            *write_items(out, [(f'supply_flare_{name}', lambda c=c: flare(c)) for name, c in FLARES.items()])]
