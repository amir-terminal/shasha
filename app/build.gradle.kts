plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.shasha.tv"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = providers.gradleProperty("shasha.applicationId").get()
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.2.0"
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
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
