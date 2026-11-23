import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
val useLocalMapsKey = providers.gradleProperty("SAHAYA_USE_LOCAL_MAPS_KEY").orElse("false").get().toBooleanStrict()
val localMapsKey = if (useLocalMapsKey) {
    Properties().apply {
        rootProject.file("local.properties").inputStream().use { load(it) }
    }.getProperty("MAPS_API_KEY", "").trim().also {
        require(it.isNotBlank()) { "MAPS_API_KEY is missing in local.properties" }
    }
} else ""
val mapsKey = providers.gradleProperty("SAHAYA_MAPS_API_KEY").orElse(localMapsKey).get().trim()
val airEndpoint = providers.gradleProperty("SAHAYA_AIR_ENDPOINT").orElse("").get().trim()
require(airEndpoint.isEmpty() || airEndpoint.matches(Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?/[A-Za-z0-9_/-]+"))) { "Use a fixed HTTPS air-quality endpoint without credentials or query parameters" }
val placesEnabled = providers.gradleProperty("SAHAYA_PLACES_ENABLED").orElse("false").get().toBooleanStrict()
require(!placesEnabled || mapsKey.isNotBlank()) { "Places requires a restricted Android Maps Platform key" }

android {
    namespace = "id.sahaya.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "id.sahaya.app"
        minSdk = 26
        targetSdk = 36
        buildConfigField("boolean", "PLACES_ENABLED", placesEnabled.toString())
        buildConfigField("String", "AIR_ENDPOINT", "\"$airEndpoint\"")
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 9
        versionName = "0.4.4"
    }
    buildTypes { debug { applicationIdSuffix = ".test" } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.maps.android:maps-compose:6.12.1")
    implementation("com.google.android.libraries.places:places:6.1.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("androidx.fragment:fragment-ktx:1.9.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    implementation("org.maplibre.gl:android-sdk:13.7.1")
    testImplementation("junit:junit:4.13.2")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
