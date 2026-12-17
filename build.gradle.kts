plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.5.0"
}

group = "dev.commitlinestats"
version = "1.0.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        // Compile against 2025.1; the plugin only uses stable APIs, so it also runs on newer versions.
        intellijIdeaCommunity("2025.1")
    }
}

tasks.withType<JavaCompile> {
    options.release.set(21)
    options.encoding = "UTF-8"
}

intellijPlatform {
    buildSearchableOptions = false
    // The bytecode instrumentation step (runtime @NotNull checks) fails on some JDK layouts
    // ("...\Packages does not exist") and isn't needed by this plugin.
    instrumentCode = false
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "251"
            untilBuild = provider { null }
        }
    }
}
