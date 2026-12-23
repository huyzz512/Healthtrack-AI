import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.healthtrackai.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.healthtrackai.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "0.9.0-rc1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"https://api.invalid/api/v1/\"",
        )
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.isFile) keystorePropsFile.inputStream().use(::load)
    }
    val releaseStoreFile = providers.environmentVariable("HEALTHTRACK_KEYSTORE_FILE").orNull
        ?: keystoreProps.getProperty("storeFile")
    val releaseStorePassword = providers.environmentVariable("HEALTHTRACK_KEYSTORE_PASSWORD").orNull
        ?: keystoreProps.getProperty("storePassword")
    val releaseKeyAlias = providers.environmentVariable("HEALTHTRACK_KEY_ALIAS").orNull
        ?: keystoreProps.getProperty("keyAlias")
    val releaseKeyPassword = providers.environmentVariable("HEALTHTRACK_KEY_PASSWORD").orNull
        ?: keystoreProps.getProperty("keyPassword")
    val hasReleaseSigning = !releaseStoreFile.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            val debugApiUrl = providers.gradleProperty("healthtrackApiBaseUrl")
                .orElse(providers.environmentVariable("HEALTHTRACK_API_BASE_URL"))
                .orElse("http://127.0.0.1:3001/api/v1/")
                .get()
            buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
        }
        release {
            val releaseApiUrl = providers.gradleProperty("healthtrackApiBaseUrl")
                .orElse(providers.environmentVariable("HEALTHTRACK_API_BASE_URL"))
                .orElse("https://api.invalid/api/v1/")
                .get()
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // A release needs an explicit deployment URL; the placeholder must never ship.
    val validateReleaseApi = tasks.register("validateReleaseApi") {
        doLast {
            val configured = providers.gradleProperty("healthtrackApiBaseUrl")
                .orElse(providers.environmentVariable("HEALTHTRACK_API_BASE_URL")).orNull
            val uri = configured?.let { runCatching { URI(it) }.getOrNull() }
            check(uri != null && uri.scheme == "https" && !uri.host.isNullOrBlank() &&
                !uri.host.endsWith(".invalid", ignoreCase = true) && uri.userInfo == null && uri.query == null && uri.fragment == null &&
                uri.path == "/api/v1/") {
                "Release requires -PhealthtrackApiBaseUrl=https://<your-api-host>/api/v1/ (or HEALTHTRACK_API_BASE_URL)."
            }
        }
    }
    tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(validateReleaseApi) }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

ksp {
    arg("room.generateKotlin", "true")
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.health.connect.client)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
