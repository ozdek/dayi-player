import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Legacy builds (-Plegacy) are the lite build for Android 5.1 / Fire OS 5 (API 22): same code, minSdk 22 and the
// newest AndroidX/media3 that still support API 21 (the current ones need API 23-24). Normal builds are unchanged.
val legacy = project.hasProperty("legacy")

android {
    sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")
    namespace = "app.dayiplayer"
    compileSdk = 36

    // Google Play builds (-Pplay) are TVphile: the same code under Play's own name, icon (src/play/res) and package
    // (com.amitdevstudio.couchwave, kept from its first name, Couchwave TV), targeting Android 16 as new Play apps must.
    val play = project.hasProperty("play")
    defaultConfig {
        applicationId = if (play) "com.amitdevstudio.couchwave" else "app.dayiplayer"
        minSdk = if (legacy) 22 else 24
        targetSdk = if (play) 36 else 35
        versionCode = 175
        versionName = if (play) "1.2.4" else "0.9.87.5"
        resValue("string", "app_name", if (play) "TVphile" else "Dayı Player")
        testInstrumentationRunner = "app.dayiplayer.DayiPlayerTestRunner"
        // Each instrumented test runs in a fresh process with cleared app data.
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // F-Droid builds (-Pfdroid) leave updates to F-Droid: no GitHub check and no install permission.
        // Google Play builds leave them to Play, and also go without donation links and starting with the TV.
        buildConfigField("boolean", "SELF_UPDATE", (!project.hasProperty("fdroid") && !play).toString())
        buildConfigField("boolean", "PLAY", play.toString())
        buildConfigField("boolean", "LEGACY", legacy.toString())
        // The app's own OpenSubtitles.com API key: a repository secret, never committed. Without it viewers enter their own.
        val openSubtitlesKey = providers.environmentVariable("OPENSUBTITLES_API_KEY").getOrElse("").filter { it.isLetterOrDigit() }
        buildConfigField("String", "OPENSUBTITLES_KEY", "\"$openSubtitlesKey\"")
    }
    // The few spots where media3 1.8 (legacy) and 1.9 differ live in src/modern and src/legacy.
    sourceSets["main"].java.srcDir(if (legacy) "src/legacy/java" else "src/modern/java")
    if (project.hasProperty("fdroid")) sourceSets["release"].manifest.srcFile("src/fdroid/AndroidManifest.xml")
    if (play) {
        sourceSets["release"].manifest.srcFile("src/play/AndroidManifest.xml")
        // Build types' resources win over main's: TVphile's icon and banner replace Dayi Player's.
        listOf("debug", "release").forEach { sourceSets[it].res.srcDir("src/play/res") }
    }

    // Two builds of the same code. "lite" (ExoPlayer only) is the one released, as Dayi-Player.apk. "vlc" adds libVLC (some
    // 100 MB across chips, the optional second player); 0.9.73 was the last release with it, and it is kept so it can come
    // back. Everything else lives in src/main. src/vlc holds the real VlcEngine, src/lite an inert stand-in.
    flavorDimensions += "engine"
    productFlavors {
        create("vlc") {
            dimension = "engine"
            buildConfigField("boolean", "VLC", "true")
        }
        create("lite") {
            isDefault = true
            dimension = "engine"
            buildConfigField("boolean", "VLC", "false")
        }
    }

    // No Google-encrypted dependency list in the APK: F-Droid and IzzyOnDroid reject it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // All the tests run in one JVM, and Gradle's 512 MB fills up: the collector then runs without end, so a test
        // that waits for the screen times out, or the run never ends.
        unitTests.all { it.maxHeapSize = "3g" }
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        animationsDisabled = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        // libVLC is some 20 MB per chip type; the x86 builds (emulators, rare boxes) go without it and keep ExoPlayer.
        jniLibs.excludes += setOf("lib/x86/libvlc*.so", "lib/x86_64/libvlc*.so")
    }
}

kotlin { jvmToolchain(17) }

// The Compose entries for mapping.txt, which no release uploads: making them cost the release build about a minute.
composeCompiler { includeComposeMappingFile.set(false) }

/** The sync server's files, which the app can put in the viewer's own Cloudflare account (SyncServerSetup). */
abstract class SyncServerAssets : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val modules: ConfigurableFileCollection
    @get:OutputDirectory abstract val into: DirectoryProperty
    @TaskAction fun copy() {
        val dir = into.get().dir("sync-server").asFile.apply { deleteRecursively(); mkdirs() }
        modules.forEach { it.copyTo(File(dir, it.name)) }
    }
}
androidComponents.onVariants { variant ->
    val task = tasks.register<SyncServerAssets>("${variant.name}SyncServerAssets") {
        // main.js only adds our own server's numbers for the report relay.
        modules.from(rootProject.fileTree("sync-relay/src") { include("*.js"); exclude("main.js") })
    }
    variant.sources.assets?.addGeneratedSourceDirectory(task, SyncServerAssets::into)
}

if (legacy) {
    // No libVLC in the legacy build: too big for these boxes, and not tested on API 22.
    androidComponents.beforeVariants { v -> if (v.productFlavors.any { it.second == "vlc" }) v.enable = false }
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val v = when {
                requested.group == "androidx.media3" -> "1.8.0"
                requested.group == "org.jellyfin.media3" -> "1.8.0+1"
                requested.group == "androidx.room" -> "2.7.2"
                requested.group == "androidx.work" -> "2.10.0"
                requested.group == "androidx.activity" -> "1.11.0"
                requested.group == "androidx.lifecycle" -> "2.9.4"
                requested.group == "androidx.paging" -> "3.3.6"
                requested.group == "androidx.datastore" -> "1.1.7"
                requested.group == "androidx.tv" -> "1.0.1"
                requested.group == "io.coil-kt.coil3" -> "3.4.0"
                else -> null
            }
            if (v != null) useVersion(v)
        }
    }
}

ksp {
    arg("room.generateKotlin", "true")
    // Exported schemas let migrations be checked, so an update never wipes the viewer's data.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(if (legacy) "androidx.compose:compose-bom:2025.09.00" else libs.compose.bom.get().toString()))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    // Menu and option icons (Apache-2.0); R8 keeps only the ones used.
    implementation(libs.compose.icons)
    // Android TV home screen rows (Favorites, Recent).
    implementation(libs.tvprovider)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.tv.material)
    implementation(libs.coroutines.android)
    implementation(libs.profileinstaller)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.room.paging)
    // AC3/E-AC3/DTS/MP2 audio the TV chip cannot decode (GPL-3.0; see NOTICE).
    implementation(libs.media3.ffmpeg.decoder)
    // The optional second player (Settings → Playback → Player engine): libVLC 3.x, LGPL-2.1+ (see NOTICE).
    "vlcImplementation"(libs.libvlc)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.room.testing)
    // room-testing reads schemas with kotlinx-serialization-json 1.8.1; tests resolve against the app's
    // classpath, so the app carries the matching core (Room pulls in 1.7.3 otherwise).
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.paging.runtime)
    implementation(libs.paging.compose)
    implementation(libs.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    // rtsp:// channels (IP cameras, some providers): report #132 crashed on one.
    implementation(libs.media3.exoplayer.rtsp)
    // DASH (.mpd): most DRM-protected channels (Widevine, ClearKey, PlayReady) come this way.
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    // Recordings on a network folder (SMB 2/3).
    implementation(libs.smbj)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.work.testing)
    // Screens shown and used without a device (SettingsHomeTest).
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.uiautomator)
    // Compose's test library brings Espresso 3.5, which fails on Android 16 phones; 3.7 works on both.
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.coroutines.test)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)
}

// A failing unit test says why in the CI log (message and line), not only its name.
tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
