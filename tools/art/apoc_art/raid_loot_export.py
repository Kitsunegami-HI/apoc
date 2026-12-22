"""Exports all expanded apoc-raid loot assets: 47 material/food icons and 22 collectible icons, the biological and
medical loot (21 icons and three collectibles), 3D block models, blockstates, and separate_transforms item models (2D
icon in GUI/search slots, 3D model in hands)."""
from __future__ import annotations

from pathlib import Path

from . import (
    medical_loot,
    raid_batch2_collectibles,
    raid_batch2_wearables_foods,
    raid_collectibles,
    raid_expansion_icons,
    raid_mythics,
)
from .icons import write_items

HANDS = ('thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand')
HANDS_AND_HEAD = HANDS + ('head',)
HELD_DISPLAY = {
    'thirdperson_righthand': {'rotation': [65, 0, 0], 'translation': [0, 2.0, 1.5], 'scale': [0.45, 0.45, 0.45]},
    'thirdperson_lefthand': {'rotation': [65, 0, 0], 'translation': [0, 2.0, 1.5], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [8, 155, 0], 'translation': [0.5, 2.5, 0.5], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_lefthand': {'rotation': [8, 155, 0], 'translation': [0.5, 2.5, 0.5], 'scale': [0.45, 0.45, 0.45]},
}
BOWL_HELD_DISPLAY = {
    **HELD_DISPLAY,
    # Inverted upside-down over the player's head as a porcelain Class-6 helmet!
    'head': {'rotation': [180, 0, 0], 'translation': [0, 7.5, 0], 'scale': [1.65, 1.55, 1.65]},
}
FACING_Y = (('north', 0), ('east', 90), ('south', 180), ('west', 270))


def _export_collectible_set(assets: Path, ids, icons: dict, blocks: dict, has_active: set[str]) -> list[Path]:
    from .export import model_json

    out: list[Path] = []
    for name in ids:
        icon_path = assets / 'textures/item' / f'{name}.png'
        icon_path.parent.mkdir(parents=True, exist_ok=True)
        out.append(icons[name]().save(icon_path))

        out.extend(blocks[name](False).write(assets, f'collectible/{name}'))
        active_model = f'apoc_raid:block/collectible/{name}'
        if name in has_active:
            out.extend(blocks[name](True).write(assets, f'collectible/{name}_active'))
            active_model = f'apoc_raid:block/collectible/{name}_active'

        # Blockstate: 4 horizontal facings x active boolean
        variants = {}
        for facing, y in FACING_Y:
            base_entry = {'model': f'apoc_raid:block/collectible/{name}'}
            act_entry = {'model': active_model}
            if y:
                base_entry['y'] = y
                act_entry['y'] = y
            variants[f'facing={facing},active=false'] = base_entry
            variants[f'facing={facing},active=true'] = act_entry
        bs_path = assets / 'blockstates' / f'{name}.json'
        bs_path.parent.mkdir(parents=True, exist_ok=True)
        bs_path.write_text(model_json({'variants': variants}), encoding='utf-8')
        out.append(bs_path)

        # 3D held perspective model
        held_path = assets / 'models/item/collectible' / f'{name}.json'
        held_path.parent.mkdir(parents=True, exist_ok=True)
        held_path.write_text(model_json({
            'parent': f'apoc_raid:block/collectible/{name}',
            'display': HELD_DISPLAY,
        }), encoding='utf-8')
        out.append(held_path)

        # Item model: 2D icon in GUI/ground/fixed, 3D model when held in hands
        item_path = assets / 'models/item' / f'{name}.json'
        item_path.parent.mkdir(parents=True, exist_ok=True)
        item_path.write_text(model_json({
            'parent': 'neoforge:item/default',
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'apoc_raid:item/{name}'},
            'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_raid:item/{name}'}},
            'perspectives': {hand: {'parent': f'apoc_raid:item/collectible/{name}'} for hand in HANDS},
        }), encoding='utf-8')
        out.append(item_path)

    return out


def _export_batch2_specials(assets: Path) -> list[Path]:
    from .export import model_json

    out: list[Path] = []
    wf = raid_batch2_wearables_foods

    # 1. Batch 2 foods (explosive_dish + 3-stage doctor_kettle)
    out.extend(write_items(assets, [('explosive_dish', wf.FOOD_ICONS['explosive_dish'])]))
    for k in ('doctor_kettle', 'doctor_kettle_noodles', 'doctor_kettle_pouring'):
        icon_path = assets / 'textures/item' / f'{k}.png'
        icon_path.parent.mkdir(parents=True, exist_ok=True)
        out.append(wf.FOOD_ICONS[k]().save(icon_path))
    for child in ('doctor_kettle_noodles', 'doctor_kettle_pouring'):
        p = assets / 'models/item' / f'{child}.json'
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(model_json({
            'parent': 'minecraft:item/generated',
            'textures': {'layer0': f'apoc_raid:item/{child}'},
        }), encoding='utf-8')
        out.append(p)
    kettle_model = assets / 'models/item/doctor_kettle.json'
    kettle_model.parent.mkdir(parents=True, exist_ok=True)
    kettle_model.write_text(model_json({
        'parent': 'minecraft:item/generated',
        'textures': {'layer0': 'apoc_raid:item/doctor_kettle'},
        'overrides': [
            {'predicate': {'apoc_raid:kettle_stage': 0.4}, 'model': 'apoc_raid:item/doctor_kettle_noodles'},
            {'predicate': {'apoc_raid:kettle_stage': 0.8}, 'model': 'apoc_raid:item/doctor_kettle_pouring'},
        ],
    }), encoding='utf-8')
    out.append(kettle_model)

    # 2. Blue-and-white striped bowl (3D block + upside-down "head" helmet perspective!)
    bowl_icon = assets / 'textures/item/blue_white_bowl.png'
    out.append(wf.BOWL_ICON().save(bowl_icon))
    out.extend(wf.BOWL_BLOCK(False).write(assets, 'collectible/blue_white_bowl'))
    out.extend(wf.BOWL_BLOCK(True).write(assets, 'collectible/blue_white_bowl_active'))
    bowl_variants = {}
    for facing, y in FACING_Y:
        b = {'model': 'apoc_raid:block/collectible/blue_white_bowl'}
        a = {'model': 'apoc_raid:block/collectible/blue_white_bowl_active'}
        if y:
            b['y'] = y
            a['y'] = y
        bowl_variants[f'facing={facing},active=false'] = b
        bowl_variants[f'facing={facing},active=true'] = a
    bowl_bs = assets / 'blockstates/blue_white_bowl.json'
    bowl_bs.write_text(model_json({'variants': bowl_variants}), encoding='utf-8')
    out.append(bowl_bs)
    bowl_held = assets / 'models/item/collectible/blue_white_bowl.json'
    bowl_held.write_text(model_json({
        'parent': 'apoc_raid:block/collectible/blue_white_bowl',
        'display': BOWL_HELD_DISPLAY,
    }), encoding='utf-8')
    out.append(bowl_held)
    bowl_item = assets / 'models/item/blue_white_bowl.json'
    bowl_item.write_text(model_json({
        'parent': 'neoforge:item/default',
        'loader': 'neoforge:separate_transforms',
        'textures': {'particle': 'apoc_raid:item/blue_white_bowl'},
        'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'apoc_raid:item/blue_white_bowl'}},
        'perspectives': {p: {'parent': 'apoc_raid:item/collectible/blue_white_bowl'} for p in HANDS_AND_HEAD},
    }), encoding='utf-8')
    out.append(bowl_item)

    # 3. Two-block-tall Ripe Mango Cardboard Box (lower + upper halves)
    mango_icon = assets / 'textures/item/ripe_mango_box.png'
    out.append(wf.MANGO_BOX_ICON().save(mango_icon))
    out.extend(wf.MANGO_BOX_LOWER().write(assets, 'collectible/ripe_mango_box_lower'))
    out.extend(wf.MANGO_BOX_UPPER().write(assets, 'collectible/ripe_mango_box_upper'))
    mango_variants = {}
    for facing, y in FACING_Y:
        lo = {'model': 'apoc_raid:block/collectible/ripe_mango_box_lower'}
        hi = {'model': 'apoc_raid:block/collectible/ripe_mango_box_upper'}
        if y:
            lo['y'] = y
            hi['y'] = y
        mango_variants[f'facing={facing},half=lower'] = lo
        mango_variants[f'facing={facing},half=upper'] = hi
    mango_bs = assets / 'blockstates/ripe_mango_box.json'
    mango_bs.write_text(model_json({'variants': mango_variants}), encoding='utf-8')
    out.append(mango_bs)
    mango_held = assets / 'models/item/collectible/ripe_mango_box.json'
    mango_held.write_text(model_json({
        'parent': 'apoc_raid:block/collectible/ripe_mango_box_upper',
        'display': HELD_DISPLAY,
    }), encoding='utf-8')
    out.append(mango_held)
    mango_item = assets / 'models/item/ripe_mango_box.json'
    mango_item.write_text(model_json({
        'parent': 'neoforge:item/default',
        'loader': 'neoforge:separate_transforms',
        'textures': {'particle': 'apoc_raid:item/ripe_mango_box'},
        'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'apoc_raid:item/ripe_mango_box'}},
        'perspectives': {hand: {'parent': 'apoc_raid:item/collectible/ripe_mango_box'} for hand in HANDS},
    }), encoding='utf-8')
    out.append(mango_item)

    return out


def export(root: Path) -> list[Path]:
    from .export import assets

    a = assets(root, 'raid', 'apoc_raid')
    out = write_items(a, raid_expansion_icons.ITEMS)
    out.extend(_export_collectible_set(a, raid_collectibles.COLLECTIBLE_IDS, raid_collectibles.ICONS,
                                       raid_collectibles.BLOCKS, raid_collectibles.HAS_ACTIVE))
    out.extend(_export_collectible_set(a, raid_mythics.MYTHIC_IDS, raid_mythics.ICONS,
                                       raid_mythics.BLOCKS, raid_mythics.HAS_ACTIVE))
    out.extend(_export_collectible_set(a, raid_batch2_collectibles.BATCH2_IDS, raid_batch2_collectibles.ICONS,
                                       raid_batch2_collectibles.BLOCKS, raid_batch2_collectibles.HAS_ACTIVE))
    out.extend(_export_batch2_specials(a))
    out.extend(write_items(a, medical_loot.ITEMS))
    out.extend(_export_collectible_set(a, medical_loot.COLLECTIBLE_IDS, medical_loot.ICONS,
                                       medical_loot.BLOCKS, medical_loot.HAS_ACTIVE))
    return out
