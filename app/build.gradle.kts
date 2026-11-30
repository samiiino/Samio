import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.github.jk1.dependency-license-report") version "3.1.5"
}

val releaseStoreFile = System.getenv("RELEASE_STORE_FILE")
val releaseStorePassword = System.getenv("KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("KEY_ALIAS")
val releaseKeyPassword = System.getenv("KEY_PASSWORD")
val hasProductionSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

// Prefer the release workflow's requested tag, then the pushed tag.
// Accept both "v1.2.0" and the existing "v.1.1.0" tag style.
val releaseTag = (
    System.getenv("RELEASE_TAG_INPUT")?.takeIf { it.isNotBlank() }
        ?: System.getenv("GITHUB_REF_NAME")
    ).orEmpty().removePrefix("v").removePrefix(".")
val parsedVersion = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(releaseTag)

// Reserve 10,000 versionCode values per patch version.
// A stable release uses the final slot. Development builds use their GitHub run number
// within the next patch version's range, so each main build upgrades the previous build
// and the eventual stable release upgrades the development APK without an uninstall.
// Outside GitHub Actions (including F-Droid builds), fall back to the latest stable release.
val developmentVersionName = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: "1.3.6"
val developmentBuildNumber = System.getenv("APP_BUILD_NUMBER")?.toIntOrNull() ?: 0
val appVersionName = parsedVersion?.value ?: developmentVersionName
val appVersionCode = (parsedVersion?.value ?: developmentVersionName)
    .let { versionName ->
        val version = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)(?:-.*)?$").matchEntire(versionName)
            ?: error("Invalid app version name: $versionName")
        val (major, minor, patch) = version.destructured
        val baseCode = major.toInt() * 100_000_000 +
            minor.toInt() * 1_000_000 +
            patch.toInt() * 10_000
        if (parsedVersion != null || !versionName.contains("-")) {
            baseCode + 9_999
        } else {
            require(developmentBuildNumber in 0..9_998) {
                "Development build number must be between 0 and 9998"
            }
            baseCode + developmentBuildNumber
        }
    }

// Keep font sources checked into the repository and decode them locally into Android resources.
// This avoids runtime and build-time font downloads.
val generatedBundledFonts = layout.buildDirectory.dir("generated/res/bundledFonts")
val generateBundledFonts by tasks.registering {
    val fontSourceFiles = fileTree(layout.projectDirectory.dir("font-source")) {
        include("*.ttf.b64")
    }
    inputs.files(fontSourceFiles)
    outputs.dir(generatedBundledFonts)
    doLast {
        val outputDir = generatedBundledFonts.get().dir("font").asFile
        outputDir.mkdirs()
        fontSourceFiles.files.forEach { source ->
            val outputFile = outputDir.resolve(source.name.removeSuffix(".b64"))
            outputFile.writeBytes(Base64.getMimeDecoder().decode(source.readText()))
        }
    }
}

val generatedChangelogAssets = layout.buildDirectory.dir("generated/assets/changelog")
val prepareChangelogAsset by tasks.registering(Copy::class) {
    from(rootProject.file("CHANGELOG.md"))
    into(generatedChangelogAssets)
    rename { "changelog.md" }
}

android {
    namespace = "com.insomdroid.dislauncher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.insomdroid.dislauncher"
        minSdk = 26
        targetSdk = 36
        // Keep literal release values here so F-Droid can discover them without evaluating Gradle.
        // CI overrides the packaged version through androidComponents below.
        versionCode = 103069999
        versionName = "1.3.6"
    }

    signingConfigs {
        if (hasProductionSigning) {
            create("production") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Main-branch and release builds use the production key when supplied.
            // Pull-request CI builds use debug signing because production secrets are unavailable.
            signingConfig = if (hasProductionSigning) {
                signingConfigs.getByName("production")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    sourceSets.getByName("main").res.srcDir(generatedBundledFonts)
    sourceSets.getByName("main").assets.srcDir(generatedChangelogAssets)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.named("preBuild").configure {
    dependsOn(prepareChangelogAsset, generateBundledFonts)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)

    testImplementation("junit:junit:4.13.2")
    // Use the real org.json implementation in JVM tests instead of Android's mocked stubs.
    testImplementation("org.json:json:20260814")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("com.kizitonwose.calendar:compose:2.10.1")

    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-strikethrough:4.6.2")
    implementation("io.noties.markwon:ext-tasklist:4.6.2")
    implementation("io.noties.markwon:html:4.6.2")
    implementation("io.noties.markwon:image:4.6.2")
    // Markwon's image module references these optional decoders during minification.
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("pl.droidsonroids.gif:android-gif-drawable:1.2.29")
}

// F-Droid reads literal defaultConfig version values from source. Keep CI's existing
// release-tag and nightly versioning behavior by overriding the generated variant outputs.
androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(appVersionCode)
            output.versionName.set(appVersionName)
        }
    }
}
