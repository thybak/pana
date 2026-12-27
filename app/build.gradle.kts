import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
}

android {
    namespace = "es.pana"
    compileSdk = 36
    defaultConfig {
        applicationId = "es.pana.local"
        manifestPlaceholders["appLabel"] = "Pana"
        minSdk = 31
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    if (providers.gradleProperty("panaTestInstall").isPresent) {
        sourceSets.getByName("debug") {
            manifest.srcFile("src/validation/AndroidManifest.xml")
            kotlin.directories.add("src/validation/kotlin")
        }
        buildTypes.getByName("debug") {
            applicationIdSuffix = ".validation"
            manifestPlaceholders["appLabel"] = "Pana (pruebas)"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    implementation("com.alphacephei:vosk-android:${libs.versions.vosk.get()}@aar")
}

val model = "vosk-model-small-es-0.42"

abstract class PrepareSpanish : DefaultTask() {
    @get:InputFile
    abstract val archive: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun extract() {
        files.sync {
            from(archives.zipTree(archive))
            into(outputDirectory)
        }
        val folder = outputDirectory.get().asFile.resolve(archive.get().asFile.nameWithoutExtension)
        check(folder.resolve("am/final.mdl").isFile) { "Modelo Vosk incompleto" }
        folder.resolve("uuid").writeText("pana-es-042-1")
    }
}

androidComponents.onVariants { variant ->
    val prepareSpanish = tasks.register<PrepareSpanish>(
        "prepare${variant.name.replaceFirstChar { it.uppercase() }}Spanish"
    ) {
        archive.set(rootProject.file("$model.zip"))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(prepareSpanish, PrepareSpanish::outputDirectory)
}
