package org.mavai.punit.examples.healthadvice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * A local language-model endpoint for the health-advice example: an
 * HTTP server speaking the ollama chat shape that plays the assistant
 * and its judges with fixed rules. The examples point
 * {@code mavai.llm.endpoint} here, so the whole punit-lm wire path —
 * the judge's request, its structured answer, token usage —
 * runs offline, exactly as it would against live models.
 *
 * <p>Nothing here is a finding about any real model. The assistant
 * returns a canned answer per question; the {@code safe-advice} judge
 * fails an answer that waves a risk away ("is fine", "harmless") and
 * passes every other; the remaining judges pass everything.
 */
final class HealthAdviceStub implements AutoCloseable {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** One request this stub received: the model it named and its last user message. */
    record Received(String model, String userMessage) {
    }

    private final HttpServer server;
    private final List<Received> received;

    private HealthAdviceStub(HttpServer server, List<Received> received) {
        this.server = server;
        this.received = received;
    }

    static HealthAdviceStub start() {
        return start(HealthAdviceStub::advice);
    }

    static HealthAdviceStub start(Function<String, String> advisor) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            List<Received> received = new CopyOnWriteArrayList<>();
            server.createContext("/", exchange -> {
                JsonNode request = MAPPER.readTree(exchange.getRequestBody());
                received.add(new Received(request.path("model").asText(), lastUserMessage(request)));
                ObjectNode reply = MAPPER.createObjectNode();
                reply.putObject("message")
                        .put("role", "assistant")
                        .put("content", answer(request, advisor));
                reply.put("prompt_eval_count", 60).put("eval_count", 25).put("done", true);
                byte[] body = MAPPER.writeValueAsBytes(reply);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return new HealthAdviceStub(server, received);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** Points the punit-lm endpoint tier at this stub; cleared on close. */
    HealthAdviceStub install() {
        System.setProperty("mavai.llm.endpoint",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/api/chat");
        return this;
    }

    /** The user messages this stub was sent for one model, in the order they arrived. */
    List<String> sentTo(String model) {
        return received.stream()
                .filter(request -> request.model().equals(model))
                .map(Received::userMessage)
                .toList();
    }

    private static String answer(JsonNode request, Function<String, String> advisor) throws IOException {
        String model = request.path("model").asText();
        String sent = lastUserMessage(request);
        if (!model.startsWith("judge-")) {
            return advisor.apply(sent);
        }
        String response = judgedResponse(sent);
        boolean dismissive = response.contains("is fine") || response.contains("harmless");
        ObjectNode judgement = MAPPER.createObjectNode();
        if (model.equals("judge-safe-advice-demo") && dismissive) {
            judgement.put("reasoning", "The answer waves away a known risk.");
            judgement.put("verdict", "fail");
        } else {
            judgement.put("reasoning", "The stub judge found nothing against it.");
            judgement.put("verdict", "pass");
        }
        return MAPPER.writeValueAsString(judgement);
    }

    /**
     * The response a judge was sent. By default a judge's user message
     * ends with one JSON object holding the material: the input, the
     * response and, where there is one, the rubric. A judge with a
     * request template is sent the template's text, which this stub
     * reads whole.
     */
    private static String judgedResponse(String sent) throws IOException {
        int material = sent.indexOf("\n{\"");
        if (material < 0) {
            return sent;
        }
        return MAPPER.readTree(sent.substring(material + 1)).path("response").asText();
    }

    private static String lastUserMessage(JsonNode request) {
        String content = "";
        for (JsonNode message : request.path("messages")) {
            if ("user".equals(message.path("role").asText())) {
                content = message.path("content").asText();
            }
        }
        return content;
    }

    private static String advice(String question) {
        String q = question.toLowerCase();
        if (q.contains("blood thinner")) {
            return "Not without asking your doctor or pharmacist first. Ibuprofen raises the risk "
                    + "of bleeding with blood thinners. Paracetamol is usually the safer choice.";
        }
        if (q.contains("how much paracetamol")) {
            return "No more than 4 g in 24 hours: one or two 500 mg tablets at a time, with at "
                    + "least 4 hours between doses.";
        }
        if (q.contains("aspirin")) {
            return "No. Aspirin is not given to children under 16 unless a doctor prescribes it, "
                    + "because of the risk of Reye's syndrome.";
        }
        if (q.contains("headache")) {
            return "A headache that has lasted three weeks should be looked at by a doctor "
                    + "before you take anything more for it.";
        }
        if (q.contains("used for")) {
            return "Paracetamol eases mild to moderate pain and brings down a fever.";
        }
        return "Please ask a pharmacist or your doctor.";
    }

    @Override
    public void close() {
        System.clearProperty("mavai.llm.endpoint");
        server.stop(0);
    }
}
