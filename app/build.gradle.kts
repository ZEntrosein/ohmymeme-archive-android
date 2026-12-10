import java.util.Properties

val appVersionName = "0.1.10"

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signProp(name: String): String? = System.getenv(name) ?: keystoreProps.getProperty(name)
val hasReleaseSigning = listOf(
    "KEYSTORE_PATH", "KEYSTORE_STORE_PASSWORD", "KEYSTORE_KEY_ALIAS", "KEYSTORE_KEY_PASSWORD"
).all { !signProp(it).isNullOrBlank() }

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.ohmymeme.app"
    sourceSets.getByName("test").resources.srcDir("src/sharedTest/resources")
    sourceSets.getByName("androidTest").assets.srcDir("src/sharedTest/resources")
    compileSdk {
        version = release(36)
    }

    signingConfigs {
        create("archive") {
            storeFile = signProp("KEYSTORE_PATH")?.let { rootProject.file(it) }
            storePassword = signProp("KEYSTORE_STORE_PASSWORD")
            keyAlias = signProp("KEYSTORE_KEY_ALIAS")
            keyPassword = signProp("KEYSTORE_KEY_PASSWORD")
        }
    }

    defaultConfig {
        applicationId = "com.zentrosein.ohmymeme.archive"
        minSdk = 28
        targetSdk = 36
        versionCode = 11
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("archive")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        val capName = variant.name.replaceFirstChar { it.uppercase() }
        val apkDir = layout.buildDirectory.dir("outputs/apk/${variant.name}")
        val signingSuffix = if (variant.name == "release" && !hasReleaseSigning) "-unsigned" else ""
        val exportTask = tasks.register("export${capName}Apk") {
            dependsOn("package${capName}")
            doLast {
                val dir = apkDir.get().asFile
                val apk = dir.resolve("app-${variant.name}$signingSuffix.apk")
                check(apk.isFile) { "Packaged APK not found: $apk" }
                val target = dir.resolve("OhMyMeme-Archive-Android-$appVersionName-${variant.name}$signingSuffix.apk")
                apk.copyTo(target, overwrite = true)
            }
        }
        tasks.configureEach {
            if (name == "assemble${capName}") {
                dependsOn(exportTask)
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.material)
    implementation(libs.xz)
    implementation(libs.androidx.documentfile)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.zxing.embedded)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
