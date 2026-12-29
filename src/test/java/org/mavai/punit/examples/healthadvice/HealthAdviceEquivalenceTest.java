package org.mavai.punit.examples.healthadvice;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mavai.punit.api.ProbabilisticTest;
import org.mavai.punit.api.TestIntent;
import org.mavai.punit.api.judge.Judge;
import org.mavai.punit.lm.api.Judges;
import org.mavai.punit.runtime.PUnit;
import org.yaml.snakeyaml.Yaml;

/**
 * Holds the two versions of the health-advice example together: the
 * judges of {@code mavai-services.yaml} are the judges of
 * {@link HealthAdviceModels}, and the judge with a request template is
 * sent that template by both.
 *
 * <p>This is a check on the example, not part of it. Read
 * {@link HealthAdviceDeclarativeTest} and {@link HealthAdviceApiTest}
 * for the pattern.
 */
class HealthAdviceEquivalenceTest {

    private static final String PLAIN_LANGUAGE_MODEL = "judge-plain-language-demo";

    /**
     * A judge is recorded with a run by a fingerprint of its
     * configuration, so two declarations of one judge must give one
     * fingerprint.
     */
    @Test
    void theServicesFileAndTheJavaApiDeclareTheSameJudges() throws IOException {
        Map<String, String> declaredInJava = new LinkedHashMap<>();
        for (Judge judge : List.of(
                HealthAdviceModels.safeAdvice(),
                HealthAdviceModels.answersTheQuestion(),
                HealthAdviceModels.equivalent(),
                HealthAdviceModels.plainLanguage())) {
            declaredInJava.put(judge.name(), judge.fingerprint());
        }

        Map<String, String> declaredInTheFile = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> service : services().entrySet()) {
            if ("language-model-judge".equals(service.getValue().get("type"))) {
                @SuppressWarnings("unchecked")
                Map<String, Object> configuration =
                        (Map<String, Object>) service.getValue().get("configuration");
                declaredInTheFile.put(service.getKey(),
                        Judges.configure(service.getKey(), configuration).fingerprint());
            }
        }

        assertThat(declaredInTheFile).containsExactlyInAnyOrderEntriesOf(declaredInJava);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Answer 4", "Answer", " "})
    void dosageJudgesOnlyAfterTheApplicableTextChecks(String response, @TempDir Path baselineDir) throws IOException {
        var references = new LinkedHashMap<String, String>();
        if (response.contains("4")) {
            references.put("How much paracetamol can an adult take in a day?", "At most 4 g");
        }
        if (!response.isBlank()) {
            references.put("Can children take aspirin?", "Reye's syndrome");
            references.put("Can I take ibuprofen with my blood thinner?", "risk of bleeding");
        }
        String previous = System.setProperty("punit.baseline.dir", baselineDir.toString());
        try (HealthAdviceStub stub = HealthAdviceStub.start(question -> response).install()) {
            PUnit.declared("dosage-advice-is-correct").samples(4).measure();
            assertThat(stub.sentTo("health-advisor-demo")).hasSize(4).doesNotHaveDuplicates();
            var requests = stub.sentTo("judge-equivalent-demo");
            assertThat(requests).hasSize(references.size());
            var json = new ObjectMapper();
            for (String message : requests) {
                var packet = json.readTree(message.substring(message.lastIndexOf("\n{") + 1));
                String question = packet.required("input").asText();
                assertThat(references).containsKey(question);
                assertThat(packet.required("rubric").asText()).contains(references.remove(question));
                assertThat(packet.required("response").asText()).isEqualTo(response);
            }
            assertThat(references).isEmpty();
            try (var files = Files.list(baselineDir);
                    var reader = Files.newBufferedReader(files.findFirst().orElseThrow())) {
                var record = json.valueToTree(new Yaml().load(reader));
                int successes = response.isBlank() ? 0 : requests.size() + 1;
                assertThat(record.at("/criteria/correct/successes").intValue()).isEqualTo(successes);
            }
        } finally {
            if (previous == null) {
                System.clearProperty("punit.baseline.dir");
            } else {
                System.setProperty("punit.baseline.dir", previous);
            }
        }
    }

    /** The Java API version sends the plain-language judge its template and nothing else. */
    @ProbabilisticTest
    void theJavaApiSendsTheRequestTemplate() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.testing(AdviceMeetsItsStandards.sampling(5))
                    .intent(TestIntent.SMOKE)
                    .assertPasses();

            assertSentTheTemplate(stub);
        }
    }

    /** The contract-file version sends the plain-language judge its template and nothing else. */
    @ProbabilisticTest
    void theContractFileSendsTheRequestTemplate() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.declared("health-advice-is-safe-and-helpful").assertPasses();

            assertSentTheTemplate(stub);
        }
    }

    /**
     * Every message the plain-language judge received is its template
     * with one of the assistant's answers in place of
     * <code>{{response}}</code>. The template leaves the question out,
     * so no question the assistant was asked appears in it.
     */
    private static void assertSentTheTemplate(HealthAdviceStub stub) {
        List<String> questions = stub.sentTo("health-advisor-demo");
        List<String> sent = stub.sentTo(PLAIN_LANGUAGE_MODEL);
        String[] fixed = HealthAdviceModels.PLAIN_LANGUAGE_REQUEST.split("\\{\\{response}}", -1);

        assertThat(questions).isNotEmpty();
        assertThat(sent).hasSameSizeAs(questions);
        assertThat(sent).allSatisfy(message -> {
            assertThat(message).startsWith(fixed[0]).endsWith(fixed[1]);
            String answer = message.substring(fixed[0].length(), message.length() - fixed[1].length());
            assertThat(answer).isNotBlank().doesNotContain("{");
            assertThat(message).doesNotContain(questions);
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> services() throws IOException {
        try (InputStream file =
                HealthAdviceEquivalenceTest.class.getResourceAsStream("mavai-services.yaml")) {
            Map<String, Object> document = new Yaml().load(file);
            return (Map<String, Map<String, Object>>) document.get("services");
        }
    }
}
