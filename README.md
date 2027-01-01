# apoc

《苍穹方舟：魔蚀残响》（工作名）的自研 mod 和策划文档。设计以 [docs/design](docs/design/) 里的策划案为准；分工、流程和代码规则见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 目录

| 目录 | modid | 内容 |
| --- | --- | --- |
| `apoc-lib` | `apoc` | 公共库：事件、服务接口、共享标签、数据格式。不放玩法，用 Jar-in-Jar 打进每个 mod |
| `apoc-fx` | `apoc_fx` | 演出库：运镜、全屏遮盖、视野模糊、景深、电影调色，以及方块和实体的消散。用到的 mod 用 Jar-in-Jar 打进去 |
| `apoc-map` | `apoc_map` | 地图库：地表地形摘要（低分辨率的高度和颜色网格），以及用它画的降落地图、舰桥三维地图、舰下地形和方舟剪影。用到的 mod 用 Jar-in-Jar 打进去 |
| `apoc-ui` | `apoc_ui` | 界面库：各模块界面共用的客户端组件（面板、按钮、页签、列表、物品格和拖放、进度条、数字输入）和一套资源包可替换的皮肤，见 [apoc-ui/README.md](apoc-ui/README.md)。用到的 mod 用 Jar-in-Jar 打进去 |
| `apoc-raid` | `apoc_raid` | 搜打撤核心：刷怪导演、搜刮、撤离、尸体、瘴潮 |
| `apoc-medical` | `apoc_medical` | 医学核心：部位伤、倒地、感染、温度 |
| `apoc-mobs` | `apoc_mobs` | 怪物：感染体、术式核、尸潮 |
| `apoc-ark` | `apoc_ark` | 天空基地：方舟、航行、舱室 |
| `apoc-trade` | `apoc_trade` | 商人与经济 |
| `apoc-anomaly` | `apoc_anomaly` | 异象与遗物 |
| `apoc-facility` | `apoc_facility` | 设施：搭军事基地用的方块，锁着的房间的墙、门、钥匙和磁卡 |
| `apoc-city` | `apoc_city` | 城镇：The Lost Cities 的附属，废弃的镇子在哪、叫什么、朝哪边、长什么草 |
| `apoc-land` | `apoc_land` | 荒野：城镇以外的地，主世界自己的群系换上末世的样子，地面、草木、天色 |
| `apoc-instance` | `apoc_instance` | 副本：单独的维度里现搭现删的建筑，用完整块删掉 |
| `apoc-guns` | `apoc_guns` | 枪：TaCZ 的附属，弹匣、特种弹、复装台、耐久 |
| `apoc-optics` | `apoc_optics` | 夜：真的黑，和手电、头灯、夜视仪、热成像 |
| `apoc-meme` | `apoc_meme` | 抽象：社区和互联网的梗都收在这一个模块里。现在有浴缸和洗澡水 |
| `apoc-skills` | `apoc_skills` | 技能：做什么就练什么。记谁练到几级、一级给多少，别的模块来问 |
| `testmods/jijtest` | — | 只做测试：几个 mod 内嵌不同版本的 lib 时，NeoForge 加载哪一份 |
| `testmods/viewtuner` | `apoc_viewtuner` | 给负责人调样子用，不进整合包：在游戏里按 F6 拉滑条，调 apoc-fx 的黑夜、手电、夜视仪（策划案 apoc-fx 段“视野”） |
| `gradle/apoc-mod.gradle` | — | 所有 mod 共用的构建：NeoForge、运行配置、mods.toml、内嵌库、测试 |
| `docs/design` | — | 策划案和相关规格 |
| [`docs/scene-content.md`](docs/scene-content.md) | — | 场景美术规范：城镇、建筑、屋里、方块做成什么样算好，按什么顺序做，怎么评 |
| [`docs/instance-content.md`](docs/instance-content.md) | — | 副本内容规范：一份副本要写哪些文件，建筑里怎么标位置，怎么检查 |
| [`docs/title-cards.md`](docs/title-cards.md) | — | 字幕卡：序章片头的致谢和演员表、片尾的标题；要改名字、改词看这份 |

公开名都是暂名，modid 在 M1 前冻结（lib 的 `apoc` 已定）。

## 环境

Minecraft 1.21.1、NeoForge 21.1.267、Java 21（Gradle 会自动下载）、ModDevGradle 2.0.148，和 Logos 的 `port/1.21.1` 一致。

```
./gradlew build                          # 构建全部 mod 并跑单元测试，jar 在各自的 build/libs/
./gradlew runGameTestServer              # 每个 mod 各起一个只有 NeoForge、内嵌库和它自己的服务器，跑完 GameTest 退出
./gradlew :apoc-medical:runClient        # 开发客户端，只装内嵌库和这一个 mod
./gradlew :apoc-fx:runClient -PfxScenes  # 给 apoc-fx 的每种效果拍一张图（run/screenshots/），然后退出
```

拍图时加 `-PfxSeed=<目录>`，会先清空运行目录的 `mods/` 和 `shaderpacks/`，再把目录里的 `mods/`、`shaderpacks/`、`config/` 复制进去，用来在 Sodium、Iris 光影下拍同一组图（`config/iris.properties` 选光影包）。给一个空目录就回到原版。改了 apoc-fx 的通道或着色器，要在原版、只装 Sodium、Iris 关光影、Iris + Complementary、Iris + Photon 各拍一遍；Photon 最容易出问题。

## 内嵌库的版本

每个 mod 的 `gradle.properties` 用 `embeds` 写它内嵌哪些库（默认只有 `apoc-lib`；用到演出的加 `apoc-fx`，用到地图的加 `apoc-map`，用到界面库的加 `apoc-ui`，如 `embeds=apoc-lib,apoc-fx`）。构建脚本把接受的版本范围写成 `[构建时的库版本, 下一主版本)`，写进 jar 的 Jar-in-Jar 元数据和 mods.toml。

NeoForge 1.21.1 把各 mod 的范围取交集，从落在交集里的副本中取一份，不保证取最高的。所以下限必须是构建时的版本：这样交集从各 mod 里最新的那个开始，加载的那份一定够新。上限在根目录 `gradle.properties`（`lib_below`、`fx_below`、`map_below`、`ui_below`）。lib 在 M1 开工时定名，升到 1.0.0，上限是 2.0.0，1.x 里只加不改；apoc-fx、apoc-map 和 apoc-ui 仍是 0.x。

## 新增一个 mod

1. 在 `settings.gradle` 里 `include`。
2. 复制任一 mod 的 `build.gradle`，写它自己的 `gradle.properties`（`mod_id`、`mod_name`、`mod_version`、`mod_license`、`mod_description`，需要时加 `embeds`）。
3. 主类加 `@Mod`，至少一个 GameTest。有 mixin 就放 `src/main/resources/<mod_id>.mixins.json`，mods.toml 会自动带上。

## 许可

apoc-lib 用 MIT（策划案已定）。apoc-fx 和其余 mod 的许可待定（见策划案“待决问题”），mods.toml 里暂写 All Rights Reserved。
