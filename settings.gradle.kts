pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.davidliu") } } // one part of LiveKit is only there
        maven("https://download.linphone.org/maven_repository") { content { includeGroup("org.linphone") } }
    }
}
rootProject.name = "EinfachStart"
include(":app")
