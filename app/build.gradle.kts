plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.3.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.0"
}

android {
    namespace = "dev.mjbank"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.mjbank"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("mjBankVersionCode").get().toInt()
        versionName = providers.gradleProperty("mjBankVersionName").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    val bankKeystore = providers.environmentVariable("MJ_BANK_KEYSTORE")
    if (bankKeystore.isPresent) {
        signingConfigs.create("bank") {
            storeFile = file(bankKeystore.get())
            storePassword = providers.environmentVariable("MJ_BANK_STORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("MJ_BANK_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("MJ_BANK_KEY_PASSWORD").get()
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("bank")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("dev.mjbase:mj-foundation:0.2.0")
    implementation("dev.mjbase:mj-ui:0.2.0")
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.annotation:annotation-experimental:1.5.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
