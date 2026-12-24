plugins { java }

group = "ink.ziip.hammer"
version = "1.4.0"

repositories {
    for (root in listOf("/servers/test/libraries", "/servers/innova/libraries",
            "${System.getProperty("user.home")}/.m2/repository")) {
        maven {
            url = uri(root)
            // Server installs often contain only the artifact.
            metadataSources { artifact() }
        }
    }
    maven("https://repo.papermc.io/repository/maven-public/") {
        content { includeGroup("io.papermc.paper") }
    }
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/") {
        content { includeGroup("org.spigotmc") }
    }
    maven("https://repo.codemc.io/repository/maven-public/") {
        content { includeGroup("com.github.retrooper") }
    }
    maven("https://repo.extendedclip.com/releases/") {
        content { includeGroup("me.clip") }
    }
    maven("https://repo.dmulloy2.net/repository/public/") {
        content { includeGroup("com.comphenix.protocol") }
    }
    maven("https://repo.opencollab.dev/maven-snapshots/") {
        content { includeGroup("org.geysermc.floodgate") }
    }
    maven("https://jitpack.io") {
        content { includeGroup("com.github.ProjectKorra") }
    }
    mavenCentral()
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))
configurations.configureEach {
    if (isCanBeResolved) attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

// Server APIs are available to tests and never included in the distribution.
val provided by configurations.creating {
    isCanBeResolved = false
    isCanBeConsumed = false
    isTransitive = false
}
configurations.compileOnly { extendsFrom(provided) }
configurations.testImplementation { extendsFrom(provided) }
// The local Nexo release normally supplies the GUI API. If only the public
// API is installed, relocate the local Triumph GUI JAR for compilation.
val guiStub = file("libs/nexo-gui-api.jar")
val generateGuiStub = tasks.register<Exec>("generateGuiStub") {
    val input = file("build-stubs/nexo-gui/triumph-gui-3.2.0-SNAPSHOT.jar")
    val relocate = file("build-stubs/nexo-gui/relocate.py")
    val output = layout.buildDirectory.file("stubs/nexo-gui-api.jar").get().asFile
    inputs.files(input, relocate)
    outputs.file(output)
    commandLine("python3", relocate, input, output)
}

// The commons root JAR already contains its core, dialog and NMS modules.
val bundledCommons by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

val paperVersion = providers.gradleProperty("paperVersion").getOrElse("26.4.1.build.76-alpha")
dependencies {
    bundledCommons("ink.ziip.hammer:hammer-commons:0.2.0")
    implementation(files(bundledCommons))

    provided("io.papermc.paper:paper-api:$paperVersion") { isTransitive = false }
    provided("net.kyori:adventure-api:5.2.0") { isTransitive = false }
    provided("net.kyori:adventure-key:5.2.0") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-legacy:5.2.0") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-gson:5.2.0") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-json:5.2.0") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-commons:5.2.0") { isTransitive = false }
    provided("net.kyori:option:1.1.0") { isTransitive = false }
    provided("com.mojang:brigadier:1.3.11") { isTransitive = false }
    provided("net.kyori:adventure-text-minimessage:5.2.0") { isTransitive = false }
    provided("net.kyori:examination-api:1.3.0") { isTransitive = false }
    provided("net.kyori:examination-string:1.3.0") { isTransitive = false }
    provided("org.jetbrains:annotations:26.1.0") { isTransitive = false }
    provided("org.jspecify:jspecify:1.0.1") { isTransitive = false }
    provided("com.google.guava:guava:33.6.0-jre") { isTransitive = false }
    provided("net.md-5:bungeecord-chat:1.21-R0.2-deprecated+build.21") { isTransitive = false }
    provided("org.yaml:snakeyaml:2.6") { isTransitive = false }
    provided("org.slf4j:slf4j-api:2.0.20") { isTransitive = false }
    provided("org.apache.logging.log4j:log4j-api:2.26.1") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-plain:5.2.0") { isTransitive = false }
    provided("com.google.code.gson:gson:2.15.0") { isTransitive = false }
    provided("net.kyori:adventure-text-logger-slf4j:5.2.0") { isTransitive = false }
    provided("org.joml:joml:1.10.8") { isTransitive = false }

    testImplementation("org.junit.jupiter:junit-jupiter-api:5.13.4")
    testImplementation("org.junit.jupiter:junit-jupiter-params:5.13.4")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-commons:1.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-engine:1.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.13.4")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
    testImplementation("org.apiguardian:apiguardian-api:1.1.2")

    provided("org.geysermc.floodgate:api:2.2.5-SNAPSHOT") { isTransitive = false }
    provided("me.clip:placeholderapi:2.12.3") { isTransitive = false }
    provided("com.comphenix.protocol:ProtocolLib:5.3.0") { isTransitive = false }
    provided("com.github.retrooper:packetevents-api:2.14.0") { isTransitive = false }
    provided("it.unimi.dsi:fastutil:8.5.18") { isTransitive = false }
    provided(fileTree("libs") { include("*.jar") })
    if (!guiStub.isFile) provided(files(generateGuiStub))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testImplementation("org.mockito:mockito-core:5.24.0")
    testImplementation("net.bytebuddy:byte-buddy:1.18.8")
    testRuntimeOnly("net.bytebuddy:byte-buddy-agent:1.17.7")
    testRuntimeOnly("org.objenesis:objenesis:3.3")
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.49.1.0")
}

tasks.withType<JavaCompile>().configureEach { options.compilerArgs.add("-parameters") }

val mockitoAgent by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies { mockitoAgent("org.mockito:mockito-core:5.24.0") }
tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    doFirst { jvmArgs("-javaagent:${mockitoAgent.singleFile}") }
}

val paperLine = paperVersion.substringBefore(".build.").substringBefore("-R")
val release = "${project.version}-$paperLine"
tasks.processResources {
    inputs.property("release", release)
    filesMatching("plugin.yml") { expand("release" to release) }
}
tasks.jar {
    archiveVersion.set(release)
    dependsOn(bundledCommons)
    from({ bundledCommons.map { zipTree(it) } }) { include("ink/ziip/hammer/commons/**") }
}
