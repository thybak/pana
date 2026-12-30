import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
}

val speechEngine = providers.gradleProperty("panaSpeechEngine").orElse("tinyasr").get()
require(speechEngine in setOf("vosk", "tinyasr")) { "panaSpeechEngine must be vosk or tinyasr" }
val tinyAsr = speechEngine == "tinyasr"
// Keep generated resources and APKs separate when alternating between engines.
if (!tinyAsr) layout.buildDirectory.set(file("build/vosk"))

android {
    namespace = "es.pana"
    compileSdk = 36
    defaultConfig {
        applicationId = "es.pana.local"
        manifestPlaceholders["appLabel"] = "Pana"
        minSdk = 31
        targetSdk = 36
        versionCode = 5
        versionName = "0.5.0"
        testInstrumentationRunner = "es.pana.RecognitionReplayRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    sourceSets.getByName("main") {
        kotlin.directories.add("src/$speechEngine/kotlin")
        assets.directories.add("src/$speechEngine/assets")
    }
    sourceSets.getByName("test").kotlin.directories.add("src/${speechEngine}Test/kotlin")
    val replaySources = "src/replay/kotlin"
    sourceSets.getByName("test").kotlin.directories.add(replaySources)
    sourceSets.getByName("androidTest").kotlin.directories.add(replaySources)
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
    if (!tinyAsr) {
        implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
        implementation("com.alphacephei:vosk-android:${libs.versions.vosk.get()}@aar")
    }
}

abstract class PrepareTinyAsr : DefaultTask() {
    @get:InputFile abstract val script: RegularFileProperty
    @get:InputDirectory abstract val nativeSources: DirectoryProperty
    @get:Internal abstract val sdk: DirectoryProperty
    @get:OutputDirectory abstract val assets: DirectoryProperty
    @get:OutputDirectory abstract val libraries: DirectoryProperty
    @get:Inject abstract val executor: ExecOperations

    @TaskAction
    fun prepare() {
        executor.exec {
            commandLine("bash", script.get().asFile, sdk.get().asFile, assets.get().asFile.parentFile)
        }
    }
}

if (tinyAsr) {
    val prepareTinyAsr = tasks.register<PrepareTinyAsr>("prepareTinyAsr") {
        script.set(rootProject.file("tinyasr.sh"))
        nativeSources.set(layout.projectDirectory.dir("src/tinyasr/native"))
        sdk.set(androidComponents.sdkComponents.sdkDirectory)
        assets.set(layout.buildDirectory.dir("generated/tinyasr/assets"))
        libraries.set(layout.buildDirectory.dir("generated/tinyasr/jniLibs"))
    }
    androidComponents.onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(prepareTinyAsr, PrepareTinyAsr::assets)
        variant.sources.jniLibs?.addGeneratedSourceDirectory(prepareTinyAsr, PrepareTinyAsr::libraries)
    }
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

if (!tinyAsr) androidComponents.onVariants { variant ->
    val prepareSpanish = tasks.register<PrepareSpanish>(
        "prepare${variant.name.replaceFirstChar { it.uppercase() }}Spanish"
    ) {
        archive.set(rootProject.file("$model.zip"))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(prepareSpanish, PrepareSpanish::outputDirectory)
}
