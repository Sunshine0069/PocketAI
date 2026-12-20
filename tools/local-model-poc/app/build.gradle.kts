plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.litertpoc"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.litertpoc"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // LiteRT-LM 0.16.1 is built with Kotlin 2.2.21 metadata and is compatible with Kotlin 2.2.10.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.16.1")
    // LiteRT-LM 0.16.1 calls SendChannel.close$default, which requires coroutines 1.11.0 at runtime.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
