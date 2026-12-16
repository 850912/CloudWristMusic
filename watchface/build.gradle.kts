plugins {
    id("com.android.application")
}

android {
    namespace = "com.cloudwrist.music.watchface"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cloudwrist.music.watchface"
        minSdk = 34
        targetSdk = 36
        versionCode = 153
        versionName = "1.1.0.0-beta28"
    }

    signingConfigs {
        create("releaseEnv") {
            val path = System.getenv("KEYSTORE_PATH")
            if (!path.isNullOrBlank() && file(path).exists()) {
                storeFile = file(path)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            val envKeystore = System.getenv("KEYSTORE_PATH")
            val hasReleaseKeystore = !envKeystore.isNullOrBlank() && file(envKeystore).exists()
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("releaseEnv")
            } else {
                signingConfigs.getByName("debug")
            }
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    packaging {
        resources.excludes += setOf(
            "kotlin/**",
            "META-INF/*.kotlin_module",
        )
    }
}

configurations.configureEach {
    if (name.endsWith("RuntimeClasspath") || name.endsWith("CompileClasspath") || name == "implementation") {
        exclude(group = "org.jetbrains.kotlin")
    }
}
