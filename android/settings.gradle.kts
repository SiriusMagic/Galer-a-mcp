pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Luma"
include(":app")
include(":familia")
include(":busqueda") // «Búsqueda de Galería»: el complemento con el modelo, que se instala aparte
