import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun semverVersionCode(versionName: String): Int {
    val parts = versionName.substringBefore('-').substringBefore('+').split('.')
    require(parts.size == 3) { "Release version must use semver (<major>.<minor>.<patch>): $versionName" }
    val (major, minor, patch) = parts.map { it.toIntOrNull() ?: error("Non-numeric semver segment: $versionName") }
    require(minor in 0..99 && patch in 0..99) { "Minor and patch versions must be between 0 and 99: $versionName" }
    return (major * 10_000) + (minor * 100) + patch
}

val configuredVersionName =
    (providers.gradleProperty("appVersionName").orNull ?: providers.environmentVariable("APP_VERSION_NAME").orNull)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "0.1.0"

val releaseSigningStoreFile = providers.environmentVariable("ANDROID_SIGNING_STORE_FILE").orNull
val releaseSigningStorePassword = providers.environmentVariable("ANDROID_SIGNING_STORE_PASSWORD").orNull
val releaseSigningKeyAlias = providers.environmentVariable("ANDROID_SIGNING_KEY_ALIAS").orNull
val releaseSigningKeyPassword = providers.environmentVariable("ANDROID_SIGNING_KEY_PASSWORD").orNull
val hasReleaseSigning =
    listOf(releaseSigningStoreFile, releaseSigningStorePassword, releaseSigningKeyAlias, releaseSigningKeyPassword)
        .all { !it.isNullOrBlank() }

android {
    namespace = "com.preludealarm.android"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.preludealarm.android"
        minSdk = 33
        targetSdk = 36
        versionCode = semverVersionCode(configuredVersionName)
        versionName = configuredVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Only runs through scripts/screenshots.sh, which captures the screens it shows.
        testInstrumentationRunnerArguments["notClass"] = "com.preludealarm.android.ReadmeScreenshots"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseSigningStoreFile))
                storePassword = requireNotNull(releaseSigningStorePassword)
                keyAlias = requireNotNull(releaseSigningKeyAlias)
                keyPassword = requireNotNull(releaseSigningKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        // Dependabot tells about new versions, which must not break the build the day they come out.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
        informational += "OldTargetApi"
    }

    sourceSets {
        listOf("test", "androidTest").forEach { getByName(it).kotlin.directories += "src/sharedTest/java" }
    }

    testOptions {
        animationsDisabled = true
        // Lets code that logs run in unit tests.
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.compose.ui.test.junit4)

    debugImplementation(libs.compose.ui.test.manifest)
    debugImplementation(libs.compose.ui.tooling)
}
