"""apoc-gear's worn gear (decision 80): chest rigs and backpacks, masks and goggles; 16x16 icons and 2x fine 3D models on
128x128 sheets, and the ghosts its empty slots show. A piece may come in patterns: the same model, another sheet and icon
(``PATTERNS``); the mod reads which there are from ``assets/apoc_gear/patterns/<item>.json``, written here.

Each rig is built twice, for two fits: snug over the bare body (its harness one unit out from the skin, clear of the
jacket layer) and over body armour (out past the deepest of apoc-guns' vests: plates at 7 units, the 6B43's belly pad at
8). The client draws the one that fits what is worn on the chest. Units as in ``armour``: 1 = half a vanilla pixel; the
body runs 8 either side, 24 down from the neck, 4 to the front and back.
"""
from __future__ import annotations

from . import palette as P
from .armour import ALTYN_GLASS, BRASS, COYOTE, EMR, KHAKI, MODEL_SIZE, _box, _java_body, fabric, legend, metal_trim
from .icons import art, write_items
from .palette import ramp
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
NO_WEST = tuple(f for f in FACES if f != 'WEST')
NO_NORTH = tuple(f for f in FACES if f != 'NORTH')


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


def daypack() -> Canvas:
    return art("""
................
.....bbbbbb.....
....bccccccb....
...bcddddddcb...
..sbcccccccccbs.
..sbceeeeeeecbs.
..sbcefffffecbs.
..sbcefffffecbs.
..sbceeeeeeecbs.
..sbcccccccccbs.
..sbcccccccccbs.
...bbbbbbbbbbb..
................
................
................
................
""", legend(COYOTE, s=STRAP[2]))


def hiking_pack() -> Canvas:
    return art("""
....rrrrrrrr....
...rqqqqqqqqr...
...rrrrrrrrrr...
...bccccccccb...
..sbcddddddcbs..
..sbccccccccbs..
.tsbceeeeeecbst.
.tsbceffffecbst.
.tsbceffffecbst.
.tsbceeeeeecbst.
..sbccccccccbs..
..sbccccccccbs..
..sbccccccccbs..
...bbbbbbbbbb...
................
................
""", legend(EMR, s=STRAP[2], r=BRASS[2], q=BRASS[4], t=KHAKI[3]))


def face_cloth() -> Canvas:
    return _cloth_icon(KHAKI, None)


def face_cloth_skull() -> Canvas:
    return _cloth_icon(P.CHARCOAL, P.CALCITE)


def _cloth_icon(cloth, bone) -> Canvas:
    rows = """
................
................
................
................
...bbbbbbbbbb...
..bccccccccccb..
..bcwcwcwcwccb..
..bcwwwwwwwwcb..
..bcwcwcwcwccb..
..bccwwwwwwccb..
...bccccccccb...
...bddddddddb...
....bbbbbbbb....
................
................
................
"""
    if bone is None:
        rows = rows.replace("w", "c")
    return art(rows, legend(cloth, w=(bone or cloth)[5] if bone else cloth[3]))


def half_respirator() -> Canvas:
    return art("""
................
................
................
................
s..............s
.s............s.
..sbbbbbbbbbbs..
.ffbccccccccbff.
fggbcddddddcbggf
fggbcdccccdcbggf
fggbcddddddcbggf
.ffbccccccccbff.
....bbbbbbbb....
................
................
................
""", legend(P.CHARCOAL, s=P.CHARCOAL[2], f=P.OLIVE[2], g=P.OLIVE[4]))


def gas_mask() -> Canvas:
    return art("""
................
....bbbbbbbb....
...bccccccccb...
..bccccccccccb..
..bclllccclllcb.
..bclmmccclmmcb.
..bclllccclllcb.
..bccccccccccb..
..bcccccccccccb.
...bcccbbbcccb..
....bcbkkkbcb...
.....bkjjjkb....
.....bkjjjkb....
.....bkkkkkb....
......bbbbb.....
................
""", legend(GAS, l=P.IRON[3], m=ALTYN_GLASS[5], k=P.OLIVE[3], j=P.OLIVE[5]))


def tactical_goggles() -> Canvas:
    return art("""
................
................
................
................
................
ssssssssssssssss
.bbbbbbbbbbbbbb.
.bllllllbllllllb
.blmmmllbllmmmlb
.bllllllbllllllb
.bbbbbbbbbbbbbb.
ssssssssssssssss
................
................
................
................
""", legend(P.CHARCOAL, s=P.CHARCOAL[2], l=AMBER[4], m=AMBER[6]))


def shooting_glasses() -> Canvas:
    return art("""
................
................
................
................
................
................
b..............b
.bbbbbbbbbbbbbb.
.bllllb..bllllb.
.blmllb..bllmlb.
..bbbb....bbbb..
................
................
................
................
................
""", legend(P.CHARCOAL, l=AMBER[4], m=AMBER[6]))


GAS = ramp('gas_rubber', '#1e2420', '#2a322c', '#37413a', '#46524a', '#57655c', '#6b7a70', '#839288')
AMBER = ramp('amber_lens', '#4a2a06', '#6e3f0a', '#94580f', '#b97416', '#d99424', '#f0b53e', '#fbd26a')

ICONS = (type56_rig, d3crm_rig, daypack, hiking_pack, face_cloth, face_cloth_skull, half_respirator, gas_mask, tactical_goggles,
         shooting_glasses)
"""Every icon, by item name; an icon named ``<item>_<pattern>`` is that pattern's."""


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


# --- Backpacks: on the back, past the rig's back straps and belt (bare: 5-6.5; over armour: 9-10.5) -------------------------

PACK_FITS = {'': {'z': 6, 'front': 5, 'top': 0.6}, '_over': {'z': 10, 'front': 9, 'top': 2.2}}


def _pack_straps(m: Model, body: Part, fit: dict, strap) -> None:
    """Straps over the shoulders, showing a little at the front above where a rig's panel starts."""
    z, f, top = fit['z'], fit['front'], fit['top']
    m.box(body, (1, 3), (-3, top), (-f - 1, -f), strap, faces=NO_DOWN, both=True)
    m.box(body, (1, 3), (top, top + 1), (-f, z), strap, both=True)


def _daypack(fit: dict) -> Model:
    """A small coyote daypack: one compartment, a lid, a pocket outside."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    pack = fabric(COYOTE, 'day', 3, molle=True)
    m.box(body, (-6, 6), (-17, -3), (z, z + 5), pack)
    m.box(body, (-6, 6), (-3, -2), (z, z + 5), fabric(COYOTE, 'day_lid', 2), faces=NO_DOWN)
    m.box(body, (-4, 4), (-14, -7), (z + 5, z + 6), fabric(COYOTE, 'day_pk', 4), faces=NO_NORTH)
    _pack_straps(m, body, fit, fabric(STRAP, 'day_s', 3))
    return m


def _hiking_pack(fit: dict) -> Model:
    """A big green hiking pack: tall body, a lid, a bedroll on top, bottle pockets either side."""
    m = Model()
    body = m.group('body_shell')
    z = fit['z']
    m.box(body, (-7, 7), (-22, -2), (z, z + 7), fabric(EMR, 'hike', 3))
    m.box(body, (-7, 7), (-2, 0), (z, z + 7), fabric(EMR, 'hike_lid', 2), faces=NO_DOWN)
    _box(m, body, (-8, 8), (0, 3), (z + 1.5, z + 5.5), fabric(BRASS, 'hike_roll', 3), grow=0.04)
    m.box(body, (7, 8), (-20, -14), (z + 2, z + 5), fabric(KHAKI, 'hike_bt', 3), faces=NO_WEST, both=True)
    _pack_straps(m, body, fit, fabric(STRAP, 'hike_s', 3))
    return m


PACKS = {'daypack': _daypack, 'hiking_pack': _hiking_pack}


# --- On the head: the face and the eyes (head up from the neck 0-16, 8 to the front; hat layer at 9; helmets' shells
# and ear cups at 10-10.06, down to 3-5 at the sides) ----------------------------------------------------------------------

SKULL = (
    '...................',
    '....##.......##....',
    '...#############...',
    '...#.#.#.#.#.#.#...',
    '...#.#.#.#.#.#.#...',
    '...#############...',
    '.....#########.....',
)


def _face_cloth(pattern: str = '') -> Model:
    """A neck gaiter pulled up over the mouth and nose: a ring of cloth between the hat layer and a helmet's ear cups."""
    m = Model()
    head = m.group('head_shell')
    cloth = fabric(P.CHARCOAL if pattern == 'skull' else KHAKI, 'cloth_' + pattern, 3)

    def paint(tx: Texel) -> Colour:
        if pattern == 'skull' and tx.face == 'NORTH' and SKULL[tx.j][tx.i] == '#':
            return P.CALCITE[5]
        return cloth(tx)
    m.box(head, (-9.5, 9.5), (0, 7), (-9.5, 9.5), paint)
    return m


def _half_respirator(pattern: str = '') -> Model:
    """A rubber half mask with a filter either side, on a strap round the head."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-4.5, 4.5), (1, 7), (-11.75, -9.75), fabric(P.CHARCOAL, 'resp', 3))
    m.box(head, (4.5, 7.5), (1.5, 5.5), (-12.25, -10.25), fabric(P.OLIVE, 'resp_f', 4), faces=NO_WEST, both=True)
    m.box(head, (-9.5, 9.5), (5, 6), (-9.5, 9.5), fabric(P.CHARCOAL, 'resp_s', 2))
    return m


def _gas_mask(pattern: str = '') -> Model:
    """A full-face rubber gas mask: two eye pieces, a canister at the mouth, the harness round the head."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-9.5, 9.5), (0, 13), (-11.5, -10.5), fabric(GAS, 'gas', 3))

    def lens(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 0 < tx.i < tx.w - 1 and 0 < tx.j < tx.h - 1:
            return ALTYN_GLASS[5 if (tx.i + tx.j) % 5 == 0 else 3]
        return P.IRON[3]
    m.box(head, (-6.5, -2.5), (8, 11.5), (-12.5, -11.5), lens, faces=NO_SOUTH, both=True)
    m.box(head, (-2.5, 2.5), (0.5, 5.5), (-15.5, -11.5), fabric(P.OLIVE, 'gas_can', 4), faces=NO_SOUTH)
    m.box(head, (-9.5, 9.5), (9, 10), (-10.5, 9.5), fabric(GAS, 'gas_s', 2))
    return m


def _tactical_goggles(pattern: str = '') -> Model:
    """Ballistic goggles: a black frame with amber lenses, an elastic band round the head past a helmet's ear cups."""
    m = Model()
    head = m.group('head_shell')
    m.box(head, (-10.5, 10.5), (7, 9), (-10.5, 10.5), fabric(P.CHARCOAL, 'gog_b', 2))

    def frame(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and 0 < tx.j < tx.h - 1 and tx.i not in (0, tx.w // 2 - 1, tx.w // 2, tx.w - 1):
            return AMBER[6 if (tx.i + tx.j) % 6 == 0 else 4]
        return P.CHARCOAL[3]
    m.box(head, (-8, 8), (6, 10.5), (-11.5, -10.5), frame, faces=NO_SOUTH)
    return m


def _shooting_glasses(pattern: str = '') -> Model:
    """Thin shooting glasses: amber lenses and arms back over the ears; thin enough to go under a visor."""
    m = Model()
    head = m.group('head_shell')

    def lens(tx: Texel) -> Colour:
        if tx.face == 'NORTH' and tx.j > 0 and tx.i not in (0, tx.w // 2, tx.w - 1):
            return AMBER[6 if tx.i % 5 == 1 else 4]
        return P.CHARCOAL[3]
    m.box(head, (-7.5, 7.5), (7, 9), (-10.5, -9.5), lens)
    m.box(head, (7.5, 10.5), (7.5, 8.5), (-10.5, -9.5), fabric(P.CHARCOAL, 'gl_h', 3), faces=NO_WEST, both=True)
    m.box(head, (9.5, 10.5), (7.5, 8.5), (-9.5, 1.5), fabric(P.CHARCOAL, 'gl_a', 3), faces=NO_NORTH, both=True)
    return m


HEADS = {'face_cloth': _face_cloth, 'half_respirator': _half_respirator, 'gas_mask': _gas_mask,
         'tactical_goggles': _tactical_goggles, 'shooting_glasses': _shooting_glasses}

PATTERNS = {'face_cloth': ('skull',)}
"""The patterns each piece comes in besides its plain one: the same model, another sheet (``<item>__<pattern>.png``) and
icon (``<item>_<pattern>``). Their order is the index the item model's overrides use."""


def models() -> dict[str, Model]:
    """Every model by layer name: rigs and backpacks ``<item>`` bare and ``<item>_over`` over body armour; head pieces
    ``<item>``."""
    out = {name + suffix: build(fit) for name, build in RIGS.items() for suffix, fit in FITS.items()}
    out |= {name + suffix: build(fit) for name, build in PACKS.items() for suffix, fit in PACK_FITS.items()}
    out |= {name: build() for name, build in HEADS.items()}
    return out


def sheets() -> dict[str, Model]:
    """Every sheet to paint, by file name: each model's, and each pattern's (``<item>__<pattern>``)."""
    out = dict(models())
    for name, patterns in PATTERNS.items():
        for pattern in patterns:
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
 * Generated by {@code tools/art/apoc_art/gear.py}: the worn gear, 2x fine. Rigs and backpacks in two fits: {@code <item>}
 * over the bare body, {@code <item>_over} over body armour; their cubes hang on the body's {@code shell} child. Face and
 * eye pieces on the head's {@code shell}. Drawn at half scale.
 */
public final class GearModels {
    /** Every layer, by name; a pattern is another sheet on the same layer. */
    public static final Set<String> LAYERS = Set.of(@NAMES@);
    public static final int SIZE = @SIZE@;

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


def generate_java(built: dict[str, Model]) -> str:
    names = ', '.join(f'"{name}"' for name in built)
    cases = '\n'.join(f'            case "{name}" -> build_{name}(head, body);' for name in built)
    builders = []
    for name, m in built.items():
        lines = '\n'.join('        ' + line for line in _java_body(m))
        builders.append(f'    private static void build_{name}(PartDefinition head, PartDefinition body) {{\n{lines}\n    }}')
    return (JAVA.replace('@NAMES@', names).replace('@CASES@', cases).replace('@SIZE@', str(MODEL_SIZE))
            .replace('@BUILDERS@', '\n\n'.join(builders)))


def export(root) -> list:
    from .export import assets
    a = assets(root, 'gear', 'apoc_gear')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    for name, icon in SLOT_ICONS.items():
        out.append(icon.save(a / 'textures/item/slot' / f'{name}.png'))
    painted = sheets()
    for name, m in painted.items():
        tex, _ = m.paint(MODEL_SIZE)
        out.append(tex.save(a / 'textures/models/gear' / f'{name}.png'))
    # The models' code from the painted ones: painting is what lays out their texture offsets.
    built = {name: painted[name] for name in models()}
    out += _patterns(a)
    java = root / 'apoc-gear/src/main/java/dev/apoc/gear/client/GearModels.java'
    java.parent.mkdir(parents=True, exist_ok=True)
    java.write_text(generate_java(built), encoding='utf-8', newline='\n')
    out.append(java)
    return out


def _patterns(a) -> list:
    """Each patterned piece's list of patterns, and its item model, which shows the pattern's icon by the index the mod
    gives it (the item property {@code apoc_gear:pattern}: 0 plain, then these in order)."""
    import json
    from .export import model_json
    out = []
    for name, patterns in PATTERNS.items():
        listing = a / 'patterns' / f'{name}.json'
        listing.parent.mkdir(parents=True, exist_ok=True)
        listing.write_text(json.dumps({'patterns': list(patterns)}, indent=2) + '\n', encoding='utf-8')
        out.append(listing)
        overrides = [{'predicate': {'apoc_gear:pattern': i + 1}, 'model': f'apoc_gear:item/{name}_{p}'} for i, p in enumerate(patterns)]
        model = a / 'models/item' / f'{name}.json'
        model.write_text(model_json({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_gear:item/{name}'},
                                     'overrides': overrides}), encoding='utf-8')
        out.append(model)
    return out
