# 谢神 · 永安村

这个独立模块给 `apoc-instance` 增加一座限时开放的江南小镇。七月十四，村民请你看一场谢神戏。村口提灯的老人说，女儿的牌位已经供了两个月，昨晚却有人敲门要给他试鞋。

## 开局

在 NeoForge 1.21.1 的客户端和服务端都装上同一版 `apoc-instance` 和 `apoc-mystery`。单独装后者只会注册人物和资源。已有方舟渡船时，可从渡船进入。测试世界里用二级权限执行以下命令，等地图就绪后将最后一行的编号换成实际数字。

```text
/apoc_instance check apoc_mystery:yongan
/apoc_instance open apoc_mystery:yongan
/apoc_instance enter <编号>
```

推荐两端同时安装同版本的 `apoc-facility`，进村时会自动启用木构、灰瓦、格窗和家具。未安装时改用原版方块，门、楼梯和线索位置一致。更换组合后请新开一局。

副本支持 1 至 6 人。第一位玩家进村后计时 45 分钟，以服务器游戏刻为准。离开后重新进同一局不会重置时间，空置 15 分钟由副本模块回收。请打开游戏系统消息，留意屏幕下方的时间和附近的字据。

## 牛皮纸舆图

第一次进村发一张《永安村舆图》，占一个物品格。背包满时等腾出空格再发。同局掉落后不会反复补发。拿在手里低头看，右键展开，再次右键收起。没有专用按键、玩家定位、路线或手动标记。

开局只题村口和永安戏楼，靠近街巷、询问人物、翻读字据可添地名。展开后将鼠标移到已题名处可看译名或重读当地已获得的线索。两条河都隐入两岸，底图不绘暗河与竹排。各人探索记录留在本局，转交纸张不会转交记忆。看图时村里的时间仍会流逝。

## 怎么玩

- 沿茶街、戏楼、河埠和北坡自由走动。靠近案桌能读到字据，空手右键与人交谈。没有搜集顺序，也不用交任务物品。
- 可以寻水路离开。留意断绳和水底的颜色，先看换气点，再决定要不要跟灯走。找到旧竹排后连续站在排上十秒。跳起、落水或离线都会中断。
- 也可以向方舟报告。找到戏楼或庙里的慈佑娘娘，空手蹲下右键接通电台。之后每题站立右键选甲，蹲下右键选乙。每题三十秒，超时可重新开始。四题一起判，答错断讯一分钟，答对立即接走报告人。
- 两种撤离都只影响本人。末场两声锣之间，台上台下先失去面孔，再借用本局首位玩家的脸。客户端拿不到这名玩家的皮肤时保持无面。玩家本身和队伍身份不变。

## 地图与测试

[场景设计和复查点](tools/SCENE.md)列出了街道、室内、取材和检查方法。要复拍设施版，把下列命令的 `-PinstanceWith=apoc-mystery` 改成 `"-PinstanceWith=apoc-mystery,apoc-facility"`。挑牌由 `tools/boards.py` 绘制，使用仓库 `tools/art` 环境和 Noto Sans SC 可变字体，可用 `YONGAN_FONT` 指定字体路径。

地图占 144 × 144 格，由九块 48 × 44 × 48 的模板拼接。模板最低角是 `Passage` 的坐标原点。若移动戏楼、座位、岔路或案桌，同步更新区域判断、时钟锚点和测试。资源已经入库，正常构建无须 Python。在仓库根目录重新生成时用 Python 3.14，人物脚本另需 Pillow。

```sh
python -B apoc-mystery/tools/yongan.py
python -B apoc-mystery/tools/figures.py
./gradlew :apoc-mystery:build :apoc-mystery:runGameTestServer
./gradlew :apoc-instance:runGameTestServer -PinstanceWith=apoc-mystery
./gradlew :apoc-instance:runClient -PinstanceWith=apoc-mystery -PinstanceScenes=show -PinstanceKind=apoc_mystery:yongan -PinstanceTimes=1
```

模块须先登记到 Gradle。负责人接入前，在仓库外创建只用于本地验证的 `local.gradle`，写入以下内容，并在上述 Gradle 命令中加上 `-I /path/to/local.gradle`。

```groovy
settingsEvaluated { s ->
    if (s.rootProject.name == 'apoc' && !s.findProject(':apoc-mystery')) s.include 'apoc-mystery'
}
```

舆图用 `python -B apoc-mystery/tools/guide.py` 重新绘制，需 Pillow 和 NumPy。将环境变量 `YONGAN_BRUSH` 指向 [Ma Shan Zheng](https://github.com/google/fonts/tree/main/ofl/mashanzheng) 的 `MaShanZheng-Regular.ttf`（SIL OFL）。只分发绘成的图，不含字库。图上题字与 `Landmark` 枚举同序。画面不含图标、标注图层或出村水路。

### 联测验收（含剧透）

1. 三人进同一局。村口、沈宅、戏楼和庙内共四个人物。西墙鞋印由服务器广播，十二龛附近能听到心跳。
2. 从戏楼后廊的水口入水，绕过木栅。第一换气点向东，第二处向南，第三处再向东。前两处直行都有红色假岸，停留三秒会被拉回第一处，每条岔路首次触发会放出一名溺尸。
3. 一人上排，另一人去报告。阿绣替演遇难，乡亲先立神像，青衣活着返乡后被封进像内。报告顺序为乙甲乙甲。两人分别离开，第三人应能继续留在村里。
4. 第 44 分 10 秒检查无面，第 44 分 30 秒检查借脸。第 45 分钟余下玩家失败并随副本关闭送回。

5. 两人同局，一人先到沈宅或先下水，另一人留在村口。确认后者图上仍只有两处地名。满背包腾出一格后只发一张。第 18 分钟起，东墙处出现归客堂的题字，靠近南侧石墙时开门。第 36 分钟后复查异名，第 44 分钟后查看最后一行朱字。

本版采用固定人物和位置触发的证词。西墙鞋印用粒子表现，未实现常驻贴花。完整人群日程、父女谢台仪式和解除全村供奉的结局留待后续。
