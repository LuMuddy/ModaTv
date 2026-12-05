import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 签名材料只存在于 local.properties（已被 .gitignore 排除），构建期读进来建 signingConfig。
// 四个键：modatv.keystoreFile / modatv.keystorePassword / modatv.keyAlias / modatv.keyPassword。
// 路径相对工程根解析，密钥文件本身也在 .gitignore 里。
val localSecrets = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

fun secret(key: String): String = localSecrets.getProperty(key).orEmpty()

// 发版时 CI 从 git tag 推导，用 -Pmodatv.versionName / -Pmodatv.versionCode 覆盖。
// 先算成变量：产物文件名也要拿版本号，只写在 defaultConfig 里就取不到了。
fun encodeVersionCode(name: String): Int? {
    val parts = name.split(".")
    if (parts.size != 3) return null
    val nums = parts.map { it.toIntOrNull() ?: return null }
    // 每段必须小于 100，否则串段（1.0.100 与 1.1.0 撞号）
    if (nums.any { it !in 0..99 }) return null
    return nums[0] * 10000 + nums[1] * 100 + nums[2]
}

// 拿不到 tag（源码压缩包、浅克隆里没有 tag）时静默退回下面的兜底常量，不让构建失败。
val gitTagVersion: String? = runCatching {
    providers.exec {
        commandLine("git", "describe", "--tags", "--abbrev=0")
        workingDir = rootProject.projectDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().removePrefix("v")
}.getOrNull()?.takeIf { encodeVersionCode(it) != null }

val appVersionName = (project.findProperty("modatv.versionName") as String?) ?: gitTagVersion ?: "1.0.3"
val appVersionCode = (project.findProperty("modatv.versionCode") as String?)?.toIntOrNull()
    ?: gitTagVersion?.let { encodeVersionCode(it) }?.plus(1)
    ?: 10004

android {
    namespace = "com.moda.tv"
    compileSdk = 35

    /**
     * 4.4 分支（feature/android4.4-legacy）：
     * - minSdk 从 23 降到 19（Android 4.4 / KitKat），老电视盒子才装得上。
     * - UI 从 Jetpack Compose 全部改为 View/XML：Compose 1.10 的 ui/foundation 硬要求 minSdk 23，
     *   连 5.0 都装不上，4.4 更无可能。data / model / TvViewModel(经 state 垫片) / PlayerEngine 复用。
     */
    defaultConfig {
        applicationId = "com.moda.tv"
        minSdk = 19
        targetSdk = 34
        // minSdk < 21 用 core library desugaring 时必须开 multidex（AGP 强制）；
        // 4.4 无原生多 dex 支持，运行时靠 androidx.multidex 的 MultiDexApplication。
        multiDexEnabled = true
        versionCode = appVersionCode
        versionName = appVersionName

        /**
         * 只保留 TV 盒子真正常见的两个 ABI。
         * ijk 的 native 包同时打了 arm64-v8a / armeabi-v7a / armeabi / x86_64，
         * 每个 ABI 的 libijkffmpeg.so 都在 5~12MB，全量收进来会让 APK 直接多出几十 MB，
         * 而电视端几乎不存在 x86/armeabi 设备，所以按 ABI 过滤是性价比最高的一刀。
         * 老盒子基本都是 armeabi-v7a，arm64 兼顾新机。
         */
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    /**
     * 签名材料只从 local.properties 读，那文件永远不进仓库。
     * 没写 modatv.keystoreFile 时不建 signingConfig，assembleRelease 会出
     * app-release-unsigned.apk —— 装不上但编得过。
     */
    val releaseKeystore = secret("modatv.keystoreFile")
    signingConfigs {
        if (releaseKeystore.isNotBlank()) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore)
                storePassword = secret("modatv.keystorePassword")
                keyAlias = secret("modatv.keyAlias")
                keyPassword = secret("modatv.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        // 4.4 分支不再使用 Compose；设置页要在运行时显示版本号，必须生成 BuildConfig
        buildConfig = true
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

/**
 * 产物文件名固定成 ModaTv<版本>.apk（契约同 master，不改）。
 */
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)
                ?.outputFileName
                ?.set("ModaTv${appVersionName}.apk")
        }
    }
}

dependencies {
    // ---- View/XML UI 技术栈（替代 Compose）----
    implementation("androidx.appcompat:appcompat:1.6.1")          // min 14
    implementation("androidx.recyclerview:recyclerview:1.3.2")    // min 19（4.4 可用）
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.core:core-ktx:1.12.0")               // min 19
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")   // min 14
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.6.2")
    // minSdk<21 的多 dex 运行时支持
    implementation("androidx.multidex:multidex:2.0.1")

    /**
     * IJK 内核：自包含 AAR，带 IjkMediaPlayer 的 Java 类与 arm64/armv7 的
     * libijkplayer/libijkffmpeg/libijksdl.so。4.4 分支只用它：它的软解打包在
     * libijkffmpeg.so 里，不依赖系统是否提供软件解码器，老盒子格式兼容性最好。
     * （master 上的 media3/ExoPlayer 在 4.4 上不可用，本分支移除。）
     */
    implementation("xyz.doikki.android.dkplayer:player-ijk:3.3.7")

    /** 微信登录二维码：本地画矩阵，只引纯 JVM 的 core（不引 android-core/javase） */
    implementation("com.google.zxing:core:3.5.3")

    // OkHttp 3.12.13 是最后一个支持 Android 4.4（API 19）的分支；4.x 全系要 API 21+。
    implementation("com.squareup.okhttp3:okhttp:3.12.13")
    implementation("com.squareup.okhttp3:logging-interceptor:3.12.13")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // DataStore 1.0.0（min 14）；1.1.x 的 minSdk 更高，4.4 不用。
    implementation("androidx.datastore:datastore-preferences:1.0.0")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")
}
