# 副本内容规范

给做副本的人看的：一份副本要写哪些文件、建筑里怎么标位置、怎么自己检查。**一份副本 = 一座建筑 + 一个数据文件，不写代码。** 底子怎么做的见策划案“副本 Mod（apoc-instance）”一章，场景做成什么样算好见[场景美术规范](scene-content.md)。

- [四步做一份副本](#四步做一份副本)
- [数据文件](#数据文件)
- [建筑](#建筑)
- [标记：给位置起名字](#标记给位置起名字)
- [外圈](#外圈)
- [部署点和撤离点](#部署点和撤离点)
- [怪、箱子、钥匙门](#怪箱子钥匙门)
- [从哪里进：entrances](#从哪里进entrances)
- [剧情](#剧情)
- [末班车的站](#末班车的站)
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
| `setting` | 是 | 放在哪个维度：`open_air` 露天，永远是傍晚（时刻 12500，太阳还没碰到地平线）；`indoors` 室内，没有天空，灯照不到的地方全黑，搭得也快一点；`dream` 梦里，永远半夜，地面没有边，给末班车用。都不下雨、不打雷 |
| `tier` | 是 | 里面的东西算几级，1 到 5：搜刮箱、能搜的方块、怪的尸体都照它出货 |
| `most_players` | | 同时最多进几个人，默认 6；同伴不算 |
| `entrances` | | 从哪里进，见[从哪里进](#从哪里进entrances)；不写就只能由别的东西开 |
| `gate` | 是 | 大门的标记 |
| `deploy_points` | | 部署点：`at` 标记，`name` 界面上写的名字。见[部署点和撤离点](#部署点和撤离点) |
| `extracts` | | 撤离点的标记，见同一节 |
| `empty_minutes` | | 里面没有活人多少分钟就关，默认 15 |
| `solo` | | `true` 就一人一份：只有开门的本人能进，队友也不行。默认 `false` |
| `respawn_inside` | | `true` 就死在里面的人也在里面复活：从离尸体最近的、激活过的部署点；一个都没激活就从大门。尸体留在原地。默认 `false`，照平常复活 |
| `story` | | 用哪一份剧情，见[剧情](#剧情) |
| `requires` | | 开新的一份以前要满足什么，列表里全都要：`{"condition": { … }, "else": "不满足时告诉他的话"}`，条件的写法见[等什么](#等什么until)。只看开门的那个人，已经开着的不再查 |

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

## 部署点和撤离点

**只放标记，方块不用自己摆**，读建筑的时候会按数据放好：

- **部署点**：标记那一格立起一个柱子（`apoc_instance:deploy_point`），打不坏。标记的朝向就是它正面的朝向。人右键它激活，全队都能用；从这里进来的人站在它旁边，所以**四面至少留一格能站的**，窄过道里别放在正中间堵住路。
- **撤离点**：标记脚下那一格换成 `apoc_raid` 的撤离点标记（没装就不换）。站在圈里 10 秒撤离，圈的大小是 raid 的配置 `pointRadius`。脚下要有整格的地面，标记不能放在建筑最底下一层。想要钥匙、情报才能走的，不写进 `extracts`，自己在建筑里摆 `apoc_raid:extraction_marker`。

大门的标记那一格站第一个人，后面的人依次站到旁边，所以门口也留点空地。

## 怪、箱子、钥匙门

副本里没有导演、瘴潮、灾害、追兵、空投，也不会自己长东西。里面有什么，全看建筑里摆了什么：

- **怪**：建筑里摆 `apoc_raid:spawn_marker`，写法和别的建筑一样，写上 `pool`、`count`、`radius`。有人进到附近就出，一份副本出一次；下一份重新出。它不会在离人 24 格以内、或者人看得见的地方出，所以要隔着墙、离得够远。怪站不了基岩，地面用别的方块。怪的强度现在按 1 级区域算，和 `tier` 无关。
- **箱子**：`apoc_raid` 的搜刮箱、能搜的方块照常用。副本在别的模块眼里是一座建筑，名字就是数据文件的 ID；想让它里面更值钱、换一种货，在 `data/<命名空间>/apoc_raid/loot_value/` 里写这个 ID，写法和别的建筑一样。
- **钥匙门、闸门**照常用，下一份都是关着的。
- **尸体**留在里面，关门就没了，和它身上的东西一起。买了保险的照常赔。

## 从哪里进：entrances

写几种就能从几处进：

| `type` | 从哪里 | 还要写的 |
| --- | --- | --- |
| `ferry` | 方舟的泊位台，和营地、安全屋列在一起 | |
| `place` | 世界里一座建筑的门前 | `building` 哪种结构；`at` 门在哪个标记 |
| `npc` | 和某个商人说话 | `who` 谁；`requires` 条件的列表，全都要满足，写法同[委托的 requires](quest-content.md#什么时候能接requires) |

不管从哪里进，用的是同一个界面：里面有谁，从大门还是哪个部署点进，关门。**打开界面就开始搭**，每支小队各有一份，只有自己人能进。

## 剧情

一份副本可以有一份剧情：一步一步往下走，每一步写**做什么、屏幕上提示什么、做到什么算完**。没有弹窗，也不暂停。

剧情单独一个文件 `data/<命名空间>/apoc_instance/story/<名字>.json`，副本的数据里用 `"story": "<命名空间>:<名字>"` 指过去。用到别的模块的种类，也要在最前面写加载条件，和副本的数据一样。

```json
{
  "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_medical"}, {"type": "neoforge:mod_loaded", "modid": "apoc_companion"}],
  "steps": [
    {
      "do": [
        {"type": "apoc_instance:command", "run": "apoc_medical injure @s left_arm apoc_medical:heavy_bleed"},
        {"after": 1.5, "type": "apoc_companion:say", "who": "apoc_companion:kotoba", "line": "apoc_instance.some_story.your_arm"}
      ],
      "hint": {"translate": "apoc_instance.some_story.hint.injury_screen", "with": [{"keybind": "key.apoc_medical.wounds"}]},
      "until": [{"type": "apoc:not", "condition": {"type": "apoc_medical:bleeding"}}]
    },
    {
      "do": [{"type": "apoc_instance:command", "at": "back_door", "run": ["setblock ~ ~ ~ air", "summon apoc_mobs:shambler ~ ~ ~2 {Tags: [\"some_story.guest\"]}"]}],
      "until": [{"type": "apoc_instance:gone", "tag": "some_story.guest"}]
    }
  ]
}
```

顶层除了 `steps`，还可以写 `"atmosphere": "<命名空间>:<名字>"`：这个地方的空气，雾、天色、调色都在里面，是 `assets/<命名空间>/apoc_fx/atmosphere/` 里的一份大气。人在里面就有，从第一步到剧情走完以后都在，重进游戏、死了再来也在；出去就没了。不用在每一步里写命令。

还可以写 `"coming_in"`：一串 `do` 里那样的事（不写 `after`），谁进来就对谁做一遍，第一次进、死了从里面再来、重新上线都算。序章用它开始出击：`"coming_in": [{"type": "apoc_instance:command", "run": "apoc_raid sortie start @s"}]`，这样最后坐渡舟走才有结算。坐渡舟下来的副本不用写，落地就开始了。

每一步：

| 字段 | 写什么 |
| --- | --- |
| `do` | 这一步要发生的事，从上往下一件一件来。每件可以写 `after`：比上一件晚几秒（第一件是比这一步开始晚几秒），不写就是紧接着 |
| `hint` | 屏幕下方的一行提示，这一步没完就一直在。写按键用 `{"keybind": "key.sneak"}`，显示的是玩家自己设的键 |
| `until` | 做到什么算完，写成列表，**里面同一个人全都满足**才算。满足了马上进下一步，`do` 里还没轮到的就不做了。不写 `until`，就是 `do` 全做完了算完 |
| `safe_fall` | `true` 就是这一步里谁摔下去都不受伤，用来安排摔下去的戏。落地前别换步，不然落地那一下照算 |
| `atmosphere` | 从这一步起换一份空气，十秒钟慢慢变过去，一直到后面哪一步再换。序章上了河堤雾才散，就是这么写的 |

规矩：

- **只在里面有活人的时候走**。人都下线了、死了、出去了，就停在那一步、那一秒，回来接着走。重启、断电也一样。已经发生过的不会再发生一次。
- **发生的事都算在一个人头上**：给东西、弄伤，都是给做完上一步的那个人；他不在里面了就换一个在里面的。提示和说的话，里面的人都看得到。
- **拦路靠场景**：门、断桥、塌了的楼梯。剧情自己不拦人，也不把人拉回来。
- 走完最后一步就没有剧情了，副本照常开着。要在最后关门，最后一步写 `apoc_instance:close`。
- 字写进语言文件，两种语言都要有。

### 能让它做什么：do

| `type` | 做什么 | 还要写的 |
| --- | --- | --- |
| `apoc_instance:command` | 用玩家的身份跑命令（权限 2，不出提示；没跑成的写进日志），`@s` 就是他。开门、放怪、放声音、弄塌地板都用它 | `run` 一条命令，或者几条的列表，不带斜杠；`at` 在哪个标记处跑，`~ ~ ~` 就是那里、`^ ^ ^` 照标记的朝向，不写就在玩家脚下。把同伴 `tp` 走和让她昏倒要隔半秒：画面上她得滑几刻才到，同一下倒下的话，身子会被拽到台阶边、墙角里去 |
| `apoc_instance:say` | 屏幕下方出一句话，说的人不在场：广播、喇叭 | `who` 谁在说；`line` 说什么；`seconds` 留几秒，默认 4 |
| `apoc_instance:credit` | 里面每个人的屏幕边上浮出一张字幕卡，几秒后散掉，见[字幕卡](title-cards.md)。写在一步的最前面 | `card` 卡的编号 |
| `apoc_instance:close` | 关门，和按“关门”一样 | |
| `apoc_ark:homecoming` | 他下一次撤离是一段故事的结尾：渡舟起飞后黑屏，出“狐神重工 巨献”，渡舟飞过云海回方舟，出标题，再到到达大厅看结算。只放一次；`/apoc_ark homecoming` 可以随时看 | |
| `apoc_companion:hands_off` | `on` 写 `true`，从现在起同伴不给他治伤，让他自己动手；`false` 照常。他倒地了还是会扶。离开这个维度就不算数了 | `on` |
| `apoc_companion:give` | 玩家的同伴 `who` 得到这些东西：胸挂、背包没有就穿上，枪在手空着的时候拿在手里，别的放进胸挂和背包，放不下的掉在脚边。她不在就没有 | `who`；`items` 物品的列表，原版写法 |
| `apoc_companion:follow` | 玩家的同伴 `who` 从现在起跟着他，不管他之前叫她在哪儿等着。她不在就没有 | `who` |
| `apoc_companion:say` | 玩家的同伴说一句，马上说，打断正在说的。她不在、倒着就不说 | `who` 谁，如 `apoc_companion:kotoba`；`line` 语言文件的键；`seconds` 留几秒，默认 4 |
| [委托的奖励](quest-content.md#奖励)里的种类 | 给东西、给钱、给经验、跑函数 | 写法一样 |

常用的几条命令：

- **`@e` 不写范围会找所有维度**，别人的副本、方舟上的都算：每次都写上 `distance=..200` 这样的范围。`sort=nearest,limit=1` 只在刚 `summon` 完、同一个位置用。
- 给一处伤：`apoc_medical injure @s left_arm apoc_medical:light_bleed 1 lasting`。`lasting` 是不会自己好，要等人治；不写就和平常一样，小出血 25 秒自己止住。
- 让谁昏过去：`apoc_medical faint <谁> <多少秒>`，同伴也行。要人扶才醒的，秒数写得很大就行；醒来没有别的伤。直接让他醒用 `apoc_medical revive <谁>`。
- 把一个部位定在上限的几成：`apoc_medical set @s right_leg 0`，手脚和腹部定成 0 就是失能，要做手术。部位写 `all` 是每个部位。头和胸不能定成 0。
- 这几条对同伴也管用：`injure`、`set`、`cure`（清掉全部伤势）、`operate`（扶起来，致命伤也没了）、`revive`、`faint`。
- 一次只看上去、听上去像真的爆炸：放一只扑爆者，写上 `Harmless: 1b`。它只追玩家，照样跑过来、照样炸，谁也不掉血；伤由下一步的命令给。再写 `Invulnerable: 1b`，半路上打不死它。
- 一具能搜的尸体：`summon apoc_raid:mob_corpse ~ ~ ~ {mob: "apoc_mobs:bandit", died_at: 1000000000000L, search: {size: 9, Items: [{Slot: 0b, id: "…", count: 1}]}}`，`died_at` 写得很大就不会到时间消失；拿空了会消失。
- 给他一名同伴：先 `summon apoc_companion:companion ~ ~ ~ {character: "apoc_companion:kotoba", outfit: "field", CustomName: '{"translate": "apoc_companion.kotoba"}', Tags: ["…"]}`，再 `apoc_companion recruit @e[tag=…,sort=nearest,limit=1] @s bare`。`bare` 是空着手来，不写就带枪、子弹和药。
- 放一只睡着的感染体：`summon apoc_mobs:shambler ~ ~ ~ {Dormant: 1b, PersistenceRequired: 1b, Tags: ["…"]}`，1 靠着，2 躺着。站着走到 8 格内、蹲着走到 2 格内它就醒，听到声响、闻到血味也醒：玩家身上流着血，十几格外就闻得到。再写上 `Abilities: []`，它就又聋又闻不到，只认走得多近，适合安排好的戏。
- 箱子里要有固定的东西，不用命令：在建筑里摆 `apoc_raid:loot_container`，`type` 写自己的一种，在 `data/<命名空间>/apoc_raid/container_type/` 里给它一张战利品表，照 `prologue_bandages.json` 抄。

### 等什么：until

| `type` | 什么时候满足 | 还要写的 |
| --- | --- | --- |
| `apoc_instance:near` | 走到一个标记附近 | `at` 标记；`within` 几格以内，默认 3 |
| `apoc_instance:gone` | 副本里没有带这个标签的活物了：打死了，或者没放出来 | `tag`，放怪的命令里写的 `Tags` |
| `apoc_instance:carries` | 身上有这样东西，胸挂和背包里的也算 | `item` 原版配料写法；`count` 几个，默认 1 |
| `apoc_instance:empty_handed` | 身上什么都没有，穿的、挂的也没有 | |
| `apoc_instance:switched_on` | 一个部署点激活了 | `at` 部署点的标记 |
| `apoc_instance:safehouse` | 人在一座开着的安全屋的范围里：发电机启动了 | |
| `apoc_instance:ferry_called` | 这份副本里有渡舟正在来，或者停着 | |
| `apoc_medical:injured` | 身上有这种伤，还没治。上了夹板的骨折算治了 | `injury` 哪种，如 `apoc_medical:fracture`；`part` 哪个部位，不写就是哪里都算；`companion` 写 `true` 就不看他，看他在这里的同伴 |
| `apoc_medical:disabled` | 有部位失能了（黑掉），要做手术才好；断掉的手脚也算 | `part` 哪个部位，不写就是哪里都算 |
| `apoc_medical:bleeding` | 正在流血。勒了止血带就不算 | |
| `apoc_guns:gun` | 身上有一把 TaCZ 的枪 | `rounds` 枪里至少几发，膛里那发也算；默认 0，空枪也行 |
| `apoc_guns:magazine` | 身上有一个弹匣（不算枪里的） | `rounds` 里面至少几发，默认 1 |
| `apoc_companion:companion` | 有这名同伴。只写 `who` 就只看有没有，不管她在哪；写了 `up`、`within`、`follows`，她要在跟前这个世界里，而且都符合 | `who` 谁；`up`：`true` 站着，`false` 倒着或昏着；`within` 离玩家几格以内；`follows`：`true` 跟着他，`false` 他叫她留在原地；`on_duty`：`true` 她在他的队里、没倒下待救，不管这一刻在不在跟前 |
| [委托的 requires](quest-content.md#什么时候能接requires)里的种类 | 照那边的说法 | 写法一样 |

**人会有一会儿不在**：玩家下线，同伴跟着收起来；他再上来，要过最多一秒她才回到身边，这时问她什么都是“没有”。等她身上的伤**没有**了，要和“她在跟前”（`within`）一起写，不然他一上线就算做完；再用 `any_of` 给她真的不来了（`on_duty` 不成立）留一条路。照 `prologue.json` 里敷药那一步抄。

反过来等（伤**没有**了、人**不**在了）套一层 `{"type": "apoc:not", "condition": { … }}`；几样里有一样就行用 `apoc:any_of`。

**要的种类没有**：能用命令做的先用 `apoc_instance:command`。别的在管那件事的模块里加：做公共库 `Reward`、`Condition` 的一种，在自己的注册表里登记，和 `apoc_medical` 的 `InjuryConditions`、`apoc_guns` 的 `GunConditions`、`apoc_companion` 的 `StoryTypes` 一样。不用动公共库，也不用动这个模块。

### 现成的例子：序章

`story/prologue.json` 是整个序章，从翻倒的货车到坐渡舟回方舟，条件和动作都用到了，拿不准就照着抄。它的街由 [apoc-instance/tools/street](../apoc-instance/tools/street/README.md) 搭。

从头再试一遍：`/clear`，站到琴葉旁边把她请走 `/kill @e[type=apoc_companion:companion,distance=..10,sort=nearest,limit=1]`，再 `/apoc_instance prologue`。只想试后面的，进去以后 `/apoc_instance step <编号> <第几步>`，再走过去；第 19 步（去值班室拿枪）会把人和琴葉直接送到诊所，伤也清掉，第 31 步起是上河堤以后的。片尾单独看：`/apoc_ark homecoming`。

它要的模组最多，少一个就没有这份副本。跑它的 GameTest 和客户端：`-PinstanceWith=apoc-ark,apoc-raid,apoc-facility,apoc-gear,apoc-mobs,apoc-medical,apoc-companion,apoc-guns`，带上 `apoc-guns` 就带上了 TaCZ。

## 末班车的站

末班车进的梦里，每一站是一份副本，再加一个文件 `data/<命名空间>/apoc_instance/station/<名字>.json`。副本的 `setting` 写 `dream`：那里到处是刚没过脚踝的浅水（`apoc_instance:shallows`，看上去是水，走起来是地），建筑只管画站和房子，最底一层就是水那一层，空着的格子是水。`entrances` 不写，只有车能进。

```json
{
  "instance": "apoc_instance:line_hanging",
  "weight": 10, "from_stage": 1, "to_stage": 1000,
  "on": {"at": "on", "platform": "right", "before": 100, "after": 100},
  "back": {"at": "back", "platform": "right", "before": 100, "after": 100},
  "fight": "relight", "boxes": ["box_1", "box_2", "box_3"],
  "hour": 22350, "air": "apoc_instance:dream_hanging",
  "lost": {"at": "lost", "block": {"Name": "apoc_raid:loot_container", "Properties": {"look": "suitcase"}}, "nbt": {"type": "apoc_raid:suitcase"}, "base": 30, "more": 5}
}
```

- `on` 是往前的轨道，车也从这条进来；`back` 是回家的。`at` 是标记，放在轨道正中、铁轨上面那一格，正是车停稳时车身的中间；标记的朝向是车开的方向。`platform` 是站台在车的左边还是右边。`before`、`after` 是标记前后各有多少格轨道，要直、要平。
- 站台面比铁轨底下的地面高一格，边缘离轨道正中一格半。轨道、柱子、房子直接立在水那一层上面。
- `from_stage`、`to_stage` 是第几站到第几站会抽到它；同一趟里没去过的先抽。`weight` 写 0：没有别的可抽时才有它。
- `fight` 是要做什么车才来，不写就是 `hold`：
  - `hold` 撑 `seconds` 秒，从尸群叫来算起，每往后一站多 5 秒。它们走到站台要半分多钟，所以少于 80 没什么可打的。
  - `clear` 把这一站的怪全打死。怪用 `apoc_raid:spawn_marker` 摆在建筑里，`reach` 写 128，人一下车就都在；奖池可以用 `apoc_instance:dream`。
  - `relight` 把 `boxes` 里每个标记处的电闸合上。标记旁边一格内要有方块标签 `#apoc_instance:power_boxes` 里的方块（配电箱 `apoc_facility:electric_breaker`，一开始 `state=off`）。标签 `#apoc_instance:dream_lamps` 里有 `lit` 的灯画成灭的，合上哪个闸，离它最近的那些就一路亮过去。
- `hour` 是那里永远停在几点（一天的刻数，默认 18000 半夜），只管天和光；`air` 是那里的空气，`assets/<命名空间>/apoc_fx/atmosphere/` 里的一份。
- `lost` 是做完以后站台上多出来的一件能搜的东西：标记 `at`、方块 `block`（没有这种方块就什么都不留）、方块实体里的 `nbt`、值多少（`base`，和 `apoc_raid:loot` 的一样，10 到 50），每往后一站多 `more`。

现成的三座由 `tools/structures/build_dream.py` 生成，不要手改；加一座就在里面照着写一个函数，再在 `STATIONS` 里加一行，写上打法、钟点、值多少。它自己会查：每只箱子、每个刷怪点都从站台走得到，没有掉进去出不来的地方。加 `--check` 只核对。

试一座：`/apoc_instance stop next apoc_instance:<名字>`，下一趟车就先到那里。`-PinstanceScenes=dream:<名字>` 给它拍照，`-PinstanceScenes=line_station:<名字>` 坐车过去把要做的做完（模块照 `line` 那样写）。

主世界的站：轨道正中的枕木底下放一块 `apoc_instance:tram_stop`（状态 `facing` 是车开的方向，`platform` 是 `left` 或 `right`；方块实体里写 `before`、`after`，和它埋在轨道下面几格 `up`，不写是 1，轨道架在水上的写 2）。40 格内写在方块标签 `#apoc_instance:tram_stop_lamps` 里、有 `lit` 状态的灯，到点会自己亮；占多格的（候车亭）算一盏，一起亮。

画好的在 `data/apoc_instance/structure/stop/<名字>/`，由 `tools/structures/build_stops.py` 生成，不要手改。模板里车往东开，站台在南边，x 48 是正中。用的方块是 apoc-facility 的 `StopBlocks`。

| 名字 | 样子 | 要什么地 |
| --- | --- | --- |
| `mirror` 水镜 | 浅水里两条轨道，站台后面土坡上一棵樱花；水一直接到海里 | 岸边，七成以上是水，水深不超过 16 格 |
| `pond` 水镜 | 同一座，附近没有海时自己挖一片浅水，周围长芦苇和芒草 | 低洼、高低差不超过 12 格的地 |
| `fishing` 渔火 | 站台对着海，隔着轨道就是海堤 | 一边是海的岸 |
| `backstreet` 里町 | 轨道从两排民宅中间穿过，房子是城镇里的那些 | 离镇子 32 到 200 格，高低差不超过 15 格 |

每种两张图：`0` 是原样，`1` 左右对调，车往西开、站台在它左边，草木和摆设也不一样。

**在世界里长出来**靠 apoc-land：它们和野外地点一样，是 `data/apoc_instance/apoc_land/place/stop_<名字>.json`，连同结构、结构集、标签、出货，都由同一个脚本写。`size` 写 `long`：单独一档，256 格见方里最多一座，一处试两种，都没有合适的地就空着；平均一片降落范围（1024 格见方）里两座上下。没装 apoc-land 就只能用命令铺。

**加一种站**：在 `build_stops.py` 里照现成的写一个函数（轨道、站台、`w.clock()`、灯、站名牌），在 `STOPS`、`PLACES`、`WORTH` 里各加一行，`Stops.NAMES` 和两份语言文件里也加上，再跑：

```powershell
uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_stops.py
```

它会自己查：轨道两旁三格宽、三格高里没有挡车的东西，水不会漏，楼梯和门前走得通，能搜的都写了值多少。加 `--check` 只核对，不写。

看样子：`/apoc_instance stop build <名字>` 在脚下铺一座；`/apoc_land goto apoc_instance:stop_<名字>` 去最近的一座。`-PinstanceScenes=stops`（再加 apoc-ark、apoc-facility）在平地上把每种各拍一套；`-PinstanceScenes=wildstops:<名字>[,<名字>]:<种子>`（再加 apoc-land、apoc-city）数一数这颗种子里有多少，再到真的那几座去拍。

## 自己检查

都要权限 2：

| 命令 | 做什么 |
| --- | --- |
| `/apoc_instance check <名字>` | 不用搭，直接查数据和建筑，见下 |
| `/apoc_instance open <名字>` | 搭一份，搭好了说一声。没人进去，过 `empty_minutes` 自己会关 |
| `/apoc_instance enter <编号> [标记]` | 进去，默认从大门，也可以直接到任何一个标记 |
| `/apoc_instance list` | 现在有哪些、到了哪一步、谁在里面 |
| `/apoc_instance step <编号> [第几步]` | 剧情走到第几步了；写了第几步，就直接跳过去从头开始这一步，跳过的那些事不会补上 |
| `/apoc_instance prologue` | 进自己那份序章，没有就搭一份。身上有东西、已经有琴葉的进不去 |
| `/apoc_instance close <编号>` | 关掉：里面的人送出去，东西全没了 |

同时最多开几份写在 `apoc_instance-server.toml` 的 `mostOpen`，默认 8，满了就开不了。

`check` 查这几样，红字是要改的。坐标从建筑最低的那个角数起（x 往东、z 往南、y 往上），脚本从别处数的自己加减，比如大港的脚本底下从 −7 开始：

- **标记齐不齐**：数据里写了、建筑里没有的；一个名字放了几处的；数据没用到的只提一句。剧情里用到的标记也算，只是不管走不走得到。
- **剧情在不在**：副本指的那份剧情有没有加载。字段写错了整份不加载，看日志里的 `Skipping …`。
- **站不站得住**：标记那一格能不能站人；部署点看它四面。
- **走不走得通**：从大门走不走得到每个标记，部署点的柱子当墙算。算的是走路、跳一格、爬梯子、游泳、往下跳三格以内，门都当是开着的，不拆也不搭。锁着的门也当是开着的：钥匙拿不拿得到自己看。
- **外圈漏不漏**：走着就能掉出去的；拿镐子和炸药挖得穿的，每一面报离大门最近的一处。

做到什么算完：

- [ ] `check` 没有红字。
- [ ] 从大门走到每个部署点、每个撤离点，自己走过一遍。
- [ ] 四边和头顶看过，看不到虚空。
- [ ] 有剧情的：从头走到尾，自己走过一遍；走到一半退出再进来，接得上。
- [ ] 装着用到的模块跑过 GameTest：`./gradlew :apoc-instance:runGameTestServer -PinstanceWith=apoc-facility,apoc-raid`。它把每一份副本都搭起来、走进去、关掉，再查存档里有没有剩东西；自己放进 `apoc-instance` 的不装别的模块也会跑到。
- [ ] 两种语言都有字。

## 现在还没有的

- `place` 和 `npc` 两种进法只能先写在数据里，等第一个用到它们的副本再接上。
- 同时活着的怪的上限。
