import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":processors"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
}

compose.desktop {
    application {
        mainClass = "top.haicube.hcl.desktop.MainKt"
        nativeDistributions {
            // AutoMemory uses the Windows system-memory bean from com.sun.management.
            modules("java.management", "jdk.management")
            packageName = "HaiCubeLauncher"
            packageVersion = "2.4.0"
            description = "HaiCubeLauncher for Windows"
            vendor = "HaiCube"
            copyright = "© HaiCube"
            windows {
                // White circular club emblem, used for the portable launcher icon.
                iconFile.set(project.file("src/main/resources/branding/hcl.ico"))
            }
        }
    }
}
