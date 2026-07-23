import net.minecrell.pluginyml.bukkit.BukkitPluginDescription

plugins {
    `java-library`
    `maven-publish`
    id("io.papermc.paperweight.userdev")
    id("xyz.jpenilla.run-paper")
    id("com.gradleup.shadow")
    id("net.minecrell.plugin-yml.bukkit")
}

val papyrusVersion = "26.1.2-SNAPSHOT"

dependencies {
    paperweight.devBundle("de.erethon.papyrus", papyrusVersion) { isChanging = true }
    compileOnly("de.erethon.aergia:Aergia:1.0.1") { isTransitive = false }
    compileOnly("de.erethon.hephaestus:Hephaestus:1.0.5-SNAPSHOT")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Core:2.3.0") { isTransitive = false }
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Bukkit:2.3.0") { isTransitive = false }
    compileOnly("com.github.MilkBowl:VaultAPI:1.7") { isTransitive = false }
    compileOnly("de.erethon.hecate:Hecate:1.2-SNAPSHOT")
    compileOnly("de.erethon.tyche:Tyche:1.0-SNAPSHOT")
    implementation("com.google.code.gson:gson:2.11.0")
    testImplementation("org.junit.jupiter:junit-jupiter-api:5.11.0-M2")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.11.0-M2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.0-M2")
}

tasks {
    register<JavaExec>("validateQxlContent") {
        group = "verification"
        description = "Compiles QuestsXL content without activating it. Use -PqxlContentDir=<path> and optionally -PqxlValidationJson=<path>."
        // paperweight adds the mapped Paper runtime to the test classpath; the compiler uses Bukkit's YAML parser.
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass.set("de.erethon.questsxl.tool.ContentValidationMain")
        val contentDir = providers.gradleProperty("qxlContentDir").orElse("C:\\Dev\\Erethon\\plugins\\QuestsXL")
        args(contentDir.get())
        providers.gradleProperty("qxlValidationJson").orNull?.let { args(it) }
    }

    assemble {
        dependsOn(shadowJar)
    }

    jar {
        manifest {
            attributes(
                "Main-Class" to "de.erethon.questsxl.tool.DocGenerator",
                "paperweight-mappings-namespace" to "mojang"
            )
        }
    }

    shadowJar {
        archiveBaseName.set("QuestsXL")
        dependencies {
            include(dependency("com.google.code.gson:gson:2.11.0"))
        }
    }

    runServer {
        dependsOn(":hermes:deployToSharedServer")
        dependsOn(shadowJar)
        if (!project.buildDir.exists()) {
            project.buildDir.mkdir()
        }
        val f = File(project.buildDir, "server.jar")
        uri("https://github.com/DRE2N/Papyrus/releases/download/latest/papyrus-paperclip-26.1.2.jar").toURL().openStream().use { it.copyTo(f.outputStream()) }
        serverJar(f)
        runDirectory.set(file("C:\\Dev\\Erethon"))
    }

    compileJava {
        options.encoding = Charsets.UTF_8.name()
        options.release.set(25)
    }
    javadoc {
        options.encoding = Charsets.UTF_8.name()
    }
    processResources {
        filteringCharset = Charsets.UTF_8.name()
    }
    test {
        useJUnitPlatform()
    }

    bukkit {
        load = BukkitPluginDescription.PluginLoadOrder.POSTWORLD
        main = "de.erethon.questsxl.QuestsXL"
        apiVersion = "1.21"
        name = "QuestsXL"
        authors = listOf("Malfrador", "Fyreum")
        depend = listOf("Hecate", "Aergia")
    }
}

publishing {
    repositories {
        maven {
            name = "erethon"
            url = uri("https://repo.erethon.de/snapshots")
            credentials(PasswordCredentials::class)
            authentication {
                create<BasicAuthentication>("basic")
            }
        }
    }
    publications {
        create<MavenPublication>("maven") {
            groupId = "${project.group}"
            artifactId = "QuestsXL"
            version = "${project.version}"

            artifact(tasks.named("shadowJar").get()) {
                classifier = ""
            }
        }
    }
}
