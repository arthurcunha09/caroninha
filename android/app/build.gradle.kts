plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Configuração do Firebase (google-services.json). Fica fora do repositório:
// no GitHub ela vem do segredo GOOGLE_SERVICES_JSON. Sem ela o app compila e
// mostra a tela "Firebase não configurado".
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Numeração: X.Y.Z (Z = correção, Y = recurso novo, X = reestruturação).
val versao = "0.1.1"
val codigo = 101 // 0.1.0 = 100, 0.1.1 = 101, 0.2.0 = 200...

android {
    namespace = "br.arthur.caroninha"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.arthur.caroninha"
        minSdk = 29
        targetSdk = 36
        versionCode = codigo
        versionName = versao
    }

    // A chave de assinatura vem dos segredos do GitHub e nunca fica no repositório.
    val chave = System.getenv("CARONINHA_KEYSTORE_ARQUIVO")
    val senha = System.getenv("CARONINHA_KEYSTORE_SENHA")
    if (!chave.isNullOrBlank() && !senha.isNullOrBlank()) {
        signingConfigs {
            create("caroninha") {
                storeFile = file(chave)
                storePassword = senha
                keyAlias = "caroninha"
                keyPassword = senha
                storeType = "PKCS12"
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("caroninha")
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
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Dados compartilhados e login (plano gratuito do Firebase)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
