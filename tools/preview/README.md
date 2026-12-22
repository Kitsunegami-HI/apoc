# tools/preview：不开游戏看方块和建筑

`Preview.java` 用仓库里的模型、贴图、结构模板直接画图：单个方块的样张、一座建筑、一整条街，几秒一张。它按游戏的规则读模型（父模型、方块状态、转过的长方体、NeoForge 的组合模型、`apoc_fx:kit` 的大贴图和按邻居显示的部分、贴着实心方块的面不画、角落阴影），也用来找两种毛病：

- **闪烁**：两个面朝同一边、贴在同一个平面上（或只差一丝），游戏里会一闪一闪。
- **看穿**：模型少了一面，从外面看进去是对面那块板的背面，也就是透明的洞。

它是预览，不是游戏：方块实体自己画的东西（箱子、告示牌、炮塔）用一个方盒代替，光照是简单的漫延。定稿以游戏里的截图为准。

```
bash tools/preview/preview.sh <任务.json>
```

要有 JDK，和 Gradle 缓存里的原版客户端（构建过一次就有）。任务文件里的路径写 `C:/...`。

## 样张

```json
{"blocks": "apoc_facility:*", "cell": 170, "cols": 12, "skip": 0, "limit": 144, "yaw": 30, "pitch": 25, "out": "C:/…/sheet.png"}
```

`blocks` 是用逗号分开的名字，可以带 `*`；同一个模型只画一次，不重复画转过方向的。也可以写 `"states": ["apoc_facility:sandbag[layers=2]", …]` 点名。或者 `"sets": [{"name": "…", "blocks": [["状态", x, y, z], …]}, …]`，一格画一小组方块（连成一排的栏杆、拼成整件的车）。`yaw` 按游戏的算法：正面朝北的方块用 30 或 -30。

## 场景

```json
{"scene": [{"structure": "apoc_facility:container_port", "at": [0, 0, 0]}],
 "shots": [{"out": "C:/…/iso.png", "yaw": -35, "pitch": 35, "width": 1600, "height": 1000, "sun": [-0.5, 0.8, 0.4]},
           {"out": "C:/…/eye.png", "eye": [10, 12, -5], "look": [20, 10, 8], "fov": 70},
           {"out": "C:/…/floor.png", "yaw": 0, "pitch": 90, "cut": [[-64, 0, -64], [95, 12, 79]]},
           {"clashes": "C:/…/clashes.json"}]}
```

`scene` 里能放：

| 写法 | 意思 |
| --- | --- |
| `{"block": "minecraft:stone", "at": [x, y, z]}` | 一个方块，状态照写 |
| `{"fill": "…", "from": […], "to": […]}` | 一整块 |
| `{"blocks": [["状态", x, y, z], …], "at": […]}` | 一串方块 |
| `{"template": "apoc_facility:clinic/woodland", "at": […], "turn": 90}` | 一个模板，顺带按模板池里的 `other_mods` 处理器把别的 mod 的方块放进去（`"raw": true` 不放） |
| `{"file": "C:/…/x.nbt", "at": […]}` | 还没进仓库的模板 |
| `{"structure": "apoc_facility:container_port", "at": […]}` | 按拼图把整座建筑拼起来（每个池取第一个） |
| `{"mesh": "C:/…/x.json", "offset": […]}` | 一堆面，给实体模型用，格式见 `Scene.mesh` |

每张图：写 `yaw`、`pitch` 是正交图，自动对准（或者给 `scale`、`centre`）；写 `eye`、`look`、`fov` 是人眼看的。`cut` 只画盒子里的，用来掀屋顶；`fog: [近, 远]`、`sun: [朝太阳的方向]`、`ambient`（暗处多亮，默认 0.35）、`mode`：`look`、`flicker`（闪的地方涂品红）、`holes`（看穿的地方涂红）。`clashes` 列出相邻方块之间会闪的面。

## 查一遍

```json
{"audit": "apoc_facility:*", "out": "C:/…/audit.json"}
```

逐个方块列出闪烁的面（哪两面、差多少、多大一块）和看穿的比例。多格的车每格只有几面，单看都是洞，要拼成整车再看。

任务里都可以写 `"roots": ["C:/…/另一个工作树"]` 换成别处的资源，`"jars": […]` 加别的 mod。

## 在真游戏里拍同一个场景

```
./gradlew :apoc-facility:runClient -PfacilityScenes=job:C:/…/job.json
```

读同一份任务：`scene` 里的 `block`、`fill`、`blocks`、`template`，`shots` 里带 `eye`、`look`、`out` 的（可加 `time` 一天里的时刻、`settle` 等多少刻）。平地上 y = 0 是地面上第一格。加 `-PfacilitySeed=<目录>` 换上 Sodium、Iris 再拍。
