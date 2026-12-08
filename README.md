# apoc

《苍穹方舟：魔蚀残响》（工作名）的自研 mod 和策划文档。设计以 [docs/design](docs/design/) 里的策划案为准。

## 目录

| 目录 | modid | 内容 |
| --- | --- | --- |
| `apoc-lib` | `apoc` | 公共库：事件、服务接口、共享标签、数据格式。不放玩法，用 Jar-in-Jar 打进每个 mod |
| `apoc-raid` | `apoc_raid` | 搜打撤核心：刷怪导演、搜刮、撤离、尸体、瘴潮 |
| `apoc-medical` | `apoc_medical` | 医学核心：部位伤、倒地、感染、温度 |
| `apoc-mobs` | `apoc_mobs` | 怪物：感染体、术式核、尸潮 |
| `apoc-ark` | `apoc_ark` | 天空基地：方舟、航行、舱室 |
| `apoc-trade` | `apoc_trade` | 商人与经济 |
| `apoc-anomaly` | `apoc_anomaly` | 异象与遗物 |
| `gradle/apoc-mod.gradle` | — | 七个 mod 共用的构建：NeoForge、运行配置、mods.toml、内嵌 lib |
| `docs/design` | — | 策划案和相关规格 |

公开名都是暂名，modid 在 M1 前冻结（lib 的 `apoc` 已定）。

## 环境

Minecraft 1.21.1、NeoForge 21.1.267、Java 21（Gradle 会自动下载）、ModDevGradle 2.0.148，和 Logos 的 `port/1.21.1` 一致。

```
./gradlew build                          # 构建全部 mod，jar 在各自的 build/libs/
./gradlew runGameTestServer              # 每个 mod 各起一个只有 NeoForge、lib 和它自己的服务器，跑完 GameTest 退出
./gradlew :apoc-medical:runClient        # 开发客户端，只装 lib 和这一个 mod
./gradlew :apoc-medical:runGameTestServer
```

## 规则

摘自策划案“自研 Mod 架构与职责边界”，改规则先改策划案。

- 每个 mod 只强制依赖 NeoForge 和内嵌的 apoc-lib。mod 之间不 import 对方的类，只经 lib 的事件、服务接口、标签和数据包注册表交流；对方缺席时降级，不报错。
- lib 只放契约，不放物品、方块、实体、玩法数值和状态、逐 tick 逻辑、第三方兼容代码、mixin。同一主版本只能加，不能改。
- 每个 mod 单独装也要能玩：`runGameTestServer` 就是单装检查，各 mod 的 GameTest 必须在只有 lib 的环境里通过。
- GameTest 放在 `gametest` 包，结构放在 `data/<modid>/structure/gametest/`，都不进玩家下载的 jar。
- 第三方联动写在 `compat/<modid>/`，编译期可选，运行时先检查对方在不在；不 mixin 第三方 mod。

## lib 版本

`gradle.properties` 的 `lib_range` 是每个 mod 接受的 lib 版本，写进 jar 的 Jar-in-Jar 元数据和 mods.toml。契约冻结（M1）前 lib 是 0.x；冻结时升到 1.0.0，范围改成 `[1.0.0,2.0.0)`。

## 新增一个 mod

1. 在 `settings.gradle` 里 `include`。
2. 复制任一 mod 的 `build.gradle`，写它自己的 `gradle.properties`（`mod_id`、`mod_name`、`mod_version`、`mod_license`、`mod_description`）。
3. 主类加 `@Mod`，至少一个 GameTest。

## 许可

apoc-lib 用 MIT（策划案已定）。其余 mod 的许可待定（见策划案“待决问题”），mods.toml 里暂写 All Rights Reserved。
