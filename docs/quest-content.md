# 委托内容规范

给商人加委托（任务）的人看的：写哪些文件、每种委托从头到尾怎么加、怎么自己检查。**加委托只写数据文件，不写代码。** 每种都有现成的样例，拿不准就照着抄。底子怎么做的见策划案“商人与经济 Mod（apoc-trade）”一章的“实际做法：委托系统”。

哪座建筑现在绑了哪些委托，看生成的表 [quest-places.md](quest-places.md)，或者在游戏里 `/apoc_trade commission place`。

- [五步加一条委托](#五步加一条委托)
- [委托文件](#委托文件)
- [什么时候能接：requires](#什么时候能接requires)
- [怎么出现：offer 和轮换池](#怎么出现offer-和轮换池)
- [要做什么：goals](#要做什么goals)
- [附加条件：when](#附加条件when)
- [枪怎么写](#枪怎么写)
- [绑定建筑：place 和房间名](#绑定建筑place-和房间名)
- [奖励](#奖励)
- [每种从头到尾](#每种从头到尾)
- [自己检查](#自己检查)

## 五步加一条委托

1. 在 `apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/commission/` 新建 `<阵营>_<名字>.json`，照下面“每种从头到尾”抄一份改。
2. 标题和说明写进两份语言文件 `assets/apoc_trade/lang/zh_cn.json`、`en_us.json`，键是 `apoc_trade.commission.<文件名>.title`、`.text`。
3. 要去一座建筑的，先看 `place/` 里有没有它、有没有要用的房间；没有就加一个，见[绑定建筑](#绑定建筑place-和房间名)。
4. 跑 `./gradlew :apoc-trade:test -PquestTable`：查错，顺便更新 `docs/quest-places.md`，一起提交。
5. 进游戏试一遍，见[自己检查](#自己检查)。

规矩：

- **一个文件一条委托**，文件名就是它的 ID，如 `apoc_trade:military_powder`。发布以后不改名：玩家做没做过是按 ID 记的。
- **用到别的模块的东西，要写加载条件**（枪、`apoc_mobs` 的怪、`apoc_facility` 的建筑）：文件最前面加 `"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "tacz"}]`，几个模块就写几条。不写，单独装 apoc-trade 时会报错。
- **不护着玩家**：不写“失败了补发”“别忘了带某某”。东西丢了就再去拿，枪交了就没了。
- 说明写给谁看、为什么要做，两句以内；要做的事界面会自己列出来，不用在说明里重复数目。
- `gametest/` 里的是测试用的，不进发布的 jar，不要改。

## 委托文件

```json
{
  "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}],
  "faction": "apoc_trade:military",
  "title": {"translate": "apoc_trade.commission.military_last_watch.title"},
  "text": {"translate": "apoc_trade.commission.military_last_watch.text"},
  "requires": [{"type": "apoc_trade:trust", "faction": "apoc_trade:military", "level": 2}],
  "offer": "always",
  "place": "apoc_trade:bunker",
  "in_order": true,
  "goals": [
    {"type": "inspect", "at": "guard_booth"},
    {"type": "mark", "at": "radio_room", "uses": {"item": "minecraft:redstone_torch"}}
  ],
  "reward": {"type": "apoc_trade:money", "amount": 180, "reason": "apoc_trade:commission"},
  "trust": 200
}
```

| 字段 | 必填 | 写什么 |
| --- | --- | --- |
| `faction` | 是 | 哪个阵营的：`military` 军务处、`mages` 魔术结社、`clinic` 教会医疗团、`scavengers` 拾荒者工会、`farm` 后勤农场 |
| `title` | 是 | 标题 |
| `text` | | 说明 |
| `requires` | | 解锁条件的列表，全都满足才看得到；不写就是一开始就有 |
| `offer` | | 怎么出现，不写就是 `"always"` |
| `place` | | 绑定的地方；写了，停靠范围里有才出现 |
| `goals` | 是 | 要做的事，1 到 16 件 |
| `in_order` | | `true` 就要一件一件按顺序做；不写就是随便先做哪件 |
| `reward` | | 奖励 |
| `trust` | | 给这个阵营加多少信任 |
| `promotes` | | 晋级委托：升到几级。成交额够了才出现，做完才升级 |

## 什么时候能接：requires

列表里的**全都要满足**。没满足的委托不显示。

| 写法 | 意思 |
| --- | --- |
| `{"type": "apoc_trade:trust", "faction": "apoc_trade:clinic", "level": 2}` | 这个阵营的信任到 2 级 |
| `{"type": "apoc_trade:done", "commission": "apoc_trade:farm_melons"}` | 做完过这个委托 |
| `{"type": "apoc:advancement", "advancement": "minecraft:story/mine_diamond"}` | 有这个进度 |
| `{"type": "apoc_trade:unlocked", "unlock": "apoc_trade:chainmail"}` | 解锁了这项研究或蓝图 |
| `{"type": "apoc:any_of", "conditions": [ … ]}` | 有一个满足就行 |
| `{"type": "apoc:all_of", "conditions": [ … ]}` | 里面全都要（套在 `any_of` 里用） |
| `{"type": "apoc:not", "condition": { … }}` | 不满足才行，比如做完 A 以后 B 就不再出现 |

## 怎么出现：offer 和轮换池

- `"offer": "always"`：解锁以后一直在，每人做一次。主线、晋级、枪匠用这种。
- `"offer": {"pool": "apoc_trade:field", "weight": 2, "repeat": true}`：进轮换池，要刷到才有。`weight` 是抽中的份量，默认 1；`repeat` 是做完以后还能不能再刷到，默认能。

池子是 `commission_pool/<名字>.json`：

```json
{"name": {"translate": "apoc_trade.pool.field"}, "slots": 2, "every": "map"}
```

| 字段 | 写什么 |
| --- | --- |
| `name` | 界面上写的种类，可省 |
| `slots` | 每人一次抽几条 |
| `every` | 多久换一批：`"day"` 服务器零点；`{"hours": 6}` 每几小时（现实时间，关服也走）；`"map"` 方舟换地方停，或脚下的地图刷新 |
| `anywhere` | `true` 就是所有商人共用一批，谁那里都能接、能交；不写就是每个阵营各抽各的 |
| `expires` | `true` 就是换批时，接了没做完的也清掉；不写就一直留着 |

现有两个：`daily` 每日订单（每天 3 条，所有商人共用，过期作废）、`field` 轮换委托（每个阵营 2 条，跟着地图换，绑定建筑的多半放这里）。做完一条，空位要等下一批才补；一开始就没抽满的，后来解锁了新的会补上。

## 要做什么：goals

| `type` | 做什么 | 要写的 |
| --- | --- | --- |
| `visit` | 走进某处 | `at` |
| `inspect` | 在某处调查：对着浮着的图标按一下使用键，几秒内别走开 | `at`；`seconds` 默认 3；`uses` 用掉的物品、`count` 几个，可省 |
| `mark` | 在某处留标记，和 `inspect` 一样，只是字和图标不同 | 同上 |
| `fetch` | 拿走放在某处的东西，带回来交 | `at`；`item`：`name` 名字，`look` 借哪个物品的图 |
| `kill` | 击杀 | `entity` 实体 ID 或 `#标签`；`count`；`at` 可省，写了就要死在那里；`distance` 离多远，`{"min": 60}`、`{"max": 5}` 或都写；`headshot` 是否要爆头（只认枪） |
| `deliver` | 上交物品 | `ingredient` 原版配料写法；`count`；`extracted` 写 `true` 就要从地面带回来，撤离成功时自动收 |
| `gun` | 上交改装好的枪 | `gun`，见[枪怎么写](#枪怎么写)；`count` |
| `advancement` | 有这个进度，以前拿到的也算 | `advancement` |

- **`at`**：`place` 里的房间名，或 `"inside"`（整座建筑里哪里都行；`inspect`、`mark`、`fetch` 要有一个点，不能写它）。写了 `at` 就必须有 `place`。
- **击杀算整个小队的**：队友、自己的同伴打死的都算。别的都要自己做。
- **`fetch` 的东西**：只有接了这个委托的人看得到、拿得到。它不能卖、没别的用，只有拿它的人、这一次接的这一条能交，给队友没用，囤着留到下次也没用。丢了、死了没带回来，回原处还能再拿。`look` 写普通物品，不要写盾、枪这种特殊画法的。按顺序做的委托里，`fetch` 要交给商人才算做完，放在最后一步。
- **上交**算背包、副手、胸挂和背包里的，可以分几次交。
- 每件都能加 `"text"`，用自己的话替换自动拼出来的那一行；用了没有现成说法的条件时要写。

## 附加条件：when

任何一件要做的事都能加 `"when": [ … ]`，做的那一刻全都要满足（上交看交的时候，`fetch` 看拿的时候）：

| 写法 | 意思 |
| --- | --- |
| `{"type": "apoc_trade:wearing", "items": [{"item": "apoc_guns:press_helmet"}, {"item": "apoc_guns:press_vest"}]}` | 每样都穿戴着；盔甲四格和眼、脸、胸挂、背包都算 |
| `{"type": "apoc_trade:holding", "gun": {"id": "tacz:ak47"}}` | 主手拿着这样的枪 |
| `{"type": "apoc_trade:holding", "item": {"item": "minecraft:bow"}}` | 主手拿着这件东西 |
| `{"type": "apoc_trade:time", "is": "night"}` | 夜里（或 `"day"` 白天） |
| `{"type": "apoc:region", "types": ["apoc_raid:city"]}` | 在这种地区：`apoc_raid:city` 城区、`apoc_raid:frozen` 严寒区、`apoc_raid:wilds` 荒野等；还能写 `min_tier`、`max_tier`、`surge` |

`requires` 里的那些也能用，`any_of`、`all_of`、`not` 一样能套。小队里别人打死的，**穿什么、拿什么、白天黑夜看打死它的那个人**，别的条件看接委托的人。

## 枪怎么写

交枪的 `gun` 和条件 `holding` 用同一种写法，至少写一项：

```json
{
  "id": "tacz:m4a1",
  "attachments": {"scope": "tacz:scope_acog_ta31", "muzzle": ["tacz:muzzle_silencer_ursus", "tacz:muzzle_silencer_mirage"], "grip": true, "laser": false},
  "magazine": 40
}
```

- 弹匣大小用 `magazine` 写，不要写 `extended_mag`：整合包里用弹匣的枪装不上那种配件。
- `id`：哪把枪，或一个列表，哪把都行。
- `kind`：哪一类：`pistol`、`smg`、`rifle`、`dmr`、`sniper`、`shotgun`、`mg`、`rpg`。
- `attachments`：按位置写，位置有 `scope`、`muzzle`、`stock`、`grip`、`laser`、`extended_mag`；值是配件 ID、ID 的列表（哪个都行）、`true`（有就行）或 `false`（不能装）。
- `magazine`：装着现在的弹匣，至少能装几发。

枪和配件的 ID 看枪包：游戏里拿在手上按 F3+H，或者看 `shelf/military.json`、`shelf/senryou.json` 里的 `GunId`、`AttachmentId`。写之前先在改枪台上装一遍，确认装得上。

## 绑定建筑：place 和房间名

每种建筑一个文件 `place/<名字>.json`，写它是哪些结构、房间叫什么：

```json
{
  "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}],
  "name": {"translate": "apoc_trade.place.bunker"},
  "structures": ["apoc_facility:bunker", "apoc_facility:bunker_desert"],
  "origin": [0, -2, 0],
  "spots": {
    "guard_booth": {
      "name": {"translate": "apoc_trade.place.bunker.guard_booth"},
      "from": [8, 1, 8], "to": [11, 3, 13], "point": [9, 1, 11]
    }
  }
}
```

**它是什么**，三种，至少一种：

| 字段 | 是什么 | 有没有房间 |
| --- | --- | --- |
| `structures` | 世界生成的结构，ID 或 `#标签`。沙漠版要一起写上 | 有 |
| `buildings` | 城镇的楼，`apoc-city` 的 `lostcities/buildings`、`multibuildings` 里的 ID。一栋楼四个朝向是四个 ID，用 `*` 结尾一次盖住：`"apoc_city:homes_bath_*"` | 没有：楼层是随机拼的 |
| `moving` | 会换位置的结构（异象、野外巢穴、千两屋），`apoc_ark/moving_structure` 里的 ID | 没有 |

**房间的坐标**就是搭这座建筑的脚本（`tools/structures/build_<建筑>.py`）里的坐标：x 往东、z 往南、y 往上，y 是脚站的那一格。林地、沙漠、废墟版和四个方向都用这一份，游戏自己转。

- `from`、`to`：房间的两个对角，走进去算“到了”。
- `point`：图标浮在哪一格，`inspect`、`mark`、`fetch` 用。要是空的、走得到、在 `from` 和 `to` 之内；不写就是房间地面正中。
- `origin`：建筑起始那一块模板的西北下角，在脚本坐标里是多少。大建筑看 `template_pool/<建筑>/…/start.json` 用的是哪一块、脚本的 `_tile_bounds` 说它从哪开始。已经写好的：地堡 `[0, -2, 0]`、生物研究所 `[0, -2, 0]`、军事基地 `[32, -4, 32]`。只有一块的小建筑，看脚本写模板时从哪一层开始。
- 房间名起英文小写加下划线，中文名写进语言文件，前面带上建筑的名字：“地堡监听室”。

**什么时候刷得出来**：停靠范围里真的生成了一座才算。接下来就定死是离方舟最近的那一座。方舟开走以后接了的还留着，界面写“不在停靠范围内”；想换一座就放弃了重接。

**野外的小地方**（`apoc_land`）也是结构，写法一样；由几件模板拼成的，坐标从第一件算起。铁路这种没有模板的只能用 `inside`。

## 奖励

`reward` 写一样，或用 `apoc:all` 写几样：

```json
"reward": {
  "type": "apoc:all",
  "rewards": [
    {"type": "apoc_trade:money", "amount": 150, "reason": "apoc_trade:commission"},
    {"type": "apoc:item", "item": {"id": "minecraft:golden_apple", "count": 2}},
    {"type": "apoc_trade:unlock", "pieces": 1}
  ]
}
```

钱 `apoc_trade:money`、物品 `apoc:item`、经验 `apoc:experience`、研究笔记 `apoc_trade:notes`、蓝图 `apoc_trade:unlock`、碰运气 `apoc_trade:chance`、跑一个函数 `apoc:function`。信任写在外面的 `trust`。

交东西的委托，钱要比东西的价值（`/apoc_trade value`）高一些，不然不如直接卖。每日订单给 20 点信任，普通的 100 到 300。

## 每种从头到尾

都在 `data/apoc_trade/apoc_trade/commission/`，抄了改就行：

| 要写什么 | 抄哪个 |
| --- | --- |
| 到建筑的房间里调查、留标记，按顺序 | `military_last_watch.json` |
| 把建筑里的东西带回来 | `clinic_culture_records.json` |
| 在一座建筑里杀敌，要信任，进轮换池 | `military_base_sweep.json` |
| 去城镇的一栋楼 | `scavengers_bathhouse.json` |
| 上交东西，要信任和前置委托 | `farm_winter_store.json` |
| 每日订单 | `farm_eggs.json` |
| 撤离时带回 | `military_powder.json` |
| 枪匠 | `military_gunsmith_m4.json` |
| 穿指定装备、用指定的枪杀敌 | `scavengers_press_card.json` |
| 晋级委托 | `military_patrol.json` |

**某个结构的特产**：`deliver` 加 `place`，不写 `at`。停靠范围里有那座建筑才刷，交什么由 `ingredient` 定。

**只在某处才有的怪**：`kill` 加 `place`。只在那里刷的怪不用写 `at`；到处都有、要在那里杀的，写 `"at": "inside"` 或房间名。

## 自己检查

**不开游戏**：`./gradlew :apoc-trade:test`。全仓库的委托都查，不管写在哪个模块里：字段写错、地方、房间名、池子、阵营、前置委托、结构 ID、城镇的楼写错了，前置绕成一圈，用到别的模块的东西却没写加载条件，两种语言缺字，`docs/quest-places.md` 没更新，都会失败并说出是哪个文件。查不出的：别的模块的物品、怪、枪和配件的 ID 拼错，那要进游戏看。

**新加了房间**，再跑一次 `./gradlew :apoc-trade:runGameTestServer -PcompatTests -PtradeWith=apoc-facility`（约一分钟，要 8 GB 空闲内存）：把每个房间的 `point` 放进真的建筑里看站不站得下，林地、沙漠、废墟、四个朝向都看，说得出是被什么挡住了。别的模块的建筑，把那个模块也写进 `-PtradeWith`。

**在游戏里**（权限 2），改了数据 `/reload` 就生效：

| 命令 | 做什么 |
| --- | --- |
| `/apoc_trade commission check` | 按现在加载的数据查一遍错，开服和 `/reload` 时也会查，写进日志 |
| `/apoc_trade commission place` | 所有地方，各绑了几条 |
| `/apoc_trade commission place <地方或结构>` | 它绑了哪些委托，在哪个房间做什么 |
| `/apoc_trade commission info <委托>` | 一条委托的全部：怎么出现、绑哪里、要做什么、哪些委托等着它 |
| `/apoc_trade commission where <地方>` | 停靠范围里有几座、在哪，最近那座每个房间的坐标，点一下就能传送过去。新写的房间名要这样走一遍 |
| `/apoc_trade commission take <玩家> <委托>` | 不管条件直接接下 |
| `/apoc_trade commission complete <玩家> <委托>` | 全部算做完，去商人那里交 |
| `/apoc_trade commission give_up <玩家> <委托>`、`reset <玩家>` | 放弃一条；清空一个人的全部记录 |

做到什么算完：

- [ ] `./gradlew :apoc-trade:test :apoc-trade:runGameTestServer` 全过。
- [ ] 自己从头做过一遍：看得到、接得下、做得完、交得掉，奖励对。
- [ ] 新加的房间：上面那条查房间的命令过了，再用 `where` 传送过去看过，从门口走得到。
- [ ] 两种语言都有字，界面上没有露出英文键名。
- [ ] 只写数据不够用、要加新的目标或条件时，先在 issue 里说，不要绕。
