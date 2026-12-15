import java.util.Properties
import groovy.json.JsonSlurper

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}
val tomTomApiKey = localProperties.getProperty("tomtom.api.key") ?: ""

// Resolve the Google Sign-In web client ID from google-services.json when the
// Firebase Console has registered an OAuth web client for this Android app.
val googleWebClientId: String = runCatching {
    val googleServices = rootProject.file("app/google-services.json")
    if (!googleServices.exists()) return@runCatching ""
    val root = JsonSlurper().parse(googleServices) as Map<*, *>
    val client = (root["client"] as List<*>).firstOrNull() as? Map<*, *> ?: return@runCatching ""
    val oauthClients = client["oauth_client"] as? List<*> ?: return@runCatching ""
    oauthClients.mapNotNull { it as? Map<*, *> }
        .firstOrNull { (it["client_type"] as? Number)?.toInt() == 3 }
        ?.get("client_id") as? String ?: ""
}.getOrDefault("")

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.dilla.food"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dilla.food"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "TOMTOM_API_KEY", "\"$tomTomApiKey\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        manifestPlaceholders["TOMTOM_API_KEY"] = tomTomApiKey
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        // Must match Kotlin 1.9.24 (Compose compiler is bundled with Kotlin < 2.0)
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Firebase BoM and main services
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-functions")

    // Google Sign-In (compatible with compileSdk 34 / AGP 8.5.2)
    implementation("com.google.android.gms:play-services-auth:21.1.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
