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
        // Prebuilt One UI 9 (SESL 9) libraries, see libs-repo/README.md.
        maven {
            url = uri("libs-repo")
            content { includeGroupByRegex("sesl\\..*") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "OneExpire"
include(":app")
