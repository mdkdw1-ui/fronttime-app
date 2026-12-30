plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val ksFile = file(System.getenv("KEYSTORE_PATH") ?: "release.keystore")
val hasKeystore = ksFile.exists()
android {
    namespace = "com.mdkdw1.fronttime"
    compileSdk = 35
    defaultConfig { applicationId = "com.mdkdw1.fronttime"; minSdk = 26; targetSdk = 35; versionCode = 101; versionName = "1.01" }
    signingConfigs { if (hasKeystore) create("release") { storeFile = ksFile; storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""; storeType = "PKCS12"; keyAlias = System.getenv("KEY_ALIAS") ?: ""; keyPassword = System.getenv("KEY_PASSWORD") ?: "" } }
    buildTypes { debug { if (hasKeystore) signingConfig = signingConfigs.getByName("release") }; release { if (hasKeystore) signingConfig = signingConfigs.getByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    testImplementation("junit:junit:4.13.2")
}
