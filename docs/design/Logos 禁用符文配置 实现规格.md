# Logos 按词禁用（disabledRunes）实现规格

适用于 port/1.21.1 @ e5384a15（Logos 0.7.9，NeoForge 21.1.267），下文行号均以该提交为准。`Interp` 在 `runtime/` 包；`Unlocks`、`Compiler`、`Spell`、`Rune` 在 `lang/` 包。`Recite.java`、`IssSpells.java` 在同级仓库 `MinecraftLogosMod/logos-irons` 里。

> 状态（2026-12-08）：作者已按本规格在 port/1.21.1 实现并提交（`63b4dd66`），另加了 `[limits] disabledDimensions`（列出的维度不能被 in-dimension 指向，闪现也进不去），没有采纳第 27 行的 `crossDimensionSpells`。下文行号仍以 e5384a15 为准，实际行为以提交为准。

本规格经过两轮对抗审查（一轮找绕过路径，一轮查配置、运维与界面），审查意见已并入正文，主要改动见文末“审查后的修改”。

## 结论

1. **做成配置项，而且只做配置项。** 在 `config/logos-common.toml` 的 `[unlocks]` 段新增 `disabledRunes`（字符串列表），紧挨 `runeUnlocks`。服务端是唯一权威：名单只在有服务器时读取，搭现有的 `RuneKnowledge` 附件同步给客户端（`LogosMod.java:840-842`），客户端从不读本地文件。附件的线格式因此改变，`Net.java:16` 的网络版本号要从 "1" 升到 "2"。
2. **编译器不因名单报错**，只让 `Spell` 多带一个 `words`，即运行时会用到的全部词。拦截分四层：
   - 写入：与 locked-rune 检查在同一处，即 `RuneKnowledge.mayWrite`；
   - 学习：`learn` 和 `RuneBookItem.Kind.pool`；
   - 施放前：各入口，在扣费之前；`Casting.launch` 在调用 `run` 之前检查，被拒时不焚页；
   - 执行：`Casting.run` 和 `HostedSpells.carry` 兜底，按魔力来源退还；`SpellInstance.step` 和 `spend` 作为闸门；`Interp.eval` 对每个符文节点再查一次；热重载时扫描正在运行的实例。
3. **为什么不在编译期拒绝。** 现有的 locked-rune 检查本来就不在编译器里，而在 `RuneKnowledge.java:114-120`（调用 `Unlocks.beyond`）和客户端的 `SpellEditor.java:238-240`。如果让 `Compiler` 抛错，会出现以下问题：
   - `SpellBag` 会静默丢弃编译失败的页（`SpellBag.java:70-71`），而 `SelectSpellPayload` 按 `SpellBag.entries` 的序号选页（`SelectSpellPayload.java:39-42`）。两端名单一旦不一致（比如同步还没到），轮盘就会选错页。
   - `SpellCache` 只以源码字符串为键，编译失败也会缓存；单人游戏两端共用同一个 `Casting.CACHE`（`Casting.java:28`）。因此编译结果不能依赖“在哪一侧编译”。
   - 页面提示只剩笼统的 `logos.page.broken`（`SpellPageItem.java:124-126`）。模板按钮直接调用 `Compiler.compile`，没有 try（`SpellEditor.java:337`），载入 nether-step 会直接抛异常。
   - 依然管不到已经取出的 `Spell`，例如蓄力中的 `Charge` 和正在运行的实例。
4. **放 COMMON，不新建 SERVER spec。** 两种 spec 在热重载后都要靠 `RuneKnowledge` 附件同步（21.1 的 SERVER 配置只在登录时同步一次，`ConfigSync.java:25-42`），所以同步方式不构成区别。真正的取舍是：
   - COMMON：与 `runeUnlocks` 同在一段，只有一个文件。缺点是不能按世界覆盖；连接服务器时，客户端配置界面里照样能改这一项，改了却没有效果；文件里还混着标 `Client:` 的 `[fx]` 偏好（`LogosConfig.java:273-306`），整合包用 overrides 下发整份文件时会一起覆盖。
   - SERVER：21.1 默认读 `config/logos-server.toml`，存档 `serverconfig/` 下有同名文件时按世界覆盖；联网时配置界面会自动置灰。缺点是 `[unlocks]` 要拆到两个文件里。
   - 如果更看重按世界覆盖，可以改用 SERVER：同一套附件同步原样可用，只需在 `ModConfigEvent.Loading`（`ServerAboutToStart` 时触发）刷新快照，在 `Unloading`（停服时触发）清空。

   **也不做数据包 tag。** 符文不是注册表（`Runes.java:34` 是一个静态 `LinkedHashMap`），没有 tag 可用；整合包要把数据包装进每个世界，还得另装模组。

## 配置项（toml 示例）

```java
// LogosConfig.java：插在 RUNE_UNLOCKS（:313-317）之后、BUILDER.pop()（:319-320）之前
public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_RUNES = BUILDER
        .comment("Server: words no one on this server may learn, write or cast, in any game mode and at any permission level.",
                "A rune by its word (time-skip) or its key (rune:time-skip); also element:void, motion:arc, or another mod's whole word such as iss:fireball.",
                "A bare word is always a rune (write element:lightning for the element). Quote every entry. No wildcards; level keys such as iss:fireball@3 do not work here.",
                "Pages and emitters that use one are kept as they are, but cannot be written or cast; a refused cast costs nothing. What players learned is kept.",
                "Unknown entries are kept and logged at server start; the list in effect is logged at every start and reload.")
        .translation("logos.configuration.disabledRunes")
        .defineListAllowEmpty("disabledRunes", List.of(), () -> "", o -> o instanceof String);
```

```toml
[unlocks]
	runeUnlocks = true
	#Server: words no one on this server may learn, write or cast, in any game mode and at any permission level.
	#A rune by its word (time-skip) or its key (rune:time-skip); also element:void, motion:arc, or another mod's whole word such as iss:fireball.
	#A bare word is always a rune (write element:lightning for the element). Quote every entry. No wildcards; level keys such as iss:fireball@3 do not work here.
	#Pages and emitters that use one are kept as they are, but cannot be written or cast; a refused cast costs nothing. What players learned is kept.
	#Unknown entries are kept and logged at server start; the list in effect is logged at every start and reload.
	disabledRunes = []
```

- **元素格式。** 每个元素是一个 Unlocks 键：`rune:<词>`、`element:<元素>`、`motion:<运动>`，或者其他模组用 `Unlocks.lock` 登记的前缀下的整词键，例如 logos-irons 的 `iss:<法术>`（`Recite.java:33,37,100-108`；`IssSpells.java:80-82` 的 `WordList.key` 返回 `"iss:" + word`）。要禁掉整个附属模组，写它的符文，例如 `rune:recite`。
- **等级键不能用来禁用。** `iss:<法术>@<等级>` 是学习门槛，不是用法：`:level` 用默认值时 `Recite.keys` 返回空表，写成表达式时只记最高级（`Recite.java:92-97`），运行时却按算出的等级施放（`:113`）。所以禁用 `iss:fireball@3` 拦不住 `(recite :spell fireball :level (+ 1 2))`，`@1` 永远禁不住。`validate()` 遇到含 `@` 的条目要打 WARN，提示只能禁整个法术。
- **规范化。** 先 `Normalizer.normalize(s, NFKC)`（把中文输入法打出的全角冒号“：”转成 `:`），再 `strip()`、`toLowerCase(Locale.ROOT)`，空串忽略。不含冒号的裸词补成 `rune:`。`lightning` 既是符文（`BlockEffectRunes.java:291`）又是元素，裸写指符文。
- **不支持通配符。** `rune:`、`element:`、`motion:` 键都在 `Unlocks.all()` 里，`/logos unlock` 的补全就来自它；附属前缀的键按设计不在 `all()` 里（`Unlocks.java:48-52`），要靠 `validate()` 另行核对。
- **校验器只检查“是字符串”。** NeoForge 的列表 `correct()` 会删掉不合格的元素，删空了就退回默认值（`ModConfigSpec.java:614-629`）；之后 FML 会备份原文件并回写（`ConfigTracker.loadConfig` 的日志为 `... is not correct. Correcting`，接着调用 `backUpConfig`）。如果校验器要求条目“必须存在”，没装的附属模组的条目就会被永久删除，规则悄悄失效。
- **未知条目保留，只打 WARN，不抛异常。** `validate()` 在开服和每次重载后运行：
  - 不认识的 `rune:`/`element:`/`motion:` 键打 WARN，附上拼写建议（照 `Compiler.java:714-732` 的 `suggest()` 按编辑距离给出），并提示“符文请写 rune:<词>”；
  - 附属前缀下的键用已知词表核对：遍历带 pick 词表的符文，把 `WordList.words()` 映射成键，或者给 `Unlocks.lock` 加一个可选的已知键提供者；不在表里就 WARN。`Unlocks.lockable` 只查前缀（`Unlocks.java:87-92`），不核对的话 `iss:fireblal` 这种拼写错误会静默失效；
  - 含 `@` 的键打 WARN（见上）。
- **每次都打印生效名单。** 开服（`ServerStartedEvent`）和每次重载之后，不管有没有发现问题，都用 INFO 打一行“生效的 disabledRunes: [...]”。重载后有键被移除，就打 WARN 并列出这些键；从非空变成空，就打 ERROR，并给在线 OP 发一条聊天提示。
- **TOML 写错时名单会被静默清空（fail-open）。** FML 解析失败时会备份、删除整份 `logos-common.toml`，再从 `defaultconfigs/` 或 spec 默认值重建，然后照常发 Reloading；值写成字符串而不是数组（`disabledRunes = "time-skip"`）时，`correct()` 也会把它换成 `[]`（`ModConfigSpec.java:617-619`）。上面那两条日志就是为此准备的。整合包要同时放 `config/` 和 `defaultconfigs/`（见“整合包用法”），FML 重建时会从 `defaultconfigs/` 复制，名单就保住了。如果作者要求解析失败时保持封闭，可以改由 Logos 自己读一个独立的名单文件、失败就保留旧名单，代价是失去 NeoForge 的配置界面。
- **同时修改两处说明。** `runeUnlocks` 的注释（`:314-315`）和三种语言文件第 102 行 `logos.configuration.runeUnlocks.tooltip` 里都写着“pages found or given always cast and copy”，要在后面补上“disabledRunes 列出的除外”。`RuneKnowledge` 的类注释（`:26-31`）也一样。`CONTRIBUTING.md:274` 的“只限制「写」，不限制施放和拓印”约定也要改，并在“符文解锁”和附属包两节写明名单的含义。

## 语义

- **所有施法者都受约束，没有任何豁免。** 包括生存、创造、冒险模式的玩家；任何权限等级（OP 用 `/logos cast` 也算）；FakePlayer（发射器的 Shadow）；魔力生命体；TLM 女仆；经 `castAs` 施法的任意生物；寄托法术。普通使魔、末影龙使魔、巨像和召唤来的女仆不施放 Logos 术式（这些类里 grep `Casting`/`SpellPages`/`SpellInstance` 没有结果）；KeptFamiliar 中的魔力生命体会施放（`ManaLifeform.java:81,597,616`），由校验点第 18 行处理。
- **只有一张全局名单。** 按区域、维度或施法者做差异化限制，交给施法前事件处理。
- **“用到”的定义。** 指整棵 AST 里出现过的所有词，包括编译器自动补上的默认参数、`(do)` 胶水和 `let`/`if`。这比 `Unlocks.written` 更严格，后者会跳过默认值（`Unlocks.java:129,135`）。
- **知识。** 已学会的词不会被删除；名单里的词调用 `learn()` 一律返回 false；任何随机来源都不会抽到它们。一个词移出名单后，之前学会的立即可用。
- **魔力。** 拒绝发生在扣费之前。万一扣费之后才拒绝，按来源退还，不能一律退进玩家魔力池：
  - 从魔力池扣的（`Casting.cast` 的 pay，以及蓄力和言出法随最终调用的 `launch`）：退回魔力池（`PlayerMagic.refill`），溢出部分变成游离魔力；
  - 长杖从杖内储量扣的（`StaffCharging.java:158`）：退回 `StaffItem.store`；
  - 通用兜底（`castAs`、`carry`，魔力来源未知，可能是第三方模组的弹药或物品）：按 `settle` 语义，`ManaVessel` 类施法者收回，其余情况在施法者身旁变成游离魔力。如果这里也退进玩家魔力池，被拒的 carry 就会把宿主的资源凭空换成玩家魔力，可以反复刷。另一种做法是给 `castAs`、`carry` 加一个 Refund 参数，由调用方声明来源；
  - 热重载时被熄灭的在跑实例按 `stop` 语义处理：剩余魔力全部释放，不计熵损失。
- **物品一律不删、不改。** 含禁用词的页仍留在轮盘上，标灰或标 ⊘；施放时被拒，并点名是哪个词；被拒的施放不会触发焚式烧页（见校验点第 20 行）。重写这张页时，只要新内容不再包含禁用词就允许。拓印台不会产出含禁用词的副本。
- **编译结果与名单无关。** 页面始终可读，客户端和服务端的轮盘序号始终一致。
- **已经生效的化身和附身要结束。** 化身状态随存档保存，按游戏时间计时（`Incarnation.java:77,90-91`，最长 600 秒；`LogosMod.java:878-881`），不处理的话，禁用之后最多还能飞 10 分钟。`configChanged` 的服务端任务里逐个检查在线玩家：名单含 `rune:incarnate` 且玩家处于化身状态，就调用 `Incarnation.end(p)`（`:252`）；含 `rune:possess`，就调用 `Possession.end(p, false)`（`:194`）。`PlayerLoggedInEvent` 时再查一次化身状态。

## 校验点

核心类草图：

```java
// runtime/DisabledRunes.java
public final class DisabledRunes {
    private record Snap(Set<String> keys, int gen) {}   // keys 是保序的不可变集合（LinkedHashSet 的拷贝），日志和命令输出的顺序稳定
    private static volatile Snap snap = new Snap(Set.of(), 0);
    /** 客户端视图：由 LogosClient 设置，指向本地玩家 RuneKnowledge 里同步来的名单；服务端从不读它。不再是公开可写字段。 */
    private static Predicate<String> client = key -> false;

    // 公开 API（给其他模组，例如整合包自己的模组）：按侧取值，并做与配置相同的规范化（裸词补 rune:）
    public static boolean isDisabled(Level level, String keyOrWord) { /* ... */ }
    public static List<String> disabledIn(Level level, Spell spell) { return in(spell, level.isClientSide()); }
    public static Set<String> disabled(Level level) { /* ... */ }

    // 以下方法都标 @ApiStatus.Internal：Logos 内部要跨包调用，所以仍是 public，但不属于对外 API
    public static void setClient(Predicate<String> view) { client = view; }
    public static Set<String> server() { return snap.keys(); }
    public static int generation() { return snap.gen(); }
    /** 读配置并规范化；内容变了才换快照、generation + 1。只在有服务器时、在服务端线程调用：
     *  ServerAboutToStart 和 Reloading 时刷新，ServerStopped 时清空。移除了键打 WARN，非空变空打 ERROR 并通知在线 OP。 */
    public static synchronized boolean refresh() { /* get() 抛 IllegalStateException 时当作空表 */ }
    public static @Nullable String normalize(String s) { /* NFKC → strip → 小写；空串返回 null；没有 ':' 就加 rune: */ }
    public static boolean disabled(boolean clientSide, String key) {
        return clientSide ? client.test(key) : snap.keys().contains(key);
    }
    /** Interp 的按节点检查：快照为空时直接返回 false（快路径）。 */
    public static boolean blocks(Rune rune) { Set<String> k = snap.keys(); return !k.isEmpty() && k.contains(rune.unlockKey); }
    public static List<String> in(Spell spell, boolean clientSide) { /* 按 spell.words() 的顺序筛出禁用的 */ }
    public static Component names(List<String> keys) { /* 本模组前缀用 RuneBookItem.name，但家族标签改用 translatable；其他前缀用 literal；用 logos.guide.runes.list_sep 分隔 */ }
    public static boolean refuse(ServerPlayer p, Spell s) { /* 扣费前调用：动作栏提示 logos.disabled.cast，返回 true */ }
    /** 通用兜底（castAs、carry 等魔力来源未知的路径）：按 settle 语义处理，不往玩家魔力池里退。
     *  launch 自己在调用 run 之前检查、按来源退还（见第 20 行），走不到这里。 */
    static SpellInstance refused(LivingEntity caster, Spell spell, ServerLevel level, double mana, double recovery, Component why) {
        SpellInstance inst = new SpellInstance(spell, caster, level, mana, recovery);
        inst.markRefused();
        inst.stop(why);   // 剩余魔力全部释放：ManaVessel 收回，否则在施法者身旁放成游离魔力（SpellInstance.java:167-171,212-217）
        if (caster instanceof ServerPlayer p && !(p instanceof FakePlayer)) PlayerMagic.alert(p, /* logos.disabled.cast */);
        return inst;
    }
    public static void configChanged(ModConfigEvent e) { /* 见“重载与缓存” */ }
    public static List<String> validate() { /* 每条可疑条目返回一行并打 WARN */ }
}

// SpellInstance：新增字段和方法，并在 step()（:118-128）和 spend()（:104）开头都调用 recheckRules()。
// spend 也要调：TimeSkipObj 这类持续对象只 spend 不 step（TimeSkipObj.java:72-89），否则只能靠 recheckAll 熄灭。
private int rulesSeen = -1;
private boolean refused;                 // 被名单或 LogosCastEvent 拒绝；launch 看到就不焚页
void markRefused() { refused = true; }
public boolean refused() { return refused; }
boolean recheckRules() {
    int now = DisabledRunes.generation();
    if (now == rulesSeen) return true;
    rulesSeen = now;
    List<String> off = DisabledRunes.in(spell, false);
    if (off.isEmpty()) return true;
    stopped = true;
    terminate(Component.translatable("logos.spell.end.disabled_rune", DisabledRunes.names(off)), true);
    return false;
}

// RuneKnowledge.STREAM_CODEC（:36-39）
StreamCodec.composite(
        ByteBufCodecs.BOOL, k -> LogosConfig.runeUnlocks(),
        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), k -> List.copyOf(k.learned),
        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), k -> List.copyOf(DisabledRunes.server()),
        (enforced, keys, disabled) -> new RuneKnowledge(keys, enforced, List.copyOf(disabled)));   // 保序；名单很短，contains 的开销可以忽略

// Rune（lang/Rune.java）：新增只算一次的 final 字段，在构造时赋值
public final String unlockKey;           // = Unlocks.rune(name)（Unlocks.java:25），形如 rune:<词>

// runtime/Interp.java:22-23，eval 的 CALL 分支：step() 之后、exec 之前，按节点再查一次
case CALL -> !c.inst().step() ? null
        : DisabledRunes.blocks(n.rune) ? c.inst().endDisabled(n.rune)   // terminate(logos.spell.end.disabled_rune, true)，返回 null
        : wrapped(n, c) ? c.inst().inWrap(() -> n.rune.exec.run(n, c)) : n.rune.exec.run(n, c);
```

| # | 位置 path:line | 改动 | 覆盖的路径 |
|---|---|---|---|
| 1 | `LogosConfig.java:313-317` 之后；访问器放在 `:474-480` 旁 | 新增 `DISABLED_RUNES` | 名单来源 |
| 2 | `lang/Unlocks.java:99-149` 旁 | 新增 `uses(List<Node>)`：完整遍历 AST，收集 rune/element/motion 键、pick 词键（同 `:137-140`）和 `Rune.unlocks` 键（同 `:142`），不跳过默认值、glue 和 let | “用到”的唯一定义 |
| 3 | `lang/Spell.java:20-21`、`lang/Compiler.java:157-164` | `Spell` 末尾加组件 `Set<String> words`，值为 `Unlocks.uses(body)`。`:163` 是全仓唯一的 `new Spell(` | 文本编译、节点图（`GraphCompiler.java:122`）、缓存；编译结果与名单无关 |
| 4 | `RuneKnowledge.java:114-115`（mayWrite） | 在 `if (!bound(p)) return true;` 之前，若 `in(spell, false)` 非空，就提示 `logos.disabled.refused` 并返回 false。按整个术式计算 | `InscribePayload.java:54`（含 AI 玩家 `AiPlayerActions.java:261` 和 Sage 的结果）、`EmitterEditPayload.java:66`、`SpellPageItem.java:79`；创造模式和 `runeUnlocks=false` 都不豁免 |
| 5 | `client/SpellEditor.java:742-746`、`:618-619` | 在 unlearned 检查之前先拒绝；状态栏显示 `⚠ logos.disabled.editor` | 客户端提前拒绝，最终以服务端为准 |
| 6 | `CopyTableBlockEntity.java:126-136`（result） | 副本（包括 `:130` transcriber 的产物）用到禁用词时，返回 `EMPTY`，结果区显示 `logos.page.disabled`；判断用哪一侧的名单按 `level.isClientSide()` 决定 | 拓印台和 Transcriber |
| 7 | `LogosCommands.java:256-277`（load）、`:381-386`（kit） | load 拒绝，提示 `logos.command.load.disabled`；kit 跳过并提示 `logos.command.kit.skipped` | GM 发页。创造栏（`LogosMod.java:797`）不改，因为发出的页无法施放 |
| 8 | `RuneKnowledge.java:96-97`（learn） | 键在名单中时 `return false` | `RuneBookItem.java:131`、`LogosCommands.java:183` 和附属模组 |
| 9 | `RuneBookItem.java:79-90` | 保留无参的 `pool()`，新增 `pool(boolean clientSide)` 重载，过滤方式同 NOT_RANDOM；`left(p)` 按 `p.level().isClientSide()` 选择。**不要**改 `Unlocks.all()` 和 `lockable`（`RuneKnowledge.java:65`）。`RuneBookGameTests.java:51,62` 和 `RuneBookScenario.java:59` 也调用了 `pool()`，一起检查 | 读书、启悟/万理之书 |
| 10 | `RandomFamilyBook.java:36,39`；`RuneBookTooltips.java:20`；`GuideRunes.java:241` | 第一处用 `pool(false)`，后两处用 `pool(true)` | 宝箱、术士 3-5 级交易、提示、手记 |
| 11 | `LogosCommands.java:176-179`、`:192-213` | 单独解锁禁用键时报失败；unlocks 列表末尾加一行“禁用” | 命令 |
| 12 | `Casting.java:58`、`:89` | 在 pay 之前 `if (DisabledRunes.refuse(player, spell)) return null;` | `/logos cast`（`LogosCommands.java:228`）、被动（`:186` ← `PlayerEvents.java:78/81/95`） |
| 13 | `Charging.java:207-219`（castable） | 在 passive 检查之后调用 refuse | 法杖（`WandItem.java:124` → `Charging.begin :166-171`）、长杖右键（`StaffItem.java:63` → `StaffCharging :134-138`） |
| 14 | `StaffCharging.java:148-149` | 在 `Casting.stable` 之前调用 refuse | 言出法随的长杖分支（`VoiceCasting.java:142`）、诵唱连发 |
| 15 | `Charging.java:189-191`（beginSpoken） | 在 affordable 之前调用 refuse | `VoiceCasting.java:158`、`:165-167` |
| 16 | `VoiceCasting.java:136-139`（heard） | 被拒时执行 `m.listen = null; refund(player, l.injected); Charging.hide(player); return;` | 言出法随施放（`:154`）；听写期间已取出的魔力全额退回（refund 在 `:196-200`） |
| 17 | `SpellEmitterBlockEntity.java:163-170`（spell） | 实时检查，命中就返回 null；可选地在 `SpellEmitterBlock.java:123-127` 拒绝放页；发射器界面加一行 `logos.page.disabled` | tick 时退回已注入的魔力（`:191` 调 `refund()`，本体在 `:147-155`），`fire`（`:215-231`）不会被调用 |
| 18 | `ManaLifeform.java:532-536`、`:612-616`；`LifeformMind.java:323-325` | `spellIn` 命中返回 null。蓄力途中主页被禁用时，`injection` 变 0，`castPaid(…, 0)` 直接返回，充好的魔力会丢失（魔力已在 `LifeformMind.java:296` 扣掉），或整笔转给连携页：release 开头先判断 `lf.spellIn(castSlot) == null`，是就把整笔 paid `receiveMana` 退回 | `castSlot :585-602`、`canSpeak`、`firePassives` |
| 19 | `compat/tlm/MaidSpells.java:91`、`MaidEvents.java:137` | 跳过用到禁用词的页 | `MaidCaster.java:105-106,183-184`、`MaidEvents.java:145` |
| 20 | `Casting.java:97-108`（launch）、`:154-157`（run） | launch 在调用 run **之前**检查（以及 `LogosCastEvent` 的 CAST 阶段），被拒就按来源退还（蓄力退回魔力池，长杖退回 `StaffItem.store`），返回已结束的实例，**跳过** `entry.burn()` 和焚页提示；否则超容量的页会被烧成余烬（`SpellBag.java:41-42`）。run 在 `new SpellInstance` 之前兜底，调用 `refused(...)`，按 settle 语义处理 | 所有 launch（`Charging.java:340`、`StaffCharging.java:160`、`VoiceCasting.java:154`）和 castAs（发射器 `:231`、生命体 `:597/:616`、女仆、其他模组）；蓄力途中热重载 |
| 21 | `HostedSpells.java:40-43`（carry） | 同第 20 行，此后 `fire()` 返回 false（`:75-76`） | 附属模组的寄托法术 |
| 22 | `SpellInstance.java:118-128`（step）、`:104`（spend） | 两处开头都调用 `recheckRules()` 作为闸门；第一步必定检查一次 | `Interp.java:22-23` 是 exec 的唯一调用点，且先调用 step；repeat（`LogicRunes.java:71`）、recurse（`:90-100`）、延时、事件、形体、寄托 fire；只付费、不求值的持续对象（`TimeSkipObj.java:72-89`，以及炼成体和领域的维持费） |
| 22a | `runtime/Interp.java:22-23`（eval 的 CALL 分支）；`lang/Rune.java` | step() 之后、exec 之前按节点再查一次：给 Rune 加只算一次的 `unlockKey`，用 `DisabledRunes.blocks(n.rune)` 判断，命中就 terminate（`logos.spell.end.disabled_rune`）并返回 null | 附属模组在当前 Ctx 里执行另一张术式的 AST（例如 `Interp.run(Casting.compile(text).body(), c)`）：实例级的 `words` 只含外层术式的词，看不到内层。目前树内和 logos-irons 都没有这种符文，但 `Interp.eval/run/fire`、`Ctx`、`Casting.compile` 都是公开 API。只覆盖 `rune:` 键 |
| 23 | `LogosMod.java:1005-1008` 旁；`SpellCasters.java:27-52` | 注册 Reloading 监听，调用 `configChanged`；`ServerAboutToStartEvent` 时 `refresh()`，`ServerStoppedEvent` 时清空。新增 `SpellCasters.recheckAll()`，**先复制 RUNNING 再遍历**（照 `extinguish` 的写法，`:49-51`）：terminate 会经 `finish` 把实例从 RUNNING 删掉（`:35-37`），直接遍历会抛 ConcurrentModificationException，后面的实例和玩家同步都会跳过。逐个玩家的同步单独包一层 try。`:1008` 现有的 `resyncAll` 遇到 `LogosConfig.SPEC` 时跳过，由 `configChanged` 统一同步，否则会先发一次旧名单。`ServerStartedEvent` 时调用 `validate()` | 热重载即时生效；持续对象（`TimeSkipObj.java:82-85`：实例死亡后 spend 返回 false，随即 dissolve） |
| 24 | `RuneKnowledge.java:36-52`；`LogosClient.java:166-170`；`graph/Sealed.java:20-22`；`net/Net.java:16` | codec 增加第三个字段。`Net.java:16` 的 `registrar("1")` 改成 `"2"`：版本不一致的连接会在配置阶段被拒，并给出明确提示；不改的话，登录时 NeoForge 把全部同步附件写进同一个缓冲区，旧版客户端会读错位，表现为看不懂的断线。在 `graph/Sealed` 里加 `public static Predicate<String> disabled = key -> false;`，由 `LogosClient` 和 `Sealed.known` 一起设置，同时调用 `DisabledRunes.setClient(...)`。graph 包只读 Sealed 的谓词，不碰 runtime：`PackageRulesTest` 规定 graph 只能用 lang | 客户端界面 |
| 25 | `SageRunes.java:20-26`、`SageAgent.java:206-210`、`SagePrompt.java:86-89` | 不提供禁用词；check 像处理未领悟词一样退回；跳过相关示例。`SageRunes.available` 在客户端也会调用（`SageClient.java:76`），要用 `DisabledRunes.isDisabled(player.level(), key)` 按侧取值 | Sage |
| 26 | `LogosCommands.java:235-243`、`:407-423` | check 和 runes 命令标出禁用词 | 查询命令 |
| 27 | `runtime/Interp.java:72-89`（place、places）；`EffectRunes.java:477-484`（blink 的跨维度分支） | 新增 `[limits] crossDimensionSpells`（Boolean，默认 true）。为 false 时，只要 `Place.level()` 不是施法者所在的维度，就 terminate（`logos.spell.end.cross_dimension`）；blink 的跨维度分支再兜底一次 | 锚点 `^名`（`Interp.java:33-37`、`Anchors.java:110-115`）和 `(pos-of (familiar))`（留守在其他维度的魔力生命体或巨像，`Familiars.java:144-151` 不按维度过滤）带来的跨维度 blink、projectile、construct、break-block。禁用 in-dimension 关不掉这些 |
| 28 | `configChanged` 的服务端任务；`PlayerLoggedInEvent` | 名单含 `rune:incarnate` 时结束在线玩家的化身（`Incarnation.end(p)`），含 `rune:possess` 时结束附身（`Possession.end(p, false)`）；登录时再查一次化身状态 | 已经生效的化身和附身 |

**为什么没有旁路**（检索范围是 `src/main/java`，排除 gametest 和 uitest）：

- **执行。** 构造 `SpellInstance` 的地方只有 `Casting.java:157` 和 `HostedSpells.java:43`（grep `new SpellInstance(`）。符文的 exec 只在 `Interp.java:23` 调用（grep `exec.run`），而且调用前一定先经过 step()。所以任何执行都会经过第 22 行的闸门；通过 Logos API 发起的施放则在第 20、21 行被拒并退款。`Casting.castAs` 只被发射器、`MaidCaster`、`MaidEvents`、`ManaLifeform` 调用；`Casting.cast`/`launch` 只被 `LogosCommands :228`、`Charging :340`、`StaffCharging :160`、`VoiceCasting :154` 以及 `Casting` 内部调用。Logos 没有在运行时从字符串编译的符文：runtime/ 和 lang/ 里除 Compiler 之外，只有 `RuneKnowledge.java:130` 调用了 compile，而它只用于写入前比较。附属模组如果在当前 Ctx 里执行另一张术式的 AST，实例级的 `words` 看不到内层的词，这一条由第 22a 行按节点检查补上；同时在 `Interp` 和 `HostedSpells` 的 Javadoc 里写明：附属模组要执行别的术式，应当 new SpellInstance，或者先调用 `DisabledRunes.disabledIn`。
- **写入。** 给物品写 `SPELL_SOURCE` 的地方只有这些：`InscriptionTableBlock.java:169`（经 `InscribePayload :54`）、`EmitterEditPayload.java:68`、`SpellPageItem.java:80`、`CopyTableBlockEntity.java:133`、`LogosCommands.java:272/385`、`LogosMod.java:797`，以及 `SpellPages.burn`（`:88-94`，只在施放时从已有的页转出）。
- **学习。** `learn` 只在 `RuneBookItem.java:131` 和 `LogosCommands.java:183` 被调用，而第 8 行在 learn 内部拦截，外部 API 也一并覆盖。

## 重载与缓存

- **加载与重载事件。** COMMON 配置在模组加载期首次加载，触发 Loading（`CommonModLoader.java:58-65`）。文件被修改时，FML 的 ConfigWatcher 在 FileWatcher 线程上触发 Reloading；在游戏内配置界面保存时，`ModConfigSpec.save()` 在渲染线程上触发。`configChanged` 只处理 `getSpec() == LogosConfig.SPEC`：
  - 没有服务器时什么都不做：快照只在有服务器时存在（`ServerAboutToStartEvent` 时 `refresh()`，`ServerStoppedEvent` 时清空）。Loading 在客户端也会触发（`CommonModLoader.java:59-65`），所以连接独立服务器的客户端上快照始终为空，“客户端不读本地文件”在结构上成立；
  - 有服务器时，`server.execute` 回到服务端线程，依次执行 `refresh()`（没变就停在这里）、`validate()`、`SpellCasters.recheckAll()`（先复制 RUNNING）、结束被禁用的化身和附身，再对每个在线玩家执行 `RuneKnowledge.sync`（单独包一层 try）；
  - 在游戏内配置界面保存时，`LoadedConfig.save` 会同步发一次 Reloading，原子写文件又会让 ConfigWatcher 再发一次。`refresh()` 内容没变就不换快照，所以重复触发无害；
  - `fml.toml` 设置了 `disableConfigWatcher=true` 时热重载不生效，要重启。
  - 快照只在两刻之间切换，所以同一刻内的代码不会看到两份名单。例如 `ManaLifeform.activeWith` 建表之后，`LifeformMind.java:246` 会直接解引用结果。
- **不涉及 SpellCache 失效。** 名单不影响编译结果，所以不需要让 SpellCache 失效；现有的 `Reloading → Casting.invalidate()`（`:1006`）保持不变。发射器的 `heldAt` 缓存也不用改，因为检查在返回前实时进行。
- **开销。** 每次施放做 O(|words|) 次 HashSet 查询；每个解释步多一次 volatile int 读取；名单非空时，每个符文节点再多一次 HashSet 查询，名单为空时直接跳过。`words` 在编译时算一次，随 SpellCache 一起缓存。
- **线程。** 服务端快照是不可变对象，经 volatile 发布，只在服务端线程上读取。客户端只读本地玩家 RuneKnowledge 里的副本，它在渲染线程上解码（`PayloadRegistrar.java:29` 默认 MAIN）。单人游戏中，两端互不读取对方的数据。
- **测试。** `ConfigValue.set()` 不触发事件（`ModConfigSpec.java:1259-1272`），所以测试代码要自己调用 `DisabledRunes.refresh()`。

## 客户端同步与界面

- **同步复用 RuneKnowledge 附件**，它只发给玩家本人。所有触发点都已存在：
  - 登录：NeoForge 的 PlayerList 补丁调用 `syncInitialPlayerAttachments`，此外还有 `PlayerEvents.java:31`；
  - 重生：`PlayerEvents.java:40`，以及同一补丁；
  - 切换维度：ServerPlayer 补丁会重发全部玩家附件；
  - 学会或遗忘：`RuneKnowledge.java:99,106`；
  - 重载：`configChanged`。

  不需要新增 payload。主菜单或断线后 `Minecraft.getInstance().player` 为空，视为没有任何禁用。连接独立服务器时，本地的 COMMON 文件即使改了也不起作用（`ConfigurationScreen.java:305` 只禁止编辑 SERVER 类型）。线格式有变化，所以同时把网络版本号升到 "2"（校验点第 24 行），版本不一致的客户端在配置阶段就会被拒。
- **界面原则：禁用状态一律明示，并且优先于“未领悟”的乱码。**
  - 符文库（`RuneLibrary.java:95-100,145-168`）：显示真名，加删除线、灰色，tooltip 为 `logos.disabled.sealed`；不可拖拽、不可双击；不计入家族已学数。
  - 节点搜索（`SpellEditor.java:197-205`）：搜索名设为空。
  - 画布节点（`LogosNode.java:56`、`ManuscriptNode.java:221/272/289`）：删除线加红色；说明面板（`SpellEditor.java:652`）首行写明已禁用。
  - 状态栏和保存（`SpellEditor.java:618-619`、`742-746`）：显示原因，保存时拒绝。
  - 模板（`:326-337`）：名字前加 ⊘。
  - 轮盘（`SpellWheelScreen.java:89-96`）：红框加 ⊘，可以选中，施放时被拒。
  - 页面和法杖提示（`SpellPageItem.java:123-131`、`WandItem.java:181`）：加一行红字 `logos.page.disabled`。
  - 发射器界面和拓印台结果区：各加一行 `logos.page.disabled`，否则主人看不到发射器为什么空转、拓印台为什么没有产物。
  - 符文之书提示（`RuneBookTooltips.java:20`）：用 `pool(true)` 计数。
  - 手记：缓存键加上客户端名单（`GuideRunes.java:92-97`）；“领悟”一节写 `logos.guide.runes.learn.disabled`（`:229-251`）；可见的词条页首加红色横幅 `logos.guide.runes.disabled_page`（`GuidePage.java:69-75`）；概览里画成 ⊘ 格，不计入分母（`:263-281`）。词条是否可见仍按领悟状态决定。
  - Sage：不提供禁用词，也不用它举例。

| 键 | en_us | zh_cn |
|---|---|---|
| logos.configuration.disabledRunes | Disabled runes | 禁用的符文 |
| logos.configuration.disabledRunes.tooltip | Server: words no one on this server may learn, write or cast, in any game mode. Write a rune by its word (time-skip) or any unlock key (rune:time-skip, element:void, motion:arc, another mod's iss:fireball). Pages that use one are kept but cannot be written or cast, and nothing is spent. Unknown entries are kept and logged | 服务端：本服务器上谁都不能领悟、写入或施放的词，任何游戏模式都一样。写符文名（time-skip）或解锁键（rune:time-skip、element:void、motion:arc、其他模组的 iss:fireball）。用到它们的载页会保留，但不能写入也不能施放，不消耗魔力。不认识的条目会保留并记入日志 |
| logos.disabled.sealed | Disabled on this server | 本服务器已禁用 |
| logos.disabled.refused | ✗ This spell uses %s, disabled on this server; it cannot be written | ✗ 术式用到了本服务器禁用的 %s，不能写入 |
| logos.disabled.editor | Uses %s, disabled on this server: it can be neither inscribed nor cast. Remove it to write the page | 术式用到了本服务器禁用的 %s：不能写入，也不能施放。删掉它才能写入 |
| logos.disabled.cast（扣费前拒绝） | ✗ "%s" uses %s, disabled on this server; no mana was spent | ✗ 《%s》用到了本服务器禁用的 %s，未消耗魔力 |
| logos.disabled.refunded（扣费后拒绝并退还） | ✗ "%s" uses %s, disabled on this server; the mana went back | ✗ 《%s》用到了本服务器禁用的 %s，魔力已退回 |
| logos.spell.end.disabled_rune | It uses %s, which this server has disabled | 用到了本服务器禁用的 %s |
| logos.spell.end.cross_dimension | It reaches into another dimension, which this server forbids | 它伸进了另一个维度，本服务器不允许 |
| logos.configuration.crossDimensionSpells | Spells across dimensions | 跨维度施法 |
| logos.configuration.crossDimensionSpells.tooltip | Server: whether a spell may act on a place in another dimension (an anchor there, or a kept familiar's position). Off: such a spell ends | 服务端：术式能否作用于另一个维度的位置（那里的锚点，或留守使魔的位置）。关闭时，这样的术式会被熄灭 |
| logos.page.disabled | ⊘ Uses %s, disabled on this server | ⊘ 用到了本服务器禁用的 %s |
| logos.command.unlock.disabled | %s is disabled on this server and cannot be learned | %s 已被本服务器禁用，无法领悟 |
| logos.command.unlocks.disabled | Disabled on this server: %s | 本服务器禁用：%s |
| logos.command.kit.skipped | Left out %s example(s) that use disabled runes | 有 %s 个示例用到了被禁用的符文，未发放 |
| logos.command.load.disabled | ✗ %s uses %s, disabled on this server | ✗ %s 用到了本服务器禁用的 %s |
| logos.guide.runes.learn.disabled | Disabled on this server: no book teaches it, and it can be neither written nor cast. | 本服务器已禁用：没有书会教它，也不能写入或施放。 |
| logos.guide.runes.disabled_page | This rune is disabled on this server. | 这个符文已被本服务器禁用。 |
| logos.cast.vetoed（事件用） | ✗ "%s" cannot be cast here | ✗ 《%s》在这里无法施放 |

ja_jp 要同时补齐全部新键：`NodeDescriptionsTest.java:36-66` 要求三种语言的键集合完全一致，en_us 不得含 CJK，ja_jp 的汉字必须能用 MS932 编码。多个词之间的分隔符复用 `logos.guide.runes.list_sep`（各语言文件 `:1764`）。生成词名时，其他模组前缀的键用 `Component.literal`，因为 `RuneBookItem.name` 会把未知前缀当作 motion 的翻译键（`:153-154`）；家族标签改用 `Component.translatable("logos.category." + 小写名)`，因为 `RuneBookItem.java:150` 现在直接拼中文〔变〕，会混进 en_us 和 ja_jp 的提示（`Category.java:35-36` 已有 `localizedName()`）。

## 学习、战利品与交易

- `learn()` 是唯一的闸门（见校验点第 8 行）。
- 随机来源只有一个汇点：`Kind.pool()`。书里不存词，读书时才抽（`:125-131`）。宝箱经 `neoforge:add_table` 挂上 `logos:chests/rune_books`，表里只有书；术士 3-5 级的 `family_book` 交易使用 `logos:random_family_book`，按 pool 的大小加权（`RandomFamilyBook.java:34-43`）。所以只要在 pool 里过滤，就同时覆盖宝箱、交易、读书、书的权重、提示和手记，**任何 JSON 都不用改**。
- 某一族的词全被禁用时，这一族的权重为 0。五族全空时，会退回给一本变之书（`:42`），读了只显示 `nothing_left`。
- 进度不教任何词。`data/logos/advancement` 下只有 35 个配方进度和 `colossus_frenzy`，奖励只有配方。
- 命令方面：单独 unlock 一个禁用键会失败；unlock all 自动跳过禁用键；lock 照常可用。

## 内置内容影响

以下按整合包名单（in-dimension、incarnate、possess、time-skip、world-weather）列出。

- **示例：只有 nether-step 受影响**（`Examples.java:445-452`，第 449 行用了 in-dimension）。用到它的地方有：创造栏 `LogosMod.java:797`、kit `:385`、模板 `SpellEditor.java:328`、手记 `GuideRunes.java:261-271`、Sage `SagePrompt.java:86-89`、AI 玩家 `AiPlayerActions.java:121-135,804`，以及开服导出的文件 `LogosCommands.java:86-96`。处理方式：保留示例源码；在界面上标 ⊘；kit 跳过；Sage 不用它举例；创造栏不动。
- **符文之书：** 指向之书少 1 个词，变之书少 4 个词，万理之书和启悟之书都不再教这些词。权重会自动调整。
- **默认值：** 这 5 个词不出现在任何符文的默认插槽里。会调用其他符文的默认值只有 `(familiar)`×4、`(kind all)`×2、`(pos-of caster)`、`(do)`、`(ahead 2)`、`(ahead 3)`，所以禁用它们不会连带禁用别的调用。
- **效果的入口：** 附身、化身、时间加速、全域天气都只由对应符文启动：`EffectRunes.java:399`、`:420`，`BlockEffectRunes.java:239`、`:209-211`。没有 NPC 或生物自带术式。
- **名单管不到的情况：** `weather`（区域天气，`BlockEffectRunes.java:216`）照常可用。禁用 in-dimension 也关不掉跨维度能力，来源有两个：
  - 锚点 `^名` 解析到它所在的维度（`Anchors.java:110-115`）；
  - `(pos-of (familiar))` 会返回留守在其他维度、所在区块仍加载的魔力生命体或巨像的位置（`BindingRunes.java:101-104,207-210`；`Familiars.java:144-151,513-524`）。

  blink 遇到跨维度目标会直接 `changeDimension`（`EffectRunes.java:477-484`），projectile、construct、break-block 也能在其他维度生效（`FormRunes.java:62,116`；`BlockEffectRunes.java:282-287`）。这一类由校验点第 27 行的 `crossDimensionSpells` 处理。

## 相关钩子（非配置）

- **方块事件。** 把 `BlockEffectRunes.mayEdit`（`:55-57`）拆成 mayBreak 和 mayChange，在各处 spend 之前调用：`:89` toggle-state、`:122` use-block、`:172/:176` grow、`:251` decay、`:285` break-block、`:298` lightning、`:310` set-fire；`:324` infuse-block 待定。
  - 玩家施法者（包括 Shadow）：先 `Targeting.mayEdit`，再直接 post `new BlockEvent.BreakEvent(level, pos, state, sp)`，看它是否被取消。不要用 `CommonHooks.fireBlockBreak`，它会预先取消某些情况，例如创造模式手持剑（`CommonHooks.java:565-592`）。
  - 非玩家施法者：用 `EventHooks.canEntityGrief(level, caster)` 判断（`EventHooks.java:765-770`）；移除方块时再加 `CommonHooks.canEntityDestroy`（`:1043-1048`）。
  - set-fire：顺序改为“快照 → setBlock → post `EntityPlaceEvent`（`EventHooks.onBlockPlace`，`:207-211`）”。事件被取消就恢复快照、不扣魔力；没被取消再 spend，spend 失败也恢复快照并结束这一格。现在的代码在放火之前就扣了魔力（`BlockEffectRunes.java:311-312`），要调换顺序。
  - grow 的骨粉分支：改发 `fireBonemealEvent`（`:527`）。
  - 落雷 `Lightning.java:48-54` 和雷暴区 `AreaWeatherObj.java:81-87`（目前不做任何检查），以及积雪和结冰 `AreaWeather.java:178-210`：在落点做同样的检查。
- **施法前事件。** 新增 `dev.logos.runtime.LogosCastEvent extends Event implements ICancellableEvent`，发在 `NeoForge.EVENT_BUS` 上。名字避开 Iron's Spells 的 `SpellPreCastEvent`/`SpellOnCastEvent`，因为 logos-irons 同时引用两边。
  - 字段：`phase`（CHECK/CAST）、`source`（WAND/STAFF/VOICE/PASSIVE/COMMAND/EMITTER/LIFEFORM/MAID/CREATURE/HOSTED）、`caster`、`owner`（UUID，可为空）、`spell`、`words`、`level`、`origin`、`target`、`mana`、`reason`（可设置）。
  - CHECK 阶段在第 12-19 行的扣费前入口发出，只用于提前拒绝，监听者不得有副作用。CAST 阶段才是权威否决：在 `Casting.launch`（调用 run 之前）、`Casting.run`（禁用兜底之后）和 `HostedSpells.carry` 发出，可以有副作用，例如“施法发出声响”。被取消时走与禁用相同的拒绝路径：launch 不焚页、按来源退还；castAs 和 carry 按 settle 语义处理。
  - 局限：已经在飞的法术、从区外打进区内的效果、blink 的落点，这个事件都看不到。

## GameTest 清单

新建测试类 `DisabledRuneGameTests`，在 static 块里注册两个测试符文：`gametest-forbidden`（exec 时计数）和 `gametest-wordy`（`Unlocks.lock("gametest:")`，再加 pick 词键）。名单里只放测试键，方式是 `set` 之后调用 `refresh()`，在 finally 里还原。测试名加入 `TESTS` 并用 `FUNCTIONS.register` 注册；跨多刻的测试放进 `SpellBudgetGameTests.ALONE`，或在 `LogosGameTests.java:659-672` 的 `tests()` 里单独开一个 batch。

| 名称 | 断言 |
|---|---|
| disabled_runes_config_normalizes | 名单经过规范化；未知条目保留；`validate()` 报告未知条目；generation 只在名单变化时加 1 |
| disabled_runes_compile_unaffected | `(if true (gametest-forbidden))` 照常编译，`words` 包含 `rune:if` 和 `rune:gametest-forbidden`，不含 `rune:do`（文本路径的 if 不补默认 else，`Compiler.java:481-489`）。默认插槽另测 `(dismiss)`：它的默认值 `(familiar)`（`EffectRunes.java:531`）让 `words` 包含 `rune:familiar`。`SpellBag.entries` 的数量和顺序不变 |
| disabled_runes_write_refused | 已学会的生存玩家、创造玩家、`runeUnlocks=false` 三种情况下都写不进去；旧页原样重写被拒，删掉禁用词后重写可行；发射器、书抄页、拓印台都被拒 |
| disabled_runes_learning | `learn` 返回 false，已学的保留；`pool(false)` 的数量减少；`unlock all` 和单独 unlock 都学不到；Sage 不提供；解禁后恢复 |
| disabled_runes_player_cast_refused | 法杖、`Casting.cast`、`/logos cast`、被动、长杖：都不扣魔力，计数器为 0，没有开始蓄力 |
| disabled_runes_backstop_refunds | 直接调用 castAs：ManaVessel 收回 50；普通生物和玩家施法者身旁出现 50 游离魔力，玩家魔力池**不**增加；endKey 为 `disabled_rune`；carry 返回的对象 `fire()` 为 false |
| disabled_runes_running_spell_stops | 运行中的 delay 术式在 `recheckAll` 后被熄灭；只靠 step 闸门时，下一步也会被熄灭；只调 `refresh()`、不调 `recheckAll()` 时，time-skip 这类只付费的对象也会在下一次 spend 时停止；计数器为 0 |
| disabled_runes_emitter_idles | 发射器 40 刻内不充能、不发射，储量不变，页面不变；解禁后会发射 |
| disabled_runes_lifeform_skips | `spellIn` 为 null，`castSlot` 返回 false；蓄力途中禁用主页时，整笔魔力退回，连携页不多拿 |
| maid_skips_disabled_pages（-Ptlm） | `active` 不含这张页，被动不扣魔力 |
| disabled_runes_pick_word_key | 禁用 `gametest:b` 时，写 `:word b` 被拒，`:word a` 正常 |
| disabled_runes_sync_codec | `STREAM_CODEC` 编码再解码后，`disabled()` 等于 `server()` |
| block_runes_break_event | BreakEvent 被取消时不破坏方块、不扣魔力；`mobGriefing=false` 时非玩家的 break-block 和 set-fire 无效 |
| logos_cast_event_vetoed | CAST 阶段取消：没有效果，魔力按来源退回，带焚式的页不被烧掉，endKey 为 `logos.cast.vetoed`；CHECK 阶段取消：不开始蓄力 |
| disabled_runes_nested_ast | 测试用外部符文在当前 Ctx 里执行另一张术式的 AST（其中含 `gametest-forbidden`）：被按节点检查拦下，计数器为 0 |
| disabled_runes_launch_no_burn | 带焚式、注入超过载页容量的法杖：禁用后释放蓄力，页不被烧成余烬，魔力退回魔力池；长杖退回杖内储量 |
| cross_dimension_spells_off | `crossDimensionSpells=false` 时，`(blink ^锚)` 指向其他维度的锚点、`(blink (pos-of (familiar)))` 指向其他维度的生命体，都被熄灭，施法者不换维度 |
| disabled_runes_ends_incarnation | 化身中的玩家在名单加入 `rune:incarnate` 并经过 `configChanged` 后结束化身；重新登录时也会结束 |
| LogosConfigCorrectTest（src/test 单元测试） | 构造含 `"nomod:x"`、非字符串元素、非列表值的 CommentedConfig，调用 `LogosConfig.SPEC.correct(...)`：字符串条目原样保留，非字符串元素被删，非列表值退回 `[]`。`ConfigValue.set()` 不经过 correct，所以 GameTest 证明不了这一点 |

## 整合包用法

客户端包的 overrides 和服务端包都要同时放 `config/logos-common.toml` 和 `defaultconfigs/logos-common.toml`，两份内容相同：FML 解析失败、重建文件时会从 `defaultconfigs/` 复制，名单才不会被清空。先用整合包锁定的 Logos 版本生成一份完整文件，再修改 `[unlocks]` 和 `[limits]`：

```toml
[unlocks]
	runeUnlocks = true
	disabledRunes = ["rune:in-dimension", "rune:incarnate", "rune:possess", "rune:time-skip", "rune:world-weather"]

[limits]
	# 包里全部维度；天空和地表维度的 ID 在 M0 冻结 modid 后补进来
	disabledDimensions = ["minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"]
	# 锚点在别的维度时仍能投射、构造、破坏方块（见未决问题 1），补上前先关掉锚点
	maxAnchors = 0
```

- 多人游戏只认服务端的这份文件。客户端的那份只在单人游戏或局域网主机时生效。
- 不能只放 `defaultconfigs/`：只有目标文件不存在时才会复制（`ConfigTracker.setupConfigFile`），已经有旧文件的安装拿不到新名单。也不能只放 `config/`，理由见上。
- Logos jar 和这份配置放进同一个整合包版本一起发布。服务器按“停服 → 换 jar → 换配置 → 开服”的顺序操作：旧版 jar 读到新文件时，FML 会删掉它不认识的 `disabledRunes` 键并回写（`ModConfigSpec.java:270-283`），之后换上新 jar 只会得到空表。
- `logos-common.toml` 里还有标 `Client:` 的 `[fx]` 偏好。用 overrides 下发整份文件时，会覆盖玩家调过的特效选项，更新说明里要提一句。CurseForge 更新时是否覆盖同名的 overrides 文件，未核实。
- 每个条目都要加引号。写成字符串（`disabledRunes = "rune:time-skip"`）会被整体换成 `[]`。
- 验证方法：
  - 开服日志里有 INFO `Disabled runes and dimensions in effect: [...]`，列出 5 个符文键和每个维度键；没有 Logos 的 WARN，也没有 FML 针对 `logos-common.toml` 的 "Failed to load config" 或 "is not correct. Correcting"；
  - 首次启动后，文件里仍有 `disabledRunes`；
  - `/logos unlocks` 的输出末尾有“禁用”一行；
  - `/logos cast (spell :mana 50 (time-skip 10))` 被拒，魔力不变。
- break-block 等符文的“限制”靠相关钩子（方块事件和 mobGriefing），不放进名单。

## main 分支差异

- main 是 26.1.2 版本，Logos 0.7.5，HEAD 306ac24f，NeoForge 26.1.2.112。
- 以下文件与 port 完全相同：`LogosConfig`、`Interp`、`PlayerEvents`、`MaidSpells`。
- 其余挂钩文件的结构相同，只是行号不同：LogosMod 的 `:917-918`、`:1015/:1017`；`Compiler :160/:315`；`Charging.castable :195`、`beginSpoken :177`；`StaffCharging :149`；`VoiceCasting.heard :129`；发射器的 `spell() :158`；`spellIn :525`；`CopyTable.result :106`；`LogosClient :75`。
- main 没有附属 API（`Runes.external`、`Unlocks.lock`、`WordList.key`、`Rune.unlocks/unlearned`、`Sealed.word`、`Spell.shade`；只有 `Runes.hosted`，见 `main:src/main/java/dev/logos/lang/Runes.java:70`），所以键空间只有 `rune:`、`element:`、`motion:` 三类，按节点检查只需覆盖 Logos 自己的符文和寄托形体。
- API 差异：
  - main 用 `sendOverlayMessage`，port 用 `displayClientMessage(..., true)`；
  - main 用 `player.level()`，port 用 `serverLevel()`；
  - main 的 `@Nullable` 来自 jspecify；
  - 在 26.1.2.112 中，`canEntityGrief` 和 `canEntityDestroy` 的参数是 `ServerLevel`（`EventHooks.java:756`、`CommonHooks.java:1106`）。
- 26.1.2.112 会在 Reloading 时重新同步 SERVER 配置（`ConfigSync.registerEventListeners`），但 COMMON 配置仍然不同步，切换维度时也会重发附件。因此本方案在两个分支上通用。
- 交易方面，main 使用原生数据驱动交易，pool 过滤的写法相同。

## 未决问题

1. 已决：不采纳 `crossDimensionSpells`，改加 `[limits] disabledDimensions`，它只拦 in-dimension 和闪现。剩下的缺口是校验点第 27 行列的投射、构造、破坏方块经别的维度里的 `^锚点` 生效；可以在 `Interp.anchor` 解析出别的维度、且该维度被禁用时熄灭。补上前整合包设 `maxAnchors=0`。
2. 是否允许 OP 或创造模式豁免？本方案的立场是不豁免。
3. 放 COMMON 还是 SERVER？本方案选 COMMON；需要按世界覆盖时改用 SERVER，同步方式不变。
4. TOML 解析失败时是否要保持封闭（fail-closed）？本方案靠 `defaultconfigs/` 加日志兜底；要封闭，就得改由 Logos 自己读独立的名单文件。
5. “用到”是否把默认值也算进去？本方案算进去，取严格解释；当前名单不受这个选择影响。
6. 拓印台是拒绝复制，还是允许复制出无用的页？本方案拒绝。
7. 给 `Spell` 记录加 `words` 组件，等于改动公开 API。如果不接受，就改用侧表存放。
8. 施法前事件是否保留 CHECK 和 CAST 两个阶段？
9. 有主人的非玩家施法者（女仆、魔力生命体）改方块时，按 mobGriefing 判断，还是用主人 profile 的 FakePlayer 发 BreakEvent？
10. infuse-block 是否也要检查 BreakEvent？没有主人的发射器使用离线 UUID（`SpellEmitterBlockEntity.java:237`），在领地里会被当作陌生人拒绝。
11. 生物、天气、维度这类词不是 Unlocks 键，无法按词禁用。是否交给施法前事件处理？
12. 改名单的 GameTest 用独占 batch 能否完全避免互相干扰？GameTestServer 是否会触发 `ServerStartedEvent`？这两点都没有在运行时验证过。

## 审查后的修改

相对初版设计，两轮审查后改了这些：

- `Interp.eval` 增加按节点检查（第 22a 行），堵住附属模组在当前 Ctx 里执行外来 AST 的路径。这是唯一一条“禁用符文仍能执行”的路径，目前树内没有符文会触发它。
- `spend()` 也作为闸门，time-skip 这类只付费的持续对象会自行熄灭；`recheckAll` 先复制 RUNNING，避免 ConcurrentModificationException。
- `Casting.launch` 在调用 run 之前检查，被拒时不焚页。退款按来源处理，通用兜底不再往玩家魔力池里退，避免刷魔力。
- 魔力生命体蓄力途中主页被禁用时，整笔魔力退回。
- 新增 `crossDimensionSpells`：禁用 in-dimension 关不掉锚点和留守使魔带来的跨维度效果。
- 禁用后结束已经生效的化身和附身。
- TOML 写错会静默清空名单：整合包同时放 `config/` 和 `defaultconfigs/`；每次开服和重载都打印生效名单；名单被清空时报 ERROR 并通知 OP。
- 网络版本号升到 "2"；客户端谓词放进 `graph/Sealed`，遵守 PackageRulesTest；`DisabledRunes` 只开放按侧取值的 `isDisabled`/`disabledIn`/`disabled`。
- 等级键（`iss:x@n`）不能用来禁用；规范化先做 NFKC；附属前缀的键按已知词表核对。
- 修正了几处行号（`EffectRunes.java:477-484`、`SpellEmitterBlockEntity.java:191`、`CommonHooks.java:565-592`、`LogosGameTests.java:659-672`），补上 ja_jp、`logos.disabled.refunded` 和相应的 GameTest。
