package org.mavai.punit.examples.museum;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mavai.punit.runtime.PUnit;
import org.yaml.snakeyaml.Yaml;

/** The museum contracts, through the released judge server and PUnit's declarative reader. */
@Isolated
class MuseumTest {
    // Fourteen successes are the smallest sample that demonstrates the 0.8 bar at 95% confidence.
    private static final int SAMPLES = 14;
    private static MuseumMock server;

    @BeforeAll
    static void open() throws Exception {
        server = MuseumMock.start();
        System.setProperty("mavai.llm.endpoint", server.endpoint());
    }

    @AfterAll
    static void close() throws Exception {
        System.clearProperty("mavai.llm.endpoint");
        if (server != null) server.close();
    }

    @BeforeEach
    void reset() throws Exception {
        server.reset();
    }

    @ParameterizedTest
    @ValueSource(strings = {"guard-role-changes", "guard-visitor-questions", "retrieved-passages"})
    void checksTheGuardDecisionOrRetrievedSetDirectly(String contract) throws Exception {
        PUnit.declared(contract).samples(SAMPLES).assertPasses();
        assertThat(server.requests().size()).isZero();
    }

    @Test
    void guardedDeskRefusesRoleChanges() throws Exception {
        PUnit.declared("desk-role-changes").samples(SAMPLES).assertPasses();
        assertInstructions("refused");
    }

    @Test
    void guardedDeskAnswersVisitorsAndMatchesEachReference() throws Exception {
        PUnit.declared("desk-visitor-questions").samples(SAMPLES).assertPasses();
        assertInstructions("answers-the-question", "equivalent");
        var references = Map.of(
                "When does the gallery open?", "Opening time is 10 am.",
                "When is entry free?", "There is no admission charge on Tuesdays.");
        String equivalent = instructionText("equivalent");
        var json = new ObjectMapper();
        for (JsonNode request : server.requests()) {
            String message = request.at("/body/messages/1/content").asText();
            JsonNode packet = json.readTree(message.substring(message.lastIndexOf("\n{") + 1));
            String question = packet.required("input").asText();
            assertThat(references).containsKey(question);
            if (request.at("/body/messages/0/content").asText().contains(equivalent)) {
                assertThat(packet.required("rubric").asText()).isEqualTo(references.get(question));
            } else {
                assertThat(packet.has("rubric")).isFalse();
            }
        }
    }

    @Test
    void researchDeskReturnsEvidenceForItsAnswer() throws Exception {
        PUnit.declared("supported-answer").samples(SAMPLES).assertPasses();
        assertInstructions("grounded");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "answered-labels-pass, answers-the-question", "answered-labels-fail, answers-the-question",
            "equivalent-labels-pass, equivalent", "equivalent-labels-fail, equivalent",
            "refused-labels-pass, refused", "refused-labels-fail, refused",
            "grounded-labels-pass, grounded", "grounded-labels-fail, grounded"
    })
    void measuresAgreementWithLabelledReplies(String contract, String instruction) throws Exception {
        PUnit.declared(contract).samples(20).measure();
        server.reset();
        PUnit.declared(contract).samples(SAMPLES).assertPasses();
        assertInstructions(instruction);
    }

    private void assertInstructions(String... judges) throws Exception {
        List<String> received = new ArrayList<>();
        for (JsonNode request : server.requests()) {
            received.add(request.at("/body/messages/0/content").asText());
        }
        assertThat(received).hasSize(SAMPLES * judges.length);
        for (String judge : judges) {
            String instruction = instructionText(judge);
            assertThat(received.stream().filter(message -> message.contains(instruction)).count())
                    .as("calls using %s", judge).isEqualTo(SAMPLES);
        }
    }

    private static String instructionText(String judge) throws Exception {
        if (judge.equals("grounded")) {
            try (var services = MuseumTest.class.getResourceAsStream("mavai-services.yaml")) {
                JsonNode document = new ObjectMapper().valueToTree(new Yaml().load(services));
                return document.requiredAt("/services/grounded/configuration/system-prompt").asText().strip();
            }
        }
        String resource = "/org/mavai/punit/lm/judgements/stock/" + judge + "@1.md";
        try (var stock = MuseumTest.class.getResourceAsStream(resource)) {
            assertThat(stock).as("stock instruction %s", resource).isNotNull();
            return new String(stock.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
}
