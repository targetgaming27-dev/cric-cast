import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing: credentials live in keystore/keystore.properties (never commit/print).
// The same keystore + package name must be reused for every update so users can
// install new versions over the old one and keep their data.
val keystorePropsFile = rootProject.file("keystore/keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.askar.criccast"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.askar.criccast"
        minSdk = 24
        targetSdk = 34
        versionCode = 189
        versionName = "10.8"
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    androidResources {
        // v6.44: Askar ki asal strip file byte-to-byte, APK me
        // dobara compress/resize nahi hogi.
        noCompress += listOf("jpg")
    }
    packaging {
        resources {
            excludes += listOf(
                "**/default/manifest",
                "**/default/linkdata/**",
                "META-INF/*.kotlin_module",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/kotlin-project-structure-metadata.json",
                "META-INF/*.version",
                "META-INF/androidx/annotation/annotation/LICENSE.txt"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.2")
    testImplementation("junit:junit:4.12")
}
