"""Turns the harness's screenshots (tools/art/scenes: run/screenshots/apoc-art-<version>-<scene>.png) into comparison
strips for docs/art/samples/ingame: one image per scene, versions A, B, C side by side, plus a few crops at full
resolution where pixels matter (the HUD, the hotbar, the shelf screen)."""
from __future__ import annotations

from pathlib import Path

from PIL import Image

from . import sheet

SCENES = (
    ('infected_close', '感染体 · 白天近景'),
    ('infected_night', '感染体 · 夜里（铜灯照明，核和裂纹自发光）'),
    ('loot_container', '搜刮箱'),
    ('landing_pod', '降落舱（B、C 的舱体上半截发黑：现在的方块还是不透光的整方块，光照取不到；ark 改成两格高并 noOcclusion() 后正常）'),
    ('hud', '身体状态 HUD 与快捷栏（HUD 由截图工程按 BodyHud 的布局画出）'),
    ('trade', '货架界面（交易点图标；图标由截图工程的替身物品显示）'),
)
# Full-resolution crops (left, top, right, bottom) of the 1600x900 shots, GUI scale 3.
CROPS = {
    'hud': [('hud_panel', (0, 0, 520, 190)), ('hotbar', (527, 822, 1073, 900))],
    'trade': [('shelf', (536, 196, 1064, 704))],
}


def build(shots: Path, out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    for scene, title in SCENES:
        cols = []
        for v in 'ABC':
            p = shots / f'apoc-art-{v}-{scene}.png'
            if not p.exists():
                print(f'missing {p.name}')
                continue
            img = Image.open(p).convert('RGBA')
            small = img.resize((img.width // 2, img.height // 2), Image.LANCZOS)
            cols.append(sheet.captioned(small, f'版本 {v}', 18, sheet.TEXT))
            for name, box in CROPS.get(scene, []):
                img.crop(box).convert('RGB').save(out / f'{scene}_{name}_{v}.png', optimize=True)
        if not cols:
            continue
        strip = sheet.hstack(cols, gap=12, align='top')
        page = sheet.pad(sheet.vstack([sheet.text_img(title, 22, sheet.TEXT, bold=True), strip], gap=10), 16, sheet.BG)
        page.convert('RGB').save(out / f'{scene}.jpg', quality=90, optimize=True)
        print(f'wrote {scene}.jpg')
