plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// 开发用假客户端开关：-Pastop.fakeCore=true 且仅 debug 构建生效
val fakeCore: Boolean =
    providers.gradleProperty("astop.fakeCore").map { it.toBoolean() }.getOrElse(false)

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // 底部弹层（ModalBottomSheet / SheetState）仍是实验 API，全模块统一放行
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_stability.conf")
    )
}

// 正式签名配置：Gradle 属性或环境变量，四项齐全才启用
fun signingValue(name: String): String? =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull

val keystorePath = signingValue("ASTOP_KEYSTORE_PATH")
val keystorePassword = signingValue("ASTOP_KEYSTORE_PASSWORD")
val keyAliasValue = signingValue("ASTOP_KEY_ALIAS")
val keyPasswordValue = signingValue("ASTOP_KEY_PASSWORD")
val hasReleaseSigning =
    listOf(keystorePath, keystorePassword, keyAliasValue, keyPasswordValue).all {
        !it.isNullOrBlank()
    }

// 只构建未签名的 release 包（产物 app-release-unsigned.apk），由发布流程另行签名
val unsignedRelease: Boolean =
    providers.gradleProperty("astop.unsignedRelease").map { it.toBoolean() }.getOrElse(false)

// 版本由 tools/version.sh 按当前提交计算；经 git 别名调用，Windows 上也能用 Git 自带的 sh
val (calVerName, calVerCode) =
    providers
        .exec {
            workingDir = rootDir
            commandLine("git", "-c", "alias.calver=!sh tools/version.sh", "calver")
        }
        .standardOutput
        .asText
        .get()
        .trim()
        .split(' ')

android {
    namespace = "com.zeaolv.astop"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.zeaolv.astop"
        minSdk = 31
        targetSdk = 37
        versionCode = calVerCode.toInt()
        versionName = calVerName
        // release 永远为 false；只有 debug 构建可由 astop.fakeCore 打开
        buildConfigField("boolean", "FAKE_CORE", "false")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // Roborazzi / Robolectric 需要合并后的资源
        unitTests.isIncludeAndroidResources = true
        // 截图里的时间按默认时区格式化，本机与 CI 时区不同：
        // 以启动参数把测试 JVM 固定为 UTC（systemProperty 在 JVM 启动后才设置，来不及生效）
        unitTests.all { it.jvmArgs("-Duser.timezone=UTC") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // 单元测试与 Roborazzi 截图测试不是发布产物，Lint 跳过测试源码以缩短 CI 耗时
    lint { ignoreTestSources = true }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        debug { buildConfigField("boolean", "FAKE_CORE", fakeCore.toString()) }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 签名配置缺失时不回落 debug 签名，由下面的任务图检查让构建失败
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
}

// 当前模块无设备端 androidTest，禁用空变体以省去多余的 androidTest 编译与 Lint 分析任务
androidComponents { beforeVariants { it.androidTest.enable = false } }

dependencies {
    implementation("com.zeaolv.astop:core-sdk:${libs.versions.coreSdk.get()}")
    // 仅提供给编译期与 R8 作为库类路径（不打入 APK），使 R8 能识别 XposedModule / XposedInterface$Hooker 覆写关系
    compileOnly(libs.libxposed.api)
    implementation(project(":designsystem"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// 任务图含 release 打包任务而缺少正式签名时直接失败
gradle.taskGraph.whenReady {
    val releaseRequested = allTasks.any {
        it.name == "assembleRelease" || it.name == "bundleRelease"
    }
    if (releaseRequested && !hasReleaseSigning && !unsignedRelease) {
        throw GradleException(
            "缺少正式签名配置：需要提供 ASTOP_KEYSTORE_PATH、ASTOP_KEYSTORE_PASSWORD、" +
                "ASTOP_KEY_ALIAS、ASTOP_KEY_PASSWORD（Gradle 属性或环境变量）。release 构建不会回落 debug 签名。"
        )
    }
}
