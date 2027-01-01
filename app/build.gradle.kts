import java.util.Properties
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The release workflow checks the vX.Y.Z tag against this line; versionCode is derived from it.
val appVersion = "1.7.0"
val appVersionCode = appVersion.split(".").map(String::toInt).let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "minor and patch must stay below 100" }
    major * 10000 + minor * 100 + patch
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.glaida"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "app.glaida"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }

    buildTypes {
        debug {
            // English (XA) and Arabic (XB) show texts that can't be translated yet.
            isPseudoLocalesEnabled = true
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Android's settings list the languages of the values folders.
        generateLocaleConfig = true
        // Without this, libraries would bring texts in languages that the app doesn't have.
        // They have Chinese by country and the app by script, so it needs both.
        localeFilters += listOf(
            "en", "de", "es", "fr", "in", "it", "ja", "ko", "pt-rBR", "ru", "tr", "b+zh+Hans", "b+zh+Hant", "zh-rCN", "zh-rTW",
        )
    }

    // The language can be another one than the phone's, so a bundle has to contain them all.
    bundle.language.enableSplit = false

    // Robolectric can then resolve the app's texts.
    testOptions.unitTests.isIncludeAndroidResources = true

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

/** Copies the license texts into the app's assets, where the Licenses page reads them. */
abstract class CopyLegalTexts @Inject constructor(private val fs: FileSystemOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val texts: ConfigurableFileCollection
    @get:OutputDirectory abstract val assets: DirectoryProperty

    @TaskAction fun copy() {
        fs.sync { from(texts); into(assets.dir("legal")) }
    }
}

val copyLegalTexts = tasks.register<CopyLegalTexts>("copyLegalTexts") {
    texts.from(rootProject.files("LICENSE", "NOTICES"), rootProject.fileTree("licenses"))
}

androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyLegalTexts, CopyLegalTexts::assets) }

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/** Takes mutagen and yt-dlp out of youtubedl-android, so the tests use the versions that are in the app. */
abstract class UnpackMutagen : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val library: ConfigurableFileCollection
    @get:OutputDirectory abstract val into: DirectoryProperty

    @TaskAction fun unpack() {
        val out = into.get().asFile.apply { deleteRecursively(); mkdirs() }
        ZipFile(library.singleFile).use { aar ->
            aar.getInputStream(aar.getEntry("res/raw/ytdlp")).use { from -> out.resolve("yt-dlp").outputStream().use { from.copyTo(it) } }
            ZipInputStream(aar.getInputStream(aar.getEntry("jni/arm64-v8a/libpython.zip.so"))).use { python ->
                generateSequence { python.nextEntry }.filter { !it.isDirectory && "/site-packages/mutagen/" in it.name }.forEach { e ->
                    val file = out.resolve(e.name.substringAfter("/site-packages/"))
                    check(file.canonicalPath.startsWith(out.canonicalPath + File.separator)) { "Bad path ${e.name}" }
                    file.parentFile.mkdirs()
                    file.outputStream().use { python.copyTo(it) }
                }
            }
        }
    }
}

val pythonLibrary = configurations.create("pythonLibrary") { isTransitive = false; isCanBeConsumed = false }

val unpackMutagen = tasks.register<UnpackMutagen>("unpackMutagen") {
    library.from(pythonLibrary)
    into.set(layout.buildDirectory.dir("mutagen"))
}

tasks.withType<Test>().configureEach {
    dependsOn(unpackMutagen)
    systemProperty("glaida.mutagen", layout.buildDirectory.dir("mutagen").get().asFile.path)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.webkit)
    implementation(libs.coil.compose)
    implementation(libs.reorderable)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.materialkolor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    implementation(libs.youtubedl.aria2c)

    // youtubedl-android and Media3 ask for old versions of these, with known vulnerabilities.
    constraints {
        listOf(
            libs.jackson.core,
            libs.jackson.databind,
            libs.jackson.annotations,
            libs.commons.compress,
            libs.commons.io,
            libs.guava,
        ).forEach {
            implementation(it) { because("the versions other libraries ask for have known vulnerabilities") }
        }
        // Lint and KSP run on their own, apart from the plugins in the root build.gradle.kts.
        libs.bundles.build.tool.fixes.get().forEach {
            androidLintTool(it) { because("the versions the build tools ask for have known vulnerabilities") }
            ksp(it) { because("the versions the build tools ask for have known vulnerabilities") }
        }
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    pythonLibrary(variantOf(libs.youtubedl.library) { artifactType("aar") })
}
