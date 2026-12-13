"""apoc-facility Phase-2 medical, quarantine-containment & Resident Evil bio-lab art generator.

Generates all 16x16 pixel textures, block/item models, and blockstates for:
  1. Hospital & clinic architecture, swing doors, ward furniture, & wrecked ambulance
  2. Quarantine-wrapped building tarps, climbable steel scaffolding, & decon tunnel props
  3. Underground NEST-style cleanroom bio-lab panels, glass airlocks, & glowing specimen tanks
  4. Searchable medical/file containers & overrun horror props
"""
from __future__ import annotations

import math
from pathlib import Path

from . import palette as P
from .blocks import bevel, metal, rivet
from .bunker_kit import _export_door, _make_bulkhead_icon
from .facility import (
    BLK,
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
    soft_weather,
)
from .palette import ramp
from .px import Canvas, h01, mix, outline
from .vehicle import Atlas, Box, export_vehicle

MINT_CERAMIC = ramp('mint_ceramic', '#49736b', '#63948a', '#7fb5aa', '#9fd1c6', '#c1e7df', '#dff6f0')
CLINICAL_WHITE = ramp('clinical_white', '#9ea6aa', '#b8c0c4', '#cfd6d9', '#e3e8ea', '#f1f5f6', '#fafcfc')
SCRUB_BLUE = ramp('scrub_blue', '#1c3e52', '#265672', '#357496', '#4d93b8', '#75b5d6', '#a8d6ee')
MED_RED = ramp('med_red', '#5a161a', '#852227', '#b33238', '#d9484e', '#f07276')
PVC_YELLOW = ramp('pvc_yellow', '#664a0a', '#8f6810', '#ba8a18', '#deae28', '#f2cf4b', '#fae682')
GALV_STEEL = ramp('galv_steel', '#464d52', '#5f686e', '#7b858c', '#98a3aa', '#b6c1c7', '#d4dde2')
CLEAN_WHITE = ramp('clean_white', '#949ca3', '#aeb6bd', '#c7cfd6', '#dee5eb', '#eff4f7', '#fafdff')
BIO_CYAN = ramp('bio_cyan', '#0c3f4a', '#13606e', '#1e8899', '#2eb6c9', '#5ee0ed', '#aaf7fc')
BRUSHED_ALU = ramp('brushed_alu', '#596168', '#737c84', '#8f99a1', '#aeb8bf', '#ccd5db', '#e6edf2')
DRIED_BLOOD = ramp('dried_blood', '#210506', '#380a0c', '#541114', '#6e1b1d', '#852828')

BIO_GLASS_ON = (52, 224, 232, 145)
BIO_GLASS_OFF = (40, 74, 84, 150)
BIO_GLASS_SHATTER = (58, 86, 94, 165)
AIRLOCK_GLASS = (118, 206, 226, 138)
STRIP_YELLOW = (228, 190, 56, 150)


def _ceramic_grid(c: Canvas, base_ramp, grout, x0: int, y0: int, x1: int, y1: int,
                  tile_w: int, tile_h: int, seed: str) -> None:
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            tx = (x - x0) % tile_w
            ty = (y - y0) % tile_h
            if tx == tile_w - 1 or ty == tile_h - 1:
                c.put(x, y, grout)
                continue
            tone = 3.6 + 0.35 * (h01(seed, (x - x0) // tile_w, (y - y0) // tile_h) - 0.5)
            if tx == 0 or ty == 0:
                tone += 0.45
            c.put(x, y, ramp_at(base_ramp, tone))


def _export_stairs(write_json, name: str, tex_map: dict[str, str], prefix: str = BLK) -> None:
    for suffix, parent in (('', 'minecraft:block/stairs'),
                           ('_inner', 'minecraft:block/inner_stairs'),
                           ('_outer', 'minecraft:block/outer_stairs')):
        write_json(f'models/block/{name}{suffix}.json', {'parent': parent, 'textures': tex_map})

    def stair_variant(facing: str, half: str, shape: str) -> dict:
        base_y = {'east': 0, 'south': 90, 'west': 180, 'north': 270}[facing]
        if shape == 'straight':
            sub, y = '', base_y
        elif shape in ('inner_left', 'outer_left'):
            sub = '_inner' if shape == 'inner_left' else '_outer'
            y = (base_y + (270 if half == 'bottom' else 0)) % 360
        else:
            sub = '_inner' if shape == 'inner_right' else '_outer'
            y = (base_y + (0 if half == 'bottom' else 90)) % 360
        entry = {'model': f'{prefix}{name}{sub}'}
        if half == 'top':
            entry['x'] = 180
        if y:
            entry['y'] = y
        if half == 'top' or y:
            entry['uvlock'] = True
        return entry

    write_json(f'blockstates/{name}.json', {
        'variants': {
            f'facing={f},half={h},shape={sh}': stair_variant(f, h, sh)
            for f in ('east', 'west', 'south', 'north')
            for h in ('bottom', 'top')
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right')
        }
    })
    write_json(f'models/item/{name}.json', item_block(f'{prefix}{name}'))


def _export_slab(write_json, name: str, full_model: str, tex_map: dict[str, str], prefix: str = BLK) -> None:
    write_json(f'models/block/{name}.json', {'parent': 'minecraft:block/slab', 'textures': tex_map})
    write_json(f'models/block/{name}_top.json', {'parent': 'minecraft:block/slab_top', 'textures': tex_map})
    write_json(f'blockstates/{name}.json', {
        'variants': {
            'type=bottom': {'model': f'{prefix}{name}'},
            'type=double': {'model': f'{prefix}{full_model}'},
            'type=top': {'model': f'{prefix}{name}_top'},
        }
    })
    write_json(f'models/item/{name}.json', item_block(f'{prefix}{name}'))


def export(root: Path) -> list[Path]:
    _, written, write_tex, write_json, write_horizontal_bs, write_cube_bs = asset_writers(root)

    def write_state_bs(name: str, prop: str, values: tuple[str, ...]) -> None:
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'facing={f},{prop}={v}': {'model': f'{BLK}{name}_{v}', 'y': horizontal_y(f)}
                for f in ('north', 'east', 'south', 'west') for v in values
            }
        })

    def write_hblock(name: str, textures: dict[str, str], elements: list[dict],
                     render_type: str | None = None) -> None:
        write_json(f'models/block/{name}.json', block_model(textures, elements, render_type=render_type))
        write_horizontal_bs(name)
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}'))

    # ============================================================================================================
    # 1. HOSPITAL & CLINIC ARCHITECTURE, DOORS & PROPS
    # ============================================================================================================

    # clinical_tile + stairs + slab
    ct = Canvas(16, 16)
    _ceramic_grid(ct, CLINICAL_WHITE, CLINICAL_WHITE[1], 0, 0, 15, 15, 4, 4, 'clin-tile')
    write_tex('block/clinical_tile', ct)
    write_json('models/block/clinical_tile.json', block_model(
        {'t': f'{BLK}clinical_tile'}, [full_cube_el('t', 't', 't', 't')]))
    write_cube_bs('clinical_tile')
    write_json('models/item/clinical_tile.json', item_block(f'{BLK}clinical_tile'))

    ct_map = {'bottom': f'{BLK}clinical_tile', 'side': f'{BLK}clinical_tile', 'top': f'{BLK}clinical_tile'}
    _export_stairs(write_json, 'clinical_tile_stairs', ct_map)
    _export_slab(write_json, 'clinical_tile_slab', 'clinical_tile', ct_map)

    # hospital_dado_tile + stairs (mint ceramic dado bottom + clinical white upper tiles)
    hd = Canvas(16, 16)
    _ceramic_grid(hd, CLINICAL_WHITE, CLINICAL_WHITE[1], 0, 0, 15, 4, 4, 4, 'hd-top')
    hd.hline(0, 15, 5, MINT_CERAMIC[5])
    hd.hline(0, 15, 6, MINT_CERAMIC[1])
    _ceramic_grid(hd, MINT_CERAMIC, MINT_CERAMIC[1], 0, 7, 15, 15, 4, 3, 'hd-bot')
    write_tex('block/hospital_dado_tile', hd)
    write_json('models/block/hospital_dado_tile.json', block_model(
        {'side': f'{BLK}hospital_dado_tile', 'top': f'{BLK}clinical_tile'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('hospital_dado_tile')
    write_json('models/item/hospital_dado_tile.json', item_block(f'{BLK}hospital_dado_tile'))
    _export_stairs(write_json, 'hospital_dado_tile_stairs', {
        'bottom': f'{BLK}clinical_tile', 'top': f'{BLK}clinical_tile', 'side': f'{BLK}hospital_dado_tile'
    })

    # acoustic_ceiling_tile
    act = Canvas(16, 16)
    _ceramic_grid(act, CLINICAL_WHITE, CLINICAL_WHITE[0], 0, 0, 15, 15, 8, 8, 'acoust')
    for y in range(16):
        for x in range(16):
            if x % 8 not in (0, 7) and y % 8 not in (0, 7) and (x + y) % 2 == 0 and h01('ac-dot', x, y) < 0.65:
                act.put(x, y, CLINICAL_WHITE[1])
    write_tex('block/acoustic_ceiling_tile', act)
    write_json('models/block/acoustic_ceiling_tile.json', block_model(
        {'t': f'{BLK}acoustic_ceiling_tile'}, [full_cube_el('t', 't', 't', 't')]))
    write_cube_bs('acoustic_ceiling_tile')
    write_json('models/item/acoustic_ceiling_tile.json', item_block(f'{BLK}acoustic_ceiling_tile'))

    # hospital_swing_door (1x2 -> 2x2 paired mint & stainless corridor door with wired glass)
    hsd_lo = Canvas(16, 16)
    metal(hsd_lo, MINT_CERAMIC, 0, 0, 15, 15, 'hsd-lo', base=3, scratches=0.02)
    hsd_lo.rect(1, 10, 14, 15, BRUSHED_ALU[3])
    bevel(hsd_lo, MINT_CERAMIC, 0, 0, 15, 15, 5, 1)
    hsd_lo.rect(11, 2, 13, 5, BRUSHED_ALU[5])
    write_tex('block/hospital_swing_door_lower', hsd_lo)

    hsd_up = Canvas(16, 16)
    metal(hsd_up, MINT_CERAMIC, 0, 0, 15, 15, 'hsd-up', base=3, scratches=0.02)
    bevel(hsd_up, MINT_CERAMIC, 0, 0, 15, 15, 5, 1)
    hsd_up.rect(4, 3, 11, 12, BRUSHED_ALU[1])
    for y in range(4, 12):
        for x in range(5, 11):
            hsd_up.put(x, y, AIRLOCK_GLASS)
    write_tex('block/hospital_swing_door_upper', hsd_up)

    hsd_edge = Canvas(16, 16)
    metal(hsd_edge, BRUSHED_ALU, 0, 0, 15, 15, 'hsd-edge', base=3, scratches=0.02)
    write_tex('block/brushed_aluminum', hsd_edge)

    hsd_lo_els = [
        box_el((0, 0, 0), (3, 16, 16), 'edge', 'lower', 'edge', 'edge', uv=(0, 0, 16, 16)),
        box_el((-0.4, 9, 9.5), (3.4, 15, 11.5), 'edge', 'edge', 'edge', 'edge'),
    ]
    hsd_up_els = [
        box_el((0, 0, 0), (3, 4, 16), 'edge', 'upper', 'edge', 'edge', uv=(0, 12, 16, 16)),
        box_el((0, 12, 0), (3, 16, 16), 'edge', 'upper', 'edge', 'edge', uv=(0, 0, 16, 4)),
        box_el((0, 4, 0), (3, 12, 5), 'edge', 'upper', 'edge', 'edge', uv=(0, 4, 5, 12)),
        box_el((0, 4, 11), (3, 12, 16), 'edge', 'upper', 'edge', 'edge', uv=(11, 4, 16, 12)),
        box_el((1, 4, 5), (2, 12, 11), 'glass', 'glass', 'edge', 'edge', uv=(0, 0, 16, 16)),
    ]
    hsd_icon = Canvas(16, 16)
    hsd_icon.rect(4, 1, 11, 14, MINT_CERAMIC[3])
    bevel(hsd_icon, MINT_CERAMIC, 4, 1, 11, 14, 5, 1)
    hsd_icon.rect(6, 3, 9, 7, BIO_CYAN[5])
    hsd_icon.rect(5, 11, 10, 13, BRUSHED_ALU[4])
    outline(hsd_icon, lambda x, y: (18, 26, 28, 255))
    _export_door(write_tex, write_json, 'hospital_swing_door', hsd_lo_els, hsd_up_els,
                 {'lower': f'{BLK}hospital_swing_door_lower', 'upper': f'{BLK}hospital_swing_door_upper',
                  'edge': f'{BLK}brushed_aluminum', 'glass': f'{BLK}glass_wire'},
                 'minecraft:translucent', hsd_icon.img)

    # reception_counter
    rc_front = Canvas(16, 16)
    metal(rc_front, CLINICAL_WHITE, 0, 0, 15, 15, 'rc-f', base=3, scratches=0.02)
    rc_front.rect(0, 0, 15, 2, BRUSHED_ALU[4])
    rc_front.hline(0, 15, 11, MINT_CERAMIC[3])
    rc_front.hline(0, 15, 12, MINT_CERAMIC[2])
    bevel(rc_front, CLINICAL_WHITE, 1, 3, 14, 10, 5, 1)
    write_tex('block/reception_counter', rc_front)
    write_hblock('reception_counter', {'f': f'{BLK}reception_counter', 't': f'{BLK}brushed_aluminum',
                                       's': f'{BLK}clinical_tile', 'd': f'{BLK}dark_iron'},
                 [box_el((0, 0, 1.5), (16, 2, 16), 'd', 'd', 'd', 'd'),
                  box_el((0, 2, 0.8), (16, 14, 16), 'f', 's', 't', 'd', uv=(0, 2, 16, 14)),
                  box_el((0, 14, 0), (16, 16, 16), 't', 't', 't', 't')])

    # hospital_ward_bed_head & hospital_ward_bed_foot
    bed_top = Canvas(16, 16)
    metal(bed_top, CLINICAL_WHITE, 0, 0, 15, 15, 'hwbed', base=4, scratches=0.02)
    bed_top.rect(2, 2, 13, 6, P.CALCITE[5])
    bed_top.rect(1, 8, 14, 15, SCRUB_BLUE[3])
    bed_top.hline(1, 14, 8, SCRUB_BLUE[5])
    write_tex('block/hospital_ward_bed', bed_top)
    write_hblock('hospital_ward_bed_head', {'b': f'{BLK}hospital_ward_bed', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 4, 1), (16, 11, 16), 'm', 'm', 'b', 'm'),
                  box_el((0, 11, 13), (16, 16, 16), 'm', 'm', 'm', 'm'),
                  box_el((1, 0, 1), (3, 4, 3), 'm', 'm', 'm', 'm'),
                  box_el((13, 0, 1), (15, 4, 3), 'm', 'm', 'm', 'm'),
                  box_el((1, 0, 13), (3, 4, 15), 'm', 'm', 'm', 'm'),
                  box_el((13, 0, 13), (15, 4, 15), 'm', 'm', 'm', 'm')])
    write_hblock('hospital_ward_bed_foot', {'b': f'{BLK}hospital_ward_bed', 'm': f'{BLK}brushed_aluminum',
                                            's': f'{BLK}scrub_blue_sheet'},
                 [box_el((0, 4, 0), (16, 11, 15), 'm', 'm', 's', 'm'),
                  box_el((0, 11, 0), (16, 14, 2), 'm', 'm', 'm', 'm'),
                  box_el((1, 0, 1), (3, 4, 3), 'm', 'm', 'm', 'm'),
                  box_el((13, 0, 1), (15, 4, 3), 'm', 'm', 'm', 'm'),
                  box_el((1, 0, 12), (3, 4, 14), 'm', 'm', 'm', 'm'),
                  box_el((13, 0, 12), (15, 4, 14), 'm', 'm', 'm', 'm')])
    scrub_sheet = Canvas(16, 16)
    metal(scrub_sheet, SCRUB_BLUE, 0, 0, 15, 15, 'scrub', base=3, scratches=0.02)
    write_tex('block/scrub_blue_sheet', scrub_sheet)

    # wheeled_gurney
    gurney_pad = Canvas(16, 16)
    metal(gurney_pad, P.IRON, 0, 0, 15, 15, 'gurney', base=1, scratches=0.03)
    bevel(gurney_pad, CLINICAL_WHITE, 1, 1, 14, 14, 4, 1)
    write_tex('block/wheeled_gurney', gurney_pad)
    write_hblock('wheeled_gurney', {'p': f'{BLK}wheeled_gurney', 'm': f'{BLK}brushed_aluminum', 'd': f'{BLK}dark_iron'},
                 [box_el((1, 9, 0), (15, 13, 16), 'm', 'm', 'p', 'm'),
                  box_el((1, 7, 1), (15, 9, 15), 'm', 'm', 'm', 'm'),
                  box_el((2, 2, 2), (4, 7, 4), 'm', 'm', 'm', 'm'),
                  box_el((12, 2, 2), (14, 7, 4), 'm', 'm', 'm', 'm'),
                  box_el((2, 2, 12), (4, 7, 14), 'm', 'm', 'm', 'm'),
                  box_el((12, 2, 12), (14, 7, 14), 'm', 'm', 'm', 'm'),
                  box_el((2, 0, 2), (4, 2, 4), 'd', 'd', 'd', 'd'),
                  box_el((12, 0, 2), (14, 2, 4), 'd', 'd', 'd', 'd'),
                  box_el((2, 0, 12), (4, 2, 14), 'd', 'd', 'd', 'd'),
                  box_el((12, 0, 12), (14, 2, 14), 'd', 'd', 'd', 'd')])

    # wheelchair
    write_hblock('wheelchair', {'s': f'{BLK}scrub_blue_sheet', 'm': f'{BLK}brushed_aluminum', 'd': f'{BLK}dark_iron'},
                 [box_el((4, 5, 4), (12, 7, 12), 's', 's', 's', 's'),
                  box_el((4, 7, 11), (12, 15, 13), 's', 's', 's', 's'),
                  box_el((3, 0, 4), (4, 8, 12), 'd', 'd', 'd', 'd'),
                  box_el((12, 0, 4), (13, 8, 12), 'd', 'd', 'd', 'd'),
                  box_el((3, 8, 5), (4, 10, 12), 'm', 'm', 'm', 'm'),
                  box_el((12, 8, 5), (13, 10, 12), 'm', 'm', 'm', 'm'),
                  box_el((4, 0, 2), (5, 3, 4), 'd', 'd', 'd', 'd'),
                  box_el((11, 0, 2), (12, 3, 4), 'd', 'd', 'd', 'd'),
                  box_el((4, 14, 12), (5, 16, 15), 'd', 'd', 'd', 'd'),
                  box_el((11, 14, 12), (12, 16, 15), 'd', 'd', 'd', 'd')])

    # waiting_bench
    write_hblock('waiting_bench', {'s': f'{BLK}scrub_blue_sheet', 'm': f'{BLK}brushed_aluminum', 'd': f'{BLK}dark_iron'},
                 [box_el((0, 6, 4), (16, 8, 12), 's', 's', 's', 's'),
                  box_el((0, 8, 11), (16, 15, 13), 's', 's', 's', 's'),
                  box_el((1, 4, 6), (15, 6, 10), 'd', 'd', 'd', 'd'),
                  box_el((2, 0, 5), (4, 6, 11), 'm', 'm', 'm', 'm'),
                  box_el((12, 0, 5), (14, 6, 11), 'm', 'm', 'm', 'm')])

    # xray_lightbox (on / off / broken)
    for st in ('on', 'off', 'broken'):
        xr = Canvas(16, 16)
        metal(xr, CLEAN_WHITE, 0, 0, 15, 15, 'xr', base=3, scratches=0.02)
        bevel(xr, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
        screen_bg = BIO_CYAN[5] if st == 'on' else (P.CHARCOAL[2] if st == 'off' else P.CHARCOAL[1])
        xr.rect(2, 2, 13, 12, screen_bg)
        # Chest radiograph ribs silhouette
        rib_c = P.CALCITE[5] if st == 'on' else P.IRON[3]
        xr.vline(7, 4, 10, rib_c)
        xr.vline(8, 4, 10, rib_c)
        for ry in (5, 7, 9):
            xr.hline(4, 6, ry, rib_c)
            xr.hline(9, 11, ry, rib_c)
        xr.put(13, 14, LED_GREEN[4] if st == 'on' else (LED_RED[3] if st == 'broken' else P.CHARCOAL[2]))
        if st == 'broken':
            xr.line(3, 2, 12, 11, P.CHARCOAL[0])
            xr.line(11, 3, 5, 10, P.CHARCOAL[0])
        write_tex(f'block/xray_lightbox_{st}', xr)
        write_json(f'models/block/xray_lightbox_{st}.json', block_model(
            {'f': f'{BLK}xray_lightbox_{st}', 'm': f'{BLK}brushed_aluminum'},
            [box_el((0.5, 1, 14), (15.5, 15, 16), 'f', 'm', 'm', 'm', uv=(0, 0, 16, 16))]))
    write_state_bs('xray_lightbox', 'state', ('on', 'off', 'broken'))
    write_json('models/item/xray_lightbox.json', item_block(f'{BLK}xray_lightbox_on'))

    # scrub_sink (hollowed stainless surgical trough + recessed genuine vanilla still water with biome tint)
    write_hblock('scrub_sink', {'m': f'{BLK}brushed_aluminum', 'd': f'{BLK}dark_iron',
                                'water': 'minecraft:block/water_still'},
                 [box_el((1, 0, 4), (3, 7, 6), 'd', 'd', 'd', 'd'),
                  box_el((13, 0, 4), (15, 7, 6), 'd', 'd', 'd', 'd'),
                  box_el((1, 0, 13), (3, 7, 15), 'd', 'd', 'd', 'd'),
                  box_el((13, 0, 13), (15, 7, 15), 'd', 'd', 'd', 'd'),
                  box_el((4.5, 3, 3.5), (6.5, 6.5, 4.5), 'm', 'm', 'm', 'm'),
                  box_el((9.5, 3, 3.5), (11.5, 6.5, 4.5), 'm', 'm', 'm', 'm'),
                  box_el((0, 7, 2), (16, 8.5, 14), 'm', 'm', 'm', 'm'),
                  box_el((0, 8.5, 2), (16, 12.5, 3.8), 'm', 'm', 'm', 'm'),
                  box_el((0, 8.5, 3.8), (2, 12.5, 14), 'm', 'm', 'm', 'm'),
                  box_el((14, 8.5, 3.8), (16, 12.5, 14), 'm', 'm', 'm', 'm'),
                  box_el((0, 7, 14), (16, 16, 16), 'm', 'm', 'm', 'm'),
                  # Two surgical gooseneck faucets
                  box_el((4, 12.5, 12.8), (5.2, 15.5, 14), 'm', 'm', 'm', 'm'),
                  box_el((4, 14.6, 9.2), (5.2, 15.6, 12.8), 'm', 'm', 'm', 'm'),
                  box_el((4, 13.6, 9.2), (5.2, 14.6, 10.2), 'd', 'd', 'd', 'd'),
                  box_el((10.8, 12.5, 12.8), (12, 15.5, 14), 'm', 'm', 'm', 'm'),
                  box_el((10.8, 14.6, 9.2), (12, 15.6, 12.8), 'm', 'm', 'm', 'm'),
                  box_el((10.8, 13.6, 9.2), (12, 14.6, 10.2), 'd', 'd', 'd', 'd'),
                  # Genuine tinted vanilla water plane recessed inside basin
                  {'from': [2, 11.2, 3.8], 'to': [14, 11.2, 14],
                   'faces': {'up': {'uv': [2, 4, 14, 14], 'texture': '#water', 'tintindex': 0}}}],
                 render_type='minecraft:translucent')

    # ward_curtain (walk-through pleated pale blue curtain)
    wc_tex = Canvas(16, 16)
    for x in range(16):
        col = SCRUB_BLUE[5 if x % 3 == 0 else (4 if x % 3 == 1 else 3)]
        wc_tex.vline(x, 0, 15, col)
    wc_tex.hline(0, 15, 0, BRUSHED_ALU[4])
    write_tex('block/ward_curtain', wc_tex)
    write_hblock('ward_curtain', {'c': f'{BLK}ward_curtain', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 15, 7), (16, 16, 9), 'm', 'm', 'm', 'm'),
                  box_el((0, 2, 7.5), (16, 15, 8.5), 'c', 'c', 'c', 'c', uv=(0, 0, 16, 16))])

    # morgue_locker (2 stainless drawers + latch handles)
    ml = Canvas(16, 16)
    metal(ml, GALV_STEEL, 0, 0, 15, 15, 'morgue', base=3, scratches=0.04)
    bevel(ml, GALV_STEEL, 1, 1, 14, 7, 5, 1)
    bevel(ml, GALV_STEEL, 1, 8, 14, 14, 5, 1)
    ml.rect(6, 3, 9, 4, P.CHARCOAL[1])
    ml.rect(6, 10, 9, 11, P.CHARCOAL[1])
    ml.put(12, 2, LED_GREEN[3])
    ml.put(12, 9, LED_GREEN[3])
    write_tex('block/morgue_locker', ml)
    write_hblock('morgue_locker', {'f': f'{BLK}morgue_locker', 's': f'{BLK}brushed_aluminum'},
                 [full_cube_el('f', 's', 's', 's')])

    # hospital_wayfinding_sign (4 pure graphical pictograms; zero red-cross emblems)
    def draw_hospital_sign(sym: str) -> Canvas:
        c = Canvas(16, 16)
        if sym == 'clinic':
            c.rect(0, 0, 15, 15, MINT_CERAMIC[5])
            bevel(c, MINT_CERAMIC, 0, 0, 15, 15, 3, 1)
            c.rect(6, 3, 9, 12, MINT_CERAMIC[1])
            c.rect(3, 6, 12, 9, MINT_CERAMIC[1])
        elif sym == 'pharmacy':
            c.rect(0, 0, 15, 15, CLINICAL_WHITE[5])
            bevel(c, SCRUB_BLUE, 0, 0, 15, 15, 4, 1)
            for k in range(5):
                c.rect(4 + k, 8 - k, 6 + k, 10 - k, SCRUB_BLUE[3] if k < 2 else BIO_CYAN[4])
        elif sym == 'biohazard':
            c.rect(0, 0, 15, 15, PVC_YELLOW[4])
            bevel(c, P.CHARCOAL, 0, 0, 15, 15, 2, 0)
            c.rect(7, 7, 8, 8, P.CHARCOAL[0])
            for cx, cy in ((7, 4), (4, 10), (11, 10)):
                c.rect(cx - 1, cy - 1, cx + 1, cy + 1, P.CHARCOAL[0])
                c.put(cx, cy, PVC_YELLOW[4])
        else:  # biolab cyan helix/flask glyph
            c.rect(0, 0, 15, 15, P.CHARCOAL[1])
            bevel(c, BIO_CYAN, 0, 0, 15, 15, 4, 1)
            c.rect(6, 3, 9, 5, BIO_CYAN[5])
            for y in range(6, 13):
                hw = 1 + (y - 6) // 2
                c.hline(7 - hw, 8 + hw, y, BIO_CYAN[4 if y < 10 else 5])
        return c

    for sym in ('clinic', 'pharmacy', 'biohazard', 'biolab'):
        write_tex(f'block/hospital_wayfinding_sign_{sym}', draw_hospital_sign(sym))
        write_json(f'models/block/hospital_wayfinding_sign_{sym}.json', block_model(
            {'s': f'{BLK}hospital_wayfinding_sign_{sym}', 'd': f'{BLK}brushed_aluminum'},
            [box_el((1, 2, 15), (15, 14, 16), 's', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('hospital_wayfinding_sign', 'symbol', ('clinic', 'pharmacy', 'biohazard', 'biolab'))
    write_json('models/item/hospital_wayfinding_sign.json', item_block(f'{BLK}hospital_wayfinding_sign_clinic'))

    # The wrecked ambulance: a vehicle as big as the real one, 2 x 3 x 5 cells (see _export_ambulance).
    _export_ambulance(write_tex, write_json)

    # ============================================================================================================
    # 2. QUARANTINE-WRAPPED BUILDING & DECON TUNNEL KIT
    # ============================================================================================================

    # quarantine_tarp (heavy ribbed yellow containment PVC sheet, closed & open)
    qt_tex = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = 0.45 if y in (3, 11) else (-0.2 if x % 4 == 0 else 0.0)
            qt_tex.put(x, y, ramp_at(PVC_YELLOW, 3.2 + rib + 0.3 * (h01('qt', x, y) - 0.5)))
    # Hazard band across lower third
    for x in range(16):
        for y in (12, 13):
            qt_tex.put(x, y, P.CHARCOAL[0] if ((x + y) // 2) % 2 == 0 else PVC_YELLOW[4])
    write_tex('block/quarantine_tarp', qt_tex)
    write_json('models/block/quarantine_tarp_closed.json', block_model(
        {'w': f'{BLK}quarantine_tarp', 'p': f'{BLK}brushed_aluminum'},
        [box_el((0, 0, 6.5), (16, 16, 9.5), 'w', 'w', 'w', 'w', uv=(0, 0, 16, 16)),
         box_el((0, 14.5, 6), (16, 16, 10), 'p', 'p', 'p', 'p')]))
    write_json('models/block/quarantine_tarp_open.json', block_model(
        {'w': f'{BLK}quarantine_tarp', 'p': f'{BLK}brushed_aluminum'},
        [box_el((0, 0, 6.5), (3, 16, 9.5), 'w', 'w', 'w', 'w'),
         box_el((13, 0, 6.5), (16, 16, 9.5), 'w', 'w', 'w', 'w'),
         box_el((0, 14.5, 6), (16, 16, 10), 'p', 'p', 'p', 'p')]))
    write_json('blockstates/quarantine_tarp.json', {
        'variants': {
            f'facing={f},open={op}': {
                'model': f'{BLK}quarantine_tarp_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/quarantine_tarp.json', item_block(f'{BLK}quarantine_tarp_closed'))

    # quarantine_tarp_roof
    write_hblock('quarantine_tarp_roof', {'w': f'{BLK}quarantine_tarp', 'p': f'{BLK}dark_iron'},
                 [box_el((0, 12, 0), (16, 16, 16), 'w', 'w', 'w', 'w', uv=(0, 0, 16, 16)),
                  box_el((1, 8, 7), (15, 12, 9), 'p', 'p', 'p', 'p')])

    # biohazard_banner_tarp
    bbt = Canvas(16, 16, fill=PVC_YELLOW[4])
    for x in range(16):
        bbt.put(x, 0, P.CHARCOAL[0] if (x // 2) % 2 == 0 else PVC_YELLOW[4])
        bbt.put(x, 1, P.CHARCOAL[0] if (x // 2) % 2 == 0 else PVC_YELLOW[4])
        bbt.put(x, 14, P.CHARCOAL[0] if (x // 2) % 2 == 0 else PVC_YELLOW[4])
        bbt.put(x, 15, P.CHARCOAL[0] if (x // 2) % 2 == 0 else PVC_YELLOW[4])
    bbt.rect(7, 7, 8, 8, P.CHARCOAL[0])
    for cx, cy in ((7, 4), (4, 10), (11, 10)):
        bbt.rect(cx - 1, cy - 1, cx + 1, cy + 1, P.CHARCOAL[0])
        bbt.put(cx, cy, PVC_YELLOW[4])
    write_tex('block/biohazard_banner_tarp', bbt)
    write_hblock('biohazard_banner_tarp', {'w': f'{BLK}biohazard_banner_tarp', 'p': f'{BLK}dark_iron'},
                 [box_el((0, 0, 6.5), (16, 16, 9.5), 'w', 'w', 'w', 'w', uv=(0, 0, 16, 16)),
                  box_el((0, 14.5, 6), (16, 16, 10), 'p', 'p', 'p', 'p')])

    # steel_scaffolding (cutout galvanized tubular frame + perforated top catwalk deck)
    scaf_side = Canvas(16, 16)
    # 4 corner verticals + X-brace
    scaf_side.rect(0, 0, 1, 15, GALV_STEEL[3])
    scaf_side.rect(14, 0, 15, 15, GALV_STEEL[3])
    scaf_side.rect(0, 0, 15, 1, GALV_STEEL[4])
    scaf_side.rect(0, 14, 15, 15, GALV_STEEL[2])
    for k in range(2, 14):
        scaf_side.put(k, k, GALV_STEEL[4])
        scaf_side.put(15 - k, k, GALV_STEEL[2])
    write_tex('block/steel_scaffolding_side', scaf_side)

    scaf_top = Canvas(16, 16)
    metal(scaf_top, GALV_STEEL, 0, 0, 15, 15, 'scaf-top', base=3, scratches=0.04)
    bevel(scaf_top, GALV_STEEL, 0, 0, 15, 15, 5, 1)
    for y in range(2, 14, 2):
        for x in range(2, 14, 2):
            scaf_top.put(x, y, (0, 0, 0, 0))
    write_tex('block/steel_scaffolding_top', scaf_top)
    write_json('models/block/steel_scaffolding.json', block_model(
        {'s': f'{BLK}steel_scaffolding_side', 't': f'{BLK}steel_scaffolding_top'},
        [box_el((0, 14, 0), (16, 16, 16), 's', 's', 't', 't', uv=(0, 0, 16, 16)),
         {'from': [0.5, 0, 0.5], 'to': [15.5, 14, 15.5], 'faces': {
             'north': fspec('s', [0, 0, 16, 14]),
             'south': fspec('s', [0, 0, 16, 14]),
             'east': fspec('s', [0, 0, 16, 14]),
             'west': fspec('s', [0, 0, 16, 14]),
         }}],
        render_type='minecraft:cutout'))
    write_cube_bs('steel_scaffolding')
    write_json('models/item/steel_scaffolding.json', item_block(f'{BLK}steel_scaffolding'))

    # decon_shower_frame (walk-through yellow decontamination arch with spray nozzles)
    decon_tex = Canvas(16, 16)
    metal(decon_tex, PVC_YELLOW, 0, 0, 15, 15, 'decon', base=3, scratches=0.03)
    write_tex('block/decon_yellow', decon_tex)
    write_hblock('decon_shower_frame', {'y': f'{BLK}decon_yellow', 'm': f'{BLK}brushed_aluminum', 'c': f'{BLK}bio_cyan_panel'},
                 [box_el((0, 0, 5), (2, 16, 11), 'y', 'y', 'y', 'y'),
                  box_el((14, 0, 5), (16, 16, 11), 'y', 'y', 'y', 'y'),
                  box_el((0, 14, 4), (16, 16, 12), 'y', 'y', 'y', 'y'),
                  box_el((4, 13, 7), (6, 14, 9), 'm', 'm', 'm', 'c'),
                  box_el((10, 13, 7), (12, 14, 9), 'm', 'm', 'm', 'c'),
                  box_el((2, 7, 7), (3, 9, 9), 'm', 'c', 'm', 'm'),
                  box_el((13, 7, 7), (14, 9, 9), 'm', 'c', 'm', 'm')])

    # quarantine_strip_curtain (translucent yellow overlapping PVC strips)
    qsc = Canvas(16, 16)
    for x in range(16):
        col = (240, 204, 72, 168) if x % 4 in (1, 2) else (196, 158, 36, 132)
        if x % 4 == 0:
            col = (80, 62, 16, 95)
        for y in range(1, 16):
            qsc.put(x, y, col)
    write_tex('block/quarantine_strip_curtain', qsc)
    write_hblock('quarantine_strip_curtain', {'s': f'{BLK}quarantine_strip_curtain', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 15, 6.5), (16, 16, 9.5), 'm', 'm', 'm', 'm'),
                  box_el((0, 0, 7.5), (16, 15, 8.5), 's', 's', 's', 's', uv=(0, 0, 16, 16))],
                 render_type='minecraft:translucent')

    # hepa_air_scrubber (on / off / broken)
    for st in ('on', 'off', 'broken'):
        hs = Canvas(16, 16)
        metal(hs, PVC_YELLOW, 0, 0, 15, 15, 'hepa', base=3, scratches=0.04)
        bevel(hs, PVC_YELLOW, 0, 0, 15, 15, 5, 1)
        hs.rect(2, 2, 13, 9, P.CHARCOAL[1])
        for ry in range(3, 9, 2):
            hs.hline(3, 12, ry, GALV_STEEL[2 if st == 'broken' else 4])
        hs.rect(2, 11, 6, 13, P.CHARCOAL[0])
        hs.put(3, 12, LED_GREEN[4] if st == 'on' else (LED_RED[3] if st == 'broken' else P.CHARCOAL[2]))
        hs.put(5, 12, BIO_CYAN[5] if st == 'on' else P.CHARCOAL[2])
        if st == 'broken':
            soft_weather(hs, 0, 0, 15, 15, P.CHARCOAL[0], 0.3, 0.4, 'hepa-brk', from_top=True)
        write_tex(f'block/hepa_air_scrubber_{st}', hs)
        write_json(f'models/block/hepa_air_scrubber_{st}.json', block_model(
            {'f': f'{BLK}hepa_air_scrubber_{st}', 'y': f'{BLK}decon_yellow', 'd': f'{BLK}dark_iron'},
            [box_el((1, 1, 2), (15, 13, 14), 'f', 'y', 'y', 'd', uv=(0, 0, 16, 16)),
             box_el((2, 0, 3), (4, 1, 5), 'd', 'd', 'd', 'd'),
             box_el((12, 0, 3), (14, 1, 5), 'd', 'd', 'd', 'd'),
             box_el((2, 0, 11), (4, 1, 13), 'd', 'd', 'd', 'd'),
             box_el((12, 0, 11), (14, 1, 13), 'd', 'd', 'd', 'd')]))
    write_state_bs('hepa_air_scrubber', 'state', ('on', 'off', 'broken'))
    write_json('models/item/hepa_air_scrubber.json', item_block(f'{BLK}hepa_air_scrubber_on'))

    # retractable_belt_post
    write_hblock('retractable_belt_post', {'y': f'{BLK}decon_yellow', 'd': f'{BLK}dark_iron'},
                 [box_el((4, 0, 4), (12, 2, 12), 'd', 'd', 'd', 'd'),
                  box_el((7, 2, 7), (9, 13, 9), 'y', 'y', 'y', 'y'),
                  box_el((6.5, 13, 6.5), (9.5, 16, 9.5), 'd', 'd', 'd', 'd'),
                  box_el((0, 13.5, 7.5), (7, 15.5, 8.5), 'y', 'y', 'y', 'y')])

    # caution_a_frame (molded yellow biohazard A-frame board; valid +/-22.5 degree tilt)
    caf = Canvas(16, 16)
    metal(caf, PVC_YELLOW, 0, 0, 15, 15, 'caf', base=4, scratches=0.02)
    bevel(caf, PVC_YELLOW, 0, 0, 15, 15, 5, 1)
    # Handle cutout slot at top
    caf.rect(5, 1, 10, 2, P.CHARCOAL[1])
    # Biohazard trefoil emblem in center
    caf.rect(7, 8, 8, 9, P.CHARCOAL[0])
    for cx, cy in ((7, 5), (4, 10), (11, 10)):
        caf.rect(cx - 1, cy - 1, cx + 1, cy + 1, P.CHARCOAL[0])
        caf.put(cx, cy, PVC_YELLOW[4])
    # Black & yellow hazard chevrons along bottom band
    for x in range(1, 15):
        caf.put(x, 13, P.CHARCOAL[0] if (x // 2) % 2 == 0 else PVC_YELLOW[4])
        caf.put(x, 14, P.CHARCOAL[0] if ((x + 1) // 2) % 2 == 0 else PVC_YELLOW[4])
    write_tex('block/caution_a_frame', caf)
    write_hblock('caution_a_frame', {'s': f'{BLK}caution_a_frame', 'y': f'{BLK}decon_yellow', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 0.2, 6.8), (13, 14.2, 7.9), 's', 'y', 'y', 'y', uv=(0, 0, 16, 16))
                  | {'rotation': {'origin': [8, 14, 8], 'axis': 'x', 'angle': 22.5}},
                  box_el((3, 0.2, 8.1), (13, 14.2, 9.2), 's', 'y', 'y', 'y', uv=(0, 0, 16, 16))
                  | {'rotation': {'origin': [8, 14, 8], 'axis': 'x', 'angle': -22.5}},
                  box_el((3.2, 5, 5.2), (4.0, 5.8, 10.8), 'd', 'd', 'd', 'd'),
                  box_el((12.0, 5, 5.2), (12.8, 5.8, 10.8), 'd', 'd', 'd', 'd')])

    # quarantine_notice_board
    qnb = Canvas(16, 16)
    bevel(qnb, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
    qnb.rect(1, 1, 14, 14, P.CHARCOAL[1])
    qnb.rect(2, 2, 13, 4, PVC_YELLOW[4])
    qnb.rect(2, 6, 7, 12, CLINICAL_WHITE[4])
    qnb.rect(9, 6, 13, 10, CLINICAL_WHITE[5])
    qnb.hline(3, 6, 8, P.CHARCOAL[2])
    qnb.hline(3, 6, 10, MED_RED[3])
    qnb.rect(10, 7, 12, 9, PVC_YELLOW[4])
    write_tex('block/quarantine_notice_board', qnb)
    write_hblock('quarantine_notice_board', {'f': f'{BLK}quarantine_notice_board', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 1, 14), (16, 15, 16), 'f', 'm', 'm', 'm', uv=(0, 0, 16, 16))])

    # ============================================================================================================
    # 3. RESIDENT EVIL UNDERGROUND BIO-LABORATORY CLEANROOM KIT
    # ============================================================================================================

    # cleanroom_wall_panel (modular titanium-white seamless panel with thin silver seam)
    cwp = Canvas(16, 16)
    metal(cwp, CLEAN_WHITE, 0, 0, 15, 15, 'cwp', base=4, scratches=0.01)
    bevel(cwp, CLEAN_WHITE, 0, 0, 15, 15, 5, 2)
    cwp.vline(8, 0, 15, CLEAN_WHITE[2])
    cwp.put(2, 2, BRUSHED_ALU[2])
    cwp.put(13, 2, BRUSHED_ALU[2])
    cwp.put(2, 13, BRUSHED_ALU[2])
    cwp.put(13, 13, BRUSHED_ALU[2])
    write_tex('block/cleanroom_wall_panel', cwp)
    write_json('models/block/cleanroom_wall_panel.json', block_model(
        {'w': f'{BLK}cleanroom_wall_panel'}, [full_cube_el('w', 'w', 'w', 'w')]))
    write_cube_bs('cleanroom_wall_panel')
    write_json('models/item/cleanroom_wall_panel.json', item_block(f'{BLK}cleanroom_wall_panel'))

    # cleanroom_dado_panel (upper white panel + sleek brushed aluminum & glowing cyan trim dado band)
    cdp = Canvas(16, 16)
    metal(cdp, CLEAN_WHITE, 0, 0, 15, 8, 'cdp-top', base=4, scratches=0.01)
    cdp.hline(0, 15, 9, BIO_CYAN[4])
    cdp.hline(0, 15, 10, BIO_CYAN[2])
    metal(cdp, BRUSHED_ALU, 0, 11, 15, 15, 'cdp-bot', base=3, scratches=0.01)
    cdp.hline(0, 15, 15, BRUSHED_ALU[1])
    write_tex('block/cleanroom_dado_panel', cdp)
    write_json('models/block/cleanroom_dado_panel.json', block_model(
        {'side': f'{BLK}cleanroom_dado_panel', 'top': f'{BLK}cleanroom_wall_panel'},
        [full_cube_el('side', 'side', 'top', 'top')]))
    write_cube_bs('cleanroom_dado_panel')
    write_json('models/item/cleanroom_dado_panel.json', item_block(f'{BLK}cleanroom_dado_panel'))

    # bio_cyan_panel helper texture for accents
    bcp = Canvas(16, 16)
    metal(bcp, BIO_CYAN, 0, 0, 15, 15, 'bcp', base=3, scratches=0.02)
    write_tex('block/bio_cyan_panel', bcp)

    # cleanroom_floor_tile (bright white epoxy floor with crisp micro-grid & subtle specular edge)
    cft = Canvas(16, 16)
    _ceramic_grid(cft, CLEAN_WHITE, BRUSHED_ALU[2], 0, 0, 15, 15, 8, 8, 'cft')
    write_tex('block/cleanroom_floor_tile', cft)
    write_json('models/block/cleanroom_floor_tile.json', block_model(
        {'t': f'{BLK}cleanroom_floor_tile'}, [full_cube_el('t', 't', 't', 't')]))
    write_cube_bs('cleanroom_floor_tile')
    write_json('models/item/cleanroom_floor_tile.json', item_block(f'{BLK}cleanroom_floor_tile'))

    # cleanroom_light_panel (on / off / broken)
    for st in ('on', 'off', 'broken'):
        clp = Canvas(16, 16)
        bevel(clp, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
        face = CLEAN_WHITE[5] if st == 'on' else (CLEAN_WHITE[1] if st == 'off' else CLEAN_WHITE[2])
        clp.rect(2, 2, 13, 13, face)
        if st == 'on':
            clp.rect(4, 4, 11, 11, BIO_CYAN[5])
        elif st == 'broken':
            clp.line(2, 3, 12, 12, P.CHARCOAL[0])
            clp.rect(4, 4, 8, 8, P.CHARCOAL[1])
        write_tex(f'block/cleanroom_light_panel_{st}', clp)
        write_json(f'models/block/cleanroom_light_panel_{st}.json', block_model(
            {'f': f'{BLK}cleanroom_light_panel_{st}', 'm': f'{BLK}brushed_aluminum'},
            [box_el((1, 14, 1), (15, 16, 15), 'm', 'm', 'm', 'f', uv=(0, 0, 16, 16))]))
    write_state_bs('cleanroom_light_panel', 'state', ('on', 'off', 'broken'))
    write_json('models/item/cleanroom_light_panel.json', item_block(f'{BLK}cleanroom_light_panel_on'))

    # cleanroom_airlock_door (2x3 BulkheadDoorBlock.TwoByThree with armored cyan glass & white steel frame)
    ca_frame = Canvas(16, 16)
    metal(ca_frame, CLEAN_WHITE, 0, 0, 15, 15, 'ca-fr', base=4, scratches=0.01)
    bevel(ca_frame, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
    write_tex('block/cleanroom_airlock_frame', ca_frame)

    ca_glass = Canvas(16, 16, fill=AIRLOCK_GLASS)
    ca_glass.hline(0, 15, 0, BRUSHED_ALU[4])
    ca_glass.hline(0, 15, 15, BRUSHED_ALU[1])
    for k in range(3, 11):
        ca_glass.put(k, 13 - k, (218, 250, 255, 190))
    write_tex('block/cleanroom_airlock_glass', ca_glass)

    def ca_closed_els(side: str, row: str) -> list[dict]:
        els = [
            box_el((0, 0, 5.5), (2, 16, 10.5), 'fr', 'fr', 'fr', 'fr'),
            box_el((14, 0, 5.5), (16, 16, 10.5), 'fr', 'fr', 'fr', 'fr'),
        ]
        if row == 'bottom':
            els.append(box_el((2, 0, 5.5), (14, 12, 10.5), 'fr', 'fr', 'fr', 'fr'))
            els.append(box_el((2, 12, 6), (14, 16, 10), 'gl', 'gl', 'fr', 'fr', uv=(0, 0, 16, 16)))
            els.append(box_el((0, 1, 5.2), (16, 2.5, 10.8), 'cy', 'cy', 'cy', 'cy'))
        elif row == 'middle':
            els.append(box_el((2, 0, 6), (14, 16, 10), 'gl', 'gl', 'fr', 'fr', uv=(0, 0, 16, 16)))
            cx = (11, 14) if side == 'left' else (2, 5)
            els.append(box_el((cx[0], 5, 5.1), (cx[1], 11, 10.9), 'al', 'al', 'al', 'al'))
            els.append(box_el((cx[0] + 0.5, 7, 5.0), (cx[1] - 0.5, 9, 11.0), 'cy', 'cy', 'cy', 'cy'))
        else:
            els.append(box_el((2, 0, 6), (14, 12, 10), 'gl', 'gl', 'fr', 'fr', uv=(0, 0, 16, 16)))
            els.append(box_el((2, 12, 5.2), (14, 16, 10.8), 'fr', 'fr', 'fr', 'fr'))
            els.append(box_el((3, 13, 5.0), (13, 14.5, 11.0), 'cy', 'cy', 'cy', 'cy'))
        return els

    def ca_open_els(side: str, row: str) -> list[dict]:
        els = []
        if side == 'left':
            els.append(box_el((0, 0, 1), (3.5, 16, 15), 'fr', 'fr', 'fr', 'fr'))
            els.append(box_el((1, 0, 2), (2.5, 16, 14), 'gl', 'gl', 'fr', 'fr'))
        else:
            els.append(box_el((12.5, 0, 1), (16, 16, 15), 'fr', 'fr', 'fr', 'fr'))
            els.append(box_el((13.5, 0, 2), (15, 16, 14), 'gl', 'gl', 'fr', 'fr'))
        if row == 'top':
            els.append(box_el((0, 13.5, 5), (16, 16, 11), 'fr', 'fr', 'fr', 'fr'))
        elif row == 'bottom':
            els.append(box_el((0, 0, 5.5), (16, 1, 10.5), 'al', 'al', 'al', 'al'))
        return els

    ca_tex = {'fr': f'{BLK}cleanroom_airlock_frame', 'gl': f'{BLK}cleanroom_airlock_glass',
              'al': f'{BLK}brushed_aluminum', 'cy': f'{BLK}bio_cyan_panel'}
    for side in ('left', 'right'):
        for row in ('bottom', 'middle', 'top'):
            write_json(f'models/block/cleanroom_airlock_door_{side}_{row}_closed.json',
                       block_model(ca_tex, ca_closed_els(side, row), render_type='minecraft:translucent'))
            write_json(f'models/block/cleanroom_airlock_door_{side}_{row}_open.json',
                       block_model(ca_tex, ca_open_els(side, row), render_type='minecraft:translucent'))
    write_json('blockstates/cleanroom_airlock_door.json', {
        'variants': {
            f'facing={f},hinge={h},open={op},row={r}': {
                'model': f'{BLK}cleanroom_airlock_door_{h}_{r}_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west')
            for h in ('left', 'right')
            for op in ('false', 'true')
            for r in ('bottom', 'middle', 'top')
        }
    })
    write_tex('item/cleanroom_airlock_door', _make_bulkhead_icon(CLEAN_WHITE, BIO_CYAN[4], False))
    write_json('models/item/cleanroom_airlock_door.json', item_generated(f'{ITM}cleanroom_airlock_door'))

    # bio_specimen_tank (1x2 two-block-tall glass cylinder with suspended bio-specimen; on / off / broken)
    for st in ('on', 'off', 'broken'):
        liq_col = BIO_GLASS_ON if st == 'on' else (BIO_GLASS_OFF if st == 'off' else BIO_GLASS_SHATTER)
        glass_c = Canvas(16, 16, fill=liq_col)
        glass_c.vline(3, 0, 15, (215, 252, 255, 190 if st == 'on' else 95))
        if st == 'broken':
            for y in range(2, 13):
                for x in range(4, 12):
                    if h01('tank-hole', x, y) > 0.35:
                        glass_c.put(x, y, (0, 0, 0, 0))
            for k in range(3, 13):
                glass_c.put(k, k, P.CHARCOAL[1])
        write_tex(f'block/bio_specimen_glass_{st}', glass_c)

    spec_tex = Canvas(16, 16)
    metal(spec_tex, P.OLIVE, 0, 0, 15, 15, 'spec', base=2, scratches=0.05)
    for y in range(16):
        for x in range(16):
            if (x + y) % 5 == 0:
                spec_tex.put(x, y, LED_RED[2])
    write_tex('block/bio_specimen_core', spec_tex)

    tank_base = Canvas(16, 16)
    metal(tank_base, BRUSHED_ALU, 0, 0, 15, 15, 'tank-b', base=3, scratches=0.02)
    bevel(tank_base, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
    tank_base.rect(3, 5, 12, 11, P.CHARCOAL[1])
    tank_base.put(4, 7, BIO_CYAN[5])
    tank_base.put(6, 7, LED_GREEN[4])
    tank_base.put(11, 7, LED_RED[4])
    write_tex('block/bio_specimen_base', tank_base)

    for half in ('lower', 'upper'):
        for st in ('on', 'off', 'broken'):
            els = []
            if half == 'lower':
                els.extend([
                    box_el((1, 0, 1), (15, 4, 15), 'b', 'b', 'm', 'm', uv=(0, 0, 16, 16)),
                    box_el((1.5, 4, 1.5), (3, 16, 3), 'm', 'm', 'm', 'm'),
                    box_el((13, 4, 1.5), (14.5, 16, 3), 'm', 'm', 'm', 'm'),
                    box_el((1.5, 4, 13), (3, 16, 14.5), 'm', 'm', 'm', 'm'),
                    box_el((13, 4, 13), (14.5, 16, 14.5), 'm', 'm', 'm', 'm'),
                    box_el((2.2, 4, 2.2), (13.8, 16, 13.8), 'g', 'g', 'g', 'g', uv=(0, 0, 16, 16)),
                ])
                if st != 'broken':
                    els.append(box_el((5.5, 5, 5.5), (10.5, 16, 10.5), 's', 's', 's', 's'))
            else:
                els.extend([
                    box_el((1, 13, 1), (15, 16, 15), 'm', 'm', 'b', 'm', uv=(0, 0, 16, 16)),
                    box_el((1.5, 0, 1.5), (3, 13, 3), 'm', 'm', 'm', 'm'),
                    box_el((13, 0, 1.5), (14.5, 13, 3), 'm', 'm', 'm', 'm'),
                    box_el((1.5, 0, 13), (3, 13, 14.5), 'm', 'm', 'm', 'm'),
                    box_el((13, 0, 13), (14.5, 13, 14.5), 'm', 'm', 'm', 'm'),
                    box_el((2.2, 0, 2.2), (13.8, 13, 13.8), 'g', 'g', 'g', 'g', uv=(0, 0, 16, 16)),
                ])
                if st != 'broken':
                    els.append(box_el((5, 0, 5), (11, 10, 11), 's', 's', 's', 's'))
            write_json(f'models/block/bio_specimen_tank_{half}_{st}.json', block_model(
                {'b': f'{BLK}bio_specimen_base', 'm': f'{BLK}brushed_aluminum',
                 'g': f'{BLK}bio_specimen_glass_{st}', 's': f'{BLK}bio_specimen_core'},
                els, render_type='minecraft:translucent'))
    write_json('blockstates/bio_specimen_tank.json', {
        'variants': {
            f'facing={f},half={h},state={st}': {'model': f'{BLK}bio_specimen_tank_{h}_{st}', 'y': horizontal_y(f)}
            for f in ('north', 'east', 'south', 'west')
            for h in ('lower', 'upper')
            for st in ('on', 'off', 'broken')
        }
    })
    tank_icon = Canvas(16, 16)
    tank_icon.rect(4, 1, 11, 3, BRUSHED_ALU[4])
    tank_icon.rect(4, 13, 11, 15, BRUSHED_ALU[4])
    tank_icon.rect(5, 3, 10, 13, BIO_CYAN[3])
    tank_icon.rect(6, 5, 9, 11, P.OLIVE[3])
    tank_icon.vline(5, 4, 12, BIO_CYAN[5])
    outline(tank_icon, lambda x, y: (12, 22, 26, 255))
    write_tex('item/bio_specimen_tank', tank_icon)
    write_json('models/item/bio_specimen_tank.json', item_generated(f'{ITM}bio_specimen_tank'))

    # biosafety_cabinet (on / off / broken)
    for st in ('on', 'off', 'broken'):
        bs = Canvas(16, 16)
        metal(bs, CLEAN_WHITE, 0, 0, 15, 15, 'bsc', base=4, scratches=0.02)
        bevel(bs, CLEAN_WHITE, 0, 0, 15, 15, 5, 2)
        # Upper hood & illuminated glass work window
        bs.rect(2, 2, 13, 8, BIO_CYAN[5] if st == 'on' else P.CHARCOAL[1])
        bs.rect(3, 3, 12, 7, BIO_CYAN[4] if st == 'on' else P.CHARCOAL[2])
        bs.hline(2, 13, 9, BRUSHED_ALU[4])
        bs.put(12, 1, LED_GREEN[4] if st == 'on' else (LED_RED[3] if st == 'broken' else P.CHARCOAL[2]))
        if st == 'broken':
            bs.line(3, 3, 12, 8, P.CHARCOAL[0])
        write_tex(f'block/biosafety_cabinet_{st}', bs)
        write_json(f'models/block/biosafety_cabinet_{st}.json', block_model(
            {'f': f'{BLK}biosafety_cabinet_{st}', 'w': f'{BLK}cleanroom_wall_panel', 'm': f'{BLK}brushed_aluminum'},
            [box_el((1, 0, 2), (15, 7, 16), 'w', 'm', 'm', 'm'),
             box_el((1, 7, 1), (15, 16, 16), 'f', 'w', 'w', 'm', uv=(0, 0, 16, 16))]))
    write_state_bs('biosafety_cabinet', 'state', ('on', 'off', 'broken'))
    write_json('models/item/biosafety_cabinet.json', item_block(f'{BLK}biosafety_cabinet_on'))

    # bio_incubator (on / off / broken)
    for st in ('on', 'off', 'broken'):
        inc = Canvas(16, 16)
        metal(inc, CLEAN_WHITE, 0, 0, 15, 15, 'inc', base=4, scratches=0.02)
        bevel(inc, CLEAN_WHITE, 1, 1, 14, 14, 5, 1)
        inc.rect(3, 4, 12, 13, BIO_CYAN[4] if st == 'on' else P.CHARCOAL[1])
        inc.hline(3, 12, 8, BRUSHED_ALU[4])
        inc.rect(3, 1, 8, 2, LED_GREEN[4] if st == 'on' else (LED_RED[4] if st == 'broken' else P.CHARCOAL[2]))
        write_tex(f'block/bio_incubator_{st}', inc)
        write_json(f'models/block/bio_incubator_{st}.json', block_model(
            {'f': f'{BLK}bio_incubator_{st}', 'w': f'{BLK}cleanroom_wall_panel'},
            [box_el((1, 0, 1), (15, 16, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))]))
    write_state_bs('bio_incubator', 'state', ('on', 'off', 'broken'))
    write_json('models/item/bio_incubator.json', item_block(f'{BLK}bio_incubator_on'))

    # lab_centrifuge
    cf_tex = Canvas(16, 16)
    metal(cf_tex, CLEAN_WHITE, 0, 0, 15, 15, 'cent', base=4, scratches=0.02)
    cf_tex.rect(3, 2, 12, 6, BRUSHED_ALU[3])
    cf_tex.rect(3, 9, 8, 12, P.CHARCOAL[1])
    cf_tex.put(4, 10, BIO_CYAN[5])
    cf_tex.put(11, 10, LED_GREEN[4])
    write_tex('block/lab_centrifuge', cf_tex)
    write_hblock('lab_centrifuge', {'f': f'{BLK}lab_centrifuge', 'w': f'{BLK}cleanroom_wall_panel', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((2, 0, 2), (14, 7, 14), 'f', 'w', 'w', 'm', uv=(0, 0, 16, 16)),
                  box_el((3, 7, 3), (13, 11, 13), 'm', 'm', 'f', 'm', uv=(0, 0, 16, 16))])

    # lab_microscope_set (microscope + test tube rack)
    write_hblock('lab_microscope_set', {'w': f'{BLK}cleanroom_wall_panel', 'm': f'{BLK}brushed_aluminum',
                                        'c': f'{BLK}bio_cyan_panel', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 0, 4), (9, 1, 12), 'm', 'm', 'm', 'm'),
                  box_el((5, 1, 9), (7, 9, 11), 'w', 'w', 'w', 'w'),
                  box_el((4, 3, 5), (8, 4, 9), 'd', 'd', 'd', 'd'),
                  box_el((5, 8, 5), (7, 11, 10), 'w', 'w', 'w', 'w'),
                  box_el((5.2, 11, 6), (6.8, 14, 8), 'd', 'd', 'd', 'd'),
                  box_el((10, 0, 5), (14, 2, 11), 'm', 'm', 'm', 'm'),
                  box_el((10.5, 2, 6), (11.5, 6, 7), 'c', 'c', 'c', 'c'),
                  box_el((12.5, 2, 8), (13.5, 6, 9), 'c', 'c', 'c', 'c')])

    # cryo_dewar
    write_hblock('cryo_dewar', {'m': f'{BLK}brushed_aluminum', 'c': f'{BLK}bio_cyan_panel', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 0, 3), (13, 12, 13), 'm', 'm', 'm', 'd'),
                  box_el((3, 8, 2.9), (13, 10, 13.1), 'c', 'c', 'c', 'c'),
                  box_el((6, 12, 6), (10, 16, 10), 'm', 'm', 'd', 'm'),
                  box_el((4, 13, 4), (12, 14, 12), 'd', 'd', 'd', 'd')])

    # ============================================================================================================
    # 4. SEARCHABLE MEDICAL / FILE CONTAINERS & OVERRUN HORROR PROPS
    # ============================================================================================================

    # pharmacy_glass_cabinet (IndustrialShelfBlock: stocked / empty / collapsed)
    pg_stocked = Canvas(16, 16)
    metal(pg_stocked, CLEAN_WHITE, 0, 0, 15, 15, 'pg-s', base=4, scratches=0.01)
    bevel(pg_stocked, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
    for sy in (2, 7, 12):
        pg_stocked.rect(2, sy, 13, sy + 2, BIO_CYAN[1])
        for bx in (3, 6, 9, 11):
            pg_stocked.rect(bx, sy, bx + 1, sy + 2, MED_RED[4] if bx % 2 == 1 else BIO_CYAN[5])
    write_tex('block/pharmacy_cabinet_stocked', pg_stocked)

    pg_empty = Canvas(16, 16)
    metal(pg_empty, CLEAN_WHITE, 0, 0, 15, 15, 'pg-e', base=4, scratches=0.02)
    bevel(pg_empty, BRUSHED_ALU, 0, 0, 15, 15, 5, 1)
    for sy in (2, 7, 12):
        pg_empty.rect(2, sy, 13, sy + 2, P.CHARCOAL[1])
    write_tex('block/pharmacy_cabinet_empty', pg_empty)

    for cond in ('empty', 'stocked', 'collapsed'):
        tex_f = f'{BLK}pharmacy_cabinet_stocked' if cond == 'stocked' else f'{BLK}pharmacy_cabinet_empty'
        els = ([box_el((0, 0, 0), (16, 8, 16), 'f', 'w', 'm', 'm', uv=(0, 0, 16, 16))]
               if cond == 'collapsed'
               else [box_el((0, 0, 1), (16, 16, 16), 'f', 'w', 'w', 'm', uv=(0, 0, 16, 16))])
        write_json(f'models/block/pharmacy_glass_cabinet_{cond}.json', block_model(
            {'f': tex_f, 'w': f'{BLK}cleanroom_wall_panel', 'm': f'{BLK}brushed_aluminum'}, els))
    write_state_bs('pharmacy_glass_cabinet', 'condition', ('empty', 'stocked', 'collapsed'))
    write_json('models/item/pharmacy_glass_cabinet.json', item_block(f'{BLK}pharmacy_glass_cabinet_stocked'))

    # medical_refrigerator
    mr = Canvas(16, 16)
    metal(mr, CLEAN_WHITE, 0, 0, 15, 15, 'mref', base=4, scratches=0.02)
    bevel(mr, CLEAN_WHITE, 1, 1, 14, 14, 5, 1)
    mr.rect(3, 3, 11, 10, BIO_CYAN[4])
    mr.rect(12, 5, 13, 9, BRUSHED_ALU[4])
    mr.rect(3, 12, 12, 14, P.CHARCOAL[1])
    mr.put(4, 13, BIO_CYAN[5])
    mr.put(11, 13, LED_GREEN[4])
    write_tex('block/medical_refrigerator', mr)
    write_hblock('medical_refrigerator', {'f': f'{BLK}medical_refrigerator', 'w': f'{BLK}cleanroom_wall_panel'},
                 [box_el((1, 0, 1), (15, 16, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))])

    # crash_cart
    cc = Canvas(16, 16)
    metal(cc, MED_RED, 0, 0, 15, 15, 'crash', base=3, scratches=0.03)
    bevel(cc, MED_RED, 0, 0, 15, 15, 4, 1)
    for dy in (2, 5, 8, 11):
        cc.rect(2, dy, 13, dy + 1, BRUSHED_ALU[5])
        cc.hline(6, 9, dy, P.CHARCOAL[1])
    write_tex('block/crash_cart', cc)
    write_hblock('crash_cart', {'f': f'{BLK}crash_cart', 'w': f'{BLK}clinical_tile', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((1, 2, 2), (15, 14, 14), 'f', 'f', 'w', 'm', uv=(0, 0, 16, 16)),
                  box_el((2, 0, 3), (4, 2, 5), 'm', 'm', 'm', 'm'),
                  box_el((12, 0, 3), (14, 2, 5), 'm', 'm', 'm', 'm'),
                  box_el((2, 0, 11), (4, 2, 13), 'm', 'm', 'm', 'm'),
                  box_el((12, 0, 11), (14, 2, 13), 'm', 'm', 'm', 'm')])

    # medical_file_cabinet
    mfc = Canvas(16, 16)
    metal(mfc, GALV_STEEL, 0, 0, 15, 15, 'mfc', base=3, scratches=0.03)
    for dy in (1, 5, 9, 13):
        bevel(mfc, GALV_STEEL, 1, dy, 14, dy + 2, 5, 1)
        mfc.hline(6, 9, dy + 1, BRUSHED_ALU[5])
    write_tex('block/medical_file_cabinet', mfc)
    write_hblock('medical_file_cabinet', {'f': f'{BLK}medical_file_cabinet', 's': f'{BLK}brushed_aluminum'},
                 [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    # body_bag
    bb = Canvas(16, 16)
    metal(bb, P.CHARCOAL, 0, 0, 15, 15, 'bbag', base=1, scratches=0.05)
    bb.vline(7, 0, 15, GALV_STEEL[3])
    bb.rect(9, 4, 11, 6, PVC_YELLOW[4])
    write_tex('block/body_bag', bb)
    write_hblock('body_bag', {'b': f'{BLK}body_bag'},
                 [box_el((3, 0, 0), (13, 3, 16), 'b', 'b', 'b', 'b', uv=(0, 0, 16, 16)),
                  box_el((4, 3, 2), (12, 4, 14), 'b', 'b', 'b', 'b', uv=(0, 0, 16, 16))])

    # biohazard_bin
    bhb = Canvas(16, 16)
    metal(bhb, PVC_YELLOW, 0, 0, 15, 15, 'bhbin', base=3, scratches=0.03)
    bhb.hline(0, 15, 2, P.CHARCOAL[1])
    bhb.rect(7, 8, 8, 9, P.CHARCOAL[0])
    for cx, cy in ((7, 6), (5, 11), (10, 11)):
        bhb.rect(cx - 1, cy - 1, cx + 1, cy + 1, P.CHARCOAL[0])
    write_tex('block/biohazard_bin', bhb)
    write_hblock('biohazard_bin', {'f': f'{BLK}biohazard_bin', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 0, 3), (13, 13, 13), 'f', 'f', 'd', 'd', uv=(0, 0, 16, 16)),
                  box_el((2.5, 13, 2.5), (13.5, 15, 13.5), 'd', 'd', 'f', 'd')])

    # blood_decal (multipart noise-randomized + 4-way neighbor-connected dried splatter & drag smears)
    bld = Canvas(16, 16)
    # Q1 [0,0..8,8]: irregular coagulated puddle
    for y in range(8):
        for x in range(8):
            dx, dy = (x - 3.5) / 3.1, (y - 3.6) / 2.8
            d = dx * dx + dy * dy + 0.45 * (h01('bld-q1', x, y) - 0.5)
            if d < 0.85:
                bld.put(x, y, DRIED_BLOOD[0 if d < 0.35 else (1 if d < 0.65 else 2)])
    # Q2 [8,0..16,8]: directional arterial spatter droplets
    for x, y, tone in ((9, 2, 1), (10, 2, 0), (12, 1, 2), (13, 2, 1), (11, 4, 0), (12, 4, 1),
                       (14, 4, 2), (9, 5, 2), (10, 6, 1), (13, 6, 0), (14, 6, 2)):
        bld.put(x, y, DRIED_BLOOD[tone])
    # Q3 [0,8..8,16]: elongated smear / drag streak
    for y in range(8, 16):
        for x in range(1, 7):
            sw = abs(x - (3.4 + 0.6 * math.sin(y * 0.6)))
            if sw < 1.5 and h01('bld-q3', x, y) > 0.12:
                bld.put(x, y, DRIED_BLOOD[1 if sw < 0.7 else (2 if sw < 1.1 else 3)])
    # Q4 [8,8..16,16]: scattered fine droplets
    for x, y, tone in ((9, 9, 2), (11, 10, 1), (14, 9, 2), (10, 12, 0), (11, 12, 1),
                       (13, 12, 2), (9, 14, 3), (12, 14, 1), (14, 14, 2)):
        bld.put(x, y, DRIED_BLOOD[tone])
    write_tex('block/blood_decal', bld)

    bld_icon = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            dx, dy = (x - 7.5) / 5.2, (y - 7.5) / 4.6
            d = dx * dx + dy * dy + 0.50 * (h01('bld-ic', x // 2, y // 2) - 0.5)
            if d < 0.72:
                bld_icon.put(x, y, DRIED_BLOOD[0 if d < 0.3 else (1 if d < 0.55 else 2)])
            elif d < 0.96 and h01('bld-is', x, y) > 0.74:
                bld_icon.put(x, y, DRIED_BLOOD[2])
    write_tex('item/blood_decal', bld_icon)
    write_json('models/item/blood_decal.json', item_generated(f'{ITM}blood_decal'))

    def decal_quad(x0: float, z0: float, x1: float, z1: float, y: float, uv: tuple[int, int, int, int],
                   angle: float = 0.0) -> dict:
        el = {
            'from': [round(x0, 2), round(y, 3), round(z0, 2)],
            'to': [round(x1, 2), round(y + 0.03, 3), round(z1, 2)],
            'faces': {'up': fspec('b', list(uv)), 'down': fspec('b', list(uv))},
        }
        if angle:
            el['rotation'] = {'origin': [round((x0 + x1) * 0.5, 2), round(y, 3), round((z0 + z1) * 0.5, 2)],
                              'axis': 'y', 'angle': angle}
        return el

    uvs = ((0, 0, 8, 8), (8, 0, 16, 8), (0, 8, 8, 16), (8, 8, 16, 16))
    angles = (0.0, 22.5, -22.5, 45.0, -45.0)
    core_counts = {1: 3, 2: 5, 3: 7}
    for amt, count in core_counts.items():
        for var_idx, var in enumerate(('a', 'b', 'c')):
            els = []
            for k in range(count):
                s = f'blood-c-{amt}-{var}-{k}'
                w = 4.2 + 3.0 * h01(s, 'w')
                h = 4.2 + 3.0 * h01(s, 'h')
                cx = 4.0 + 8.0 * h01(s, 'cx')
                cz = 4.0 + 8.0 * h01(s, 'cz')
                x0 = max(1.0, min(15.0 - w, cx - w * 0.5))
                z0 = max(1.0, min(15.0 - h, cz - h * 0.5))
                uv = uvs[int(h01(s, 'uv') * len(uvs)) % len(uvs)]
                ang = angles[int(h01(s, 'ang') * len(angles)) % len(angles)]
                els.append(decal_quad(x0, z0, x0 + w, z0 + h, 0.02 + 0.015 * k, uv, ang))
            write_json(f'models/block/blood_decal_core_{amt}_{var}.json',
                       block_model({'b': f'{BLK}blood_decal'}, els, render_type='minecraft:cutout'))

    for var in ('a', 'b', 'c'):
        els = [
            decal_quad(3.5 + 2.5 * h01('be', var, 0), 0.0,
                       9.5 + 2.5 * h01('be', var, 1), 5.6 + 1.4 * h01('be', var, 2),
                       0.025, (0, 8, 8, 16), 0.0),
            decal_quad(2.0 + 2.0 * h01('be', var, 3), 0.2,
                       6.8 + 2.0 * h01('be', var, 4), 4.8 + 1.2 * h01('be', var, 5),
                       0.045, (0, 0, 8, 8), 22.5 if var != 'b' else -22.5),
            decal_quad(8.2 + 1.8 * h01('be', var, 6), 0.1,
                       13.2 + 1.2 * h01('be', var, 7), 4.6 + 1.4 * h01('be', var, 8),
                       0.065, (8, 0, 16, 8) if var != 'c' else (8, 8, 16, 16),
                       -22.5 if var == 'a' else 45.0),
        ]
        write_json(f'models/block/blood_decal_edge_{var}.json',
                   block_model({'b': f'{BLK}blood_decal'}, els, render_type='minecraft:cutout'))

    write_json('blockstates/blood_decal.json', {
        'multipart': [
            *[
                {
                    'when': {'amount': str(amt)},
                    'apply': [
                        {'model': f'{BLK}blood_decal_core_{amt}_{v}', **({'y': y} if y else {})}
                        for v in ('a', 'b', 'c')
                        for y in (0, 90, 180, 270)
                    ],
                }
                for amt in (1, 2, 3)
            ],
            *[
                {
                    'when': {dir_name: 'true'},
                    'apply': [
                        {'model': f'{BLK}blood_decal_edge_{v}', **({'y': y} if y else {})}
                        for v in ('a', 'b', 'c')
                    ],
                }
                for dir_name, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))
            ],
        ]
    })

    return written


# ================================================================================================================
# The wrecked ambulance
# ================================================================================================================

AMB_W, AMB_H, AMB_L = 32, 48, 80
"""The ambulance in pixels: across, up, nose to back. Hood to 20 high and 16 long, cab to 36 high and 34 back, box to 44."""


class _View:
    """One side of the ambulance as a picture, painted in the vehicle's own pixels (a, b): (z, y) on the sides, (x, y)
    at the front and back, (x, z) on top."""

    def __init__(self, w: int, h: int, col, row):
        self.c = Canvas(w, h)
        self.col, self.row = col, row

    def put(self, a: int, b: int, colour) -> None:
        self.c.put(self.col(a), self.row(b), colour)

    def rect(self, a0: int, a1: int, b0: int, b1: int, colour) -> None:
        for a in range(a0, a1 + 1):
            for b in range(b0, b1 + 1):
                self.put(a, b, colour)

    def sheet(self, a0: int, a1: int, b0: int, b1: int, seed: str, grime: bool = True) -> None:
        """White sheet metal, a little worn, darker toward the ground."""
        for a in range(a0, a1 + 1):
            for b in range(b0, b1 + 1):
                r = h01(seed, a, b)
                i = 4 if r < 0.82 else (5 if r < 0.9 else 3)
                if grime and b < 11 and h01(seed, 'grime', a, b) < 0.3 + 0.06 * (11 - b):
                    i = 2
                self.put(a, b, CLINICAL_WHITE[i])

    def frame(self, a0: int, a1: int, b0: int, b1: int, colour) -> None:
        for a in range(a0, a1 + 1):
            self.put(a, b0, colour)
            self.put(a, b1, colour)
        for b in range(b0, b1 + 1):
            self.put(a0, b, colour)
            self.put(a1, b, colour)

    def glass(self, a0: int, a1: int, b0: int, b1: int, seed: str, cracked: bool = False) -> None:
        self.frame(a0 - 1, a1 + 1, b0 - 1, b1 + 1, P.CHARCOAL[0])
        for a in range(a0, a1 + 1):
            for b in range(b0, b1 + 1):
                self.put(a, b, AIRLOCK_GLASS if h01(seed, a, b) < 0.85 else (150, 214, 230, 255))
        self.put(a0, b1, CLINICAL_WHITE[5])
        self.put(a0 + 1, b1, CLINICAL_WHITE[5])
        if cracked:
            mid = (a0 + a1) // 2
            for i in range(0, b1 - b0 + 1):
                self.put(mid + (i * 2) // 3 - 1, b1 - i, CLINICAL_WHITE[5])
            for i in range(0, (a1 - a0) // 2):
                self.put(mid + i, b0 + (b1 - b0) // 2 + (i % 2), CLINICAL_WHITE[4])

    def star_of_life(self, a: int, b: int, colour) -> None:
        """Six arms 60 degrees apart, one of them upright, 13 pixels across."""
        for t in range(-6, 7):
            for w in (-1, 0, 1):
                self.put(a + w, b + t, colour)
            dy = round(t * 0.577)
            for w in (-1, 0, 1):
                self.put(a + t, b + dy + w, colour)
                self.put(a + t, b - dy + w, colour)
        self.put(a, b, SCRUB_BLUE[5])


def _amb_side(right: bool) -> Canvas:
    v = _View(AMB_L, AMB_H, (lambda z: AMB_L - 1 - z) if right else (lambda z: z), lambda y: AMB_H - 1 - y)
    seed = 'amb-r' if right else 'amb-l'
    v.sheet(0, 15, 6, 19, seed)
    v.sheet(16, 33, 6, 35, seed)
    v.sheet(34, 79, 6, 43, seed)
    v.rect(0, 15, 19, 19, CLINICAL_WHITE[5])
    v.rect(16, 33, 35, 35, CLINICAL_WHITE[3])
    v.rect(34, 79, 43, 43, CLINICAL_WHITE[2])
    # skirt, stripes, wheel arches
    v.rect(0, 79, 6, 6, P.CHARCOAL[2])
    v.rect(0, 79, 14, 14, MED_RED[3])
    v.rect(0, 79, 15, 15, SCRUB_BLUE[2])
    v.rect(0, 79, 16, 17, SCRUB_BLUE[3])
    for z0 in (7, 59):
        v.rect(z0, z0 + 13, 6, 13, P.CHARCOAL[1])
    # cab: door seam, window, handle; the box's front edge
    v.rect(33, 33, 7, 34, CLINICAL_WHITE[2])
    v.glass(19, 30, 24, 33, seed + 'w', cracked=not right)
    v.rect(28, 29, 21, 21, BRUSHED_ALU[2])
    v.rect(34, 34, 7, 42, CLINICAL_WHITE[3])
    v.put(2, 11, PVC_YELLOW[4])
    v.put(2, 12, PVC_YELLOW[4])
    # the box: marker lights at its top corners, the Star of Life
    v.rect(35, 36, 40, 41, MED_RED[4])
    v.rect(77, 78, 40, 41, PVC_YELLOW[4])
    v.star_of_life(65, 31, SCRUB_BLUE[3])
    if right:
        # the side door the stretcher goes in by
        v.frame(37, 50, 7, 39, CLINICAL_WHITE[2])
        v.glass(40, 47, 28, 35, 'amb-sd')
        v.rect(48, 48, 22, 23, BRUSHED_ALU[2])
    else:
        # lockers
        v.frame(37, 50, 19, 36, CLINICAL_WHITE[2])
        v.rect(48, 49, 27, 27, BRUSHED_ALU[2])
        v.frame(37, 50, 8, 12, CLINICAL_WHITE[2])
    # a dent in the box
    v.rect(53, 55, 27, 28, CLINICAL_WHITE[2])
    return v.c



def _amb_front() -> Canvas:
    v = _View(AMB_W, AMB_H, lambda x: AMB_W - 1 - x, lambda y: AMB_H - 1 - y)
    v.sheet(0, 31, 6, 43, 'amb-f')
    v.rect(0, 31, 43, 43, CLINICAL_WHITE[2])
    # box front over the cab: warning lights
    v.rect(1, 5, 39, 41, MED_RED[4])
    v.rect(26, 30, 39, 41, MED_RED[4])
    v.rect(14, 17, 40, 41, PVC_YELLOW[4])
    # windshield
    v.rect(1, 30, 20, 21, P.CHARCOAL[2])
    v.glass(3, 28, 23, 33, 'amb-ws', cracked=True)
    v.rect(1, 30, 35, 35, CLINICAL_WHITE[3])
    # hood front: bumper, grille, headlights, indicators
    v.rect(1, 30, 19, 19, CLINICAL_WHITE[5])
    v.rect(1, 30, 6, 8, P.CHARCOAL[2])
    v.rect(1, 30, 8, 8, P.CHARCOAL[3])
    v.rect(11, 20, 10, 16, P.CHARCOAL[0])
    for y in (11, 13, 15):
        v.rect(12, 19, y, y, P.CHARCOAL[3])
    for x0 in (3, 24):
        v.frame(x0, x0 + 4, 12, 16, P.CHARCOAL[1])
        v.rect(x0 + 1, x0 + 3, 13, 15, (250, 244, 214, 255))
    v.rect(2, 3, 10, 10, PVC_YELLOW[4])
    v.rect(28, 29, 10, 10, PVC_YELLOW[4])
    return v.c


def _amb_back() -> Canvas:
    v = _View(AMB_W, AMB_H, lambda x: x, lambda y: AMB_H - 1 - y)
    v.sheet(0, 31, 6, 43, 'amb-b')
    v.rect(0, 31, 43, 43, CLINICAL_WHITE[2])
    v.rect(0, 31, 6, 7, P.CHARCOAL[2])
    v.rect(0, 31, 14, 14, MED_RED[3])
    v.rect(0, 31, 15, 15, SCRUB_BLUE[2])
    v.rect(0, 31, 16, 17, SCRUB_BLUE[3])
    v.frame(1, 15, 9, 41, CLINICAL_WHITE[2])
    v.frame(16, 30, 9, 41, CLINICAL_WHITE[2])
    v.rect(15, 15, 9, 41, P.CHARCOAL[2])
    v.glass(4, 12, 28, 37, 'amb-bw1')
    v.glass(19, 27, 28, 37, 'amb-bw2', cracked=True)
    v.rect(13, 14, 22, 22, BRUSHED_ALU[3])
    v.rect(17, 18, 22, 22, BRUSHED_ALU[3])
    for x0 in (0, 30):
        v.rect(x0, x0 + 1, 18, 23, MED_RED[4])
        v.rect(x0, x0 + 1, 24, 26, PVC_YELLOW[4])
        v.rect(x0, x0 + 1, 27, 27, CLINICAL_WHITE[5])
    v.rect(2, 4, 40, 41, MED_RED[4])
    v.rect(27, 29, 40, 41, MED_RED[4])
    v.rect(14, 17, 41, 41, PVC_YELLOW[4])
    return v.c


def _amb_top() -> Canvas:
    v = _View(AMB_W, AMB_L, lambda x: x, lambda z: z)
    v.sheet(1, 30, 0, 15, 'amb-t', grime=False)
    v.sheet(1, 30, 16, 33, 'amb-t', grime=False)
    v.sheet(0, 31, 34, 79, 'amb-t', grime=False)
    v.rect(1, 30, 0, 0, CLINICAL_WHITE[5])
    v.rect(15, 16, 1, 14, CLINICAL_WHITE[5])
    v.rect(0, 31, 34, 34, CLINICAL_WHITE[2])
    for z in (42, 58, 74):
        v.rect(0, 31, z, z, CLINICAL_WHITE[3])
    for x in (0, 31):
        v.rect(x, x, 34, 79, CLINICAL_WHITE[2])
    v.frame(10, 21, 67, 76, CLINICAL_WHITE[2])
    return v.c


def _amb_wheel() -> Canvas:
    c = Canvas(12, 12)
    for y in range(12):
        for x in range(12):
            r = math.hypot(x - 5.5, y - 5.5)
            if r <= 6.0:
                c.put(x, y, P.CHARCOAL[0] if r > 3.6 else (BRUSHED_ALU[1] if r > 1.6 else BRUSHED_ALU[3]))
    for x, y in ((5, 3), (8, 5), (6, 8), (3, 6)):
        c.put(x, y, P.CHARCOAL[2])
    return c


def _export_ambulance(write_tex, write_json) -> None:
    atlas = Atlas()
    atlas.place('left', _amb_side(False))
    atlas.place('right', _amb_side(True))
    atlas.place('front', _amb_front())
    atlas.place('back', _amb_back())
    atlas.place('top', _amb_top())
    atlas.place('wheel', _amb_wheel())
    for name, colour in (('underside', P.CHARCOAL[1]), ('tyre', P.CHARCOAL[0]), ('grey', BRUSHED_ALU[2]),
                         ('darkgrey', P.CHARCOAL[2]), ('black', P.CHARCOAL[0]), ('red', MED_RED[4]),
                         ('blue', SCRUB_BLUE[4])):
        atlas.place(name, Canvas(4, 4, fill=colour))
    write_tex('block/ambulance', atlas.canvas)
    particle = Canvas(16, 16)
    metal(particle, CLINICAL_WHITE, 0, 0, 15, 15, 'amb-p', base=4, scratches=0.04)
    write_tex('block/ambulance_particle', particle)

    boxes = [
        Box((1, 6, 0), (31, 20, 16), 'body', 'nweud'),        # hood
        Box((1, 6, 16), (31, 36, 34), 'body', 'nweud'),       # cab
        Box((0, 6, 34), (32, 44, 80), 'body', 'nsweud'),      # patient box
        Box((1, 6, -1), (31, 9, 0), 'darkgrey'),              # front bumper
        Box((3, 3, 6), (29, 6, 74), 'underside', 'nsewd'),    # chassis
        Box((3, 4, 80), (29, 7, 82), 'darkgrey'),             # rear step
        Box((-3, 23, 17), (1, 29, 18.5), 'black'),            # mirrors
        Box((31, 23, 17), (35, 29, 18.5), 'black'),
        Box((6, 36, 22), (26, 37, 26), 'darkgrey'),           # light bar
        Box((6, 37, 22), (15, 39, 26), 'red'),
        Box((17, 37, 22), (26, 39, 26), 'blue'),
        Box((8, 44, 50), (24, 47, 64), 'grey'),               # roof air conditioner
    ]
    for z0 in (8, 60):
        boxes.append(Box((-0.5, 0, z0), (3.5, 12, z0 + 12), 'decal:wheel', 'nsewd'))
        boxes.append(Box((28.5, 0, z0), (32.5, 12, z0 + 12), 'decal:wheel', 'nsewd'))
    export_vehicle(write_json, 'ambulance', (2, 3, 5), boxes, atlas, f'{BLK}ambulance', f'{BLK}ambulance_particle',
                   horizontal_y)

    # the item: the ambulance from the side, nose to the right
    icon = Canvas(16, 16)
    icon.rect(1, 3, 10, 11, CLINICAL_WHITE[4])
    icon.rect(11, 5, 13, 11, CLINICAL_WHITE[4])
    icon.rect(14, 8, 15, 11, CLINICAL_WHITE[4])
    icon.hline(1, 10, 3, CLINICAL_WHITE[2])
    icon.rect(11, 6, 13, 7, AIRLOCK_GLASS)
    icon.hline(1, 15, 9, SCRUB_BLUE[3])
    icon.hline(1, 15, 10, MED_RED[3])
    icon.vline(5, 4, 7, SCRUB_BLUE[3])
    icon.hline(4, 6, 5, SCRUB_BLUE[3])
    icon.rect(11, 4, 12, 4, MED_RED[4])
    icon.hline(1, 15, 12, P.CHARCOAL[2])
    for x0 in (2, 11):
        icon.rect(x0, 12, x0 + 2, 14, P.CHARCOAL[0])
        icon.put(x0 + 1, 13, BRUSHED_ALU[3])
    write_tex('item/ambulance', icon)
    write_json('models/item/ambulance.json', item_generated(f'{ITM}ambulance'))
