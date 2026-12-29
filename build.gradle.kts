/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import xyz.jpenilla.resourcefactory.paper.PaperPluginYaml

group = "com.cjcrafter"
version = "4.3.1"

plugins {
    `java-library`
    id("com.gradleup.shadow") version "9.4.2"
    id("xyz.jpenilla.resource-factory-paper-convention") version "1.3.1"
}

// Local integration builds: "-PmechanicsLocalRepo=<dir>" resolves the other Mechanics plugins from that
// file repository only.
val mechanicsLocalRepo = providers.gradleProperty("mechanicsLocalRepo").orNull
if (mechanicsLocalRepo == null) {
    logger.warn("mechanicsLocalRepo is not set: using the published MechanicsCore and WeaponMechanics. This is not the Paper 26.3 integration build.")
}

fun providerVersion(property: String, published: String): String {
    return providers.gradleProperty(property).orNull
        ?: if (mechanicsLocalRepo == null) published
        else throw GradleException("mechanicsLocalRepo is set, so -P$property=<version> is required")
}

val mechanicsCoreVersion = providerVersion("mechanicsCoreVersion", "4.3.1")
val weaponMechanicsVersion = providerVersion("weaponMechanicsVersion", "4.3.1")

paperPluginYaml {
    main = "com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics"
    name = "WeaponMechanicsCosmetics"
    apiVersion = "26.3"
    foliaSupported = true

    authors = listOf("CJCrafter", "DeeCaaD")
    dependencies {
        server("packetevents", required = true, load = PaperPluginYaml.Load.BEFORE)
        server("MechanicsCore", required = true, load = PaperPluginYaml.Load.BEFORE)
        server("WeaponMechanics", required = true, load = PaperPluginYaml.Load.BEFORE)
        server("VivecraftSpigot", required = false)
        server("ItemsAdder", required = false, load = PaperPluginYaml.Load.BEFORE)
        server("ModelEngine", required = false, load = PaperPluginYaml.Load.BEFORE)
    }
}

repositories {
    if (mechanicsLocalRepo != null) {
        // Exclusive, so a missing provider fails the build instead of falling back to a public copy
        exclusiveContent {
            forRepository {
                maven {
                    name = "mechanicsLocal"
                    url = file(mechanicsLocalRepo).toURI()
                }
            }
            filter {
                includeModule("com.cjcrafter", "mechanicscore")
                includeModule("com.cjcrafter", "weaponmechanics")
                includeModule("com.cjcrafter", "armormechanics")
            }
        }
    }
    mavenCentral()
    maven(url = "https://repo.papermc.io/repository/maven-public/") // Paper
    maven(url = "https://repo.codemc.io/repository/maven-releases/") // PacketEvents
    maven(url = "https://mvn.lumine.io/repository/maven-public/") { // ModelEngine
        content { includeGroup("com.ticxo.modelengine") }
    }
}

dependencies {
    compileOnly("org.jetbrains:annotations:26.1.0")

    compileOnly("io.papermc.paper:paper-api:26.3.build.278-stable")
    compileOnly("org.joml:joml") {
        version { strictly("1.10.9") } // the version that the server provides
    }

    compileOnly("com.cjcrafter:mechanicscore:$mechanicsCoreVersion")
    compileOnly("com.cjcrafter:weaponmechanics:$weaponMechanicsVersion")
    compileOnly("com.cjcrafter:vivecraft:3.0.0")
    compileOnly("com.github.retrooper:packetevents-spigot:2.15.1")
    compileOnly("com.github.cryptomorin:XSeries:13.7.0")
    compileOnly("com.cjcrafter:foliascheduler:0.8.0")
    compileOnly("dev.jorel:commandapi-paper-core:12.1.0")
    compileOnly("org.bstats:bstats-bukkit:3.1.0")
    compileOnly("beer.devs:itemsadder-api:4.0.17")
    compileOnly("com.ticxo.modelengine:ModelEngine:R4.1.1")

    implementation("org.mariuszgromada.math:MathParser.org-mXparser:5.2.1")

    testImplementation(platform("org.junit:junit-bom:6.1.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.mockito:mockito-core:5.25.0")
    testImplementation("io.netty:netty-transport:4.2.16.Final") // the server provides netty at runtime
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Our classes extend/implement classes of the server and the other plugins, so the tests need them as well
configurations.testImplementation {
    extendsFrom(configurations.compileOnly.get())
}

// The plain JAR has the same file name as the shadow JAR, so keep it in its own directory
tasks.jar {
    destinationDirectory.set(layout.buildDirectory.dir("unshaded"))
}

tasks.shadowJar {
    archiveFileName.set("WeaponMechanicsCosmetics-${project.version}.jar")

    relocate("org.mariuszgromada.math", "com.cjcrafter.weaponmechanicscosmetics.lib.math")
    relocate("org.bstats", "me.deecaad.core.lib.bstats")
    relocate("com.cryptomorin.xseries", "me.deecaad.core.lib.xseries")
    relocate("com.cjcrafter.foliascheduler", "me.deecaad.core.lib.scheduler")
    relocate("dev.jorel.commandapi", "me.deecaad.core.lib.commandapi")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks {
    compileJava {
        options.encoding = Charsets.UTF_8.name() // We want UTF-8 for everything
        options.release.set(25)
    }
    compileTestJava {
        options.encoding = Charsets.UTF_8.name() // We want UTF-8 for everything
    }
    javadoc {
        options.encoding = Charsets.UTF_8.name() // We want UTF-8 for everything
    }
    processResources {
        filteringCharset = Charsets.UTF_8.name() // We want UTF-8 for everything
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed", "skipped", "passed")
        exceptionFormat = TestExceptionFormat.FULL
    }

    // PackagedJarTest inspects the JAR that server owners install
    val shadowJarFile = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(shadowJarFile).withPropertyName("shadowJar").withPathSensitivity(PathSensitivity.NONE)
    doFirst { systemProperty("cosmetics.shadowJar", shadowJarFile.get().asFile.absolutePath) }
}
