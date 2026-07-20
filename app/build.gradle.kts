plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "bzh.sudotiz.duper"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "bzh.sudotiz.duper"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
}
