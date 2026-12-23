# HammerCore

给 Paper 或 Folia 生存服加上保护、快捷动作和插件联动。它可以限制反复刷袭击、恢复经过 AntiVillagerLag 优化的村民，并把菜单或御术动作绑定到常用按键。

## 构建

使用 JDK 25 与 Gradle 9.5.0，在备齐[编译依赖](docs/building.md)后执行
`./gradlew test build`，产物为 `build/libs/HammerCore-1.4.0-26.4.1.jar`。
插件声明 API 1.21.4，支持 Folia，使用 Java 21 字节码。Paper 26.4.1 需要 Java 25。

## 安装

把与你的服务端版本匹配的 JAR 放入 `plugins/` 后启动。基础功能可独立运行。在 `plugins/HammerCore/` 编辑功能和文字，再用 `/hammercore reload` 应用。坏 YAML 或高版本配置不会取代当前设置，迁移前的文件留在同目录。[构建](docs/building.md) · [专属矿车与闸机](docs/minecart.md) · [功能配置](src/main/resources/config.yml) · [玩家文案](src/main/resources/messages.yml)

## 只装需要的联动

| 需求 | 额外插件 |
| --- | --- |
| 酿造锅自动化 | BreweryX |
| 火宗、水宗校正季节温度 | ProjectKorra、RealisticSeasons |
| 动作栏中的占位符 | PlaceholderAPI |
| 基岩版专用处理 | Floodgate |
| 数据包过滤 | ProtocolLib。没装时动作栏改用 Paper 原生方式 |
| Innova 配方目录、字形和可选地铁闸机方块 | [Nexo 与可选 PacketEvents](docs/innova.md) · [专属矿车与闸机](docs/minecart.md) |
| 地铁站点关联与客流热力图 | dynmap（可选，生成默认折叠的 `地铁客流热力` 图层） |
| 创建和管理展示框锁 | [CodFrame 的 TrialHammer 分支](https://github.com/TrialHammer/CodFrame)。没装时 HammerCore 只继续保护已标记的框 |

| 命令 | 用途 | 权限 |
| --- | --- | --- |
| `/hammercore admin landmark` | 切换个人地标维护模式，维护时右键和 Shift + 右键展示框均不传送，退出服务器自动关闭 | `hammercore.admin` 和 `hammercore.admin.landmark` |
| `/hammercore rewards` | [领取尚未入包的活动幸运星](docs/event-rewards.md)，只可领取本人奖励 | `hammercore.rewards`（默认开放） |
| `/hammercore status` | 查看功能状态 | `hammercore.status` |
| `/hammercore minecart` | 领取服务器下发的专属矿车 | `hammercore.minecart` |
| `/hammercore minecart recover` | 归还专属矿车并释放领取资格 | `hammercore.minecart` |
| `/hammercore minecart stats [top\|routes\|station]` | 查看地铁站点热度排行与上下车路线统计 | `hammercore.minecart` |
| `/hammercore minecart gate <add\|bind\|unbind\|auto-bind\|info\|list\|remove\|clear>` | 注册并管理闸机方块与地铁站点关联 | `hammercore.minecart.admin` |
| `/hammercore reload` | 重读功能配置和文案 | `hammercore.reload` |
| `/ci status` | 检查酿造联动 | `cauldroninteract.admin` |
| `/elementtemp status` | 检查元素温度联动 | `elementtemperature.admin` |

上述节点包含在 `hammercore.admin`，默认给 OP。
