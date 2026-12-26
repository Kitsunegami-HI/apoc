# 副本内容规范

给做副本的人看的：一份副本要写哪些文件、建筑里怎么标位置、怎么自己检查。**一份副本 = 一座建筑 + 一个数据文件，不写代码。** 底子怎么做的见策划案“副本 Mod（apoc-instance）”一章，场景做成什么样算好见[场景美术规范](scene-content.md)。

- [四步做一份副本](#四步做一份副本)
- [数据文件](#数据文件)
- [建筑](#建筑)
- [标记：给位置起名字](#标记给位置起名字)
- [外圈](#外圈)
- [从哪里进：entrances](#从哪里进entrances)
- [自己检查](#自己检查)
- [现在还没有的](#现在还没有的)

## 四步做一份副本

1. 搭建筑：用 [tools/structures](../tools/structures/README.md) 的脚本搭好，切成 48 格以内的块，用拼图方块连起来，和地堡、大港一样。
2. 在建筑里放[标记](#标记给位置起名字)：大门、部署点、撤离点。
3. 写数据文件 `data/<命名空间>/apoc_instance/instance/<名字>.json`，名字写进两份语言文件。
4. `/apoc_instance check <名字>` 查到没有问题，再 `open`、`enter` 进去走一遍，见[自己检查](#自己检查)。

规矩：

- **文件名就是它的 ID**，只用小写英文、数字和下划线，如 `apoc_instance:some_place`。
- **用到别的模块的方块**，数据文件最前面加 `"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}]`。
- **不护着玩家**：里面的东西随便拆、随便拿，关了就全没了，不提醒、不保管。

## 数据文件

```json
{
  "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}],
  "name": {"translate": "apoc_instance.instance.some_place"},
  "building": "apoc_instance:some_place/start",
  "setting": "open_air",
  "tier": 3,
  "most_players": 6,
  "entrances": [{"type": "ferry"}],
  "gate": "gate",
  "deploy_points": [
    {"at": "yard", "name": {"translate": "apoc_instance.instance.some_place.yard"}},
    {"at": "lower_hall", "name": {"translate": "apoc_instance.instance.some_place.lower_hall"}}
  ],
  "extracts": ["roof_pad"],
  "empty_minutes": 15
}
```

| 字段 | 必填 | 写什么 |
| --- | --- | --- |
| `name` | 是 | 叫什么 |
| `building` | 是 | 建筑起始那一块的模板池，如 `apoc_facility:container_port/start` |
| `setting` | 是 | 放在哪个维度：`open_air` 露天，永远是傍晚（时刻 12800）；`indoors` 室内，没有天空，灯照不到的地方全黑，搭得也快一点。两个都不下雨、不打雷 |
| `tier` | 是 | 里面的东西算几级，1 到 5 |
| `most_players` | | 同时最多进几个人，默认 6 |
| `entrances` | | 从哪里进，见[从哪里进](#从哪里进entrances)；不写就只能由别的东西开 |
| `gate` | 是 | 大门的标记 |
| `deploy_points` | | 部署点：`at` 标记，`name` 界面上写的名字 |
| `extracts` | | 撤离点的标记 |
| `empty_minutes` | | 里面没有活人多少分钟就关，默认 15 |

字段名写错会报错，整份不加载：看日志里的 `Skipping …`。

## 建筑

- **`building` 是一个模板池**，从它开始顺着拼图方块一块块拼，和世界里的固定建筑是同一套，处理器（`other_mods` 等）也照用。所以现成的建筑都能直接拿来试。
- **每次都一样**：拼法是定死的，不随机转方向。模板池里放了几种的，永远拿到同一种；`ruin` 这类随机的处理器，每次也坏在同样的地方。只有箱子里的东西每次重新抽。
- **模板池的 `projection` 都写 `rigid`**：副本里没有地形可以贴。
- **多大都行**：长宽到 256 格占一块地，再大自动多占几块，不用管。高最多 256 格，最低一层放在高度 64（再高就往下挪）。
- **里面的东西都带上**：箱子、牌子、床、工作台、物品展示框、盔甲架、生物都会照模板放好。

一共 100 个区块、19 万个方块的大港，零点几秒搭好；900 个区块也就一秒多。真正费性能的是里面的怪和灯。

## 标记：给位置起名字

**数据里只写名字，不写坐标**，挪了建筑不用改数据。标记是**数据模式的结构方块**，写在模板里人脚站的那一格，生成以后是空气。文字是名字，后面空一格可以写进来的人脸朝哪边：

- `gate south`：叫 `gate`，进来时脸朝南。
- `yard`：叫 `yard`，不管脸朝哪边。

脚本里这样写：

```python
w.set(x, y, z, "minecraft:structure_block", {"mode": "data"},
      {"id": "minecraft:structure_block", "mode": "DATA", "metadata": "gate south"})
```

一个名字只能有一处。名字用小写英文、数字和下划线。现成的建筑没有标记，又不想改它的模板，可以在起始的模板池里用原版的 `list_pool_element`，把起始那一块和一个只放标记的模板叠在一起。

## 外圈

副本外面什么都没有，掉出去就是虚空。

- **外圈用打不坏的整格方块**（基岩、屏障、`apoc_facility` 的加固墙）封死：四面和底下。里面的墙随便拆，外圈不行。
- **室内的，顶上也要封**：上面没有天空，看出去是全黑的。
- **露天的，顶上可以敞着**，但四边要有看得过去的远处（山、雾、楼的剪影），不能一眼看到虚空。

## 从哪里进：entrances

写几种就能从几处进：

| `type` | 从哪里 | 还要写的 |
| --- | --- | --- |
| `ferry` | 方舟的泊位台，和营地、安全屋列在一起 | |
| `place` | 世界里一座建筑的门前 | `building` 哪种结构；`at` 门在哪个标记 |
| `npc` | 和某个商人说话 | `who` 谁；`requires` 条件的列表，全都要满足，写法同[委托的 requires](quest-content.md#什么时候能接requires) |

## 自己检查

都要权限 2：

| 命令 | 做什么 |
| --- | --- |
| `/apoc_instance check <名字>` | 不用搭，直接查数据和建筑，见下 |
| `/apoc_instance open <名字>` | 搭一份，搭好了说一声。没人进去，过 `empty_minutes` 自己会关 |
| `/apoc_instance enter <编号> [标记]` | 进去，默认从大门，也可以直接到任何一个标记 |
| `/apoc_instance list` | 现在有哪些、到了哪一步、谁在里面 |
| `/apoc_instance close <编号>` | 关掉：里面的人送出去，东西全没了 |

同时最多开几份写在 `apoc_instance-server.toml` 的 `mostOpen`，默认 8，满了就开不了。

`check` 查这几样，红字是要改的。坐标从建筑最低的那个角数起（x 往东、z 往南、y 往上），脚本从别处数的自己加减，比如大港的脚本底下从 −7 开始：

- **标记齐不齐**：数据里写了、建筑里没有的；一个名字放了几处的；数据没用到的只提一句。
- **站不站得住**：标记那一格能不能站人。
- **走不走得通**：从大门走不走得到每个标记。算的是走路、跳一格、爬梯子、游泳、往下跳三格以内，门都当是开着的，不拆也不搭。锁着的门也当是开着的：钥匙拿不拿得到自己看。
- **外圈漏不漏**：走着就能掉出去的；拿镐子和炸药挖得穿的，每一面报离大门最近的一处。

做到什么算完：

- [ ] `check` 没有红字。
- [ ] 从大门走到每个部署点、每个撤离点，自己走过一遍。
- [ ] 四边和头顶看过，看不到虚空。
- [ ] 装着用到的模块跑过 GameTest：`./gradlew :apoc-instance:runGameTestServer -PinstanceWith=apoc-facility,apoc-raid`。它把每一份副本都搭起来、走进去、关掉，再查存档里有没有剩东西；自己放进 `apoc-instance` 的不装别的模块也会跑到。
- [ ] 两种语言都有字。

## 现在还没有的

- `place` 和 `npc` 两种进法只能先写在数据里，等第一个用到它们的副本再接上。
- 刷怪点：写几只、什么时候出。
- 一步一步的剧情。
