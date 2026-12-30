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
        // Xposed API 82（仅编译期依赖，运行时由 LSPosed 提供）
        maven { url = uri("https://api.xposed.info/") }
    }
}

rootProject.name = "PermissionGhost"
include(":app")
