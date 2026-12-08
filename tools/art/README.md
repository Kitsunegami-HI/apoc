# tools/art：代码绘制的美术管线

策划案“美术与氛围”（已决第 7、32 条）：贴图、方块模型、界面精灵都由代码画，产物提交入库，正常构建（`./gradlew build`）不跑这些脚本。照 Logos 附属 `tools/` 的做法：Python + Pillow，一类素材一个模块，同一份代码每次写出同样的字节。

依赖用 [uv](https://docs.astral.sh/uv/) 管（`pyproject.toml`、`uv.lock`），第一次运行时自动建 `.venv`。命令都在仓库根目录跑。

## 现在有什么（第一阶段：样张，#83）

| 模块 | 画什么 |
| --- | --- |
| `palette.py` | 全部色阶：感染体肤色、术式核与裂纹、血 → 灰、魔导城市（凝灰岩、铜、铜绿、紫水晶、方解石、铁、木）、旧职业服装、发色；HUD 的三套状态色 |
| `px.py`、`blocks.py` | 像素画工具：画布、描边、可复现的噪声；木板、金属、倒角、铆钉、风化 |
| `skin.py`、`infected.py` | apoc-mobs 感染体的 64×64 皮肤和共用发光层，按 `InfectedModel` 的贴图布局逐面画 |
| `loot.py`、`pod.py` | apoc-raid 搜刮箱、apoc-ark 降落舱：方块模型 JSON 和 16×16 贴图 |
| `icons.py`、`trade.py` | apoc-medical 医疗物品、apoc-trade 界面图标（16×16） |
| `hud.py` | apoc-medical 身体状态 HUD 的 GUI 精灵：部位遮罩、明暗层、轮廓、伤势记号、九宫格底板、进度条 |
| `iso.py`、`models.py` | 预览用的软件渲染：按游戏的模型几何和贴图布局，把皮肤画到模型上、把方块模型按 JSON 画出来 |
| `sheet.py` | 样张：总览和每样一张放大版 |
| `pack.py` | 预览资源包：把 A/B/C 三版样张盖在各 mod 自己的资源路径上，像整合包资源包那样覆盖 |
| `ingame.py` | 把游戏内截图拼成 A/B/C 并排的对照图 |
| `scenes/` | 只在开发环境用的截图工程（独立的 Gradle 构建，不在 `settings.gradle` 里，不进任何 jar） |

## 出样张

```
uv run --project tools/art apoc-art samples
```

写到 `docs/art/samples/`：`overview.png`（总览）、每样一张放大版、`textures/` 下的原始贴图（游戏里实际用的分辨率）。

## 游戏内截图

截图工程是一个开发用的客户端 mod：建一个超平坦世界，搭一小块凝灰岩、铜、方解石、紫水晶的城区布景，依次选中 A、B、C 三个预览资源包，每个包拍一组场景（感染体白天近景和夜里、搜刮箱、降落舱、HUD 与快捷栏、货架界面），存成 `run/screenshots/apoc-art-<版本>-<场景>.png`，然后退出。被拍的是真的 mod（jar 放在 `run/mods`），换上的是预览资源包；交易图标和 HUD 例外：apoc-trade 的界面现在用原版物品，apoc-medical 的 HUD 还没用精灵，所以这两样由截图工程按它们的布局画出来。

1. 构建要拍的 mod（从带着这些内容的分支）：apoc-mobs、apoc-raid（main），apoc-ark（降落舱所在分支），apoc-medical（药品所在分支，不要带 HUD 的分支，免得两套 HUD 叠在一起）。
2. 布置运行目录（mod、三个预览资源包、客户端选项；会清掉旧截图）：
   ```
   uv run --project tools/art apoc-art scenes <jar> <jar> ...
   ```
3. 拍（会在桌面弹出客户端窗口，拍完自己退出，几分钟）：
   ```
   ./gradlew -p tools/art/scenes runClient
   ```
4. 拼对照图，写到 `docs/art/samples/ingame/`：
   ```
   uv run --project tools/art apoc-art ingame
   ```

## 第二阶段（量产）怎么接

负责人选定版本后，各素材的模块直接写进对应 mod 的 `assets/<modid>/...`（替换占位图），按模块分 PR；`pack.py` 里的路径就是写入的目标路径。各模块的占位生成器（`apoc-mobs/tools/PlaceholderTextures.java` 等）到时删掉。
