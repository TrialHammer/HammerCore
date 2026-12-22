# 专属矿车、Nexo 地铁闸机与 Dynmap 客流热力图

服务器下发的特殊矿车：每名玩家同时只能持有一辆，回收或损毁后才能再领。矿车物品和实体都带持久化标记，只有服务器下发的那一辆能被回收，玩家自己合成的普通矿车不会被误认，过期/失效的专属矿车也不会退化为原版矿车。

## 玩家用法

| 命令 | 作用 |
| --- | --- |
| `/hammercore minecart` | 领取专属矿车，等同于 `claim` |
| `/hammercore minecart recover` | 归还专属矿车并释放领取资格 |
| `/hammercore minecart status` | 查看当前状态（未领取 / 未放置 / 已放置） |
| `/hammercore minecart use` | 闸机动作：没车就发，有车就收 |
| `/hammercore minecart stats [top\|routes\|station <站名>]` | 查看地铁站点热度排行、热门通勤路线与单站客流 |

闸机方块不需要输入命令：右键已注册的闸机（或 Nexo `minecart_gate` 地铁闸机方块）即可一键领取或回收背包/已放置的专属矿车，无需事先切到主手。

## 管理员用法

| 命令 | 作用 |
| --- | --- |
| `/hammercore minecart gate add [站名\|setId:markerId]` | 把准星所指（6 格内）方块注册为闸机，未填站名时自动关联最近 Dynmap 站点 |
| `/hammercore minecart gate bind <站名\|setId:markerId>` | 将准星所指闸机手动关联到指定 Dynmap 地铁站或自定义站点 |
| `/hammercore minecart gate unbind` | 解除准星所指闸机的站点关联 |
| `/hammercore minecart gate auto-bind` | 批量为所有未绑定闸机自动匹配最近的 Dynmap 地铁站 |
| `/hammercore minecart gate info` | 查看准星所指闸机的坐标、方块/Nexo 类型、关联站点与累计进出站刷闸次数 |
| `/hammercore minecart gate list [页码]` | 分页列出全部闸机，每页 10 条，含序号与关联站点 |
| `/hammercore minecart gate remove [序号]` | 取消准星所指方块或指定序号闸机的注册 |
| `/hammercore minecart gate clear confirm` | 清空全部闸机注册 |
| `/hammercore minecart stats refresh` | 立即强制刷新 Dynmap `地铁客流热力` 图层 |
| `/hammercore minecart admin reset <玩家>` | 强制释放某位玩家的领取资格并清理其残留专属矿车 |

## 可选一：Nexo 地铁闸机方块（放置即生效）

安装并启用 Nexo 时，`HammerCore` 内置提供 `minecart_gate`（**地铁闸机**）自定义音符盒方块预设（资源备份位于 [docs/nexo-preset/](nexo-preset/minecart_gate.yml)）：

- **造型与朝向**：深板岩基座 + 拉丝暗钢机身 + 红铜防撞护翼 + 顶部 `-22.5°` 倾斜青黑玻璃刷卡面板与进出双色状态灯。采用 `NOTEBLOCK`（`custom_variation: 74`，`directional: FURNACE` 子变体固定 `75..78`），零实体渲染开销，放置时正面自动朝向玩家。
- **放置即闸机**：管理员放置 `minecart_gate` 后自动写入 `minecart-gates.yml`，并在 `auto-bind-radius`（默认 `128` 格，带 Y 轴楼层加权以区分上下层换乘站台）内自动关联最近的 Dynmap 地铁站点。通过 WorldEdit 粘贴的存量 `minecart_gate` 在首次被右键时也会自动补注册并关联最近站点。
- **获取与权限**：不设生存合成配方；默认 `require-admin-place: true` 仅允许 `hammercore.minecart.admin` 放置或破坏。

## 可选二：Dynmap 站点关联与客流热力图

安装并启用 `dynmap` 时：

1. **站点读取**：自动扫描标记集 ID 匹配 `station-set-prefixes`（默认 `["line-"]`）的所有地铁站点标记，同名多线换乘站（如多条线路共站）在统计站点总客流与热力圆心时自动合并。
2. **上下车路线（OD）追踪**：
   - 玩家在 A 站刷闸领车（或持车在 A 站站台半径内上车），实际乘车位移超过 `min-trip-distance`（默认 `32` 格）后于 B 站刷闸还车（或在 B 站站台下车后结束行程），计为一次有效 `A → B` 地铁通勤。
   - 原地误触连点闸机（未实际乘车或起终点同站）不会计入路线与客流热度；同一玩家连续计次受 `trip-cooldown-seconds` 节流保护。
   - 统计明细与闸机刷卡计数持久化保存在 `plugins/HammerCore/minecart-stats.db`（SQLite WAL 模式 + 内存聚合缓存）。
3. **动态热力图层**：
   - 通过 Dynmap `MarkerAPI` 创建**非持久化动态图层** `metro-heatmap`（名称：`地铁客流热力`，默认折叠隐藏 `hide-by-default: true`，玩家可在网页地图右上角图层栏随时勾选开启，且绝不污染 `dynmap/markers.yml`）。
   - 图层包含随客流热度动态缩放变色（翠绿 → 琥珀 → 绯红）的**站点热度圆（`CircleMarker`）**与**热门区间流向线（`PolyLineMarker`）**，点击均可弹出 HTML 客流看板（总客流、近 7 日客流、进出站明细、热门去向/来源 Top 3 及平均乘车耗时）。

## 保护与自动回收规则

| 场景 | 结果 | 领取资格 |
| --- | --- | --- |
| 下车（自动收车开启） | 带标记矿车进背包，背包满则掉在脚下并提示 | 保留 |
| 任意手右键闸机（默认） | 自动检索并消耗背包内或世界中的专属矿车 | 释放 |
| 尝试存入箱子/潜影盒/末影箱/收纳袋/展示框/花盆 | 取消操作并提示，漏斗与漏斗矿车无法吸取专属矿车掉落物 | 不变 |
| 尝试合成箱子/漏斗/TNT/动力矿车或铁砧改名 | 取消合成结果，杜绝洗白为原版矿车 | 不变 |
| 失效/过期的旧专属矿车被放置、破坏或下车 | 取消放置并清理旧物品；旧实体直接移除，**绝不退化掉落普通铁矿车** | 不变 |
| 非车主玩家或怪物/村民/动物尝试乘坐 | 取消上车（管理员潜行除外），非车主玩家无法恶意打掉存活中的专属矿车 | 不变 |
| 放置在轨道上超过 `idle-recover-seconds`（默认 30s）无人乘坐 | 自动收回车主背包；若背包已满则直接销毁并释放资格，避免堵塞地铁干线 | 保留 / 释放 |
| 车主离线、跨世界或远距离传送（>128 格）、死亡 | 自动移除遗留在轨道上的矿车实体，非保留背包死亡时不进入墓碑箱并自动释放资格 | 释放 |
| ClearLag `/lagg clear` 或掉入虚空移除矿车实体 | 通过 `EntityRemoveEvent` 自动同步释放车主资格并提示 | 释放 |
| 跨未加载区块回收后原区块重新加载 | 通过 `EntitiesLoadEvent` 自动识别并静默清除孤儿专属矿车 | 已释放 |
| 非管理员挖掘、活塞推拉、爆炸波及已注册闸机方块 | 全部拦截保护 | — |

## 配置（`config.yml`，schema 版本 13）

```yaml
minecart:
  enabled: true
  remove-on-leave: true
  special:
    enabled: true
    allow-drop: false
    require-main-hand-at-gate: false
    gate-sounds: true
    idle-recover-seconds: 30
    nexo-gate:
      enabled: true
      install-preset: true
      require-admin-place: true
      block-ids:
        - minecart_gate
    transit:
      capture-radius: 64.0
      min-trip-distance: 32.0
      trip-cooldown-seconds: 15
    dynmap:
      enabled: true
      auto-bind-radius: 128.0
      station-set-prefixes:
        - "line-"
      heatmap-set-id: "metro-heatmap"
      heatmap-label: "地铁客流热力"
      hide-by-default: true
      refresh-seconds: 180
      min-circle-radius: 16.0
      max-circle-radius: 85.0
      max-flow-lines: 30
      min-route-trips: 1
```
