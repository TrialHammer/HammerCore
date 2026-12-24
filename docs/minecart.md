# 专属矿车与闸机

玩家默认拥有 `hammercore.minecart`，每人同时只能领取一辆专属矿车。右键已注册的闸机即可领车或归还，默认无需切换主手。插件通过物品和实体上的持久标记识别专属矿车，普通矿车不参与回收。

## 乘车与归还

下表均以 `/hammercore minecart` 开头。默认下车时矿车返回背包，领取资格仍被占用，归还后才能重新领取。

| 子命令 | 作用 |
| --- | --- |
| `claim` 或省略 | 领取矿车 |
| `status`、`recover` | 查询状态、归还主手中或已放置的矿车 |
| `use` | 按当前状态执行闸机操作 |
| `stats top`、`stats routes`、`stats station <站名>` | 查看站点排行、热门线路或单站客流 |

专属矿车默认禁止丢弃、存入容器或参与合成。空车在轨道上停留 30 秒后自动回收，背包已满时移除空车并释放资格。可在 `minecart.special` 中调整 `allow-drop`、`require-main-hand-at-gate` 和 `idle-recover-seconds`，将等待秒数设为 `0` 可关闭闲置回收。

## 管理闸机

以下子命令还需 `hammercore.minecart.admin`。注册时瞄准六格内的方块，站点可用名称或 `setId:markerId` 指定。启用 `minecart.special.nexo-gate` 后，放置 `minecart_gate` 可自动注册。

| 子命令 | 作用 |
| --- | --- |
| `gate add [站点]`、`gate info` | 注册或检查目标闸机，省略站点时尝试就近匹配 |
| `gate bind <站点>`、`gate unbind`、`gate auto-bind` | 手动绑定、解绑或批量匹配未绑定闸机 |
| `gate list [页码]`、`gate remove [序号]` | 分页查询并按序号或准星目标移除注册 |
| `gate clear confirm` | 清空全部闸机注册 |
| `stats refresh`、`admin reset <玩家>` | 刷新地图图层或清理指定玩家的矿车并释放资格 |

## 客流统计

`minecart.special.transit` 默认在 64 格内匹配站点，最短行程为 32 格，重复计次冷却为 15 秒。同站往返和只刷闸未乘车的操作不计入线路客流。

`MineCartGates` 将注册信息写入 `minecart-gates.yml`，`MineCartStatsStore` 将刷闸和行程数据写入 SQLite 文件 `minecart-stats.db`。安装 Dynmap 后，`minecart.special.dynmap` 默认搜索 `line-` 开头的标记集并在 128 格内关联站点。网页地图中勾选默认隐藏的 `metro-heatmap` 图层即可查看客流。
