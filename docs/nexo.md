# Nexo 配方与方块

安装 Nexo 后启用 `settings.enabled`，移除功能重叠的旧字形和家具兼容插件并重启。`NexoIntegration` 在启动时安装字形支持与 `NexoMechanicsRegisteredEvent` 监听，重载 Nexo 或 HammerCore 时自动刷新配方目录、家具保护、织机、闸机和音符盒兼容层。

## 查找配方

玩家默认拥有 `innova.catalog` 权限。用 `/innovacatalog` 浏览目录，在命令后追加关键词即可筛选。目录按 Nexo 物品文件分组，只列出有可预览配方的分类。点击物品可查看原料和成品，烧制页还显示设备和耗时，返回后可继续浏览。

| 组件 | 数据来源与行为 |
| --- | --- |
| `NexoRecipeCatalog`、`NexoCatalogRecipeView` | 读取 Nexo 注册的物品和配方，提供只读预览 |
| `NexoFurnitureProtection` | 对带有归属标记的家具，仅允许所有者或具有 `codframe.admin` 的玩家破坏、损伤或旋转 |
| `NexoFabricLoom` | 织机交易和预览共用配方规则 |
| `NexoBuiltinGlyphs`、`NexoShiftPackets` | 识别适配的字形布局后，通过 PacketEvents 为容器上半区、聊天、HUD、Tab 列表与计分板中的旧文本指定偏移字体，缺少依赖时沿用默认字体 |
| `NexoMineCartGate` | 按预设和方块 ID 在放置时注册[地铁闸机](minecart.md)；仅对已注册闸机响应交互与保护，未注册的历史异常音符盒会在交互或挖掘时自动恢复为原版音符盒 |

## 状态隔离的原版音符盒与红石更新

在 Paper 的 `config/paper-global.yml` 中将 `block-updates.disable-noteblock-updates` 设为 `true`（推荐，重启服务端生效）。在此模式下：

- 所有普通音符盒的底层方块状态永久固定为 `instrument=harp,note=0,powered=false`，客户端与服务端均**不会**切入任何 Nexo `custom_variation` 自定义方块状态，彻底消除模型闪烁、误掉落 Nexo 物品及被闸机误锚定的问题。
- `NexoNoteBlocks` 通过 Nexo 的区块 `CustomBlockData` 存储每个原版音符盒的音高（`0..24`）、充能状态与上下方有效乐器（支持全部原版底座方块、铜号角、生物头颅及玩家头颅自定义音效，48 格 `RECORDS` 声道播放），活塞推动或破坏时自动随区块持久数据迁移或清理。
- 当玩家调音、红石充能变化，或音符盒上下方方块改变有效乐器（如活塞-侦测器型自激 TNT 复制机）时，直接向周围方块发送原版邻居形状更新与红石邻居更新，完整支持红石音乐、侦测器脉冲、QC/BUD 活塞与各类 TNT 复制机，且无需临时替换为 `BARRIER`。

| 配置 | 作用 |
| --- | --- |
| `nexo.note-blocks-enabled` | 启用原版音符盒兼容层（默认 `true`） |
| `nexo.vanilla-note-blocks` | 可选历史音符盒坐标列表；区块加载时若存在非默认原版状态则自动迁移至区块持久数据并归零外观状态 |
| `nexo.automatic-redstone` | 仅在未开启 `disable-noteblock-updates` 时的降级物理过滤开关 |
