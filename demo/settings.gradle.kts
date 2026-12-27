pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://zzaolv.github.io/astop-core-dist/maven/") {
            content { includeGroup("com.zeaolv.astop") }
        }
    }
}

rootProject.name = "AStopDemo"

include(":app")
