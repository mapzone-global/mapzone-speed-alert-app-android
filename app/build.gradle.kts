import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun env(key: String, default: String = ""): String =
    (localProps.getProperty(key) ?: System.getenv(key) ?: default)

android {
    namespace = "com.mapzone.speedalert"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.mapzone.speedalert"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "VIETMAP_API_KEY", "\"${env("VIETMAP_API_KEY")}\"")
        buildConfigField("String", "VIETMAP_MAP_KEY", "\"${env("VIETMAP_MAP_KEY")}\"")
        buildConfigField("String", "BASE_URL", "\"${env("BASE_URL", "https://driving.map.zone")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY_ID", "\"${env("SPEED_ALERT_API_KEY_ID")}\"")
        buildConfigField("String", "SPEED_ALERT_API_KEY", "\"${env("SPEED_ALERT_API_KEY")}\"")
        buildConfigField("String", "APP_BUNDLE_ID", "\"${env("APP_BUNDLE_ID", "mapzone.prod.test")}\"")
        buildConfigField("String", "VEHICLE_ID", "\"${env("VEHICLE_ID", "10")}\"")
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.google.material.components)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // ==== Vietmap SDK dependencies ====
    implementation(libs.mapzone.speed.alert)
    implementation(libs.vietmap.maps.sdk)
    implementation(libs.vietmap.navigation)
    implementation(libs.vietmap.navigation.ui)
    implementation(libs.vietmap.services.core)
    implementation(libs.vietmap.services.directions.models)
    implementation(libs.vietmap.services.turf)
    implementation(libs.vietmap.services)
    implementation(libs.vietmap.services.geojson)
}
