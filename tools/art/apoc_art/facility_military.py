"""apoc-facility Phase-1 military art generator: fortifications, 4 military containers, camp/ventilation,
power/comms/lighting, interiors, and overrun decals.

Deterministic 16x16 pixel art + Minecraft 1.21.1 JSON blockstates/models/mcmeta using shared soft painters from
``facility.py``. All signs use pure graphical pictograms (no text).
"""
from __future__ import annotations

import json
import math
from pathlib import Path
from PIL import Image

from . import palette as P
from .blocks import bevel, metal, planks, rivet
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
    soft_burlap,
    soft_stone,
    soft_weather,
)
from .px import Canvas, h01, mix


def make_sandbag_tex(damaged: bool = False) -> dict[str, Canvas]:
    ln, lt = P.LINEN, P.LEATHER
    top = Canvas(16, 16)
    soft_burlap(top, ln, 0, 0, 15, 15, 'sb-top', base=3.6, contrast=0.30)
    for x in range(16):
        top.put(x, 0, ramp_at(ln, 2.3))
        top.put(x, 15, ramp_at(ln, 2.0))
        top.put(x, 7, ramp_at(ln, 4.1))
        top.put(x, 8, ramp_at(ln, 4.1))
    for y in range(16):
        top.put(0, y, ramp_at(ln, 1.8))
        top.put(15, y, ramp_at(ln, 1.8))
        strap = mix(ln[3], lt[4], 0.48)
        top.put(2, y, strap)
        top.put(13, y, strap)

    side = Canvas(16, 16)
    soft_burlap(side, ln, 0, 0, 15, 15, 'sb-side', base=3.6, contrast=0.30)
    for x in range(16):
        side.put(x, 0, ramp_at(ln, 4.3))
        side.put(x, 15, ramp_at(ln, 1.7))
    for y in range(16):
        side.put(0, y, ramp_at(ln, 2.5))
        side.put(15, y, ramp_at(ln, 2.5))
    for y in range(1, 15):
        strap = mix(ln[3], lt[4], 0.45)
        side.put(2, y, strap)
        side.put(13, y, strap)
    if damaged:
        side.rect(5, 4, 10, 8, mix(P.GRIME[1], ln[1], 0.45))
        side.rect(6, 5, 9, 13, ramp_at(ln, 5.1))
        top.rect(5, 5, 10, 10, mix(P.GRIME[1], ln[1], 0.45))
    soft_weather(side, 0, 8, 15, 15, P.GRIME[1], 0.18, 0.18, 'sb-mud', from_top=False)

    end = Canvas(16, 16)
    soft_burlap(end, ln, 0, 0, 15, 15, 'sb-end', base=3.1, contrast=0.28)
    end.rect(6, 5, 9, 10, mix(lt[3], ln[2], 0.35))
    end.rect(7, 6, 8, 9, lt[4])
    return {'top': top, 'side': side, 'end': end}


def sandbag_elements(layers: int) -> list[dict]:
    els = []

    def add_bag(x0, y0, z0, x1, y1, z1, full_uv=(0, 0, 16, 16)):
        els.append(box_el((x0, y0, z0), (x1, y1 - 0.8, z1), 'side', 'end', 'top', 'top',
                          uv=full_uv, uv_top=full_uv, uv_side=(0, 0, 16, 16)))
        in_x = 0.6 if (x1 - x0) >= 6 else 0.3
        els.append(box_el((x0 + in_x, y1 - 0.8, z0 + 0.9), (x1 - in_x, y1, z1 - 0.9),
                          'side', 'end', 'top', 'top',
                          uv=(2, 0, 14, 4), uv_top=(1, 2, 15, 14), uv_side=(2, 0, 14, 4)))

    if layers >= 1:
        add_bag(0, 0, 2, 8, 5, 14)
        add_bag(8, 0, 2, 16, 5, 14)
    if layers >= 2:
        add_bag(0, 5, 2.5, 4, 10, 13.5, full_uv=(8, 0, 16, 16))
        add_bag(4, 5, 2.5, 12, 10, 13.5)
        add_bag(12, 5, 2.5, 16, 10, 13.5, full_uv=(0, 0, 8, 16))
    if layers >= 3:
        add_bag(0, 10, 3.2, 8, 14.5, 12.8)
        add_bag(8, 10, 3.2, 16, 14.5, 12.8)
    return els


def export(root: Path) -> list[Path]:
    assets, written, write_tex, write_json, write_horizontal_bs, write_cube_bs = asset_writers(root)

    def write_mcmeta(rel: str, obj: dict) -> None:
        p = assets / 'textures' / f'{rel}.png.mcmeta'
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(obj, indent=2) + '\n', encoding='utf-8')
        written.append(p)

    def write_strip_tex(rel: str, frames: list[Canvas], mcmeta: dict) -> None:
        strip = Image.new('RGBA', (16, 16 * len(frames)))
        for idx, frame in enumerate(frames):
            strip.paste(frame.img, (0, idx * 16))
        write_tex(rel, strip)
        write_mcmeta(rel, mcmeta)

    def write_state_bs(name: str, prop: str, values: tuple[str, ...]) -> None:
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'facing={f},{prop}={v}': {'model': f'{BLK}{name}_{v}', 'y': horizontal_y(f)}
                for f in ('north', 'east', 'south', 'west') for v in values
            }
        })

    # Shared helper canvas textures (referencing facility.py shared textures where appropriate)
    olive_plate = Canvas(16, 16)
    metal(olive_plate, P.OLIVE, 0, 0, 15, 15, 'mil-ol', base=3, scratches=0.04)
    bevel(olive_plate, P.OLIVE, 0, 0, 15, 15, 4, 1)
    write_tex('block/olive_plate', olive_plate)

    # ==================================================================================================================
    # 1. Field fortifications (13 blocks, softened burlap & concrete, gabion_barrier renamed)
    # ==================================================================================================================
    # 1.1 Sandbag
    for dmg, sfx in ((False, ''), (True, '_damaged')):
        sb = make_sandbag_tex(dmg)
        for tn, tc in sb.items():
            write_tex(f'block/sandbag{sfx}_{tn}', tc)
        for layers in (1, 2, 3):
            write_json(f'models/block/sandbag_{layers}{sfx}.json', block_model(
                {tn: f'{BLK}sandbag{sfx}_{tn}' for tn in sb}, sandbag_elements(layers)))
    write_json('blockstates/sandbag.json', {
        'variants': {
            f'damaged={dmg},facing={f},layers={l}': {
                'model': f'{BLK}sandbag_{l}' + ('_damaged' if dmg == 'true' else ''),
                'y': horizontal_y(f),
            }
            for dmg in ('false', 'true')
            for f in ('north', 'east', 'south', 'west')
            for l in (1, 2, 3)
        }
    })
    write_json('models/item/sandbag.json', item_block(f'{BLK}sandbag_3'))

    # 1.2 Gabion blast barrier (softer liner + cleaner 1px wire + soft gravel fill)
    liner = Canvas(16, 16)
    soft_burlap(liner, P.LINEN, 0, 0, 15, 15, 'gabion-liner', base=3.4, contrast=0.30)
    soft_weather(liner, 0, 6, 15, 15, P.GRIME[1], 0.16, 0.16, 'gabion-dirt', from_top=False)
    for g in (5, 10):
        for k in range(1, 15):
            liner.put(g, k, P.IRON[4] if h01('gwv', g, k) > 0.2 else mix(P.IRON[4], P.RUST[3], 0.4))
            liner.put(k, g, P.IRON[4] if h01('gwh', k, g) > 0.2 else mix(P.IRON[4], P.RUST[3], 0.4))
    bevel(liner, P.IRON, 0, 0, 15, 15, 4, 2)

    fill = Canvas(16, 16)
    soft_stone(fill, P.LINEN, 0, 0, 15, 15, 'gabion-fill', base=3.2, contrast=0.32)
    for py in range(2, 14, 2):
        for px in range(2, 14, 2):
            if h01('gp', px, py) > 0.45:
                col = ramp_at(P.TUFF, 3.0 + 1.2 * h01('gpc', px, py))
                fill.put(px, py, col)
                fill.put(px + 1, py, col)
    bevel(fill, P.LINEN, 1, 1, 14, 14, 4, 2)
    bevel(fill, P.IRON, 0, 0, 15, 15, 4, 2)
    write_tex('block/gabion_side', liner)
    write_tex('block/gabion_fill', fill)
    write_json('models/block/gabion_barrier.json', block_model(
        {'side': f'{BLK}gabion_side', 'fill': f'{BLK}gabion_fill', 'rim': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 0.5), (16, 14.5, 15.5), 'side', 'side', 'fill', 'fill', uv=(0, 0, 16, 16)),
            box_el((0, 14.5, 0.2), (16, 16, 1.5), 'rim', 'rim', 'rim', 'rim'),
            box_el((0, 14.5, 14.5), (16, 16, 15.8), 'rim', 'rim', 'rim', 'rim'),
            box_el((0, 0, 0), (1.5, 16, 1.5), 'rim', 'rim', 'rim', 'rim'),
            box_el((14.5, 0, 0), (16, 16, 1.5), 'rim', 'rim', 'rim', 'rim'),
            box_el((0, 0, 14.5), (1.5, 16, 16), 'rim', 'rim', 'rim', 'rim'),
            box_el((14.5, 0, 14.5), (16, 16, 16), 'rim', 'rim', 'rim', 'rim'),
        ]))
    write_horizontal_bs('gabion_barrier')
    write_json('models/item/gabion_barrier.json', item_block(f'{BLK}gabion_barrier'))

    # 1.3 Jersey barrier (soft vanilla-stone style concrete)
    jb_tex = Canvas(16, 16)
    soft_stone(jb_tex, CONCRETE, 0, 0, 15, 15, 'jb-soft', base=3.7, contrast=0.30)
    jb_tex.hline(0, 15, 0, CONCRETE[5])
    jb_tex.hline(0, 15, 13, mix(HAZARD[2], CONCRETE[3], 0.35))
    jb_tex.hline(0, 15, 14, mix(HAZARD[0], CONCRETE[2], 0.45))
    soft_weather(jb_tex, 0, 4, 15, 15, P.GRIME[1], 0.14, 0.18, 'jb-g', from_top=False)
    write_tex('block/jersey_barrier', jb_tex)
    write_json('models/block/jersey_barrier.json', block_model(
        {'c': f'{BLK}jersey_barrier'},
        [
            box_el((0, 0, 3), (16, 4, 13), 'c', 'c', 'c', 'c'),
            box_el((0, 4, 4.5), (16, 8, 11.5), 'c', 'c', 'c', 'c'),
            box_el((0, 8, 5.8), (16, 14, 10.2), 'c', 'c', 'c', 'c'),
        ]))
    write_horizontal_bs('jersey_barrier')
    write_json('models/item/jersey_barrier.json', item_block(f'{BLK}jersey_barrier'))

    # 1.4 Czech hedgehog
    write_json('models/block/czech_hedgehog.json', block_model(
        {'r': f'{BLK}rust_metal'},
        [
            {'from': [6.5, 0, 1], 'to': [9.5, 3, 15], 'rotation': {'origin': [8, 8, 8], 'axis': 'x', 'angle': 45},
             'faces': box_el((6.5, 6.5, 1), (9.5, 9.5, 15), 'r', 'r', 'r', 'r')['faces']},
            {'from': [1, 6.5, 6.5], 'to': [15, 9.5, 9.5], 'rotation': {'origin': [8, 8, 8], 'axis': 'z', 'angle': -45},
             'faces': box_el((1, 6.5, 6.5), (15, 9.5, 9.5), 'r', 'r', 'r', 'r')['faces']},
            {'from': [6.5, 1, 6.5], 'to': [9.5, 15, 9.5], 'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 45},
             'faces': box_el((6.5, 1, 6.5), (9.5, 15, 9.5), 'r', 'r', 'r', 'r')['faces']},
        ]))
    write_horizontal_bs('czech_hedgehog')
    write_json('models/item/czech_hedgehog.json', item_block(f'{BLK}czech_hedgehog'))

    # 1.5 Razor wire
    rw = Canvas(16, 16)
    for i in range(16):
        rw.put(i, i, P.IRON[4])
        rw.put(15 - i, i, P.IRON[3])
        if i % 3 == 0:
            rw.put(min(15, i + 1), i, P.IRON[6])
            rw.put(max(0, 14 - i), i, P.IRON[6])
    rw.hline(0, 15, 7, P.IRON[2])
    rw.hline(0, 15, 8, P.IRON[4])
    write_tex('block/razor_wire', rw)
    write_json('models/block/razor_wire.json', block_model(
        {'w': f'{BLK}razor_wire', 'p': f'{BLK}rust_metal'},
        [
            box_el((0.5, 0, 7.2), (2, 12, 8.8), 'p', 'p', 'p', 'p'),
            box_el((14, 0, 7.2), (15.5, 12, 8.8), 'p', 'p', 'p', 'p'),
            {'from': [0, 0, 8], 'to': [16, 12, 8], 'rotation': {'origin': [8, 6, 8], 'axis': 'x', 'angle': 22.5},
             'faces': {'north': fspec('w', [0, 0, 16, 16]), 'south': fspec('w', [0, 0, 16, 16])}},
            {'from': [0, 0, 8], 'to': [16, 12, 8], 'rotation': {'origin': [8, 6, 8], 'axis': 'x', 'angle': -22.5},
             'faces': {'north': fspec('w', [0, 0, 16, 16]), 'south': fspec('w', [0, 0, 16, 16])}},
        ],
        render_type='minecraft:cutout'))
    write_horizontal_bs('razor_wire')
    write_tex('item/razor_wire', rw)
    write_json('models/item/razor_wire.json', item_generated(f'{ITM}razor_wire'))

    # 1.6 Wire mesh fence
    mesh = Canvas(16, 16)
    for i in range(16):
        if i % 3 == 0:
            for j in range(16):
                mesh.put(i, j, P.IRON[4 if i % 6 == 0 else 2])
                mesh.put(j, i, P.IRON[4 if i % 6 == 0 else 2])
    mesh.hline(0, 15, 0, P.IRON[5])
    mesh.hline(0, 15, 15, P.IRON[2])
    write_tex('block/wire_mesh', mesh)
    write_json('models/block/wire_mesh_fence_post.json', block_model(
        {'p': f'{BLK}iron_frame'}, [box_el((7, 0, 7), (9, 16, 9), 'p', 'p', 'p', 'p')]))
    write_json('models/block/wire_mesh_fence_side.json', block_model(
        {'m': f'{BLK}wire_mesh', 'p': f'{BLK}iron_frame'},
        [
            {'from': [8, 0, 0], 'to': [8, 16, 8],
             'faces': {'east': fspec('m', [0, 0, 8, 16]), 'west': fspec('m', [8, 0, 16, 16])}},
            box_el((7.2, 14.5, 0), (8.8, 16, 8), 'p', 'p', 'p', 'p'),
        ],
        render_type='minecraft:cutout'))
    write_json('blockstates/wire_mesh_fence.json', {
        'multipart': [
            {'apply': {'model': f'{BLK}wire_mesh_fence_post'}},
            {'when': {'north': 'true'}, 'apply': {'model': f'{BLK}wire_mesh_fence_side'}},
            {'when': {'east': 'true'}, 'apply': {'model': f'{BLK}wire_mesh_fence_side', 'y': 90}},
            {'when': {'south': 'true'}, 'apply': {'model': f'{BLK}wire_mesh_fence_side', 'y': 180}},
            {'when': {'west': 'true'}, 'apply': {'model': f'{BLK}wire_mesh_fence_side', 'y': 270}},
        ]
    })
    write_tex('item/wire_mesh_fence', mesh)
    write_json('models/item/wire_mesh_fence.json', item_generated(f'{ITM}wire_mesh_fence'))

    # 1.7 Wire mesh top
    write_json('models/block/wire_mesh_top.json', block_model(
        {'m': f'{BLK}wire_mesh', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 7), (2, 4, 9), 'p', 'p', 'p', 'p'),
            box_el((14, 0, 7), (16, 4, 9), 'p', 'p', 'p', 'p'),
            {'from': [0, 3, 7], 'to': [16, 11, 9], 'rotation': {'origin': [8, 3, 8], 'axis': 'x', 'angle': -45},
             'faces': {'north': fspec('m', [0, 0, 16, 8]), 'south': fspec('m', [0, 0, 16, 8]),
                       'up': fspec('p', [0, 0, 16, 2]), 'down': fspec('p', [0, 0, 16, 2])}},
        ],
        render_type='minecraft:cutout'))
    write_horizontal_bs('wire_mesh_top')
    write_json('models/item/wire_mesh_top.json', item_block(f'{BLK}wire_mesh_top'))

    # 1.8 Barrier gate & pole
    pole_tex = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            pole_tex.put(x, y, LED_RED[3] if (x // 4) % 2 == 0 else P.CALCITE[5])
    write_tex('block/barrier_pole', pole_tex)

    gate_tex = Canvas(16, 16)
    metal(gate_tex, HAZARD, 0, 0, 15, 15, 'bg', base=3)
    bevel(gate_tex, HAZARD, 0, 0, 15, 15, 5, 1)
    gate_tex.rect(4, 3, 11, 6, P.CHARCOAL[1])
    gate_tex.hline(5, 10, 4, LED_RED[4])
    write_tex('block/barrier_gate', gate_tex)

    write_json('models/block/barrier_gate.json', block_model(
        {'g': f'{BLK}barrier_gate', 'd': f'{BLK}dark_iron', 'p': f'{BLK}barrier_pole'},
        [box_el((2, 0, 2), (14, 15, 14), 'g', 'g', 'd', 'd'),
         box_el((13.5, 9.5, 6), (16, 13.5, 10), 'p', 'd', 'p', 'p')]))
    write_json('models/block/barrier_gate_open.json', block_model(
        {'g': f'{BLK}barrier_gate', 'd': f'{BLK}dark_iron', 'p': f'{BLK}barrier_pole'},
        [box_el((2, 0, 2), (14, 15, 14), 'g', 'g', 'd', 'd'),
         box_el((13, 12, 6), (16, 16, 10), 'p', 'd', 'p', 'p')]))
    write_json('blockstates/barrier_gate.json', {
        'variants': {
            f'facing={f},open={op},powered={pw}': {
                'model': f'{BLK}barrier_gate' + ('_open' if op == 'true' else ''),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true') for pw in ('false', 'true')
        }
    })
    write_json('models/item/barrier_gate.json', item_block(f'{BLK}barrier_gate'))

    write_json('models/block/barrier_gate_pole.json', block_model(
        {'p': f'{BLK}barrier_pole'}, [box_el((0, 10, 6.5), (16, 13, 9.5), 'p', 'p', 'p', 'p')]))
    write_json('models/block/barrier_gate_pole_open.json', block_model(
        {'p': f'{BLK}barrier_pole'}, [box_el((0, 14, 6.5), (16, 16, 9.5), 'p', 'p', 'p', 'p')]))
    write_json('blockstates/barrier_gate_pole.json', {
        'variants': {
            f'facing={f},open={op}': {
                'model': f'{BLK}barrier_gate_pole' + ('_open' if op == 'true' else ''),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/barrier_gate_pole.json', item_block(f'{BLK}barrier_gate_pole'))

    # 1.9..1.12 Traffic barrier, warning block, ballistic shield wall, warning post
    write_json('models/block/traffic_barrier.json', block_model(
        {'h': f'{BLK}hazard', 'd': f'{BLK}dark_iron'},
        [box_el((2, 0, 5), (4, 14, 11), 'd', 'd', 'd', 'd'),
         box_el((12, 0, 5), (14, 14, 11), 'd', 'd', 'd', 'd'),
         box_el((0, 9, 6), (16, 13, 10), 'h', 'h', 'h', 'h'),
         box_el((0, 4, 6.5), (16, 7, 9.5), 'h', 'h', 'h', 'h')]))
    write_horizontal_bs('traffic_barrier')
    write_json('models/item/traffic_barrier.json', item_block(f'{BLK}traffic_barrier'))

    write_json('models/block/warning_block.json', block_model(
        {'all': f'{BLK}hazard'}, [full_cube_el('all', 'all', 'all', 'all')]))
    write_cube_bs('warning_block')
    write_json('models/item/warning_block.json', item_block(f'{BLK}warning_block'))

    write_json('models/block/ballistic_shield_wall.json', block_model(
        {'f': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'g': f'{BLK}glass_wire'},
        [box_el((0, 0, 6), (16, 9, 10), 'f', 'd', 'f', 'd'),
         box_el((0, 9, 6), (5, 16, 10), 'f', 'd', 'f', 'd'),
         box_el((11, 9, 6), (16, 16, 10), 'f', 'd', 'f', 'd'),
         box_el((5, 13, 6), (11, 16, 10), 'f', 'd', 'f', 'd'),
         box_el((5, 9, 7.2), (11, 13, 8.8), 'g', 'g', 'g', 'g'),
         box_el((1, 0, 3), (3, 1.5, 13), 'd', 'd', 'd', 'd'),
         box_el((13, 0, 3), (15, 1.5, 13), 'd', 'd', 'd', 'd')],
        render_type='minecraft:translucent'))
    write_horizontal_bs('ballistic_shield_wall')
    write_json('models/item/ballistic_shield_wall.json', item_block(f'{BLK}ballistic_shield_wall'))

    write_json('models/block/warning_post.json', block_model(
        {'h': f'{BLK}hazard', 'd': f'{BLK}dark_iron'},
        [box_el((4, 0, 4), (12, 2, 12), 'd', 'd', 'd', 'd'),
         box_el((6, 2, 6), (10, 16, 10), 'h', 'h', 'd', 'd')]))
    write_horizontal_bs('warning_post')
    write_json('models/item/warning_post.json', item_block(f'{BLK}warning_post'))

    # ==================================================================================================================
    # 2. Four New Military Containers (5 IDs — appearance & facing only)
    # ==================================================================================================================
    # 2.1 equipment_crate (olive-drab full crate with clasps, corner steel guards & grab handles)
    eq_front = Canvas(16, 16)
    metal(eq_front, P.OLIVE, 0, 0, 15, 15, 'eq-f', base=3, scratches=0.04)
    bevel(eq_front, P.OLIVE, 0, 0, 15, 15, 5, 1)
    eq_front.hline(0, 15, 3, P.OLIVE[1])
    eq_front.hline(0, 15, 4, P.OLIVE[5])
    for x0 in (3, 11):
        eq_front.rect(x0, 2, x0 + 1, 6, P.IRON[4])
        eq_front.hline(x0, x0 + 1, 5, P.IRON[1])
    for cx, cy in ((0, 0), (14, 0), (0, 14), (14, 14)):
        eq_front.rect(cx, cy, cx + 1, cy + 1, P.IRON[2])
    for px in (6, 7, 8, 9):
        eq_front.put(px, 10, HAZARD[3])
    eq_side = Canvas(16, 16)
    metal(eq_side, P.OLIVE, 0, 0, 15, 15, 'eq-s', base=3, scratches=0.04)
    bevel(eq_side, P.OLIVE, 0, 0, 15, 15, 5, 1)
    eq_side.hline(0, 15, 3, P.OLIVE[1])
    eq_side.rect(5, 7, 10, 9, P.IRON[2])
    eq_side.hline(6, 9, 8, P.IRON[5])
    eq_top = Canvas(16, 16)
    metal(eq_top, P.OLIVE, 0, 0, 15, 15, 'eq-t', base=4, scratches=0.03)
    bevel(eq_top, P.OLIVE, 0, 0, 15, 15, 5, 2)
    eq_top.rect(3, 5, 12, 10, P.OLIVE[2])
    bevel(eq_top, P.OLIVE, 3, 5, 12, 10, 5, 1)
    write_tex('block/equipment_crate_front', eq_front)
    write_tex('block/equipment_crate_side', eq_side)
    write_tex('block/equipment_crate_top', eq_top)
    write_json('models/block/equipment_crate.json', block_model(
        {'front': f'{BLK}equipment_crate_front', 'side': f'{BLK}equipment_crate_side',
         'top': f'{BLK}equipment_crate_top', 'l': f'{BLK}iron_frame'},
        [full_cube_el('front', 'side', 'top', 'side'),
         box_el((3, 10, -0.4), (5, 14, 0), 'l', 'l', 'l', 'l'),
         box_el((11, 10, -0.4), (13, 14, 0), 'l', 'l', 'l', 'l')]))
    write_horizontal_bs('equipment_crate')
    write_json('models/item/equipment_crate.json', item_block(f'{BLK}equipment_crate'))

    # 2.2 ammo_crate (stacked olive sheet-metal ammo cans)
    ammo_tex = Canvas(16, 16)
    metal(ammo_tex, P.OLIVE, 0, 0, 15, 15, 'ammo-c', base=3, scratches=0.04)
    bevel(ammo_tex, P.OLIVE, 0, 0, 15, 15, 5, 1)
    ammo_tex.hline(1, 14, 2, P.OLIVE[5])
    ammo_tex.hline(2, 13, 7, HAZARD[3])
    ammo_tex.rect(6, 4, 9, 6, P.IRON[4])
    write_tex('block/ammo_crate', ammo_tex)
    write_json('models/block/ammo_crate.json', block_model(
        {'a': f'{BLK}ammo_crate', 'o': f'{BLK}olive_plate', 'l': f'{BLK}iron_frame'},
        [
            box_el((0.5, 0, 1), (7.5, 7, 15), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((8.5, 0, 1), (15.5, 7, 15), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((1, 7, 0.5), (15, 13.5, 7.5), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((1, 7, 8.5), (15, 13.5, 15.5), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((4, 13.5, 3), (12, 14.3, 5), 'l', 'l', 'l', 'l'),
            box_el((4, 13.5, 11), (12, 14.3, 13), 'l', 'l', 'l', 'l'),
        ]))
    write_horizontal_bs('ammo_crate')
    write_json('models/item/ammo_crate.json', item_block(f'{BLK}ammo_crate'))

    # 2.3 weapon_case_left & weapon_case_right (2-long rifle case, 2 distinct block IDs)
    wc_tex = Canvas(16, 16)
    metal(wc_tex, P.CHARCOAL, 0, 0, 15, 15, 'wcase', base=3, scratches=0.03)
    for x in (4, 8, 12):
        wc_tex.vline(x, 1, 14, P.CHARCOAL[1])
        wc_tex.vline(x + 1, 1, 14, P.CHARCOAL[4])
    wc_tex.hline(0, 15, 4, P.OLIVE[2])
    wc_tex.hline(0, 15, 5, P.OLIVE[4])
    write_tex('block/weapon_case_body', wc_tex)
    write_json('models/block/weapon_case_right.json', block_model(
        {'b': f'{BLK}weapon_case_body', 'd': f'{BLK}dark_iron', 'l': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 3), (16, 6, 13), 'b', 'b', 'b', 'b'),
            box_el((0, 6, 2.8), (16, 8, 13.2), 'b', 'b', 'b', 'b'),
            box_el((0, 0, 2.6), (2.2, 8, 13.4), 'd', 'd', 'd', 'd'),
            box_el((4, 4, 2.4), (6, 7, 3.2), 'l', 'l', 'l', 'l'),
            box_el((13.5, 4.5, 1.8), (16, 6.2, 3), 'd', 'd', 'd', 'd'),
        ]))
    write_json('models/block/weapon_case_left.json', block_model(
        {'b': f'{BLK}weapon_case_body', 'd': f'{BLK}dark_iron', 'l': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 3), (16, 6, 13), 'b', 'b', 'b', 'b'),
            box_el((0, 6, 2.8), (16, 8, 13.2), 'b', 'b', 'b', 'b'),
            box_el((13.8, 0, 2.6), (16, 8, 13.4), 'd', 'd', 'd', 'd'),
            box_el((10, 4, 2.4), (12, 7, 3.2), 'l', 'l', 'l', 'l'),
            box_el((0, 4.5, 1.8), (2.5, 6.2, 3), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('weapon_case_left')
    write_horizontal_bs('weapon_case_right')
    write_json('models/item/weapon_case_left.json', item_block(f'{BLK}weapon_case_left'))
    write_json('models/item/weapon_case_right.json', item_block(f'{BLK}weapon_case_right'))

    # 2.4 transit_case (rugged sand/olive hard case with corner bumpers)
    tc_tex = Canvas(16, 16)
    soft_burlap(tc_tex, P.LINEN, 0, 0, 15, 15, 'tcase', base=2.4, contrast=0.16)
    for x in (4, 8, 12):
        tc_tex.vline(x, 3, 12, mix(P.LINEN[2], P.LINEN[1], 0.45))
        tc_tex.vline(x + 1, 3, 12, mix(P.LINEN[3], P.LINEN[4], 0.45))
    bevel(tc_tex, P.CHARCOAL, 0, 0, 15, 15, 3, 1)
    write_tex('block/transit_case', tc_tex)
    write_json('models/block/transit_case.json', block_model(
        {'t': f'{BLK}transit_case', 'd': f'{BLK}dark_iron', 'l': f'{BLK}iron_frame'},
        [
            box_el((1, 0, 2), (15, 8, 14), 't', 't', 't', 't'),
            box_el((0.8, 8, 1.8), (15.2, 10, 14.2), 't', 't', 't', 't'),
            box_el((0.6, 0, 1.6), (3, 10, 3.6), 'd', 'd', 'd', 'd'),
            box_el((13, 0, 1.6), (15.4, 10, 3.6), 'd', 'd', 'd', 'd'),
            box_el((0.6, 0, 12.4), (3, 10, 14.4), 'd', 'd', 'd', 'd'),
            box_el((13, 0, 12.4), (15.4, 10, 14.4), 'd', 'd', 'd', 'd'),
            box_el((4, 6, 1.4), (5.5, 9, 2.2), 'l', 'l', 'l', 'l'),
            box_el((10.5, 6, 1.4), (12, 9, 2.2), 'l', 'l', 'l', 'l'),
            box_el((5.5, 10, 6.5), (10.5, 11, 9.5), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('transit_case')
    write_json('models/item/transit_case.json', item_block(f'{BLK}transit_case'))

    # ==================================================================================================================
    # 3. Camp, shelter, cladding & ventilation (9 IDs)
    # ==================================================================================================================
    # 3.1 camouflage_net (solid canopy collision box + perforated cutout fringe)
    camo = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            v = h01('camo', x // 2, y // 2)
            col = P.OLIVE[3 if v < 0.45 else 2] if v < 0.72 else (P.TUFF[3] if v < 0.88 else P.WOOD[3])
            if (x * 5 + y * 3) % 11 == 0 and 1 <= x <= 14 and 1 <= y <= 14:
                col = (0, 0, 0, 0)
            camo.put(x, y, col)
    write_tex('block/camouflage_net', camo)
    write_json('models/block/camouflage_net.json', block_model(
        {'c': f'{BLK}camouflage_net', 'p': f'{BLK}olive_plate'},
        [
            box_el((0, 12.5, 0), (16, 16, 16), 'c', 'c', 'c', 'c'),
            box_el((0, 12, 7.5), (16, 12.5, 8.5), 'p', 'p', 'p', 'p'),
            box_el((0, 9.5, 0), (16, 12.5, 0.5), 'c', 'c', 'c', 'c'),
            box_el((0, 9.5, 15.5), (16, 12.5, 16), 'c', 'c', 'c', 'c'),
        ],
        render_type='minecraft:cutout'))
    write_horizontal_bs('camouflage_net')
    write_json('models/item/camouflage_net.json', item_block(f'{BLK}camouflage_net'))

    # 3.2 military_tent_roof
    tent_tex = Canvas(16, 16)
    soft_burlap(tent_tex, P.OLIVE, 0, 0, 15, 15, 'tent-cnv', base=3.4, contrast=0.25)
    tent_tex.hline(0, 15, 0, P.OLIVE[4])
    tent_tex.hline(0, 15, 15, P.OLIVE[1])
    write_tex('block/tent_canvas', tent_tex)
    write_json('models/block/military_tent_roof.json', block_model(
        {'t': f'{BLK}tent_canvas', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 8, 0), (16, 14, 16), 't', 't', 't', 't'),
            box_el((6, 14, 0), (10, 16, 16), 't', 't', 't', 't'),
            box_el((7.2, 7.2, 0), (8.8, 8.2, 16), 'p', 'p', 'p', 'p'),
        ]))
    write_horizontal_bs('military_tent_roof')
    write_json('models/item/military_tent_roof.json', item_block(f'{BLK}military_tent_roof'))

    # 3.3 military_tent_wall (closed & open parted curtains)
    tw_closed = Canvas(16, 16)
    soft_burlap(tw_closed, P.OLIVE, 0, 0, 15, 15, 'tw-c', base=3.2, contrast=0.25)
    tw_closed.vline(7, 1, 14, P.OLIVE[1])
    tw_closed.vline(8, 1, 14, P.OLIVE[4])
    tw_closed.rect(4, 3, 11, 7, P.OLIVE[2])
    bevel(tw_closed, P.OLIVE, 4, 3, 11, 7, 4, 1)
    write_tex('block/tent_wall', tw_closed)
    write_json('models/block/military_tent_wall_closed.json', block_model(
        {'w': f'{BLK}tent_wall', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 5.8), (1.2, 16, 10.2), 'p', 'p', 'p', 'p'),
            box_el((14.8, 0, 5.8), (16, 16, 10.2), 'p', 'p', 'p', 'p'),
        ]))
    write_json('models/block/military_tent_wall_open.json', block_model(
        {'w': f'{BLK}tent_wall', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 6), (3.5, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((12.5, 0, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 14, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 5.8), (1.2, 16, 10.2), 'p', 'p', 'p', 'p'),
            box_el((14.8, 0, 5.8), (16, 16, 10.2), 'p', 'p', 'p', 'p'),
        ]))
    write_json('blockstates/military_tent_wall.json', {
        'variants': {
            f'facing={f},open={op}': {
                'model': f'{BLK}military_tent_wall_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/military_tent_wall.json', item_block(f'{BLK}military_tent_wall_closed'))

    # 3.3b Desert camouflage net, tent roof & tent wall (sandy/khaki biome variants)
    sand_plate = Canvas(16, 16)
    soft_stone(sand_plate, P.LINEN, 0, 0, 15, 15, 'sp-d', base=2.6, contrast=0.22)
    write_tex('block/sand_plate', sand_plate)

    d_camo = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            v = h01('d-camo', x // 2, y // 2)
            col = P.LINEN[4 if v < 0.45 else 3] if v < 0.72 else (P.LEATHER[4] if v < 0.88 else P.WORK[5])
            if (x * 5 + y * 3) % 11 == 0 and 1 <= x <= 14 and 1 <= y <= 14:
                col = (0, 0, 0, 0)
            d_camo.put(x, y, col)
    write_tex('block/desert_camouflage_net', d_camo)
    write_json('models/block/desert_camouflage_net.json', block_model(
        {'c': f'{BLK}desert_camouflage_net', 'p': f'{BLK}sand_plate'},
        [
            box_el((0, 12.5, 0), (16, 16, 16), 'c', 'c', 'c', 'c'),
            box_el((0, 12, 7.5), (16, 12.5, 8.5), 'p', 'p', 'p', 'p'),
            box_el((0, 9.5, 0), (16, 12.5, 0.5), 'c', 'c', 'c', 'c'),
            box_el((0, 9.5, 15.5), (16, 12.5, 16), 'c', 'c', 'c', 'c'),
        ],
        render_type='minecraft:cutout'))
    write_horizontal_bs('desert_camouflage_net')
    write_json('models/item/desert_camouflage_net.json', item_block(f'{BLK}desert_camouflage_net'))

    d_tent = Canvas(16, 16)
    soft_burlap(d_tent, P.LINEN, 0, 0, 15, 15, 'dtent-cnv', base=4.0, contrast=0.24)
    d_tent.hline(0, 15, 0, P.LINEN[5])
    d_tent.hline(0, 15, 15, P.LINEN[2])
    write_tex('block/desert_tent_canvas', d_tent)
    write_json('models/block/desert_tent_roof.json', block_model(
        {'t': f'{BLK}desert_tent_canvas', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 8, 0), (16, 14, 16), 't', 't', 't', 't'),
            box_el((6, 14, 0), (10, 16, 16), 't', 't', 't', 't'),
            box_el((7.2, 7.2, 0), (8.8, 8.2, 16), 'p', 'p', 'p', 'p'),
        ]))
    write_horizontal_bs('desert_tent_roof')
    write_json('models/item/desert_tent_roof.json', item_block(f'{BLK}desert_tent_roof'))

    dtw_closed = Canvas(16, 16)
    soft_burlap(dtw_closed, P.LINEN, 0, 0, 15, 15, 'dtw-c', base=3.8, contrast=0.24)
    dtw_closed.vline(7, 1, 14, P.LINEN[2])
    dtw_closed.vline(8, 1, 14, P.LINEN[5])
    dtw_closed.rect(4, 3, 11, 7, P.LINEN[3])
    bevel(dtw_closed, P.LINEN, 4, 3, 11, 7, 5, 2)
    write_tex('block/desert_tent_wall', dtw_closed)
    write_json('models/block/desert_tent_wall_closed.json', block_model(
        {'w': f'{BLK}desert_tent_wall', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 5.8), (1.2, 16, 10.2), 'p', 'p', 'p', 'p'),
            box_el((14.8, 0, 5.8), (16, 16, 10.2), 'p', 'p', 'p', 'p'),
        ]))
    write_json('models/block/desert_tent_wall_open.json', block_model(
        {'w': f'{BLK}desert_tent_wall', 'p': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 6), (3.5, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((12.5, 0, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 14, 6), (16, 16, 10), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 5.8), (1.2, 16, 10.2), 'p', 'p', 'p', 'p'),
            box_el((14.8, 0, 5.8), (16, 16, 10.2), 'p', 'p', 'p', 'p'),
        ]))
    write_json('blockstates/desert_tent_wall.json', {
        'variants': {
            f'facing={f},open={op}': {
                'model': f'{BLK}desert_tent_wall_' + ('open' if op == 'true' else 'closed'),
                'y': horizontal_y(f),
            }
            for f in ('north', 'east', 'south', 'west') for op in ('false', 'true')
        }
    })
    write_json('models/item/desert_tent_wall.json', item_block(f'{BLK}desert_tent_wall_closed'))

    # 3.4 corrugated_sheet
    corr = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = x % 3
            idx = 4 if rib == 0 else (3 if rib == 1 else 2)
            corr.put(x, y, mix(P.OLIVE[idx], P.IRON[idx], 0.45))
    soft_weather(corr, 0, 0, 15, 15, P.RUST[2], 0.18, 0.25, 'corr-w', from_top=False)
    write_tex('block/corrugated_sheet', corr)
    write_json('models/block/corrugated_sheet.json', block_model(
        {'c': f'{BLK}corrugated_sheet', 'd': f'{BLK}dark_iron'},
        [box_el((0, 0, 6), (16, 16, 10), 'c', 'd', 'd', 'd')]))
    write_horizontal_bs('corrugated_sheet')
    write_json('models/item/corrugated_sheet.json', item_block(f'{BLK}corrugated_sheet'))

    # 3.5 weathered_concrete (soft stone texture)
    wcon = Canvas(16, 16)
    soft_stone(wcon, CONCRETE, 0, 0, 15, 15, 'wcon', base=3.3, contrast=0.38)
    wcon.hline(0, 15, 7, ramp_at(CONCRETE, 2.3))
    wcon.hline(0, 15, 8, ramp_at(CONCRETE, 3.9))
    soft_weather(wcon, 0, 8, 15, 15, P.VERDIGRIS[1], 0.22, 0.20, 'wcon-m', from_top=False)
    soft_weather(wcon, 0, 0, 15, 7, P.GRIME[1], 0.16, 0.18, 'wcon-g', from_top=True)
    write_tex('block/weathered_concrete', wcon)
    write_json('models/block/weathered_concrete.json', block_model(
        {'all': f'{BLK}weathered_concrete'}, [full_cube_el('all', 'all', 'all', 'all')]))
    write_cube_bs('weathered_concrete')
    write_json('models/item/weathered_concrete.json', item_block(f'{BLK}weathered_concrete'))

    # 3.5a weathered_concrete_slab / stairs / wall
    wc_tex_id = f'{BLK}weathered_concrete'
    wc_tex_map = {'bottom': wc_tex_id, 'side': wc_tex_id, 'top': wc_tex_id}
    write_json('models/block/weathered_concrete_slab.json', {'parent': 'minecraft:block/slab', 'textures': wc_tex_map})
    write_json('models/block/weathered_concrete_slab_top.json', {'parent': 'minecraft:block/slab_top', 'textures': wc_tex_map})
    write_json('blockstates/weathered_concrete_slab.json', {
        'variants': {
            'type=bottom': {'model': f'{BLK}weathered_concrete_slab'},
            'type=double': {'model': f'{BLK}weathered_concrete'},
            'type=top': {'model': f'{BLK}weathered_concrete_slab_top'},
        }
    })
    write_json('models/item/weathered_concrete_slab.json', item_block(f'{BLK}weathered_concrete_slab'))

    for suffix, parent in (('', 'minecraft:block/stairs'), ('_inner', 'minecraft:block/inner_stairs'), ('_outer', 'minecraft:block/outer_stairs')):
        write_json(f'models/block/weathered_concrete_stairs{suffix}.json', {'parent': parent, 'textures': wc_tex_map})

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
        else:  # outer_right
            sub, y = '_outer', (base_y + (0 if half == 'bottom' else 90)) % 360
        entry = {'model': f'{BLK}weathered_concrete_stairs{sub}'}
        if half == 'top':
            entry['x'] = 180
        if y:
            entry['y'] = y
        if half == 'top' or y:
            entry['uvlock'] = True
        return entry

    write_json('blockstates/weathered_concrete_stairs.json', {
        'variants': {
            f'facing={f},half={h},shape={sh}': stair_variant(f, h, sh)
            for f in ('east', 'west', 'south', 'north')
            for h in ('bottom', 'top')
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right')
        }
    })
    write_json('models/item/weathered_concrete_stairs.json', item_block(f'{BLK}weathered_concrete_stairs'))

    wall_map = {'wall': wc_tex_id}
    for suffix, parent in (('_post', 'minecraft:block/template_wall_post'),
                           ('_side', 'minecraft:block/template_wall_side'),
                           ('_side_tall', 'minecraft:block/template_wall_side_tall'),
                           ('_inventory', 'minecraft:block/wall_inventory')):
        write_json(f'models/block/weathered_concrete_wall{suffix}.json', {'parent': parent, 'textures': wall_map})
    write_json('blockstates/weathered_concrete_wall.json', {
        'multipart': [
            {'when': {'up': 'true'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_post'}},
            {'when': {'north': 'low'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side', 'uvlock': True}},
            {'when': {'east': 'low'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side', 'y': 90, 'uvlock': True}},
            {'when': {'south': 'low'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side', 'y': 180, 'uvlock': True}},
            {'when': {'west': 'low'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side', 'y': 270, 'uvlock': True}},
            {'when': {'north': 'tall'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side_tall', 'uvlock': True}},
            {'when': {'east': 'tall'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side_tall', 'y': 90, 'uvlock': True}},
            {'when': {'south': 'tall'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side_tall', 'y': 180, 'uvlock': True}},
            {'when': {'west': 'tall'}, 'apply': {'model': f'{BLK}weathered_concrete_wall_side_tall', 'y': 270, 'uvlock': True}},
        ]
    })
    write_json('models/item/weathered_concrete_wall.json', item_block(f'{BLK}weathered_concrete_wall_inventory'))

    # 3.5b metal_catwalk & catwalk_railing
    cw_tex = Canvas(16, 16, fill=P.CHARCOAL[1])
    for y in range(16):
        for x in range(16):
            if x in (0, 1, 14, 15) or y in (0, 15):
                cw_tex.put(x, y, P.IRON[4 if (x == 0 or y == 0) else 2])
            elif (x % 3 != 0) and (y % 3 != 0):
                cw_tex.put(x, y, (0, 0, 0, 0))
            else:
                cw_tex.put(x, y, P.IRON[4 if (x + y) % 2 == 0 else 3])
    write_tex('block/metal_catwalk', cw_tex)
    write_json('models/block/metal_catwalk.json', block_model(
        {'g': f'{BLK}metal_catwalk', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 14, 0), (16, 16, 16), 'd', 'd', 'g', 'g', uv=(0, 0, 16, 16), uv_top=(0, 0, 16, 16)),
            box_el((0, 13.5, 0), (1.5, 16, 16), 'd', 'd', 'd', 'd'),
            box_el((14.5, 13.5, 0), (16, 16, 16), 'd', 'd', 'd', 'd'),
        ],
        render_type='minecraft:cutout'))
    write_horizontal_bs('metal_catwalk')
    write_json('models/item/metal_catwalk.json', item_block(f'{BLK}metal_catwalk'))

    write_json('models/block/catwalk_railing.json', block_model(
        {'h': f'{BLK}hazard', 'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron'},
        [
            box_el((0.5, 0, 14.2), (2, 14, 15.8), 'i', 'i', 'i', 'i'),
            box_el((14, 0, 14.2), (15.5, 14, 15.8), 'i', 'i', 'i', 'i'),
            box_el((0, 7, 14.5), (16, 8.5, 15.5), 'd', 'd', 'd', 'd'),
            box_el((0, 14, 14), (16, 16, 16), 'h', 'h', 'h', 'h'),
        ]))
    write_horizontal_bs('catwalk_railing')
    write_json('models/item/catwalk_railing.json', item_block(f'{BLK}catwalk_railing'))

    # 3.6 boarded_window
    plank_tex = Canvas(16, 16)
    planks(plank_tex, P.WOOD, 0, 0, 15, 15, 5, 'bw-plank', base=4)
    plank_tex.put(2, 2, P.IRON[2])
    plank_tex.put(13, 2, P.IRON[2])
    plank_tex.put(2, 12, P.IRON[2])
    plank_tex.put(13, 12, P.IRON[2])
    write_tex('block/boarded_plank', plank_tex)
    write_json('models/block/boarded_window.json', block_model(
        {'f': f'{BLK}iron_frame', 'w': f'{BLK}boarded_plank', 'g': f'{BLK}glass_wire'},
        [
            box_el((0, 0, 6), (16, 2, 10), 'f', 'f', 'f', 'f'),
            box_el((0, 14, 6), (16, 16, 10), 'f', 'f', 'f', 'f'),
            box_el((0, 2, 6), (2, 14, 10), 'f', 'f', 'f', 'f'),
            box_el((14, 2, 6), (16, 14, 10), 'f', 'f', 'f', 'f'),
            box_el((2, 2, 7.5), (14, 14, 8.5), 'g', 'g', 'g', 'g'),
            box_el((0.5, 2.5, 5.2), (15.5, 5.5, 6.4), 'w', 'w', 'w', 'w'),
            box_el((0.5, 6.8, 9.6), (15.5, 9.8, 10.8), 'w', 'w', 'w', 'w'),
            box_el((0.5, 10.5, 5.2), (15.5, 13.5, 6.4), 'w', 'w', 'w', 'w'),
        ],
        render_type='minecraft:translucent'))
    write_json('models/block/boarded_window_broken.json', block_model(
        {'f': f'{BLK}iron_frame', 'w': f'{BLK}boarded_plank'},
        [
            box_el((0, 0, 6), (16, 2, 10), 'f', 'f', 'f', 'f'),
            box_el((0, 14, 6), (16, 16, 10), 'f', 'f', 'f', 'f'),
            box_el((0, 2, 6), (2, 14, 10), 'f', 'f', 'f', 'f'),
            box_el((14, 2, 6), (16, 14, 10), 'f', 'f', 'f', 'f'),
            box_el((0.5, 2.5, 5.2), (5, 5.5, 6.4), 'w', 'w', 'w', 'w'),
            box_el((11.5, 10.5, 5.2), (15.5, 13.5, 6.4), 'w', 'w', 'w', 'w'),
        ]))
    write_json('blockstates/boarded_window.json', {
        'variants': {
            f'broken={brk},facing={f}': {
                'model': f'{BLK}boarded_window' + ('_broken' if brk == 'true' else ''),
                'y': horizontal_y(f),
            }
            for brk in ('false', 'true') for f in ('north', 'east', 'south', 'west')
        }
    })
    write_json('models/item/boarded_window.json', item_block(f'{BLK}boarded_window'))

    # 3.7..3.9 vent_duct, vent_grate, exhaust_fan (animated 4-frame blades when ON)
    vd_tex = Canvas(16, 16)
    metal(vd_tex, P.IRON, 0, 0, 15, 15, 'vduct', base=3)
    bevel(vd_tex, P.IRON, 0, 0, 15, 15, 5, 1)
    vd_tex.hline(1, 14, 7, P.IRON[1])
    vd_tex.hline(1, 14, 8, P.IRON[5])
    rivet(vd_tex, P.IRON, 2, 2)
    rivet(vd_tex, P.IRON, 12, 2)
    write_tex('block/vent_duct', vd_tex)
    write_json('models/block/vent_duct.json', block_model(
        {'d': f'{BLK}vent_duct', 'f': f'{BLK}iron_frame'},
        [full_cube_el('d', 'd', 'f', 'f')]))
    write_horizontal_bs('vent_duct')
    write_json('models/item/vent_duct.json', item_block(f'{BLK}vent_duct'))

    vg_tex = Canvas(16, 16)
    metal(vg_tex, P.IRON, 0, 0, 15, 15, 'vgrate', base=3)
    bevel(vg_tex, P.IRON, 0, 0, 15, 15, 5, 1)
    for y in (3, 6, 9, 12):
        vg_tex.hline(2, 13, y, P.CHARCOAL[0])
        vg_tex.hline(2, 13, y + 1, P.IRON[4])
    write_tex('block/vent_grate', vg_tex)
    write_json('models/block/vent_grate.json', block_model(
        {'g': f'{BLK}vent_grate', 'd': f'{BLK}dark_iron'},
        [box_el((0, 0, 13), (16, 16, 16), 'g', 'd', 'd', 'd')]))
    write_horizontal_bs('vent_grate')
    write_json('models/item/vent_grate.json', item_block(f'{BLK}vent_grate'))

    def fan_frame(angle_deg: float, broken: bool = False) -> Canvas:
        c = Canvas(16, 16, fill=P.CHARCOAL[2])
        bevel(c, P.IRON, 0, 0, 15, 15, 4, 1)
        cx, cy = 7.5, 7.5
        for py in range(1, 15):
            for px in range(1, 15):
                dist = math.hypot(px - cx, py - cy)
                if dist <= 6.3:
                    c.put(px, py, P.CHARCOAL[0])
                    theta = (math.degrees(math.atan2(py - cy, px - cx)) - angle_deg + dist * 6.0) % 360.0
                    sector = int(theta // 90)
                    if not (broken and sector == 1) and (theta % 90.0) < 42.0 and dist >= 2.0:
                        c.put(px, py, P.IRON[5 if dist < 4.5 else 3])
        c.rect(6, 6, 9, 9, LED_RED[4] if broken else P.COPPER[4])
        return c

    write_strip_tex('block/exhaust_fan_on', [fan_frame(a) for a in (0, 22, 45, 67)], {'animation': {'frametime': 2}})
    write_tex('block/exhaust_fan_off', fan_frame(15))
    write_tex('block/exhaust_fan_broken', fan_frame(15, broken=True))
    for st in ('on', 'off', 'broken'):
        write_json(f'models/block/exhaust_fan_{st}.json', block_model(
            {'f': f'{BLK}exhaust_fan_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((0, 0, 13), (16, 16, 16), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('exhaust_fan', 'state', ('on', 'off', 'broken'))
    write_json('models/item/exhaust_fan.json', item_block(f'{BLK}exhaust_fan_off'))

    # ==================================================================================================================
    # 4. Power, comms, sensors & lighting (12 IDs — unified on/off/broken, animated beacon .mcmeta, no text)
    # ==================================================================================================================
    # 4.1 field_generator
    def make_gen_tex(st: str) -> Canvas:
        c = Canvas(16, 16)
        metal(c, P.OLIVE, 0, 0, 15, 15, 'fg', base=3, scratches=0.05)
        bevel(c, P.IRON, 0, 0, 15, 15, 4, 1)
        c.rect(2, 3, 6, 10, P.CHARCOAL[1])
        for y in (4, 6, 8):
            c.hline(3, 5, y, P.IRON[4])
        c.rect(9, 4, 13, 8, P.CHARCOAL[2])
        c.put(10, 5, LED_GREEN[4] if st == 'on' else (LED_RED[4] if st == 'broken' else LED_GREEN[1]))
        c.put(12, 5, LED_GREEN[3] if st == 'on' else P.CHARCOAL[0])
        return c

    for st in ('on', 'off', 'broken'):
        write_tex(f'block/field_generator_{st}', make_gen_tex(st))
        write_json(f'models/block/field_generator_{st}.json', block_model(
            {'g': f'{BLK}field_generator_{st}', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
            [
                box_el((1, 0, 2), (15, 2, 14), 'd', 'd', 'd', 'd'),
                box_el((2, 2, 3), (14, 12, 13), 'g', 'o', 'o', 'd', uv=(0, 0, 16, 16)),
                box_el((1, 11, 2), (15, 13, 14), 'd', 'd', 'd', 'd'),
                box_el((11, 13, 6), (13, 15.5, 8), 'd', 'd', 'd', 'd'),
            ]))
    write_state_bs('field_generator', 'state', ('on', 'off', 'broken'))
    write_json('models/item/field_generator.json', item_block(f'{BLK}field_generator_off'))

    # 4.2 trailer_generator
    for st in ('on', 'off', 'broken'):
        write_json(f'models/block/trailer_generator_{st}.json', block_model(
            {'g': f'{BLK}field_generator_{st}', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
            [
                box_el((0, 0, 0), (16, 4, 16), 'd', 'd', 'd', 'd'),
                box_el((0.5, 4, 0.5), (15.5, 15.5, 15.5), 'g', 'o', 'o', 'd'),
                box_el((2, 15.5, 2), (4, 16, 4), 'd', 'd', 'd', 'd'),
            ]))
    write_state_bs('trailer_generator', 'state', ('on', 'off', 'broken'))
    write_json('models/item/trailer_generator.json', item_block(f'{BLK}trailer_generator_off'))

    # 4.3 radio_station
    for st in ('on', 'off', 'broken'):
        rt = Canvas(16, 16)
        metal(rt, P.CHARCOAL, 0, 0, 15, 15, 'radio', base=2)
        bevel(rt, P.IRON, 0, 0, 15, 15, 4, 1)
        rt.rect(2, 3, 9, 8, LED_GREEN[3] if st == 'on' else (P.CHARCOAL[1] if st == 'off' else LED_RED[2]))
        if st == 'on':
            rt.hline(3, 8, 5, LED_GREEN[4])
        elif st == 'broken':
            rt.put(5, 5, P.IRON[6])
            rt.put(6, 6, P.IRON[6])
        rt.rect(11, 4, 13, 10, P.IRON[4])
        write_tex(f'block/radio_station_{st}', rt)
        write_json(f'models/block/radio_station_{st}.json', block_model(
            {'f': f'{BLK}radio_station_{st}', 'd': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame'},
            [
                box_el((1, 0, 2), (15, 3, 14), 'd', 'd', 'i', 'd'),
                box_el((2, 3, 5), (14, 11, 13), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16)),
                box_el((12.5, 11, 10), (13.5, 16, 11), 'i', 'i', 'i', 'i'),
            ]))
    write_state_bs('radio_station', 'state', ('on', 'off', 'broken'))
    write_json('models/item/radio_station.json', item_block(f'{BLK}radio_station_on'))

    # 4.4 comms_antenna
    write_json('models/block/comms_antenna.json', block_model(
        {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'r': f'{BLK}hazard'},
        [
            box_el((5, 0, 5), (11, 2, 11), 'd', 'd', 'd', 'd'),
            box_el((7, 2, 7), (9, 16, 9), 'i', 'i', 'i', 'i'),
            box_el((2, 12, 7.5), (14, 13, 8.5), 'i', 'i', 'i', 'i'),
            box_el((4, 8, 7.5), (12, 9, 8.5), 'i', 'i', 'i', 'i'),
            box_el((7.2, 15, 7.2), (8.8, 16, 8.8), 'r', 'r', 'r', 'r'),
        ]))
    write_horizontal_bs('comms_antenna')
    write_json('models/item/comms_antenna.json', item_block(f'{BLK}comms_antenna'))

    # 4.5 broadcast_speaker
    for st in ('on', 'off', 'broken'):
        sp = Canvas(16, 16, fill=P.OLIVE[2])
        bevel(sp, P.IRON, 0, 0, 15, 15, 4, 1)
        sp.rect(3, 3, 12, 12, P.CHARCOAL[1])
        sp.rect(6, 6, 9, 9, LED_GREEN[4] if st == 'on' else (LED_RED[3] if st == 'broken' else P.IRON[3]))
        write_tex(f'block/broadcast_speaker_{st}', sp)
        write_json(f'models/block/broadcast_speaker_{st}.json', block_model(
            {'s': f'{BLK}broadcast_speaker_{st}', 'd': f'{BLK}dark_iron'},
            [
                box_el((6, 6, 14), (10, 10, 16), 'd', 'd', 'd', 'd'),
                box_el((4, 4, 9), (12, 12, 14), 's', 'd', 'd', 'd'),
            ]))
    write_state_bs('broadcast_speaker', 'state', ('on', 'off', 'broken'))
    write_json('models/item/broadcast_speaker.json', item_block(f'{BLK}broadcast_speaker_off'))

    # 4.6 floodlight
    for st in ('on', 'off', 'broken'):
        fl = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(fl, P.IRON, 0, 0, 15, 15, 5, 1)
        lens_col = (248, 242, 200, 255) if st == 'on' else (P.IRON[2] if st == 'off' else P.CHARCOAL[2])
        fl.rect(2, 2, 13, 13, lens_col)
        if st == 'broken':
            fl.hline(4, 11, 7, P.IRON[0])
            fl.vline(8, 3, 12, P.IRON[0])
        write_tex(f'block/floodlight_face_{st}', fl)
        write_json(f'models/block/floodlight_{st}.json', block_model(
            {'f': f'{BLK}floodlight_face_{st}', 'h': f'{BLK}hazard', 'd': f'{BLK}dark_iron'},
            [
                box_el((7, 0, 7), (9, 10, 9), 'd', 'd', 'd', 'd'),
                box_el((3, 0, 7), (13, 1.5, 9), 'd', 'd', 'd', 'd'),
                box_el((7, 0, 3), (9, 1.5, 13), 'd', 'd', 'd', 'd'),
                box_el((2, 10, 5), (14, 16, 11), 'f', 'h', 'h', 'd'),
            ]))
    write_state_bs('floodlight', 'state', ('on', 'off', 'broken'))
    write_json('models/item/floodlight.json', item_block(f'{BLK}floodlight_on'))

    # 4.7 industrial_lamp
    for st in ('on', 'off', 'broken'):
        lp = Canvas(16, 16, fill=(242, 240, 210, 255) if st == 'on' else (P.CALCITE[1] if st == 'off' else P.CHARCOAL[1]))
        if st == 'broken':
            lp.rect(5, 2, 10, 13, P.CHARCOAL[0])
        write_tex(f'block/industrial_lamp_{st}', lp)
        write_json(f'models/block/industrial_lamp_{st}.json', block_model(
            {'l': f'{BLK}industrial_lamp_{st}', 'd': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame'},
            [
                box_el((1, 14, 5), (15, 16, 11), 'd', 'd', 'd', 'd'),
                box_el((2, 11.5, 6), (14, 14, 10), 'l', 'l', 'l', 'l'),
                box_el((1, 11, 5.5), (2, 14, 10.5), 'i', 'i', 'i', 'i'),
                box_el((14, 11, 5.5), (15, 14, 10.5), 'i', 'i', 'i', 'i'),
            ]))
    write_state_bs('industrial_lamp', 'state', ('on', 'off', 'broken'))
    write_json('models/item/industrial_lamp.json', item_block(f'{BLK}industrial_lamp_on'))

    # 4.8 emergency_beacon (8-frame smooth .mcmeta pulse animation; constant light level)
    beacon_frames: list[Canvas] = []
    for k in range(8):
        phase = 0.5 - 0.5 * math.cos(k * math.pi / 4.0)
        col = mix(LED_RED[2], (255, 155, 120, 255), phase)
        fc = Canvas(16, 16, fill=col)
        bevel(fc, LED_RED, 0, 0, 15, 15, 4, 1)
        beacon_frames.append(fc)
    # Put brightest frame first so item/preview tools sampling top frame show active red glow
    beacon_frames = beacon_frames[4:] + beacon_frames[:4]
    write_strip_tex('block/emergency_beacon_on', beacon_frames, {'animation': {'frametime': 3, 'interpolate': True}})
    write_tex('block/emergency_beacon_off', Canvas(16, 16, fill=LED_RED[1]))
    brk_bc = Canvas(16, 16, fill=P.CHARCOAL[1])
    brk_bc.rect(5, 5, 10, 10, LED_RED[0])
    write_tex('block/emergency_beacon_broken', brk_bc)
    for st in ('on', 'off', 'broken'):
        write_json(f'models/block/emergency_beacon_{st}.json', block_model(
            {'b': f'{BLK}emergency_beacon_{st}', 'd': f'{BLK}dark_iron'},
            [
                box_el((5, 5, 13.5), (11, 11, 16), 'd', 'd', 'd', 'd'),
                box_el((6, 6, 11), (10, 10, 13.5), 'b', 'b', 'b', 'b'),
            ]))
    write_state_bs('emergency_beacon', 'state', ('on', 'off', 'broken'))
    write_json('models/item/emergency_beacon.json', item_block(f'{BLK}emergency_beacon_on'))

    # 4.9 exit_sign (PURE graphic running-person + arrow pictogram, ZERO text)
    for st in ('on', 'off', 'broken'):
        bg = LED_GREEN[3] if st == 'on' else (LED_GREEN[0] if st == 'off' else P.CHARCOAL[1])
        fg = (235, 250, 238, 255) if st == 'on' else (LED_GREEN[2] if st == 'off' else P.IRON[2])
        es = Canvas(16, 16, fill=bg)
        bevel(es, P.IRON, 0, 0, 15, 15, 4, 1)
        # Running person silhouette on left
        es.rect(4, 3, 5, 4, fg)     # head
        es.rect(4, 5, 5, 9, fg)     # torso
        es.put(3, 6, fg); es.put(6, 6, fg)  # arms
        es.put(3, 10, fg); es.put(2, 11, fg) # trailing leg
        es.put(6, 10, fg); es.put(7, 11, fg) # leading leg
        # Right-pointing exit arrow
        es.hline(9, 13, 8, fg)
        es.put(12, 7, fg); es.put(12, 9, fg)
        es.put(11, 6, fg); es.put(11, 10, fg)
        if st == 'broken':
            es.hline(2, 13, 7, P.CHARCOAL[0])
            es.rect(8, 3, 12, 6, P.CHARCOAL[0])
        write_tex(f'block/exit_sign_{st}', es)
        write_json(f'models/block/exit_sign_{st}.json', block_model(
            {'s': f'{BLK}exit_sign_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((2, 5, 14), (14, 12, 16), 's', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('exit_sign', 'state', ('on', 'off', 'broken'))
    write_json('models/item/exit_sign.json', item_block(f'{BLK}exit_sign_on'))

    # 4.10..4.12 security_camera, infrared_sensor, electric_breaker
    for st in ('on', 'off', 'broken'):
        cam = Canvas(16, 16, fill=P.CALCITE[3])
        bevel(cam, P.IRON, 0, 0, 15, 15, 5, 1)
        cam.rect(4, 4, 11, 11, P.CHARCOAL[0])
        cam.rect(6, 6, 9, 9, P.DENIM[4])
        cam.put(11, 3, LED_RED[4] if st == 'on' else (P.CHARCOAL[2] if st == 'off' else LED_RED[0]))
        write_tex(f'block/security_camera_{st}', cam)
        write_json(f'models/block/security_camera_{st}.json', block_model(
            {'c': f'{BLK}security_camera_{st}', 'd': f'{BLK}dark_iron'},
            [
                box_el((6.5, 7, 12), (9.5, 10, 16), 'd', 'd', 'd', 'd'),
                box_el((5, 6, 8), (11, 12, 13), 'c', 'd', 'd', 'd'),
            ]))
    write_state_bs('security_camera', 'state', ('on', 'off', 'broken'))
    write_json('models/item/security_camera.json', item_block(f'{BLK}security_camera_on'))

    for st in ('on', 'off', 'broken'):
        sen = Canvas(16, 16, fill=P.CHARCOAL[2])
        bevel(sen, P.IRON, 0, 0, 15, 15, 4, 1)
        sen.rect(4, 4, 11, 10, LED_RED[3] if st == 'on' else P.GRIME[1])
        sen.put(7, 12, LED_GREEN[4] if st == 'on' else LED_RED[4] if st == 'broken' else P.CHARCOAL[0])
        write_tex(f'block/infrared_sensor_{st}', sen)
        write_json(f'models/block/infrared_sensor_{st}.json', block_model(
            {'s': f'{BLK}infrared_sensor_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((5, 5, 12), (11, 11, 16), 's', 'd', 'd', 'd')]))
    write_state_bs('infrared_sensor', 'state', ('on', 'off', 'broken'))
    write_json('models/item/infrared_sensor.json', item_block(f'{BLK}infrared_sensor_on'))

    for st in ('on', 'off', 'broken'):
        eb = Canvas(16, 16)
        metal(eb, P.IRON, 0, 0, 15, 15, 'eb', base=3)
        bevel(eb, P.IRON, 0, 0, 15, 15, 5, 1)
        eb.rect(3, 3, 12, 12, P.CHARCOAL[2])
        for y in (5, 8):
            eb.rect(5, y, 10, y + 1, LED_GREEN[4] if st == 'on' else (LED_RED[3] if st == 'broken' else P.IRON[4]))
        eb.put(12, 2, HAZARD[4])
        write_tex(f'block/electric_breaker_{st}', eb)
        write_json(f'models/block/electric_breaker_{st}.json', block_model(
            {'e': f'{BLK}electric_breaker_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((2, 1, 12), (14, 15, 16), 'e', 'd', 'd', 'd')]))
    write_state_bs('electric_breaker', 'state', ('on', 'off', 'broken'))
    write_json('models/item/electric_breaker.json', item_block(f'{BLK}electric_breaker_on'))

    # ==================================================================================================================
    # 5. Command, barracks, storage & field medical (18 IDs)
    # ==================================================================================================================
    # 5.1 tactical_map_table
    map_top = Canvas(16, 16, fill=P.TEAL[1])
    bevel(map_top, P.OLIVE, 0, 0, 15, 15, 4, 1)
    for g in (4, 8, 12):
        map_top.hline(2, 13, g, P.TEAL[2])
        map_top.vline(g, 2, 13, P.TEAL[2])
    map_top.rect(4, 5, 7, 8, P.OLIVE[4])
    map_top.rect(9, 7, 12, 11, P.OLIVE[3])
    map_top.put(5, 6, LED_GREEN[4])
    map_top.put(10, 9, LED_RED[4])
    map_top.put(11, 5, HAZARD[4])
    write_tex('block/tactical_map_top', map_top)
    write_json('models/block/tactical_map_table.json', block_model(
        {'t': f'{BLK}tactical_map_top', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 11, 0), (16, 14, 16), 'o', 'o', 't', 'd'),
            box_el((1, 0, 1), (3, 11, 3), 'd', 'd', 'd', 'd'),
            box_el((13, 0, 1), (15, 11, 3), 'd', 'd', 'd', 'd'),
            box_el((1, 0, 13), (3, 11, 15), 'd', 'd', 'd', 'd'),
            box_el((13, 0, 13), (15, 11, 15), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('tactical_map_table')
    write_json('models/item/tactical_map_table.json', item_block(f'{BLK}tactical_map_table'))

    # 5.2 briefing_board (purely graphical zone layout & pins, NO text)
    bb = Canvas(16, 16)
    planks(bb, P.WOOD, 0, 0, 15, 15, 4, 'bb-f', base=3)
    bb.rect(2, 2, 13, 13, P.LINEN[4])
    bb.rect(3, 3, 7, 7, P.TEAL[3])
    bb.rect(9, 4, 12, 8, HAZARD[4])
    bb.put(4, 4, LED_RED[4])
    bb.put(10, 5, LED_RED[4])
    bb.hline(3, 12, 10, P.IRON[1])
    bb.hline(3, 10, 12, P.IRON[2])
    write_tex('block/briefing_board', bb)
    write_json('models/block/briefing_board.json', block_model(
        {'b': f'{BLK}briefing_board', 'd': f'{BLK}dark_iron'},
        [box_el((0, 1, 14), (16, 15, 16), 'b', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_horizontal_bs('briefing_board')
    write_json('models/item/briefing_board.json', item_block(f'{BLK}briefing_board'))

    # 5.3 rugged_terminal
    for st in ('on', 'off', 'broken'):
        scr = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(scr, P.OLIVE, 0, 0, 15, 15, 4, 1)
        scr.rect(2, 2, 13, 11, LED_GREEN[1] if st == 'on' else P.CHARCOAL[0])
        if st == 'on':
            scr.hline(3, 11, 4, LED_GREEN[4])
            scr.hline(3, 8, 6, LED_GREEN[3])
            scr.rect(10, 6, 12, 9, LED_GREEN[4])
        elif st == 'broken':
            scr.hline(3, 12, 6, P.IRON[5])
            scr.vline(7, 3, 10, P.IRON[5])
        scr.rect(3, 13, 12, 14, P.IRON[3])
        write_tex(f'block/rugged_terminal_{st}', scr)
        write_json(f'models/block/rugged_terminal_{st}.json', block_model(
            {'s': f'{BLK}rugged_terminal_{st}', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
            [
                box_el((1, 0, 2), (15, 3, 14), 'o', 'o', 'd', 'd'),
                box_el((2, 3, 5), (14, 13, 13), 's', 'o', 'o', 'd', uv=(0, 0, 16, 16)),
            ]))
    write_state_bs('rugged_terminal', 'state', ('on', 'off', 'broken'))
    write_json('models/item/rugged_terminal.json', item_block(f'{BLK}rugged_terminal_on'))

    # 5.4 server_rack
    for st in ('on', 'off', 'broken'):
        srv = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(srv, P.IRON, 0, 0, 15, 15, 4, 0)
        for y in (2, 5, 8, 11):
            srv.rect(2, y, 13, y + 1, P.CHARCOAL[2])
            if st == 'on':
                srv.put(3, y, LED_GREEN[4])
                srv.put(5, y, P.NAVY[5])
                srv.put(11, y, LED_GREEN[3])
            elif st == 'broken' and y in (5, 11):
                srv.put(3, y, LED_RED[4])
        write_tex(f'block/server_rack_{st}', srv)
        write_json(f'models/block/server_rack_{st}.json', block_model(
            {'f': f'{BLK}server_rack_{st}', 'd': f'{BLK}dark_iron'},
            [full_cube_el('f', 'd', 'd', 'd')]))
    write_state_bs('server_rack', 'state', ('on', 'off', 'broken'))
    write_json('models/item/server_rack.json', item_block(f'{BLK}server_rack_on'))

    # 5.5..5.7 bunk_bed_frame, folding_table, folding_chair
    write_json('models/block/bunk_bed_frame.json', block_model(
        {'i': f'{BLK}iron_frame', 't': f'{BLK}tent_canvas', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 0, 0), (2, 16, 2), 'i', 'i', 'i', 'i'),
            box_el((14, 0, 0), (16, 16, 2), 'i', 'i', 'i', 'i'),
            box_el((0, 0, 14), (2, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((14, 0, 14), (16, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((1, 4, 1), (15, 6, 15), 'd', 'd', 'd', 'd'),
            box_el((1.5, 6, 1.5), (14.5, 9, 14.5), 't', 't', 't', 't'),
        ]))
    write_horizontal_bs('bunk_bed_frame')
    write_json('models/item/bunk_bed_frame.json', item_block(f'{BLK}bunk_bed_frame'))

    write_json('models/block/folding_table.json', block_model(
        {'o': f'{BLK}olive_plate', 'i': f'{BLK}iron_frame'},
        [
            box_el((0, 12, 0), (16, 14, 16), 'o', 'o', 'o', 'o'),
            box_el((1, 0, 1), (2.5, 12, 2.5), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 1), (15, 12, 2.5), 'i', 'i', 'i', 'i'),
            box_el((1, 0, 13.5), (2.5, 12, 15), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 13.5), (15, 12, 15), 'i', 'i', 'i', 'i'),
        ]))
    write_horizontal_bs('folding_table')
    write_json('models/item/folding_table.json', item_block(f'{BLK}folding_table'))

    write_json('models/block/folding_chair.json', block_model(
        {'o': f'{BLK}olive_plate', 'i': f'{BLK}iron_frame'},
        [
            box_el((3.5, 6.5, 3.5), (12.5, 8, 12.5), 'o', 'o', 'o', 'o'),
            box_el((3.5, 8, 11.5), (12.5, 15, 13), 'o', 'o', 'o', 'o'),
            box_el((3.5, 0, 3.5), (4.8, 6.5, 4.8), 'i', 'i', 'i', 'i'),
            box_el((11.2, 0, 3.5), (12.5, 6.5, 4.8), 'i', 'i', 'i', 'i'),
            box_el((3.5, 0, 11.2), (4.8, 15, 12.5), 'i', 'i', 'i', 'i'),
            box_el((11.2, 0, 11.2), (12.5, 15, 12.5), 'i', 'i', 'i', 'i'),
        ]))
    write_horizontal_bs('folding_chair')
    write_json('models/item/folding_chair.json', item_block(f'{BLK}folding_chair'))

    # 5.8 weapon_rack (empty / rifle / shotgun / smg)
    for disp in ('empty', 'rifle', 'shotgun', 'smg'):
        els = [
            box_el((1, 0, 13), (15, 16, 16), 'd', 'd', 'd', 'd'),
            box_el((1, 1, 11), (15, 3, 13), 'i', 'i', 'i', 'i'),
            box_el((1, 11, 11), (15, 12.5, 13), 'i', 'i', 'i', 'i'),
        ]
        if disp != 'empty':
            xs = (3, 7, 11) if disp == 'rifle' else ((4, 10) if disp == 'shotgun' else (3.5, 8, 12))
            top_y = 15 if disp == 'rifle' else (14 if disp == 'shotgun' else 11)
            col = 'i' if disp == 'rifle' else ('d' if disp == 'shotgun' else 'o')
            for gx in xs:
                els.append(box_el((gx, 3, 11.2), (gx + 1.4, top_y, 12.6), col, col, col, col))
        write_json(f'models/block/weapon_rack_{disp}.json', block_model(
            {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate'}, els))
    write_state_bs('weapon_rack', 'display', ('empty', 'rifle', 'shotgun', 'smg'))
    write_json('models/item/weapon_rack.json', item_block(f'{BLK}weapon_rack_rifle'))

    # 5.9 industrial_shelf (empty / stocked / collapsed)
    shelf_base = [
        box_el((0, 0, 0), (1.5, 16, 1.5), 'i', 'i', 'i', 'i'),
        box_el((14.5, 0, 0), (16, 16, 1.5), 'i', 'i', 'i', 'i'),
        box_el((0, 0, 14.5), (1.5, 16, 16), 'i', 'i', 'i', 'i'),
        box_el((14.5, 0, 14.5), (16, 16, 16), 'i', 'i', 'i', 'i'),
        box_el((0, 2, 0), (16, 3.2, 16), 'd', 'd', 'd', 'd'),
        box_el((0, 9, 0), (16, 10.2, 16), 'd', 'd', 'd', 'd'),
        box_el((0, 15, 0), (16, 16, 16), 'd', 'd', 'd', 'd'),
    ]
    shelf_stocked = shelf_base + [
        box_el((2, 3.2, 2), (7, 8, 7), 'o', 'o', 'o', 'o'),
        box_el((9, 3.2, 3), (14, 7.5, 9), 'a', 'a', 'o', 'o'),
        box_el((2, 10.2, 3), (8, 14.5, 12), 't', 't', 't', 't'),
        box_el((10, 10.2, 4), (14, 14, 11), 'a', 'a', 'o', 'o'),
    ]
    shelf_collapsed = [
        box_el((0, 0, 0), (16, 2, 16), 'd', 'd', 'd', 'd'),
        box_el((1, 2, 2), (8, 7, 9), 'o', 'o', 'o', 'o'),
        box_el((8, 2, 6), (15, 6, 14), 't', 't', 't', 't'),
    ]
    for cond, els in (('empty', shelf_base), ('stocked', shelf_stocked), ('collapsed', shelf_collapsed)):
        write_json(f'models/block/industrial_shelf_{cond}.json', block_model(
            {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'o': f'{BLK}olive_plate',
             'a': f'{BLK}ammo_crate', 't': f'{BLK}transit_case'}, els))
    write_state_bs('industrial_shelf', 'condition', ('empty', 'stocked', 'collapsed'))
    write_json('models/item/industrial_shelf.json', item_block(f'{BLK}industrial_shelf_stocked'))

    # 5.10..5.11 tall_locker_bottom & tall_locker_top (2 distinct block IDs)
    lk_b = Canvas(16, 16)
    metal(lk_b, P.OLIVE, 0, 0, 15, 15, 'lkb', base=3, scratches=0.04)
    bevel(lk_b, P.OLIVE, 1, 0, 14, 14, 5, 1)
    for y in (9, 11, 13):
        lk_b.hline(4, 11, y, P.OLIVE[0])
    lk_b.put(12, 2, P.IRON[5])
    lk_t = Canvas(16, 16)
    metal(lk_t, P.OLIVE, 0, 0, 15, 15, 'lkt', base=3, scratches=0.04)
    bevel(lk_t, P.OLIVE, 1, 1, 14, 15, 5, 1)
    for y in (3, 5):
        lk_t.hline(4, 11, y, P.OLIVE[0])
    lk_t.put(12, 12, P.IRON[5])
    write_tex('block/tall_locker_bottom', lk_b)
    write_tex('block/tall_locker_top', lk_t)
    write_json('models/block/tall_locker_bottom.json', block_model(
        {'f': f'{BLK}tall_locker_bottom', 's': f'{BLK}olive_plate'},
        [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's')]))
    write_json('models/block/tall_locker_top.json', block_model(
        {'f': f'{BLK}tall_locker_top', 's': f'{BLK}olive_plate'},
        [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's')]))
    write_horizontal_bs('tall_locker_bottom')
    write_horizontal_bs('tall_locker_top')
    write_json('models/item/tall_locker_bottom.json', item_block(f'{BLK}tall_locker_bottom'))
    write_json('models/item/tall_locker_top.json', item_block(f'{BLK}tall_locker_top'))

    # 5.12..5.14 oil_drum, supply_pallet, fire_extinguisher
    drum = Canvas(16, 16)
    metal(drum, P.RUST, 0, 0, 15, 15, 'drum', base=3)
    drum.hline(0, 15, 5, P.RUST[1]); drum.hline(0, 15, 6, P.RUST[5])
    drum.hline(0, 15, 10, P.RUST[1]); drum.hline(0, 15, 11, P.RUST[5])
    drum.rect(5, 7, 10, 9, HAZARD[3])
    write_tex('block/oil_drum', drum)
    write_json('models/block/oil_drum.json', block_model(
        {'r': f'{BLK}oil_drum', 'd': f'{BLK}dark_iron'},
        [box_el((2, 0, 2), (14, 16, 14), 'r', 'r', 'd', 'd')]))
    write_horizontal_bs('oil_drum')
    write_json('models/item/oil_drum.json', item_block(f'{BLK}oil_drum'))

    write_json('models/block/supply_pallet.json', block_model(
        {'w': f'{BLK}boarded_plank'},
        [
            box_el((0, 0, 0), (16, 1.5, 3), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 6.5), (16, 1.5, 9.5), 'w', 'w', 'w', 'w'),
            box_el((0, 0, 13), (16, 1.5, 16), 'w', 'w', 'w', 'w'),
            box_el((0, 1.5, 0), (3, 3, 16), 'w', 'w', 'w', 'w'),
            box_el((6.5, 1.5, 0), (9.5, 3, 16), 'w', 'w', 'w', 'w'),
            box_el((13, 1.5, 0), (16, 3, 16), 'w', 'w', 'w', 'w'),
            box_el((0, 3, 0), (16, 4, 16), 'w', 'w', 'w', 'w'),
        ]))
    write_horizontal_bs('supply_pallet')
    write_json('models/item/supply_pallet.json', item_block(f'{BLK}supply_pallet'))

    fext = Canvas(16, 16, fill=LED_RED[3])
    bevel(fext, LED_RED, 0, 0, 15, 15, 4, 1)
    fext.hline(2, 13, 8, P.CALCITE[5])
    write_tex('block/fire_extinguisher', fext)
    write_json('models/block/fire_extinguisher.json', block_model(
        {'r': f'{BLK}fire_extinguisher', 'd': f'{BLK}dark_iron'},
        [
            box_el((5.5, 2, 5.5), (10.5, 11, 10.5), 'r', 'r', 'r', 'r'),
            box_el((7, 11, 7), (9, 13, 9), 'd', 'd', 'd', 'd'),
            box_el((5, 11.5, 7.5), (7, 12.5, 8.5), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('fire_extinguisher')
    write_json('models/item/fire_extinguisher.json', item_block(f'{BLK}fire_extinguisher'))

    # 5.15 military_sign (4 PURE pictogram variants, ZERO text)
    def draw_pictogram(sym: str) -> Canvas:
        c = Canvas(16, 16)
        if sym == 'hazard':
            c.rect(0, 0, 15, 15, HAZARD[3])
            bevel(c, P.CHARCOAL, 0, 0, 15, 15, 2, 0)
            # Crisp triangle + exclamation mark well inside bevel
            c.hline(7, 8, 3, P.CHARCOAL[0])
            for row, hw in ((4, 1), (5, 2), (6, 2), (7, 3), (8, 3), (9, 4), (10, 4), (11, 5)):
                c.put(7 - hw, row, P.CHARCOAL[0])
                c.put(8 + hw, row, P.CHARCOAL[0])
            c.hline(2, 13, 12, P.CHARCOAL[0])
            c.rect(7, 5, 8, 8, P.CHARCOAL[0])
            c.rect(7, 10, 8, 10, P.CHARCOAL[0])
        elif sym == 'restricted':
            c.rect(0, 0, 15, 15, P.CALCITE[4])
            bevel(c, P.IRON, 0, 0, 15, 15, 4, 1)
            for y in range(2, 14):
                for x in range(2, 14):
                    d = math.hypot(x - 7.5, y - 7.5)
                    if 4.0 <= d <= 5.8:
                        c.put(x, y, LED_RED[3])
            for k in range(4, 12):
                c.put(k, k, LED_RED[3])
        elif sym == 'shield':
            c.rect(0, 0, 15, 15, P.OLIVE[2])
            bevel(c, P.OLIVE, 0, 0, 15, 15, 4, 1)
            for y in range(3, 13):
                hw = 4 if y < 8 else max(1, 13 - y)
                c.hline(8 - hw, 7 + hw, y, HAZARD[4])
            c.hline(6, 9, 6, P.OLIVE[1])
            c.vline(7, 5, 10, P.OLIVE[1])
        else:  # radiation 3-lobe glyph
            c.rect(0, 0, 15, 15, HAZARD[3])
            bevel(c, P.CHARCOAL, 0, 0, 15, 15, 2, 0)
            c.rect(7, 7, 8, 8, P.CHARCOAL[0])
            c.rect(5, 3, 10, 5, P.CHARCOAL[0])
            c.rect(3, 9, 5, 12, P.CHARCOAL[0])
            c.rect(10, 9, 12, 12, P.CHARCOAL[0])
        return c

    for sym in ('hazard', 'restricted', 'shield', 'radiation'):
        write_tex(f'block/military_sign_{sym}', draw_pictogram(sym))
        write_json(f'models/block/military_sign_{sym}.json', block_model(
            {'s': f'{BLK}military_sign_{sym}', 'd': f'{BLK}dark_iron'},
            [box_el((1, 2, 15), (15, 14, 16), 's', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('military_sign', 'symbol', ('hazard', 'restricted', 'shield', 'radiation'))
    write_json('models/item/military_sign.json', item_block(f'{BLK}military_sign_hazard'))

    # 5.16 magitech_conduit (copper collar + amethyst mana core)
    mana_on = Canvas(16, 16, fill=P.AMETHYST[5])
    bevel(mana_on, P.MANA, 0, 0, 15, 15, 5, 2)
    mana_off = Canvas(16, 16, fill=P.CRYSTAL[1])
    mana_brk = Canvas(16, 16, fill=P.CHARCOAL[1])
    mana_brk.rect(4, 5, 11, 10, P.FISSURE[2])
    copper_tex = Canvas(16, 16)
    metal(copper_tex, P.COPPER, 0, 0, 15, 15, 'cop-pipe', base=3)
    write_tex('block/copper_collar', copper_tex)
    for st, tex in (('on', mana_on), ('off', mana_off), ('broken', mana_brk)):
        write_tex(f'block/magitech_core_{st}', tex)
        write_json(f'models/block/magitech_conduit_{st}.json', block_model(
            {'m': f'{BLK}magitech_core_{st}', 'c': f'{BLK}copper_collar', 'i': f'{BLK}iron_frame'},
            [
                box_el((4, 0, 4), (12, 2, 12), 'i', 'i', 'i', 'i'),
                box_el((4, 14, 4), (12, 16, 12), 'i', 'i', 'i', 'i'),
                box_el((5, 2, 5), (11, 14, 11), 'm', 'm', 'm', 'm'),
                box_el((4.5, 5, 4.5), (11.5, 6.5, 11.5), 'c', 'c', 'c', 'c'),
                box_el((4.5, 9.5, 4.5), (11.5, 11, 11.5), 'c', 'c', 'c', 'c'),
            ]))
    write_state_bs('magitech_conduit', 'state', ('on', 'off', 'broken'))
    write_json('models/item/magitech_conduit.json', item_block(f'{BLK}magitech_conduit_on'))

    # 5.17..5.18 field_stretcher, medical_screen
    write_json('models/block/field_stretcher.json', block_model(
        {'t': f'{BLK}tent_canvas', 'i': f'{BLK}iron_frame'},
        [
            box_el((2, 0, 0), (3.5, 3, 16), 'i', 'i', 'i', 'i'),
            box_el((12.5, 0, 0), (14, 3, 16), 'i', 'i', 'i', 'i'),
            box_el((3, 3, 1), (13, 4.5, 15), 't', 't', 't', 't'),
        ]))
    write_horizontal_bs('field_stretcher')
    write_json('models/item/field_stretcher.json', item_block(f'{BLK}field_stretcher'))

    mscr = Canvas(16, 16)
    soft_burlap(mscr, P.CALCITE, 0, 0, 15, 15, 'mscr', base=4.2, contrast=0.18)
    bevel(mscr, P.IRON, 0, 0, 15, 15, 5, 2)
    write_tex('block/medical_screen', mscr)
    write_json('models/block/medical_screen.json', block_model(
        {'m': f'{BLK}medical_screen', 'i': f'{BLK}iron_frame'},
        [
            box_el((0, 0, 7.2), (16, 15.5, 8.8), 'm', 'i', 'i', 'i'),
            box_el((0, 0, 6), (2, 16, 10), 'i', 'i', 'i', 'i'),
            box_el((14, 0, 6), (16, 16, 10), 'i', 'i', 'i', 'i'),
        ]))
    write_horizontal_bs('medical_screen')
    write_json('models/item/medical_screen.json', item_block(f'{BLK}medical_screen'))

    # 5.19..5.26 extra small props: hazmat_rack, iv_stand, ration_box, water/fuel jerrycan, sleeping_bag,
    # first_aid_kit (stripe band, NO red cross), steel_footlocker
    hz_suit = Canvas(16, 16)
    soft_burlap(hz_suit, HAZARD, 0, 0, 15, 15, 'haz-suit', base=3.6, contrast=0.22)
    hz_suit.vline(7, 2, 13, HAZARD[1])
    hz_suit.vline(8, 2, 13, HAZARD[5])
    hz_suit.hline(2, 13, 9, P.CHARCOAL[1])
    write_tex('block/hazmat_suit', hz_suit)
    write_json('models/block/hazmat_rack.json', block_model(
        {'h': f'{BLK}hazmat_suit', 'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron'},
        [
            box_el((2, 13.5, 14), (14, 15, 16), 'i', 'i', 'i', 'i'),
            box_el((5.5, 11.5, 11), (10.5, 15.5, 14.5), 'h', 'h', 'h', 'h'),
            box_el((6.2, 12.2, 10.6), (9.8, 14.2, 11.2), 'd', 'd', 'd', 'd'),
            box_el((4.5, 4.5, 11.5), (11.5, 11.5, 14.5), 'h', 'h', 'h', 'h'),
            box_el((2.5, 5.5, 12), (4.5, 11, 14), 'h', 'h', 'h', 'h'),
            box_el((11.5, 5.5, 12), (13.5, 11, 14), 'h', 'h', 'h', 'h'),
            box_el((5, 0, 11.5), (7.5, 4.5, 14.5), 'd', 'd', 'd', 'd'),
            box_el((8.5, 0, 11.5), (11, 4.5, 14.5), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('hazmat_rack')
    write_json('models/item/hazmat_rack.json', item_block(f'{BLK}hazmat_rack'))

    iv_bag = Canvas(16, 16, fill=(145, 215, 228, 195))
    bevel(iv_bag, P.CALCITE, 0, 0, 15, 15, 6, 4)
    iv_bag.hline(3, 12, 8, (220, 248, 252, 220))
    write_tex('block/iv_fluid_bag', iv_bag)
    write_json('models/block/iv_stand.json', block_model(
        {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'b': f'{BLK}iv_fluid_bag'},
        [
            box_el((5, 0, 7.2), (11, 1.2, 8.8), 'd', 'd', 'd', 'd'),
            box_el((7.2, 0, 5), (8.8, 1.2, 11), 'd', 'd', 'd', 'd'),
            box_el((7.3, 1.2, 7.3), (8.7, 15.5, 8.7), 'i', 'i', 'i', 'i'),
            box_el((5.5, 14.8, 7.4), (10.5, 15.8, 8.6), 'i', 'i', 'i', 'i'),
            box_el((5.2, 10, 7), (7.2, 14.2, 9), 'b', 'b', 'b', 'b'),
        ],
        render_type='minecraft:translucent'))
    write_horizontal_bs('iv_stand')
    write_json('models/item/iv_stand.json', item_block(f'{BLK}iv_stand'))

    rat = Canvas(16, 16)
    soft_burlap(rat, P.WOOD, 0, 0, 15, 15, 'ration', base=4.0, contrast=0.20)
    bevel(rat, P.WOOD, 0, 0, 15, 15, 5, 2)
    rat.hline(0, 15, 5, P.CHARCOAL[2])
    rat.hline(0, 15, 10, P.CHARCOAL[2])
    rat.hline(4, 11, 8, P.OLIVE[4])
    write_tex('block/ration_box', rat)
    write_json('models/block/ration_box.json', block_model(
        {'r': f'{BLK}ration_box'},
        [box_el((3, 0, 4), (13, 7, 12), 'r', 'r', 'r', 'r', uv=(0, 0, 16, 16))]))
    write_horizontal_bs('ration_box')
    write_json('models/item/ration_box.json', item_block(f'{BLK}ration_box'))

    for name, ramp_j, cap_col in (
        ('water_jerrycan', P.TEAL, P.CALCITE[5]),
        ('fuel_jerrycan', P.RUST, HAZARD[4]),
    ):
        jc = Canvas(16, 16)
        metal(jc, ramp_j, 0, 0, 15, 15, f'jc-{name}', base=3, scratches=0.03)
        bevel(jc, ramp_j, 0, 0, 15, 15, 5, 1)
        for k in range(3, 13):
            jc.put(k, k, ramp_j[1])
            jc.put(15 - k, k, ramp_j[1])
        jc.put(13, 1, cap_col)
        write_tex(f'block/{name}', jc)
        write_json(f'models/block/{name}.json', block_model(
            {'j': f'{BLK}{name}', 'd': f'{BLK}dark_iron'},
            [
                box_el((5, 0, 4), (11, 8.5, 12), 'j', 'j', 'j', 'j', uv=(0, 0, 16, 16)),
                box_el((5.5, 8.5, 5.5), (10.5, 10, 10.5), 'j', 'j', 'j', 'j'),
                box_el((6.8, 8.5, 4.2), (9.2, 10.2, 6), 'd', 'd', 'd', 'd'),
            ]))
        write_horizontal_bs(name)
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}'))

    slp = Canvas(16, 16)
    soft_burlap(slp, P.OLIVE, 0, 0, 15, 15, 'sleep-b', base=3.4, contrast=0.22)
    for y in (4, 8, 12):
        slp.hline(1, 14, y, P.OLIVE[2])
    pil = Canvas(16, 16)
    soft_burlap(pil, P.LINEN, 0, 0, 15, 15, 'sleep-p', base=4.2, contrast=0.16)
    bevel(pil, P.LINEN, 0, 0, 15, 15, 5, 2)
    write_tex('block/sleeping_bag', slp)
    write_tex('block/sleeping_pillow', pil)
    write_json('models/block/sleeping_bag.json', block_model(
        {'b': f'{BLK}sleeping_bag', 'p': f'{BLK}sleeping_pillow'},
        [
            box_el((2, 0, 0), (14, 2.5, 16), 'b', 'b', 'b', 'b'),
            box_el((3, 2.5, 1), (13, 4, 5), 'p', 'p', 'p', 'p'),
        ]))
    write_horizontal_bs('sleeping_bag')
    write_json('models/item/sleeping_bag.json', item_block(f'{BLK}sleeping_bag'))

    # First-aid kit: clean white enamel box with horizontal red band (no red cross)
    fak = Canvas(16, 16, fill=P.CALCITE[5])
    bevel(fak, P.CALCITE, 0, 0, 15, 15, 6, 3)
    fak.hline(1, 14, 7, LED_RED[3])
    fak.hline(1, 14, 8, LED_RED[3])
    fak.rect(6, 12, 9, 13, P.IRON[3])
    write_tex('block/first_aid_kit', fak)
    write_json('models/block/first_aid_kit.json', block_model(
        {'k': f'{BLK}first_aid_kit', 'd': f'{BLK}dark_iron'},
        [
            box_el((3, 0, 5), (13, 4.8, 11), 'k', 'k', 'k', 'k', uv=(0, 0, 16, 16)),
            box_el((6.5, 4.8, 7), (9.5, 5.5, 9), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('first_aid_kit')
    write_json('models/item/first_aid_kit.json', item_block(f'{BLK}first_aid_kit'))

    # Steel footlocker
    flk = Canvas(16, 16)
    metal(flk, P.OLIVE, 0, 0, 15, 15, 'flk', base=2, scratches=0.04)
    bevel(flk, P.IRON, 0, 0, 15, 15, 4, 1)
    flk.hline(1, 14, 4, P.IRON[1])
    flk.hline(1, 14, 5, P.OLIVE[4])
    flk.rect(3, 3, 4, 7, P.IRON[4])
    flk.rect(11, 3, 12, 7, P.IRON[4])
    write_tex('block/steel_footlocker', flk)
    write_json('models/block/steel_footlocker.json', block_model(
        {'f': f'{BLK}steel_footlocker', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
        [
            box_el((1, 0, 3), (15, 6.5, 13), 'f', 'o', 'o', 'd', uv=(0, 0, 16, 16)),
            box_el((0.8, 6.5, 2.8), (15.2, 8, 13.2), 'd', 'd', 'o', 'd'),
        ]))
    write_horizontal_bs('steel_footlocker')
    write_json('models/item/steel_footlocker.json', item_block(f'{BLK}steel_footlocker'))

    # ==================================================================================================================
    # 5a. Fixed weapons & heavy searchlight (4 IDs; multipart mount/head split)
    # ==================================================================================================================
    # Reusable brushed stainless & olive-steel canvas for barracks/medical/armory
    stainless = Canvas(16, 16)
    metal(stainless, P.CALCITE, 0, 0, 15, 15, 'mil-ss', base=3, scratches=0.03)
    bevel(stainless, P.IRON, 0, 0, 15, 15, 5, 2)
    write_tex('block/military_stainless', stainless)

    def write_weapon_multipart(name: str, base_part: str, head_part: str, base_els, head_els, brk_els, tex_map, turns=False):
        # turns: the block entity draws the whole head, which it turns; the block state leaves it out
        write_json(f'models/block/{name}_{base_part}.json', block_model(tex_map, base_els))
        write_json(f'models/block/{name}_{head_part}.json', block_model(tex_map, head_els))
        write_json(f'models/block/{name}_{head_part}_broken.json', block_model(tex_map, brk_els))
        write_json(f'models/block/{name}_item.json', block_model(tex_map, base_els + head_els))
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}_item'))
        mp = []
        for f in ('north', 'east', 'south', 'west'):
            yrot = horizontal_y(f)
            base_apply = {'model': f'{BLK}{name}_{base_part}'}
            if yrot:
                base_apply['y'] = yrot
            mp.append({'when': {'facing': f}, 'apply': base_apply})
            for brk, sfx in (('false', ''), ('true', '_broken')):
                if turns and brk == 'false':
                    continue
                h_apply = {'model': f'{BLK}{name}_{head_part}{sfx}'}
                if yrot:
                    h_apply['y'] = yrot
                mp.append({'when': {'facing': f, 'broken': brk}, 'apply': h_apply})
        write_json(f'blockstates/{name}.json', {'multipart': mp})

    # 5a.1 heavy_machine_gun (tripod + perforated barrel shroud + ammo drum, pointing -Z north)
    hmg_shroud = Canvas(16, 16)
    metal(hmg_shroud, P.CHARCOAL, 0, 0, 15, 15, 'hmg', base=2, scratches=0.05)
    for x in (3, 6, 9, 12):
        hmg_shroud.rect(x, 6, x + 1, 9, P.IRON[0])
    write_tex('block/hmg_receiver', hmg_shroud)
    hmg_mount = [
        box_el((6.8, 7, 6.8), (9.2, 11, 9.2), 'd', 'd', 'd', 'd'),
        box_el((7, 0, 2.5), (8.6, 2.5, 7.5), 'd', 'd', 'd', 'd'),
        box_el((7, 2, 4.5), (8.6, 8, 8.2), 'd', 'd', 'd', 'd'),
        box_el((2.2, 0, 11.8), (4.4, 2.5, 14.2), 'd', 'd', 'd', 'd'),
        box_el((3.4, 2, 9.6), (6, 6.2, 12.6), 'd', 'd', 'd', 'd'),
        box_el((5, 5.8, 7.6), (7.6, 8.5, 10.6), 'd', 'd', 'd', 'd'),
        box_el((11.6, 0, 11.8), (13.8, 2.5, 14.2), 'd', 'd', 'd', 'd'),
        box_el((10, 2, 9.6), (12.6, 6.2, 12.6), 'd', 'd', 'd', 'd'),
        box_el((8.4, 5.8, 7.6), (11, 8.5, 10.6), 'd', 'd', 'd', 'd'),
    ]
    hmg_gun = [
        box_el((6.4, 11, 6), (9.6, 14.2, 13), 'r', 'r', 'r', 'd'),       # receiver
        box_el((7.1, 11.8, 0), (8.9, 13.4, 6), 'r', 'r', 'r', 'r'),      # jacketed barrel (-Z north)
        box_el((7.5, 12.2, -2.5), (8.5, 13, 0), 'd', 'd', 'd', 'd'),     # muzzle brake
        box_el((3.2, 9.8, 6.8), (6.4, 13.2, 10.2), 'o', 'o', 'o', 'o'),  # side olive ammo can
        box_el((6.2, 11.5, 13), (9.8, 13.8, 14.8), 'i', 'i', 'i', 'i'),  # rear spade grip
    ]
    hmg_brk = [
        box_el((6.4, 10.2, 7), (9.6, 13.2, 13), 'd', 'd', 'd', 'd'),
        box_el((7.2, 10, 3), (8.8, 11.5, 7), 'd', 'd', 'd', 'd'),
        box_el((4, 0.2, 4), (7, 3, 7), 'o', 'o', 'o', 'o'),
    ]
    write_weapon_multipart('heavy_machine_gun', 'mount', 'gun', hmg_mount, hmg_gun, hmg_brk,
                           {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate', 'r': f'{BLK}hmg_receiver'}, turns=True)

    # 5a.2 mortar (heavy baseplate + slanted mortar tube & bipod)
    mortar_base = [
        box_el((3, 0, 5), (13, 2, 14), 'd', 'd', 'i', 'd'),
        box_el((5, 2, 10), (11, 3.8, 13), 'i', 'i', 'i', 'd'),
        box_el((3, 2, 4.5), (4.5, 8.5, 6), 'd', 'd', 'd', 'd'),
        box_el((11.5, 2, 4.5), (13, 8.5, 6), 'd', 'd', 'd', 'd'),
        box_el((3, 8, 4.5), (13, 9.5, 6), 'i', 'i', 'i', 'i'),
    ]
    mortar_tube = [
        {'from': [6.4, 3, 7], 'to': [9.6, 14.5, 10.2], 'rotation': {'origin': [8, 3, 10], 'axis': 'x', 'angle': -22.5},
         'faces': box_el((6.4, 3, 7), (9.6, 14.5, 10.2), 'o', 'o', 'd', 'd')['faces']},
        box_el((6.2, 8.2, 4.4), (9.8, 10.2, 7.8), 'i', 'i', 'i', 'i'),
    ]
    mortar_brk = [
        box_el((6.4, 2, 4), (9.6, 5.2, 11.5), 'd', 'd', 'd', 'd'),
    ]
    write_weapon_multipart('mortar', 'base', 'tube', mortar_base, mortar_tube, mortar_brk,
                           {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate'})

    # 5a.3 auto_turret (pedestal + armored twin-barrel optical sensor head)
    turret_lens = Canvas(16, 16, fill=P.CHARCOAL[1])
    bevel(turret_lens, P.IRON, 0, 0, 15, 15, 4, 1)
    turret_lens.rect(3, 4, 12, 9, LED_GREEN[4])
    turret_lens.rect(2, 11, 4, 13, LED_RED[4])
    write_tex('block/auto_turret_lens', turret_lens)
    turret_mount = [
        box_el((2, 0, 2), (14, 2.5, 14), 'd', 'd', 'i', 'd'),
        box_el((5, 2.5, 5), (11, 7.5, 11), 'i', 'i', 'd', 'd'),
        box_el((4, 7.5, 4), (12, 9, 12), 'h', 'h', 'd', 'd'),
    ]
    turret_head = [
        box_el((4.5, 9, 3), (11.5, 14.5, 13), 'o', 'o', 'o', 'd'),
        box_el((5.5, 10, 2.5), (10.5, 13.5, 3.2), 'l', 'd', 'd', 'd', uv=(0, 0, 16, 16)),
        box_el((5, 10.2, -1), (6.2, 11.4, 3), 'd', 'd', 'd', 'd'),
        box_el((9.8, 10.2, -1), (11, 11.4, 3), 'd', 'd', 'd', 'd'),
        box_el((2.5, 9.5, 6), (4.5, 13.5, 11), 'd', 'd', 'd', 'd'),
        box_el((11.5, 9.5, 6), (13.5, 13.5, 11), 'd', 'd', 'd', 'd'),
    ]
    turret_brk = [
        box_el((4.5, 8.8, 4), (11.5, 13, 12.5), 'd', 'd', 'd', 'd'),
        box_el((5, 9.5, 1.5), (6.2, 10.6, 4), 'd', 'd', 'd', 'd'),
    ]
    write_weapon_multipart('auto_turret', 'mount', 'head', turret_mount, turret_head, turret_brk,
                           {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate',
                            'h': f'{BLK}hazard', 'l': f'{BLK}auto_turret_lens'})

    # 5a.4 searchlight (multipart pedestal + bright warm-white drum lamp head, unified on/off/broken)
    sl_base = [
        box_el((3, 0, 3), (13, 2.5, 13), 'd', 'd', 'i', 'd'),
        box_el((6.5, 2.5, 6.5), (9.5, 7, 9.5), 'd', 'd', 'd', 'd'),
        box_el((2, 6, 6.5), (3.5, 12.5, 9.5), 'i', 'i', 'i', 'i'),
        box_el((12.5, 6, 6.5), (14, 12.5, 9.5), 'i', 'i', 'i', 'i'),
        box_el((3.5, 6, 6.5), (12.5, 7.5, 9.5), 'i', 'i', 'i', 'i'),
    ]
    write_json('models/block/searchlight_base.json', block_model(
        {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame'}, sl_base))
    sl_mp = []
    for f in ('north', 'east', 'south', 'west'):
        yrot = horizontal_y(f)
        b_app = {'model': f'{BLK}searchlight_base'}
        if yrot:
            b_app['y'] = yrot
        sl_mp.append({'when': {'facing': f}, 'apply': b_app})
    for st in ('on', 'off', 'broken'):
        sl_face = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(sl_face, P.IRON, 0, 0, 15, 15, 5, 1)
        col = (255, 248, 210, 255) if st == 'on' else (P.IRON[2] if st == 'off' else P.CHARCOAL[2])
        sl_face.rect(2, 2, 13, 13, col)
        if st == 'on':
            sl_face.rect(4, 4, 11, 11, (255, 254, 240, 255))
        elif st == 'broken':
            sl_face.hline(3, 12, 7, P.CHARCOAL[0])
            sl_face.vline(7, 3, 12, P.CHARCOAL[0])
        write_tex(f'block/searchlight_lens_{st}', sl_face)
        head_els = [box_el((3.5, 8, 2.5), (12.5, 15.8, 13), 'f', 'o', 'o', 'o', uv=(0, 0, 16, 16))]
        head_tex = {'f': f'{BLK}searchlight_lens_{st}', 'o': f'{BLK}olive_plate',
                    'd': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame'}
        write_json(f'models/block/searchlight_head_{st}.json', block_model(head_tex, head_els))
        if st == 'on':
            write_json('models/block/searchlight_item.json', block_model(head_tex, sl_base + head_els))
        for f in ('north', 'east', 'south', 'west'):
            yrot = horizontal_y(f)
            h_app = {'model': f'{BLK}searchlight_head_{st}'}
            if yrot:
                h_app['y'] = yrot
            sl_mp.append({'when': {'facing': f, 'state': st}, 'apply': h_app})
    write_json('blockstates/searchlight.json', {'multipart': sl_mp})
    write_json('models/item/searchlight.json', item_block(f'{BLK}searchlight_item'))

    # ==================================================================================================================
    # 5b. Armory / ordnance warehouse props (4 IDs)
    # ==================================================================================================================
    # 5b.1 ammo_shelf
    write_json('models/block/ammo_shelf.json', block_model(
        {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'a': f'{BLK}ammo_crate',
         'o': f'{BLK}olive_plate', 't': f'{BLK}transit_case'},
        [
            box_el((0, 0, 0), (1.5, 16, 1.5), 'i', 'i', 'i', 'i'),
            box_el((14.5, 0, 0), (16, 16, 1.5), 'i', 'i', 'i', 'i'),
            box_el((0, 0, 14.5), (1.5, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((14.5, 0, 14.5), (16, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((0, 1.5, 0), (16, 2.5, 16), 'd', 'd', 'd', 'd'),
            box_el((0, 8, 0), (16, 9, 16), 'd', 'd', 'd', 'd'),
            box_el((0, 14.5, 0), (16, 15.8, 16), 'd', 'd', 'd', 'd'),
            box_el((2, 2.5, 2), (7.5, 7, 13), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((8.5, 2.5, 2), (14, 7, 13), 'a', 'a', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((2, 9, 2), (6.5, 12, 14), 'o', 'o', 'o', 'o'),
            box_el((7.5, 9, 2), (14, 13.5, 14), 't', 't', 't', 't'),
        ]))
    write_horizontal_bs('ammo_shelf')
    write_json('models/item/ammo_shelf.json', item_block(f'{BLK}ammo_shelf'))

    # 5b.2 ordnance_rack
    write_json('models/block/ordnance_rack.json', block_model(
        {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'o': f'{BLK}olive_plate', 'h': f'{BLK}hazard'},
        [
            box_el((0, 0, 10), (1.5, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((14.5, 0, 10), (16, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((1.5, 2, 11), (14.5, 3.5, 15.5), 'd', 'd', 'd', 'd'),
            box_el((1.5, 9, 11), (14.5, 10.5, 15.5), 'd', 'd', 'd', 'd'),
            box_el((2.5, 3.5, 9.5), (13.5, 6.5, 13), 'o', 'o', 'o', 'o'),
            box_el((2.5, 4, 8.8), (4.5, 6, 9.5), 'h', 'h', 'h', 'h'),
            box_el((2.5, 10.5, 9.5), (13.5, 13.5, 13), 'o', 'o', 'o', 'o'),
            box_el((2.5, 11, 8.8), (4.5, 13, 9.5), 'h', 'h', 'h', 'h'),
        ]))
    write_horizontal_bs('ordnance_rack')
    write_json('models/item/ordnance_rack.json', item_block(f'{BLK}ordnance_rack'))

    # 5b.3 gun_workbench
    wb_board = Canvas(16, 16)
    metal(wb_board, P.IRON, 0, 0, 15, 15, 'gwb', base=2)
    bevel(wb_board, P.IRON, 0, 0, 15, 15, 4, 1)
    wb_board.hline(3, 12, 5, P.CHARCOAL[0])
    wb_board.hline(4, 11, 9, P.CHARCOAL[0])
    wb_board.put(6, 5, P.COPPER[5])
    wb_board.put(9, 9, HAZARD[4])
    write_tex('block/gun_workbench_board', wb_board)
    write_json('models/block/gun_workbench.json', block_model(
        {'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron', 'o': f'{BLK}olive_plate',
         's': f'{BLK}military_stainless', 'b': f'{BLK}gun_workbench_board'},
        [
            box_el((0, 0, 1), (2, 10, 3), 'd', 'd', 'd', 'd'),
            box_el((14, 0, 1), (16, 10, 3), 'd', 'd', 'd', 'd'),
            box_el((0, 0, 13), (2, 10, 15), 'd', 'd', 'd', 'd'),
            box_el((14, 0, 13), (16, 10, 15), 'd', 'd', 'd', 'd'),
            box_el((0, 10, 0), (16, 12, 16), 'o', 'o', 's', 'd'),
            box_el((2, 12, 3), (11, 12.6, 11), 'o', 'o', 'o', 'o'),
            box_el((3, 12.6, 6.2), (10, 13.6, 7.8), 'd', 'd', 'd', 'd'),
            box_el((4.5, 13.6, 6.5), (7.5, 14.3, 7.5), 'i', 'i', 'i', 'i'),
            box_el((11.5, 12, 2), (14.5, 14, 5), 'i', 'i', 'i', 'i'),
            box_el((0, 12, 14.2), (16, 16, 16), 'b', 'd', 'd', 'd', uv=(0, 0, 16, 16)),
        ]))
    write_horizontal_bs('gun_workbench')
    write_json('models/item/gun_workbench.json', item_block(f'{BLK}gun_workbench'))

    # 5b.4 armor_stand_military
    vest = Canvas(16, 16)
    soft_burlap(vest, P.OLIVE, 0, 0, 15, 15, 'vest', base=2.8, contrast=0.22)
    bevel(vest, P.OLIVE, 1, 1, 14, 14, 4, 1)
    vest.rect(3, 9, 6, 12, P.OLIVE[4])
    vest.rect(9, 9, 12, 12, P.OLIVE[4])
    write_tex('block/tactical_vest', vest)
    write_json('models/block/armor_stand_military.json', block_model(
        {'d': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame', 'v': f'{BLK}tactical_vest', 'o': f'{BLK}olive_plate'},
        [
            box_el((2, 0, 3), (14, 1.5, 13), 'd', 'd', 'd', 'd'),
            box_el((7.2, 1.5, 7.2), (8.8, 12, 8.8), 'i', 'i', 'i', 'i'),
            box_el((3.5, 10.5, 7.3), (12.5, 11.8, 8.7), 'i', 'i', 'i', 'i'),
            box_el((4, 5, 5.5), (12, 12, 10.5), 'v', 'v', 'v', 'v', uv=(0, 0, 16, 16)),
            box_el((5.2, 12.2, 5.2), (10.8, 16, 10.8), 'o', 'o', 'o', 'd'),
        ]))
    write_horizontal_bs('armor_stand_military')
    write_json('models/item/armor_stand_military.json', item_block(f'{BLK}armor_stand_military'))

    # ==================================================================================================================
    # 5c. Military field hospital (7 IDs; no red-cross symbols)
    # ==================================================================================================================
    mattress = Canvas(16, 16)
    soft_burlap(mattress, P.ASH_WARM, 0, 0, 15, 15, 'mat', base=4.5, contrast=0.16)
    bevel(mattress, P.ASH_WARM, 0, 0, 15, 15, 6, 3)
    write_tex('block/hospital_mattress', mattress)

    # 5c.1..2 military_hospital_bed_head & _foot
    write_json('models/block/military_hospital_bed_head.json', block_model(
        {'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate', 'm': f'{BLK}hospital_mattress', 'p': f'{BLK}sleeping_pillow'},
        [
            box_el((1, 0, 1), (2.5, 6, 2.5), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 1), (15, 6, 2.5), 'i', 'i', 'i', 'i'),
            box_el((1, 6, 1), (15, 14.5, 2.2), 'o', 'o', 'o', 'o'),
            box_el((1, 5, 1), (15, 6.8, 16), 'o', 'o', 'o', 'o'),
            box_el((1.5, 6.8, 2.2), (14.5, 10, 16), 'm', 'm', 'm', 'm'),
            box_el((3, 10, 3), (13, 12, 7), 'p', 'p', 'p', 'p'),
        ]))
    write_json('models/block/military_hospital_bed_foot.json', block_model(
        {'i': f'{BLK}iron_frame', 'o': f'{BLK}olive_plate', 'm': f'{BLK}hospital_mattress', 't': f'{BLK}tent_canvas'},
        [
            box_el((1, 0, 13.5), (2.5, 6, 15), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 13.5), (15, 6, 15), 'i', 'i', 'i', 'i'),
            box_el((1, 6, 13.8), (15, 12, 15), 'o', 'o', 'o', 'o'),
            box_el((1, 5, 0), (15, 6.8, 15), 'o', 'o', 'o', 'o'),
            box_el((1.5, 6.8, 0), (14.5, 10, 13.8), 'm', 'm', 'm', 'm'),
            box_el((1.5, 9.8, 1), (14.5, 10.6, 10), 't', 't', 't', 't'),
        ]))
    write_horizontal_bs('military_hospital_bed_head')
    write_horizontal_bs('military_hospital_bed_foot')
    write_json('models/item/military_hospital_bed_head.json', item_block(f'{BLK}military_hospital_bed_head'))
    write_json('models/item/military_hospital_bed_foot.json', item_block(f'{BLK}military_hospital_bed_foot'))

    # 5c.3 field_operating_table
    write_json('models/block/field_operating_table.json', block_model(
        {'s': f'{BLK}military_stainless', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
        [
            box_el((4, 0, 4), (12, 2, 12), 'd', 'd', 's', 'd'),
            box_el((6.5, 2, 6.5), (9.5, 10.5, 9.5), 's', 's', 's', 's'),
            box_el((1, 10.5, 1), (15, 12.2, 15), 's', 's', 's', 's'),
            box_el((2, 12.2, 2), (14, 13.2, 14), 'o', 'o', 'o', 'o'),
        ]))
    write_horizontal_bs('field_operating_table')
    write_json('models/item/field_operating_table.json', item_block(f'{BLK}field_operating_table'))

    # 5c.4 surgical_lamp (on / off / broken)
    for st in ('on', 'off', 'broken'):
        slm = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(slm, P.IRON, 0, 0, 15, 15, 5, 1)
        col = (240, 252, 255, 255) if st == 'on' else (P.CALCITE[2] if st == 'off' else P.CHARCOAL[2])
        slm.rect(3, 3, 6, 6, col); slm.rect(9, 3, 12, 6, col)
        slm.rect(3, 9, 6, 12, col); slm.rect(9, 9, 12, 12, col)
        if st == 'broken':
            slm.rect(9, 9, 12, 12, P.CHARCOAL[0])
        write_tex(f'block/surgical_lamp_{st}', slm)
        write_json(f'models/block/surgical_lamp_{st}.json', block_model(
            {'l': f'{BLK}surgical_lamp_{st}', 's': f'{BLK}military_stainless', 'o': f'{BLK}olive_plate'},
            [
                box_el((6.8, 12.5, 6.8), (9.2, 16, 9.2), 's', 's', 's', 's'),
                box_el((2, 10.5, 2), (14, 12.5, 14), 'o', 'o', 'o', 'l', uv_top=(0, 0, 16, 16)),
            ]))
    write_state_bs('surgical_lamp', 'state', ('on', 'off', 'broken'))
    write_json('models/item/surgical_lamp.json', item_block(f'{BLK}surgical_lamp_on'))

    # 5c.5 medicine_cabinet (glass front + red stripe band, NO red cross)
    med_cab = Canvas(16, 16)
    metal(med_cab, P.OLIVE, 0, 0, 15, 15, 'medcab', base=3)
    bevel(med_cab, P.IRON, 0, 0, 15, 15, 5, 1)
    med_cab.rect(2, 2, 13, 10, P.TEAL[2])
    med_cab.hline(3, 12, 6, P.IRON[3])
    for bx in (4, 7, 10):
        med_cab.rect(bx, 3, bx + 1, 5, P.CALCITE[5])
        med_cab.rect(bx, 7, bx + 1, 9, LED_RED[4] if bx == 7 else P.MANA[4])
    med_cab.hline(1, 14, 12, LED_RED[3])
    write_tex('block/medicine_cabinet', med_cab)
    write_json('models/block/medicine_cabinet.json', block_model(
        {'f': f'{BLK}medicine_cabinet', 'o': f'{BLK}olive_plate'},
        [box_el((1, 0, 2), (15, 16, 16), 'f', 'o', 'o', 'o', uv=(0, 0, 16, 16))]))
    write_horizontal_bs('medicine_cabinet')
    write_json('models/item/medicine_cabinet.json', item_block(f'{BLK}medicine_cabinet'))

    # 5c.6 vital_monitor (on / off / broken)
    for st in ('on', 'off', 'broken'):
        vm = Canvas(16, 16, fill=P.CHARCOAL[1])
        bevel(vm, P.OLIVE, 0, 0, 15, 15, 4, 1)
        vm.rect(2, 2, 11, 11, LED_GREEN[0] if st == 'on' else P.CHARCOAL[0])
        if st == 'on':
            for x in range(3, 11):
                py = 7 if x % 3 != 1 else (4 if x % 2 == 0 else 9)
                vm.put(x, py, LED_GREEN[4])
            vm.put(13, 4, LED_GREEN[4])
            vm.put(13, 7, HAZARD[4])
        elif st == 'broken':
            vm.hline(3, 10, 6, P.IRON[5])
            vm.put(13, 4, LED_RED[4])
        write_tex(f'block/vital_monitor_{st}', vm)
        write_json(f'models/block/vital_monitor_{st}.json', block_model(
            {'v': f'{BLK}vital_monitor_{st}', 'o': f'{BLK}olive_plate', 'd': f'{BLK}dark_iron'},
            [box_el((2, 0, 4), (14, 11, 13), 'v', 'o', 'o', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('vital_monitor', 'state', ('on', 'off', 'broken'))
    write_json('models/item/vital_monitor.json', item_block(f'{BLK}vital_monitor_on'))

    # 5c.7 autoclave_sterilizer
    ac_tex = Canvas(16, 16)
    metal(ac_tex, P.CALCITE, 0, 0, 15, 15, 'auto-c', base=3)
    bevel(ac_tex, P.IRON, 0, 0, 15, 15, 5, 1)
    ac_tex.rect(3, 3, 12, 11, P.IRON[2])
    bevel(ac_tex, P.IRON, 3, 3, 12, 11, 5, 1)
    ac_tex.rect(6, 5, 9, 8, HAZARD[4])
    write_tex('block/autoclave_front', ac_tex)
    write_json('models/block/autoclave_sterilizer.json', block_model(
        {'f': f'{BLK}autoclave_front', 's': f'{BLK}military_stainless', 'd': f'{BLK}dark_iron'},
        [
            box_el((2, 0, 2), (14, 13, 14), 'f', 's', 's', 'd', uv=(0, 0, 16, 16)),
            box_el((7, 13, 7), (9, 14, 9), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('autoclave_sterilizer')
    write_json('models/item/autoclave_sterilizer.json', item_block(f'{BLK}autoclave_sterilizer'))

    # ==================================================================================================================
    # 5d. Military barracks living / mess / sanitation (9 IDs)
    # ==================================================================================================================
    # 5d.1 mess_table & 5d.2 mess_bench
    write_json('models/block/mess_table.json', block_model(
        {'o': f'{BLK}olive_plate', 's': f'{BLK}military_stainless', 'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 12, 0), (16, 14, 16), 'o', 'o', 's', 'd'),
            box_el((1, 0, 1), (2.5, 12, 2.5), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 1), (15, 12, 2.5), 'i', 'i', 'i', 'i'),
            box_el((1, 0, 13.5), (2.5, 12, 15), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 13.5), (15, 12, 15), 'i', 'i', 'i', 'i'),
        ]))
    write_horizontal_bs('mess_table')
    write_json('models/item/mess_table.json', item_block(f'{BLK}mess_table'))

    write_json('models/block/mess_bench.json', block_model(
        {'o': f'{BLK}olive_plate', 'i': f'{BLK}iron_frame'},
        [
            box_el((0, 6.5, 4), (16, 8, 12), 'o', 'o', 'o', 'o'),
            box_el((1, 0, 4.5), (2.5, 6.5, 11.5), 'i', 'i', 'i', 'i'),
            box_el((13.5, 0, 4.5), (15, 6.5, 11.5), 'i', 'i', 'i', 'i'),
        ]))
    write_horizontal_bs('mess_bench')
    write_json('models/item/mess_bench.json', item_block(f'{BLK}mess_bench'))

    # 5d.3 canteen_counter
    cc_top = Canvas(16, 16)
    metal(cc_top, P.CALCITE, 0, 0, 15, 15, 'cct', base=3)
    bevel(cc_top, P.IRON, 0, 0, 15, 15, 5, 2)
    cc_top.rect(2, 3, 6, 12, P.IRON[2]); bevel(cc_top, P.IRON, 2, 3, 6, 12, 5, 1)
    cc_top.rect(9, 3, 13, 12, P.IRON[2]); bevel(cc_top, P.IRON, 9, 3, 13, 12, 5, 1)
    write_tex('block/canteen_counter_top', cc_top)
    write_json('models/block/canteen_counter.json', block_model(
        {'o': f'{BLK}olive_plate', 't': f'{BLK}canteen_counter_top', 's': f'{BLK}military_stainless'},
        [full_cube_el('o', 'o', 't', 's')]))
    write_horizontal_bs('canteen_counter')
    write_json('models/item/canteen_counter.json', item_block(f'{BLK}canteen_counter'))

    # 5d.4 water_dispenser_military
    wd_front = Canvas(16, 16)
    metal(wd_front, P.OLIVE, 0, 0, 15, 15, 'wdisp', base=3)
    bevel(wd_front, P.IRON, 0, 0, 15, 15, 4, 1)
    wd_front.rect(3, 2, 12, 8, P.CHARCOAL[1])
    wd_front.put(5, 5, P.TEAL[5])
    wd_front.put(10, 5, LED_RED[4])
    write_tex('block/water_dispenser_front', wd_front)
    write_json('models/block/water_dispenser_military.json', block_model(
        {'f': f'{BLK}water_dispenser_front', 'o': f'{BLK}olive_plate', 'b': f'{BLK}iv_fluid_bag'},
        [
            box_el((3, 0, 3), (13, 10, 13), 'f', 'o', 'o', 'o', uv=(0, 0, 16, 16)),
            box_el((4, 10, 4), (12, 16, 12), 'b', 'b', 'b', 'b'),
        ],
        render_type='minecraft:translucent'))
    write_horizontal_bs('water_dispenser_military')
    write_json('models/item/water_dispenser_military.json', item_block(f'{BLK}water_dispenser_military'))

    # 5d.5 field_stove (on / off / broken)
    for st in ('on', 'off', 'broken'):
        fs = Canvas(16, 16)
        metal(fs, P.CHARCOAL, 0, 0, 15, 15, 'fst', base=2)
        bevel(fs, P.IRON, 0, 0, 15, 15, 4, 1)
        fs.rect(3, 3, 12, 10, (242, 135, 38, 255) if st == 'on' else P.CHARCOAL[0])
        if st == 'on':
            fs.rect(5, 5, 10, 8, HAZARD[5])
        fs.hline(3, 12, 12, P.IRON[4])
        write_tex(f'block/field_stove_{st}', fs)
        write_json(f'models/block/field_stove_{st}.json', block_model(
            {'f': f'{BLK}field_stove_{st}', 'd': f'{BLK}dark_iron', 'i': f'{BLK}iron_frame'},
            [
                box_el((1, 0, 1), (15, 14, 15), 'f', 'd', 'i', 'd', uv=(0, 0, 16, 16)),
                box_el((6, 14, 10), (10, 16, 14), 'd', 'd', 'd', 'd'),
            ]))
    write_state_bs('field_stove', 'state', ('on', 'off', 'broken'))
    write_json('models/item/field_stove.json', item_block(f'{BLK}field_stove_on'))

    # 5d.6 barracks_washbasin
    write_json('models/block/barracks_washbasin.json', block_model(
        {'s': f'{BLK}military_stainless', 'i': f'{BLK}iron_frame', 'd': f'{BLK}dark_iron'},
        [
            box_el((1, 0, 4), (3, 9, 6), 'd', 'd', 'd', 'd'),
            box_el((13, 0, 4), (15, 9, 6), 'd', 'd', 'd', 'd'),
            box_el((0, 9, 2), (16, 13, 16), 's', 's', 's', 'd'),
            box_el((0, 13, 14), (16, 16, 16), 'i', 'i', 'i', 'i'),
            box_el((7, 13, 11), (9, 15, 14), 's', 's', 's', 's'),
        ]))
    write_horizontal_bs('barracks_washbasin')
    write_json('models/item/barracks_washbasin.json', item_block(f'{BLK}barracks_washbasin'))

    # 5d.7 barracks_toilet
    write_json('models/block/barracks_toilet.json', block_model(
        {'s': f'{BLK}military_stainless', 'd': f'{BLK}dark_iron'},
        [
            box_el((4.5, 0, 4), (11.5, 6, 13), 's', 's', 's', 'd'),
            box_el((3.5, 6, 2), (12.5, 7.5, 12), 'd', 'd', 'd', 'd'),
            box_el((3, 7, 11.5), (13, 15, 16), 's', 's', 's', 's'),
        ]))
    write_horizontal_bs('barracks_toilet')
    write_json('models/item/barracks_toilet.json', item_block(f'{BLK}barracks_toilet'))

    # 5d.8 military_bulletin_board (pure graphic pins & zones, NO text)
    mbb = Canvas(16, 16)
    metal(mbb, P.OLIVE, 0, 0, 15, 15, 'mbb', base=2)
    bevel(mbb, P.IRON, 0, 0, 15, 15, 4, 1)
    mbb.rect(2, 2, 13, 13, P.LINEN[3])
    mbb.rect(3, 3, 6, 7, P.CALCITE[5]); mbb.put(4, 3, LED_RED[4])
    mbb.rect(8, 3, 12, 6, HAZARD[4]); mbb.put(10, 3, LED_GREEN[4])
    mbb.rect(4, 9, 11, 12, P.CALCITE[4]); mbb.put(7, 9, P.NAVY[5])
    write_tex('block/military_bulletin_board', mbb)
    write_json('models/block/military_bulletin_board.json', block_model(
        {'b': f'{BLK}military_bulletin_board', 'd': f'{BLK}dark_iron'},
        [box_el((0, 1, 14), (16, 15, 16), 'b', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_horizontal_bs('military_bulletin_board')
    write_json('models/item/military_bulletin_board.json', item_block(f'{BLK}military_bulletin_board'))

    # 5d.9 steel_wardrobe
    wr = Canvas(16, 16)
    metal(wr, P.OLIVE, 0, 0, 15, 15, 'wdrb', base=3)
    bevel(wr, P.OLIVE, 1, 1, 14, 14, 5, 1)
    wr.vline(7, 2, 13, P.OLIVE[1])
    wr.vline(8, 2, 13, P.OLIVE[4])
    wr.put(6, 7, P.IRON[5])
    wr.put(9, 7, P.IRON[5])
    write_tex('block/steel_wardrobe', wr)
    write_json('models/block/steel_wardrobe.json', block_model(
        {'f': f'{BLK}steel_wardrobe', 'o': f'{BLK}olive_plate'},
        [box_el((0, 0, 1), (16, 16, 16), 'f', 'o', 'o', 'o', uv=(0, 0, 16, 16))]))
    write_horizontal_bs('steel_wardrobe')
    write_json('models/item/steel_wardrobe.json', item_block(f'{BLK}steel_wardrobe'))

    # ==================================================================================================================
    # 6. Overrun / fallen damage & replaceable no-collision decals (6 IDs)
    # ==================================================================================================================
    # 6.1 fallen_door
    write_json('models/block/fallen_door.json', block_model(
        {'p': f'{BLK}vault_door_lower', 'd': f'{BLK}dark_iron'},
        [
            box_el((0, 0, 0), (16, 2, 16), 'd', 'd', 'p', 'd'),
            box_el((9, 2, 10), (12, 2.8, 12), 'd', 'd', 'd', 'd'),
        ]))
    write_horizontal_bs('fallen_door')
    write_json('models/item/fallen_door.json', item_block(f'{BLK}fallen_door'))

    # 6.2..6.3 multi-surface decals (bullet_holes, surface_cracks)
    bh_tex = Canvas(16, 16, fill=(0, 0, 0, 0))
    for cx, cy, rad in ((4, 4, 2), (11, 5, 1), (7, 11, 2), (12, 12, 1)):
        for dy in range(-rad, rad + 1):
            for dx in range(-rad, rad + 1):
                if abs(dx) + abs(dy) <= rad + 1:
                    col = P.CHARCOAL[0] if abs(dx) + abs(dy) < rad else P.IRON[2]
                    bh_tex.put(cx + dx, cy + dy, col)
    write_tex('block/bullet_holes', bh_tex)

    cr_tex = Canvas(16, 16, fill=(0, 0, 0, 0))
    for px, py in ((2, 1), (3, 2), (4, 3), (5, 4), (6, 5), (7, 5), (8, 6), (9, 7), (10, 8), (12, 9),
                   (6, 6), (5, 8), (4, 9), (9, 6), (10, 4), (11, 3)):
        cr_tex.put(px, py, P.CHARCOAL[0])
        if px + 1 < 16:
            cr_tex.put(px + 1, py, P.TUFF[1])
    write_tex('block/surface_cracks', cr_tex)

    def write_surface_decal(name: str):
        write_json(f'models/block/{name}_floor.json', block_model(
            {'d': f'{BLK}{name}'}, [box_el((0, 0.15, 0), (16, 0.25, 16), 'd', 'd', 'd', 'd')],
            render_type='minecraft:cutout'))
        write_json(f'models/block/{name}_ceiling.json', block_model(
            {'d': f'{BLK}{name}'}, [box_el((0, 15.75, 0), (16, 15.85, 16), 'd', 'd', 'd', 'd')],
            render_type='minecraft:cutout'))
        write_json(f'models/block/{name}_wall.json', block_model(
            {'d': f'{BLK}{name}'}, [box_el((0, 0, 15.75), (16, 16, 15.85), 'd', 'd', 'd', 'd')],
            render_type='minecraft:cutout'))
        write_json(f'blockstates/{name}.json', {
            'variants': {
                f'face={face},facing={f}': {'model': f'{BLK}{name}_{face}', 'y': horizontal_y(f)}
                for face in ('floor', 'wall', 'ceiling') for f in ('north', 'east', 'south', 'west')
            }
        })
        write_tex(f'item/{name}', bh_tex if name == 'bullet_holes' else cr_tex)
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    write_surface_decal('bullet_holes')
    write_surface_decal('surface_cracks')

    # 6.4..6.6 floor-only decals (broken_glass_debris, scattered_papers, ash_scorch_decal)
    gl_tex = Canvas(16, 16, fill=(0, 0, 0, 0))
    for px, py, col in ((2, 3, (176, 214, 224, 220)), (3, 3, (110, 150, 165, 200)), (5, 8, (185, 224, 232, 220)),
                        (6, 7, (110, 150, 165, 200)), (9, 4, (176, 214, 224, 220)), (12, 10, (140, 185, 198, 210)),
                        (13, 11, (185, 224, 232, 220)), (8, 12, (110, 150, 165, 200)), (4, 13, (176, 214, 224, 220))):
        gl_tex.put(px, py, col)
        if px + 1 < 16:
            gl_tex.put(px + 1, py, col)

    pp_tex = Canvas(16, 16, fill=(0, 0, 0, 0))
    pp_tex.rect(2, 2, 6, 7, P.CALCITE[5]); bevel(pp_tex, P.CALCITE, 2, 2, 6, 7, 6, 3)
    pp_tex.rect(8, 4, 13, 8, P.LINEN[5]); bevel(pp_tex, P.LINEN, 8, 4, 13, 8, 6, 3)
    pp_tex.rect(5, 9, 10, 13, P.CALCITE[4]); bevel(pp_tex, P.CALCITE, 5, 9, 10, 13, 5, 2)

    ash_tex = Canvas(16, 16, fill=(0, 0, 0, 0))
    for y in range(1, 15):
        for x in range(1, 15):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 3.0:
                ash_tex.put(x, y, P.CHARCOAL[0])
            elif d < 5.5 and h01('ash-d', x, y) > 0.35:
                ash_tex.put(x, y, P.GRIME[0])
            elif d < 7.0 and h01('ash-d2', x, y) > 0.65:
                ash_tex.put(x, y, mix(P.GRIME[1], (0, 0, 0, 0), 0.3))

    for name, tex, rt in (
        ('broken_glass_debris', gl_tex, 'minecraft:translucent'),
        ('scattered_papers', pp_tex, 'minecraft:cutout'),
        ('ash_scorch_decal', ash_tex, 'minecraft:translucent'),
    ):
        write_tex(f'block/{name}', tex)
        write_json(f'models/block/{name}.json', block_model(
            {'d': f'{BLK}{name}'}, [box_el((0, 0.15, 0), (16, 0.25, 16), 'd', 'd', 'd', 'd')],
            render_type=rt))
        write_horizontal_bs(name)
        write_tex(f'item/{name}', tex)
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    return written
