# tools/art：代码绘制的美术管线

策划案“美术与氛围”（已决第 7、32 条）：贴图、方块模型、界面精灵都由代码画，产物提交入库，正常构建（`./gradlew build`）不跑这些脚本。照 Logos 附属 `tools/` 的做法：Python + Pillow，一类素材一个模块，同一份代码每次写出同样的字节。

依赖用 [uv](https://docs.astral.sh/uv/) 管（`pyproject.toml`、`uv.lock`），第一次运行时自动建 `.venv`。命令都在仓库根目录跑；只有 `python -m apoc_art.…` 的（`kits`、`belongs`、`shader_maps`）在 `tools/art` 里跑，见 [KIT.md](KIT.md)。别处的 Python 工具缺 numpy、Pillow 时借这个环境：`uv run --project tools/art python -X utf8 tools/city/city.py measure …`。

## 现在有什么（#83）

| 模块 | 画什么 |
| --- | --- |
| `palette.py` | 全部色阶：感染体肤色、术式核与裂纹、血 → 灰、魔导城市（凝灰岩、铜、铜绿、紫水晶、方解石、铁、木）、旧职业服装、发色；HUD 的三套状态色 |
| `px.py`、`blocks.py` | 像素画工具：画布、描边、可复现的噪声；木板、金属、倒角、铆钉、风化 |
| `skin.py`、`infected.py` | apoc-mobs 感染体的 64×64 皮肤和共用发光层，按 `InfectedModel` 的贴图布局逐面画 |
| `drowned_kinds.py`、`drowned_sheet.py` | apoc-mobs 水里的五种感染体（沉者、泅者、浮胀者、引灯者、拖锚者），沉者和泅者按水域换的三种样子，画法同 `strains.py`；给负责人看的样张 |
| `great_kinds.py` | apoc-mobs 不是人形的感染体：灰鳐（抓着别的感染体飞）和巨躯，整个模型连形状写成 `GreatModels.java`，有名字的部件给游戏动 |
| `crow.py` | apoc-mobs 的乌鸦：`CrowModel` 的贴图（每单位两像素），同一张上还有鸦群远看用的 `CrowFar`；颜色是压暗的蓝灰，亮处只在背、头顶、嘴脊和翅膀的羽边 |
| `loot.py`、`containers.py`、`pod.py` | apoc-raid 搜刮容器的各种外观、apoc-ark 降落舱：方块模型 JSON 和贴图 |
| `partmodel.py`、`ferry.py`、`supply.py`、`supply_pod.py` | 实体模型：任意角度的斜板和杆件拼成原版 ModelPart，几何和贴图写在一起；apoc-ark 的渡舟（#222）、apoc-raid 的空投箱和补给舱 |
| `cabin_boat.py` | apoc-ark 的带舱室的船：船体、驾驶舱外面、舱里各一个模型，会动、会亮、可有可无的（舵轮、雷达、桨、门、机舱盖、灯……）各是一个，画在它在船上的位置；修好的和码头边那条坏的用同一批模型，换贴图。单独画：在 `tools/art` 里 `uv run python -X utf8 -m apoc_art.cabin_boat [部件…]` |
| `blockmodel.py` | 方块模型：一组长方体，每一面各画各的像素，自动排进一张贴图、写好 UV；能做自发光、动画、半透明、转 22.5° 的部件，也能把几块拼成一组、整组转任意角度（组合模型），伸出一格的部件不会被游戏的角落阴影算黑 |
| `deploy.py` | apoc-instance 的部署点：柱子没激活和激活了的两个模型，和方舟撤离信标是一家的材质 |
| `arkkit.py` | apoc-ark 的泊位台、仓库柜、送货机，和这一家的材质（铆钉铜、白铜框、藏青漆带、黄铜、魔力光） |
| `kits/`、`solid.py`、`surface.py`、`materials.py`、`marks.py` | apoc-facility 的建筑方块全在这里画，一个文件一类，说明见 [KIT.md](KIT.md)；不走 `export`，单独跑。画成什么样算好见[场景美术规范](../../docs/scene-content.md) |
| `belongs.py` | 查一个颜色、一张画完的方块贴图合不合这套灰绿的样子；规范里的色板也是它画的。用法见 [KIT.md](KIT.md) 的“颜色” |
| `facility.py`、`live_wire.py`、`crossing_lamp.py` | apoc-facility 的钥匙、门禁卡、港口证件、地上的血迹；铁丝网通电时那两根发亮的线；道口信号机响的时候亮着的灯 |
| `pad.py`、`emplacements.py`、`surgery.py`、`bench.py` | apoc-raid 的呼叫台、apoc-facility 的重机枪和其他架设武器、高杆灯、apoc-medical 的手术床和折叠手术床、apoc-guns 的复装台 |
| `rounds.py`、`mags.py` | apoc-guns 的子弹和弹匣：复装台界面里的剖面、拉杆，特种弹的记号；弹匣的图标 |
| `icons.py`、`trade.py` | apoc-medical 医疗物品、apoc-trade 界面图标（16×16）的样张；`icons.py` 里还有画图标的共用件：把十六行字母变成图、描边、连物品模型一起写 |
| `merchants.py` | apoc-trade 九个商人的 64×64 玩家皮肤（宽手臂，带外层，#186） |
| `senryou.py`、`senryou_layout.py` | apoc-trade 的千两屋：黄色轻型货车（货箱一侧打开成屋台，一个方块分成 3×5×7 格，每格一个模型），和摊子上的招财猫、暖帘、红灯笼、魔晶提灯；`senryou_layout.py` 记着哪些格子留给这些摆设，结构脚本 `tools/structures/build_senryou_ya.py` 也读它 |
| `medical.py`、`drugs.py` | apoc-medical 的物品图标，选定的 A 制式（已决第 34 条）：`medical.py` 画外伤包扎、夹板和手术器材，`drugs.py` 画内服药、辐射药剂、抗感染药和扫描仪 |
| `limbs.py` | apoc-medical 的断肢：烙铁的图标，残端上缠的绷带（浸透的和烧过的），血崩和断肢痛的记号；机械手臂和机械腿的图标，装在身上的贴图（形状在 `client/MechanicalLimbs`，两边写着同一张表） |
| `suit.py` | apoc-medical 的防化服：四件的图标，穿在身上的两张贴图 |
| `goods.py` | apoc-raid 的物品图标：24 样军用物资，四样造弹药的（军用火药、雷酸汞、白磷、钨芯），灰晶、撤离钥匙、情报笔记、信号弹 |
| `medical_loot.py` | apoc-raid 的生物和医疗战利品：21 个物品图标，三件能摆能把玩的（始祖毒株三联安瓿箱、人工心脏、体外膜肺机）的图标和方块模型 |
| `anomaly.py` | apoc-anomaly 的螺栓图标和一张白像素；遗物不画贴图，是客户端现算的几何体（`client/Solids.java`、`RelicLooks.java`） |
| `optics.py`、`optics_sheet.py` | apoc-optics 夜里的装备：九件的图标，戴在头上、拿在手里的模型；给负责人看的样张 |
| `weapons.py`、`weapon_models.py` | apoc-gear 的 18 把近战武器和 11 个配色变体。前者画 16×16 图标、定握姿和换色顺序，后者用 `Solid` 画刀刃截面、握把和材质。刃口朝西，沿 Y 轴从手柄画到刀尖 |
| `hud.py` | apoc-medical 身体状态 HUD 的 GUI 精灵：部位遮罩、明暗层、轮廓、伤势记号、九宫格底板、进度条 |
| `blockfig.py` | HUD 小人：原版玩家模型正面的方块人，镜像（玩家左臂在画面左边），细线描边（#131 样张 A）；两套状态色的记录 |
| `ui.py` | apoc-ui 的三套界面皮肤（#133）：每套 27 张 GUI 精灵和一份样式 json |
| `iso.py`、`models.py` | 预览用的软件渲染：按游戏的模型几何和贴图布局，把皮肤画到模型上、把方块模型按 JSON 画出来 |
| `sheet.py` | 样张：总览和每样一张放大版 |
| `pack.py` | 预览资源包：把 A/B/C 三版样张盖在各 mod 自己的资源路径上，像整合包资源包那样覆盖 |
| `export.py` | 第二阶段：把选定的美术写进各 mod 的 `src/main/resources/assets/`；哪个生成器画哪个 mod 见 `SOURCES` |
| `ingame.py` | 把游戏内截图拼成 A/B/C 并排的对照图 |
| `scenes/` | 只在开发环境用的截图工程（独立的 Gradle 构建，不在 `settings.gradle` 里，不进任何 jar） |

## 出样张

```
uv run --project tools/art apoc-art samples
```

写到 `docs/art/samples/`：`overview.png`（总览）、每样一张放大版、`textures/` 下的原始贴图（游戏里实际用的分辨率）。提交的样张是 #84 时的快照，之后量产时对生成器的修正（比如搜刮箱顶上箭头的朝向）不回写样张。

## 写进各 mod（第二阶段）

```
uv run --project tools/art apoc-art export            # 全部
uv run --project tools/art apoc-art export medical    # 只写一个 mod
```

各生成器模块里的 `export(root)` 只写它自己负责的文件，覆盖原来的占位图；跑两次结果一样。现在接上的：

| mod | 写哪些文件 | 生成器 |
| --- | --- | --- |
| apoc-ark | 降落舱 B 白铜舱体：`models/block/landing_pod_lower.json`、`landing_pod_upper.json`、`textures/block/landing_pod/`、物品图标 `drop_pod`、`landing_pod` 和方舟信标 `ark_beacon`（贴图和物品模型）；底座 A 降落口：`landing_pod_base` 的模型和三张贴图（#89） | `pod.py` |
| apoc-ark | 渡舟：`textures/entity/ferry.png`、`ferry_glow.png`（发光层），和生成的 Java `client/ferry/FerryModel.java`（#222） | `ferry.py` |
| apoc-ark | 泊位台、仓库柜、送货机：`models/block/`、`textures/block/` 的 `ferry_desk`、`warehouse_cabinet`、`delivery_machine`，泊位台和送货机的物品模型（#222、#184） | `arkkit.py` |
| apoc-ark | 带舱室的船：`models/block/cabin_boat/<部件>.json`、`textures/block/cabin_boat/<部件>.png`（`apoc_fx:kit` 的面，坐标是船自己的：x 往左舷、z 往船头、y 0 是水面，单位是十六分之一格）；坏的那条是 `<部件>_wreck`，只换贴图。游戏里由 `client/boat/BoatRenderer` 画，挡人的盒子在 `boat/BoatShape`，改了船形两边都要改；坏的那条和它多出来的 `hole`、`engine`、`growth` 还没有代码读 | `cabin_boat.py` |
| apoc-facility | 建筑方块不走 `export`：在 `tools/art` 里跑 `uv run python -X utf8 -m apoc_art.kits <类>`，见 [KIT.md](KIT.md) | `kits/` |
| apoc-facility | 两把钥匙、七张门禁卡、三张港口证件、血迹的图标和贴图 | `facility.py` |
| apoc-facility | 重机枪：`models/block/heavy_machine_gun_<mount、gun、gun_broken>.json`、同名贴图、物品模型、方块状态。枪身绕 (8, 19.6, 8) 转，改了它要一起改 `MachineGun.PIVOT`、`BARREL` 和 `MachineGunRenderer.SIGHTS`；枪身 `gun` 不能用任意角度的组（方块实体直接画它） | `emplacements.py` |
| apoc-facility | 高杆灯：`models/block/` 的 `mast_head_<on、off、broken>`、`mast_pole`、`mast_pole_base`（最底下一节），同名贴图，物品模型，方块状态 | `emplacements.py` |
| apoc-guns | 复装台三档（`wooden`、`steel`、`arcane`）：`models/block/<档>_reloading_bench.json` 是台子，`…_lever.json` 是拉杆（竖直建模，绕 (2.75, 15.25, 7.5) 沿 x 轴转：平时 14°，拉到底 −81°），同名贴图，物品模型（带杆），方块状态（只按 `facing`，正面朝它） | `bench.py` |
| apoc-guns | `textures/gui/sprites/`：子弹剖面 `cutaway/<形状>/<层>.png`（120×36；先画 `dark`，再依次叠 `case`、`primer`、`powder`、`bullet`，特种弹最后一层换成 `bullet_<弹种>`），形状有 `rifle`、`pistol`、`shell`、`grenade`、`rocket`；拉杆 `reloading/lever_<up、half、down>.png`（34×74）；特种弹的记号 `round/<弹种>.png`（7×9） | `rounds.py` |
| apoc-guns | 弹匣的图标：六种形状 × 三档大小，`textures/item/magazine/<形状>_<大小>_<层>.png`（`body`、`band`、`half`、`full` 四层，`band` 是灰的，游戏按口径上色），`models/item/magazine/` 54 个模型，`models/item/magazine.json` 按 `apoc_guns:shape`、`size`、`fill` 挑 | `mags.py` |
| apoc-gear | 近战武器图标 `textures/item/<名字>.png`、`models/item/weapon/` 里的立体模型、`textures/item/weapon/` 的贴图和材质图。物品通过 `neoforge:separate_transforms` 区分背包与手持、掉落、展示。改灯管或刀刃曲线要一并核对 `client/BladeGlow`。用 `-PgearScenes=weapons` 拍全套，`-PgearScenes=weapon_lights` 只拍灯光和命中 | `weapons.py`、`weapon_models.py` |
| apoc-instance | 部署点：`models/block/deploy_point.json`、`deploy_point_on.json` 和同名贴图、方块状态（正面朝 `facing`，`lit` 是激活了） | `deploy.py` |
| apoc-medical | `textures/item/` 下 10 种医疗物品图标 | `medical.py` |
| apoc-medical | 感冒药、肠胃药、碘片、抗辐射药、输液袋、抗生素、消毒剂、健康扫描仪、抑制剂、净化核心、抗感染护符：`textures/item/` 的图标和 `models/item/` | `drugs.py` |
| apoc-medical | 防化服四件：`textures/item/hazmat_*.png`、物品模型，穿在身上的 `textures/models/armor/hazmat_layer_1.png`、`hazmat_layer_2.png` | `suit.py` |
| apoc-medical | 身体状态 HUD 的精灵 `textures/gui/sprites/hud/`：方块人小人 34×66 的七个部位遮罩、明暗层、轮廓（#131），伤势记号，底板，进度条（#90）。记号落点 `hud/body.json` 由 medical 按小人排，不在这里写 | `hud.py`、`blockfig.py` |
| apoc-mobs | 感染体普通款 A 素净：`textures/entity/infected/` 的 `shambler`、`runner`，各自的 `_glow`、`_glow_flash`；精英蚀深（样张 C，已决第 40 条）：`shambler_elite`、`runner_elite` 和各自的 `_glow`、`_glow_flash`，肩上结晶在 48,0–64,6（外层 `_outer` 还是 mobs 的全透明占位，#88）；断面的结晶 `cut`，各种感染体共用；特殊感染体的身体，和长在身上的东西（`_growth`，连形状写成 `Growths.java`） | `infected.py`、`strains.py` |
| apoc-mobs | 水里的感染体：`textures/entity/infected/` 的 `sunken`、`finned`、`floater`、`lurer`、`hauler`，`sunken_`、`finned_` 加 `frozen`、`barnacled`、`weeded`，各有身体、`_glow`、`_glow_flash`、`_growth`、`_growth_glow`（五种另有全透明的 `_outer`）。沉者、泅者和它们的三种样子已经在游戏里；另外三种还没有代码读。形状由 `grown()` 交给 `strains.java` 写进 `Growths.java`。另有藻尸“缠住”的效果图标 `textures/mob_effect/tangled.png` | `drowned_kinds.py` |
| apoc-mobs | 首领的皮肤：`textures/entity/boss/<名字>.png`，玩家皮肤的排法（宽手臂，外层留空），名字是首领档次 `apoc_mobs:<名字>` 的；现在有绮良 `kirara`（黑运动服、袖子和裤腿三道白杠、黑手套、黑白运动鞋） | `boss.py` |
| apoc-optics | 手电、头灯、枪灯、五种夜视仪、热成像仪：图标 `textures/item/<名字>.png`（手电、头灯、枪灯亮着时另一张 `_on`）；枪灯只有图标，别的还有模型 `models/item/gear/<名字>.json`（关：掀起、没亮）、`<名字>_on.json`（开：放下、亮着），两个共用 `textures/item/gear/<名字>.png`；物品模型 `models/item/<名字>.json`、`<名字>_on.json` 用 `neoforge:separate_transforms`，头上（手电是手里）换成模型，别处都是图标，开没开看物品属性 `apoc_optics:on`（0、1） | `optics.py` |
| apoc-raid | 32 种物品的图标和物品模型：24 样军用物资（名单在策划案“M2.4 实际做法：战利品按价值”）、军用火药、雷酸汞、白磷、钨芯、灰晶、撤离钥匙、情报笔记、信号弹 | `goods.py` |
| apoc-raid | 生物和医疗战利品：21 种物品的图标和物品模型（名单在策划案“实际做法：生物和医疗战利品”）；三件收藏品的 `models/block/collectible/<名字>.json`、`<名字>_active.json`（把玩时的样子：箱盖打开、转子发光、屏幕亮起）、`textures/block/collectible/`、方块状态、拿在手里的模型 | `medical_loot.py`，由 `raid_loot_export.py` 一起导出 |
| apoc-raid | 巢穴：脉络六张画和各自发光的一层 `textures/block/nest_veins/`、每张转四个方向的 `models/block/nest_veins/`、方块状态；门被卡住时盖在门上的 `textures/door_jam/nest_veins.png`；核心的颜色表 `textures/entity/nest_core.png`（形状由游戏自己算，`client/nest/CoreShape`）。两套颜色 `LOOKS`，用哪套看 `LOOK` | `nest.py` |
| apoc-raid | 野外巢穴的方块：血肉墙、血肉地、骨质支架、薄膜、发光腺体（亮和灭），贴图、模型、方块状态 `textures/block/nest_*`、`models/block/nest_*`；颜色跟着上一行的 `LOOK` | `nest_kit.py` |
| apoc-raid | 搜刮容器 `crate` 外观 A 铜箍木箱：`models/block/container/crate.json`、`textures/block/loot_container/` | `loot.py` |
| apoc-raid | 其余 11 种外观（#86，尺寸见 #83）：`models/block/container/<外观>.json`、`textures/block/container/<外观>/`；大型容器四格各一个模型 `container/large_crate_0`–`3`，贴图 `textures/block/container/large_crate/` | `containers.py` |
| apoc-medical | 手术床和折叠手术床，都是两格长：`models/block/<床>_foot.json`、`<床>_head.json`、`textures/block/<床>.png`、`blockstates/<床>.json`（`facing` 是从床尾到床头的方向，`part` 是 `foot`、`head`，同原版的床）、物品模型；`<床>` 是 `surgery_bed`、`folding_surgery_bed` | `surgery.py` |
| apoc-raid | 呼叫台：`models/block/pickup_beacon.json`、`textures/block/pickup_beacon.png`，会动的两张 `pickup_beacon_light.png`（灯）、`pickup_beacon_beam.png`（一格高的光柱），不带光柱的物品模型（#185） | `pad.py` |
| apoc-raid | 空投箱和降落伞：`textures/entity/supply_crate.png` 和生成的 Java `client/supply/SupplyCrateModel.java`；幸存者信号弹的图标 `survivor_flare` | `supply.py` |
| apoc-raid | 方舟补给舱：`textures/entity/supply_pod.png` 和生成的 Java `client/supply/SupplyPodModel.java`（色带画成灰的，游戏里按档位染色）；三档支援信号弹的图标 `supply_flare_*` | `supply_pod.py` |
| apoc-trade | 交易点界面的图标物品 C 票据：`textures/item/icon_<名字>.png` 共 10 张（#91），另有委托目标用的 `inspect`、`mark` 两张 | `trade.py` |
| apoc-trade | 九个商人的皮肤：`textures/entity/merchant/` 的 `military`、`outfitter`、`sundries`、`mechanic`、`mages`、`clinic`、`scavengers`、`farm`、`smith`（#186） | `merchants.py` |
| apoc-trade | 千两屋：货车 `models/block/senryou_truck/part_<格>.json`（后门打开时样子不同的格子另有 `part_<格>_open.json`，没有东西的格子用 `empty`）、`textures/block/senryou_truck.png`、方块状态（按 `facing`、`open`、`part`）；招财猫 `maneki_neko`（`low` 的模型低半格，坐在半格高的柜台上）、暖帘 `noren_<sen、ryo、ya>`、红灯笼 `chochin`、魔晶提灯 `crystal_lantern` 的模型、贴图和方块状态。改了货车占哪些格子，要重跑 `tools/structures/build_senryou_ya.py` | `senryou.py` |
| apoc-ui | 三套皮肤 `copper`（A 方舟铜铆，默认）、`ledger`（B 病历卡）、`arcane`（C 魔导终端）：`textures/gui/sprites/skin/<皮肤>/` 各 27 张精灵图和 mcmeta，样式 json `apoc_ui/skin/<皮肤>.json`（#133） | `ui.py` |

夜里的装备的样张（图标、戴在头上的样子）：

```
uv run --project tools/art apoc-art optics-sheet <目录>
```

水里的感染体的样张（夜里、正反面、各自的动作、按水域换的样子）：

```
uv run --project tools/art apoc-art drowned-sheet <文件.jpg>
```

要 mod 先改代码的（新方块、模型部件、精灵、图标物品），等那边的代码合进 main 再接（见 #83 的排期）。按模块分 PR，分支 `art/<模块>-<内容>`。

## 游戏内截图

截图工程是一个开发用的客户端 mod：建一个超平坦世界，搭一小块凝灰岩、铜、方解石、紫水晶的城区布景，依次选中 A、B、C 三个预览资源包，每个包拍一组场景（感染体白天近景和夜里、搜刮箱、降落舱、HUD 与快捷栏、货架界面），存成 `run/screenshots/apoc-art-<版本>-<场景>.png`，然后退出。被拍的是真的 mod（jar 放在 `run/mods`），换上的是预览资源包；交易图标和 HUD 例外：apoc-trade 的界面现在用原版物品，apoc-medical 的 HUD 还没用精灵，所以这两样由截图工程按它们的布局画出来。

1. 构建要拍的 mod（从带着这些内容的分支）：apoc-mobs、apoc-raid（main），apoc-ark（降落舱所在分支），apoc-medical（药品所在分支，不要带 HUD 的分支，免得两套 HUD 叠在一起）。
2. 布置运行目录（mod、三个预览资源包、客户端选项；会清掉旧截图）：
   ```
   uv run --project tools/art apoc-art scenes <jar> <jar> ...
   ```
3. 拍（会在桌面弹出客户端窗口，拍完自己退出，几分钟）：
   ```
   ./gradlew -p tools/art/scenes runClient
   ```
4. 拼对照图，写到 `docs/art/samples/ingame/`：
   ```
   uv run --project tools/art apoc-art ingame
   ```

### 拍 mod 自带的美术，加光影

第二阶段的美术已经在 mod 的 jar 里，不用预览资源包：

```
uv run --project tools/art apoc-art scenes --no-packs <jar> ...
./gradlew -p tools/art/scenes runClient -PartScenes=medical_wall,medical_inventory -PartPacks= -PartTag=vanilla
```

- `-PartScenes`：要拍的场景，逗号分开，默认全部。场景名见 `Scenes.java`。
- `-PartPacks`：选哪几个预览资源包，默认 `A,B,C`；留空就只拍一遍，用 jar 自带的美术。
- `-PartTag`：没有资源包时，这一遍的名字，截图存成 `apoc-art-<名字>-<场景>.png`。

在 Iris 光影下拍：`scenes` 加 `--seed <目录>`，把目录里的 `mods/`（Sodium、Iris）、`shaderpacks/`、`config/`（`iris.properties` 选光影包）复制进运行目录，和 apoc-fx 的 `-PfxSeed` 用的是同一种目录。下次不带 `--seed` 运行时会清掉这些。这些第三方文件放在仓库外面，不提交。
