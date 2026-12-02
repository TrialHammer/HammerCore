# HammerCore

给 Paper 或 Folia 生存服加上保护、快捷动作和插件联动。它可以限制反复刷袭击、恢复经过 AntiVillagerLag 优化的村民，并把菜单或御术动作绑定到常用按键。

## 安装

把与你的服务端版本匹配的 JAR 放入 `plugins/` 后启动。基础功能可独立运行。在 `plugins/HammerCore/` 编辑功能和文字，再用 `/hammercore reload` 应用。坏 YAML 或高版本配置不会取代当前设置，迁移前的文件留在同目录。[构建](docs/building.md) · [功能配置](src/main/resources/config.yml) · [玩家文案](src/main/resources/messages.yml)

## 只装需要的联动

| 需求 | 额外插件 |
| --- | --- |
| 酿造锅自动化 | BreweryX |
| 火宗、水宗校正季节温度 | ProjectKorra、RealisticSeasons |
| 动作栏中的占位符 | PlaceholderAPI |
| 基岩版专用处理 | Floodgate |
| 数据包过滤 | ProtocolLib。没装时动作栏改用 Paper 原生方式 |
| Innova 配方目录和字形 | [Nexo 与可选 PacketEvents](docs/innova.md) |
| 创建和管理展示框锁 | [CodFrame 的 TrialHammer 分支](https://github.com/TrialHammer/CodFrame)。没装时 HammerCore 只继续保护已标记的框 |

| 命令 | 用途 | 权限 |
| --- | --- | --- |
| `/hammercore status` | 查看功能状态 | `hammercore.status` |
| `/hammercore reload` | 重读功能配置和文案 | `hammercore.reload` |
| `/ci status` | 检查酿造联动 | `cauldroninteract.admin` |
| `/elementtemp status` | 检查元素温度联动 | `elementtemperature.admin` |

上述节点包含在 `hammercore.admin`，默认给 OP。

## 从 CauldronInteract 或 ElementTemperature 切换

首次安装或升级到配置 v10 时，HammerCore 会读取相邻数据目录中的已知字段。已有 HammerCore 配置优先，原文件不改动。旧插件仍在运行时不会重复启用同一功能。确认设置导入后，再停服移除被替换的独立插件 JAR。之后的重载不会反复导入。

快捷动作只在对应命令可用时接管按键。菜单主命令不可用时会尝试备用命令，均不可用时照常交换副手或丢弃物品。纪念品传送点必须是一个名称，只能用字母、数字、点、下划线和连字符。
