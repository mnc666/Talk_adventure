plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    kotlin("kapt")
    id("com.google.dagger.hilt.android") version "2.50"
}

// An unset development build is local-only. Never fall back to a supplier or a USB gateway.
val serviceUrl = providers.gradleProperty("englishwei.url").orElse("").get().trim()
require(serviceUrl.isEmpty() || serviceUrl.matches(Regex("https://[a-zA-Z0-9-]+([.][a-zA-Z0-9-]+)+(:[0-9]{1,5})?(/[a-zA-Z0-9._-]+)*/")) &&
    !serviceUrl.substringAfter("://").substringBefore('/').substringBefore(':').all { it.isDigit() || it == '.' }) {
    "englishwei.url must be an HTTPS base URL ending with /"
}
// Use the actual App filing number once assigned. Keep unfiled internal builds blank.
val appFiling = providers.gradleProperty("englishwei.icp").orElse("").get().trim()
require(appFiling.isEmpty() || appFiling.matches(Regex("[一-龥]{1,3}ICP备[0-9]{6,12}号-[0-9]{1,6}A"))) {
    "englishwei.icp must be the issued App filing number, including the final A"
}
android {
    namespace = "com.englishwei.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.englishwei.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.2-beta"
        buildConfigField("String", "APP_FILING", "\"$appFiling\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SERVICE_URL", "\"$serviceUrl\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
}
// Run aggregation inside kapt to isolate Hilt's JavaPoet from the legacy build classpath.
hilt { enableAggregatingTask = false }
kapt {
    correctErrorTypes = true
    arguments { arg("room.schemaLocation", "$projectDir/schemas") }
}
// Kotlin 1.9.24 ships common declarations in the JVM stdlib.
configurations.configureEach { exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-common") }
dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation(libs.androidx.appcompat)
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.compose.material3:material3:1.2.0")
    implementation("androidx.compose.material:material-ripple:1.6.1")
    implementation("androidx.compose.material:material-icons-core:1.6.1")
    implementation("androidx.compose.foundation:foundation:1.6.1")
    implementation("androidx.compose.ui:ui:1.6.1")
    implementation("androidx.compose.ui:ui-tooling-preview:1.6.1")
    debugImplementation("androidx.compose.ui:ui-tooling:1.6.1")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.camera:camera-camera2:1.3.1")
    implementation("androidx.camera:camera-lifecycle:1.3.1")
    implementation("androidx.camera:camera-view:1.3.1")
    implementation("androidx.camera:camera-video:1.3.1")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.google.mlkit:digital-ink-recognition:18.1.0")
    implementation("com.google.mlkit:common:18.8.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("com.google.dagger:hilt-android:2.50")
    kapt("com.google.dagger:hilt-compiler:2.50")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.5.2")
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst { check(serviceUrl.isNotEmpty()) { "Configure -Penglishwei.url=https://<your-domain>/ for beta release" } }
}
