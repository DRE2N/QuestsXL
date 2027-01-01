import net.minecrell.pluginyml.bukkit.BukkitPluginDescription
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    `java-library`
    `maven-publish`
    id("io.papermc.paperweight.userdev")
    id("xyz.jpenilla.run-paper")
    id("com.gradleup.shadow")
    id("net.minecrell.plugin-yml.bukkit")
}

val papyrusVersion = "26.4.1-SNAPSHOT"

dependencies {
    // First, because the Hecate jar brings an older copy of the same classes
    compileOnly("de.erethon.rhea:Rhea:0.1.0-SNAPSHOT")
    api(project(":language"))
    paperweight.devBundle("de.erethon.papyrus", papyrusVersion) { isChanging = true }
    compileOnly("de.erethon.aergia:Aergia:1.0.2-SNAPSHOT") { isTransitive = false }
    compileOnly("de.erethon.hephaestus:Hephaestus:26.4.1-SNAPSHOT")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Core:2.12.3") { isTransitive = false }
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Bukkit:2.12.3") { isTransitive = false }
    compileOnly("com.github.MilkBowl:VaultAPI:1.7") { isTransitive = false }
    compileOnly("de.erethon.hecate:Hecate:1.3-SNAPSHOT")
    compileOnly("de.erethon.tyche:Tyche:1.0-SNAPSHOT")
    compileOnly("de.erethon:Daedalus:1.4-SNAPSHOT") { isTransitive = false }
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("de.erethon.rhea:Rhea:0.1.0-SNAPSHOT")
    testRuntimeOnly("de.erethon.hecate:Hecate:1.3-SNAPSHOT") { isTransitive = false }
    testImplementation("org.junit.jupiter:junit-jupiter-api:5.11.0-M2")
    testImplementation("org.jdbi:jdbi3-core:3.49.1")
    testImplementation("org.jdbi:jdbi3-sqlobject:3.49.1")
    testImplementation("org.jdbi:jdbi3-postgres:3.49.1")
    testRuntimeOnly("org.postgresql:postgresql:42.7.5")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.11.0-M2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.0-M2")
}

val papyrusServerJar = layout.buildDirectory.file("server.jar")

val sidebarPackFragment by tasks.registering(Zip::class) {
    archiveFileName.set("questsxl-sidebar-fragment.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from(layout.projectDirectory.dir("src/main/sidebar-pack"))
}

tasks.register<Copy>("deploySidebarPackFragment") {
    group = "Erethon"
    dependsOn(sidebarPackFragment)
    from(sidebarPackFragment.flatMap { it.archiveFile })
    into("C:/Dev/Erethon/plugins/Hecate/pack-fragments")
}

val rheaCompilerDir = file("../../Rhea/compiler")
val rheaSource = layout.projectDirectory.dir("src/main/rhea")
val rheaOutput = layout.buildDirectory.dir("rhea")

val installRheaCompiler by tasks.registering(Exec::class) {
    inputs.files(file("../../Rhea/compiler/package.json"), file("../../Rhea/compiler/package-lock.json"))
    outputs.dir(file("../../Rhea/compiler/node_modules"))
    workingDir = rheaCompilerDir
    commandLine(if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm", "ci")
}

val installRheaBrowser by tasks.registering(Exec::class) {
    dependsOn(installRheaCompiler)
    workingDir = rheaCompilerDir
    commandLine("node", "node_modules/playwright/cli.js", "install", "chromium")
}

val compileRhea by tasks.registering(Exec::class) {
    dependsOn(installRheaBrowser)
    inputs.files(file("../../Rhea/compiler/compile.mjs"), file("../../Rhea/compiler/json-comments.mjs"))
    inputs.dir(rheaSource)
    outputs.dir(rheaOutput)
    workingDir = rheaCompilerDir
    commandLine("node", "compile.mjs", "--source", rheaSource.asFile.absolutePath,
        "--output", rheaOutput.get().asFile.absolutePath)
}

val verifyRhea by tasks.registering(Exec::class) {
    dependsOn(compileRhea)
    workingDir = rheaCompilerDir
    commandLine("node", "verify.mjs", rheaOutput.get().asFile.absolutePath, "12")
}

val rheaPackFragment by tasks.registering(Zip::class) {
    dependsOn(compileRhea)
    archiveFileName.set("questsxl-ui-fragment.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from(rheaOutput.map { it.dir("pack") })
}

val deployRheaPackFragment by tasks.registering(Copy::class) {
    dependsOn(rheaPackFragment)
    from(rheaPackFragment.flatMap { it.archiveFile })
    into("C:/Dev/Erethon/plugins/Hecate/pack-fragments")
}

tasks {
    val preparePapyrusServer by registering {
        group = "papyrus"
        description = "Downloads the Papyrus paperclip jar used by runServer."
        outputs.file(papyrusServerJar)
        doLast {
            val target = papyrusServerJar.get().asFile
            target.parentFile.mkdirs()
            val temporary = File(target.parentFile, target.name + ".download")
            temporary.delete()
            try {
                uri("https://github.com/DRE2N/Papyrus/releases/download/latest/papyrus-paperclip-26.4.1.jar")
                    .toURL().openStream().use { input ->
                        temporary.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                check(temporary.length() > 1_000_000L) {
                    "Downloaded Papyrus server jar is unexpectedly small (${temporary.length()} bytes)."
                }
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } finally {
                temporary.delete()
            }
        }
    }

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
            include(project(":language"))
            include(dependency("com.google.code.gson:gson:2.11.0"))
            include(dependency("de.erethon.rhea:.*"))
        }
        relocate("de.erethon.rhea", "de.erethon.questsxl.libs.rhea")
    }

    runServer {
        dependsOn(preparePapyrusServer)
        dependsOn(":hermes:deployToSharedServer")
        dependsOn(shadowJar)
        serverJar(papyrusServerJar.get().asFile)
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
        dependsOn(verifyRhea)
        from(rheaOutput.map { it.dir("templates") }) { into("rhea/templates") }
        // Dialogues measure their text with the fonts of the pack
        from("src/main/rhea/assets") {
            include("AlegreyaSans-Medium.ttf", "AlegreyaSans-Bold.ttf")
            into("dialogue")
        }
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
        depend = listOf("Hecate")
        softDepend = listOf("Aergia", "Daedalus")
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
