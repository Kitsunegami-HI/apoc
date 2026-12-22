# 异象内容规范

给 `apoc-anomaly` 加异象、异象物品和异象结构的人看的：东西放哪、按什么接口写、做到什么算完。设计（有哪些、各干什么）见策划案“异象与遗物 Mod（apoc-anomaly）”一章，这里不重复。样板是**死亡区**（`crusher`）、**辉光二十面体**（`glow_icosahedron`）和**异象点**（`spot/crusher_*`），拿不准时照着它们做。

## 一、共同的规矩

1. **异象不改方块**，玩家的和世界的都不改。结构里要变的方块，做成异象自己画的东西或实体。唯一的例外是遗物的光（`relic_light`）：看不见摸不着，只占空气，没人要了自己灭。
2. **对怪和对人一样有效**，土匪、动物也是。异象能当陷阱用，伤害记在异象头上，不算触发它的人。
3. **不护着玩家**。会死人的就让它死人；机制写直白，不加“第一次不算”“快死了就停”。该给的是征兆：走进去之前看得到、听得到。
4. **附近 64 格没有玩家就什么都不发生**（`AnomalyEntity.WATCHED`，底子已经管了）。自己写的逐刻逻辑不要绕开它。
5. **征兆全在客户端**：声音、粒子、扭曲、画面。服务端只算谁在里面、把他怎么样。
6. **数字写进数据**：范围、伤害、时间、声音都从 JSON 读，代码里不写死。
7. **画面守 `apoc-fx` 的规矩**（策划案“共通规矩”）：全屏明暗交替每秒不超过 3 次，不贴固定在屏幕上的纹理。要弯曲空间用 `SpaceWarp`，压迫感用 `signs.pressure`，不要自己写后期。
8. **碰别的 mod 只走 lib 的事件和服务**。噪声发 `NoiseEvent`，辐射用 `RadiationQuery`，背包和胸挂用 `GearQuery`，区域和刷新用 `RegionQuery`。lib 里没有要用的东西，先在 PR 或 issue 里提，不自己改 lib 和 fx。
9. **贴图、模型、声音用代码做**：贴图在 `tools/art/apoc_art/anomaly.py`，遗物的外形在 `client/RelicLooks`，声音在 `apoc-anomaly/tools/sounds/sfx.py`。不放来路不明的素材。

## 二、加一种异象

一种异象 = 一个行为（代码）+ 一个外观（客户端代码）+ 一个种类（JSON）。行为和外观按行为的类型名对应；同一个行为可以有好几个种类（大小、伤害不同）。

### 行为 `field/<名字>.java`

一个 `record`，实现 `Behaviour`，字段就是它的设置，附 `MapCodec`。在 `field/Anomalies` 里登记一行 `BEHAVIOURS.register("<名字>", () -> <类>.TYPE)`。

| 方法 | 什么时候调 |
| --- | --- |
| `within(self, level, inside)` | 平静时，里面有东西的每一刻。返回真就触发 |
| `discharging(self, level, tick)` | 触发以后的每一刻，从 0 数起，共 `discharge` 刻 |
| `over(self, level)` | 触发完了，接下来放空 `recover` 刻，这段时间谁进去都没事 |
| `tick(self, level)` | 每一刻，不管在干什么，先于上面几个 |
| `at(self, time)` | 会动的才写：游戏时间 `time` 时它在哪。两端每一刻各算各的，不发包，所以只能用时间、`placement()` 和 `self.home()`（原来放在哪，会动的不能拿现在的位置当原点）算，不能用随机数或别的状态。放空时也照走。样板是 `BallLightning` |
| `clientTick(self)` | 每个客户端上每一刻。只用来推这个客户端自己的玩家（玩家的移动归客户端算） |
| `remembers()` | 返回真，`memory` 里记的触发完也不清（默认清）。要一直知道谁在里面的才用，如稳定的黑云 |
| `harms()` | 会伤人的返回真（默认），同伴的寻路会绕开；稳定的黑云、倒悬柱这类返回假。不稳定的黑云不伤人，也返回真：同伴碰了会走丢；时滞泡也一样，走进去等于被扣住 |

- **一直起作用、不“触发”的**（倒悬柱、时滞泡）：`discharge` 和 `recover` 写 0，`within` 里直接做事，返回假。
- **要赶在实体自己动之前改它的**（重力、速度、少走几刻）不写在 `within` 里：它只在服务端调，又排在实体后面，玩家会一顿一顿。监听 `EntityTickEvent.Pre`，先问 `Held.holds(实体)`（去掉旁观者和 `#apoc_anomaly:unfelt`），再用 `Held.in(实体, 行为的类)` 问它在哪一个里面（附近没人的不算，`AnomalyEntity.awake()`），两端各算各的，照 `InvertedColumn` 写。玩家的移动只有他自己的客户端算得对，服务端不要改他的速度。记在实体身上的东西用 `Held` 里那种不存盘的附件，离开时删掉。
- **这一个异象要记的东西**放 `self.memory(...)`，不放 `record` 字段（同种类共用一份），也不放静态表。触发完（`over` 之后）自动清掉（除非 `remembers()`），不存盘。`discharge` 写 0、`within` 一直返回假的那种永远走不到 `over`，要自己清：里面没人时 `within` 不调用，所以清理写在 `tick` 里。
- **谁算在里面**只用 `self.felt(多出来几格)` 和 `AnomalyEntity.feels(e)`，不要自己写筛选：旁观者、尸体、掉落物、`#apoc_anomaly:unfelt` 里的实体已经去掉，螺栓（`#apoc_anomaly:sets_off`）已经算上。要管掉落物、箭、子弹的（倒悬柱、时滞泡）用 `self.inside(条件)`，它不做这层筛选。
- **还要被别的东西触发**（被打中、隔着距离）：调 `self.goOff()`，它自己判断能不能触发。
- **位置和范围**用 `self.middle()`、`self.shape()`、`self.outside(点)`、`self.bounds()`，不要用实体的碰撞箱。标记可以改大小，这几个方法已经算进去了。画东西时用 `self.middle(partialTick)`，会动的才不会一顿一顿。
- **路线和出口**在 `self.placement().route()`、`.exit()`，已经是世界坐标，跟着结构转过方向（四个方向都行；不支持镜像摆放，ark 也不会镜像）。出口的 `turn` 是人出来以后朝向转多少度，相对进去时。
- **直接死、救不了**的伤害：伤害类型进 `data/apoc/tags/damage_type/beyond_rescue.json`。玩家不倒地，同伴当场算阵亡。同时让尸体落在边上：`Edge.of(...)`，照 `Crusher.over` 写。
- 玩家的速度要改，改完设 `hurtMarked = true`；飞着的创造玩家不动。

### 种类 `data/apoc_anomaly/apoc_anomaly/anomaly/<名字>.json`

```json
{
  "behaviour": { "type": "apoc_anomaly:crusher", "damage": 10000 },
  "shape": { "form": "ball", "radius": 1.6 },
  "discharge": 12,
  "recover": 160,
  "signs": {
    "reach": 12,
    "hum": "apoc_anomaly:crusher.hum",
    "goes_off": "apoc_anomaly:crusher.goes_off",
    "returns": "apoc_anomaly:crusher.returns",
    "pressure": 0.9
  }
}
```

- `shape.form`：`ball`（球，`radius`）、`column`（竖着的柱子，位置是脚下，`radius`、`height`）、`area`（一块方的，范围由标记的 `area` 给）。
- `signs`：`reach` 是离边缘多远开始有征兆，越近越响；`pressure` 是贴着它时画面收得多紧，0 到 1，不危险的写 0 或不写。放空的时候没有声音也没有压迫感。

### 外观 `client/<名字>Look.java`

实现 `AnomalyLook`，在 `client/AnomalyLooks` 里登记一行。`render` 画东西，`warps` 给出哪里的空间是弯的，`tick` 放粒子（只对 48 格内的调），`gone` 把给它存的东西清掉。画到范围外面去的（球状闪电落下来的雷），用 `reach` 说出去多远，不然看不到它本体时会整个不画。

- 样子由 `one.phase()` 和 `one.age()` 算出来，不另外发包。
- 触发、放空、恢复这几个阶段要一眼看得出区别：放空的死亡区碎石落在地上，快恢复时才升起来。玩家靠这个判断什么时候能过。
- 会发光的实体面用 `Solids.GLOW`（它写深度，不会被后面的扭曲抹花）。先画里面，再画外面。
- 薄膜、光晕这类半透明的不要在 `render` 里画，光影包会画坏（Photon 画成不透明的）。实现 `veils`，给出 fx 的 `Veil`：`thin` 盖上去，`light` 加亮。样板是 `SlowBubbleLook`。
- 发光的黑色在光影下等于没有。黑的部分用 `Solids.GLASS` 画，亮的部分再用 `Solids.GLOW` 画一遍，样板是 `CloudDisc`。
- 电弧、光晕用 `Arcs`：实的在 `render` 里画进 `Solids.GLOW`，周围的光在 `veils` 里画进 `light`。
- 不要逐帧新建大量对象；不变的几何算一次存着。

### 声音

`apoc-anomaly/tools/sounds/sfx.py` 里加一个函数，登记进 `SOUNDS`；循环的（`hum`）还要进 `LOOPS`，首尾要接得上。然后：

```sh
python apoc-anomaly/tools/sounds/sfx.py install <名字>   # 要 numpy、scipy、soundfile
python apoc-anomaly/tools/sounds/sfx.py check
```

单声道，48 kHz，`.ogg`。再在 `assets/apoc_anomaly/sounds.json` 加一条（带 `subtitle`），`field/Anomalies` 里加一行 `sounds("<名字>", "hum", …)`，两种语言各写一条字幕。字幕写“异象名：声音”，如“死亡区：低鸣”。

## 三、加一件异象物品

一件 = 一个 `RelicItem` + 一段数据 + 一个外形。每件都有一利一弊，都看得出是人做不出来的几何体。

1. `relic/RelicItems` 里登记，注释写中文名。
2. `data/apoc_anomaly/data_maps/item/relic.json`：它做什么。`when`（`held` 拿在手里、`carried` 在身上任何地方、`lying` 在地上）、`whom`（`holder` 带着它的人、`all`、`others`、`people` 玩家和同伴、`other_people`、`creatures`）、`radius`、`effect`。带在身上包括背包、胸挂、快捷栏；装在封印匣里不算。同伴带着和玩家带着一样算：`holder` 是她。`whom` 不写就是 `holder`。
3. 现成的 `effect`：`radiation`（放射）、`mob_effect`（药水效果）、`attribute`（改属性）、`noise`（隔几秒发出噪声，`sound` 是人听到的声音）、`quiet`（周围的噪声变小）、`rouse`（惊动异象）、`mend`（回血、变饿）、`warmth`（暖和几度）、`muffle`（听到的声音变闷）、`beacon`（夜视仪、热成像里发亮）、`tossed`（被推得更远）、`discharge` 和 `shock`（电打你的人、湿了电自己）、`seek`（指着异象，只管画）、`chime`（附近有异象时才发出噪声）、`glow`（照亮周围：`level` 1 到 15，`tint` 是 `white`、`green`、`blue`、`violet`、`gold`、`red`，一般写 `held` 和 `lying`）。不够用就在 `relic/` 加一种，实现 `RelicEffect`，登记进 `Effects`：对人的写 `begin`、`second`、`end`，对地方的写 `source`，两样都不合适的从事件里问：和地方有关的（比如要改别人发出的声音）用 `Relics.working(...)`，和人有关的（比如他挨打时）用 `Relics.on(谁, 类型)`。只看手里这一件就够的（指北锥），客户端用 `Relics.of(stack)` 自己看；要知道别人身上有什么的（恒温棱镜在热成像里发亮），客户端看不到别人的背包，要照 `relic/Shown` 加一份不存盘的同步数据。
4. 外形：`client/RelicLooks` 登记，用 `Solids` 的几何体拼；`models/item/<名字>.json` 只有一行 `"parent": "apoc_anomaly:item/relic"`。离中心不超过 1。发光的面用 `Solids.shine`，不受朝向影响；一次只能拿着一个 `buffers.getBuffer(...)`，拿了下一个，上一个就不能再用。
5. 名字和 `tip.1`（要几行就几行，从 `tip.1` 连着数），两种语言。提示写看得到、摸得到的，再写清代价，不写数字。
6. 进 `#apoc:relic`；品质 `data/apoc_raid/tags/item/quality/<rare|epic|legendary|mythic>.json`；价值 `data/apoc_anomaly/apoc_trade/value/relics.json`。蓝约 60，紫约 160，金 300 到 500，红 700 以上，和 raid 的 `goods.json` 对得上。魔术结社按 `#apoc:relic` 收购，不用另加。
7. 进战利品表 `data/apoc_anomaly/loot_table/relics.json`，权重按品质：紫 10，金 4，红 1，`RelicDataTest` 会查。

不是遗物的东西（封印匣、螺栓）不进 `#apoc:relic` 和品质标签，价值另放一个文件。装着别的东西的物品，内容用自己的数据组件，不用原版的 `container`：背包、胸挂和安全箱都不收那一种。

## 四、加一座异象结构

结构文件用脚本生成，脚本和生成的 `.nbt` 一起提交。脚本放 `tools/structures/build_anomaly_<名字>.py`，公用的部分在 `tools/structures/anomaly_parts.py`：

| 函数 | 放什么 |
| --- | --- |
| `anomaly_marker(b, x, y, z, 种类, …)` | 异象标记。`chance` 出现的概率，`at` 异象在哪，`radius`、`height`、`area` 改大小，`route` 路线，`exit_at`、`exit_turn` 出口。`种类` 可以给一串带权重的 |
| `relic_marker(b, x, y, z, chance=…)` | 可能有一件遗物。危险的地方概率高 |
| `piece(b, x, y, z, 方块, turn=…, lean=…, bob=…)` | 悬在空中慢慢转的一块（`FloatingPiece`），只能看，踩不住也打不掉。每块最多 128 个方块 |
| `lump(种子, 半径, 选方块)` | 一团不规则的东西 |

- 嵌进地里的还可以用 `tools/structures/anomaly_dug.py`：`grounds` 给出地面高低差 4 格以内的几种样子，`check_closed` 查墙和地板有没有漏，`check_anomalies_free` 查异象有没有埋在墙里，`Place` 算走得到哪里（黑云、倒悬柱当成连接），`check_names` 对着别的模块查方块名字和属性。样子见 `build_anomaly_well.py`、`build_anomaly_corridor.py`。
- 标记里的坐标都从标记自己的地面中心算起，按结构写的方向，放进世界时跟着转。标记方块看不见、挡不住人。
- 标记每次地图刷新重抽一次，附近 64 格有人时不换。
- **踩得住的才用方块，只看的用 `piece`**。玩家要走的路不许靠 `piece`。
- **停住不动、歪着的东西**（塌到一半的墙、正在倒的树）也用 `piece`：`turn`、`bob` 写 0，`lean` 能到 180 度，水平方向写实体的 `Rotation`，超过 128 块的分几块拼。照 `build_anomaly_spots.py` 的 `still`。`piece` 里的半透明方块（染色玻璃、冰）会画成不透明的，要透就用普通玻璃。
- **嵌进地里的外沿**：地面按占地里最常见的高度算，周围可能高出或低下去 2 到 3 格。最外两圈不写死，高低差大了才切一格、垫一格，照同一个脚本的 `scar`；立在外圈的东西往下写到最底一层，免得悬着。截图场景 `spot` 的 `<名字>_slope` 就是放在这样的坡上。
- 刷怪、搜刮箱照其他建筑的做法放 `apoc_raid:spawn_marker` 和容器，战利品标记用 `nbt_writer.loot_marks`。别的模块的方块没装时会变成空气，不能拿来当墙、当承重；测试服里没有它们，名字写错测不出来，要在脚本里用 `assert` 对着那个模块的 `blockstates` 查。
- 悬空的用 `tools/structures/anomaly_shards.py`：先照原样把一栋楼、一条街搭好（`Model`），再切成几块（`Shard`）斜着、倒着挂起来（`Turn`），或者整条弯过去（`Bend`），墙、窗、家具跟着走，看得出原来是一个东西。它自己会补上去的路（`join` 碎楼板、`lift` 倒悬柱、`ladder` 梯子），`check_ways` 从每根落地的柱子各算一遍走不走得到，跳和爬都按人的身体算；`check_round` 再算一遍不进时滞泡的。样子见 `build_anomaly_floating_tower.py`、`build_anomaly_still_street.py`。

会换位置的结构还要一个 `data/apoc_anomaly/apoc_ark/moving_structure/<名字>.json`。大的几座都写 `"one_of": "apoc_anomaly:structure"`，每次刷新只来其中一座：

| 落法 `footing` | 最宽 | 用在 |
| --- | --- | --- |
| `flat` 占平地 | 16 | 小屋 |
| `dug` 嵌进地里，`depth` 是地面以下几层 | 24 | 井、坑、异象点 |
| `floating` 悬空，`height` 离地多高 | 48 | 碎楼、街区 |

高度都不超过 48。三种最宽是按自然地形里找得到多大的平地定的，不要改大。

### 黑云怎么摆

稳定的黑云 `apoc_anomaly:black_cloud` 是半径 1.3 的球，标记要写出口 `exit_at`，不写就只是看的（日志里提一句，`PlaceGameTests` 会报错）。来回两头各放一个，出口互指。

- **出口放在另一朵的外面**：离它中心 2 格以上，那格要站得下人。放在里面也不会来回弹（刚送到的人要先走出去、再走进来才算），只是难看。
- `exit_turn` 是转多少度，不是朝哪边：进这头时朝北、从那头出来该朝东，写 90；该朝南，写 180。
- 出口跟着标记转方向，所以两头要在同一个结构里。中心的光取自出口那一格的亮度，那边亮着灯，这边看得出来。

不稳定的 `apoc_anomaly:torn_cloud` 不用出口。它不管落点安不安全，只保证有地面、站得下、不在锁着的房间里。

### 走不完的走廊怎么摆

标记放在走廊地上，线的前面。要写两样：

- `area`：从线开始往前的那一段走廊，左右到墙、上下到顶，深 3 格以上。**线就是它朝着标记的那一面**，从标记往它的方向就是“前”。
- `exit_at`：退回去以后标记该在的地方，也就是往回几段、看起来和标记这里一模一样的那个点，脚下的高度。退多远 = 标记到出口，三个方向都要是整格，可以带高度（一圈圈往下的走廊，退回上一层）。`exit_turn` 不用。

例：走廊往北走，每段 12 格，退两段，净宽 5、净高 4。标记和线之间隔一格：

```python
anomaly_marker(b, x, y, z, 'apoc_anomaly:endless_corridor', area=((-2, 0, -5), (2, 3, -2)), exit_at=(0, 0, 24))
```

`PlaceGameTests` 会查：缺 `area` 或 `exit`、标记站在 `area` 里、退的不是整格，都算错。画面上看不出来要靠结构：

1. **按“退多远”重复，不是每段都要一样**。退两段，两段里可以挂 101、102 两块门牌，下两段再来一遍；玩家靠这个发现不对。
2. **线的前后都要接着修**：线往前至少再修一段（网络慢的人会多冲几格才被退回来），退回去的地方往后也至少还有一段，不然一退就看见了入口。
3. **一眼看不到头**：每段放两道错开的半墙，或者拐弯，视线不超过一段。直通的走廊，退回前后远处的尽头大小不一样。
4. **不用按坐标随机转贴图的方块**：石头、深板岩、泥土、草方块、灰化土、菌丝、土径、沙子、红沙、混凝土粉末、下界岩、基岩、幽匿块、荷叶；花草会随机挪位置，也不行。混凝土、陶瓦、砖、磨制石头都可以。
5. 灯也按这个距离重复，不开窗：两处的光要一样。
6. 一圈圈往下的走廊，一圈就是一段，`exit_at` 写 `(0, 一圈降几格, 0)`。拐角挡住视线，所以线往前不用修满一圈，再过一个拐角就够（`corridor_hut` 修了二十多格）；退回去的那一圈和线所在的那一圈要逐块一样，再往上的第一圈可以不一样。

谁过线就退谁，连同看得见他的（32 格内、隔墙不算，一个看见一个地传下去）：跟着的同伴、追来的怪，还有已经扔过线、飞过线的东西。线这边地上的东西、尸体、箱子不动，再走到时会看见自己扔下的东西。回头走永远不退。

### 倒悬柱和时滞泡怎么摆

- **倒悬柱** `apoc_anomaly:inverted_column`：标记放在柱脚的地面，`radius` 1 到 2。`height` = 出口那层地面比柱脚高多少 + 1：人停在柱顶下面半格，正好比出口地面高半格，平着走就出去了。柱顶往上再留 2 格空，不然头顶着天花板到不了位。柱子里别放梯子和半路的平台。下去是蹲着慢慢沉，直接走出柱子就是真摔。东西和怪上去以后停在顶上，不会自己走开。
  - **从真的地面升上来的**（悬空的结构不知道自己离地多高）：标记放在**出口**那一层，加 `grounded: true`，`at=(0, 0, 0)`、`height=1`。柱顶还是标记的地面加 `height`，柱脚自己往下找：穿过树叶，停在第一格挡得住人的方块上，水面也算；下面什么都没有就从标记那里算起。标记正下方到结构的底必须全是空的，不然会停在自己的方块上，`PlaceGameTests` 会查。`anomaly_shards.Air.column(x, z, 出口的 y)` 不写柱脚就是这种。
  - 柱子高不影响用法：五十格高的升到顶约七秒，粒子有上限，远处看是一条淡的。要离结构的墙一格以上，里外都看得清。
  - 一座悬空的结构至少放三根落地的，分在不同的边上，每根单独都到得了主要的地方：总有一根会落在山坡、水面或者树里。蹲着往下沉时，路过的每一层都出得去。柱脚在水里的照样用，游进去就被带上去；柱子穿过树冠的，人升到树叶底下会被挡住，要自己把头顶的树叶打掉。
- **时滞泡** `apoc_anomaly:slow_bubble`：位置是球心，不是地面，标记里用 `at` 抬高。`radius` 3 到 6，球心离地 2 格左右，地上才走得进去。同伴会绕开它，所以不要把唯一的路堵在泡里。停在半空的东西用 `piece`，`turn=0`、`bob=0` 就完全不动；有色玻璃在碎块里看着是实心的。

脚本自己要检查的（用 `assert`）：从外面走得到主要的地方，每次上下不超过一格（靠倒悬柱、传送门的地方除外，要写明）；每个遗物标记拿得到；异象标记的范围没有整个埋在墙里；没有哪条必经之路只能硬闯会死人的异象。

## 五、做到什么算完

- [ ] `./gradlew :apoc-anomaly:test :apoc-anomaly:runGameTestServer` 全过。素材检查（`AnomalyAssetsTest`）和建筑检查（`PlaceGameTests`）会自动查到新加的东西：缺模型、缺名字、缺字幕、标记写错字段、结构太大都会失败。
- [ ] 每种异象至少测：什么会触发它、什么不会（旁观者、尸体）、对人和对怪各做了什么、触发完能不能安全通过、恢复以后又起作用。每件遗物至少测它的利和它的弊，以及不在身上时都没有。
- [ ] 每种在 `client/gametest/` 加一组截图场景，登记进 `AnomalyScenes.GROUPS`：白天、夜里、触发时、放空时，遗物再加拿在手里和物品栏里。跑 `./gradlew :apoc-anomaly:runClient -PanomalyScenes=<组名>`，**自己看过图**。结构用 `AnomalyScenes.place` 放进院子拍；会换位置的再用 `:apoc-ark:runClient -ParkScenes=moving -ParkMoving=apoc_anomaly:<名字>`（把本 mod 的 jar 放进 `apoc-ark/run/mods`）在真实地形里拍。
- [ ] 策划案本 mod 那一章的“实际做法”更新了：和原计划不同的写清楚。

测试的几条经验：

- 测试房间 `gametest/field`（17×7×17，石头地面）的地面在相对高度 1，站在上面是 2。
- 新加的假玩家有出生保护，用 `TestPlayers` 放，它会去掉。
- 会动的异象在哪取决于测试开始时的游戏时间：要它待在一处就给一个点的路线，写完多跑几遍。
- 截图里改了白天黑夜，客户端最多一秒后才知道，等不到一秒的场景要在前一个场景里改。
- 要“附近没人”的测试单独一个批次，开头调 `TestPlayers.leaveAll(server)`。
- 触发时长、恢复时长从 `one.kind()` 读，不要照抄数字，不然改数据就红。
