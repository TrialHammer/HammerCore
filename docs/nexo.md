# Nexo 配方与方块

安装 Nexo 后启用 `settings.enabled`，移除功能重叠的旧字形和家具兼容插件并重启。`NexoIntegration` 在启动时安装字形支持，重载时重新注册配方目录、家具保护、织机、闸机和音符盒监听器。

## 查找配方

玩家默认拥有 `innova.catalog` 权限。用 `/innovacatalog` 浏览目录，在命令后追加关键词即可筛选。目录按 Nexo 物品文件分组，只列出有可预览配方的分类。点击物品可查看原料和成品，烧制页还显示设备和耗时，返回后可继续浏览。

| 组件 | 数据来源与行为 |
| --- | --- |
| `NexoRecipeCatalog`、`NexoCatalogRecipeView` | 读取 Nexo 注册的物品和配方，提供只读预览 |
| `NexoFurnitureProtection` | 对带有归属标记的家具，仅允许所有者或具有 `codframe.admin` 的玩家破坏、损伤或旋转 |
| `NexoFabricLoom` | 织机交易和预览共用配方规则 |
| `NexoBuiltinGlyphs`、`NexoShiftPackets` | 识别适配的字形布局后，通过 PacketEvents 为容器上半区、聊天、HUD、Tab 列表与计分板中的旧文本指定偏移字体，缺少依赖时沿用默认字体 |
| `NexoMineCartGate` | 按预设和方块 ID 注册[地铁闸机](minecart.md) |

## 保留原版红石更新

音符盒兼容层针对 Nexo 1.30，要求 Paper 的 `block-updates.disable-noteblock-updates` 为 `false`。默认关闭自动识别且人工列表为空，普通安装可保持默认值。

| 配置 | 作用 |
| --- | --- |
| `nexo.automatic-redstone` | 自动识别红石电路中的原版音符盒 |
| `nexo.vanilla-note-blocks` | 为特殊布局指定原版音符盒，拆除电路时同步清理条目 |

修改配置或重载 Nexo 后执行 `/hammercore reload`，检查日志中的自动识别状态和人工条目数。若事件同时涉及需保护的自定义方块，优先保留 Nexo 的处理。版本或监听器不匹配时检查启动警告。
