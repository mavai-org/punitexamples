pluginManagement {
    // Resolve the PUnit Gradle plugin from the local punit build when available
    val punitPluginDir = file("../punit/punit-gradle-plugin")
    if (punitPluginDir.isDirectory && !providers.gradleProperty("publishedDependencies").isPresent) {
        includeBuild(punitPluginDir)
    }

    // Allow resolving the PUnit plugin from Maven Central (used when local build is absent)
    plugins {
        id("org.mavai.punit") version "0.19.0"
    }
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "punitexamples"

// Use local punit when available (sibling folder), Maven Central otherwise
val punitDir = file("../punit")
if (punitDir.isDirectory && !providers.gradleProperty("publishedDependencies").isPresent) {
    includeBuild(punitDir) {
        dependencySubstitution {
            substitute(module("org.mavai:punit")).using(project(":"))
            substitute(module("org.mavai:punit-core")).using(project(":punit-core"))
            substitute(module("org.mavai:punit-sentinel")).using(project(":punit-sentinel"))
            substitute(module("org.mavai:punit-report")).using(project(":punit-report"))
            substitute(module("org.mavai:punit-decl")).using(project(":punit-decl"))
            substitute(module("org.mavai:punit-lm")).using(project(":punit-lm"))
        }
    }
}

// Use local outcome when available
val outcomeDir = file("../outcome")
if (outcomeDir.isDirectory && !providers.gradleProperty("publishedDependencies").isPresent) {
    includeBuild(outcomeDir) {
        dependencySubstitution {
            substitute(module("org.mavai:outcome")).using(project(":"))
        }
    }
}
