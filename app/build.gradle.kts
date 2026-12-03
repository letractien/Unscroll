plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.oryvii.unscroll"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.oryvii.unscroll"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }


    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Release-optimized but debug-signed, so it installs over a debug build without losing data.
        // Use it to judge animation smoothness: debuggable builds run Compose much slower.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        // Exported Room schemas feed MigrationTestHelper in the instrumented migration test.
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

ksp {
    // Exported schemas let Room migrations be reviewed and tested against real history.
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    
    // Room & Gson
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.google.gson)
    implementation(libs.androidx.work.runtime.ktx)
    // Installs baseline-prof.txt for sideloaded and Play installs alike.
    implementation(libs.androidx.profileinstaller)


    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    // Room's migration test helpers share serialization classes with the debug APK.
    debugImplementation(platform(libs.kotlinx.serialization.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Several unit tests read project files directly (learning content, JSON schemas, exported Room schemas,
// resources, sources). Declare them as inputs so editing only a sentence re-runs the tests instead of reusing
// an up-to-date or cached result.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/assets/learning").withPropertyName("learningContent").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("tools/lessons")).withPropertyName("lessonSpecifications").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("learning-schema").withPropertyName("learningSchemas").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("schemas").withPropertyName("roomSchemas").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("src") { include("**/*.kt", "main/res/values*/*.xml") })
        .withPropertyName("scannedSources").withPathSensitivity(PathSensitivity.RELATIVE)
}
