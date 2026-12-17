pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}

rootProject.name = "QuestsXL"
include("language", "plugin", "hermes")
includeBuild("../Rhea")
