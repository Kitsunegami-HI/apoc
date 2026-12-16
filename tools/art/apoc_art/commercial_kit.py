"""apoc-facility Phase-3 commercial hypermarket, parking garage & civilian vehicle art generator.

Generates all 16x16 textures, multi-cell vehicle atlases, block/item models, and blockstates for:
  1. Mall architecture, colorful anchor cladding, parking garage roadwork, escalators, & ceiling light
  2. Searchable retail containers (supermarket/hardware/electronics shelves, lit cooler/vending, safe, pallets)
  3. Mall corridor & boutique props (carts, pallet jack, EAS gate, neon & wayfinding signs, ATM, tables)
  4. Multi-cell wrecked vehicles (2x2x4 sedan_wreck, 2x3x5 box_truck_wreck)
"""
from __future__ import annotations

from pathlib import Path

from . import palette as P
from .blocks import bevel, metal, rivet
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
from .medical_facility_kit import (
    AIRLOCK_GLASS,
    BRUSHED_ALU,
    GALV_STEEL,
    MED_RED,
    PVC_YELLOW,
    SCRUB_BLUE,
    _ceramic_grid,
    _export_slab,
    _export_stairs,
)
from .palette import ramp
from .px import Canvas, h01, mix
from .vehicle import Atlas, Box, export_vehicle

TERRAZZO = ramp('terrazzo', '#9a968c', '#b4afa4', '#ccc7bc', '#dfdbd0', '#eeeae0', '#f9f6ee')
ASPHALT = ramp('asphalt', '#14161a', '#1e2126', '#292d33', '#363b42', '#464c54')
IDEA_BLUE = ramp('idea_blue', '#0e2854', '#163b78', '#2052a0', '#2d6cc4', '#508ee0', '#84b7f5')
IDEA_YELLOW = ramp('idea_yellow', '#785a08', '#a37b10', '#cc9c1a', '#ebb82a', '#f7cf54', '#fce38a')
GOSHAN_RED = ramp('goshan_red', '#4a1114', '#6b191e', '#8f242b', '#b5343c', '#d45258', '#eb8084')
OLI_GREEN = ramp('oli_green', '#103b22', '#175431', '#217042', '#2d8f56', '#49b072', '#7cd19c')
SAFETY_ORANGE = ramp('safety_orange', '#6b2c0a', '#943e10', '#bd5418', '#df6d26', '#f28c46')
NEON_PINK = ramp('neon_pink', '#5c1438', '#8c1e54', '#bf2c72', '#eb4494', '#ff7abc', '#ffb5dc')
SEDAN_TEAL = ramp('sedan_teal', '#1f3640', '#2e4d5a', '#406878', '#568596', '#74a3b5')
BIRCH_LAM = ramp('birch_lam', '#735b3d', '#947752', '#b39268', '#cfa97c', '#e6c396')
MALL_GLASS = (132, 206, 228, 132)
NEON_CYAN = (96, 240, 232, 255)


def _draw_cladding(base_ramp, seed: str) -> Canvas:
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            rib = x % 4
            tone = 2.1 if rib == 0 else (3.6 if rib == 1 else (3.0 if rib == 2 else 2.5))
            tone += (h01(seed, x, y) - 0.5) * 0.35
            c.put(x, y, ramp_at(base_ramp, tone))
    c.hline(0, 15, 0, base_ramp[1])
    c.hline(0, 15, 8, base_ramp[1])
    soft_weather(c, 0, 12, 15, 15, P.CHARCOAL[1], 0.16, 0.2, seed + '-w', from_top=False)
    return c


def _draw_wayfinding_sign(sym: str) -> Canvas:
    c = Canvas(16, 16)
    bg_map = {
        'anchor_blue': IDEA_BLUE[2],
        'anchor_red': GOSHAN_RED[2],
        'anchor_green': OLI_GREEN[2],
        'electronics': P.CHARCOAL[2],
        'food': BIRCH_LAM[1],
        'parking': P.CHARCOAL[1],
    }
    border_map = {
        'anchor_blue': IDEA_YELLOW,
        'anchor_red': GOSHAN_RED,
        'anchor_green': OLI_GREEN,
        'electronics': SCRUB_BLUE,
        'food': SAFETY_ORANGE,
        'parking': IDEA_BLUE,
    }
    bg = bg_map[sym]
    c.rect(0, 0, 15, 15, bg)
    bevel(c, border_map[sym], 0, 0, 15, 15, 4, 1)
    fg = TERRAZZO[5]
    if sym == 'anchor_blue':
        # Geometric house / furniture silhouette in IDEA yellow
        c.rect(4, 7, 11, 12, IDEA_YELLOW[4])
        c.hline(3, 12, 6, IDEA_YELLOW[5])
        c.hline(5, 10, 5, IDEA_YELLOW[5])
        c.hline(6, 9, 4, IDEA_YELLOW[5])
        c.rect(7, 9, 8, 12, IDEA_BLUE[1])
    elif sym == 'anchor_red':
        # Grocery apple/crate emblem
        c.rect(5, 5, 10, 11, fg)
        c.rect(6, 4, 9, 4, OLI_GREEN[4])
        c.vline(7, 2, 3, OLI_GREEN[5])
        c.rect(4, 7, 11, 10, GOSHAN_RED[4])
    elif sym == 'anchor_green':
        # Wrench / hardware silhouette
        c.rect(7, 5, 8, 12, fg)
        c.rect(5, 3, 10, 5, fg)
        c.rect(7, 3, 8, 4, OLI_GREEN[2])
    elif sym == 'electronics':
        # Monitor + lightning bolt
        c.rect(3, 4, 12, 10, SCRUB_BLUE[5])
        c.rect(4, 5, 11, 9, P.CHARCOAL[0])
        c.vline(7, 5, 7, NEON_CYAN)
        c.vline(8, 7, 9, NEON_CYAN)
        c.hline(5, 10, 12, BRUSHED_ALU[4])
    elif sym == 'food':
        # Bowl + cup / fork silhouette
        c.rect(3, 9, 10, 12, fg)
        c.rect(4, 8, 9, 8, SAFETY_ORANGE[4])
        c.rect(11, 5, 13, 12, SAFETY_ORANGE[3])
        c.hline(5, 8, 5, TERRAZZO[4])
    else:
        # 'P' parking icon in crisp white inside blue circle/box
        c.rect(3, 3, 12, 12, IDEA_BLUE[3])
        c.vline(5, 4, 12, fg)
        c.hline(5, 10, 4, fg)
        c.hline(5, 10, 8, fg)
        c.vline(10, 5, 7, fg)
    return c


def _flip_x(src: Canvas) -> Canvas:
    out = Canvas(src.w, src.h)
    for y in range(src.h):
        for x in range(src.w):
            out.put(src.w - 1 - x, y, src.get(x, y))
    return out


def _draw_wheel() -> Canvas:
    w = Canvas(12, 12)
    for y in range(12):
        for x in range(12):
            dx, dy = x - 5.5, y - 5.5
            r2 = dx * dx + dy * dy
            if r2 <= 32:
                if r2 <= 9:
                    w.put(x, y, BRUSHED_ALU[4 if r2 <= 3 else 2])
                else:
                    w.put(x, y, P.CHARCOAL[0 if r2 > 22 else 1])
    return w


def _export_sedan(write_tex, write_json) -> None:
    def side(right: bool) -> Canvas:
        c = Canvas(64, 32)
        c.rect(0, 17, 17, 25, SEDAN_TEAL[2])      # hood (z=0..17)
        c.rect(18, 6, 47, 25, SEDAN_TEAL[2])      # cabin (z=18..47)
        c.rect(48, 16, 63, 25, SEDAN_TEAL[2])     # trunk (z=48..63)
        c.rect(19, 8, 45, 16, AIRLOCK_GLASS)      # side windows
        c.vline(31, 8, 16, SEDAN_TEAL[1])         # B-pillar
        c.hline(0, 63, 18, SEDAN_TEAL[3])
        c.hline(0, 63, 25, P.CHARCOAL[1])
        c.rect(1, 20, 4, 22, PVC_YELLOW[4])       # headlight side marker
        c.rect(60, 19, 63, 21, MED_RED[3])        # taillight
        c.rect(24, 18, 27, 19, P.CHARCOAL[0])     # door handle
        c.rect(36, 18, 39, 19, P.CHARCOAL[0])
        soft_weather(c, 0, 10, 63, 25, P.RUST[1], 0.14, 0.25, f'sed-s-{right}', from_top=False)
        return _flip_x(c) if right else c

    def front() -> Canvas:
        c = Canvas(32, 32)
        c.rect(1, 17, 30, 25, SEDAN_TEAL[2])
        c.rect(3, 7, 28, 16, SEDAN_TEAL[1])
        c.rect(5, 8, 26, 15, AIRLOCK_GLASS)
        c.rect(9, 19, 22, 23, P.CHARCOAL[0])      # grille
        c.rect(2, 19, 7, 22, PVC_YELLOW[5])       # headlights
        c.rect(24, 19, 29, 22, PVC_YELLOW[5])
        c.rect(12, 23, 19, 25, TERRAZZO[4])
        return c

    def back() -> Canvas:
        c = Canvas(32, 32)
        c.rect(1, 16, 30, 25, SEDAN_TEAL[2])
        c.rect(3, 7, 28, 15, SEDAN_TEAL[1])
        c.rect(5, 8, 26, 14, AIRLOCK_GLASS)
        c.rect(2, 18, 8, 21, MED_RED[4])
        c.rect(23, 18, 29, 21, MED_RED[4])
        c.rect(13, 20, 18, 22, TERRAZZO[4])
        return c

    def top() -> Canvas:
        c = Canvas(32, 64)
        c.rect(1, 0, 30, 63, SEDAN_TEAL[3])
        c.rect(4, 13, 27, 21, AIRLOCK_GLASS)      # windshield
        c.rect(5, 42, 26, 50, AIRLOCK_GLASS)      # rear glass
        c.rect(3, 22, 28, 41, SEDAN_TEAL[2])
        soft_weather(c, 1, 0, 30, 63, P.RUST[1], 0.14, 0.25, 'sed-top')
        return c

    atlas = Atlas()
    atlas.place('left', side(False))
    atlas.place('right', side(True))
    atlas.place('front', front())
    atlas.place('back', back())
    atlas.place('top', top())
    atlas.place('wheel', _draw_wheel())
    for name, col in (('underside', P.CHARCOAL[1]), ('tyre', P.CHARCOAL[0]),
                      ('darkgrey', P.CHARCOAL[2]), ('black', P.CHARCOAL[0])):
        atlas.place(name, Canvas(4, 4, fill=col))
    write_tex('block/sedan_wreck', atlas.canvas)
    part = Canvas(16, 16)
    metal(part, SEDAN_TEAL, 0, 0, 15, 15, 'sed-p', base=2, scratches=0.05)
    write_tex('block/sedan_wreck_particle', part)

    boxes = [
        Box((1, 5, 0), (31, 15, 18), 'body', 'nweud'),
        Box((1, 5, 18), (31, 26, 48), 'body', 'nsweud'),
        Box((1, 5, 48), (31, 16, 64), 'body', 'sweud'),
        Box((1, 5, -1), (31, 8, 0), 'darkgrey'),
        Box((1, 5, 64), (31, 8, 65), 'darkgrey'),
        Box((3, 3, 6), (29, 5, 58), 'underside', 'nsewd'),
        Box((-2, 16, 19), (1, 19, 21), 'black'),
        Box((31, 16, 19), (34, 19, 21), 'black'),
    ]
    for z0 in (6, 47):
        boxes.append(Box((-0.5, 0, z0), (3.5, 11, z0 + 11), 'decal:wheel', 'nsewd'))
        boxes.append(Box((28.5, 0, z0), (32.5, 11, z0 + 11), 'decal:wheel', 'nsewd'))
    export_vehicle(write_json, 'sedan_wreck', (2, 2, 4), boxes, atlas, f'{BLK}sedan_wreck',
                   f'{BLK}sedan_wreck_particle', horizontal_y)

    icon = Canvas(16, 16)
    icon.rect(1, 8, 14, 11, SEDAN_TEAL[3])
    icon.rect(4, 5, 11, 8, SEDAN_TEAL[3])
    icon.rect(5, 6, 10, 7, AIRLOCK_GLASS)
    icon.rect(2, 11, 4, 13, P.CHARCOAL[0])
    icon.rect(11, 11, 13, 13, P.CHARCOAL[0])
    icon.put(3, 12, BRUSHED_ALU[3])
    icon.put(12, 12, BRUSHED_ALU[3])
    write_tex('item/sedan_wreck', icon)
    write_json('models/item/sedan_wreck.json', item_generated(f'{ITM}sedan_wreck'))


def _export_box_truck(write_tex, write_json) -> None:
    def side(right: bool) -> Canvas:
        c = Canvas(80, 48)
        c.rect(0, 28, 13, 41, TERRAZZO[4])       # hood
        c.rect(14, 12, 29, 41, TERRAZZO[4])      # cab
        c.rect(30, 2, 79, 41, TERRAZZO[5])       # cargo box
        c.rect(16, 15, 27, 24, AIRLOCK_GLASS)
        c.hline(30, 79, 22, SAFETY_ORANGE[3])    # logistics stripe
        c.hline(30, 79, 23, SAFETY_ORANGE[4])
        c.hline(30, 79, 24, IDEA_BLUE[3])
        for rx in range(36, 78, 8):
            c.vline(rx, 4, 40, TERRAZZO[3])
        soft_weather(c, 0, 6, 79, 41, P.RUST[2], 0.14, 0.25, f'bt-s-{right}', from_top=False)
        return _flip_x(c) if right else c

    def front() -> Canvas:
        c = Canvas(32, 48)
        c.rect(1, 28, 30, 41, TERRAZZO[4])
        c.rect(2, 12, 29, 28, TERRAZZO[4])
        c.rect(3, 3, 28, 12, TERRAZZO[3])
        c.rect(4, 15, 27, 25, AIRLOCK_GLASS)
        c.rect(7, 30, 24, 37, P.CHARCOAL[1])
        c.rect(2, 32, 6, 36, PVC_YELLOW[5])
        c.rect(25, 32, 29, 36, PVC_YELLOW[5])
        return c

    def back() -> Canvas:
        c = Canvas(32, 48)
        c.rect(0, 2, 31, 41, TERRAZZO[4])
        c.rect(3, 6, 28, 38, BRUSHED_ALU[3])     # roll-up cargo door
        for y in range(8, 37, 4):
            c.hline(4, 27, y, BRUSHED_ALU[1])
        c.rect(1, 38, 4, 41, MED_RED[4])
        c.rect(27, 38, 30, 41, MED_RED[4])
        return c

    def top() -> Canvas:
        c = Canvas(32, 80)
        c.rect(0, 0, 31, 79, TERRAZZO[4])
        c.rect(3, 14, 28, 22, AIRLOCK_GLASS)
        c.hline(0, 31, 30, SAFETY_ORANGE[3])
        soft_weather(c, 0, 0, 31, 79, P.RUST[1], 0.12, 0.22, 'bt-top')
        return c

    atlas = Atlas()
    atlas.place('left', side(False))
    atlas.place('right', side(True))
    atlas.place('front', front())
    atlas.place('back', back())
    atlas.place('top', top())
    atlas.place('wheel', _draw_wheel())
    for name, col in (('underside', P.CHARCOAL[1]), ('tyre', P.CHARCOAL[0]),
                      ('darkgrey', P.CHARCOAL[2]), ('black', P.CHARCOAL[0])):
        atlas.place(name, Canvas(4, 4, fill=col))
    write_tex('block/box_truck_wreck', atlas.canvas)
    part = Canvas(16, 16)
    metal(part, TERRAZZO, 0, 0, 15, 15, 'bt-p', base=3, scratches=0.04)
    write_tex('block/box_truck_wreck_particle', part)

    boxes = [
        Box((1, 6, 0), (31, 20, 14), 'body', 'nweud'),
        Box((1, 6, 14), (31, 36, 30), 'body', 'nweud'),
        Box((0, 6, 30), (32, 46, 80), 'body', 'nsweud'),
        Box((1, 6, -1), (31, 9, 0), 'darkgrey'),
        Box((2, 4, 80), (30, 7, 82), 'darkgrey'),
        Box((3, 3, 6), (29, 6, 74), 'underside', 'nsewd'),
        Box((-3, 22, 15), (1, 29, 17), 'black'),
        Box((31, 22, 15), (35, 29, 17), 'black'),
    ]
    for z0 in (8, 60):
        boxes.append(Box((-0.5, 0, z0), (3.5, 12, z0 + 12), 'decal:wheel', 'nsewd'))
        boxes.append(Box((28.5, 0, z0), (32.5, 12, z0 + 12), 'decal:wheel', 'nsewd'))
    export_vehicle(write_json, 'box_truck_wreck', (2, 3, 5), boxes, atlas, f'{BLK}box_truck_wreck',
                   f'{BLK}box_truck_wreck_particle', horizontal_y)

    icon = Canvas(16, 16)
    icon.rect(1, 3, 10, 11, TERRAZZO[5])
    icon.rect(11, 5, 13, 11, TERRAZZO[4])
    icon.rect(14, 8, 15, 11, TERRAZZO[4])
    icon.hline(1, 10, 7, SAFETY_ORANGE[3])
    icon.rect(11, 6, 13, 7, AIRLOCK_GLASS)
    icon.rect(2, 12, 4, 14, P.CHARCOAL[0])
    icon.rect(11, 12, 13, 14, P.CHARCOAL[0])
    write_tex('item/box_truck_wreck', icon)
    write_json('models/item/box_truck_wreck.json', item_generated(f'{ITM}box_truck_wreck'))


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

    # --- 1. Architecture, facades & garage (15) ------------------------------------------------------------------
    ter = Canvas(16, 16)
    _ceramic_grid(ter, TERRAZZO, TERRAZZO[2], 0, 0, 15, 15, 8, 8, 'mall-ter')
    for y in range(16):
        for x in range(16):
            if h01('ter-f', x, y) > 0.87:
                ter.put(x, y, TERRAZZO[1 if (x + y) % 2 == 0 else 5])
    write_tex('block/mall_terrazzo_tile', ter)
    write_json('models/block/mall_terrazzo_tile.json', block_model(
        {'t': f'{BLK}mall_terrazzo_tile'}, [full_cube_el('t', 't', 't', 't')]))
    write_cube_bs('mall_terrazzo_tile')
    write_json('models/item/mall_terrazzo_tile.json', item_block(f'{BLK}mall_terrazzo_tile'))
    ter_map = {'bottom': f'{BLK}mall_terrazzo_tile', 'side': f'{BLK}mall_terrazzo_tile', 'top': f'{BLK}mall_terrazzo_tile'}
    _export_stairs(write_json, 'mall_terrazzo_stairs', ter_map)
    _export_slab(write_json, 'mall_terrazzo_slab', 'mall_terrazzo_tile', ter_map)

    asp = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            asp.put(x, y, ramp_at(ASPHALT, 1.5 + 1.1 * (h01('asp', x, y) - 0.5)))
    write_tex('block/asphalt_road', asp)
    write_json('models/block/asphalt_road.json', block_model(
        {'t': f'{BLK}asphalt_road'}, [full_cube_el('t', 't', 't', 't')]))
    write_cube_bs('asphalt_road')
    write_json('models/item/asphalt_road.json', item_block(f'{BLK}asphalt_road'))

    ayl = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            ayl.put(x, y, IDEA_YELLOW[4] if x in (6, 9) else asp.get(x, y))
    write_tex('block/asphalt_yellow_line', ayl)
    write_json('models/block/asphalt_yellow_line.json', block_model(
        {'s': f'{BLK}asphalt_road', 't': f'{BLK}asphalt_yellow_line'}, [full_cube_el('s', 's', 't', 's')]))
    write_horizontal_bs('asphalt_yellow_line')
    write_json('models/item/asphalt_yellow_line.json', item_block(f'{BLK}asphalt_yellow_line'))

    pbc = Canvas(16, 16)
    metal(pbc, GALV_STEEL, 0, 0, 15, 15, 'pbc', base=2, scratches=0.02)
    for y in range(10, 16):
        for x in range(16):
            pbc.put(x, y, HAZARD[(x + y) // 3 % 2])
    write_tex('block/parking_bumper_column', pbc)
    write_json('models/block/parking_bumper_column.json', block_model(
        {'s': f'{BLK}parking_bumper_column', 't': f'{BLK}weathered_concrete'}, [full_cube_el('s', 's', 't', 't')]))
    write_cube_bs('parking_bumper_column')
    write_json('models/item/parking_bumper_column.json', item_block(f'{BLK}parking_bumper_column'))

    for suffix, rp in (('ivory', TERRAZZO), ('blue', IDEA_BLUE), ('yellow', IDEA_YELLOW),
                       ('red', GOSHAN_RED), ('green', OLI_GREEN)):
        name = f'mall_cladding_{suffix}'
        write_tex(f'block/{name}', _draw_cladding(rp, name))
        write_json(f'models/block/{name}.json', block_model(
            {'s': f'{BLK}{name}', 't': f'{BLK}{name}'}, [full_cube_el('s', 's', 't', 't')]))
        write_cube_bs(name)
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}'))

    glass_tex = Canvas(16, 16, fill=MALL_GLASS)
    for e in (0, 15):
        glass_tex.hline(0, 15, e, BRUSHED_ALU[4])
        glass_tex.vline(e, 0, 15, BRUSHED_ALU[4])
    write_tex('block/mall_glass_pane', glass_tex)
    write_hblock('mall_glass_railing',
                 {'g': f'{BLK}mall_glass_pane', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 0, 14.5), (16, 14, 15.5), 'g', 'g', 'm', 'm'),
                  box_el((0, 14, 14), (16, 16, 16), 'm', 'm', 'm', 'm'),
                  box_el((0, 0, 14), (1.5, 14, 16), 'm', 'm', 'm', 'm'),
                  box_el((14.5, 0, 14), (16, 14, 16), 'm', 'm', 'm', 'm')],
                 render_type='minecraft:translucent')

    write_json('models/block/mall_storefront_glass_post.json', block_model(
        {'p': f'{BLK}brushed_aluminum'}, [box_el((7, 0, 7), (9, 16, 9), 'p', 'p', 'p', 'p')]))
    write_json('models/block/mall_storefront_glass_side.json', block_model(
        {'g': f'{BLK}mall_glass_pane', 'p': f'{BLK}brushed_aluminum'},
        [box_el((7.2, 1.5, 0), (8.8, 14.5, 8), 'g', 'g', 'p', 'p'),
         box_el((7, 0, 0), (9, 1.5, 8), 'p', 'p', 'p', 'p'),
         box_el((7, 14.5, 0), (9, 16, 8), 'p', 'p', 'p', 'p')],
        render_type='minecraft:translucent'))
    write_json('blockstates/mall_storefront_glass.json', {
        'multipart': [
            {'apply': {'model': f'{BLK}mall_storefront_glass_post'}},
            {'when': {'north': 'true'}, 'apply': {'model': f'{BLK}mall_storefront_glass_side'}},
            {'when': {'east': 'true'}, 'apply': {'model': f'{BLK}mall_storefront_glass_side', 'y': 90}},
            {'when': {'south': 'true'}, 'apply': {'model': f'{BLK}mall_storefront_glass_side', 'y': 180}},
            {'when': {'west': 'true'}, 'apply': {'model': f'{BLK}mall_storefront_glass_side', 'y': 270}},
        ]
    })
    write_tex('item/mall_storefront_glass', glass_tex)
    write_json('models/item/mall_storefront_glass.json', item_generated(f'{ITM}mall_storefront_glass'))

    esc_t = Canvas(16, 16)
    metal(esc_t, GALV_STEEL, 0, 0, 15, 15, 'esc-t', base=2, scratches=0.02)
    for y in range(2, 15, 2):
        esc_t.hline(2, 13, y, GALV_STEEL[0])
    esc_t.hline(1, 14, 1, IDEA_YELLOW[4])
    esc_t.hline(1, 14, 14, IDEA_YELLOW[4])
    write_tex('block/escalator_step', esc_t)
    esc_s = Canvas(16, 16)
    metal(esc_s, BRUSHED_ALU, 0, 0, 15, 15, 'esc-s', base=3, scratches=0.02)
    esc_s.hline(0, 15, 0, P.CHARCOAL[0])
    esc_s.hline(0, 15, 1, P.CHARCOAL[1])
    esc_s.hline(0, 15, 14, GALV_STEEL[1])
    write_tex('block/escalator_side', esc_s)
    _export_stairs(write_json, 'escalator_stairs', {
        'bottom': f'{BLK}brushed_aluminum', 'top': f'{BLK}escalator_step', 'side': f'{BLK}escalator_side'
    })

    for st in ('on', 'off', 'broken'):
        lc = Canvas(16, 16)
        metal(lc, BRUSHED_ALU, 0, 0, 15, 15, f'mcl-{st}', base=3)
        pane = (255, 246, 224, 255) if st == 'on' else (P.CHARCOAL[2] if st == 'off' else (150, 140, 120, 255))
        lc.rect(2, 2, 13, 13, pane)
        if st == 'broken':
            lc.rect(5, 3, 9, 10, P.CHARCOAL[1])
        write_tex(f'block/mall_ceiling_light_{st}', lc)
        write_json(f'models/block/mall_ceiling_light_{st}.json', block_model(
            {'l': f'{BLK}mall_ceiling_light_{st}', 'm': f'{BLK}brushed_aluminum'},
            [box_el((1, 14, 1), (15, 16, 15), 'm', 'm', 'm', 'l')]))
    write_state_bs('mall_ceiling_light', 'state', ('on', 'off', 'broken'))
    write_json('models/item/mall_ceiling_light.json', item_block(f'{BLK}mall_ceiling_light_on'))

    # --- 2. Searchable commercial containers (9) -----------------------------------------------------------------
    def _export_shelf(name: str, frame_ramp, item_cols: tuple) -> None:
        stocked = Canvas(16, 16)
        stocked.rect(0, 0, 15, 15, P.CHARCOAL[1])
        for sy in (2, 7, 12):
            stocked.hline(1, 14, sy + 2, frame_ramp[3])
            for idx, bx in enumerate((2, 5, 8, 11)):
                col = item_cols[(idx + sy) % len(item_cols)]
                stocked.rect(bx, sy, bx + 2, sy + 1, col)
        bevel(stocked, frame_ramp, 0, 0, 15, 15, 4, 1)
        write_tex(f'block/{name}_stocked', stocked)

        empty = Canvas(16, 16)
        empty.rect(0, 0, 15, 15, P.CHARCOAL[1])
        for sy in (2, 7, 12):
            empty.hline(1, 14, sy + 2, frame_ramp[2])
        bevel(empty, frame_ramp, 0, 0, 15, 15, 3, 1)
        write_tex(f'block/{name}_empty', empty)

        for cond in ('empty', 'stocked', 'collapsed'):
            tf = f'{BLK}{name}_stocked' if cond == 'stocked' else f'{BLK}{name}_empty'
            els = ([box_el((0, 0, 0), (16, 8, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))]
                   if cond == 'collapsed'
                   else [box_el((0, 0, 1), (16, 16, 16), 'f', 'w', 'w', 'w', uv=(0, 0, 16, 16))])
            write_json(f'models/block/{name}_{cond}.json', block_model(
                {'f': tf, 'w': f'{BLK}brushed_aluminum'}, els))
        write_state_bs(name, 'condition', ('empty', 'stocked', 'collapsed'))
        write_json(f'models/item/{name}.json', item_block(f'{BLK}{name}_stocked'))

    _export_shelf('supermarket_shelf', GOSHAN_RED, (IDEA_YELLOW[4], GOSHAN_RED[4], OLI_GREEN[4], TERRAZZO[5]))
    _export_shelf('hardware_shelf', SAFETY_ORANGE, (IDEA_YELLOW[4], SAFETY_ORANGE[3], BRUSHED_ALU[4], IDEA_BLUE[3]))
    _export_shelf('electronics_shelf', IDEA_BLUE, (SCRUB_BLUE[4], P.CHARCOAL[3], NEON_PINK[4], BRUSHED_ALU[5]))

    for st in ('on', 'off', 'broken'):
        dc = Canvas(16, 16)
        metal(dc, BRUSHED_ALU, 0, 0, 15, 15, f'dc-{st}', base=3)
        dc.rect(2, 2, 13, 12, SCRUB_BLUE[5] if st == 'on' else P.CHARCOAL[1])
        if st == 'on':
            for sy in (4, 8):
                dc.hline(3, 12, sy, BRUSHED_ALU[4])
                dc.rect(4, sy - 1, 5, sy - 1, OLI_GREEN[4])
                dc.rect(7, sy - 1, 8, sy - 1, MED_RED[4])
                dc.rect(10, sy - 1, 11, sy - 1, IDEA_YELLOW[4])
        elif st == 'broken':
            dc.rect(5, 4, 10, 9, P.CHARCOAL[0])
        write_tex(f'block/display_cooler_{st}', dc)
        write_json(f'models/block/display_cooler_{st}.json', block_model(
            {'f': f'{BLK}display_cooler_{st}', 's': f'{BLK}brushed_aluminum'},
            [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))]))
    write_state_bs('display_cooler', 'state', ('on', 'off', 'broken'))
    write_json('models/item/display_cooler.json', item_block(f'{BLK}display_cooler_on'))

    for st in ('on', 'off', 'broken'):
        vm = Canvas(16, 16)
        metal(vm, GOSHAN_RED, 0, 0, 15, 15, f'vm-{st}', base=3)
        vm.rect(2, 2, 10, 10, (255, 240, 200, 255) if st == 'on' else P.CHARCOAL[1])
        if st == 'on':
            vm.rect(3, 4, 9, 5, IDEA_BLUE[4])
            vm.rect(3, 7, 9, 8, OLI_GREEN[4])
        elif st == 'broken':
            vm.rect(4, 3, 8, 8, P.CHARCOAL[0])
        vm.rect(11, 4, 14, 9, P.CHARCOAL[1])
        vm.rect(3, 12, 12, 14, P.CHARCOAL[0])
        write_tex(f'block/vending_machine_{st}', vm)
        write_json(f'models/block/vending_machine_{st}.json', block_model(
            {'f': f'{BLK}vending_machine_{st}', 's': f'{BLK}mall_cladding_red'},
            [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))]))
    write_state_bs('vending_machine', 'state', ('on', 'off', 'broken'))
    write_json('models/item/vending_machine.json', item_block(f'{BLK}vending_machine_on'))

    cf_top = Canvas(16, 16)
    cf_top.rect(0, 0, 15, 15, TERRAZZO[4])
    cf_top.rect(2, 2, 13, 13, SCRUB_BLUE[5])
    cf_top.vline(7, 2, 13, BRUSHED_ALU[4])
    write_tex('block/chest_freezer_top', cf_top)
    cf_side = Canvas(16, 16)
    metal(cf_side, TERRAZZO, 0, 0, 15, 15, 'cfs', base=4)
    cf_side.hline(0, 15, 3, IDEA_BLUE[3])
    write_tex('block/chest_freezer_side', cf_side)
    write_hblock('chest_freezer', {'s': f'{BLK}chest_freezer_side', 't': f'{BLK}chest_freezer_top'},
                 [box_el((0, 0, 0), (16, 14, 16), 's', 's', 't', 's', uv=(0, 0, 16, 16))])

    cr = Canvas(16, 16)
    metal(cr, P.CHARCOAL, 0, 0, 15, 15, 'crc', base=2)
    cr.rect(2, 3, 13, 8, BRUSHED_ALU[4])
    cr.rect(4, 10, 11, 13, OLI_GREEN[4])
    write_tex('block/cash_register_counter', cr)
    write_hblock('cash_register_counter', {'f': f'{BLK}cash_register_counter', 's': f'{BLK}asphalt_road',
                                           'm': f'{BLK}brushed_aluminum'},
                 [box_el((0, 0, 0), (16, 12, 16), 's', 's', 'm', 's'),
                  box_el((3, 12, 3), (13, 16, 13), 'f', 's', 'm', 's', uv=(0, 0, 16, 16))])

    cs = Canvas(16, 16)
    metal(cs, P.CHARCOAL, 0, 0, 15, 15, 'csafe', base=1)
    bevel(cs, P.CHARCOAL, 1, 1, 14, 14, 3, 1)
    cs.rect(6, 5, 9, 8, BRUSHED_ALU[5])
    cs.put(7, 6, P.CHARCOAL[0])
    cs.rect(2, 6, 4, 8, BRUSHED_ALU[4])
    write_tex('block/commercial_safe', cs)
    write_hblock('commercial_safe', {'f': f'{BLK}commercial_safe', 's': f'{BLK}dark_iron'},
                 [box_el((1, 0, 1), (15, 14, 15), 'f', 's', 's', 's', uv=(0, 0, 16, 16))])

    pc_s = Canvas(16, 16)
    pc_s.rect(0, 12, 15, 15, BIRCH_LAM[1])
    pc_s.rect(4, 13, 11, 14, P.CHARCOAL[1])
    pc_s.rect(1, 0, 14, 11, BIRCH_LAM[3])
    pc_s.hline(1, 14, 6, BIRCH_LAM[1])
    pc_s.vline(7, 0, 11, BIRCH_LAM[1])
    pc_s.rect(2, 1, 5, 3, TERRAZZO[5])
    write_tex('block/pallet_cargo', pc_s)
    write_hblock('pallet_cargo', {'s': f'{BLK}pallet_cargo'},
                 [box_el((0, 0, 0), (16, 16, 16), 's', 's', 's', 's', uv=(0, 0, 16, 16))])

    # --- 3. Retail & mall props (10) -----------------------------------------------------------------------------
    sc = Canvas(16, 16)
    for x in range(16):
        for y in range(16):
            if x % 3 == 0 or y % 3 == 0:
                sc.put(x, y, BRUSHED_ALU[4])
    write_tex('block/shopping_cart', sc)
    write_hblock('shopping_cart', {'g': f'{BLK}shopping_cart', 'r': f'{BLK}mall_cladding_red', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 5, 2), (13, 13, 14), 'g', 'g', 'g', 'g'),
                  box_el((3, 12, 13), (13, 14, 15), 'r', 'r', 'r', 'r'),
                  box_el((4, 0, 3), (6, 5, 5), 'd', 'd', 'd', 'd'),
                  box_el((10, 0, 11), (12, 5, 13), 'd', 'd', 'd', 'd')],
                 render_type='minecraft:cutout')

    pj = Canvas(16, 16)
    metal(pj, IDEA_YELLOW, 0, 0, 15, 15, 'pjack', base=3)
    write_tex('block/pallet_jack', pj)
    write_hblock('pallet_jack', {'y': f'{BLK}pallet_jack', 'd': f'{BLK}dark_iron'},
                 [box_el((3, 1, 1), (5.5, 3, 13), 'y', 'y', 'y', 'y'),
                  box_el((10.5, 1, 1), (13, 3, 13), 'y', 'y', 'y', 'y'),
                  box_el((3, 3, 12), (13, 10, 15), 'y', 'y', 'y', 'y'),
                  box_el((7, 10, 13), (9, 15, 14.5), 'd', 'd', 'd', 'd')])

    eas = Canvas(16, 16)
    metal(eas, BRUSHED_ALU, 0, 0, 15, 15, 'eas', base=4)
    eas.rect(4, 2, 11, 13, TERRAZZO[5])
    eas.hline(4, 11, 2, MED_RED[4])
    write_tex('block/security_eas_gate', eas)
    write_hblock('security_eas_gate', {'e': f'{BLK}security_eas_gate', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((1, 0, 6), (3.5, 16, 10), 'm', 'e', 'm', 'm', uv=(0, 0, 16, 16)),
                  box_el((12.5, 0, 6), (15, 16, 10), 'm', 'e', 'm', 'm', uv=(0, 0, 16, 16)),
                  box_el((3.5, 14, 7), (12.5, 15.5, 9), 'm', 'm', 'm', 'm')])

    for sym in ('anchor_blue', 'anchor_red', 'anchor_green', 'electronics', 'food', 'parking'):
        write_tex(f'block/mall_wayfinding_sign_{sym}', _draw_wayfinding_sign(sym))
        write_json(f'models/block/mall_wayfinding_sign_{sym}.json', block_model(
            {'s': f'{BLK}mall_wayfinding_sign_{sym}', 'd': f'{BLK}brushed_aluminum'},
            [box_el((1, 2, 15), (15, 14, 16), 's', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('mall_wayfinding_sign', 'symbol',
                   ('anchor_blue', 'anchor_red', 'anchor_green', 'electronics', 'food', 'parking'))
    write_json('models/item/mall_wayfinding_sign.json', item_block(f'{BLK}mall_wayfinding_sign_anchor_blue'))

    for st in ('on', 'off', 'broken'):
        ns = Canvas(16, 16)
        ns.rect(0, 0, 15, 15, P.CHARCOAL[0])
        if st == 'on':
            ns.rect(1, 2, 14, 13, NEON_PINK[4])
            ns.rect(3, 4, 12, 11, P.CHARCOAL[0])
            ns.hline(4, 11, 7, NEON_CYAN)
        elif st == 'broken':
            ns.rect(1, 2, 14, 13, NEON_PINK[2])
            ns.rect(3, 4, 9, 11, P.CHARCOAL[0])
        else:
            ns.rect(1, 2, 14, 13, P.CHARCOAL[2])
        write_tex(f'block/mall_neon_sign_{st}', ns)
        write_json(f'models/block/mall_neon_sign_{st}.json', block_model(
            {'f': f'{BLK}mall_neon_sign_{st}', 'd': f'{BLK}dark_iron'},
            [box_el((0, 1, 14), (16, 15, 16), 'f', 'd', 'd', 'd', uv=(0, 0, 16, 16))]))
    write_state_bs('mall_neon_sign', 'state', ('on', 'off', 'broken'))
    write_json('models/item/mall_neon_sign.json', item_block(f'{BLK}mall_neon_sign_on'))

    write_hblock('display_showcase', {'b': f'{BLK}brushed_aluminum', 'g': f'{BLK}mall_glass_pane',
                                      'w': f'{BLK}mall_terrazzo_tile'},
                 [box_el((0, 0, 0), (16, 8, 16), 'w', 'w', 'b', 'w'),
                  box_el((0.5, 8, 0.5), (15.5, 14, 15.5), 'g', 'g', 'g', 'b')],
                 render_type='minecraft:translucent')

    cl = Canvas(16, 16)
    cl.rect(1, 1, 5, 12, IDEA_BLUE[3])
    cl.rect(6, 1, 10, 12, GOSHAN_RED[3])
    cl.rect(11, 1, 14, 12, OLI_GREEN[3])
    write_tex('block/clothing_rack', cl)
    write_hblock('clothing_rack', {'c': f'{BLK}clothing_rack', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((2, 0, 6), (14, 2, 10), 'm', 'm', 'm', 'm'),
                  box_el((7, 2, 7), (9, 15, 9), 'm', 'm', 'm', 'm'),
                  box_el((1, 4, 5), (15, 15, 11), 'c', 'c', 'm', 'c', uv=(0, 0, 16, 16))])

    fct = Canvas(16, 16)
    metal(fct, BIRCH_LAM, 0, 0, 15, 15, 'fct', base=3, scratches=0.01)
    write_tex('block/food_court_table', fct)
    write_hblock('food_court_table', {'t': f'{BLK}food_court_table', 'm': f'{BLK}brushed_aluminum'},
                 [box_el((6, 0, 6), (10, 12, 10), 'm', 'm', 'm', 'm'),
                  box_el((0, 12, 0), (16, 14, 16), 't', 't', 't', 't')])

    for st in ('on', 'off', 'broken'):
        atm = Canvas(16, 16)
        metal(atm, IDEA_BLUE, 0, 0, 15, 15, f'atm-{st}', base=2)
        atm.rect(3, 2, 12, 7, NEON_CYAN if st == 'on' else P.CHARCOAL[0])
        if st == 'broken':
            atm.rect(5, 3, 9, 6, P.CHARCOAL[1])
        atm.rect(3, 9, 10, 12, BRUSHED_ALU[4])
        atm.hline(4, 11, 14, P.CHARCOAL[0])
        write_tex(f'block/atm_kiosk_{st}', atm)
        write_json(f'models/block/atm_kiosk_{st}.json', block_model(
            {'f': f'{BLK}atm_kiosk_{st}', 's': f'{BLK}mall_cladding_blue'},
            [box_el((1, 0, 1), (15, 16, 16), 'f', 's', 's', 's', uv=(0, 0, 16, 16))]))
    write_state_bs('atm_kiosk', 'state', ('on', 'off', 'broken'))
    write_json('models/item/atm_kiosk.json', item_block(f'{BLK}atm_kiosk_on'))

    mtb = Canvas(16, 16)
    metal(mtb, GALV_STEEL, 0, 0, 15, 15, 'mtb', base=3)
    mtb.hline(0, 15, 2, P.CHARCOAL[1])
    mtb.rect(4, 4, 11, 6, P.CHARCOAL[0])
    write_tex('block/mall_trash_bin', mtb)
    write_hblock('mall_trash_bin', {'f': f'{BLK}mall_trash_bin', 'd': f'{BLK}dark_iron'},
                 [box_el((2, 0, 2), (14, 15, 14), 'f', 'f', 'd', 'd', uv=(0, 0, 16, 16)),
                  box_el((3, 15, 3), (13, 16, 13), 'd', 'd', 'd', 'd')])

    # --- 4. Multi-cell wrecked vehicles (2) ----------------------------------------------------------------------
    _export_sedan(write_tex, write_json)
    _export_box_truck(write_tex, write_json)
    return written
