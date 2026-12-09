plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    // Permanent: changing the application id later makes it a different app.
    namespace = "io.github.osu87.chesspuzzles"
    // Android 17, API 37.2: the latest stable platform. Current Compose needs at least 37.1.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    // The NDK installed on the build PC (see CLAUDE.md). The app has no C++ of its own; Gradle only
    // uses the NDK to strip debug symbols from the native libraries it packages.
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "io.github.osu87.chesspuzzles"
        minSdk = 26
        targetSdk = 37
        versionCode = 8
        versionName = "0.8.0"

        // Where the app finds the downloadable puzzle packs: the address of their packs.json
        // (build_pack.py). Set by `packIndexUrl` in gradle.properties (the app repo's `packs`
        // branch). `-PpackIndexUrl=https://...` replaces it for one build, and `-PpackIndexUrl=`
        // leaves it empty: the Packs screen then says no pack source is set up. Debug builds can
        // also enter a test address on the Packs screen.
        val packIndexUrl = providers.gradleProperty("packIndexUrl").orNull.orEmpty()
        buildConfigField("String", "PACK_INDEX_URL", "\"${packIndexUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Stockfish (build_stockfish.py) is in src/main/jniLibs for arm64-v8a (phones) and x86_64
        // (the emulator). `-Pabi=arm64-v8a` packages only one of them: a phone build half the size.
        val abi = providers.gradleProperty("abi").orNull
        if (abi != null) {
            ndk { abiFilters += abi.split(',').map { it.trim() } }
        }
    }

    packaging {
        jniLibs {
            // Stockfish is a program, not a library: Android must extract it to nativeLibraryDir,
            // the only app folder it may be run from.
            useLegacyPackaging = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        // BuildConfig.DEBUG keeps the board demo out of release builds; PACK_INDEX_URL is the pack source.
        buildConfig = true
    }
}

room {
    // Room writes each database version's schema here; keep the files in git for migration tests.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Draws the SVG piece sets in assets/pieces
    implementation(libs.androidsvg)

    // Local unit tests (run on the PC): JUnit 4
    testImplementation(libs.junit4)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumented tests (run on an emulator or phone): JUnit 4 with the Compose test rule
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room.testing)
}
