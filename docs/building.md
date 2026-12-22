# 构建 HammerCore

## 准备编译依赖

在仓库的 `libs/` 放置以下文件。它们不随插件打包，也不等于需要在服务端全装一遍。[pom.xml](../pom.xml)

| 文件 | 编译用途 |
| --- | --- |
| `ItemEdit-4.0.2.jar` | 读取活动代币模板 |
| `LuckPerms-Bukkit-5.5.96.jar` | 保存活动称号权限 |
| `BreweryX-3.7.1.jar` | 酿造联动 |
| `ProjectKorra-1.12.0.jar` | 御术联动 |
| `CoreProtect-24.1.jar` | 日志联动 |
| `Nexo-1.30.jar` | 物品与资源包联动 |
| `Dynmap-3.7.jar` | 地图标记与地铁热力图联动 |
| `packetevents-spigot-2.14.0.jar` | 数据包联动 |
| `creative-api-1.15.4.jar` | Nexo 公开 API 的字形类型 |
| `nexo-gui-api.jar` | 仅供编译的 GUI stub |

没有 GUI stub 时，构建脚本用 Python 3 重定位 `build-stubs/nexo-gui/triumph-gui-3.2.0-SNAPSHOT.jar`。原 JAR 也不存在时，用 `curl` 从 TriumphTeam 下载。不要把 stub 装进服务端的 `plugins/`。

## 打包

从仓库根目录用 JDK 25 和 Maven 运行。

```bash
bash scripts/build.sh
PAPER_API_VERSION=1.21.11 bash scripts/build.sh
```

分别生成 `dist/HammerCore-1.4.0-26.3.jar` 和 `dist/HammerCore-1.4.0-1.21.11.jar`。选与你的 Paper 或 Folia 服务端匹配的产物。直接跑 `mvn test` 前要备齐表中的文件，这个命令不会生成 stub。

部署 Innova 不需要自建额外兼容插件。见 [Innova 部署](innova.md)。
