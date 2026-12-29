import java.util.Properties
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val secrets = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
android {
    namespace = "com.pawsmap"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.pawsmap"
        minSdk = 24; targetSdk = 34; versionCode = 1; versionName = "1.0"
        manifestPlaceholders["MAPS_API_KEY"] = secrets.getProperty("MAPS_API_KEY", "")
        buildConfigField("String", "SERVER_URL", "\"${secrets.getProperty("SERVER_URL", "http://10.0.2.2:5000")}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
