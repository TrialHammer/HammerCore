# Innova 配方与字形

这页只用于 Innova 部署。普通生存服不需要依此安装 Nexo 或 PacketEvents。

## 替换旧兼容层

停服，备份旧 HammerCore，替换 JAR 并移出 `InnovaGlyphCompat.jar` 与 `InnovaNativeCompat.jar`。保留 Nexo 和现有字形、资源包配置，避免内置版和独立版同时处理同一内容。

## 在游戏中检查

1. 用 `/innovacatalog [关键词]` 打开目录。权限是 `innova.catalog`，默认给玩家。一级分类按 Nexo 物品文件组织，只显示有可查配方的分类。
2. 点进一个物品。应能预览 Nexo 实际注册的配方并返回原列表。烧制配方还显示原料、设备、成品和烧制时间。
3. 如果没有 `innova_catalog_recipe` 和 `innova_catalog_cooking` 字形，菜单应回退到 Nexo 的配方预览背景。

## 哪些东西会变

同时启用 PacketEvents 和 Nexo 时，插件为发送给 Java 客户端的菜单、聊天、动作栏和顶部 BossBar 标题里的 `U+EB20–U+EB33` 指定 `nexo:shift`，为 HammerPKAddons 法力格指定 `nexo:default`。不改资源包的码位或宽度，也不要求重打包 CMI、DeluxeTags 或 HammerPKAddons。物品文本只处理 Tags 和个人信息菜单的上半栏，不改服务端物品或签名聊天正文。

旧所有者标记的家具仍受保护。桥接只负责 Innova 布局使用的 Nexo 字形和位移，不提供旧皮肤恢复、特殊挖掘工具或挖石头掉化石。
