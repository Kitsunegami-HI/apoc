"""apoc-gear's chest rigs (decision 80): 16x16 icons and 2x fine 3D models on 128x128 sheets, and the ghosts its empty
slots show.

Each rig is built twice, for two fits: snug over the bare body (its harness one unit out from the skin, clear of the
jacket layer) and over body armour (out past the deepest of apoc-guns' vests: plates at 7 units, the 6B43's belly pad at
8). The client draws the one that fits what is worn on the chest. Units as in ``armour``: 1 = half a vanilla pixel; the
body runs 8 either side, 24 down from the neck, 4 to the front and back.
"""
from __future__ import annotations

from . import palette as P
from .armour import COYOTE, KHAKI, MODEL_SIZE, _java_body, fabric, legend, metal_trim
from .icons import art, write_items
from .partmodel import FACES, Model, Part, Texel
from .px import Canvas, Colour

# The harness: z of its inner face, half its width round the waist, where the straps cross the shoulder. A cube must
# be whole texels wide and deep, so these are whole or half units.
BARE = {'z': 5, 'half': 9, 'top': 0.6}
OVER = {'z': 9, 'half': 10.5, 'top': 2.2}
FITS = {'': BARE, '_over': OVER}

STRAP = P.CHARCOAL
NO_SOUTH = tuple(f for f in FACES if f != 'SOUTH')
NO_DOWN = tuple(f for f in FACES if f != 'DOWN')
NO_SIDES = tuple(f for f in FACES if f not in ('WEST', 'EAST'))
NO_EAST = tuple(f for f in FACES if f != 'EAST')


# --- Icons (16x16) ----------------------------------------------------------------------------------------------------

def type56_rig() -> Canvas:
    return art("""
................
...ss......ss...
...ss......ss...
...ss......ss...
..bbbbbbbbbbbb..
..bccccccccccb..
.bbdddbdddbdddbb
.bbeeebeeebeeebb
.bbeeebeeebeeebb
.bbeeebeeebeeebb
..bbbbbbbbbbbb..
.ssssssssssssss.
................
................
................
................
""", legend(KHAKI, s=STRAP[2]))


def d3crm_rig() -> Canvas:
    return art("""
................
...ss......ss...
...ss......ss...
..mm.mm..mm.mm..
.bddbddbbddbddb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.beebeebbeebeeb.
.bccccccccccccb.
ssssssssssssssss
.dd..........dd.
.dd..........dd.
................
................
................
""", legend(COYOTE, s=STRAP[2], m=P.IRON[2]))


ICONS = (type56_rig, d3crm_rig)


def _slot(rows: str) -> Canvas:
    """An empty slot's ghost: grey, half seen, as vanilla's are."""
    ghost: Colour = (139, 139, 139, 150)
    return art(rows, {'#': ghost}, outlined=False)


SLOT_ICONS = {
    'eyes': _slot("""
................
................
................
................
................
.##############.
.#####....#####.
###..##..##..###
###..######..###
.#####....#####.
.###........###.
................
................
................
................
................
"""),
    'face': _slot("""
................
................
................
................
................
#..............#
.##..........##.
...##########...
..############..
..####....####..
..############..
...##########...
....###..###....
.....######.....
................
................
"""),
    'rig': _slot("""
................
...##......##...
...##......##...
...##......##...
..############..
..#.##.##.##.#..
..############..
..############..
..############..
..############..
################
................
................
................
................
................
"""),
    'backpack': _slot("""
................
.....######.....
....##....##....
...##########...
...##########...
..############..
..##.######.##..
..##.#....#.##..
..##.######.##..
..############..
..############..
..############..
...##########...
................
................
................
"""),
}


# --- 3D models --------------------------------------------------------------------------------------------------------

def _harness(m: Model, body: Part, fit: dict, strap, *, strap_x: tuple[float, float], panel_top: float,
             belt: tuple[float, float], back_bottom: float) -> None:
    """Shoulder straps up the chest, over the shoulders and down the back, and a belt round the waist: its front inside
    the chest panel, its back half a unit out past the straps'."""
    z, half, top = fit['z'], fit['half'], fit['top']
    x0, x1 = strap_x
    m.box(body, (x0, x1), (panel_top, top), (-z - 1, -z), strap, faces=NO_DOWN, both=True)
    m.box(body, (x0, x1), (top, top + 1), (-z, z), strap, both=True)
    m.box(body, (x0, x1), (back_bottom, top), (z, z + 1), strap, both=True)
    m.box(body, (-half, half), belt, (-z - 0.5, z + 1.5), strap)


def _type56(fit: dict) -> Model:
    """A cheap canvas rig: a chest panel, three tall magazine pouches, two small ones, cotton straps tied round."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    canvas = fabric(KHAKI, 't56', 3)

    def pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j < 2:
            return KHAKI[2]
        if tx.face == 'NORTH' and tx.j == 2:
            return KHAKI[1]
        return fabric(KHAKI, 't56_p', 4)(tx)

    m.box(body, (-7, 7), (-16, -5), (-z - 1, -z), canvas)
    for x0 in (-4.75, -1.5, 1.75):
        m.box(body, (x0, x0 + 3), (-15, -6), (-z - 4, -z - 1), pouch, faces=NO_SOUTH)
    m.box(body, (5, 7), (-14, -8.5), (-z - 3, -z - 1), pouch, faces=NO_SOUTH, both=True)
    _harness(m, body, fit, fabric(KHAKI, 't56_s', 2), strap_x=(4, 6), panel_top=-5, belt=(-17, -15), back_bottom=-16)
    return m


def _d3crm(fit: dict) -> Model:
    """A modern modular rig: MOLLE chest panel, four rifle magazines standing in open pouches, padded H-harness,
    a wide belt round to the back with a pistol magazine pouch either side."""
    m = Model()
    body = m.group('body_shell')
    z, half = fit['z'], fit['half']
    panel = fabric(COYOTE, 'd3', 3, molle=True)

    def pouch(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j == 0:
            return COYOTE[1]
        return fabric(COYOTE, 'd3_p', 4, velcro=None)(tx)

    m.box(body, (-7.5, 7.5), (-14, -4.5), (-z - 1, -z), panel)
    width, gap = 3, 0.5
    left = -(4 * width + 3 * gap) / 2
    for i in range(4):
        x0 = left + i * (width + gap)
        m.box(body, (x0, x0 + width), (-13.5, -7), (-z - 4, -z - 1), pouch, faces=NO_SOUTH)
        m.box(body, (x0 + 0.5, x0 + width - 0.5), (-7, -5.5), (-z - 3.5, -z - 1.5), metal_trim(P.IRON, 2), faces=NO_DOWN)
    _harness(m, body, fit, fabric(STRAP, 'd3_s', 3), strap_x=(3.5, 6.5), panel_top=-4.5, belt=(-13, -11.5), back_bottom=-12)
    m.box(body, (-3.5, 3.5), (-6, -4.5), (z, z + 1), fabric(STRAP, 'd3_x', 3), faces=NO_SIDES)
    m.box(body, (-half - 1, -half), (-15.5, -11.5), (-3, 0), fabric(COYOTE, 'd3_pm', 4), faces=NO_EAST, both=True)
    return m


RIGS = {'type56_rig': _type56, 'd3crm_rig': _d3crm}


def models() -> dict[str, Model]:
    """Every rig in each fit, by layer name: ``<rig>`` bare, ``<rig>_over`` over body armour."""
    return {name + suffix: build(fit) for name, build in RIGS.items() for suffix, fit in FITS.items()}


# --- Java -------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.gear.client;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * Generated by {@code tools/art/apoc_art/gear.py}: the chest rigs, 2x fine, each in two fits: {@code <rig>} over the
 * bare body, {@code <rig>_over} over body armour. Their cubes hang on the body's {@code shell} child, drawn at half scale.
 */
public final class GearModels {
    /** Every layer, by name. */
    public static final Set<String> LAYERS = Set.of(@NAMES@);
    public static final int SIZE = @SIZE@;

    private GearModels() {}

    public static LayerDefinition createLayer(String name) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        switch (name) {
@CASES@
            default -> throw new IllegalArgumentException("Unknown rig model: " + name);
        }
        return LayerDefinition.create(mesh, SIZE, SIZE);
    }

@BUILDERS@
}
'''


def generate_java(built: dict[str, Model]) -> str:
    names = ', '.join(f'"{name}"' for name in built)
    cases = '\n'.join(f'            case "{name}" -> build_{name}(body);' for name in built)
    builders = []
    for name, m in built.items():
        lines = '\n'.join('        ' + line for line in _java_body(m))
        builders.append(f'    private static void build_{name}(PartDefinition body) {{\n{lines}\n    }}')
    return (JAVA.replace('@NAMES@', names).replace('@CASES@', cases).replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def export(root) -> list:
    from .export import assets
    a = assets(root, 'gear', 'apoc_gear')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    for name, icon in SLOT_ICONS.items():
        out.append(icon.save(a / 'textures/item/slot' / f'{name}.png'))
    built = models()
    for name, m in built.items():
        tex, _ = m.paint(MODEL_SIZE)
        out.append(tex.save(a / 'textures/models/gear' / f'{name}.png'))
    java = root / 'apoc-gear/src/main/java/dev/apoc/gear/client/GearModels.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    java.write_text(generate_java(built), encoding='utf-8', newline='\n')
    out.append(java)
    return out
