plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Preenchidos pelo GitHub Actions; valores padrão servem para compilar localmente.
val repoSlug: String = System.getenv("GITHUB_REPOSITORY") ?: "OWNER/REPO"
val buildNumber: Int = (System.getenv("VERSION_CODE") ?: "1").toInt()
val keystorePath: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.hy320.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hy320.launcher"
        minSdk = 28
        targetSdk = 33 // mesma versão do Android do projetor (13)
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "GITHUB_REPO", "\"$repoSlug\"")
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystorePath != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Conexão permanente com o site do controle no Cloudflare.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
