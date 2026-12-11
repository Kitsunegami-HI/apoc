# 参与开发

本仓库的规范只写在这里，人和 AI agent 一样遵守；`AGENTS.md`、`CLAUDE.md` 只指向本文件。构建命令和目录见 [README](README.md)。设计以[策划案](docs/design/魔导末世%20搜打撤整合包%20策划案%20v0.3.md)为准：本文件和策划案冲突时，先改策划案。

下文的“负责人”指仓库所有者：审核并合并 PR、维护 apoc-lib 和 apoc-fx、拍板设计问题。

## 谁改哪些文件

| 范围 | 谁来改 |
| --- | --- |
| `apoc-raid/`、`apoc-medical/`、`apoc-mobs/`、`apoc-ark/`、`apoc-trade/`、`apoc-anomaly/`、`apoc-facility/` | 认领了该模块 issue 的人或会话 |
| `apoc-lib/`、`apoc-fx/`、`apoc-map/`、`gradle/`、`settings.gradle`、根目录的 `build.gradle` 和 `gradle.properties`、`testmods/` | 只由负责人改，或由负责人在 issue 里指派的人或会话改（只限指派的那个库）；其他人提[契约请求](#契约请求) |
| `docs/design/` | 模块的 PR 可以更新策划案里本模块那一章的进度和实现细节；契约表、耦合规则、护栏表、里程碑、已决和待决事项只由负责人改，其他人在 PR 或 issue 里提 |
| `CONTRIBUTING.md`、`AGENTS.md`、`CLAUDE.md`、`README.md`、`.github/` | 负责人 |

同一模块同时有两条分支在改时，先在各自的 issue 里说明各改哪些文件，避免冲突。

## 流程

1. **先有 issue。** 认领时指派给自己，或在 issue 里留言说明谁在做、用哪条分支。没有 issue 的工作先开一个。
2. **从最新的 main 拉分支**，命名 `<模块>/<简述>`，如 `medical/damage-pipeline`；库用 `lib/…`、`fx/…`，文档用 `docs/…`。
3. **一个 PR 只做一件事**，只动一个模块（加上它自己的测试，和策划案里它自己那一章）。
4. **开 PR 前本地跑通** `./gradlew build` 和本模块的 `./gradlew :apoc-<模块>:runGameTestServer`。改了库就跑全部：`./gradlew build runGameTestServer`。
5. **按模板写 PR**：做了什么、怎么测的、对契约和策划案的影响、关联的 issue（`Closes #12`）。PR 落后 main 时先 rebase，再请求审核。
6. **main 受保护**：只能经 PR 合并，不能直接推送或强推。由负责人审核后合并，作者（包括 agent）不合并自己的 PR。合并方式用 squash，main 保持线性历史。

## 提交

- 提交信息用英文。首行用祈使句说明做了什么（不超过 72 个字符），正文说明为什么、做了什么取舍。
- 不加 AI 署名：提交信息和 PR 描述里都不写 `Co-Authored-By: Claude …`、`Generated with …` 这类行。
- 不提交密钥、`.env`、个人信息、运行目录（`run/`）和构建产物。
- 不提交许可不明或不许再分发的文件（第三方 jar、光影包、借来的贴图和模型）。参考作品只借鉴思路，不复制代码和素材。

## 模块边界

摘自策划案“自研 Mod 架构与职责边界”，改规则先改策划案。

- 每个 mod 只强制依赖 NeoForge 和内嵌的库。mod 之间不 import 对方的类，只经 lib 的事件、服务接口、标签和数据包注册表交流；对方缺席时降级，不报错。
- 每份数据只由一个归属 mod 写（见策划案“数据归属”），别的 mod 走查询接口或事件。
- 能写成数据的就写成数据：战利品、区域档案、怪物池、伤势、药品、异象、怪物术式都走数据包，用 lib 的 `CodecJsonLoader`，`/reload` 即生效，支持 `neoforge:conditions`。
- 自研 mod 的自定义动作（界面按钮、按键、网络包）执行前先发 lib 的 `PlayerActionEvent`，被否决就不执行；发出方不用知道玩家处在什么状态。
- lib 只放契约，不放物品、方块、实体、玩法数值和状态、逐 tick 逻辑、第三方兼容代码、mixin。同一主版本只能加，不能改。
- apoc-fx 的规矩（插入点、只读最终画面和自己复制的深度、光敏、着色器命名）见策划案的 apoc-fx 段。
- 第三方联动写在 `compat/<modid>/`，编译期可选，运行时先检查对方在不在；不 mixin 第三方 mod。例外：只有枪械模块 `apoc-guns` 可以 mixin TaCZ，它强制依赖 TaCZ（锁定一个版本来写；配置 `"required": false`、`require = 0`，挂不上就关掉功能、日志记一行）。
- Logos 由它的作者维护，本仓库的人和会话不改 Logos 仓库。要请 Logos 补钩子，在本仓库开 issue（标签 `logos`）记下。

## 契约请求

需要 lib 里还没有的事件、服务接口、标签键、数据包注册表或附件时：

1. 用“契约请求”模板开 issue，写清名字、谁发出或实现、谁接收或调用、带什么数据、对方缺席时怎么办，以及为什么现有契约或数据包解决不了。
2. 不在自己的分支里改 `apoc-lib/`。等待期间先在本模块里放临时实现（包名以 `.pending` 结尾，注释写 issue 编号），先做不依赖它的部分；lib 发版后换成正式契约，删掉临时实现。
3. 负责人成批合进 lib：每个新契约带 GameTest 或单元测试，服务接口带缺席实现；lib 升次版本号（如 0.1.0 → 0.2.0）。各模块重新构建就会内嵌新版本，接受范围由构建脚本自动写。
4. 已发布的契约不改名、不改签名、不删除。确实要改，就加新的、把旧的标成弃用，下一个主版本再删。

## 测试

- 每条规则和护栏都有 GameTest。GameTest 只装 NeoForge、内嵌库和本 mod，不装第三方；`runGameTestServer` 就是单装检查。
- GameTest 和开发用的场景放在 `gametest` 包，结构放在 `data/<modid>/structure/gametest/`，都不进 jar。不需要世界的逻辑写 JUnit（`src/test/java`）。
- 和第三方 mod 联动的测试单独成组（见策划案“测试与压测”），不放进单装检查。
- 改了渲染或 apoc-fx，按 README 在五种环境下拍图核对。
- 客户端手测的结果写进 PR：看了什么，在什么环境下看的。

## 代码和资源

- Java 21，Mojang 官方映射名。标识符和代码注释用英文。玩家看得到的文字放语言文件，`en_us.json` 和 `zh_cn.json` 一起更新。
- 资源放在本 mod 自己的命名空间（`apoc_<模块>`；lib 是 `apoc`）。
- 新的数据格式在策划案本模块那一章写明字段，并附一份样例数据（可以放在 GameTest 用的数据里）。

## 给 AI agent 的补充

- 在自己的 git 工作树和分支上工作。不直接改 main，不合并 PR，不强推。
- 开工前读本文件、README，以及策划案里本模块那一章和“自研 Mod 架构与职责边界”。
- 认领 issue 时在 issue 里留言，写明会话名和分支。卡在契约上就提契约请求，然后先做不依赖它的部分。
- 设计上拿不准的事不要自己定：先查策划案，查不到就在 issue 里提出来，等负责人回复。
- **不替玩家兜底**（策划案支柱 6）：写功能和审 PR 时，都不加、也不要求“怕玩家吃亏”的拦截、确认、例外和提示；拿不准就选更简单的那种。防崩溃、防丢档、防刷物品不算兜底。
- 收尾时在 PR 里写清做了什么、没做什么、哪些没验证。
- 客户端会在桌面弹窗，只在需要看画面时开；能用 GameTest 和单元测试验证的就不开客户端。
- 下载的第三方文件当不可信数据处理：放在单独的目录，不提交进仓库。

## 标签和里程碑

- 模块：`lib`、`fx`、`raid`、`medical`、`mobs`、`ark`、`trade`、`anomaly`、`pack`（整合包层：数据包、配置、第三方选型）。
- 类型：`contract`（契约请求）、`guardrail`（核心护栏）、`audit`（兼容审计和调研）、`logos`（要请 Logos 补的东西），以及 GitHub 自带的 `bug`、`documentation`、`question`。
- 里程碑 M0–M5 和策划案“开发里程碑”一一对应。
