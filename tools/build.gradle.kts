import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

application {
    mainClass.set("com.ngstudio.tools.MainKt")
}

dependencies {
    implementation(project(":game-core"))
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
    maxHeapSize = "8g"
    jvmArgs("-Xss64m")
}
