"""Writes what apoc-guns' special rounds are worth into apoc-trade's value table.

A special round (``tacz:ammo`` with ``apoc_guns:round``) is worth what pressing it on the reloading bench takes: a box of
the calibre (``apoc_guns/box/tacz.json``) out of what the round's reloading data asks (casing, primer, powder and the
bullet), and a share more for the work, as a crafted thing is (``[value] step``, 5 %). Of a tag, the cheapest thing in
it. One value for every calibre each round is pressed in (the round's ``ammo``, less the reloading data's ``except``),
written before the calibre's own value: apoc-trade checks the value that checks more of the item first, so the
calibre's armour-piercing round is not taken for the calibre.

Run from the repository root after apoc-guns' reloading data, its boxes or the values of what goes in change:
python tools/values/special_rounds.py
"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GUNS = ROOT / 'apoc-guns/src/main/resources/data/apoc_guns/apoc_guns'
OUT = ROOT / 'apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/value/rounds.json'
VALUE_FILES = [
    ROOT / 'apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/value/vanilla/ores.json',
    ROOT / 'apoc-raid/src/main/resources/data/apoc_raid/apoc_trade/value/goods.json',
]
STEP = 0.05
"""apoc-trade's ``[value] step``: how much more than what it is made of a crafted thing is worth."""
TAGS = {
    # apoc-raid's cartridge brass: #c:ingots/copper (vanilla's copper ingot) and scrap wiring.
    'apoc_raid:cartridge_brass': ['minecraft:copper_ingot', 'apoc_raid:scrap_wiring'],
}


def read(path: Path) -> dict:
    return json.loads(path.read_text(encoding='utf-8'))


def values() -> dict[str, float]:
    out: dict[str, float] = {}
    for f in VALUE_FILES:
        for item, value in read(f).get('values', {}).items():
            out.setdefault(item, value)
    return out


def cost(part: dict, known: dict[str, float]) -> float:
    """What one part of a press costs: its count of the cheapest thing that will do."""
    of = part['of']
    options = TAGS[of['tag']] if 'tag' in of else [of['item']]
    return min(known[o] for o in options) * part['count']


def rounds() -> list[dict]:
    known = values()
    boxes = read(GUNS / 'box/tacz.json')
    special = []
    for path in sorted((GUNS / 'reloading').glob('*.json')):
        data = read(path)
        if 'round' not in data:
            continue
        round_id = data['round']
        kind = read(GUNS / 'round' / (round_id.split(':')[1] + '.json'))
        press = sum(cost(data[k], known) for k in ('casing', 'primer', 'powder', 'bullet'))
        calibres = kind.get('ammo', list(boxes))
        for calibre in calibres:
            if calibre in data.get('except', []):
                continue
            value = round(press * (1 + STEP) / boxes[calibre] + 1e-9, 2)
            special.append({
                'item': {
                    'items': 'tacz:ammo',
                    'components': {'apoc_guns:round': round_id},
                    'predicates': {'minecraft:custom_data': {'AmmoId': calibre}},
                },
                'value': value,
            })
    return special


def write() -> None:
    lines = ',\n'.join('    ' + json.dumps(s, ensure_ascii=False) for s in rounds())
    text = ('{\n  "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_guns"}],\n'
            '  "special": [\n' + lines + '\n  ]\n}\n')
    OUT.write_text(text, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    write()
