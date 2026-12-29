pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        // Mozilla bibliotekos imamos tik iš Mozilla, visa kita – tik iš Google ir Maven Central.
        exclusiveContent {
            forRepository { maven("https://maven.mozilla.org/maven2") }
            filter { includeGroupByRegex("org\\.mozilla\\..*") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "stillwater"

include(":app", ":sync")
