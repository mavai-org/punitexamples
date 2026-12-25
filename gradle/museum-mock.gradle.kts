import java.util.concurrent.TimeUnit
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

// Keep the server alive for a test task and close its stdin when the build ends.
abstract class ShoppingMockServer : BuildService<ShoppingMockServer.Parameters>, AutoCloseable {
    interface Parameters : BuildServiceParameters {
        val executable: RegularFileProperty
        val config: RegularFileProperty
    }

    private var process: Process? = null

    @Synchronized
    fun endpoint(): String {
        val child = ProcessBuilder(parameters.executable.get().asFile.absolutePath,
            "--config", parameters.config.get().asFile.absolutePath)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        process = child
        val address = child.inputReader().readLine()
        check(address != null && address.matches(Regex("http://127\\.0\\.0\\.1:[0-9]+"))) {
            "mavai-mock-lm failed to start on loopback"
        }
        return "$address/v1/chat/completions"
    }

    override fun close() {
        process?.let {
            it.outputStream.close()
            if (!it.waitFor(5, TimeUnit.SECONDS)) it.destroyForcibly()
        }
    }
}

tasks.withType<Test>().configureEach {
    if (name != "museumTest") {
        val config = layout.projectDirectory.file("src/test/resources/mock-models.yaml")
        val server = gradle.sharedServices.registerIfAbsent("shoppingMock-$name", ShoppingMockServer::class) {
            parameters.executable.set(binary)
            parameters.config.set(config)
        }
        usesService(server)
        val modeProperty = providers.systemProperty("punit.llm.mode").orNull
        if (modeProperty != null) systemProperty("punit.llm.mode", modeProperty)
        val mode = modeProperty ?: providers.environmentVariable("PUNIT_LLM_MODE").orElse("mock").get()
        dependsOn(prepareMuseumMock)
        inputs.file(config)
        inputs.file(binary)
        doFirst {
            val endpoint = server.get().endpoint()
            systemProperty("shopping.mock.endpoint", endpoint)
            if (!mode.equals("real", ignoreCase = true)) {
                environment("MAVAI_LLM_ENDPOINT", endpoint)
                environment("MAVAI_LLM_API_KEY", "local-example")
            }
        }
    }
}
