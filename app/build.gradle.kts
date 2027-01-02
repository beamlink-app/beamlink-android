import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * 변경 전 정책 - google-services 플러그인을 항상 적용해서 app/google-services.json 이 없으면 빌드가 실패했다.
 * 변경 후 정책 - 파일이 있을 때만 적용한다. 없으면 푸시 알림 등록만 건너뛰고 나머지는 그대로 동작한다.
 * 변경 이유 - Firebase 프로젝트 없이도 소스에서 빌드할 수 있게 한다.
 * 영향 범위 - 파일이 없는 빌드의 푸시 알림. 파일이 있는 스토어 빌드는 전과 같다.
 */
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use(keystoreProperties::load)
}

fun signingProp(key: String): String? =
    keystoreProperties.getProperty(key)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingProp("storeFile")
val releaseStorePassword = signingProp("storePassword")
val releaseKeyAlias = signingProp("keyAlias")
val releaseKeyPassword = signingProp("keyPassword")

val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

/*
 * 현장 dev 빌드는 커밋 수만큼 패치 번호가 자동 증가한다.
 * 스토어 릴리스 커밋을 앵커로, 이후 커밋 수만큼 versionCode/patch를
 * 올린다 → `gradlew assembleDebug` 재실행 시마다 (커밋을 새로
 * 만들면) 버전이 저절로 올라가 설치본 구분이 명확하다. git이 없거나 앵커가
 * 깨진 빌드(shallow/CI)는 스토어 값으로 안전하게 폴백한다.
 *
 * 스토어 릴리스는 `-PbeamlinkRelease=1`로 빌드한다 — dev 카운트를 무시하고
 * devBase* 값을 그대로 쓴다(Mac assemble-app.sh의 BEAMLINK_RELEASE와 동일
 * 역할). 릴리스 절차: ① 이 상수를 새 스토어 버전으로 올려 커밋 ② 이 플래그로
 * AAB/APK 빌드 ③ 후속 커밋으로 devReleaseAnchor를 릴리스 커밋으로 갱신.
 */
val devBaseVersionCode = 350
val devBaseVersionName = "0.12.0-beta.39"
val devReleaseAnchor = "90ec013"
val isStoreRelease = providers.gradleProperty("beamlinkRelease").getOrElse("0") == "1"

// 설정 캐시 규칙상 configuration 타임 외부 프로세스는 providers.exec로만
// 허용된다(Gradle 9+). ProcessBuilder 직접 호출은 캐시 저장 자체가 실패함.
fun devGit(vararg args: String): String? = runCatching {
    val result = providers.exec {
        commandLine("git", "-C", rootProject.projectDir.absolutePath, *args)
        isIgnoreExitValue = true
    }
    val output = result.standardOutput.asText.get().trim()
    if (result.result.get().exitValue == 0 && output.isNotEmpty()) output else null
}.getOrNull()

fun devCommitsSinceRelease(): Int? {
    val fromAnchor = devGit("rev-list", "--count", "$devReleaseAnchor..HEAD")?.toIntOrNull()
    if (fromAnchor != null) return fromAnchor
    // shallow/CI: 앵커가 없으면 전체 커밋 수에서 릴리스 시점 개수를 뺀다.
    val total = devGit("rev-list", "--count", "HEAD")?.toIntOrNull() ?: return null
    val releaseCount = devGit("rev-list", "--count", devReleaseAnchor)?.toIntOrNull() ?: return null
    return (total - releaseCount).coerceAtLeast(0)
}

val devPatch = if (isStoreRelease) 0 else devCommitsSinceRelease() ?: 0
val devVersionName = if (devPatch > 0) "$devBaseVersionName-dev.$devPatch" else devBaseVersionName
val devVersionCode = devBaseVersionCode + devPatch

android {
    namespace = "com.getbeamlink"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.getbeamlink"
        minSdk = 26
        targetSdk = 37
        versionCode = devVersionCode
        // 임시 dev 구분: 커밋마다 patch가 자동 증가하는 versionName(스토어 빌드와 구별).
        versionName = devVersionName

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                arguments += listOf("-DMSQUIC_VERSION=2.5.7")
            }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Play의 앱 최적화 요건(난독화 ≥25%) 충족: R8 축소+난독화+리소스
            // 축소를 켠다. JNI 표면(msquic_jni.cpp ↔ MsQuicClient)은
            // proguard-rules.pro의 keep 규칙으로 보존된다.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // 앱 안에서 언어를 바꾸므로 폰 언어와 상관없이 한국어·영어 문구를 모두 설치한다.
    bundle {
        language {
            enableSplit = false
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    val cameraXVersion = "1.4.0"

    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation(project(":beamlink-terminal"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.zxing:core:3.5.3")
    // Sponsoring in settings (billing/Sponsor.kt).
    implementation("com.android.billingclient:billing:8.3.0")
    // Agent alerts while the app is closed. Messaging only — no Analytics.
    implementation(platform("com.google.firebase:firebase-bom:34.19.0"))
    implementation("com.google.firebase:firebase-messaging")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
