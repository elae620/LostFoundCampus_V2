import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Clés Supabase lues dans local.properties (fichier ignoré par git), jamais écrites dans le code.
// Modèle à copier : local.properties.example (mêmes valeurs que la version 1).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun secret(name: String): String =
    (localProperties.getProperty(name) ?: System.getenv(name) ?: "").trim()

android {
    namespace = "com.example.lostfoundcampus_v2"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.lostfoundcampus_v2"
        minSdk = 24
        targetSdk = 37
        versionCode = 2
        versionName = "2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", "\"${secret("SUPABASE_URL").trimEnd('/')}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${secret("SUPABASE_PUBLISHABLE_KEY")}\"")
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
    buildFeatures {
        // ViewBinding : accès aux vues des layouts sans findViewById.
        viewBinding = true
        // BuildConfig : clés Supabase.
        buildConfig = true
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    // ViewPager2 : galerie photos du détail d'annonce.
    implementation(libs.viewpager2)
    // osmdroid : cartes OpenStreetMap, sans clé d'API.
    implementation(libs.osmdroid)
    // Retrofit + Gson + OkHttp : appels à l'API REST de Supabase (Auth, tables, Storage).
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    // Glide : affichage et cache des photos.
    implementation(libs.glide)
    // ExifInterface : remettre droites les photos avant compression.
    implementation(libs.exifinterface)
    // Palette : couleurs d'une photo (IA).
    implementation(libs.palette)
    // Position réelle pour « J'ai trouvé un objet » et « Ma position ».
    implementation(libs.play.services.location)
    // IA (mêmes modèles que la V1) : ML Kit (étiquettes, texte) et MediaPipe (.tflite dans assets).
    implementation(libs.mlkit.image.labeling)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mediapipe.tasks.vision)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
