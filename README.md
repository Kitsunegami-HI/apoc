# apoc

《苍穹方舟：魔蚀残响》（工作名）的自研 mod 和策划文档。设计以 [docs/design](docs/design/) 里的策划案为准。

## 目录

| 目录 | modid | 内容 |
| --- | --- | --- |
| `apoc-lib` | `apoc` | 公共库：事件、服务接口、共享标签、数据格式。不放玩法，用 Jar-in-Jar 打进每个 mod |
| `apoc-fx` | `apoc_fx` | 演出库：运镜、全屏遮盖、视野模糊、景深、电影调色。用到的 mod 用 Jar-in-Jar 打进去 |
| `apoc-raid` | `apoc_raid` | 搜打撤核心：刷怪导演、搜刮、撤离、尸体、瘴潮 |
| `apoc-medical` | `apoc_medical` | 医学核心：部位伤、倒地、感染、温度 |
| `apoc-mobs` | `apoc_mobs` | 怪物：感染体、术式核、尸潮 |
| `apoc-ark` | `apoc_ark` | 天空基地：方舟、航行、舱室 |
| `apoc-trade` | `apoc_trade` | 商人与经济 |
| `apoc-anomaly` | `apoc_anomaly` | 异象与遗物 |
| `testmods/jijtest` | — | 只做测试：几个 mod 内嵌不同版本的 lib 时，NeoForge 加载哪一份 |
| `gradle/apoc-mod.gradle` | — | 所有 mod 共用的构建：NeoForge、运行配置、mods.toml、内嵌库、测试 |
| `docs/design` | — | 策划案和相关规格 |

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

## 规则

摘自策划案“自研 Mod 架构与职责边界”，改规则先改策划案。

- 每个 mod 只强制依赖 NeoForge 和内嵌的库。mod 之间不 import 对方的类，只经 lib 的事件、服务接口、标签和数据包注册表交流；对方缺席时降级，不报错。
- lib 只放契约，不放物品、方块、实体、玩法数值和状态、逐 tick 逻辑、第三方兼容代码、mixin。同一主版本只能加，不能改。
- apoc-fx 的规矩（插入点、只读最终画面和自己的深度、光敏、着色器命名）见策划案的 apoc-fx 段。
- 每个 mod 单独装也要能玩：`runGameTestServer` 就是单装检查，各 mod 的 GameTest 必须在只有内嵌库的环境里通过。
- GameTest 和开发用的场景放在 `gametest` 包，结构放在 `data/<modid>/structure/gametest/`，都不进玩家下载的 jar。不需要世界的逻辑写 JUnit（`src/test/java`）。
- 第三方联动写在 `compat/<modid>/`，编译期可选，运行时先检查对方在不在；不 mixin 第三方 mod。

## 内嵌库的版本

每个 mod 的 `gradle.properties` 用 `embeds` 写它内嵌哪些库（默认只有 `apoc-lib`；用到演出的写 `embeds=apoc-lib,apoc-fx`）。构建脚本把接受的版本范围写成 `[构建时的库版本, 下一主版本)`，写进 jar 的 Jar-in-Jar 元数据和 mods.toml。

NeoForge 1.21.1 把各 mod 的范围取交集，从落在交集里的副本中取一份，不保证取最高的。所以下限必须是构建时的版本：这样交集从各 mod 里最新的那个开始，加载的那份一定够新。上限在根目录 `gradle.properties`（`lib_below`、`fx_below`）。契约冻结（M1）前 lib 是 0.x；冻结时升到 1.0.0，上限改成 2.0.0。

## 新增一个 mod

1. 在 `settings.gradle` 里 `include`。
2. 复制任一 mod 的 `build.gradle`，写它自己的 `gradle.properties`（`mod_id`、`mod_name`、`mod_version`、`mod_license`、`mod_description`，需要时加 `embeds`）。
3. 主类加 `@Mod`，至少一个 GameTest。有 mixin 就放 `src/main/resources/<mod_id>.mixins.json`，mods.toml 会自动带上。

## 许可

apoc-lib 用 MIT（策划案已定）。apoc-fx 和其余 mod 的许可待定（见策划案“待决问题”），mods.toml 里暂写 All Rights Reserved。
