import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

/**
 * The shared API-Football key (owner's decision, 2026-12-04: built into the app). It comes from
 * local.properties (`shasha.sportsApiKey=…`, never committed) or the SHASHA_SPORTS_API_KEY environment
 * variable; without one, debug builds show sample games and release builds show none.
 */
val sportsApiKey: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    (props.getProperty("shasha.sportsApiKey") ?: System.getenv("SHASHA_SPORTS_API_KEY")).orEmpty().trim()
}

room {
    // Schemas are checked in so migrations can be tested.
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "app.shasha.tv"
    // The language is switched inside the app (LocaleController), so every language ships in the base APK.
    bundle { language { enableSplit = false } }
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = providers.gradleProperty("shasha.applicationId").get()
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.2.0"
        buildConfigField("String", "SPORTS_API_KEY", "\"" + sportsApiKey.replace("\\", "").replace("\"", "") + "\"")
    }

    flavorDimensions += "services"
    productFlavors {
        // Android TV / Google TV: Play Services, Google Cast (milestone 12).
        create("google") { dimension = "services" }
        // Fire TV and boxes without Play Services.
        create("aosp") { dimension = "services" }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        // java.time is used by core (XMLTV times, catch-up links) and the guide; minSdk 24 needs desugaring.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }

    lint {
        abortOnError = true
        checkDependencies = true
    }
}

// Tokens.kt is generated from design/tokens.json (buildSrc/TokensGenerator).
androidComponents {
    onVariants { variant ->
        val task = tasks.register<GenerateTokensTask>("generate${variant.name.replaceFirstChar(Char::uppercaseChar)}Tokens") {
            tokensFile.set(rootProject.layout.projectDirectory.file("design/tokens.json"))
            packageName.set("app.shasha.tv.ui.theme")
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(task, GenerateTokensTask::outputDir)
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.tv.material)
    implementation(libs.tv.foundation)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui.compose)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
