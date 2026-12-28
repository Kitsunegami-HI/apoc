# 方舟制造间产线配置台

编辑弹药与物资两条线的解锁等级、产量、五级速度、库存、蓝图和升级消耗。浏览器本地处理文件，无需联网、安装模组或启动游戏。

## 打开

- 双击 [index.html](index.html)，点击「导入 JSON」。可同时选中游戏内置的 [ammunition.json](../../apoc-ark/src/main/resources/data/apoc_ark/apoc_ark/workshop/ammunition.json) 和 [supplies.json](../../apoc-ark/src/main/resources/data/apoc_ark/apoc_ark/workshop/supplies.json)。导入其他文件名时，先选对应的产线。
- 如需一份带当前内置配方、可单独分发的网页，在仓库根目录用 Python 3 执行 `python tools/workshop/pack.py`，打开生成的 `build/workshop/index.html`。打包时直接读模组资源，修改默认配方后重跑该命令即可更新。只用 Python 标准库。

## 修改和应用

1. 表格上行是每批耗时（秒），下行是单工位能存的成品件数。每行一个产品。灰色等级未解锁，数值可填 0。已解锁等级每批至少 1 秒，库存至少容纳一批。
2. 弹药线用 TaCZ 口径 ID，例如 `tacz:556x45`。其他产物使用注册物品 ID。显示名可空。蓝图栏为空时无需研究，非空时使用交易系统的研究解锁 ID。可参考[军方研究示例](../../apoc-ark/src/main/resources/data/apoc_ark/apoc_trade/unlock/)。缺少交易模块时要求蓝图的配方保持锁定。
3. 展开「升级材料」，按 `minecraft:iron_ingot=8, minecraft:copper_ingot=12` 的格式填写各级消耗。每条线有 4 次升级，分别升到 2、3、4、5 级。
4. 两条线分别导出。浏览器会下载文件，请核对文件名，移除下载时自动追加的编号。编辑器没有写入游戏目录的权限。
5. 放到数据包的 `data/apoc_ark/apoc_ark/workshop/` 下，保留原始文件名。Minecraft 1.21.1 数据包根目录的 `pack.mcmeta` 可以写成下面这样。

```json
{"pack":{"pack_format":48,"description":"方舟制造间产线配置"}}
```

把数据包放进世界的 `datapacks` 目录，执行 `/reload` 后重新打开设备。配置以服务器为准，编辑器只检查结构与范围。具体物品和蓝图是否存在取决于整合包。不要用新产品替换旧产品的 ID，存档按 ID 记录成品。

## 维护

`node --test tools/workshop/catalog.test.cjs` 使用 Node.js 18 以上版本执行，无需安装依赖。测试读取仓库里的两份真实配方，覆盖导入导出、非法数值、重复产品和材料。范围约束与 [WorkshopPlans](../../apoc-ark/src/main/java/dev/apoc/ark/cabin/WorkshopPlans.java) 保持一致。
