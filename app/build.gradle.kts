import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val localProps = Properties().apply {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.isFile) {
        localPropsFile.inputStream().use { load(it) }
    }
}

// Guard against accidentally placing GEMINI_API_KEY in local.properties or Gradle properties for Android builds.
if (localProps.containsKey("GEMINI_API_KEY") || project.hasProperty("GEMINI_API_KEY")) {
    throw GradleException(
        "Security violation: GEMINI_API_KEY must never be configured in the Android client build. " +
            "Configure GEMINI_API_KEY only in the server-side backend environment."
    )
}

val configuredBaseUrl: String = (
    (project.findProperty("translationBaseUrl") as String?)?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProps.getProperty("translation.base.url")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://10.0.2.2:8443"
    )

if (!configuredBaseUrl.startsWith("https://")) {
    throw GradleException(
        "TRANSLATION_BASE_URL must use https:// (found: $configuredBaseUrl). " +
            "The Travel Interpreter Android client communicates with the translation backend strictly over HTTPS."
    )
}

val escapedBaseUrl = configuredBaseUrl
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.travelinterpreter.app"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.travelinterpreter.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "TRANSLATION_BASE_URL", "\"$escapedBaseUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.org.json)
}
