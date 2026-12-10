"""apoc-facility security art generator: double-layer restricted zone enclosures, dual-track doors & readers,
and keys/keycards, plus shared soft-stone/burlap painters used by facility_military.

Deterministic 16x16 pixel art + Minecraft 1.21.1 JSON blockstates/models using apoc_art palettes.
"""
from __future__ import annotations

import math
from pathlib import Path
from PIL import Image

from . import export as exp
from . import palette as P
from .blocks import bevel, metal, rivet, weather
from .palette import ramp
from .px import Canvas, h01, mix, outline

MOD = 'facility'
NS = 'apoc_facility'
BLK = f'{NS}:block/'
ITM = f'{NS}:item/'

# Military extension ramps complementing palette.py (CONCRETE toned to sit gently alongside vanilla stone/andesite)
CONCRETE = ramp('concrete', '#383c40', '#4b5055', '#5f6469', '#73787d', '#868b90', '#9aa0a5', '#b0b5ba')
HAZARD = ramp('hazard', '#3f2e0c', '#664912', '#916919', '#bc8d24', '#dfb238', '#f3ce5e')
LED_RED = ramp('led_red', '#3e0d12', '#6e151d', '#a8242e', '#e03c45', '#ff7d7f')
LED_GREEN = ramp('led_green', '#0e351c', '#185d30', '#278d48', '#3ec464', '#89f0a1')
# The keycards' colours: far apart, so that a card is told from the others at a glance in the inventory.
CARD_GREEN = ramp('card_green', '#0c2415', '#143a20', '#1d5a30', '#2b7d42', '#40a05a', '#67c47e', '#9be0a9')
CARD_YELLOW = ramp('card_yellow', '#3a2a06', '#5e450a', '#8f6a10', '#d0a020', '#e8bc35', '#f8db6b', '#fdf0a8')
CARD_BLUE = ramp('card_blue', '#0c1a3a', '#14295c', '#1d3d8a', '#2a57bb', '#4478dc', '#76a2f0', '#aecbfa')
CARD_RED = ramp('card_red', '#2e0a0c', '#4d1013', '#7d181c', '#b3242a', '#d8434a', '#ef7a7c', '#f9b1b0')
CARD_BLACK = ramp('card_black', '#050506', '#0c0c0e', '#141518', '#202125', '#303239', '#4c4f58', '#6b6f7a')
CARD_WHITE = ramp('card_white', '#6a6d70', '#8b8f92', '#aeb1b3', '#dcdedd', '#e8eae9', '#f8f9f8', '#ffffff')
GLASS_WIRE = (98, 128, 138, 130)
GLASS_HILITE = (176, 214, 224, 175)
GLASS_WIRE_DARK = (48, 62, 70, 210)


# --- JSON helpers -----------------------------------------------------------------------------------------------------


def fspec(tex: str, uv, cull: str | None = None) -> dict:
    f = {'uv': [round(v, 3) if isinstance(v, float) else v for v in uv], 'texture': '#' + tex}
    if cull:
        f['cullface'] = cull
    return f


def box_el(f, t, front: str, side: str, top: str, bottom: str, uv=None, uv_top=None, uv_side=None,
           back: str | None = None) -> dict:
    x0, y0, z0 = f
    x1, y1, z1 = t
    uv_n = uv or (max(0, 16 - x1), max(0, 16 - y1), min(16, 16 - x0), min(16, 16 - y0))
    uv_s = uv or (max(0, x0), max(0, 16 - y1), min(16, x1), min(16, 16 - y0))
    uv_e = uv_side or uv or (max(0, 16 - z1), max(0, 16 - y1), min(16, 16 - z0), min(16, 16 - y0))
    uv_w = uv_side or uv or (max(0, z0), max(0, 16 - y1), min(16, z1), min(16, 16 - y0))
    uv_u = uv_top or uv or (max(0, x0), max(0, z0), min(16, x1), min(16, z1))
    uv_d = uv_top or uv or (max(0, x0), max(0, 16 - z1), min(16, x1), min(16, 16 - z0))
    return {
        'from': list(f),
        'to': list(t),
        'faces': {
            'north': fspec(front, uv_n),
            'south': fspec(back or front, uv_s),
            'east': fspec(side, uv_e),
            'west': fspec(side, uv_w),
            'up': fspec(top, uv_u),
            'down': fspec(bottom, uv_d),
        },
    }


def full_cube_el(front: str, side: str, top: str, bottom: str) -> dict:
    return {
        'from': [0, 0, 0],
        'to': [16, 16, 16],
        'faces': {
            'north': fspec(front, [0, 0, 16, 16], 'north'),
            'south': fspec(front, [0, 0, 16, 16], 'south'),
            'east': fspec(side, [0, 0, 16, 16], 'east'),
            'west': fspec(side, [0, 0, 16, 16], 'west'),
            'up': fspec(top, [0, 0, 16, 16], 'up'),
            'down': fspec(bottom, [0, 0, 16, 16], 'down'),
        },
    }


def block_model(textures: dict[str, str], elements: list[dict], render_type: str | None = None) -> dict:
    m = {'parent': 'minecraft:block/block', 'textures': {'particle': next(iter(textures.values())), **textures}, 'elements': elements}
    if render_type:
        m['render_type'] = render_type
    return m


def item_generated(tex: str) -> dict:
    return {'parent': 'minecraft:item/generated', 'textures': {'layer0': tex}}


def item_block(block_model_id: str) -> dict:
    return {'parent': block_model_id}


def horizontal_y(facing: str) -> int:
    return {'north': 0, 'east': 90, 'south': 180, 'west': 270}[facing]


def ramp_at(r, f: float):
    """Smoothly interpolate along a palette ramp for gentle vanilla-stone-style shading."""
    f = max(0.0, min(float(len(r) - 1), f))
    i0 = int(math.floor(f))
    i1 = min(len(r) - 1, i0 + 1)
    t = f - i0
    return r[i0] if t <= 1e-4 else mix(r[i0], r[i1], t)


def soft_stone(c: Canvas, r, x0: int, y0: int, x1: int, y1: int, seed: str,
               base: float = 3.5, contrast: float = 0.36) -> None:
    """Soft clustered stone/concrete mottling inspired by vanilla stone/smooth_stone/andesite."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            v = (0.55 * h01(seed, 'h', (x + (y % 2)) // 3, y)
                 + 0.30 * h01(seed, 'm', x // 2, y // 2)
                 + 0.15 * h01(seed, 'p', x, y))
            shade = 0.12 if y - y0 < 2 else (-0.10 if y1 - y < 2 else 0.0)
            f = base + (v - 0.5) * 2.0 * contrast + shade
            c.put(x, y, ramp_at(r, f))


def soft_burlap(c: Canvas, r, x0: int, y0: int, x1: int, y1: int, seed: str,
                base: float = 3.6, contrast: float = 0.30) -> None:
    """Gentle woven burlap texture with soft slubs and subtle weave hint (avoids high-contrast grain)."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            v = (0.55 * h01(seed, 'sl', x // 3, y)
                 + 0.30 * h01(seed, 'cl', x // 2, y // 2)
                 + 0.15 * h01(seed, 'p', x, y))
            weave = 0.07 if (x + y) % 2 == 0 else -0.03
            f = base + (v - 0.5) * 2.0 * contrast + weave
            c.put(x, y, ramp_at(r, f))


def soft_weather(c: Canvas, x0: int, y0: int, x1: int, y1: int, stain, amount: float, blend: float,
                 seed: str, from_top: bool = True) -> None:
    """Soft low-contrast surface weathering/dust without harsh per-pixel dark spots."""
    h = y1 - y0 + 1
    for y in range(y0, y1 + 1):
        t = (y - y0) / max(1, h - 1)
        p = amount * ((1.0 - t) if from_top else t)
        for x in range(x0, x1 + 1):
            if h01(seed, 'col', x // 2) < 0.65 and h01(seed, 'w', x, y) < p:
                c.put(x, y, mix(c.get(x, y), stain, blend))


def asset_writers(root: Path):
    assets = exp.assets(root, MOD, NS)
    written: list[Path] = []

    def write_tex(rel: str, canvas_or_img) -> None:
        img = canvas_or_img.img if isinstance(canvas_or_img, Canvas) else canvas_or_img
        p = assets / 'textures' / f'{rel}.png'
        p.parent.mkdir(parents=True, exist_ok=True)
        img.save(p)
        written.append(p)

    def write_json(rel: str, obj: dict) -> None:
        p = assets / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(exp.model_json(obj), encoding='utf-8')
        written.append(p)

    def write_horizontal_bs(name: str, model_id: str | None = None) -> None:
        mid = model_id or f'{BLK}{name}'
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'facing={f}': {'model': mid, 'y': horizontal_y(f)}
                for f in ('north', 'east', 'south', 'west')
            }
        })

    def write_cube_bs(name: str) -> None:
        write_json(f'blockstates/{name}.json', {'variants': {'': {'model': f'{BLK}{name}'}}})

    return assets, written, write_tex, write_json, write_horizontal_bs, write_cube_bs


# --- Shared textures --------------------------------------------------------------------------------------------------


def make_glass_wire() -> Canvas:
    glass = Canvas(16, 16, fill=GLASS_WIRE)
    for i in range(16):
        if i % 4 == 0:
            for j in range(16):
                glass.put(i, j, GLASS_WIRE_DARK)
                glass.put(j, i, GLASS_WIRE_DARK)
    for k in range(3, 10):
        glass.put(k, 12 - k, GLASS_HILITE)
        if k < 8:
            glass.put(k + 2, 13 - k, GLASS_HILITE)
    return glass


def make_concrete_tex() -> tuple[Canvas, Canvas]:
    cn, fe, hz = CONCRETE, P.IRON, HAZARD
    side = Canvas(16, 16)
    soft_stone(side, cn, 0, 2, 15, 14, 'con-s', base=3.5, contrast=0.35)
    for x in range(16):
        side.put(x, 0, fe[4])
        side.put(x, 1, fe[2])
        side.put(x, 15, fe[1])
    for x, y in ((4, 5), (11, 5), (4, 10), (11, 10)):
        side.put(x, y, ramp_at(cn, 2.2))
        side.put(x + 1, y, ramp_at(cn, 4.3))
    side.hline(1, 14, 7, ramp_at(cn, 2.5))
    side.hline(1, 14, 8, ramp_at(cn, 4.1))
    for x in range(16):
        c = hz[2 if (x // 2) % 2 == 0 else 0]
        side.put(x, 13, mix(c, cn[2], 0.55))
        side.put(x, 14, mix(c, cn[1], 0.60))
    rivet(side, fe, 1, 2)
    rivet(side, fe, 13, 2)
    soft_weather(side, 0, 2, 15, 13, P.GRIME[1], 0.12, 0.18, 'con-grime', from_top=True)

    top = Canvas(16, 16)
    soft_stone(top, cn, 0, 0, 15, 15, 'con-t', base=3.6, contrast=0.30)
    bevel(top, fe, 0, 0, 15, 15, 4, 1)
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(top, fe, x, y)
    return side, top


def make_armor_lining_tex() -> tuple[Canvas, Canvas]:
    fe, nv, vg = P.IRON, P.NAVY, P.VERDIGRIS
    side = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            base_c = mix(fe[3], nv[3], 0.45)
            r = h01('arm-s', x, y)
            if y < 2:
                base_c = mix(fe[4], nv[4], 0.45)
            elif r < 0.08:
                base_c = mix(fe[4], nv[4], 0.4)
            elif r > 0.93:
                base_c = mix(fe[2], nv[2], 0.45)
            side.put(x, y, base_c)
    bevel(side, fe, 1, 1, 14, 14, 5, 1)
    side.vline(7, 2, 13, nv[2])
    side.vline(8, 2, 13, fe[5])
    side.hline(2, 13, 11, nv[1])
    side.hline(2, 13, 12, vg[3])
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(side, fe, x, y)

    top = Canvas(16, 16)
    metal(top, fe, 0, 0, 15, 15, 'arm-t', base=3)
    for y in range(16):
        for x in range(16):
            top.put(x, y, mix(top.get(x, y), nv[3], 0.35))
    bevel(top, fe, 0, 0, 15, 15, 5, 1)
    return side, top


def make_hazard_block_tex() -> Canvas:
    hz, ch = HAZARD, P.CHARCOAL
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            stripe = ((x + y) // 4) % 2 == 0
            col = hz[3 if stripe else 0] if stripe else ch[1]
            if h01('hz-w', x, y) < 0.1:
                col = mix(col, P.GRIME[1], 0.4)
            c.put(x, y, col)
    bevel(c, ch, 0, 0, 15, 15, 4, 1)
    return c


# --- Keys & Keycards (with clearer teeth on keys!) -------------------------------------------------------------------


def icon_key(blade_ramp, bow_ramp, tag_col) -> Image.Image:
    """16x16 key with a bold open bow ring and unmistakable protruding notched bitting teeth."""
    c = Canvas(16, 16)
    # Bold bow (ring) at top-left (1..6, 1..6) with open hole (3..4, 3..4)
    ring_pts = [
        (2, 1), (3, 1), (4, 1), (5, 1),
        (1, 2), (2, 2), (5, 2), (6, 2),
        (1, 3), (6, 3),
        (1, 4), (6, 4),
        (1, 5), (2, 5), (5, 5), (6, 5),
        (2, 6), (3, 6), (4, 6), (5, 6),
    ]
    for x, y in ring_pts:
        c.put(x, y, bow_ramp[4 if x + y < 7 else 2])
    c.put(2, 2, bow_ramp[5])
    # Accent tag jewel on bow top-left
    c.put(2, 1, tag_col)
    c.put(1, 2, tag_col)
    # Collar + diagonal shaft from (6,6) to (13,13)
    for k in range(5, 14):
        c.put(k, k, blade_ramp[4])
        c.put(k + 1 if k < 14 else 14, k, blade_ramp[2])
        if k < 13:
            c.put(k, k + 1, blade_ramp[3])
    # Clear, unmistakable protruding bitting teeth on the lower-left edge of the tip!
    # Tooth 1 at (9,10)->(8,11)->(7,12)
    c.put(8, 10, blade_ramp[4])
    c.put(7, 11, blade_ramp[3])
    c.put(8, 11, blade_ramp[1])
    # Gap at (9,11)-(9,12) for strong silhouette notch!
    # Tooth 2 (bigger double-step tooth near tip)
    c.put(10, 12, blade_ramp[4])
    c.put(9, 13, blade_ramp[3])
    c.put(10, 13, blade_ramp[2])
    # Tip tooth
    c.put(12, 14, blade_ramp[4])
    c.put(11, 14, blade_ramp[2])
    outline(c, lambda x, y: (14, 15, 18, 255))
    return c.img


def icon_keycard(card_ramp, accent_col, chip_col) -> Image.Image:
    c = Canvas(16, 16)
    c.rect(2, 4, 13, 12, card_ramp[3])
    bevel(c, card_ramp, 2, 4, 13, 12, 5, 1)
    c.hline(6, 9, 5, card_ramp[1])
    c.hline(3, 12, 7, P.CHARCOAL[1])
    c.rect(4, 9, 6, 10, chip_col)
    c.hline(8, 11, 9, accent_col)
    c.hline(9, 11, 11, accent_col)
    outline(c, lambda x, y: (14, 15, 18, 255))
    return c.img


def icon_ticket() -> Image.Image:
    """The single-use card: no stripe and no chip, but a printed barcode and a stub to tear off."""
    c = Canvas(16, 16)
    c.rect(2, 4, 13, 12, CARD_WHITE[3])
    bevel(c, CARD_WHITE, 2, 4, 13, 12, 5, 1)
    c.rect(3, 5, 9, 6, CARD_RED[3])
    for x in (3, 4, 6, 8):
        c.rect(x, 9, x, 11, P.CHARCOAL[2])
    for y in (5, 7, 9, 11):
        c.put(11, y, CARD_WHITE[0])
    for y in (6, 8, 10):
        c.put(12, y, CARD_RED[3])
    for y in (4, 12):
        c.put(11, y, (0, 0, 0, 0))
    outline(c, lambda x, y: (14, 15, 18, 255))
    return c.img


def icon_door(main_ramp, accent_col, grate: bool = False) -> Image.Image:
    c = Canvas(16, 16)
    c.rect(4, 1, 11, 14, main_ramp[3])
    bevel(c, main_ramp, 4, 1, 11, 14, 5, 1)
    if grate:
        for y in range(3, 13):
            if y not in (7, 8):
                c.put(6, y, (0, 0, 0, 0))
                c.put(9, y, (0, 0, 0, 0))
    else:
        c.rect(6, 3, 9, 5, accent_col)
    c.put(10, 8, HAZARD[4])
    outline(c, lambda x, y: (14, 15, 18, 255))
    return c.img


# --- Export pipeline --------------------------------------------------------------------------------------------------


def export(root: Path) -> list[Path]:
    _, written, write_tex, write_json, write_horizontal_bs, write_cube_bs = asset_writers(root)

    # Shared textures
    con_side, con_top = make_concrete_tex()
    arm_side, arm_top = make_armor_lining_tex()
    glass_wire = make_glass_wire()
    hazard_tex = make_hazard_block_tex()

    iron_tex = Canvas(16, 16)
    metal(iron_tex, P.IRON, 0, 0, 15, 15, 'fac-iron', base=3)
    bevel(iron_tex, P.IRON, 0, 0, 15, 15, 5, 1)

    dark_iron_tex = Canvas(16, 16)
    metal(dark_iron_tex, P.IRON, 0, 0, 15, 15, 'fac-diron', base=2)
    bevel(dark_iron_tex, P.IRON, 0, 0, 15, 15, 4, 0)

    rust_tex = Canvas(16, 16)
    metal(rust_tex, P.RUST, 0, 0, 15, 15, 'fac-rust', base=2)
    weather(rust_tex, 0, 0, 15, 15, P.IRON[2], 0.3, 'fac-rust-m')

    # 1. Restricted-zone enclosure blocks (7)
    write_tex('block/reinforced_bunker_concrete_side', con_side)
    write_tex('block/reinforced_bunker_concrete_top', con_top)
    write_json('models/block/reinforced_bunker_concrete.json', block_model(
        {'side': f'{BLK}reinforced_bunker_concrete_side', 'top': f'{BLK}reinforced_bunker_concrete_top'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('reinforced_bunker_concrete')
    write_json('models/item/reinforced_bunker_concrete.json', item_block(f'{BLK}reinforced_bunker_concrete'))

    write_tex('block/reinforced_armor_lining_side', arm_side)
    write_tex('block/reinforced_armor_lining_top', arm_top)
    write_json('models/block/reinforced_armor_lining.json', block_model(
        {'side': f'{BLK}reinforced_armor_lining_side', 'top': f'{BLK}reinforced_armor_lining_top'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('reinforced_armor_lining')
    write_json('models/item/reinforced_armor_lining.json', item_block(f'{BLK}reinforced_armor_lining'))

    flr = Canvas(16, 16)
    metal(flr, P.IRON, 0, 0, 15, 15, 'fl-t', base=2)
    bevel(flr, P.IRON, 0, 0, 15, 15, 4, 1)
    for y in range(2, 14, 3):
        for x in range(2, 14, 3):
            flr.put(x, y, mix(P.IRON[5], P.NAVY[5], 0.25))
            flr.put(x + 1, y + 1, P.IRON[1])
    write_tex('block/reinforced_floor_plate', flr)
    write_json('models/block/reinforced_floor_plate.json', block_model(
        {'all': f'{BLK}reinforced_floor_plate'}, [full_cube_el('all', 'all', 'all', 'all')]))
    write_cube_bs('reinforced_floor_plate')
    write_json('models/item/reinforced_floor_plate.json', item_block(f'{BLK}reinforced_floor_plate'))

    ceil = Canvas(16, 16)
    soft_stone(ceil, CONCRETE, 0, 0, 15, 15, 'ceil', base=3.1, contrast=0.30)
    for y in (3, 4, 11, 12):
        ceil.hline(0, 15, y, P.IRON[4 if y in (3, 11) else 1])
    rivet(ceil, P.IRON, 1, 1)
    rivet(ceil, P.IRON, 13, 1)
    write_tex('block/reinforced_ceiling_beam', ceil)
    write_json('models/block/reinforced_ceiling_beam.json', block_model(
        {'all': f'{BLK}reinforced_ceiling_beam'}, [full_cube_el('all', 'all', 'all', 'all')]))
    write_cube_bs('reinforced_ceiling_beam')
    write_json('models/item/reinforced_ceiling_beam.json', item_block(f'{BLK}reinforced_ceiling_beam'))

    dframe = Canvas(16, 16)
    metal(dframe, P.IRON, 0, 0, 15, 15, 'df', base=2)
    bevel(dframe, P.IRON, 0, 0, 15, 15, 5, 1)
    for y in range(2, 14):
        dframe.put(2, y, HAZARD[3 if (y // 2) % 2 == 0 else 0])
        dframe.put(13, y, HAZARD[3 if (y // 2) % 2 == 0 else 0])
    write_tex('block/reinforced_door_frame', dframe)
    write_json('models/block/reinforced_door_frame.json', block_model(
        {'side': f'{BLK}reinforced_door_frame', 'top': f'{BLK}reinforced_floor_plate'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('reinforced_door_frame')
    write_json('models/item/reinforced_door_frame.json', item_block(f'{BLK}reinforced_door_frame'))

    write_tex('block/iron_frame', iron_tex)
    write_tex('block/dark_iron', dark_iron_tex)
    write_tex('block/rust_metal', rust_tex)
    write_tex('block/hazard', hazard_tex)
    write_tex('block/glass_wire', glass_wire)

    write_json('models/block/reinforced_viewport.json', block_model(
        {'frame': f'{BLK}iron_frame', 'glass': f'{BLK}glass_wire'},
        [
            box_el((0, 0, 2), (16, 3, 14), 'frame', 'frame', 'frame', 'frame'),
            box_el((0, 13, 2), (16, 16, 14), 'frame', 'frame', 'frame', 'frame'),
            box_el((0, 3, 2), (3, 13, 14), 'frame', 'frame', 'frame', 'frame'),
            box_el((13, 3, 2), (16, 13, 14), 'frame', 'frame', 'frame', 'frame'),
            box_el((7.5, 3, 6.5), (8.5, 13, 9.5), 'frame', 'frame', 'frame', 'frame'),
            box_el((3, 3, 7), (13, 13, 9), 'glass', 'glass', 'glass', 'glass'),
        ],
        render_type='minecraft:translucent'))
    write_horizontal_bs('reinforced_viewport')
    write_json('models/item/reinforced_viewport.json', item_block(f'{BLK}reinforced_viewport'))

    vent = Canvas(16, 16)
    metal(vent, P.IRON, 0, 0, 15, 15, 'vent', base=3)
    bevel(vent, P.IRON, 0, 0, 15, 15, 5, 1)
    for y in (3, 6, 9, 12):
        vent.hline(2, 13, y, P.IRON[0])
        vent.hline(2, 13, y + 1, P.IRON[4])
    write_tex('block/reinforced_vent_seal', vent)
    write_json('models/block/reinforced_vent_seal.json', block_model(
        {'front': f'{BLK}reinforced_vent_seal', 'side': f'{BLK}reinforced_armor_lining_top'},
        [full_cube_el('front', 'side', 'side', 'side')]))
    write_horizontal_bs('reinforced_vent_seal')
    write_json('models/item/reinforced_vent_seal.json', item_block(f'{BLK}reinforced_vent_seal'))

    # 2. Doors (matching vanilla DoorBlock orientations: leaf at x=0..3/4)
    def export_door(name: str, lower_els, upper_els, textures_map: dict[str, str], render_type: str | None, icon_img: Image.Image):
        for suffix, els in (('bottom_left', lower_els), ('bottom_left_open', lower_els),
                            ('bottom_right', lower_els), ('bottom_right_open', lower_els),
                            ('top_left', upper_els), ('top_left_open', upper_els),
                            ('top_right', upper_els), ('top_right_open', upper_els)):
            write_json(f'models/block/{name}_{suffix}.json', block_model(textures_map, els, render_type=render_type))
        variants = {}
        rot_table = {
            ('east', 'left', 'false'): ('left', 0),
            ('east', 'left', 'true'): ('left_open', 90),
            ('east', 'right', 'false'): ('right', 0),
            ('east', 'right', 'true'): ('right_open', 270),
            ('south', 'left', 'false'): ('left', 90),
            ('south', 'left', 'true'): ('left_open', 180),
            ('south', 'right', 'false'): ('right', 90),
            ('south', 'right', 'true'): ('right_open', 0),
            ('west', 'left', 'false'): ('left', 180),
            ('west', 'left', 'true'): ('left_open', 270),
            ('west', 'right', 'false'): ('right', 180),
            ('west', 'right', 'true'): ('right_open', 90),
            ('north', 'left', 'false'): ('left', 270),
            ('north', 'left', 'true'): ('left_open', 0),
            ('north', 'right', 'false'): ('right', 270),
            ('north', 'right', 'true'): ('right_open', 180),
        }
        for (facing, hinge, op), (sub, yrot) in rot_table.items():
            for half, hname in (('lower', 'bottom'), ('upper', 'top')):
                entry = {'model': f'{BLK}{name}_{hname}_{sub}'}
                if yrot:
                    entry['y'] = yrot
                variants[f'facing={facing},half={half},hinge={hinge},open={op}'] = entry
        write_json(f'blockstates/{name}.json', {'variants': variants})
        write_tex(f'item/{name}', icon_img)
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    lock_tex = Canvas(16, 16)
    metal(lock_tex, P.IRON, 0, 0, 15, 15, 'glk', base=2)
    lock_tex.rect(4, 5, 11, 10, P.COPPER[4])
    bevel(lock_tex, P.COPPER, 4, 5, 11, 10, 5, 2)
    lock_tex.rect(7, 6, 8, 9, P.IRON[0])
    write_tex('block/door_lockbox', lock_tex)

    # Armory grate door (solid bars along x=0..3)
    gr_lo = [
        box_el((0.5, 0, 0), (3, 16, 2.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.5, 0, 13.5), (3, 16, 16), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 4.5), (2.5, 16, 5.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 7.5), (2.5, 16, 8.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 10.5), (2.5, 16, 11.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.5, 0, 2.5), (3, 2.5, 13.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.8, 8.5, 2.5), (2.7, 10, 13.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0, 12, 10), (3.5, 16, 14), 'frame', 'lock', 'frame', 'frame'),
    ]
    gr_up = [
        box_el((0.5, 0, 0), (3, 16, 2.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.5, 0, 13.5), (3, 16, 16), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 4.5), (2.5, 16, 5.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 7.5), (2.5, 16, 8.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((1, 0, 10.5), (2.5, 16, 11.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.5, 13.5, 2.5), (3, 16, 13.5), 'frame', 'frame', 'frame', 'frame'),
        box_el((0.8, 5.5, 2.5), (2.7, 7, 13.5), 'frame', 'frame', 'frame', 'frame'),
    ]
    export_door('armory_grate_door', gr_lo, gr_up,
                {'frame': f'{BLK}iron_frame', 'lock': f'{BLK}door_lockbox'}, 'minecraft:cutout',
                icon_door(P.IRON, P.COPPER[4], grate=True))

    # Vault steel door
    vd_lo_tex = Canvas(16, 16)
    metal(vd_lo_tex, P.IRON, 0, 0, 15, 15, 'vd-lo', base=3)
    bevel(vd_lo_tex, P.IRON, 1, 1, 14, 14, 5, 1)
    for x in range(16):
        vd_lo_tex.put(x, 14, HAZARD[2 if (x // 2) % 2 == 0 else 0])
    vd_lo_tex.rect(10, 0, 13, 4, P.COPPER[4])
    vd_lo_tex.rect(11, 1, 12, 2, P.IRON[0])
    write_tex('block/vault_door_lower', vd_lo_tex)
    vd_lo = [
        box_el((0, 0, 0), (3, 16, 16), 'edge', 'lower', 'edge', 'edge', uv=(0, 0, 16, 16)),
        box_el((-0.8, 13.5, 9), (3.8, 14.8, 13), 'edge', 'edge', 'edge', 'edge'),
    ]
    vd_up = [
        box_el((0, 0, 0), (3, 6, 16), 'edge', 'frame', 'edge', 'edge', uv=(0, 10, 16, 16)),
        box_el((0, 12, 0), (3, 16, 16), 'edge', 'frame', 'edge', 'edge', uv=(0, 0, 16, 4)),
        box_el((0, 6, 0), (3, 12, 4), 'edge', 'frame', 'edge', 'edge', uv=(0, 4, 4, 10)),
        box_el((0, 6, 12), (3, 12, 16), 'edge', 'frame', 'edge', 'edge', uv=(12, 4, 16, 10)),
        box_el((1, 6, 4), (2, 12, 12), 'glass', 'glass', 'glass', 'glass'),
    ]
    export_door('vault_steel_door', vd_lo, vd_up,
                {'lower': f'{BLK}vault_door_lower', 'frame': f'{BLK}iron_frame',
                 'edge': f'{BLK}dark_iron', 'glass': f'{BLK}glass_wire'}, 'minecraft:translucent',
                icon_door(P.IRON, GLASS_HILITE))

    # Blast airlock door (4px thick)
    air_tex = Canvas(16, 16)
    metal(air_tex, P.IRON, 0, 0, 15, 15, 'air-p', base=2)
    for y in range(16):
        for x in range(16):
            air_tex.put(x, y, mix(air_tex.get(x, y), P.NAVY[3], 0.32))
    bevel(air_tex, P.IRON, 0, 0, 15, 15, 5, 0)
    air_tex.vline(14, 1, 14, P.VERDIGRIS[4])
    air_tex.vline(15, 1, 14, P.AMETHYST[4])
    for x in range(2, 14):
        air_tex.put(x, 12, HAZARD[3 if (x // 2) % 2 == 0 else 0])
    write_tex('block/blast_airlock_panel', air_tex)
    al_lo = [
        box_el((0, 0, 0), (4, 16, 16), 'rib', 'panel', 'rib', 'rib', uv=(0, 0, 16, 16)),
        box_el((-0.4, 12, 1), (4.4, 15, 15), 'rib', 'rib', 'rib', 'rib'),
    ]
    al_up = [
        box_el((0, 0, 0), (4, 3, 16), 'rib', 'panel', 'rib', 'rib', uv=(0, 13, 16, 16)),
        box_el((-0.4, 12, 0), (4.4, 16, 16), 'rib', 'rib', 'rib', 'rib', uv=(0, 0, 16, 4)),
        box_el((0, 3, 0), (4, 12, 7), 'rib', 'panel', 'rib', 'rib', uv=(0, 4, 7, 13)),
        box_el((0, 3, 12), (4, 12, 16), 'rib', 'panel', 'rib', 'rib', uv=(12, 4, 16, 13)),
        box_el((1.5, 3, 7), (2.5, 12, 12), 'glass', 'glass', 'glass', 'glass'),
    ]
    export_door('blast_airlock_door', al_lo, al_up,
                {'panel': f'{BLK}blast_airlock_panel', 'rib': f'{BLK}iron_frame', 'glass': f'{BLK}glass_wire'},
                'minecraft:translucent', icon_door(P.NAVY, P.VERDIGRIS[4]))

    # Security shutter top & shutter slats
    sh_tex = Canvas(16, 16)
    metal(sh_tex, P.IRON, 0, 0, 15, 15, 'sh-sl', base=3)
    for y in range(0, 16, 3):
        sh_tex.hline(0, 15, y, P.IRON[1])
        sh_tex.hline(0, 15, y + 1, P.IRON[5])
    write_tex('block/security_shutter', sh_tex)

    write_json('models/block/security_shutter_top.json', block_model(
        {'box': f'{BLK}dark_iron', 'haz': f'{BLK}hazard'},
        [
            box_el((0, 4, 3), (16, 16, 13), 'box', 'box', 'box', 'box'),
            box_el((0, 0, 5), (16, 4, 11), 'haz', 'box', 'box', 'box'),
        ]))
    write_json('models/block/security_shutter_top_open.json', block_model(
        {'box': f'{BLK}dark_iron', 'haz': f'{BLK}hazard'},
        [
            box_el((0, 4, 3), (16, 16, 13), 'box', 'box', 'box', 'box'),
            box_el((0, 2, 5), (16, 4, 11), 'haz', 'box', 'box', 'box'),
        ]))
    write_json('blockstates/security_shutter_top.json', {
        'variants': {
            f'facing={f},open={op}': {'model': f'{BLK}security_shutter_top' + ('_open' if op == 'true' else ''), 'y': horizontal_y(f)}
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/security_shutter_top.json', item_block(f'{BLK}security_shutter_top'))

    write_json('models/block/security_shutter.json', block_model(
        {'slat': f'{BLK}security_shutter', 'frame': f'{BLK}dark_iron'},
        [
            box_el((0, 0, 6.5), (16, 16, 9.5), 'slat', 'frame', 'frame', 'frame'),
            box_el((0, 0, 5.8), (1.5, 16, 10.2), 'frame', 'frame', 'frame', 'frame'),
            box_el((14.5, 0, 5.8), (16, 16, 10.2), 'frame', 'frame', 'frame', 'frame'),
        ]))
    write_json('models/block/security_shutter_open.json', block_model(
        {'slat': f'{BLK}security_shutter', 'frame': f'{BLK}dark_iron'},
        [box_el((0, 14, 6), (16, 16, 10), 'slat', 'frame', 'frame', 'frame')]))
    write_json('blockstates/security_shutter.json', {
        'variants': {
            f'facing={f},open={op}': {'model': f'{BLK}security_shutter' + ('_open' if op == 'true' else ''), 'y': horizontal_y(f)}
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/security_shutter.json', item_block(f'{BLK}security_shutter'))

    # Keycard reader & emergency exit button
    for st, ramp_col in (('locked', LED_RED), ('unlocked', LED_GREEN), ('denied', LED_RED)):
        rf = Canvas(16, 16)
        rf.rect(0, 0, 15, 15, P.CHARCOAL[2])
        bevel(rf, P.IRON, 0, 0, 15, 15, 5, 1)
        rf.rect(2, 2, 13, 4, P.IRON[0])
        rf.vline(11, 6, 13, P.IRON[0])
        rf.vline(12, 6, 13, P.IRON[5])
        for y in (7, 9, 11):
            for x in (4, 6, 8):
                rf.put(x, y, P.IRON[5 if (x + y) % 2 == 0 else 4])
        if st == 'denied':
            rf.rect(3, 2, 12, 3, LED_RED[4])
        write_tex(f'block/keycard_reader_{st}', rf)
        led_c = Canvas(16, 16, fill=ramp_col[4])
        write_tex(f'block/keycard_led_{st}', led_c)
        write_json(f'models/block/keycard_reader_{st}.json', block_model(
            {'front': f'{BLK}keycard_reader_{st}', 'side': f'{BLK}dark_iron', 'led': f'{BLK}keycard_led_{st}'},
            [
                box_el((4.5, 3, 13), (11.5, 13, 16), 'front', 'side', 'side', 'side'),
                box_el((5.5, 10.6, 12.85), (10.5, 11.9, 13.05), 'led', 'led', 'led', 'led'),
            ]))
    write_json('blockstates/keycard_reader.json', {
        'variants': {
            f'facing={f},status={st}': {'model': f'{BLK}keycard_reader_{st}', 'y': horizontal_y(f)}
            for f in ('north', 'east', 'south', 'west') for st in ('locked', 'unlocked', 'denied')
        }
    })
    write_json('models/item/keycard_reader.json', item_block(f'{BLK}keycard_reader_locked'))

    btn_c = Canvas(16, 16, fill=LED_GREEN[3])
    bevel(btn_c, LED_GREEN, 0, 0, 15, 15, 4, 1)
    write_tex('block/exit_button_pad', btn_c)
    for pw, z0 in (('false', 12.5), ('true', 13.1)):
        sfx = '_pressed' if pw == 'true' else ''
        write_json(f'models/block/emergency_exit_button{sfx}.json', block_model(
            {'base': f'{BLK}iron_frame', 'btn': f'{BLK}exit_button_pad'},
            [
                box_el((5, 5, 13.5), (11, 11, 16), 'base', 'base', 'base', 'base'),
                box_el((6.5, 6.5, z0), (9.5, 9.5, 13.5), 'btn', 'btn', 'btn', 'btn'),
            ]))
    write_json('blockstates/emergency_exit_button.json', {
        'variants': {
            f'facing={f},powered={pw}': {
                'model': f'{BLK}emergency_exit_button' + ('_pressed' if pw == 'true' else ''),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for pw in ('false', 'true')
        }
    })
    write_json('models/item/emergency_exit_button.json', item_block(f'{BLK}emergency_exit_button'))

    # 3. Keys & keycards (9 items)
    key_specs = (
        ('storeroom_key', P.IRON, HAZARD, LED_GREEN[3]),
        ('armory_key', P.CHARCOAL, P.COPPER, LED_RED[3]),
    )
    for name, blade, bow, tag_col in key_specs:
        write_tex(f'item/{name}', icon_key(blade, bow, tag_col))
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    card_specs = (
        ('military_green_keycard', CARD_GREEN, CARD_GREEN[6], HAZARD[5]),
        ('hospital_yellow_keycard', CARD_YELLOW, P.CHARCOAL[1], P.CALCITE[5]),
        ('base_blue_keycard', CARD_BLUE, CARD_BLUE[6], HAZARD[5]),
        ('bunker_red_keycard', CARD_RED, P.CALCITE[6], HAZARD[5]),
        ('containment_purple_keycard', P.AMETHYST, P.AMETHYST[6], P.MANA[5]),
        ('underground_black_keycard', CARD_BLACK, HAZARD[4], HAZARD[5]),
    )
    cards = {name: icon_keycard(ramp_c, accent, chip) for name, ramp_c, accent, chip in card_specs}
    cards['underground_white_keycard'] = icon_ticket()
    for name, img in cards.items():
        write_tex(f'item/{name}', img)
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    return written
