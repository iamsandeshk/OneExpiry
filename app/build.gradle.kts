plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.oneexpire.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.oneexpire.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    buildTypes {
        release {
            // Shrinking (isMinifyEnabled) builds fine, but try it on a phone before you ship it.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // Replace with your own key before you publish.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxParallelForks = 2
            it.maxHeapSize = "2g"
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        }
    }
}

kotlin {
    compilerOptions.freeCompilerArgs.add("-Xannotation-default-target=param-property")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// SESL modules replace the stock AndroidX / Material artifacts class-for-class.
configurations.configureEach {
    listOf(
        "core", "core-ktx", "customview", "coordinatorlayout", "drawerlayout", "viewpager2",
        "viewpager", "appcompat", "fragment", "fragment-ktx", "preference", "recyclerview",
        "slidingpanelayout", "swiperefreshlayout",
    ).forEach { module ->
        exclude(group = "androidx." + if (module.endsWith("-ktx")) module.removeSuffix("-ktx") else module, module = module)
    }
    exclude(group = "com.google.android.material", module = "material")
}

dependencies {
    // One UI 9
    implementation("sesl.androidx.core:core:1.19.0+1.0.29-sesl9+rev6")
    implementation("sesl.androidx.appcompat:appcompat:1.8.0+1.0.38-sesl9+rev8")
    implementation("sesl.androidx.fragment:fragment:1.9.0+1.0.6-sesl9+rev2")
    implementation("sesl.androidx.recyclerview:recyclerview:1.4.0+1.0.25-sesl9+rev7")
    implementation("sesl.androidx.preference:preference:1.2.1+1.0.5-sesl9+rev1")
    implementation("sesl.androidx.viewpager2:viewpager2:1.1.0+1.0.5-sesl9+rev1")
    implementation("sesl.androidx.picker:picker-basic:1.0.8+1.0.8-sesl9+rev3")
    implementation("sesl.com.google.android.material:material:1.14.0+1.0.47-sesl9+rev14")

    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")

    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")
    // Bundled model: scanning works offline and without Play services.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.16")
}
