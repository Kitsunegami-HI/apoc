"""apoc-facility prepper bunker boss-traversal kit: overhead assist monorail (ceiling_rail) with flush, 4-tall drop
hanger, and upward-suspended mounts plus intact/powered/broken states, and wall/ceiling drive motor box (rail_motor).
"""
from __future__ import annotations

from pathlib import Path

from . import palette as P
from .blocks import bevel, metal, rivet
from .facility import (
    BLK,
    HAZARD,
    LED_GREEN,
    LED_RED,
    asset_writers,
    block_model,
    box_el,
    horizontal_y,
    item_block,
)
from .palette import ramp
from .px import Canvas, h01, mix

COPPER_DIM = ramp('copper_dim', '#382216', '#543523', '#734a31', '#946344', '#b37d59')
COPPER_LIVE = ramp('copper_live', '#225e3c', '#2fa35e', '#49d67c', '#82f5a8', '#c8ffda')
SCORCH = ramp('scorch', '#141517', '#202226', '#2e3136', '#42464d', '#5c616a')


def _make_rail_steel() -> Canvas:
    c = Canvas(16, 16)
    metal(c, P.IRON, 0, 0, 15, 15, 'crail-st', base=2, scratches=0.07)
    for x in range(16):
        c.put(x, 0, P.IRON[1])
        c.put(x, 15, P.IRON[1])
        if x % 4 == 2:
            rivet(c, P.IRON, x, 3)
            rivet(c, P.IRON, x, 12)
    # Brushed steel trolley groove highlight along center
    for x in range(16):
        c.put(x, 7, P.IRON[4])
        c.put(x, 8, P.IRON[3])
    return c


def _make_rail_busbar(powered: bool) -> Canvas:
    r = COPPER_LIVE if powered else COPPER_DIM
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            n = (h01('bus', x, y) - 0.5) * 0.4
            band = 3 if 5 <= y <= 10 else 1
            idx = max(0, min(len(r) - 1, int(round(band + n))))
            c.put(x, y, r[idx])
    for x in range(0, 16, 4):
        c.put(x, 7, r[len(r) - 1] if powered else r[0])
        c.put(x, 8, r[len(r) - 1] if powered else r[0])
    return c


def _make_rail_broken() -> Canvas:
    c = Canvas(16, 16)
    metal(c, SCORCH, 0, 0, 15, 15, 'crail-brk', base=1, scratches=0.14)
    for y in range(16):
        for x in range(16):
            if (x + y * 2) % 7 == 0 and h01('brk-sp', x, y) > 0.55:
                c.put(x, y, COPPER_DIM[3])
            elif h01('brk-ch', x, y) > 0.86:
                c.put(x, y, SCORCH[0])
    return c


def _make_motor_housing() -> Canvas:
    c = Canvas(16, 16)
    metal(c, HAZARD, 0, 0, 15, 15, 'rm-hous', base=3, scratches=0.05)
    bevel(c, HAZARD, 0, 0, 15, 15, 4, 1)
    # Dark gunmetal top band & louver vents
    for y in range(0, 4):
        for x in range(1, 15):
            c.put(x, y, P.IRON[2 if y % 2 == 0 else 1])
    for y in (6, 8, 10, 12):
        for x in range(3, 13):
            c.put(x, y, P.IRON[0])
            c.put(x, y + 1, HAZARD[2])
    for rx, ry in ((1, 5), (14, 5), (1, 14), (14, 14)):
        rivet(c, P.IRON, rx, ry)
    return c


def _make_motor_front(mode: str) -> Canvas:
    """Front control panel: 'on' (green indicator + raised breaker), 'off' (dark lamp + down), 'broken' (charred)."""
    c = Canvas(16, 16)
    if mode == 'broken':
        metal(c, SCORCH, 0, 0, 15, 15, 'rm-fbrk', base=1, scratches=0.14)
        bevel(c, SCORCH, 0, 0, 15, 15, 2, 0)
        # Exposed burnt copper windings in cracked inspection cavity
        for y in range(4, 12):
            for x in range(3, 13):
                if (x + y) % 3 == 0:
                    c.put(x, y, COPPER_DIM[2 if h01('rm-c', x, y) > 0.4 else 1])
                else:
                    c.put(x, y, SCORCH[0])
        for x in range(4, 12):
            c.put(x, 7, P.IRON[2])
        return c

    metal(c, HAZARD, 0, 0, 15, 15, 'rm-f', base=3, scratches=0.04)
    bevel(c, HAZARD, 0, 0, 15, 15, 4, 1)
    # Recessed dark steel instrument bezel
    for y in range(2, 14):
        for x in range(2, 14):
            c.put(x, y, P.IRON[1])
    bevel(c, P.IRON, 2, 2, 13, 13, 0, 3)

    # Status indicator lens (top-left of bezel)
    led = LED_GREEN if mode == 'on' else LED_RED
    for y in range(4, 7):
        for x in range(4, 7):
            c.put(x, y, led[4 if (mode == 'on' and x == 5 and y == 5) else (3 if mode == 'on' else 1)])

    # Analog amp gauge (top-right of bezel)
    for y in range(4, 7):
        for x in range(9, 12):
            c.put(x, y, P.IRON[5])
    c.put(10, 5, LED_GREEN[3] if mode == 'on' else P.IRON[1])

    # Breaker slot (lower center)
    for y in range(8, 13):
        for x in range(6, 10):
            c.put(x, y, P.IRON[0])
    # Highlight indicator bar under breaker
    bar_col = LED_GREEN[3] if mode == 'on' else P.IRON[2]
    for x in range(4, 12):
        c.put(x, 13, bar_col)
    return c


def _make_motor_top() -> Canvas:
    c = Canvas(16, 16)
    metal(c, P.IRON, 0, 0, 15, 15, 'rm-top', base=2, scratches=0.05)
    bevel(c, P.IRON, 0, 0, 15, 15, 3, 1)
    # Central steel drive flange cross matching ceiling_rail width (5..11)
    for i in range(0, 16):
        for j in range(5, 11):
            c.put(i, j, P.IRON[3])
            c.put(j, i, P.IRON[3])
    for rx, ry in ((3, 3), (12, 3), (3, 12), (12, 12)):
        rivet(c, P.IRON, rx, ry)
    return c


def _rail_hub_els(y_base: float, broken: bool) -> list[dict]:
    """I-beam central hub spanning y_base .. y_base + 3 (3px tall)."""
    if broken:
        el1 = box_el((5, y_base + 1.8, 5), (11, y_base + 3.0, 11), 'brk', 'brk', 'brk', 'brk', uv=(5, 5, 11, 11))
        el2 = box_el((5.5, y_base - 0.6, 5.5), (10.5, y_base + 1.8, 10.5), 'brk', 'brk', 'brk', 'brk', uv=(4, 4, 12, 12))
        el2['rotation'] = {'origin': [8, y_base + 1.5, 8], 'axis': 'z', 'angle': 22.5}
        return [el1, el2]
    return [
        # Upper ceiling mounting flange
        box_el((4.5, y_base + 2.0, 4.5), (11.5, y_base + 3.0, 11.5), 'steel', 'steel', 'steel', 'steel', uv=(4, 4, 12, 12)),
        # Central I-beam web
        box_el((6.8, y_base + 0.8, 6.8), (9.2, y_base + 2.0, 9.2), 'steel', 'steel', 'steel', 'steel', uv=(6, 6, 10, 10)),
        # Lower steel trolley flange plate
        box_el((5.0, y_base, 5.0), (11.0, y_base + 0.8, 11.0), 'steel', 'steel', 'steel', 'steel', uv=(5, 5, 11, 11)),
        # Recessed busbar core
        box_el((6.2, y_base + 0.4, 6.2), (9.8, y_base + 1.3, 9.8), 'bus', 'bus', 'bus', 'bus', uv=(4, 4, 12, 12)),
    ]


def _rail_arm_els(y_base: float, broken: bool) -> list[dict]:
    """North-pointing I-beam arm spanning z = 0..5.2 at y_base .. y_base + 3."""
    if broken:
        el = box_el((5.4, y_base + 0.2, 0.0), (10.6, y_base + 2.6, 4.6), 'brk', 'brk', 'brk', 'brk', uv=(5, 0, 11, 6))
        el['rotation'] = {'origin': [8, y_base + 2.0, 0], 'axis': 'x', 'angle': -22.5}
        return [el]
    return [
        # Upper flange
        box_el((5.0, y_base + 2.0, 0.0), (11.0, y_base + 3.0, 5.2), 'steel', 'steel', 'steel', 'steel', uv=(5, 0, 11, 6)),
        # Central web
        box_el((7.0, y_base + 0.8, 0.0), (9.0, y_base + 2.0, 5.2), 'steel', 'steel', 'steel', 'steel', uv=(7, 0, 9, 6)),
        # Twin lower I-beam rails leaving a visible trolley slot along the center underside
        box_el((5.0, y_base, 0.0), (6.8, y_base + 0.8, 5.2), 'steel', 'steel', 'steel', 'steel', uv=(5, 0, 7, 6)),
        box_el((9.2, y_base, 0.0), (11.0, y_base + 0.8, 5.2), 'steel', 'steel', 'steel', 'steel', uv=(9, 0, 11, 6)),
        # Recessed electrical busbar inside slot
        box_el((6.8, y_base + 0.4, 0.0), (9.2, y_base + 1.0, 5.2), 'bus', 'bus', 'bus', 'bus', uv=(6, 0, 10, 6)),
    ]


def _drop_hanger_els(broken: bool) -> list[dict]:
    """Ceiling anchor plate (Y = 14.5..16) and twin steel drop-hanger rods (Y = 3..14.5) for 4-tall halls."""
    tex = 'brk' if broken else 'steel'
    return [
        box_el((4.5, 14.5, 4.5), (11.5, 16.0, 11.5), tex, tex, tex, tex, uv=(4, 4, 12, 12)),
        box_el((5.4, 3.0, 7.2), (6.6, 14.5, 8.8), tex, tex, tex, tex, uv=(5, 2, 7, 14)),
        box_el((9.4, 3.0, 7.2), (10.6, 14.5, 8.8), tex, tex, tex, tex, uv=(9, 2, 11, 14)),
    ]


def _motor_els(mode: str, wall: bool) -> list[dict]:
    """Drive motor housing (2..14, Y=6..16, 2..14), rail coupling collar, breaker lever, and optional wall bracket."""
    housing = 'brk' if mode == 'broken' else 'housing'
    els = [
        # Main industrial drive housing
        box_el((2.0, 6.0, 2.0), (14.0, 14.2, 14.0), 'front', housing, 'top', 'dark', uv=(0, 0, 16, 16), back=housing),
        # Upper ceiling mounting & rail drive collar (Y = 13.5..16) aligning with ceiling_rail arms on all 4 sides
        box_el((4.5, 13.5, 0.5), (11.5, 16.0, 15.5), 'dark', 'dark', 'top', 'dark', uv=(4, 0, 12, 16)),
        box_el((0.5, 13.5, 4.5), (15.5, 16.0, 11.5), 'dark', 'dark', 'top', 'dark', uv=(0, 4, 16, 12)),
    ]
    # 3D manual shutoff breaker handle on the North front face (z = 0.6..2.0)
    if mode == 'on':
        els.append(box_el((6.6, 10.6, 0.8), (9.4, 12.2, 2.0), 'handle_on', 'dark', 'handle_on', 'dark', uv=(5, 5, 11, 11)))
    elif mode == 'off':
        els.append(box_el((6.6, 7.4, 0.8), (9.4, 9.0, 2.0), 'handle_off', 'dark', 'handle_off', 'dark', uv=(5, 5, 11, 11)))
    else:
        bent = box_el((6.6, 7.2, 0.7), (9.4, 8.8, 2.0), 'brk', 'dark', 'brk', 'dark', uv=(5, 5, 11, 11))
        bent['rotation'] = {'origin': [8, 8.0, 2.0], 'axis': 'z', 'angle': -22.5}
        els.append(bent)

    if wall:
        # Rear wall-mount backplate + armored pull-conduit drop against the South (back) face
        els.append(box_el((3.0, 2.0, 14.0), (13.0, 16.0, 16.0), 'dark', 'dark', 'top', 'dark', uv=(2, 0, 14, 16)))
        els.append(box_el((6.8, 2.0, 12.6), (9.2, 6.0, 14.0), housing, housing, 'dark', 'dark', uv=(6, 0, 10, 6)))
    return els


def export(root: Path) -> list[Path]:
    _, written, write_tex, write_json, _, _ = asset_writers(root)

    # --- 1. Textures ------------------------------------------------------------------------------------------------
    write_tex('block/ceiling_rail_steel', _make_rail_steel())
    write_tex('block/ceiling_rail_busbar_off', _make_rail_busbar(False))
    write_tex('block/ceiling_rail_busbar_on', _make_rail_busbar(True))
    write_tex('block/ceiling_rail_broken', _make_rail_broken())

    write_tex('block/rail_motor_housing', _make_motor_housing())
    write_tex('block/rail_motor_top', _make_motor_top())
    write_tex('block/rail_motor_front_on', _make_motor_front('on'))
    write_tex('block/rail_motor_front_off', _make_motor_front('off'))
    write_tex('block/rail_motor_front_broken', _make_motor_front('broken'))

    # --- 2. ceiling_rail models & multipart blockstate --------------------------------------------------------------
    rail_tex_map = {
        'off': {'steel': f'{BLK}ceiling_rail_steel', 'bus': f'{BLK}ceiling_rail_busbar_off', 'brk': f'{BLK}ceiling_rail_broken'},
        'on': {'steel': f'{BLK}ceiling_rail_steel', 'bus': f'{BLK}ceiling_rail_busbar_on', 'brk': f'{BLK}ceiling_rail_broken'},
        'broken': {'steel': f'{BLK}ceiling_rail_steel', 'bus': f'{BLK}ceiling_rail_busbar_off', 'brk': f'{BLK}ceiling_rail_broken'},
    }

    for mode in ('off', 'on', 'broken'):
        brk = mode == 'broken'
        write_json(f'models/block/ceiling_rail_hub_flush_{mode}.json',
                   block_model(rail_tex_map[mode], _rail_hub_els(13.0, brk)))
        write_json(f'models/block/ceiling_rail_arm_flush_{mode}.json',
                   block_model(rail_tex_map[mode], _rail_arm_els(13.0, brk)))
        write_json(f'models/block/ceiling_rail_hub_drop_{mode}.json',
                   block_model(rail_tex_map[mode], _drop_hanger_els(brk) + _rail_hub_els(0.0, brk)))
        write_json(f'models/block/ceiling_rail_arm_drop_{mode}.json',
                   block_model(rail_tex_map[mode], _rail_arm_els(0.0, brk)))

    # Upward suspension struts (Y = 16..32px) for mount=suspended
    up_hanger_els = [
        box_el((5.4, 16.0, 7.2), (6.6, 31.0, 8.8), 'steel', 'steel', 'steel', 'steel', uv=(5, 0, 7, 16)),
        box_el((9.4, 16.0, 7.2), (10.6, 31.0, 8.8), 'steel', 'steel', 'steel', 'steel', uv=(9, 0, 11, 16)),
        box_el((4.5, 30.5, 4.5), (11.5, 32.0, 11.5), 'steel', 'steel', 'steel', 'steel', uv=(4, 4, 12, 12)),
    ]
    write_json('models/block/ceiling_rail_hanger_up.json',
               block_model({'steel': f'{BLK}ceiling_rail_steel'}, up_hanger_els))

    # Crisp full-span straight I-beam item preview model
    item_els = [
        box_el((5.0, 14.8, 0.0), (11.0, 16.0, 16.0), 'steel', 'steel', 'steel', 'steel', uv=(5, 0, 11, 16)),
        box_el((7.0, 13.6, 0.0), (9.0, 14.8, 16.0), 'steel', 'steel', 'steel', 'steel', uv=(7, 0, 9, 16)),
        box_el((5.0, 12.8, 0.0), (6.8, 13.6, 16.0), 'steel', 'steel', 'steel', 'steel', uv=(5, 0, 7, 16)),
        box_el((9.2, 12.8, 0.0), (11.0, 13.6, 16.0), 'steel', 'steel', 'steel', 'steel', uv=(9, 0, 11, 16)),
        box_el((6.8, 13.2, 0.0), (9.2, 13.8, 16.0), 'bus', 'bus', 'bus', 'bus', uv=(6, 0, 10, 16)),
    ]
    write_json('models/block/ceiling_rail_item.json', block_model(rail_tex_map['on'], item_els))
    write_json('models/item/ceiling_rail.json', item_block(f'{BLK}ceiling_rail_item'))

    multipart = []
    # Upward struts whenever mount=suspended
    multipart.append({'when': {'mount': 'suspended'}, 'apply': {'model': f'{BLK}ceiling_rail_hanger_up'}})

    mode_conds = [
        ('off', {'broken': 'false', 'powered': 'false'}),
        ('on', {'broken': 'false', 'powered': 'true'}),
        ('broken', {'broken': 'true'}),
    ]
    mount_groups = [
        ('flush', 'flush|suspended'),
        ('drop', 'drop'),
    ]
    for mkey, mval in mount_groups:
        for mode, cond in mode_conds:
            multipart.append({
                'when': {'mount': mval, **cond},
                'apply': {'model': f'{BLK}ceiling_rail_hub_{mkey}_{mode}'},
            })
            for dname, yrot in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
                apply_obj = {'model': f'{BLK}ceiling_rail_arm_{mkey}_{mode}'}
                if yrot:
                    apply_obj['y'] = yrot
                multipart.append({
                    'when': {'mount': mval, dname: 'true', **cond},
                    'apply': apply_obj,
                })
    write_json('blockstates/ceiling_rail.json', {'multipart': multipart})

    # --- 3. rail_motor models & blockstate --------------------------------------------------------------------------
    for mode in ('on', 'off', 'broken'):
        tex = {
            'housing': f'{BLK}rail_motor_housing',
            'front': f'{BLK}rail_motor_front_{mode}',
            'top': f'{BLK}rail_motor_top',
            'dark': f'{BLK}dark_iron',
            'brk': f'{BLK}ceiling_rail_broken',
            'handle_on': f'{BLK}ceiling_rail_busbar_on',
            'handle_off': f'{BLK}ceiling_rail_busbar_off',
        }
        for wall in (False, True):
            suffix = f'{mode}_wall' if wall else mode
            write_json(f'models/block/rail_motor_{suffix}.json', block_model(tex, _motor_els(mode, wall)))

    motor_variants = {}
    for facing in ('north', 'east', 'south', 'west'):
        yrot = horizontal_y(facing)
        for wall in ('false', 'true'):
            for powered in ('false', 'true'):
                for broken in ('false', 'true'):
                    mode = 'broken' if broken == 'true' else ('on' if powered == 'true' else 'off')
                    suffix = f'{mode}_wall' if wall == 'true' else mode
                    entry = {'model': f'{BLK}rail_motor_{suffix}'}
                    if yrot:
                        entry['y'] = yrot
                    motor_variants[f'broken={broken},facing={facing},powered={powered},wall={wall}'] = entry
    write_json('blockstates/rail_motor.json', {'variants': motor_variants})
    write_json('models/item/rail_motor.json', item_block(f'{BLK}rail_motor_on'))

    return written
