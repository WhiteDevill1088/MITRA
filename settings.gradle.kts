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
    }
}

rootProject.name = "MITRA"
include(":app")
include(":core:inference")
include(":core:speech")
include(":core:vault")
include(":core:modelmanager")
include(":feature:chat")
include(":feature:onboarding")
include(":feature:settings")
