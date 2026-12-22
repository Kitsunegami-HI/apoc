"""apoc-facility's items: the keys, the keycards and the port's passes; and the dried blood on the floors. The blocks are
drawn by {@code kits}.

What other generators share is here too: the ramps of concrete, warning stripes and signal lights, and the small helpers
that write block and item models.
"""
from __future__ import annotations

import math
from pathlib import Path
from PIL import Image

from . import export as exp
from . import palette as P
from .blocks import bevel
from .palette import ramp
from .px import Canvas, h01, mix, outline

MOD = 'facility'
NS = 'apoc_facility'
BLK = f'{NS}:block/'
ITM = f'{NS}:item/'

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
CARD_PURPLE = ramp('card_purple', '#260d40', '#3c1566', '#56208f', '#7430bd', '#9452d9', '#b885ed', '#dfc4fa')
CARD_GOLD = ramp('card_gold', '#4d3206', '#78500b', '#a87212', '#d69920', '#f0bf3c', '#fae078', '#fff3b8')
CARD_BLUE_IND = ramp('card_blue_ind', '#0c2440', '#143c6b', '#1e589c', '#2b77cc', '#4e9af0', '#84bef7', '#bddcfc')
IDEA_YELLOW = ramp('idea_yellow', '#785a08', '#a37b10', '#cc9c1a', '#ebb82a', '#f7cf54', '#fce38a')
DRIED_BLOOD = ramp('dried_blood', '#210506', '#380a0c', '#541114', '#6e1b1d', '#852828')


def fspec(tex: str, uv, cull: str | None = None) -> dict:
    f = {'uv': [round(v, 3) if isinstance(v, float) else v for v in uv], 'texture': '#' + tex}
    if cull:
        f['cullface'] = cull
    return f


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

    return written, write_tex, write_json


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


def _draw_keycard_badge(r, stripe_col, seed: str) -> Canvas:
    """Industrial RFID lanyard badge icon clearly distinct from military solid keycards."""
    c = Canvas(16, 16)
    # Dark lanyard loop peeking from top
    c.vline(6, 0, 2, P.CHARCOAL[1])
    c.vline(9, 0, 2, P.CHARCOAL[1])
    c.hline(6, 9, 0, P.CHARCOAL[2])
    # Card shell (vertical badge 3..12 x 2..14)
    c.rect(3, 2, 12, 14, r[2])
    bevel(c, r, 3, 2, 12, 14, 5, 1)
    # Slot punch hole
    c.hline(6, 9, 3, (0, 0, 0, 0))
    # High-visibility industrial header bar
    c.hline(4, 11, 5, stripe_col)
    c.hline(4, 11, 6, mix(stripe_col, r[5], 0.35))
    # White RFID chip & ID strip
    c.rect(5, 8, 7, 10, CARD_GOLD[6] if r is CARD_GOLD else (235, 240, 245, 255))
    c.hline(9, 10, 8, r[5])
    c.hline(9, 10, 10, r[5])
    c.hline(4, 11, 12, r[1])
    # Subtle sheen pixel
    c.put(4, 3, r[6])
    return c


def dried_blood() -> tuple[Canvas, Canvas]:
    """The four splashes the decals are cut from, and the icon."""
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
    bld_icon = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            dx, dy = (x - 7.5) / 5.2, (y - 7.5) / 4.6
            d = dx * dx + dy * dy + 0.50 * (h01('bld-ic', x // 2, y // 2) - 0.5)
            if d < 0.72:
                bld_icon.put(x, y, DRIED_BLOOD[0 if d < 0.3 else (1 if d < 0.55 else 2)])
            elif d < 0.96 and h01('bld-is', x, y) > 0.74:
                bld_icon.put(x, y, DRIED_BLOOD[2])
    return bld, bld_icon


def export(root: Path) -> list[Path]:
    written, write_tex, write_json = asset_writers(root)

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

    for name, r, stripe in (
        ('industrial_worker_card', CARD_BLUE_IND, IDEA_YELLOW[4]),
        ('industrial_customs_card', CARD_PURPLE, CARD_BLUE_IND[5]),
        ('industrial_master_card', CARD_GOLD, (255, 250, 210, 255)),
    ):
        write_tex(f'item/{name}', _draw_keycard_badge(r, stripe, name))
        write_json(f'models/item/{name}.json', item_generated(f'{ITM}{name}'))

    splashes, icon = dried_blood()
    write_tex('block/blood_decal', splashes)
    write_tex('item/blood_decal', icon)
    write_json('models/item/blood_decal.json', item_generated(f'{ITM}blood_decal'))
    return written
