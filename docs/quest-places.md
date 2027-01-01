# 哪座建筑绑了哪些委托

这张表是生成的，不要手改：`./gradlew :apoc-trade:test -PquestTable`。怎么写委托见 [quest-content.md](quest-content.md)。

| 地方 | 是哪些建筑 | 房间 | 委托 |
| --- | --- | --- | --- |
| `apoc_trade:bathhouse` 澡堂 | `apoc_city:homes_bath_*` |  | `apoc_trade:scavengers_bathhouse` 澡堂还能用吗（visit inside，kill inside） |
| `apoc_trade:bio_lab` 生物研究所 | `apoc_facility:bio_lab`<br>`apoc_facility:bio_lab_desert` | `culture_lab` 研究所培养室<br>`office` 研究所主任办公室 | `apoc_trade:clinic_culture_records` 没写完的培养记录（fetch office） |
| `apoc_trade:bunker` 地堡 | `apoc_facility:bunker`<br>`apoc_facility:bunker_desert` | `guard_booth` 地堡值班室<br>`radio_room` 地堡监听室 | `apoc_trade:military_last_watch` 最后一班岗（inspect guard_booth，mark radio_room）<br>`apoc_trade:reserve_lost_patrol` 失联的巡逻队（visit radio_room，fetch guard_booth） |
| `apoc_trade:military_base` 军事基地 | `apoc_facility:military_base`<br>`apoc_facility:military_base_desert` |  | `apoc_trade:military_base_sweep` 清一清基地（kill inside）<br>`apoc_trade:reserve_base_sweep` 收复操场（kill inside，bring_home） |
