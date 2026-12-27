pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven(
            providers
                .gradleProperty("astop.coreMavenUrl")
                .getOrElse("https://zzaolv.github.io/astop-core-dist/maven/")
        ) {
            content { includeGroup("com.zeaolv.astop") }
        }
    }
}

rootProject.name = "astop"

include(":app", ":designsystem")

// 本地联调：同级有 astop-core 时，复合构建把 core-sdk 替换为其 :sdk
val coreDir = file("../astop-core")

if (
    providers.gradleProperty("astop.useLocalCore").getOrElse("true") == "true" &&
        coreDir.resolve("settings.gradle.kts").exists()
) {
    includeBuild(coreDir) {
        dependencySubstitution {
            substitute(module("com.zeaolv.astop:core-sdk")).using(project(":sdk"))
        }
    }
}
