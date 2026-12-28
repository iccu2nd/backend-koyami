import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// ---- konfigurasi dari gradle.properties / -P / environment ----
// Jika -PAPI_BASE_URL dikirim kosong (mis. repository variable GitHub Actions belum diisi),
// jatuh kembali ke nilai di gradle.properties alih-alih gagal dengan nilai "".
val apiBase: String = run {
    val fromProject = (findProperty("API_BASE_URL") as String?)?.trim().orEmpty()
    if (fromProject.isNotEmpty()) fromProject
    else Properties().apply {
        rootProject.file("gradle.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }.getProperty("API_BASE_URL")?.trim().orEmpty()
}
require(Regex("^https?://\\S+/$").matches(apiBase)) {
    "API_BASE_URL harus diawali http:// atau https:// dan diakhiri '/' (sekarang: \"$apiBase\")"
}
if (apiBase.contains("GANTI")) logger.warn("PERINGATAN: API_BASE_URL masih placeholder; aplikasi tidak akan bisa memuat data.")
// UPDATE_URL: urutan prioritas -P / environment (GitHub Actions) -> gradle.properties. Sebelumnya hanya -P, jadi kalau workflow tidak
// mengirimnya (atau variable-nya kosong) nilainya "" dan cek update mati diam-diam. Sekarang jatuh kembali ke gradle.properties seperti API_BASE_URL.
val updateUrl: String = run {
    val fromProject = (findProperty("UPDATE_URL") as String?)?.trim().orEmpty()
    val fromEnv = System.getenv("UPDATE_URL")?.trim().orEmpty()
    when {
        fromProject.isNotEmpty() -> fromProject
        fromEnv.isNotEmpty() -> fromEnv
        else -> Properties().apply {
            rootProject.file("gradle.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
        }.getProperty("UPDATE_URL")?.trim().orEmpty()
    }
}
require(updateUrl.isEmpty() || Regex("^https://\\S+$").matches(updateUrl)) { "UPDATE_URL harus diawali https:// (sekarang: \"$updateUrl\")" }
if (updateUrl.isEmpty() || updateUrl.contains("GANTI")) logger.warn("PERINGATAN: UPDATE_URL kosong/placeholder; pop up update di aplikasi TIDAK akan muncul.")
val versionCodeProp = (findProperty("VERSION_CODE") as String?)?.toIntOrNull() ?: 1
val versionNameProp = (findProperty("VERSION_NAME") as String?) ?: "1.0"
// Keystore rilis (opsional). Tanpa ini, APK rilis ditandatangani dengan debug key supaya tetap bisa dipasang.
// Password TIDAK boleh ditulis di repo: isi lewat environment (KEYSTORE_PASSWORD, KEY_PASSWORD, KEY_ALIAS, KEYSTORE_PATH) atau GitHub Secrets.
fun env(name: String, default: String): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default
fun envOrNull(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }
val keystoreFile: File? = file(env("KEYSTORE_PATH", "koyami.jks")).takeIf { it.exists() }
val keystorePassword: String? = envOrNull("KEYSTORE_PASSWORD")
val keyPasswordValue: String? = envOrNull("KEY_PASSWORD") ?: keystorePassword
if (keystoreFile != null && keystorePassword == null) logger.warn("PERINGATAN: keystore ditemukan tetapi KEYSTORE_PASSWORD kosong; APK rilis ditandatangani debug key.")

// Pengaman update: APK rilis yang ditandatangani debug key / ber-versionCode 1 TIDAK bisa menimpa instalasi lama. Pengguna lalu terpaksa uninstall
// dan SEMUA komik unduhan hilang. Di CI build rilis dihentikan bila keystore atau VERSION_CODE tidak ada (matikan dengan -PALLOW_UNSAFE_RELEASE=true).
val ciBuild = System.getenv("CI")?.equals("true", ignoreCase = true) == true
val allowUnsafeRelease = (findProperty("ALLOW_UNSAFE_RELEASE") as String?) == "true"

android {
    namespace = "id.koyami.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "id.koyami.app"
        minSdk = 24; targetSdk = 34; versionCode = versionCodeProp; versionName = versionNameProp
        resourceConfigurations += listOf("in", "en", "ms", "es", "ja")
        buildConfigField("String", "API_BASE_URL", "\"$apiBase\"")
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        // Domain untuk tautan bagikan komik (terpisah dari API_BASE_URL).
        val shareBase = (findProperty("SHARE_BASE_URL") as String?)?.trim()?.takeIf { it.isNotEmpty() } ?: "https://koyami.web.id/"
        buildConfigField("String", "SHARE_BASE_URL", "\"${shareBase.trimEnd('/')}/\"")
        manifestPlaceholders["usesCleartext"] = apiBase.startsWith("http://").toString()
    }
    signingConfigs {
        if (keystoreFile != null && keystorePassword != null) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = env("KEY_ALIAS", "koyami")
                keyPassword = keyPasswordValue
            }
        }
    }
    buildTypes {
        release {
            // R8: kode lebih ringkas & cepat start. Bila ada masalah di runtime, build dengan -PMINIFY=false.
            val minify = (findProperty("MINIFY") as String?)?.toBooleanStrictOrNull() ?: true
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions {
        jvmTarget = "17"
        // buang pemeriksaan null runtime yang tidak perlu: sedikit lebih cepat di jalur panas (scroll/recompose)
        freeCompilerArgs += listOf("-Xno-call-assertions", "-Xno-param-assertions", "-Xno-receiver-assertions")
    }
    packaging { resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.version", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
    lint { checkReleaseBuilds = false } // lint tidak ikut memblokir build APK di CI
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.profileinstaller:profileinstaller:1.3.1") // pasang baseline profile (Compose) -> start & scroll pertama lebih lancar
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-messaging")
    if (file("google-services.json").exists()) implementation("com.google.firebase:firebase-crashlytics")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("com.github.penfeizhou.android.animation:apng:3.0.5")
    implementation("androidx.vectordrawable:vectordrawable-animated:1.2.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Masuk dengan Google (Credential Manager)
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}

// Firebase aktif hanya bila google-services.json ada di folder app/ (tanpa itu build tetap jalan, push realtime nonaktif).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

gradle.taskGraph.whenReady {
    val releaseBuild = allTasks.any { it.project == project && Regex("^(assemble|package|bundle)Release$").matches(it.name) }
    if (releaseBuild && ciBuild && !allowUnsafeRelease) {
        if (android.signingConfigs.findByName("release") == null)
            throw GradleException("Build rilis di CI wajib memakai keystore tetap (KEYSTORE_PATH + KEYSTORE_PASSWORD). Tanpa itu APK ditandatangani debug key dan TIDAK bisa menimpa versi lama: pengguna harus uninstall dan komik unduhan mereka hilang.")
        if ((findProperty("VERSION_CODE") as String?)?.toIntOrNull() == null)
            throw GradleException("Build rilis di CI wajib mengirim -PVERSION_CODE=<angka naik>. Tanpa itu versionCode = 1 dan update ke aplikasi terpasang ditolak Android.")
    }
}

// Hapus sisa file versi lama yang masih ada di repo (bentrok dengan PNG/APNG baru).
listOf("tangan", "leopard", "kelinci", "venom", "tengkorak", "mata").forEach { n ->
    delete(file("src/main/res/raw/frame_$n.webp"), file("src/main/res/drawable-nodpi/frame_${n}_still.webp"))
}
delete(file("src/main/java/id/koyami/app/ProfileEffects.kt"), file("src/main/java/id/koyami/app/Diamonds.kt"), fileTree("src/main/res/raw") { include("fx_*") })
