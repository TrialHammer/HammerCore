# Build HammerCore

Use a JDK and the Gradle wrapper. Place `hammer-commons` beside this repository. The composite build in [settings.gradle.kts](../settings.gradle.kts) resolves `ink.ziip.hammer:hammer-commons` and includes shared classes in the plugin.

Gradle also uses Maven repositories or an optional local Paper `libraries/` directory. Prepare these APIs in `libs/` under the names in the [build script](../build.gradle.kts). Install only the integrations you use on the server.

| Feature | Compile dependencies |
| --- | --- |
| Brewing, bending and auditing | BreweryX, ProjectKorra, CoreProtect |
| Maps and rewards | Dynmap, ItemEdit, LuckPerms Bukkit |
| Items, glyphs and packets | Nexo, creative-api, PacketEvents Spigot, `nexo-gui-api.jar` |

If the GUI API is missing, put the required triumph-gui snapshot JAR in `build-stubs/nexo-gui/`. The `generateGuiStub` task uses Python to relocate interfaces for compilation only.

Run `./gradlew test build`. Find the plugin in `build/libs/` or use `bash scripts/build.sh` to copy it to `dist/`. To select another Paper API, pass `-PpaperVersion=<coordinate>` with the desired dependency value. The plugin excludes JUnit, Mockito and the test SQLite driver.
