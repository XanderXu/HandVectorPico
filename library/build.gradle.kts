plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    `maven-publish`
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

    sourceSets.getByName("test") {
        resources.srcDir("src/main/assets")
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

dependencies {
    implementation(platform(libs.bom))
    // tracking is `api` because computeMatch()'s signature exposes HandTrackingData /
    // HandPose — consumers must see those types to compile. core/foundation are kept
    // (PICO SDK has internal cross-module deps; removing core breaks Vector3 access).
    api(libs.tracking)
    implementation(libs.core)
    implementation(libs.foundation)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

// JitPack injects the project group/version from the git tag (e.g.
// com.github.xanderxu:handvectorpico:1.0.0). We still declare the publication so the
// POM carries license/developer/scm metadata.
publishing {
    publications {
        register<MavenPublication>("release") {
            afterEvaluate {
                from(components["release"])
            }
            pom {
                name.set("HandVectorPico")
                description.set("Static hand-gesture matching for PICO headsets, ported from HandVector (visionOS).")
                url.set("https://github.com/XanderXu/HandVectorPico")
                licenses {
                    license {
                        name.set("The MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                developers {
                    developer {
                        id.set("XanderXu")
                        name.set("Xander")
                    }
                }
                scm {
                    url.set("https://github.com/XanderXu/HandVectorPico")
                }
            }
        }
    }
}
