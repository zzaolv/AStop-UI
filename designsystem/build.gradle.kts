plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_stability.conf")
    )
}

android {
    namespace = "com.zeaolv.astop.designsystem"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig { minSdk = 31 }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Lint 跳过测试源码，缩短 CI 耗时
    lint { ignoreTestSources = true }
}

// 无设备端 androidTest，禁用空变体以省去多余的编译与 Lint 任务
androidComponents { beforeVariants { it.androidTest.enable = false } }

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // 形变浮层的 BackHandler
    implementation(libs.androidx.activity.compose)
    api(libs.backdrop)
    api(libs.kyant.shapes)

    testImplementation(libs.junit)
}
