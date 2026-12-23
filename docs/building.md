# 构建 HammerCore

## 准备编译依赖

在仓库的 `libs/` 放置以下文件。它们不随插件打包，也不等于需要在服务端全装一遍。[Gradle 构建配置](../build.gradle.kts)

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

没有 GUI stub 时，将 `triumph-gui-3.2.0-SNAPSHOT.jar` 放入 `build-stubs/nexo-gui/`。
Gradle 会通过 Python 3 调用 `relocate.py`，将重定位的编译依赖写入 `build/stubs/`。
`scripts/build.sh` 也可在两者都缺失时从 TriumphTeam 获取源 JAR。不要在服务端安装 stub。

## 构建和测试

使用 JDK 25 和 Gradle 9.5.0 包装器。默认依赖为 Paper 26.4.1.build.76-alpha。
本地依赖仓库按 `/servers/test/libraries`、`/servers/innova/libraries` 和本机 Maven 缓存的顺序查找。
Lombok 仅参与编译。JUnit 5、Mockito 的 Java agent、Byte Buddy 和 SQLite 驱动仅用于测试。
插件 JAR 不包含服务器或联动插件的类，`nexo-preset/` 资源原样打包。

```bash
./gradlew test build
bash scripts/build.sh
```

Gradle 生成 `build/libs/HammerCore-1.4.0-26.4.1.jar`，脚本额外复制到同名的 `dist/` 文件。
插件声明 API 1.21.4 和 Folia 支持，编译目标为 Java 21 字节码。
服务端需要满足自身及所选联动插件的 Java 版本要求。以下两种命令可切换到较旧的 API：

```bash
./gradlew -PpaperVersion=1.21.4-R0.1-SNAPSHOT test build
PAPER_API_VERSION=1.21.11 bash scripts/build.sh
```

部署 Innova 不需要自建额外兼容插件。见 [Innova 部署](innova.md)。
