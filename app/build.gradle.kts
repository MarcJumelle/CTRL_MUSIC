plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ytm.cmdwidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ytm.cmdwidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "2.0-responsive"
    }

    val keystorePath = System.getenv("ANDROID_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    val keystoreFile = keystorePath?.let { file(it) }?.takeIf { it.exists() }
    val keystorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
    val keyAliasName = System.getenv("ANDROID_KEY_ALIAS")?.takeIf { it.isNotBlank() }
    val keyPasswordValue = System.getenv("ANDROID_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: keystorePassword
    val hasFixedKeystore = keystoreFile != null &&
        keystorePassword != null &&
        keyAliasName != null &&
        keyPasswordValue != null

    signingConfigs {
        if (keystoreFile != null &&
            keystorePassword != null &&
            keyAliasName != null &&
            keyPasswordValue != null
        ) {
            create("stable") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        debug {
            if (hasFixedKeystore) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = false
            if (hasFixedKeystore) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.compose.ui:ui:1.6.7")
    implementation("androidx.compose.material3:material3:1.2.1")

    // Jetpack Glance pour le widget Android natif
    implementation("androidx.glance:glance-appwidget:1.1.0")

    // Service média pour le prototype Android Auto (MediaBrowserServiceCompat + MediaSessionCompat)
    implementation("androidx.media:media:1.7.0")

    // Tâches réseau fiables en arrière-plan
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Extraction de la couleur dominante des pochettes
    implementation("androidx.palette:palette-ktx:1.0.0")

    // Persistance locale unique (état lecteur, préférences, suggestions)
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Coroutines explicites
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Génération locale de QR code pour le partage de configuration
    implementation("com.google.zxing:core:3.5.3")

    // Tests unitaires JVM
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
