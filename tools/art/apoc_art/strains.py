"""The special infected (apoc-mobs, M4a): what each kind wears and is made of, and what grows on it.

A kind is a 64x64 body as the common infected have (``infected``), painted in its own skin and clothes, and a growth: a
model of its own over the body (``partmodel``), with the same parts by the same names, so the body's animations carry it.
What it can do shows from afar by colour, in the dark too: amber goes off, green is acid, red is fire, cyan calls others,
magenta strikes with its voice. Violet is the core, which all of them have.

``export`` writes, for every kind in ``SHIPPED``, the body's four sheets (``<id>.png``, ``_glow``, ``_glow_flash``,
``_outer``), the growth's two (``<id>_growth.png``, ``<id>_growth_glow.png``), and the growths' shapes as Java
(``Growths.java``).
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Callable

from . import infected, iso
from . import palette as P
from .infected import Look, whiten
from .palette import Ramp, ramp
from .partmodel import BOTTOM, TOP, Lit, Model, Texel, euler
from .partmodel import Part as Bone
from .px import Canvas, h01, mix
from .skin import BODY, HEAD, LEFT_ARM, RIGHT_ARM, Part

# --- Colours: what each kind has in it ------------------------------------------------------------------------------------

AMBER = ramp('amber', '#4a2606', '#7d430a', '#b86a10', '#e79a1e', '#ffc648', '#ffe58e', '#fff8dc')
ACID = ramp('acid', '#16300c', '#2a5414', '#46821c', '#6bb52a', '#97dd47', '#c6f57e', '#eeffc8')
EMBER = ramp('ember', '#3a0d05', '#6e1b08', '#ac300c', '#e2541a', '#ff8a35', '#ffbf66', '#ffeab8')
VOICE = ramp('voice', '#0c2e3a', '#145060', '#1f7f92', '#35b1c0', '#6fdce0', '#b0f6f2', '#ecfffd')
WRATH = ramp('wrath', '#2e0a2a', '#571049', '#8f1b70', '#cc2f94', '#f15fb4', '#ffa6d6', '#ffe9f5')
CHAR = ramp('char', '#0b0a0a', '#131110', '#1c1918', '#272220', '#332c29', '#403733', '#4e433e', '#5e514a')
YELLOW = ramp('hard_hat', '#3c2a08', '#5f430c', '#8a6413', '#b5861d', '#d3a531', '#e6c057', '#f2d98a')
FIRECOAT = ramp('firecoat', '#13120f', '#1f1d18', '#2e2a22', '#40392d', '#54493a', '#6a5c49', '#83735c')
HELMET = ramp('fire_helmet', '#1e0b08', '#34110c', '#521a12', '#74261a', '#943526', '#ad4b38', '#c46954')


# --- Painters of growths --------------------------------------------------------------------------------------------------

def lump(of: Ramp, base: int, tag: str, vein: Ramp | None = None, veined: float = 0.12, rough: float = 0.35):
    """Something knobbly, lit from above; ``vein`` shows through here and there, glowing."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        if vein and h01(tag, 'vein', t.face, t.i, t.j) < veined and t.face != BOTTOM:
            c = vein[3 + int(h01(tag, 'lit', t.face, t.i, t.j) * 3)]
            return Lit(c, c)
        i = base + (2 if t.face == TOP else -2 if t.face == BOTTOM else 1 if t.j < t.h * 0.3 else -1 if t.j > t.h * 0.75 else 0)
        return of[i + (1 if n > 1 - rough / 2 else -1 if n < rough / 2 else 0)]
    return paint


def gem(of: Ramp, low: int = 2, lit: bool = False):
    """A crystal: facets by side, brighter at its tip. ``lit``: it glows."""
    def paint(t: Texel):
        end = 1 if t.j == 0 else -1 if t.j == t.h - 1 and t.h > 1 else 0
        i = {TOP: low + 3, BOTTOM: low - 1, 'WEST': low + 1 + end, 'EAST': low + end, 'SOUTH': low + end,
             'NORTH': low + 2 + end + (t.i == 0)}[t.face]
        return Lit(of[i], of[i]) if lit else of[i]
    return paint


def sac(skin: Ramp, of: Ramp, tag: str):
    """A sac of skin stretched thin: dull at its edges, what is in it shining through the middle, a bright spot off centre."""
    def paint(t: Texel):
        n, edge = h01(tag, t.face, t.i, t.j), min(t.i, t.j, t.w - 1 - t.i, t.h - 1 - t.j)
        sky = t.face == TOP
        if t.face == BOTTOM:
            return of[1]
        if t.w <= 2 or t.h <= 2:
            c = of[3 + sky + (n > 0.5)]
            return Lit(c, c)
        if edge == 0:
            return mix(skin[3 + sky], of[1], 0.45 + n * 0.4)
        c = of[6] if t.i == 1 + (t.w > 4) and t.j == 1 + (t.h > 4) else of[min(5, 2 + edge + (n > 0.6) + sky)]
        return Lit(c, c)
    return paint


def flat(c, lit: bool = False):
    return lambda t: Lit(c, c) if lit else c


# --- Shapes: written as one faces the kind: x to its left (one's right), y up, z out towards one ------------------------------

class Growth:
    """A growth being put together: the body's bones, and boxes on them."""

    def __init__(self):
        self.model = Model()
        g = self.model.group
        body = g('body', (0, 12, 0))
        self.bones: dict[str, Bone] = {
            'body': body, 'head': g('head', (0, 24, 0), body), 'right_arm': g('right_arm', (-5, 22, 0), body),
            'left_arm': g('left_arm', (5, 22, 0), body), 'right_leg': g('right_leg', (-1.9, 12, 0)), 'left_leg': g('left_leg', (1.9, 12, 0))}

    def bone(self, name: str, on: str, at) -> None:
        """A part of its own on another, about ``at``, for the game to move: a sac that swells, a rank of pipes that lights."""
        self.bones[name] = self.model.group(name, (at[0], at[1], -at[2]), self.bones[on])

    def box(self, on: str, size, at, paint, turns=()) -> None:
        """A box of ``size`` with its least corner ``at``; ``turns``: ('x' or 'z', pivot, degrees), one after another."""
        w, h, d = size
        if not turns:
            self.model.box(self.bones[on], (at[0], at[0] + w), (at[1], at[1] + h), (-at[2] - d, -at[2]), paint)
            return

        def turned(p, vector=False):
            for axis, pivot, deg in turns:
                p = (iso.rot_x if axis == 'x' else iso.rot_z)(p, (0, 0, 0) if vector else pivot, deg)
            return p
        c = turned((at[0] + w / 2, at[1] + h / 2, at[2] + d / 2))
        axes = [turned(v, True) for v in ((1, 0, 0), (0, -1, 0), (0, 0, -1))]
        rot = euler(*((x, -y, -z) for x, y, z in axes))
        self.model.turned(self.bones[on], (c[0], c[1], -c[2]), size, rot, paint)

    def sac(self, on: str, edge: int, at, skin: Ramp = P.ASH, of: Ramp = AMBER) -> None:
        """A sac as wide as it is high and deep, which swells."""
        name = f'sac_{sum(b.startswith("sac_") for b in self.bones) + 1}'
        self.bone(name, on, tuple(v + edge / 2 for v in at))
        self.box(name, (edge,) * 3, at, sac(skin, of, f'{on}{at}'))


# --- Bodies ----------------------------------------------------------------------------------------------------------------

A = infected.LOOKS[0]


def look(skin: Ramp) -> Look:
    return Look('', '', skin, 1, 1)


def recolour(c: Canvas, src: Ramp, dst: Ramp) -> Canvas:
    """Every texel of one ramp in another's shade of the same step."""
    to = {src[i]: dst[i] for i in range(len(src))}
    out = Canvas(c.w, c.h)
    for y in range(c.h):
        for x in range(c.w):
            if c.opaque(x, y):
                out.put(x, y, to.get(c.get(x, y), c.get(x, y)))
    return out


def shine(glow: Canvas, cube, colour: Ramp, spots) -> None:
    """Lit texels on the front of ``cube``: (x, y, step of the ramp)."""
    p = Part(glow, cube)
    for x, y, i in spots:
        p.front(x, y, colour[i])


@dataclass(frozen=True)
class Kind:
    id: str
    draw: Callable[[], tuple[Canvas, Canvas, Growth]]      # the body, its glow, what grows on it
    size: int = 64                                         # the growth's sheet


# --- Those that go off: amber -------------------------------------------------------------------------------------------------

def lunger():
    """Thin and fast, in a courier's hoodie; sacs on its chest, its back and one shoulder."""
    glow = infected.glow(A)
    shine(glow, BODY, AMBER, [(1, 3, 3), (2, 5, 3), (6, 4, 3), (5, 8, 3), (2, 9, 3), (6, 9, 3), (1, 7, 3)])
    for arm in (RIGHT_ARM, LEFT_ARM):
        shine(glow, arm, AMBER, [(1 + y % 2, y, 2) for y in (6, 7, 8, 9)])
    g = Growth()
    g.sac('body', 4, (-3.6, 14, 1.4))
    g.sac('body', 4, (0.4, 16.4, 1.4))
    g.sac('body', 3, (-1.6, 19.4, 1.6))
    g.sac('body', 5, (-3, 17, -4.4))
    g.sac('body', 4, (1, 14.4, -4))
    g.sac('body', 3, (1.4, 20.2, -4))
    g.sac('right_arm', 3, (-9, 19.6, -1.5))
    return infected.runner(look(P.ASH)), glow, g


def bloater():
    """A belly like a barrel, a great sac in the middle of it."""
    g = Growth()
    g.bone('swell', 'body', (0, 16, 2))
    g.box('swell', (14, 12, 12), (-7, 10.5, -4), lump(P.ASH_WARM, 4, 'belly', AMBER, 0.10))
    g.box('body', (10, 4, 9), (-5, 21.5, -3.5), lump(P.LINEN, 3, 'chest', AMBER, 0.05))
    g.box('swell', (8, 7, 1), (-4, 12.5, 7.4), sac(P.ASH_WARM, AMBER, 'navel'))
    for edge, at in ((3, (-6.6, 18.4, 5.7)), (3, (4.4, 19, 5.7)), (3, (6.2, 13, 1)), (3, (-8.6, 13, -1))):
        g.sac('body', edge, at, P.ASH_WARM)
    return recolour(infected.shambler(look(P.ASH_WARM)), P.WORK, P.LINEN), infected.glow(A), g


def festerer():
    """Bent under a hump of sacs, which hardly show from in front."""
    g = Growth()
    g.box('body', (9, 10, 6), (-4.5, 14.5, -7.6), lump(P.ASH, 3, 'hump', AMBER, 0.10))
    for edge, at in ((6, (-4.6, 22.4, -7)), (4, (1.4, 21, -8.4)), (4, (-2, 15, -9.4)), (3, (2.6, 15.6, -8.6)), (3, (-5.4, 18, -7))):
        g.sac('body', edge, at)
    g.sac('head', 3, (0.6, 30, -5.6))
    return recolour(infected.shambler(look(P.ASH)), P.WORK, P.TEAL), infected.glow(A), g


KINDS = (Kind('lunger', lunger), Kind('bloater', bloater, 128), Kind('festerer', festerer))
SHIPPED = tuple(k.id for k in KINDS)


# --- Into the mod ----------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.mobs.client;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * What grows on the special infected, over the body ({@link InfectedModel}), whose parts it names so that they carry it
 * ({@link GrowthLayer}). Written by tools/art (strains.py): change that, not this.
 */
public final class Growths {
    /** The growths by entity type (this mod's). */
    public static final Map<String, Supplier<LayerDefinition>> ALL = Map.ofEntries(
@ENTRIES@);

    private Growths() {}
@METHODS@}
'''


def java(built: dict[str, tuple[Growth, int]]) -> str:
    entries = ',\n'.join(f'            Map.entry("{n}", Growths::{n})' for n in built)
    methods = ''
    for name, (growth, size) in built.items():
        body = '\n'.join('        ' + line for line in growth.model.java())
        methods += (f'\n    private static LayerDefinition {name}() {{\n        MeshDefinition mesh = new MeshDefinition();\n'
                    f'        PartDefinition root = mesh.getRoot();\n{body}\n        return LayerDefinition.create(mesh, {size}, {size});\n    }}\n')
    return JAVA.replace('@ENTRIES@', entries).replace('@METHODS@', methods)


def export(root) -> list:
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/infected'
    files, built = [], {}
    for kind in KINDS:
        if kind.id not in SHIPPED:
            continue
        body, glow, growth = kind.draw()
        sheet, lit = growth.model.paint(kind.size)
        built[kind.id] = growth, kind.size
        files += [c.save(out / f'{kind.id}{suffix}.png') for suffix, c in
                  (('', body), ('_glow', glow), ('_glow_flash', whiten(glow)), ('_outer', Canvas(64, 64)), ('_growth', sheet), ('_growth_glow', lit))]
    path = root / 'apoc-mobs/src/main/java/dev/apoc/mobs/client/Growths.java'
    path.write_text(java(built), encoding='utf-8', newline='\n')
    return [*files, path]
