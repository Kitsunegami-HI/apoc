# tools/audio：同伴配音的转换，用代码合成的声音

策划案“同伴”一章“台词”的“配音”：配音录音（整合包文件夹 `配音/`，原始 MP3 不进仓库）由这里转成游戏里的声音。转好的产物提交入库，正常构建（`./gradlew build`）不跑它。

依赖用 [uv](https://docs.astral.sh/uv/) 管（`pyproject.toml`、`uv.lock`），第一次运行时自动建 `.venv`。命令在仓库根目录跑。

```
uv run --project tools/audio apoc-audio voices "<录音文件夹>" [--character senryou]
```

## 做什么

`voices/<角色>.toml` 写着这个角色哪条录音对应哪句台词（`[lines]`，键去掉台词前缀）、哪几条是哪种反应（`[reactions]`，种类见 `speech.Reactions`）。对每个角色：

1. 读录音（MP3、WAV、OGG、FLAC 都行，按文件名找），混成单声道：游戏只给单声道的声音定方位、按远近衰减。
2. 裁掉首尾静音，前留 0.04 秒、后留 0.12 秒，两头各淡入淡出 5 毫秒免得爆音。
3. 统一响度（说话部分的均方根）：台词 −18 dB、小声版 −26 dB、用力和痛声 −19 dB、喘息 −27 dB；同一种反应的几版用同一个增益，保留它们之间的轻重；峰值不超过 0.89，最多放大 12 dB。
4. 写成 Ogg Vorbis（质量 0.45）到 `apoc-companion/src/main/resources/assets/apoc_companion/sounds/voice/<角色>/`，`sounds.json` 里每条一个声音事件（`voice.<角色>.<台词>`、`voice.<角色>.react.<种类>.<序号>`），带能听多远（台词 32 格、小声版 12 格、用力和痛声 20 格、喘息 12 格）。
5. 写时长表 `data/apoc_companion/apoc_companion/voices/<角色>.json`：每条多少 tick，服务端靠它排发言（`speech.VoiceTable`）。

上次为这个角色写的文件先删掉，所以从表里去掉的录音也会从游戏里消失。同样的录音每次写出同样的字节（编码器随机取的 Ogg 流序号改成按文件名算）。

## 加一个角色、补录音

- 新角色：照 `voices/senryou.toml` 写一份 `voices/<角色 id 的路径>.toml`，跑一遍，然后 `./gradlew :apoc-companion:test` 查（`VoicesTest`：表、声音事件、文件、台词键对得上，文件是单声道、长度和表一致）。
- 台词键必须是她台词表里有的句子（中英两份都在）；字幕显示的就是这一句，录音和字幕要对得上。

## 近战武器的声音

```
uv run --project tools/audio apoc-audio weapons
```

`apoc_audio/torch/` 中的三个 FLAC 是用 Sound 原创的点火、撞击和喷焰关阀声，已剪成单声道。脚本混入扫频、风声与火星，输出灯管的点火、三种挥动、命中、熄火和热能太刀的灼烧声，同时更新 `apoc_gear/sounds.json`。声音在服务端触发，灯管切换手持状态时才点火或熄火。

## 空投的声音

```
uv run --project tools/audio apoc-audio supply
```

`supply.py` 用正弦波和噪声合成，不用录音：飞机的四台发动机（`plane`，4 秒，首尾接得上，循环放）、箱子落地（`land`）、撬开箱盖（`open`），方舟补给舱反推下降（`pod_fall`，6.8 秒，长度跟着 `[supply.ark]` 默认的下落时间）、落地（`pod_land`）、开盖（`pod_open`），写到 `apoc-raid/src/main/resources/assets/apoc_raid/sounds/supply/`。随机数的种子是固定的，每次写出同样的字节。能听多远写在 apoc-raid 的 `sounds.json`。

## 安全屋机器的声音

```
uv run --project tools/audio apoc-audio safehouse
```

`safehouse.py`，做法同上：闸门升起和落下（`gate_open`、`gate_close`）、电网电人（`shock_1` 到 `shock_3`）、驱赶机的脉冲（`repel`），写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/safehouse/`。

## 特殊感染体的声音

```
uv run --project tools/audio apoc-audio infected
```

`infected.py`，做法同上：尖啸者吸气（`draw_breath`，1.7 秒，越来越高，游戏里按蓄力长短变速）、尖叫（`scream`）、震啸者的音波（`strike`）、喉囊翻涌、吐酸、落地（`gurgle`、`spit`、`splash`）、吸气和喷火（`inhale`、`breath`）、破障者抡臂和砸地（`heave`、`smash`），写到 `apoc-mobs/src/main/resources/assets/apoc_mobs/sounds/infected/`。会炸的几种仍用原版苦力怕的嘶声：一听就懂。

## 水里的特殊感染体的声音

```
uv run --project tools/audio apoc-audio deep
```

`deep.py`，做法同上：救生衣鼓胀（`jacket_fills`，0.7 秒，和浮胀者的引信一样长）、灯灭（`lamp_out`）、水下的呼唤（`call`，带海底的回声）、抡锚时的铁链（`chain_rattle`，1.5 秒，抡三圈）、抛出（`chain_throw`）、绷紧（`chain_taut`），写到 `apoc-mobs/src/main/resources/assets/apoc_mobs/sounds/infected_water/`。玻璃碎和铁链断用原版的。

## 铁道口的声音

```
uv run --project tools/audio apoc-audio crossing
```

`crossing.py`，做法同上：警铃（`bell`，13 下正好 6 秒，首尾接得上，循环放）、单独的一下（`stroke`，最后三下用）、列车来以前的铁轨（`rails`，30 秒，越来越响，最响的时候断掉）、一阵风（`gust`）、继电器（`relay`），写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/crossing/`。警铃照查到的数做：700 和 750 赫兹，每分钟 130 下。什么时候放哪个、多快，写在 `crossing/Ringing` 和 `client/crossing/CrossingSounds`。

## 火警钟的声音

```
uv run --project tools/audio apoc-audio firebell
```

`firebell.py`，做法同上：火之见櫓上的铁钟（半钟）敲一下，三种轻重。照一口复原铁钟量到的三个分音（364、993、1878 赫兹）的比例做，整体高一截，因为火警钟只有一臂高；每个分音是差几赫兹的两个，听起来微微地晃。每一下写两个文件，游戏一起放：`stroke` 是钟底下听到的，`far` 是空气吃掉高音、几座山先后送回来的。写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/fire_bell/`，能听多远写在 `wild/BellBlock` 和 `sounds.json`（两边的数要一样）。

## 坏堆亮起来的声音

```
uv run --project tools/audio apoc-audio flare
```

`flare.py`，做法同上：水管响一下（`knock_1` 到 `knock_6`，灌着水的钢管被水锤打了一下，管卡跟着抖，船壳里嗡一声）、水沸着（`boil`，6 秒，首尾接得上，循环放）、平息下去（`fade`，8 秒：气泡稀了，汽泄掉，船壳呻吟一声，铁凉下来响三下），写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/flare/`。钢管的几个音按两头自由的梁算，气泡的音高按大小算（Minnaert）。水管什么时候响、每一下多重写在 `radiation/Flare`，从哪响到哪写在辐射源的数据里（`radiation/Glow`）。

## 舱室船发动机的声音

```
uv run --project tools/audio apoc-audio boat
```

`boat.py`，做法同上：后甲板底下一台两缸的老柴油机，发动（`start`，起动机带几转，着了）、怠速（`idle`，每秒 9 下，两缸轻重不一样，有点瘸）、开着走（`work`，每秒 27 下连成一片，加上船边的水声）、熄火（`stop`），写到 `apoc-ark/src/main/resources/assets/apoc_ark/sounds/boat/`。`idle` 和 `work` 各 4 秒，首尾接得上，循环放；两个之间怎么过渡、按船速变多少调写在 `client/boat/BoatSound`。

## 堆舱炸了的声音

```
uv run --project tools/audio apoc-audio reactor
```

`reactor.py`，做法同上：推一下燃料束（`clunk`）、汽笛（`horn`，三支一起，最低的 104 赫兹，5 秒）、近处的爆炸（`blast`，先一声没有音高的裂响，再是地面滚过来的低音，钢板撕开，东西陆续掉下来）、几百格外听到的（`far`，高音都被空气吃掉了，滚几遍）、耳鸣（`ringing`）、堆盖砸在冰上（`lid`），写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/reactor/`。预兆里的水管用上面 `flare` 的，响的时刻在 `reactor/Course`；爆炸声什么时候传到、用哪一个在 `client/radiation/ReactorNoise`。

## 盖革计数器的声音

```
uv run --project tools/audio apoc-audio geiger
```

`geiger.py`，做法同上：每个文件是游戏里一刻（0.05 秒）的声音，`click` 里有一下咔嗒，`crackle` 四下，`roar` 十下，落在这一刻里的哪里都不一样，各有十来个；另有开和关的旋钮声（`switch_on`、`switch_off`）。写到 `apoc-medical/src/main/resources/assets/apoc_medical/sounds/geiger/`。一刻响几下由客户端按辐射强弱随机抽（`client/GeigerClicks`），再用这三种凑出来，所以听不出节拍。

## 城镇喇叭的声音

```
uv run --project tools/audio apoc-audio loudspeaker
```

`loudspeaker.py`，做法同上：五点的曲子（`tune`）、听不懂的广播（`announcement`）、只有机器（`machine`）、起不来的警报（`siren`）。全部走同一条路：快坏的磁带（跑调、断音）、功放（咔嗒、50 赫兹的嗡嗡声、沙沙声、过载）、喇叭（350 到 3500 赫兹，两处硬的共鸣）、街上的回声。每一条写两个一样长的文件：杆下听到的，和几条街外听到的（`_far`），游戏按距离混。

写到 `apoc-facility/src/main/resources/assets/apoc_facility/sounds/loudspeaker/`，同时写 `sounds.json` 里 `loudspeaker.` 开头的那一段（一直放在文件最后），和 `data/apoc_facility/apoc_facility/broadcast/<种类>.json` 的 `takes`（每一条多少 tick）；那里面的 `daily`、`weight` 是手写的，重跑不动。全部重做约一分钟。

## 乌鸦的声音

```
uv run --project tools/audio apoc-audio crow
```

`crow.py`，做法同上，写到 `apoc-mobs/src/main/resources/assets/apoc_mobs/sounds/crow/`。先做鸣管的一串脉冲（谐波丰富），再过喉咙和嘴（几个共振带，嘴张得越开越高），沙哑是脉冲不匀、隔一下弱一下，加上漏气的噪声。六只大嘴乌鸦（清亮的“嘎——”）和两只小嘴乌鸦（沙哑）各有各的嗓子；最响的频率和上限按论文量到的数定，出处写在文件开头。

单声 `caw`、三到五声一串 `series`、喉中的咯咯声 `rattle`、惊飞时又急又哑的 `alarm`、起飞拍翅 `wings`、啄东西 `peck`，和远处一大群 `flock`：十几二十只，隔着一两百米，空气吃掉高音，山坡和墙送回回声。`flock` 每个 7.5 到 12 秒，头尾淡入淡出，隔几秒叠着放就听不出循环。
