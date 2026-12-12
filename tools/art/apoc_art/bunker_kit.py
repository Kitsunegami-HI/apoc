"""apoc-facility Soviet bunker architectural kit: painted dado concrete & stairs, rusted iron grate,
3 sizes of heavy steel bulkhead doors (1x2, 2x3, 3x3), wall conduit pipes, overhead cable tray,
quad blast vent cluster, analog Soviet gauge panel, and steel wall clock.
"""
from __future__ import annotations

from pathlib import Path
from PIL import Image

from . import palette as P
from .blocks import bevel, metal, rivet
from .facility import (
    BLK,
    CONCRETE,
    HAZARD,
    ITM,
    LED_GREEN,
    LED_RED,
    asset_writers,
    block_model,
    box_el,
    fspec,
    full_cube_el,
    horizontal_y,
    item_block,
    item_generated,
    ramp_at,
    soft_stone,
    soft_weather,
)
from .palette import ramp
from .px import Canvas, h01, mix, outline

# Sickly Cold War Soviet hospital/industrial slate-blue paint and teal instrument enamel
SOVIET_BLUE = ramp('soviet_blue', '#1e313d', '#2a4352', '#375669', '#476b80', '#5c8399', '#769db3')
SOVIET_TEAL = ramp('soviet_teal', '#1b302e', '#264441', '#345c58', '#467570', '#60918b')


def _export_door(write_tex, write_json, name: str, lower_els, upper_els, textures_map: dict[str, str],
                 render_type: str | None, icon_img: Image.Image) -> None:
    for suffix, els in (('bottom_left', lower_els), ('bottom_left_open', lower_els),
                        ('bottom_right', lower_els), ('bottom_right_open', lower_els),
                        ('top_left', upper_els), ('top_left_open', upper_els),
                        ('top_right', upper_els), ('top_right_open', upper_els)):
        write_json(f'models/block/{name}_{suffix}.json', block_model(textures_map, els, render_type=render_type))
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
    variants = {}
    for (facing, hinge, op), (sub, yrot) in rot_table.items():
        for half, hname in (('lower', 'bottom'), ('upper', 'top')):
            entry = {'model': f'{BLK}{name}_{hname}_{sub}'}
            if yrot:
                entry['y'] = yrot
            variants[f'facing={facing},half={half},hinge={hinge},open={op}'] = entry
    write_json(f'blockstates/{name}.json', {'variants': variants})
    write_tex(f'item/{name}', icon_img)
    write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))


def _make_dado_side() -> Canvas:
    """Upper 3px weathered concrete meeting jagged peeling Soviet industrial blue oil paint below."""
    c = Canvas(16, 16)
    soft_stone(c, CONCRETE, 0, 0, 15, 15, 'wcon', base=3.3, contrast=0.38)
    for x in range(16):
        peel_y = 2 + (1 if h01('dado-peel', x) > 0.48 else 0)
        for y in range(peel_y, 16):
            streak = 0.25 * (h01('dado-str', x // 2) - 0.5) + 0.28 * (h01('dado-n', x, y) - 0.5)
            damp = -0.55 if y >= 14 else (-0.20 if y == 13 else 0.0)
            # Subtle chipped concrete patches poking through the blue oil paint
            if 5 <= y <= 12 and h01('dado-chip', x, y) > 0.91:
                c.put(x, y, ramp_at(CONCRETE, 2.7))
                continue
            col = ramp_at(SOVIET_BLUE, 2.9 + streak + damp)
            if y == peel_y:
                col = mix(col, SOVIET_BLUE[5], 0.35)
                if peel_y > 0:
                    c.put(x, peel_y - 1, mix(c.get(x, peel_y - 1), P.CHARCOAL[1], 0.22))
            c.put(x, y, col)
    soft_weather(c, 0, 9, 15, 15, P.GRIME[0], 0.22, 0.25, 'dado-grime', from_top=False)
    return c


def _make_bulkhead_icon(main_ramp, accent_col, double_leaf: bool) -> Image.Image:
    c = Canvas(16, 16)
    c.rect(2, 1, 13, 14, main_ramp[2])
    bevel(c, P.IRON, 2, 1, 13, 14, 5, 1)
    c.rect(3, 2, 12, 13, main_ramp[3])
    if double_leaf:
        c.vline(7, 2, 13, P.IRON[1])
        c.vline(8, 2, 13, P.IRON[4])
        c.hline(3, 12, 7, P.IRON[4])
        c.hline(3, 12, 8, P.IRON[1])
        for x in range(3, 13):
            c.put(x, 12, accent_col if (x // 2) % 2 == 0 else P.CHARCOAL[1])
    else:
        c.vline(8, 2, 13, main_ramp[1])
        c.rect(5, 6, 7, 8, accent_col)
        c.put(6, 7, main_ramp[1])
        c.hline(3, 12, 12, HAZARD[4])
    outline(c, lambda x, y: (14, 15, 18, 255))
    return c.img


def export(root: Path) -> list[Path]:
    _, written, write_tex, write_json, write_horizontal_bs, write_cube_bs = asset_writers(root)

    def write_state_bs(name: str, prop: str, values: tuple[str, ...]) -> None:
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'facing={f},{prop}={v}': {'model': f'{BLK}{name}_{v}', 'y': horizontal_y(f)}
                for f in ('north', 'east', 'south', 'west') for v in values
            }
        })

    # 1. bunker_dado_concrete & stairs
    dado_side = _make_dado_side()
    write_tex('block/bunker_dado_concrete', dado_side)
    write_json('models/block/bunker_dado_concrete.json', block_model(
        {'side': f'{BLK}bunker_dado_concrete', 'top': f'{BLK}weathered_concrete'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('bunker_dado_concrete')
    write_json('models/item/bunker_dado_concrete.json', item_block(f'{BLK}bunker_dado_concrete'))

    dado_tex_map = {
        'bottom': f'{BLK}weathered_concrete',
        'top': f'{BLK}weathered_concrete',
        'side': f'{BLK}bunker_dado_concrete',
    }
    for suffix, parent in (('', 'minecraft:block/stairs'),
                           ('_inner', 'minecraft:block/inner_stairs'),
                           ('_outer', 'minecraft:block/outer_stairs')):
        write_json(f'models/block/bunker_dado_concrete_stairs{suffix}.json', {'parent': parent, 'textures': dado_tex_map})

    def stair_variant(facing: str, half: str, shape: str) -> dict:
        base_y = {'east': 0, 'south': 90, 'west': 180, 'north': 270}[facing]
        if shape == 'straight':
            sub, y = '', base_y
        elif shape == 'inner_left':
            sub, y = '_inner', (base_y + (270 if half == 'bottom' else 0)) % 360
        elif shape == 'inner_right':
            sub, y = '_inner', (base_y + (0 if half == 'bottom' else 90)) % 360
        elif shape == 'outer_left':
            sub, y = '_outer', (base_y + (270 if half == 'bottom' else 0)) % 360
        else:
            sub, y = '_outer', (base_y + (0 if half == 'bottom' else 90)) % 360
        entry = {'model': f'{BLK}bunker_dado_concrete_stairs{sub}'}
        if half == 'top':
            entry['x'] = 180
        if y:
            entry['y'] = y
        if half == 'top' or y:
            entry['uvlock'] = True
        return entry

    write_json('blockstates/bunker_dado_concrete_stairs.json', {
        'variants': {
            f'facing={f},half={h},shape={sh}': stair_variant(f, h, sh)
            for f in ('east', 'west', 'south', 'north')
            for h in ('bottom', 'top')
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right')
        }
    })
    write_json('models/item/bunker_dado_concrete_stairs.json', item_block(f'{BLK}bunker_dado_concrete_stairs'))

    # 2. rusted_iron_grate (heavy corroded bar partition)
    grate = Canvas(16, 16)
    for i in range(16):
        if i % 4 in (0, 1):
            for j in range(16):
                col = P.RUST[2 if (i + j) % 3 == 0 else 1] if h01('grate-r', i, j) > 0.35 else P.IRON[2]
                grate.put(i, j, col)
    for y in (0, 7, 8, 15):
        for x in range(16):
            grate.put(x, y, P.RUST[3] if y in (7, 8) and x % 3 == 0 else P.IRON[2])
    write_tex('block/rusted_iron_grate', grate)
    write_json('models/block/rusted_iron_grate_post.json', block_model(
        {'p': f'{BLK}rust_metal'}, [box_el((6.5, 0, 6.5), (9.5, 16, 9.5), 'p', 'p', 'p', 'p')]))
    write_json('models/block/rusted_iron_grate_side.json', block_model(
        {'m': f'{BLK}rusted_iron_grate', 'p': f'{BLK}rust_metal'},
        [
            {'from': [8, 0, 0], 'to': [8, 16, 8],
             'faces': {'east': fspec('m', [0, 0, 8, 16]), 'west': fspec('m', [8, 0, 16, 16])}},
            box_el((7, 14.5, 0), (9, 16, 8), 'p', 'p', 'p', 'p'),
            box_el((7, 0, 0), (9, 1.5, 8), 'p', 'p', 'p', 'p'),
        ],
        render_type='minecraft:cutout'))
    write_json('blockstates/rusted_iron_grate.json', {
        'multipart': [
            {'apply': {'model': f'{BLK}rusted_iron_grate_post'}},
            {'when': {'north': 'true'}, 'apply': {'model': f'{BLK}rusted_iron_grate_side'}},
            {'when': {'east': 'true'}, 'apply': {'model': f'{BLK}rusted_iron_grate_side', 'y': 90}},
            {'when': {'south': 'true'}, 'apply': {'model': f'{BLK}rusted_iron_grate_side', 'y': 180}},
            {'when': {'west': 'true'}, 'apply': {'model': f'{BLK}rusted_iron_grate_side', 'y': 270}},
        ]
    })
    write_tex('item/rusted_iron_grate', grate)
    write_json('models/item/rusted_iron_grate.json', item_generated(f'{ITM}rusted_iron_grate'))

    # 3. heavy_bunker_door (1x2 / 2x2 mottled slate-olive steel door)
    hbd_lo = Canvas(16, 16)
    metal(hbd_lo, P.IRON, 0, 0, 15, 15, 'hbd-lo', base=2)
    for y in range(16):
        for x in range(16):
            hbd_lo.put(x, y, mix(hbd_lo.get(x, y), P.OLIVE[2], 0.25))
    bevel(hbd_lo, P.IRON, 1, 1, 14, 14, 4, 1)
    soft_weather(hbd_lo, 0, 10, 15, 15, P.RUST[2], 0.35, 0.35, 'hbd-rust', from_top=False)
    hbd_lo.rect(11, 0, 14, 3, P.IRON[4])
    hbd_lo.rect(12, 1, 13, 2, P.CHARCOAL[1])
    write_tex('block/heavy_bunker_door_lower', hbd_lo)

    hbd_up = Canvas(16, 16)
    metal(hbd_up, P.IRON, 0, 0, 15, 15, 'hbd-up', base=2)
    for y in range(16):
        for x in range(16):
            hbd_up.put(x, y, mix(hbd_up.get(x, y), P.OLIVE[2], 0.25))
    bevel(hbd_up, P.IRON, 1, 1, 14, 14, 4, 1)
    hbd_up.rect(4, 5, 11, 8, P.CHARCOAL[1])
    hbd_up.rect(5, 6, 10, 7, P.IRON[0])
    for x in (4, 11):
        hbd_up.put(x, 5, P.IRON[5])
        hbd_up.put(x, 8, P.IRON[5])
    write_tex('block/heavy_bunker_door_upper', hbd_up)

    hbd_lo_els = [
        box_el((0, 0, 0), (4, 16, 16), 'edge', 'lower', 'edge', 'edge', uv=(0, 0, 16, 16)),
        box_el((-0.6, 12.5, 10.5), (4.6, 14.5, 14.5), 'edge', 'edge', 'edge', 'edge'),
    ]
    hbd_up_els = [
        box_el((0, 0, 0), (4, 16, 16), 'edge', 'upper', 'edge', 'edge', uv=(0, 0, 16, 16)),
        box_el((-0.3, 7, 4), (4.3, 11, 12), 'edge', 'upper', 'edge', 'edge', uv=(4, 5, 12, 9)),
    ]
    hbd_icon = Canvas(16, 16)
    hbd_icon.rect(4, 1, 11, 14, mix(P.IRON[2], P.OLIVE[2], 0.3))
    bevel(hbd_icon, P.IRON, 4, 1, 11, 14, 4, 1)
    hbd_icon.rect(6, 3, 9, 4, P.CHARCOAL[1])
    hbd_icon.rect(9, 8, 10, 9, P.IRON[5])
    outline(hbd_icon, lambda x, y: (14, 15, 18, 255))
    _export_door(write_tex, write_json, 'heavy_bunker_door', hbd_lo_els, hbd_up_els,
                 {'lower': f'{BLK}heavy_bunker_door_lower', 'upper': f'{BLK}heavy_bunker_door_upper',
                  'edge': f'{BLK}dark_iron'},
                 None, hbd_icon.img)

    # 4. hermetic_blast_door (2x3 Soviet blue blast airlock door with handwheel)
    hb_plate = Canvas(16, 16)
    metal(hb_plate, SOVIET_BLUE, 0, 0, 15, 15, 'hbp', base=3, scratches=0.05)
    bevel(hb_plate, SOVIET_BLUE, 1, 1, 14, 14, 5, 1)
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(hb_plate, SOVIET_BLUE, rx, ry)
    soft_weather(hb_plate, 0, 11, 15, 15, P.RUST[2], 0.16, 0.20, 'hbp-r', from_top=False)
    write_tex('block/hermetic_blast_panel', hb_plate)

    hb_frame = Canvas(16, 16)
    metal(hb_frame, SOVIET_BLUE, 0, 0, 15, 15, 'hbf', base=2)
    bevel(hb_frame, SOVIET_BLUE, 0, 0, 15, 15, 4, 0)
    write_tex('block/hermetic_blast_frame', hb_frame)

    hb_wheel = Canvas(16, 16)
    metal(hb_wheel, P.IRON, 0, 0, 15, 15, 'hbw', base=3)
    hb_wheel.rect(4, 4, 11, 11, P.CHARCOAL[1])
    hb_wheel.rect(6, 6, 9, 9, P.IRON[5])
    write_tex('block/hermetic_wheel', hb_wheel)

    def hermetic_closed_els(side: str, row: str) -> list[dict]:
        els = [box_el((0, 0, 5.5), (16, 16, 10.5), 'panel', 'frame', 'frame', 'frame', uv=(0, 0, 16, 16))]
        if side == 'left':
            els.append(box_el((0, 0, 4.5), (2.2, 16, 11.5), 'frame', 'frame', 'frame', 'frame'))
            els.append(box_el((15, 0, 5), (16, 16, 11), 'dark', 'dark', 'dark', 'dark'))
        else:
            els.append(box_el((13.8, 0, 4.5), (16, 16, 11.5), 'frame', 'frame', 'frame', 'frame'))
            els.append(box_el((0, 0, 5), (1, 16, 11), 'dark', 'dark', 'dark', 'dark'))
        if row == 'bottom':
            els.append(box_el((0, 0, 4.5), (16, 2, 11.5), 'haz', 'dark', 'haz', 'dark'))
            # Lower dogging latch
            cx = (13, 15) if side == 'left' else (1, 3)
            els.append(box_el((cx[0], 4, 4.6), (cx[1], 7, 11.4), 'dark', 'dark', 'dark', 'dark'))
        elif row == 'top':
            els.append(box_el((0, 13.5, 4.5), (16, 16, 11.5), 'frame', 'frame', 'frame', 'frame'))
            cx = (13, 15) if side == 'left' else (1, 3)
            els.append(box_el((cx[0], 9, 4.6), (cx[1], 12, 11.4), 'dark', 'dark', 'dark', 'dark'))
        else:
            if side == 'left':
                # Spoked circular handwheel + shaft on front & back
                els.extend([
                    box_el((7.5, 6.5, 3.6), (11.5, 10.5, 5.5), 'wheel', 'wheel', 'wheel', 'wheel'),
                    box_el((6.5, 8, 3.3), (12.5, 9, 4.2), 'dark', 'dark', 'dark', 'dark'),
                    box_el((9, 5.5, 3.3), (10, 11.5, 4.2), 'dark', 'dark', 'dark', 'dark'),
                    box_el((7.5, 6.5, 10.5), (11.5, 10.5, 12.2), 'wheel', 'wheel', 'wheel', 'wheel'),
                ])
            else:
                # Reinforced peephole & nameplate
                els.append(box_el((4, 6, 4.8), (11, 11, 11.2), 'dark', 'dark', 'dark', 'dark'))
                els.append(box_el((5, 7, 4.6), (10, 10, 11.4), 'wheel', 'wheel', 'wheel', 'wheel'))
        return els

    def hermetic_open_els(side: str, row: str) -> list[dict]:
        els = []
        if side == 'left':
            els.append(box_el((0, 0, 0), (3.8, 16, 15), 'frame', 'panel', 'frame', 'frame', uv=(0, 0, 16, 16)))
            if row == 'middle':
                els.append(box_el((3.8, 6.5, 6), (5.0, 10.5, 10), 'wheel', 'wheel', 'wheel', 'wheel'))
        else:
            els.append(box_el((12.2, 0, 0), (16, 16, 15), 'frame', 'panel', 'frame', 'frame', uv=(0, 0, 16, 16)))
        if row == 'top':
            els.append(box_el((0, 13.5, 4.5), (16, 16, 11.5), 'frame', 'frame', 'frame', 'frame'))
        elif row == 'bottom':
            els.append(box_el((0, 0, 5), (16, 1, 11), 'haz', 'dark', 'haz', 'dark'))
        return els

    hb_tex = {
        'panel': f'{BLK}hermetic_blast_panel',
        'frame': f'{BLK}hermetic_blast_frame',
        'dark': f'{BLK}dark_iron',
        'haz': f'{BLK}hazard',
        'wheel': f'{BLK}hermetic_wheel',
    }
    for side in ('left', 'right'):
        for row in ('bottom', 'middle', 'top'):
            write_json(f'models/block/hermetic_blast_door_{side}_{row}_closed.json',
                       block_model(hb_tex, hermetic_closed_els(side, row)))
            write_json(f'models/block/hermetic_blast_door_{side}_{row}_open.json',
                       block_model(hb_tex, hermetic_open_els(side, row)))
    write_json('blockstates/hermetic_blast_door.json', {
        'variants': {
            f'facing={f},hinge={h},open={op},row={r}': {
                'model': f'{BLK}hermetic_blast_door_{h}_{r}_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west')
            for h in ('left', 'right')
            for op in ('false', 'true')
            for r in ('bottom', 'middle', 'top')
        }
    })
    write_tex('item/hermetic_blast_door', _make_bulkhead_icon(SOVIET_BLUE, P.IRON[5], False))
    write_json('models/item/hermetic_blast_door.json', item_generated(f'{ITM}hermetic_blast_door'))

    # 5. heavy_bulkhead_door (3x3 heavy gunmetal bulkhead gate)
    blk_panel = Canvas(16, 16)
    metal(blk_panel, P.IRON, 0, 0, 15, 15, 'hbk', base=2, scratches=0.05)
    bevel(blk_panel, P.IRON, 1, 1, 14, 14, 4, 0)
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(blk_panel, P.IRON, rx, ry)
    write_tex('block/heavy_bulkhead_panel', blk_panel)

    def bulkhead_closed_els(col: str, row: str) -> list[dict]:
        els = [box_el((0, 0, 5), (16, 16, 11), 'panel', 'dark', 'dark', 'dark', uv=(0, 0, 16, 16))]
        if col == 'left':
            els.append(box_el((0, 0, 4.5), (2.5, 16, 11.5), 'dark', 'dark', 'dark', 'dark'))
        elif col == 'right':
            els.append(box_el((13.5, 0, 4.5), (16, 16, 11.5), 'dark', 'dark', 'dark', 'dark'))
        else:
            els.append(box_el((7.2, 0, 4.6), (8.8, 16, 11.4), 'frame', 'dark', 'dark', 'dark'))
        if row == 'bottom':
            els.append(box_el((0, 0, 4.4), (16, 2.5, 11.6), 'haz', 'dark', 'haz', 'dark'))
        elif row == 'middle':
            els.append(box_el((0, 6.5, 4.2), (16, 9.5, 11.8), 'frame', 'dark', 'frame', 'frame'))
        else:
            els.append(box_el((0, 13, 4.2), (16, 16, 11.8), 'dark', 'dark', 'dark', 'dark'))
        return els

    def bulkhead_open_els(col: str, row: str) -> list[dict]:
        els = []
        if col == 'left':
            els.append(box_el((0, 0, 0), (4, 16, 15.5), 'dark', 'panel', 'dark', 'dark', uv=(0, 0, 16, 16)))
        elif col == 'right':
            els.append(box_el((12, 0, 0), (16, 16, 15.5), 'dark', 'panel', 'dark', 'dark', uv=(0, 0, 16, 16)))
        if row == 'top':
            els.append(box_el((0, 13, 4.5), (16, 16, 11.5), 'dark', 'dark', 'dark', 'dark'))
        elif row == 'bottom' and col in ('left', 'right'):
            els.append(box_el((0, 0, 5), (16, 1, 11), 'haz', 'dark', 'haz', 'dark'))
        return els

    blk_tex = {
        'panel': f'{BLK}heavy_bulkhead_panel',
        'frame': f'{BLK}iron_frame',
        'dark': f'{BLK}dark_iron',
        'haz': f'{BLK}hazard',
    }
    for col in ('left', 'center', 'right'):
        for row in ('bottom', 'middle', 'top'):
            write_json(f'models/block/heavy_bulkhead_door_{col}_{row}_closed.json',
                       block_model(blk_tex, bulkhead_closed_els(col, row)))
            write_json(f'models/block/heavy_bulkhead_door_{col}_{row}_open.json',
                       block_model(blk_tex, bulkhead_open_els(col, row)))
    write_json('blockstates/heavy_bulkhead_door.json', {
        'variants': {
            f'col={c},facing={f},open={op},row={r}': {
                'model': f'{BLK}heavy_bulkhead_door_{c}_{r}_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for c in ('left', 'center', 'right')
            for f in ('north', 'east', 'south', 'west')
            for op in ('false', 'true')
            for r in ('bottom', 'middle', 'top')
        }
    })
    write_tex('item/heavy_bulkhead_door', _make_bulkhead_icon(P.IRON, HAZARD[4], True))
    write_json('models/item/heavy_bulkhead_door.json', item_generated(f'{ITM}heavy_bulkhead_door'))

    # 6. bunker_wall_pipes (3 horizontal conduits hugging z=13.5..16)
    pipe_tex = Canvas(16, 16)
    for y in range(16):
        col = P.IRON[4 if y % 4 == 1 else (3 if y % 4 == 2 else 2)]
        for x in range(16):
            pipe_tex.put(x, y, col)
    write_tex('block/bunker_pipe', pipe_tex)
    write_json('models/block/bunker_wall_pipes.json', block_model(
        {'p': f'{BLK}bunker_pipe', 'r': f'{BLK}rust_metal', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 2.5, 13.5), (16, 5.5, 16), 'r', 'r', 'r', 'r'),
            box_el((1.5, 2, 13.2), (3.5, 6, 16), 'd', 'd', 'd', 'd'),
            box_el((12.5, 2, 13.2), (14.5, 6, 16), 'd', 'd', 'd', 'd'),
            box_el((0, 8, 14), (16, 10, 16), 'p', 'p', 'p', 'p'),
            box_el((0, 12.2, 14.5), (16, 13.6, 16), 'p', 'p', 'p', 'p'),
            box_el((2, 1.5, 15.2), (3, 14.5, 16), 'd', 'd', 'd', 'd'),
            box_el((13, 1.5, 15.2), (14, 14.5, 16), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('bunker_wall_pipes')
    write_json('models/item/bunker_wall_pipes.json', item_block(f'{BLK}bunker_wall_pipes'))

    # 7. bunker_cable_tray (ceiling-wall corner cable rack)
    cable_tex = Canvas(16, 16, fill=P.CHARCOAL[1])
    for y in range(16):
        if y % 3 == 1:
            cable_tex.hline(0, 15, y, P.CHARCOAL[2])
        elif y % 5 == 0:
            cable_tex.hline(0, 15, y, P.RUST[1])
    write_tex('block/bunker_cables', cable_tex)
    write_json('models/block/bunker_cable_tray.json', block_model(
        {'c': f'{BLK}bunker_cables', 'd': f'{BLK}dark_iron', 'p': f'{BLK}bunker_pipe'},
        [
            box_el((0, 11.5, 10), (16, 12.5, 16), 'd', 'd', 'd', 'd'),
            box_el((0, 12.5, 9.5), (16, 13.8, 10.5), 'd', 'd', 'd', 'd'),
            box_el((0, 12.5, 10.5), (16, 14.5, 15.5), 'c', 'c', 'c', 'c'),
            box_el((0, 14.8, 13.5), (16, 16, 15), 'p', 'p', 'p', 'p'),
            box_el((2, 11.2, 10), (3, 16, 16), 'd', 'd', 'd', 'd'),
            box_el((13, 11.2, 10), (14, 16, 16), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('bunker_cable_tray')
    write_json('models/item/bunker_cable_tray.json', item_block(f'{BLK}bunker_cable_tray'))

    # 8. blast_vent_cluster (concrete bulkhead with 4 round circular blast louvers)
    vc = Canvas(16, 16)
    soft_stone(vc, CONCRETE, 0, 0, 15, 15, 'bvc', base=3.4, contrast=0.30)
    for cx, cy in ((4, 4), (11, 4), (4, 11), (11, 11)):
        for dy in range(-2, 3):
            for dx in range(-2, 3):
                d2 = dx * dx + dy * dy
                if d2 <= 5:
                    vc.put(cx + dx, cy + dy, P.IRON[4 if d2 >= 4 else 0])
        vc.put(cx, cy, P.IRON[3])
        vc.hline(cx - 1, cx + 1, cy, P.IRON[2])
        vc.vline(cx, cy - 1, cy + 1, P.IRON[2])
    write_tex('block/blast_vent_cluster', vc)
    write_json('models/block/blast_vent_cluster.json', block_model(
        {'f': f'{BLK}blast_vent_cluster', 'c': f'{BLK}weathered_concrete', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 0, 1.5), (16, 16, 16), 'f', 'c', 'c', 'c', uv=(0, 0, 16, 16)),
            box_el((0, 0, 0), (16, 1.5, 1.5), 'c', 'c', 'c', 'c'),
            box_el((0, 14.5, 0), (16, 16, 1.5), 'c', 'c', 'c', 'c'),
            box_el((0, 1.5, 0), (1.5, 14.5, 1.5), 'c', 'c', 'c', 'c'),
            box_el((14.5, 1.5, 0), (16, 14.5, 1.5), 'c', 'c', 'c', 'c'),
            box_el((7.2, 1.5, 0.4), (8.8, 14.5, 1.5), 'd', 'd', 'd', 'd'),
            box_el((1.5, 7.2, 0.4), (14.5, 8.8, 1.5), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('blast_vent_cluster')
    write_json('models/item/blast_vent_cluster.json', item_block(f'{BLK}blast_vent_cluster'))

    # 9. soviet_gauge_panel (on / off / broken)
    for st in ('on', 'off', 'broken'):
        gp = Canvas(16, 16)
        metal(gp, SOVIET_TEAL, 0, 0, 15, 15, 'sgp', base=3)
        bevel(gp, SOVIET_TEAL, 0, 0, 15, 15, 4, 1)
        for gx, gy in ((2, 2), (9, 2), (2, 8)):
            gp.rect(gx, gy, gx + 4, gy + 4, P.CHARCOAL[0])
            dial = P.CALCITE[5] if st == 'on' else (P.CALCITE[3] if st == 'off' else P.GRIME[1])
            gp.rect(gx + 1, gy + 1, gx + 3, gy + 3, dial)
            if st == 'broken':
                gp.put(gx + 1, gy + 1, P.CHARCOAL[0])
                gp.put(gx + 3, gy + 2, LED_RED[3])
            else:
                gp.put(gx + 2, gy + 2, P.CHARCOAL[0])
                gp.put(gx + 3 if st == 'on' else gx + 1, gy + 1 if st == 'on' else gy + 3, LED_RED[4])
        # Switches and indicator lights in bottom-right quadrant
        gp.rect(9, 8, 13, 13, P.CHARCOAL[1])
        gp.put(10, 9, LED_GREEN[4] if st == 'on' else P.CHARCOAL[2])
        gp.put(12, 9, LED_RED[4] if st != 'off' else P.CHARCOAL[2])
        gp.hline(10, 12, 11, P.IRON[4])
        gp.hline(10, 12, 12, P.IRON[2])
        if st == 'broken':
            soft_weather(gp, 0, 0, 15, 15, P.CHARCOAL[0], 0.35, 0.45, 'sgp-brk', from_top=True)
        write_tex(f'block/soviet_gauge_panel_{st}', gp)
        write_json(f'models/block/soviet_gauge_panel_{st}.json', block_model(
            {'f': f'{BLK}soviet_gauge_panel_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((0.5, 1, 13.5), (15.5, 15, 16), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('soviet_gauge_panel', 'state', ('on', 'off', 'broken'))
    write_json('models/item/soviet_gauge_panel.json', item_block(f'{BLK}soviet_gauge_panel_on'))

    # 10. bunker_wall_clock (on / off / broken)
    for st in ('on', 'off', 'broken'):
        clk = Canvas(16, 16)
        metal(clk, P.IRON, 0, 0, 15, 15, 'bwc', base=2)
        bevel(clk, P.IRON, 0, 0, 15, 15, 4, 1)
        face_col = P.LINEN[5] if st != 'broken' else P.LINEN[2]
        clk.rect(2, 2, 13, 13, face_col)
        clk.rect(7, 7, 8, 8, P.CHARCOAL[0])
        if st == 'broken':
            clk.line(3, 3, 12, 12, P.CHARCOAL[1])
            clk.line(11, 4, 5, 10, P.RUST[2])
        else:
            clk.vline(7, 4, 7, P.CHARCOAL[0])
            clk.hline(8, 11, 7, P.CHARCOAL[0])
            clk.put(7, 3, LED_RED[3] if st == 'on' else P.CHARCOAL[1])
        write_tex(f'block/bunker_wall_clock_{st}', clk)
        els = [box_el((4, 4, 14.5), (12, 12, 16), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16))]
        if st == 'broken':
            els[0]['rotation'] = {'origin': [8, 8, 15], 'axis': 'z', 'angle': -22.5}
        write_json(f'models/block/bunker_wall_clock_{st}.json', block_model(
            {'f': f'{BLK}bunker_wall_clock_{st}', 'd': f'{BLK}dark_iron'}, els))
    write_state_bs('bunker_wall_clock', 'state', ('on', 'off', 'broken'))
    write_json('models/item/bunker_wall_clock.json', item_block(f'{BLK}bunker_wall_clock_on'))

    return written
