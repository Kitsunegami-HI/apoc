# tools/preview：不开游戏看方块和建筑

`Preview.java` 用仓库里的模型、贴图、结构模板直接画图：单个方块的样张、一座建筑、一整条街，几秒一张。它按游戏的规则读模型（父模型、方块状态、转过的长方体、NeoForge 的组合模型、`apoc_fx:kit` 的大贴图和按邻居显示的部分、贴着实心方块的面不画、角落阴影），也用来找两种毛病：

- **闪烁**：两个面朝同一边、贴在同一个平面上（或只差一丝），游戏里会一闪一闪。
- **看穿**：模型少了一面，从外面看进去是对面那块板的背面，也就是透明的洞。

它是预览，不是游戏。定稿以游戏里的截图为准；这些地方和游戏不一样：

- **原版方块的颜色不是游戏里的。** 游戏加载时把原版的方块调灰（世界调色），预览照原图画，草、树叶、水用固定的颜色。一张图里可以写 `grass`、`leaves` 改：`"grass": "949c71", "leaves": "849367"` 接近平原调过以后的样子（按调色规则算的；不带 `#`）。原版和我们的方块放在一起合不合，进游戏看；调色的规则写在哪、怎么加，见 [tools/art/KIT.md](../art/KIT.md) 的“世界调色”。
- **随机的样子只画第一个**，`audit`、`clashes`、`openings` 也只查第一个。看全部见下面“随机的样子”。
- 伸出方块的面、斜着盖在方块上的面，游戏里可能发黑；透明薄图上的细线，远处会变黑。预览里都是好的。
- 方块实体自己画的东西（箱子、告示牌、炮塔）用一个方盒代替；登记了还没画的方块按碰撞箱画成灰的，碰撞箱也没有的是一整块粉的；光照是简单的漫延；没有光影包和天色；物品图标不画。

```
bash tools/preview/preview.sh <任务.json>
```

要有 JDK，和 Gradle 缓存里的原版客户端（构建过一次就有）。任务文件里的路径写 `C:/…`，或从当前文件夹算起；`/c/…`、`/tmp/…` 不认。第一次跑、改过源文件以后会先编译，类放在 `$TMPDIR/apoc-preview`，没设 `TMPDIR` 就是 `/tmp/apoc-preview`。

## 钟井镇样街

[钟井镇工具](clockwell/README.md) 用同一座街景对照白天和黄昏。按机位渲染面包坊、草药铺、钟楼和井亭，或导出带材质册的离线图册。钟井镇单独启用场景光照，其他预览任务沿用默认光照。自定义网格可在网格 JSON 根节点写 `"ambientocclusion": true` 开启角落阴影，默认关闭。

## 方块图册

`apoc_facility` 的每种方块长什么样，在 `docs/art/blocks/`，点开是原大：

| 图 | 里面有 | 图 | 里面有 |
| --- | --- | --- | --- |
| [ground](../../docs/art/blocks/ground.jpg) | 路、人行道、土、屋里和码头的地、楼梯 | [broken](../../docs/art/blocks/broken.jpg) | 碎石碎料，裂缝、弹孔、血迹 |
| [walls](../../docs/art/blocks/walls.jpg) | 外墙、内墙、破墙、布墙 | [home](../../docs/art/blocks/home.jpg) | 家里的家具 |
| [roofs](../../docs/art/blocks/roofs.jpg) | 屋顶、天花板、梁柱、收口、栏杆，墙外和楼顶的设备 | [shop](../../docs/art/blocks/shop.jpg) | 货架、柜台，吃喝、理发、弹珠店 |
| [doors](../../docs/art/blocks/doors.jpg) | 门、卷帘、窗、玻璃、帘 | [office](../../docs/art/blocks/office.jpg) | 办公室、仓库 |
| [signs](../../docs/art/blocks/signs.jpg) | 招牌、路牌、墙上的广告和数字，各写着什么 | [medical](../../docs/art/blocks/medical.jpg) | 医院、实验室、战地医院 |
| [street](../../docs/art/blocks/street.jpg) | 电线杆、护栏、贩卖机、垃圾、铁路 | [military](../../docs/art/blocks/military.jpg) | 工事、武器、营房、通讯、门禁 |
| [vehicles](../../docs/art/blocks/vehicles.jpg) | 车、船 | [industry](../../docs/art/blocks/industry.jpg) | 集装箱、码头、船、机房、管道 |
| [plants](../../docs/art/blocks/plants.jpg) | 树、藤、草，枯木 | [lamps](../../docs/art/blocks/lamps.jpg) | 灯 |
| [snowrail](../../docs/art/blocks/snowrail.jpg) | 雪国铁路：柴油车、铁轨、无人站、道口 | [spring](../../docs/art/blocks/spring.jpg) | 温泉石、木桶、放着衣服的竹篮 |
| [inn](../../docs/art/blocks/inn.jpg) | 温泉旅馆：积雪的瓦顶、墙、谷石、栏杆、障子门、门廊、匾；温泉街：铁链木桩、煤气路灯、冰瀑 | [farm](../../docs/art/blocks/farm.jpg) | 牧场：谷仓木板、红砖筒仓和圆顶、牛栏、牛的名牌、牧草卷、围栏、拖拉机；雪国公路：路面、铲雪车、埋在雪里的车、防雪栅、路牌 |
| [sea](../../docs/art/blocks/sea.jpg) | 海上和冰上：浮标、救生艇，黑冰、薄冰，路线旗、手摇气泵、流灯，船名（两种大小）、暖气片、水密舱口、燃料格 | [manor](../../docs/art/blocks/manor.jpg) | 荒废的洋馆，屋里的墙纸、护墙板、地板、天花板、门窗、楼梯和家具，外面的黑石墙、石拱、石板瓦和玫瑰 |
| [shrine](../../docs/art/blocks/shrine.jpg) | 岩石、石垣、参道，神社的屋顶和木作，鸟居、石灯笼、地藏，木桥 | [wild](../../docs/art/blocks/wild.jpg) | 老树、倒木、蕨，巨石，人留下的东西，铁塔和钢缆 |

- 都是 `facing=north`（楼梯是 `south`，好看见踏面），从东北边看；多格的、两格高的画整件，会连起来的画一排，挂墙的有墙，吊着的从下往上看。背景上一小格是一格方块。
- 蓝字是状态的值，照抄就能用。朝向、门的左右、多格的第几格这类由摆的位置定，不列。
- 粗字是编号，下面是中文名、大小（宽×高×深）。“随机 3 种”由游戏按位置挑，不能指定：单件的最多画四种，成排成片的混在一张里，少见的（破砖、掉了的吊顶）只摆一格。

重画，全部约一分半，只画几页就在后面写页名（`signs street`）：

```
cd tools/art
uv run python -X utf8 ../preview/catalogue.py
```

**新方块要在 `catalogue.py` 开头的 `PAGES` 里放进一页**，漏了、重了它就停下来列出名字。只查不画：`python -X utf8 tools/preview/catalogue.py --check`，不用装东西。大小、贴墙还是吊顶、几个连成一排，它自己从 Java、`openings.json` 和模型里读；读不出来的写进 `PAGES` 后面的表，比如和什么摆在一起（`LAID`）、招牌上写着什么（`SAYS`）。没变的页，同一台机器重画出来一个字节都不差。

## 样张

```json
{"blocks": "apoc_facility:window_*,apoc_facility:porthole", "cell": 170, "cols": 12, "skip": 0, "limit": 144, "yaw": 30, "pitch": 25, "out": "C:/…/sheet.png"}
```

`blocks` 是用逗号分开的名字，可以带 `*`；同一个模型只画一次，不重复画转过方向的，多格的拆成一格一张。也可以写 `"states": ["apoc_facility:sandbag[layers=2]", …]` 点名。或者 `"sets": [{"name": "…", "blocks": [["状态", x, y, z], …]}, …]`，一格画一小组方块（连成一排的栏杆、拼成整件的车）。

`yaw` 是镜头朝哪边看，和游戏里一样：0 朝南，90 朝西，180 朝北，-90 朝东；所以正面朝北的方块用 30 或 -30 才看得到正面。`pitch` 是往下多少度，负的是从下往上看。`cell` 四边各留 14 像素，想看缩到物品格大小还认不认得，画大了再缩。

## 场景

```json
{"scene": [{"structure": "apoc_facility:container_port", "at": [0, 0, 0]}],
 "shots": [{"out": "C:/…/iso.png", "yaw": -35, "pitch": 35, "width": 1600, "height": 1000, "sun": [-0.5, 0.8, 0.4]},
           {"out": "C:/…/eye.png", "eye": [10, 12, -5], "look": [20, 10, 8], "fov": 70},
           {"out": "C:/…/floor.png", "yaw": 180, "pitch": 89, "cut": [[-64, 0, -64], [95, 3, 79]]},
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
| `{"ground": "slope", "size": [27, 44], "rise": 9, "at": [0, 0, 0]}` | 建筑周围的地，**写在最后**：只填还空着的格子。`slope` 从南（正面，y 就是 `at` 的 y）往北升 `rise` 格，出了建筑照样升下去；`level` 是平的。`size` 是建筑的宽和深，`around` 往外多铺几格（24），`rough` 起伏多大（0），`top`、`under` 是表面和下面的方块（`town_turf`、`town_soil`）。给了 `rim`（和地点数据里的写法一样）就像游戏里那样把外面的地一格一格接到建筑边上 |
| `{"mesh": "C:/…/x.json", "offset": […]}` | 一堆面，给实体模型用，格式见 `Scene.mesh` |

固定的大建筑（港口、医院、军事基地这些）要和地面、别的东西摆在一起时，`at` 的 y 按它自己的偏移来，各座的数在 [tools/structures/README.md](../structures/README.md)。

每张图：写 `yaw`、`pitch` 是没有远近的图，角度的意思和样张一样，自动对准（或者给 `scale`、`centre`）；写 `eye`、`look`、`fov` 是人眼看的。`cut` 只画盒子里的，两头那格都算在内；`fog: [近, 远]`、`sun: [朝太阳的方向]`、`ambient`（暗处多亮，默认 0.35）、`mode`：`look`、`flicker`（闪的地方涂品红）、`holes`（看穿的地方涂红）。`clashes` 列出相邻方块之间会闪的面。

- **平面图**：`yaw` 180、`pitch` 89，上北下南；`pitch` 写 90 时 `yaw` 不起作用，总是南在上。`cut` 从地板留到它上面第三格，顶就掀掉了。
- **屋里**：`eye` 的 y 是地板那一格加 2.62（站着的人的眼睛），`fov` 80，`ambient` 0.45，不然太暗。拍一间屋、一座大建筑的例子见 [tools/structures](../structures/README.md)。

## 查一遍

```json
{"audit": "apoc_facility:*", "out": "C:/…/audit.json"}
```

逐个方块列出闪烁的面（哪两面、差多少、多大一块）和看穿的比例。多格的车每格只有几面，单看都是洞，要拼成整车再看。

任务里都可以写 `"roots": ["C:/…/另一个工作树"]` 换成别处的资源，`"jars": […]` 加别的 mod。

## 随机的样子

方块状态里一个状态写了几个模型的，游戏按位置随机挑，这里只认第一个。要看、要查其余的，先给每个样子编号（随便哪个 Python 3）：

```
python -X utf8 tools/preview/catalogue.py --looks C:/…/looks
```

它在那个文件夹里写一份临时的方块状态，每个样子是一个 `look`，再打印任务里要加的 `"roots"`（临时的那份在前）。加上以后 `blocks`、`audit`、`openings` 就每个样子各算一种；点名写 `apoc_facility:cardboard_boxes[facing=north,look=1]`。方块状态改了要重做一份；它不进仓库。按部件拼的（`multipart`：藤、血迹、树枝、铁丝网、铁栅）只有 `openings` 和点名认得 `look`。

全部样子查一遍，2026-12-24 有 34 个样子漏着口子没登记（最大的是 `biohazard_bin` 的第二个），1 个会闪（`wheeled_gurney` 的第二个）：这些是已有的，改动前后各查一遍，多出来的才是新的。

## 查漏：有没有看穿的面

```json
{"openings": "apoc_facility:sandbag", "out": "C:/…/openings.json", "pictures": "C:/…/夹子", "fine": 2}
```

全部方块：`bash tools/preview/preview.sh tools/preview/check.json`，约 40 秒，有没登记的漏洞就返回 1。

游戏不画面的背面。所以把每种状态按真实摆法放好，从 44 个方向各打一片平行的视线：先碰到背面的，就是从一个口子看进去了；再往后什么也没有的，就是看穿。玻璃和贴图上的洞当作透明，后面的东西一样要封住；一张两面都画的薄片不算。地上的东西不从 0.7 格以下往上看；树除外：底下的土和树干会被挖掉、砍掉，悬在空中也要封住（`stands` 里写着 `free`）。

- 摆法自己排：按邻居显示的部分用到哪个轴，就沿那个轴摆 2、3 格，再加转角和丁字；`every` 的每个起点都试；多格的拼整件（大小从 Java 里读），门拼上下半，栅栏和墙给它接上邻居，树枝这样六面都能连的（状态里有 `down`）上下也接。放在地上、贴墙还是吊顶，从 Java 里的写法和 `face` 状态看。
- 中空的多格东西只摆它有的格子（方块状态里写着的 `part`）。
- 看不出来的写在 `openings.json`：`size` 多格的大小（Java 里还没登记的新方块也写这里，不写会停下来问），`stands` 靠什么（`floor`、`wall`、`ceiling`、`sides`、`front`、`attached`，可以写几个；`free` 是什么都不靠，从下面也看），`below` 摞起来时底下那个是什么样子，`with` 总和谁摆在一起，`mixes` 几种样子混着摆（沙袋的高低、破的挨着好的、转角）。
- `core`：实心的东西里面放一个盒子，视线碰到它也算漏，缝再细也躲不过。沙袋用这个，标准也更严（0.6，别的 1.5；单位是十六分之一格见方，从最严重的那个方向量）。
- `open`：本来就该看穿的，写明原因。`left`：还没补的小口子，记着多大；变大了就报。补好一个删一行。
- 结果里的 `looked_into` 是看得进去但后面还有自己内壁的，多半不用管。`pictures` 把每个漏洞从最严重的方向画出来，左边是样子，右边漏的地方是红的。`fine` 是视线的密度，`report_only` 只列不报错，`threads` 默认 6。

## 在真游戏里拍同一个场景

```
./gradlew :apoc-facility:runClient -PfacilityScenes=job:C:/…/job.json
```

读同一份任务：`scene` 里的 `block`、`fill`、`blocks`、`template`，`shots` 里带 `eye`、`look`、`out` 的（可加 `time` 一天里的时刻、`settle` 等多少刻）。平地上 y = 0 是地面上第一格。加 `-PfacilitySeed=<目录>` 换上 Sodium、Iris 再拍。
