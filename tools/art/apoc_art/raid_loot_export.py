"""Exports all expanded apoc-raid loot assets: 47 material/food icons and 22 collectible icons, 3D block models,
blockstates, and separate_transforms item models (2D icon in GUI/search slots, 3D model in hands)."""
from __future__ import annotations

from pathlib import Path

from . import raid_collectibles, raid_expansion_icons, raid_mythics
from .icons import write_items

HANDS = ('thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand')
HELD_DISPLAY = {
    'thirdperson_righthand': {'rotation': [65, 0, 0], 'translation': [0, 2.0, 1.5], 'scale': [0.45, 0.45, 0.45]},
    'thirdperson_lefthand': {'rotation': [65, 0, 0], 'translation': [0, 2.0, 1.5], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [8, 155, 0], 'translation': [0.5, 2.5, 0.5], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_lefthand': {'rotation': [8, 155, 0], 'translation': [0.5, 2.5, 0.5], 'scale': [0.45, 0.45, 0.45]},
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


def export(root: Path) -> list[Path]:
    from .export import assets

    a = assets(root, 'raid', 'apoc_raid')
    out = write_items(a, raid_expansion_icons.ITEMS)
    out.extend(_export_collectible_set(a, raid_collectibles.COLLECTIBLE_IDS, raid_collectibles.ICONS,
                                       raid_collectibles.BLOCKS, raid_collectibles.HAS_ACTIVE))
    out.extend(_export_collectible_set(a, raid_mythics.MYTHIC_IDS, raid_mythics.ICONS,
                                       raid_mythics.BLOCKS, raid_mythics.HAS_ACTIVE))
    return out
