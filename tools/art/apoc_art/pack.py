"""Preview resource packs: one per version (A, B, C), laying the samples over the mods' own asset paths, the way the
modpack's resource pack will override them. The in-game screenshot harness (tools/art/scenes) loads them in turn.

Nothing here is written into a mod's assets: the packs go to a run directory that git ignores.
"""
from __future__ import annotations

import json
from pathlib import Path

from . import hud, icons, infected, loot, pod, trade
from .palette import HEALTH_SCHEMES, rgb
from .px import Canvas

PACK_FORMAT = 34  # Minecraft 1.21.1 resource packs


def write_json(path: Path, obj) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def build(version: str, root: Path) -> Path:
    look = next(l for l in infected.LOOKS if l.key == version)
    a = root / 'assets'
    write_json(root / 'pack.mcmeta', {'pack': {'pack_format': PACK_FORMAT,
                                               'description': f'apoc art samples, version {version} (dev preview)'}})

    # apoc-mobs: the infected.
    ent = a / 'apoc_mobs/textures/entity/infected'
    infected.shambler(look).save(ent / 'shambler.png')
    infected.runner(look).save(ent / 'runner.png')
    for name in ('shambler', 'runner'):
        infected.glow(look).save(ent / f'{name}_glow.png')
        infected.flash(look).save(ent / f'{name}_glow_flash.png')

    # apoc-raid: the loot container.
    tex = loot.textures(version)
    ids = {n: f'apoc_raid:block/loot_container_{n}' for n in tex}
    write_json(a / 'apoc_raid/models/block/container/crate.json', loot.model(ids))
    for n, c in tex.items():
        c.save(a / f'apoc_raid/textures/block/loot_container_{n}.png')

    # apoc-ark: the landing pod.
    model, ptex, _ = pod.build(version)
    model = json.loads(json.dumps(model))
    model['textures'] = {k: f'apoc_ark:block/landing_pod_{v}' for k, v in model['textures'].items()}
    write_json(a / 'apoc_ark/models/block/landing_pod.json', model)
    for n, c in ptex.items():
        c.save(a / f'apoc_ark/textures/block/landing_pod_{n}.png')

    # apoc-medical: three item icons.
    pal = icons.MEDICAL[version]
    for name, _, draw in icons.MEDICAL_ITEMS:
        draw(pal).save(a / f'apoc_medical/textures/item/{name}.png')

    # The harness's own stand-ins: trade icons as items, HUD pieces as textures it blits.
    own = a / 'apoc_art_scenes'
    for name, _ in trade.ICONS:
        trade.icon(version, name).save(own / f'textures/item/trade_{name}.png')
    m = hud.mock(version)
    m.save(own / 'textures/gui/hud_mock.png')
    colours = hud.WOUND_COLOURS[version]
    for kind in ('bleed', 'fracture', 'burn', 'pain'):
        hud.glyph(kind, rgb(colours[kind])).save(own / f'textures/gui/wound_{kind}.png')
    hud.bar(0.62, rgb(HEALTH_SCHEMES[version]['ramp'][-1])).save(own / 'textures/gui/bar.png')
    # Colours the harness needs for text, written as data so the Java side stays dumb.
    write_json(own / 'hud_colours.json', {k: int(v.lstrip('#'), 16) for k, v in colours.items()})
    return root
