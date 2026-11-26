import java.util.Properties
import groovy.json.JsonSlurper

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
val placesEnabled = providers.gradleProperty("SAHAYA_PLACES_ENABLED").orElse("false").get().toBooleanStrict()
require(!placesEnabled || mapsKey.isNotBlank()) { "Places requires a restricted Android Maps Platform key" }
val pilotFile = file("google-services.json")
val pilotEnabled = providers.gradleProperty("SAHAYA_PILOT_ONLINE").orElse("false").get().toBooleanStrict()
val authEnabled = pilotEnabled || providers.gradleProperty("SAHAYA_AUTH_ENABLED").orElse("false").get().toBooleanStrict()
val authEmulatorQa = providers.gradleProperty("SAHAYA_AUTH_EMULATOR_QA").orElse("false").get().toBooleanStrict()
require(!authEmulatorQa || !authEnabled) { "Auth emulator QA must not package live Firebase configuration" }
val fatigueQa = providers.gradleProperty("SAHAYA_FATIGUE_QA").orElse("false").get().toBooleanStrict()
require(!fatigueQa || (!placesEnabled && !pilotEnabled && !authEnabled && !authEmulatorQa)) {
    "Fatigue QA must not activate Places, Auth or community"
}
val pilot = if (pilotFile.isFile) JsonSlurper().parse(pilotFile) as Map<*, *> else null
val projectInfo = pilot?.get("project_info") as? Map<*, *>
val debugClient = (pilot?.get("client") as? List<*>)?.filterIsInstance<Map<*, *>>()?.singleOrNull {
    val info = it["client_info"] as? Map<*, *>
    (info?.get("android_client_info") as? Map<*, *>)?.get("package_name") == "id.sahaya.app.test"
}
val webClient = (debugClient?.get("oauth_client") as? List<*>)?.filterIsInstance<Map<*, *>>()
    ?.firstOrNull { it["client_type"] == 3 }?.get("client_id") as? String
val pilotAppId = (debugClient?.get("client_info") as? Map<*, *>)?.get("mobilesdk_app_id") as? String
val pilotApiKey = (debugClient?.get("api_key") as? List<*>)?.filterIsInstance<Map<*, *>>()
    ?.firstOrNull()?.get("current_key") as? String
require(!authEnabled || (projectInfo?.get("project_id") == "sahaya-pilot" &&
    listOf(webClient, pilotAppId, pilotApiKey).all { !it.isNullOrBlank() })) {
    "Auth requires the ignored sahaya-pilot Android configuration for id.sahaya.app.test"
}

android {
    namespace = "id.sahaya.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "id.sahaya.app"
        minSdk = 26
        targetSdk = 36
        buildConfigField("boolean", "PLACES_ENABLED", placesEnabled.toString())
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        manifestPlaceholders["AUTH_QA_CLEARTEXT"] = "false"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 21
        versionName = "0.5.5"
    }
    sourceSets.getByName("debug").java.srcDir(if (fatigueQa) "src/fatigueQa/java" else "src/fatiguePublic/java")
    sourceSets.getByName("release").java.srcDir("src/fatiguePublic/java")
    if (fatigueQa) {
        sourceSets.maybeCreate("testDebug").java.srcDir("src/testFatigueQa/java")
        sourceSets.maybeCreate("androidTestDebug").java.srcDir("src/androidTestFatigueQa/java")
    }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    buildTypes {
        release { buildConfigField("boolean", "FATIGUE_QA", "false") }
        debug {
            buildConfigField("boolean", "FATIGUE_QA", fatigueQa.toString())
            applicationIdSuffix = ".test"
            if (authEmulatorQa) manifestPlaceholders["AUTH_QA_CLEARTEXT"] = "true"
            if (authEnabled) {
                resValue("string", "sahaya_pilot_web_client", checkNotNull(webClient))
                resValue("string", "sahaya_pilot_app_id", checkNotNull(pilotAppId))
                resValue("string", "sahaya_pilot_api_key", checkNotNull(pilotApiKey))
            }
            if (pilotEnabled) resValue("bool", "sahaya_community_enabled", "true")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.maps.android:maps-compose:6.12.1")
    implementation("com.google.android.libraries.places:places:6.1.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("androidx.fragment:fragment-ktx:1.9.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("androidx.health.connect:connect-client:1.1.0")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.09.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    implementation("org.maplibre.gl:android-sdk:13.7.1")
    testImplementation("junit:junit:4.13.2")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) {
    if (fatigueQa) it.enable = false
}
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("fatigue.qa", fatigueQa.toString())
}
