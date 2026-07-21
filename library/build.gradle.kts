plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.handvector.pico.library"
    compileSdk = 35

    defaultConfig {
        minSdk = 35
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    implementation(platform(libs.bom))
    implementation(libs.core)
    implementation(libs.foundation)
    implementation(libs.platform)
    implementation(libs.sense)
    implementation(libs.tracking)
    implementation(libs.androidx.annotation)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
