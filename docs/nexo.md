# Nexo 配方与方块

安装 Nexo 后启用 `settings.enabled`，移除功能重叠的旧字形和家具兼容插件并重启。`NexoIntegration` 在启动时安装字形支持，重载时重新注册配方目录、家具保护、织机和地铁闸机监听器。原版音符盒与红石/TNT 复制机兼容由独立插件 `NexoNoteblock` 提供。

## 查找配方

玩家默认拥有 `innova.catalog` 权限。用 `/innovacatalog` 浏览目录，在命令后追加关键词即可筛选。目录按 Nexo 物品文件分组，只列出有可预览配方的分类。点击物品可查看原料和成品，烧制页还显示设备和耗时，返回后可继续浏览。

| 组件 | 数据来源与行为 |
| --- | --- |
| `NexoRecipeCatalog`、`NexoCatalogRecipeView` | 读取 Nexo 注册的物品和配方，提供只读预览 |
| `NexoFurnitureProtection` | 对带有归属标记的家具，仅允许所有者或具有 `codframe.admin` 的玩家破坏、损伤或旋转 |
| `NexoFabricLoom` | 织机交易和预览共用配方规则 |
| `NexoBuiltinGlyphs`、`NexoShiftPackets` | 识别适配的字形布局后，通过 PacketEvents 为容器上半区、聊天、HUD、Tab 列表与计分板中的旧文本指定偏移字体，缺少依赖时沿用默认字体 |
| `NexoMineCartGate` | 按预设和方块 ID 在放置时注册[地铁闸机](minecart.md)；仅对已注册闸机响应交互与保护，未注册的历史异常音符盒会在交互或挖掘时自动恢复为原版音符盒 |
