package org.mavai.punit.examples.museum;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Owns a single loopback server and reads its record of judge calls. */
final class MuseumMock implements AutoCloseable {
    private final Process process;
    private final URI address;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();

    private MuseumMock(Process process, URI address) {
        this.process = process;
        this.address = address;
    }

    static MuseumMock start() throws Exception {
        String executable = System.getProperty("museum.mock.binary");
        Path config = Path.of(MuseumMock.class.getResource("/mock-models.yaml").toURI());
        Process process = new ProcessBuilder(executable, "--config", config.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            String line = CompletableFuture.supplyAsync(() -> {
                try {
                    return process.inputReader().readLine();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).get(20, TimeUnit.SECONDS);
            if (line == null || !line.matches("http://127\\.0\\.0\\.1:[0-9]+")) {
                throw new IOException("Unexpected mock server address: " + line);
            }
            return new MuseumMock(process, URI.create(line));
        } catch (Exception e) {
            process.destroyForcibly();
            throw e;
        }
    }

    String endpoint() {
        return address.resolve("/v1/chat/completions").toString();
    }

    JsonNode requests() throws Exception {
        return json.readTree(send("/__mock/requests?model=mock%2Fmuseum-judge", "GET"));
    }

    void reset() throws Exception {
        send("/__mock/reset", "POST");
    }

    private String send(String path, String method) throws Exception {
        var request = HttpRequest.newBuilder(address.resolve(path)).timeout(Duration.ofSeconds(5))
                .method(method, HttpRequest.BodyPublishers.noBody()).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException(method + " " + path + " returned " + response.statusCode());
        }
        return response.body();
    }

    @Override
    public void close() throws InterruptedException {
        try {
            process.destroy();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
            }
        } finally {
            http.close();
        }
    }
}
