import java.net.URI
import java.security.MessageDigest
import java.util.Locale

// Resolve the released server before tests start. The test JVM only talks to loopback.
val version = "0.1.0"
val checksums = file("gradle/mavai-mock-lm-$version.sha256")
val osName = System.getProperty("os.name").lowercase(Locale.ROOT)
val arch = when (val name = System.getProperty("os.arch")) {
    "arm64" -> "aarch64"
    "amd64" -> "x86_64"
    else -> name
}
val target = when {
    osName.contains("mac") -> "$arch-apple-darwin"
    osName.contains("windows") -> "$arch-pc-windows-msvc.exe"
    else -> "$arch-unknown-$osName-gnu"
}
val asset = "mavai-mock-lm-$target"
val binary = layout.buildDirectory.file("mavai-mock-lm/$version/$asset")
val override = providers.environmentVariable("MAVAI_MOCK_LM_BIN")
val offline = gradle.startParameter.isOffline

val prepareMuseumMock = tasks.register("prepareMuseumMock") {
    inputs.file(checksums)
    inputs.files(override.map { listOf(file(it)) }.orElse(emptyList()))
    outputs.file(binary)
    doLast {
        val expected = checksums.readLines().map { it.split(Regex("\\s+")) }
            .firstOrNull { it.last() == asset }?.first()
            ?: throw GradleException("No mavai-mock-lm $version release for $target")
        fun verified(f: File) = f.isFile && MessageDigest.getInstance("SHA-256")
            .digest(f.readBytes()).joinToString("") { "%02x".format(it) } == expected

        val dest = binary.get().asFile
        dest.parentFile.mkdirs()
        val local = override.orNull?.let { file(it) }
        if (local != null) {
            check(verified(local)) { "MAVAI_MOCK_LM_BIN must name the official $asset release $version" }
            if (local.canonicalFile != dest.canonicalFile) local.copyTo(dest, overwrite = true)
        } else if (!verified(dest)) {
            check(!offline) { "Set MAVAI_MOCK_LM_BIN or run prepareMuseumMock once before using --offline" }
            val url = URI("https://github.com/mavai-org/mavai-mock-lm/releases/download/v$version/$asset")
            val temp = File.createTempFile("download-", ".tmp", dest.parentFile)
            try {
                url.toURL().openStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(verified(temp)) { "Checksum mismatch for $asset $version" }
                temp.copyTo(dest, overwrite = true)
            } finally {
                temp.delete()
            }
        }
        check(dest.setExecutable(true) || dest.canExecute()) { "Cannot execute $dest" }
    }
}

val museumPackage = "org.mavai.punit.examples.museum.*"
val testClasses = extensions.getByType<JavaPluginExtension>().sourceSets.getByName("test")
val museumTest = tasks.register<Test>("museumTest") {
    description = "Runs the museum guardrail, retrieval and judge calibration examples on loopback"
    group = "verification"
    dependsOn(prepareMuseumMock)
    inputs.file(binary)
    testClassesDirs = testClasses.output.classesDirs
    classpath = testClasses.runtimeClasspath
    useJUnitPlatform()
    filter.includeTestsMatching(museumPackage)
    systemProperty("museum.mock.binary", binary.get().asFile.absolutePath)
    systemProperty("mavai.llm.api-key", "local-example")
    systemProperty("punit.baseline.dir", layout.buildDirectory.dir("museum/baselines").get().asFile)
    systemProperty("punit.report.dir", layout.buildDirectory.dir("reports/punit/xml").get().asFile)
    shouldRunAfter(tasks.named("test"))
}
tasks.named<Test>("test") { filter.excludeTestsMatching(museumPackage) }
tasks.named("check") { dependsOn(museumTest) }
tasks.named("punitReport") { mustRunAfter(museumTest) }
