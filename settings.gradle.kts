pluginManagement {
    repositories {
        google()
        mavenCentral()
        // reserva: espelho do Maven Central mantido pelo Google (para quando o Central falhar)
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}
rootProject.name = "Sonic3Port"
include(":app")
