"""apoc-raid's supply drops (design doc: apoc-raid, supply drops): the survivors' crate, an entity, with its parachute in
the air and on the ground, and the survivors' flare's icon.

What people of the wastes nail together: a crate of odd boards with a loose lid, two webbing straps, their mark (a house)
daubed on in white; its parachute sewn from two kinds of cloth and patched. Everything is in "up" space (see partmodel).
"""
from __future__ import annotations

import math

from . import palette as P
from .icons import RED, art, write_items
from .palette import ramp
from .partmodel import TOP, Model, Part, Texel, Vec
from .px import Canvas, Colour, h01

SIZE = 512
CHUTE = ramp('chute', '#4f2011', '#733118', '#99441f', '#bb5a2a', '#d67840', '#e89c66')
SPARK = ramp('spark', '#8a3a10', '#cf6a1c', '#f0a030', '#ffd060', '#fff2c0')

HOUSE = ('....#....',
         '...###...',
         '..##.##..',
         '.##...##.',
         '##.....##',
         '.#.....#.',
         '.#..##.#.',
         '.#..##.#.',
         '.#..##.#.')
"""The survivors' mark, as daubed."""


# --- Surfaces ----------------------------------------------------------------------------------------------------------

def wood(across: float, along: float, seed: str, board: float = 4.0, dark: int = 0) -> Colour:
    """Boards laid side by side, each of its own wood, a gap between."""
    b = math.floor(across / board)
    if across % board < 1:
        return P.WOOD[1]
    kind = h01(seed, 'kind', b)
    boards = P.WORK if kind < 0.6 else P.WOOD if kind < 0.85 else P.ASH_WARM
    k = 4 + (h01(seed, 'tone', b) > 0.55) - dark
    grain = h01(seed, b, math.floor(along / 5), math.floor(across))
    k += (grain > 0.88) - (grain < 0.2)
    return boards[max(1, min(6, k))]


def marked(u: float, v: float, under: Colour) -> Colour:
    """The mark about (0, 0), over {@code under}: paint that has worn off here and there."""
    i, j = math.floor(u + 4.5), math.floor(v + 4.5)
    if 0 <= i < 9 and 0 <= j < 9 and HOUSE[j][i] == '#' and h01('paint', i, j) > 0.1:
        return P.CALCITE[5 if h01('daub', i, j) > 0.35 else 4]
    return under


def side(tx: Texel) -> Colour:
    along = tx.z if tx.face in ('WEST', 'EAST') else tx.x
    c = wood(tx.up - 4, along + 40, tx.face, 13 / 3)
    ends = abs(along) > (7 if tx.face in ('WEST', 'EAST') else 9)
    if ends and (tx.up - 4) % (13 / 3) > 2 and (tx.up - 4) % (13 / 3) < 3 and math.floor(abs(along)) in (8, 10):
        return P.IRON[5]                                  # nails
    if tx.face == 'NORTH':
        c = marked(tx.x, 10.5 - tx.up, c)
    return c


def inside(tx: Texel) -> Colour:
    along = tx.z if tx.face in ('WEST', 'EAST') else tx.x
    return wood(tx.up - 4, along + 40, 'in', 13 / 3, dark=2)


def floor(tx: Texel) -> Colour:
    return wood(tx.x + 40, tx.z + 40, 'floor', 4, dark=2)


def post(tx: Texel) -> Colour:
    if tx.face in ('DOWN', 'UP'):
        return P.WOOD[4]
    if tx.j % 6 == 2 and tx.i == 1:
        return P.IRON[5]
    return P.WOOD[4 - (tx.i == tx.w - 1) + (h01('post', tx.i, tx.j // 3) > 0.8)]


def skid(tx: Texel) -> Colour:
    return P.WOOD[2 + (h01('skid', tx.i // 3, tx.j) > 0.6)]


def lid(tx: Texel) -> Colour:
    c = wood(tx.z + 40.5, tx.x + 40, 'lid', 5.25)
    if tx.face == TOP:
        return marked(tx.x, -tx.z, c)
    if tx.face == 'UP':
        return wood(tx.z + 40.5, tx.x + 40, 'under', 5.25, dark=2)
    return P.WOOD[4 - (tx.j == tx.h - 1)]


def batten(tx: Texel) -> Colour:
    return P.WOOD[5 if tx.face == TOP else 3]


def webbing(tx: Texel) -> Colour:
    k = (tx.i if tx.w < tx.h else tx.j)
    n = (tx.j if tx.w < tx.h else tx.i)
    return P.OLIVE[4 - (k % 2) + (n % 4 == 0)]


def buckle(tx: Texel) -> Colour:
    return P.IRON[5 if tx.i == 0 or tx.j == 0 else 3]


def ring(tx: Texel) -> Colour:
    return P.IRON[5 if tx.face == TOP else 4]


def cloth(kind: int, seed: str):
    """One gore's cloth: rust-orange or off-white, weathered, patched, darker along its seams."""
    ramp_ = CHUTE if kind % 2 == 0 else P.LINEN

    def paint(tx: Texel) -> Colour:
        k = 3 if ramp_ is CHUTE else 4
        turn = math.degrees(math.atan2(tx.x, -tx.z)) % 30
        out = math.hypot(tx.x, tx.z)
        edge = min(turn, 30 - turn) / 180 * math.pi * max(out, 1)
        if edge < 1.2:
            return ramp_[k - 2]
        a, b = math.floor(tx.i / 9), math.floor(tx.j / 9)
        if h01(seed, 'patch', a, b) > 0.93 and tx.i % 9 not in (0, 8) and tx.j % 9 not in (0, 8):
            other = P.LINEN if ramp_ is CHUTE else CHUTE
            return other[3 if (tx.i % 9 in (1, 7) or tx.j % 9 in (1, 7)) else 4]
        fold = h01(seed, 'fold', math.floor(turn / 4))
        k += (fold > 0.7) - (fold < 0.25)
        k -= h01(seed, tx.i // 2, tx.j // 3) < 0.12
        return ramp_[max(0, min(len(ramp_) - 1, k))]
    return paint


def heaped(seed: str, kind: int):
    """The same cloth fallen in a heap."""
    ramp_ = CHUTE if kind % 2 == 0 else P.LINEN

    def paint(tx: Texel) -> Colour:
        k = 3 if ramp_ is CHUTE else 4
        # Folds run out from the middle, alike on neighbouring pieces.
        turn = math.atan2(tx.z - 3, tx.x - 30)
        fold = math.sin(turn * 11 + h01(seed) * 0.8) + 0.5 * math.sin(math.hypot(tx.x - 30, tx.z - 3) * 0.5)
        k += (fold > 0.7) - (fold < -0.6) - (fold < -1.3)
        return ramp_[max(0, min(len(ramp_) - 1, k))]
    return paint


def cord(tx: Texel) -> Colour:
    return P.LINEN[3 if tx.j % 3 else 2]


# --- Shapes ------------------------------------------------------------------------------------------------------------

LID = 17
RIM, RISE, RADIUS = 98, 30, 46
"""The canopy: how high its rim is, how much higher its top, and how wide it is, half across."""


def crate(m: Model) -> None:
    body = m.group('crate')
    for x in ((-11, -8), (-2, 2), (8, 11)):
        m.box(body, x, (0, 2), (-10, 10), skid, share=f'skid{x[1] - x[0]}')
    m.box(body, (-11, 11), (2, 4), (-9, 9), floor)
    # The end boards run through to the corners, where the posts, a little lower than they, let the lid lie on the boards.
    m.box(body, (-12, 12), (4, LID), (-10, -9), lambda t: side(t) if t.face == 'NORTH' else inside(t), faces=('NORTH', 'SOUTH', TOP))
    m.box(body, (-12, 12), (4, LID), (9, 10), lambda t: side(t) if t.face == 'SOUTH' else inside(t), faces=('NORTH', 'SOUTH', TOP))
    m.box(body, (11, 12), (4, LID), (-9, 9), lambda t: side(t) if t.face == 'EAST' else inside(t), faces=('WEST', 'EAST', TOP))
    m.box(body, (-12, -11), (4, LID), (-9, 9), lambda t: side(t) if t.face == 'WEST' else inside(t), faces=('WEST', 'EAST', TOP))
    for x in (-12.3, 9.3):
        for z in (-10.5, 7.5):
            m.box(body, (x, x + 3), (2, LID - 0.3), (z, z + 3), post, share='post')
    for x in (-7, 5):
        m.box(body, (x, x + 2), (3, LID), (-10.6, -9.6), webbing, faces=('WEST', 'NORTH', 'EAST'), share='strap')
        m.box(body, (x, x + 2), (3, LID), (9.6, 10.6), webbing, faces=('WEST', 'SOUTH', 'EAST'), share='strap_back')
    top = m.group('lid', (0, LID, 10))
    m.box(top, (-12.5, 12.5), (LID, LID + 2), (-10.5, 10.5), lid)
    for x in (-11, 8):
        m.box(top, (x, x + 3), (LID + 2, LID + 3), (-9.5, 9.5), batten, share='batten')
    for x in (-7, 5):
        m.box(top, (x, x + 2), (LID + 1.35, LID + 2.35), (-10.8, 10.2), webbing, faces=(TOP, 'NORTH'), share='strap_top')
        m.box(top, (x - 0.5, x + 2.5), (LID - 1, LID + 1.7), (-11.2, -10.2), buckle, share='buckle')
    for x in (-12, 10):
        for z in (-10, 8):
            m.box(top, (x, x + 2), (LID + 2, LID + 3.5), (z, z + 2), ring, share='ring')


def canopy(theta: float, phi: float) -> Vec:
    r = RADIUS * math.sin(math.radians(theta))
    return r * math.sin(math.radians(phi)), RIM + RISE * math.cos(math.radians(theta)), -r * math.cos(math.radians(phi))


def parachute(m: Model) -> None:
    part = m.group('parachute', (0, LID + 3, 0))
    rings = (11, 38, 65, 90)
    for k in range(6):
        for row, (a, b) in enumerate(zip(rings, rings[1:])):
            pts = [canopy(a, 30 * k), canopy(a, 30 * k + 30), canopy(b, 30 * k + 30), canopy(b, 30 * k)]
            # Each overlaps the next along the seam: every other gore lies on top there.
            m.plate(part, pts, (0, RIM - 30, 0), cloth(k, f'gore{k}{row}'), grow=0.9, both=True, proud=0.9 * (k % 2))
    knot = LID + 26
    for k in range(6):
        x, h, z = canopy(90, 30 * k + 15)
        m.beam(part, (1.5, knot, 0), (x, h, z), 1, 1, cord, share='line', both=True)
    for z in (-9, 9):
        m.beam(part, (11, LID + 3, z), (1.5, knot, 0), 1, 1, cord, share='riser', both=True)


def heap(m: Model) -> None:
    """The parachute on the ground beside the crate."""
    part = m.group('cloth')
    middle = (30.0, 9.0, 3.0)
    around = 8

    def at(ring: int, k: int) -> Vec:
        k %= around
        turn = math.tau * (k + 0.5 * (ring == 2)) / around
        r = (12 if ring == 1 else 23) * (0.8 + 0.4 * h01('heap', ring, k))
        h = 3.0 + 5.5 * h01('high', k) if ring == 1 else 0.15
        return middle[0] + r * math.cos(turn), h, middle[2] + r * math.sin(turn)
    below = (middle[0], -40, middle[2])
    # Neighbours cross at small angles along their seams: each lies a little higher or lower than those beside it, and
    # reaches far enough under or over them to leave no slit.
    for k in range(around):
        m.plate(part, [middle, at(1, k), at(1, k + 1)], below, heaped(f'a{k}', k), grow=1, proud=0.35 * (k % 2))
        m.plate(part, [at(1, k), at(2, k), at(1, k + 1)], below, heaped(f'b{k}', k), grow=1, proud=0.65 + 0.25 * (k % 2))
        m.plate(part, [at(2, k), at(2, k + 1), at(1, k + 1)], below, heaped(f'c{k}', k + 1), grow=1)
    for z in (-9, 9):
        m.beam(part, (12, LID - 1, z), (20, 5, z / 3), 1, 1, cord, share='slack')


def build() -> Model:
    m = Model()
    crate(m)
    parachute(m)
    heap(m)
    return m


# --- The flare's icon --------------------------------------------------------------------------------------------------

def survivor_flare() -> Canvas:
    """A home-made one: a pipe bound with tape and wire, a rag for a fuse, the house scratched on."""
    r, o, k, w, y = RED, P.OLIVE, P.IRON, P.CALCITE, SPARK
    return art("""
...........y.y..
..........yYXy..
..........ZYYy..
.........tZy....
........tT......
.......KKk......
......RRRkk.....
.....RrRrss.....
....TTTttss.....
...RrwRrss......
..RrwwwRs.......
..RwrRwr........
.TTTtts.........
.KKrrs..........
.KKkk...........
..kk............
""", {'r': r[3], 'R': r[4], 's': r[2], 'w': w[6], 't': o[3], 'T': o[5], 'k': k[2], 'K': k[4], 'y': y[2], 'Y': y[3], 'X': y[4], 'Z': y[1]})


# --- Export ------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.raid.client.supply;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * @DOC@
 */
public final class @CLASS@ {
@SETS@
    private @CLASS@() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
@BODY@
        return LayerDefinition.create(mesh, @SIZE@, @SIZE@);
    }
}
'''


FACE_SETS = {'SIDES': 'Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH', 'FRONT': 'Direction.NORTH', 'BACK': 'Direction.SOUTH'}


def model_class(root, name: str, m: Model, size: int, doc: str):
    """Writes a model's Java class."""
    java = root / f'apoc-raid/src/main/java/dev/apoc/raid/client/supply/{name}.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    body = '\n'.join('        ' + line for line in m.java())
    sets = ''.join(f'    private static final Set<Direction> {k} = EnumSet.of({v});\n' for k, v in FACE_SETS.items() if f', {k})' in body)
    text = JAVA
    for key, value in (('DOC', doc), ('CLASS', name), ('SETS', sets), ('BODY', body), ('SIZE', str(size))):
        text = text.replace(f'@{key}@', value)
    java.write_text(text, encoding='utf-8', newline='\n')
    return java


def export(root) -> list:
    from .export import assets
    m = build()
    texture, _ = m.paint(SIZE)
    out = assets(root, 'raid', 'apoc_raid')
    java = model_class(root, 'SupplyCrateModel', m, SIZE, '''The survivors' supply crate. Written by tools/art (supply.py): change that, not this.
 *
 * <p>As vanilla's entity models are: its front towards -z, the ground at y = 24. {@link SupplyCrateRenderer} moves its
 * parts by name: {@code crate}; {@code lid}, hinged at the back ({@code xRot}); {@code parachute}, held by the lid, in the
 * air; {@code cloth}, the parachute on the ground beside it.''')
    return [texture.save(out / 'textures/entity/supply_crate.png'), java, *write_items(out, [('survivor_flare', survivor_flare)])]
