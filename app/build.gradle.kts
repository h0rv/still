plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "co.horv.still"
    compileSdk = 36
    buildFeatures { compose = true }
    sourceSets.getByName("main").assets.directories.add(rootProject.file("site/sources").absolutePath)
    buildTypes {
        create("visual") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".visual"
            matchingFallbacks += "debug"
        }
    }
    // This AGP version also selects the unit test variant via testBuildType.
    if (providers.gradleProperty("screenTour").isPresent) testBuildType = "visual"
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        applicationId = "co.horv.still"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "0.2"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.05.00"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
