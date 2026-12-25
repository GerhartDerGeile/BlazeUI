import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    `maven-publish`
}

group = "io.github.gerhartdergeile"
version = "0.1.0-SNAPSHOT"

abstract class CopyLegalResourcesTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val legalFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val metaInf = outputDir.get().asFile.resolve("META-INF")
        metaInf.mkdirs()
        legalFiles.files.forEach { file ->
            val targetName = when (file.name) {
                "LICENSE" -> "LICENSE-BlazeUI-Apache-2.0.txt"
                "NOTICE" -> "NOTICE-BlazeUI.txt"
                else -> file.name
            }
            file.copyTo(metaInf.resolve(targetName), overwrite = true)
        }
    }
}

android {
    namespace = "io.github.gerhartdergeile.blazeui"
    compileSdk = 36

    defaultConfig {
        // Android 13: first version with RuntimeShader (AGSL), which the glass material needs.
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

androidComponents {
    onVariants { variant ->
        val taskName = "copy${variant.name.replaceFirstChar { it.uppercase() }}LegalResources"
        val task = tasks.register<CopyLegalResourcesTask>(taskName) {
            legalFiles.from(rootProject.files("LICENSE", "NOTICE"))
        }
        variant.sources.resources?.addGeneratedSourceDirectory(task, CopyLegalResourcesTask::outputDir)
    }
}

// Local Maven publication for now (./gradlew :blazeui:publishToMavenLocal); Maven Central comes with 0.1.
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "io.github.gerhartdergeile"
            artifactId = "blazeui"
            version = project.version.toString()
            afterEvaluate { from(components["release"]) }
            pom {
                name = "BlazeUI"
                description = "Jetpack Compose library for Android with SwiftUI-inspired APIs, refractive glass rendering, and spring-based motion."
                url = "https://github.com/GerhartDerGeile/BlazeUI"
                licenses {
                    license {
                        name = "The Apache License, Version 2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                    }
                    license {
                        name = "SIL Open Font License, Version 1.1 (bundled Inter font only)"
                        url = "https://scripts.sil.org/OFL"
                    }
                }
            }
        }
    }
}

dependencies {
    // `api`: an app without a Compose BOM of its own gets the versions of `ui` and `foundation` from here.
    api(platform("androidx.compose:compose-bom:2025.05.01"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    // BackHandler: the back gesture closes open menus, dialogs and the search.
    implementation("androidx.activity:activity-compose:1.10.1")
    testImplementation("junit:junit:4.13.2")
}
