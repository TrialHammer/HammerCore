# 专属矿车与闸机

服务器下发的特殊矿车：每名玩家同时只能持有一辆，回收或损毁后才能再领。矿车物品和实体都带标记，只有服务器下发的那一辆能被回收，玩家自己合成的普通矿车不会被误认。

## 玩家用法

| 命令 | 作用 |
| --- | --- |
| `/hammercore minecart` | 领取专属矿车，等同于 `claim` |
| `/hammercore minecart recover` | 主手拿着矿车时归还，并释放领取资格 |
| `/hammercore minecart status` | 查看当前状态（未领取 / 未放置 / 已放置） |
| `/hammercore minecart use` | 闸机动作：没车就发，有车就收 |

闸机方块不需要命令：右键已注册的闸机即可完成领取或回收。右键时如果主手正拿着矿车，就是回收；空手且没有车，就是领取。

## 管理员用法

| 命令 | 作用 |
| --- | --- |
| `/hammercore minecart gate add` | 把准星所指（6 格内）的方块注册为闸机 |
| `/hammercore minecart gate list [页码]` | 分页列出全部闸机，每页 10 条，带序号 |
| `/hammercore minecart gate remove` | 取消准星所指方块的注册 |
| `/hammercore minecart gate remove <序号>` | 按 `list` 里的序号删除 |
| `/hammercore minecart gate clear confirm` | 清空全部注册 |
| `/hammercore minecart admin reset <玩家>` | 强制释放某位玩家的领取资格 |

闸机判定的是"坐标 + 该位置的方块材质"，与方块来自哪个插件无关。线上把 Nexo 方块放在注册坐标上即可；材质被换掉后闸机自动失效，换回同种方块或重新 `add` 恢复。

## 行为规则

| 场景 | 结果 | 领取资格 |
| --- | --- | --- |
| 下车（自动收车开启） | 带标记矿车进背包，背包满则掉在脚下并提示 | 保留 |
| 主手打掉已放置的车 | 取消原版销毁，矿车还给车主（不是击打者） | 保留 |
| 仙人掌、岩浆、爆炸、虚空 | 取消原版销毁，不掉落任何物品 | 释放 |
| 主手 `recover` | 消耗该物品 | 释放 |
| 已放置时 `recover` | 按记录的实体 UUID 移除 | 释放 |
| 物品丢失、烧毁、超时消失、被容器吸走 | 自动释放并提示 | 释放 |
| 非本人拾取掉落物 | 取消拾取 | 不变 |
| 主动丢出矿车 | 默认取消，提示改用 `recover` | 不变 |
| 创造模式放置 | 提示物品不会被消耗，物品栏里那辆仍存在 | 不变 |

下车自动收车仍受 `/hammercore toggle minecart` 控制；即使关掉，`recover` 也能移除世界里那辆车。

## 配置

`config.yml`（当前 schema 版本 12）：

```yaml
minecart:
  enabled: true
  remove-on-leave: true
  special:
    enabled: true          # 专属矿车总开关
    allow-drop: false      # 是否允许玩家把矿车丢到地上
```

`settings.enabled`、`minecart.enabled`、`minecart.special.enabled` 任一为 false 时，领取与闸机都不生效。

## 权限

| 节点 | 默认 | 说明 |
| --- | --- | --- |
| `hammercore.minecart` | 所有玩家 | 领取、回收、使用闸机 |
| `hammercore.minecart.admin` | OP | 闸机管理与强制释放 |

两个节点都挂在 `hammercore.admin` 之下。

## 数据存储

领取状态存在玩家 PDC，随 playerdata 原子保存，不需要额外文件：

| 键 | 位置 | 含义 |
| --- | --- | --- |
| `hammercore:claim_cart` | 玩家 | 当前 cartId，存在即表示已占用 |
| `hammercore:claim_entity` | 玩家 | 已放置时的实体 UUID |
| `hammercore:cart_id` | 物品 / 实体 | 矿车标记，放置时从物品复制到实体 |
| `hammercore:cart_owner` | 物品 / 实体 | 车主 UUID |
| `hammercore:cart_destroyed` | 实体 | 临时标记，避免损毁与下车重复结算 |

每次领取都会生成新的 cartId，旧车和旧物品因此自动失效，不能用来刷取。

闸机坐标存在 `plugins/HammerCore/minecart-gates.yml`，一行一个：

```yaml
gates:
- world|10|64|20|STONE
- world|11|64|20|NOTE_BLOCK
```

命令改动会立即写盘，`/hammercore reload` 会重新读取该文件。

## 文件清单

| 文件 | 作用 |
| --- | --- |
| `feature/minecart/MineCartClaim.java` | 领取记录值对象：cartId、实体 UUID、解析与匹配 |
| `feature/minecart/MineCartClaims.java` | 玩家 PDC 的读写封装 |
| `feature/minecart/SpecialMineCart.java` | 标记读写、生成带标记物品、进背包或掉落、查找与移除 |
| `feature/minecart/SpecialMineCartListener.java` | 放置打标、损毁结算、拾取与丢出拦截、物品形态销毁跟踪、创造模式提示 |
| `feature/minecart/MineCartService.java` | 业务入口：`claim` / `recover` / `use` / `status`，含 500ms 点击节流 |
| `feature/minecart/MineCartGateListener.java` | 右键命中注册闸机时调用 `use`，并取消方块自身交互 |
| `feature/minecart/MineCartGates.java` | 闸机注册表与 `minecart-gates.yml` 持久化 |
| `command/sub/MineCartCommand.java` | `/hammercore minecart` 的命令分发与补全 |
| `listener/MineCartListener.java` | 下车自动收车，命中专属矿车时改走带标记的物品 |
| `manager/CommandManager.java` | 注册 `minecart` 子命令 |
| `manager/ListenerManager.java` | 加载闸机注册表，按开关注册相关监听器 |
| `manager/ConfigManager.java` | 读取 `minecart.special.*` |
| `manager/MessageManager.java` | 新增 `lines()`，用于读取物品 lore 列表 |
| `resources/config.yml` | 新增 `minecart.special` 段，版本升到 12 |
| `resources/messages.yml` | 新增 `minecart.*` 文案 |
| `resources/plugin.yml` | 新增两个权限节点 |

## 测试

```bash
bash scripts/build.sh
```

`MineCartClaimTest` 覆盖 placed/item 转换、陈旧 cartId、损坏数据降级；`MineCartGatesTest` 覆盖坐标匹配、删除、数值排序、清空和重启后仍存在。

## 未来：Nexo 专用闸机方块

如果改用 Nexo 自定义方块并希望它自动成为闸机，只需新增一个 `NexoBlockInteractEvent`（或 `NexoFurnitureInteractEvent`）监听器，匹配方块 id 后调用 `MineCartService.use(player)` 即可，业务逻辑与节流都无需改动；届时按此预留方案补写实现。
