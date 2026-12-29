"""apoc-gear's worn gear (decision 80): chest rigs and backpacks, masks and goggles; 16x16 icons and 2x fine 3D models on
128x128 sheets, and the ghosts its empty slots show. A piece may come in patterns: the same model, another sheet and icon
(``PATTERNS``); the mod reads which there are from ``assets/apoc_gear/patterns/<item>.json``, written here.

Each chest rig and backpack is built in four snug fits from parameterised builders: ``<item>`` over the bare body
(clearing the outer jacket layer), ``<item>_over`` snug over vanilla chestplates and light/medium vests,
``<item>_heavy`` over heavy ballistic plate armours (6B45, IOTV, 6B43), and ``<item>_bulky`` over ghillie jackets and
bulky camouflage coats. Units as in ``armour``: 1 = half a vanilla pixel; ``Cube.net`` requires integer X widths and
Z depths.
"""
from __future__ import annotations

from functools import partial

from . import carriers, facewear, palette as P
from .armour import MODEL_SIZE, _java_body
from .icons import art, write_items
from .partmodel import Model
from .px import Canvas, Colour

RIGS = {name: partial(carriers.rig, name) for name in carriers.RIGS}
PACKS = {name: partial(carriers.pack, name) for name in carriers.PACKS}
FITS = carriers.FITS
HEADS = facewear.HEADS
PATTERNS = {**carriers.PATTERNS, **facewear.PATTERNS}


def _filter() -> Canvas:
    """A screw-on filter canister: olive, two ribs round it, a threaded neck on top."""
    o, i = P.OLIVE, P.IRON
    return art("""
................
................
......hIIh......
......iIIi......
....bbbbbbbb....
...bLjjjjjJkb...
...bLjjjjjJkb...
...bkkkkkkkkb...
...bLjjjjjJkb...
...bLjjjjjJkb...
...bLjjjjjJkb...
...bkkkkkkkkb...
...bLjjjjjJkb...
....bbbbbbbb....
................
................
""", {'b': o[1], 'L': o[6], 'j': o[5], 'J': o[4], 'k': o[2], 'i': i[3], 'I': i[5], 'h': i[2]})


def _icons():
    for item in RIGS | PACKS | HEADS:
        for pattern in ('', *PATTERNS.get(item, ())):
            name = item + ('_' + pattern if pattern else '')
            draw = facewear.icon if item in HEADS else carriers.icon
            yield name, partial(draw, item, pattern)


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


def models() -> dict[str, Model]:
    """Every model by layer name: rigs and backpacks in four fits (bare, ``_over``, ``_heavy``, ``_bulky``); head pieces
    ``<item>``."""
    out = {name + suffix: build(fit) for name, build in RIGS.items() for suffix, fit in FITS.items()}
    out |= {name + suffix: build(fit) for name, build in PACKS.items() for suffix, fit in FITS.items()}
    out |= {name: build() for name, build in HEADS.items()}
    return out


def sheets() -> dict[str, Model]:
    """Every sheet to paint, by file name: each model's, and each pattern's (``<item>[<fit>]__<pattern>``)."""
    out = dict(models())
    for name, patterns in PATTERNS.items():
        for pattern in patterns:
            if name in PACKS:
                for suffix, fit in FITS.items():
                    out[f'{name}{suffix}__{pattern}'] = PACKS[name](fit, pattern)
            else:
                out[f'{name}__{pattern}'] = HEADS[name](pattern)
    return out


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
 * Generated by {@code tools/art/apoc_art/gear.py}: the worn gear, 2x fine. Rigs and backpacks in four snug fits:
 * {@code <item>} bare, {@code <item>_over} over standard armour, {@code <item>_heavy} over heavy plate armour, and
 * {@code <item>_bulky} over ghillie jackets; their cubes hang on the body's {@code shell} child. Face and eye pieces
 * hang on the head's {@code shell}. Drawn at half scale.
 */
public final class GearModels {
    /** Every layer, by name; a pattern is another sheet on the same layer. */
    public static final Set<String> LAYERS = Set.of(@NAMES@);
    /** Base model identifiers accepted by the ground pack renderer. */
    public static final Set<String> PACKS = Set.of(@PACKS@);
    /** Sheets with an emissive {@code _glow.png} full-bright mask overlay. */
    public static final Set<String> GLOWS = Set.of(@GLOWS@);
    public static final int SIZE = @SIZE@;

    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> BACK = EnumSet.of(Direction.SOUTH);

    private GearModels() {}

    public static LayerDefinition createLayer(String name) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        switch (name) {
@CASES@
            default -> throw new IllegalArgumentException("Unknown gear model: " + name);
        }
        return LayerDefinition.create(mesh, SIZE, SIZE);
    }

@BUILDERS@
}
'''


def _method_name(name: str) -> str:
    return 'build_' + name


def generate_java(built: dict[str, Model], glows: list[str]) -> str:
    names = ', '.join(f'"{name}"' for name in built)
    packs = ', '.join(f'"{name}"' for name in PACKS)
    glow_names = ', '.join(f'"{name}"' for name in glows)
    cases = '\n'.join(f'            case "{name}" -> {_method_name(name)}(head, body);' for name in built)
    builders = []
    for name, m in built.items():
        lines = '\n'.join('        ' + line for line in _java_body(m))
        builders.append(f'    private static void {_method_name(name)}(PartDefinition head, PartDefinition body) {{\n{lines}\n    }}')
    return (JAVA.replace('@NAMES@', names)
            .replace('@GLOWS@', glow_names)
            .replace('@PACKS@', packs)
            .replace('@CASES@', cases)
            .replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def export(root) -> list:
    from .export import assets
    a = assets(root, 'gear', 'apoc_gear')
    (a / 'models/item').mkdir(parents=True, exist_ok=True)
    out = write_items(a, [('filter', _filter)])
    for name, draw in _icons():
        out.append(draw().save(a / 'textures/item' / f'{name}.png'))
    out += facewear.item_models(a)
    out += carriers.item_models(a)
    for name, icon in SLOT_ICONS.items():
        out.append(icon.save(a / 'textures/item/slot' / f'{name}.png'))
    painted = sheets()
    glows: list[str] = []
    for name, m in painted.items():
        tex, glow = m.paint(MODEL_SIZE)
        out.append(tex.save(a / 'textures/models/gear' / f'{name}.png'))
        if any(glow.opaque(x, y) for y in range(glow.h) for x in range(glow.w)):
            glows.append(name)
            out.append(glow.save(a / 'textures/models/gear' / f'{name}_glow.png'))
    # The models' code from the painted ones: painting is what lays out their texture offsets.
    built = {name: painted[name] for name in models()}
    for name, patterns in PATTERNS.items():
        bases = [name + s for s in FITS] if name in PACKS else [name]
        for base in bases:
            base_uvs = [(c.uv, c.size) for _, c in built[base].cubes()]
            for pattern in patterns:
                pm = painted[f'{base}__{pattern}']
                assert [(c.uv, c.size) for _, c in pm.cubes()] == base_uvs, f'{base}__{pattern} UV layout mismatch'
        if name in PACKS:
            bare_main = [(c.uv, tuple(round(v, 4) for v in c.size)) for _, c in built[name].cubes() if c.share is None and c.twin is None]
            bare_shared = {c.share: c.uv for _, c in built[name].cubes() if c.share is not None}
            for s in FITS:
                if not s:
                    continue
                fit_m = built[name + s]
                fit_main = [(c.uv, tuple(round(v, 4) for v in c.size)) for _, c in fit_m.cubes() if c.share is None and c.twin is None]
                fit_shared = {c.share: c.uv for _, c in fit_m.cubes() if c.share is not None}
                assert fit_main == bare_main, f'{name}{s} main UV layout diverged from bare fit'
                assert fit_shared == bare_shared, f'{name}{s} shared strap UVs diverged from bare fit'
    out += _patterns(a)
    java = root / 'apoc-gear/src/main/java/dev/apoc/gear/client/GearModels.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    java.write_text(generate_java(built, glows), encoding='utf-8', newline='\n')
    out.append(java)
    return out


def _patterns(a):
    """Pattern indices are shared by the GUI overrides and by the model renderers."""
    import json
    out = []
    for name, patterns in PATTERNS.items():
        listing = a / 'patterns' / f'{name}.json'
        listing.parent.mkdir(parents=True, exist_ok=True)
        listing.write_text(json.dumps({'patterns': list(patterns)}, indent=2) + '\n', encoding='utf-8')
        out.append(listing)
    return out
