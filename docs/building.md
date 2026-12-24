# 构建 HammerCore

使用 JDK 25 和仓库内的 Gradle 9.5 包装器，Java 编译目标为 21。按 [settings.gradle.kts](../settings.gradle.kts) 在同级目录准备 `hammer-commons` 源码，构建通过复合构建解析 `ink.ziip.hammer:hammer-commons:0.2.0` 并将公共类打入插件。

## 编译依赖

Gradle 从 Maven 仓库或可选的本地 Paper 服务端 `libraries/` 目录解析依赖。按[构建脚本](../build.gradle.kts)在 `libs/` 准备下列 API，服务端只需安装实际启用的联动插件。

| 用途 | 依赖版本 |
| --- | --- |
| 酿造、御术与审计 | BreweryX 3.7.1、ProjectKorra 1.12.0、CoreProtect 24.1 |
| 地图与奖励 | Dynmap 3.7、ItemEdit 4.0.2、LuckPerms Bukkit 5.5.96 |
| 物品、字形与数据包 | Nexo 1.30、creative-api 1.15.4、PacketEvents Spigot 2.14.0、`nexo-gui-api.jar` |

缺少 GUI 接口包时，将 `triumph-gui-3.2.0-SNAPSHOT.jar` 放入 `build-stubs/nexo-gui/`。`generateGuiStub` 会调用 Python 3 重定位编译接口，生成的文件只供编译使用。

## 测试与打包

```bash
./gradlew test build
```

默认 Paper API 为 `26.4.1.build.76-alpha`，输出 `build/libs/HammerCore-1.4.0-26.4.1.jar`。可用 `-PpaperVersion=1.21.4-R0.1-SNAPSHOT` 切换编译依赖，或运行 `bash scripts/build.sh` 将成品复制到 `dist/`。JUnit 5、Mockito 和测试用 SQLite 驱动均不随插件分发。
