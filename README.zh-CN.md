# HammerCore

[English](README.md)

HammerCore 为 Paper 和 Folia 提供专属矿车、世界保护、信息栏和跨插件联动。玩家可以在闸机借还矿车、查看热门线路或补领活动奖励。管理员可限制袭击频率，设置酿造自动化、配方查询和体温联动。

## 安装与配置

停服后将[构建产物](docs/building.md)放入 `plugins/`，启动后在 `plugins/HammerCore/` 调整 `config.yml` 和 `messages.yml`。开放给玩家前，先核对世界名、重生点、保护范围和快捷操作执行的命令。`settings.enabled` 控制功能总开关。

| 配置段 | 用途 |
| --- | --- |
| `world-protection`、`anti-raid-farm` | 按世界限制破坏与爆炸，设置袭击冷却及豁免权限 |
| `info-bar`、`action-bar` | 调整显示内容和刷新周期，按需安装 PlaceholderAPI 和 Floodgate |
| `util.quick-actions` | 设置换手、丢弃物品和使用时钟时触发的操作 |
| `cauldron-interact` | 配合 BreweryX 自动加水、装瓶、投料和蒸馏 |
| `element-temperature` | 配合 ProjectKorra 与 RealisticSeasons 修正火、水元素玩家的体温，默认跳过拥有 `elementtemperature.exempt` 权限的玩家 |
| `minecart` | 配置[专属矿车与闸机](docs/minecart.md)及 [Nexo 配方与方块](docs/nexo.md) |

## 命令与权限

| 命令 | 权限 | 作用 |
| --- | --- | --- |
| `/menu` | 按 `util.quick-actions.menu-permission` 选择入口 | 打开菜单 |
| `/hammercore minecart` | `hammercore.minecart` | 领取专属矿车 |
| `/hammercore toggle minecart` | `hammercore.toggle` | 切换个人下车收车设置 |
| `/hammercore rewards` | `hammercore.rewards` | 补领[活动奖励](docs/event-rewards.md) |
| `/hammercore restorevillagers [半径]` | `hammercore.restorevillagers` | 恢复附近优化过的村民 |
| `/hammercore ride [clean]` | `hammercore.ride` | 骑乘目标实体，或用 `clean` 移除自身乘客 |
| `/hammercore say <文本>` | `hammercore.say` | 以当前玩家身份发送单个参数的聊天内容 |
| `/hammercore admin <操作>` | `hammercore.admin` 和对应的 `hammercore.admin.<操作>` | 管理地标、代发聊天或触发指定特效 |
| `/hammercore status`、`/hammercore reload` | `hammercore.status`、`hammercore.reload` | 查看状态、重载配置 |
| `/cauldroninteract status`、`/ci reload` | `cauldroninteract.admin` | 检查酿造自动化、重载配置 |
| `/elementtemp status`、`/elementtemp reload` | `elementtemperature.admin` | 检查体温修正、重载配置 |

`hammercore.admin` 汇总管理权限。通过 `/ci reload` 或 `/elementtemp reload` 重载时，还需 `hammercore.reload`。新增命令时同步更新 [plugin.yml](src/main/resources/plugin.yml) 与 `command/sub`，联动逻辑放在 `feature` 对应包中。
