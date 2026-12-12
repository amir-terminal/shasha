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
 * Sports scores come through the Shasha sports proxy (server/sports-proxy), which holds the provider's key;
 * the app has none. Its address, and the optional token it may require, come from local.properties
 * (`shasha.sportsProxyUrl`, `shasha.sportsAppToken`) or SHASHA_SPORTS_PROXY_URL / SHASHA_SPORTS_APP_TOKEN.
 * Without an address, debug builds show sample games and release builds none.
 */
val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun buildSetting(prop: String, env: String): String = (localProps.getProperty(prop) ?: System.getenv(env)).orEmpty().trim().replace("\\", "").replace("\"", "")
val sportsProxyUrl = buildSetting("shasha.sportsProxyUrl", "SHASHA_SPORTS_PROXY_URL")
val sportsAppToken = buildSetting("shasha.sportsAppToken", "SHASHA_SPORTS_APP_TOKEN")
/**
 * Debug builds only: the address the casting QR code shows instead of the TV's own (`shasha.castHost` or
 * SHASHA_CAST_HOST), e.g. the Mac's LAN address when the emulator's port is relayed for a real phone.
 */
val castHost = buildSetting("shasha.castHost", "SHASHA_CAST_HOST")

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
        buildConfigField("String", "SPORTS_PROXY_URL", "\"$sportsProxyUrl\"")
        buildConfigField("String", "SPORTS_APP_TOKEN", "\"$sportsAppToken\"")
    }

    flavorDimensions += "services"
    productFlavors {
        // Android TV / Google TV: Play Services, Google Cast (milestone 12).
        create("google") { dimension = "services" }
        // Fire TV and boxes without Play Services.
        create("aosp") { dimension = "services" }
    }

    buildTypes {
        debug {
            buildConfigField("String", "CAST_HOST", "\"$castHost\"")
        }
        release {
            buildConfigField("String", "CAST_HOST", "\"\"")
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
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
