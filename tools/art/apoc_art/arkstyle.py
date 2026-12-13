"""The ark's hull, windows, balustrades and lights, in the repair station's colours."""
from __future__ import annotations

from pathlib import Path

from .arkkit import CHAMPAGNE, GRAPHITE, HOLO, IVORY, NS, STONE, WARN, flat, ivory, stone
from .blockmodel import SIDES, Block, Tx
from .facility import block_model, full_cube_el, item_block, item_generated
from .medical_facility_kit import _export_slab, _export_stairs
from .px import CLEAR, Canvas, mix


def _wall() -> Canvas:
    c = Canvas(16, 16, IVORY[5])
    # One recessed joint, with clipped corners where it meets the horizontal joint.
    for x, y in ((2, 0), (1, 1), (1, 13), (2, 14)):
        c.put(x, y, IVORY[3])
    c.vline(0, 2, 12, IVORY[3])
    c.vline(1, 2, 12, IVORY[6])
    c.hline(0, 15, 15, IVORY[3])
    return c


def _tiles() -> Canvas:
    c = Canvas(16, 16)
    paint = stone(5)
    for y in range(16):
        for x in range(16):
            sample = paint(Tx('up', x, y, 16, 16, x + 0.5, 16, y + 0.5))
            c.put(x, y, mix(STONE[5], sample, 0.35))
    c.hline(0, 15, 15, STONE[3])
    c.vline(15, 0, 15, STONE[3])
    return c


def _frame() -> Canvas:
    c = Canvas(16, 16, GRAPHITE[3])
    c.hline(1, 14, 0, GRAPHITE[5])
    c.vline(0, 1, 14, GRAPHITE[4])
    c.hline(0, 15, 15, GRAPHITE[1])
    c.vline(15, 0, 14, GRAPHITE[2])
    c.points(((1, 1), (14, 1), (1, 14), (14, 14)), GRAPHITE[4])
    return c


def _rune_panel(write_tex) -> dict:
    # Cut the rune into the ivory skin. A luminous lining just behind it shows through the narrow slit.
    wall = _wall()
    cyan = mix(HOLO[4], CHAMPAGNE[5], 0.35)
    for x, y in enumerate((8, 8, 8, 8, 8, 7, 6, 6, 6, 6, 7, 8, 8, 8, 8, 8)):
        wall.put(x, y, CLEAR)
    write_tex('ark_rune_panel', wall)
    write_tex('ark_rune_panel_line', Canvas(16, 16, cyan))
    body = full_cube_el('side', 'side', 'end', 'end')
    glow = full_cube_el('line', 'line', 'line', 'line')
    glow['from'], glow['to'] = [0.03125, 0, 0.03125], [15.96875, 16, 15.96875]
    glow['faces'] = {face: glow['faces'][face] for face in SIDES}
    glow.update(shade=False, neoforge_data={'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False})
    return block_model({'end': NS + 'ark_ivory_panel', 'side': NS + 'ark_rune_panel', 'line': NS + 'ark_rune_panel_line'},
                       [body, glow], render_type='minecraft:cutout')


def _light_panel(write_tex) -> dict:
    c = Canvas(16, 16, IVORY[5])
    c.rect(1, 1, 14, 14, IVORY[3])
    c.rect(2, 2, 13, 13, CHAMPAGNE[6])
    c.rect(3, 3, 12, 12, mix(IVORY[6], CHAMPAGNE[6], 0.35))
    write_tex('ark_light_panel', c)
    body = full_cube_el('body', 'body', 'body', 'body')
    del body['faces']['up']
    elements = [body]
    # The diffuser and the four sides of its rim share a plane with no overlapping faces.
    for x0, z0, x1, z1 in ((0, 0, 16, 2), (0, 14, 16, 16), (0, 2, 2, 14), (14, 2, 16, 14), (2, 2, 14, 14)):
        element = {'from': [x0, 16, z0], 'to': [x1, 16, z1],
                   'faces': {'up': {'texture': '#front', 'uv': [x0, z0, x1, z1], 'cullface': 'up'}}}
        if (x0, z0, x1, z1) == (2, 2, 14, 14):
            element.update(shade=False, neoforge_data={'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False})
        elements.append(element)
    return block_model({'body': NS + 'ark_ivory_panel', 'front': NS + 'ark_light_panel'}, elements)


def _lamp() -> Block:
    b = Block(NS + 'ark_lamp')
    b.box((5, 0, 5), (11, 2, 11), {'side': lambda t: GRAPHITE[4 - t.j], 'all': flat(GRAPHITE[3])})
    b.box((7, 2, 7), (9, 8, 9), ivory(5), sheet='stem', only=SIDES)
    b.box((6, 8, 6), (10, 13, 10), lambda t: mix(IVORY[6], CHAMPAGNE[6], 0.55 if t.edge == 0 else 0.2),
          sheet='diffuser', skip=('up',), lit=True)
    b.box((5, 13, 5), (11, 14, 11), {'side': flat(CHAMPAGNE[4]), 'up': ivory(5), 'down': flat(IVORY[4])},
          sheet='shade')
    return b


def _connections(name: str) -> dict:
    parts = [{'apply': {'model': NS + name + '_post'}}]
    for direction, side, turn, cap, cap_turn in (
            ('north', 'side', 0, 'noside', 0), ('east', 'side', 90, 'noside_alt', 0),
            ('south', 'side_alt', 0, 'noside_alt', 90), ('west', 'side_alt', 90, 'noside', 270)):
        for connected, part, y in (('true', side, turn), ('false', cap, cap_turn)):
            model = {'model': f'{NS}{name}_{part}'}
            if y:
                model['y'] = y
            parts.append({'when': {direction: connected}, 'apply': model})
    return {'multipart': parts}


def _railing(part: str) -> Block:
    b = Block(NS + 'ark_railing_' + part)
    lo, hi = (7.5, 0, 7.5), (8.5, 16, 8.5)
    gold = flat(CHAMPAGNE[4])
    if part == 'post':
        b.box(lo, hi, gold, only=('up', 'down'))
        return b
    face = {'side': 'north', 'side_alt': 'south', 'noside': 'north', 'noside_alt': 'east'}[part]
    b.plane(lo, hi, face, gold)
    if part in ('side', 'side_alt'):
        z0, z1 = (0, 7.5) if face == 'north' else (8.5, 16)
        for y in (3, 13):
            b.box((7.5, y, z0), (8.5, y + 1, z1), {'up': flat(CHAMPAGNE[5]), 'all': gold},
                  skip=('south' if face == 'north' else 'north',))
    return b


def export(root: Path) -> list[Path]:
    from .export import assets, model_json
    a = assets(root, 'ark', 'apoc_ark')
    written = []

    def write_json(rel, obj):
        path = a / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(obj), encoding='utf-8')
        written.append(path)

    def write_tex(name, c):
        written.append(c.save(a / 'textures/block' / (name + '.png')))

    def block(name, model, variants=None):
        write_json(f'models/block/{name}.json', model)
        write_json(f'models/item/{name}.json', item_block(NS + name))
        write_json(f'blockstates/{name}.json', {'variants': variants or {'': {'model': NS + name}}})

    def cube(name, c, end=None, variants=None, cutout=False):
        write_tex(name, c)
        if end:
            model = {'parent': 'minecraft:block/cube_column', 'textures': {'side': NS + name, 'end': NS + end}}
        else:
            model = {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + name}}
        if cutout:
            model['render_type'] = 'minecraft:cutout'
        block(name, model, variants)

    cube('ark_ivory_panel', _wall())
    trimmed = _wall()
    trimmed.hline(0, 15, 0, CHAMPAGNE[5])
    trimmed.hline(0, 15, 15, CHAMPAGNE[4])
    cube('ark_ivory_panel_trimmed', trimmed, end='ark_ivory_panel')
    block('ark_rune_panel', _rune_panel(write_tex))

    cube('ark_stone_tiles', _tiles())
    inlaid = _tiles()
    inlaid.vline(15, 0, 15, CHAMPAGNE[4])
    write_tex('ark_stone_tiles_inlaid', inlaid)
    name = 'ark_stone_tiles_inlaid'
    block(name, {'parent': 'minecraft:block/cube_column', 'textures': {'side': NS + 'ark_stone_tiles', 'end': NS + name}},
          {f'facing={f}': {'model': NS + name, 'y': y} for f, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))})
    polished = Canvas(16, 16, STONE[5])
    polished.hline(0, 15, 15, mix(STONE[5], STONE[4], 0.22))
    cube('ark_polished_stone', polished)
    for base in ('ark_ivory_panel', 'ark_stone_tiles', 'ark_polished_stone'):
        textures = {face: NS + base for face in ('top', 'bottom', 'side')}
        _export_slab(write_json, base + '_slab', base, textures, NS)
        if base != 'ark_polished_stone':
            _export_stairs(write_json, base + '_stairs', textures, NS)

    cube('ark_graphite_frame', _frame())
    shaft = Canvas(16, 16, IVORY[5])
    for x in (3, 11):
        shaft.vline(x, 1, 14, IVORY[3])
        shaft.vline(x + 1, 1, 14, IVORY[6])
    shaft.hline(0, 15, 0, CHAMPAGNE[5])
    shaft.hline(0, 15, 15, CHAMPAGNE[4])
    end = Canvas(16, 16, IVORY[4])
    end.rect(1, 1, 14, 14, IVORY[5])
    write_tex('ark_pillar_end', end)
    pillar = {'model': NS + 'ark_pillar'}
    cube('ark_pillar', shaft, 'ark_pillar_end',
         {'axis=y': pillar, 'axis=z': {**pillar, 'x': 90}, 'axis=x': {**pillar, 'x': 90, 'y': 90}})

    glass = Canvas(16, 16, CHAMPAGNE[4])
    glass.rect(1, 1, 14, 14, CLEAR)
    cube('ark_glass', glass, cutout=True)
    pane = 'ark_glass_pane'
    glass.vline(7, 0, 15, CHAMPAGNE[4])
    write_tex(pane, glass)
    write_tex(pane + '_edge', Canvas(16, 16, CHAMPAGNE[5]))
    rail = 'ark_railing'
    for part in ('post', 'side', 'side_alt', 'noside', 'noside_alt'):
        write_json(f'models/block/{pane}_{part}.json', {
            'parent': 'minecraft:block/template_glass_pane_' + part, 'render_type': 'minecraft:cutout',
            'textures': {'pane': NS + pane, 'edge': NS + pane + '_edge'}})
        written.extend(_railing(part).write(a, rail + '_' + part))
    rail_icon = Canvas(16, 16)
    for x in (1, 8, 14):
        rail_icon.vline(x, 0, 15, CHAMPAGNE[4])
    for y in (2, 12):
        rail_icon.hline(0, 15, y, CHAMPAGNE[5])
    write_tex(rail, rail_icon)
    for name in (pane, rail):
        write_json(f'blockstates/{name}.json', _connections(name))
        write_json(f'models/item/{name}.json', item_generated(NS + name))

    name = 'ark_light_panel'
    block(name, _light_panel(write_tex), {
        f'facing={f}': {'model': NS + name, 'x': x, 'y': y}
        for f, x, y in (('up', 0, 0), ('down', 180, 0), ('north', 90, 0), ('east', 90, 90),
                        ('south', 90, 180), ('west', 90, 270))})
    name = 'ark_lamp'
    written.extend(_lamp().write(a, name, item=name))
    write_json(f'blockstates/{name}.json', {'variants': {'': {'model': NS + name}}})

    hazard = _frame()
    for y in range(16):
        for x in range(16):
            stripe = (x + y) % 8
            if stripe < 3:
                hazard.put(x, y, WARN[4 if stripe == 0 else 3])
    write_tex('ark_hazard_floor', hazard)
    block('ark_hazard_floor', {'parent': 'minecraft:block/cube_bottom_top',
                               'textures': {'top': NS + 'ark_hazard_floor', 'side': NS + 'ark_graphite_frame',
                                            'bottom': NS + 'ark_graphite_frame'}})
    return written
