pluginManagement {
    includeBuild("buildLogic")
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

rootProject.name = "ShitiQuiz"
include(":app")
include(":shared:core")
include(":shared:data")
include(":shared:ai")
include(":shared:cloud")
include(":shared:application")
include(":shared:importer")
include(":composeApp")
include(":desktopApp")
