import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.6.11"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

group = "com.umairdevus.pakgrab"
version = "0.1.0"

repositories {
    google()
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

compose.desktop {
    application {
        mainClass = "com.umairdevus.pakgrab.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb, TargetFormat.AppImage)
            packageName = "PakGrab"
            packageVersion = "0.1.0"
            description = "Fast, private video downloader"
            vendor = "Umair Saeed"
            copyright = "PakGrab by Umair Saeed. GPL-3.0 licensed."
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            linux {
                shortcut = true
                menuGroup = "Multimedia"
                iconFile.set(project.file("../assets/icons/pakgrab_512.png"))
            }
            windows {
                menu = true
                shortcut = true
                iconFile.set(project.file("../assets/icons/pakgrab.ico"))
                upgradeUuid = "a8f0b656-3f16-4dda-8d6e-9a6f5c7c2b1e"
            }
        }
    }
}
