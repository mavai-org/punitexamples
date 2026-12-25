package org.mavai.punit.examples.lm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mavai.punit.examples.app.shopping.ShoppingActionValidator;
import org.mavai.punit.examples.servicecontracts.ShoppingBasketServiceContract;

class ShoppingBasketMockTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void temperatureBandsAndFailuresReachTheBasketValidator() throws Exception {
        assumeTrue(LanguageModelMode.isMock());
        var failures = new HashSet<String>();
        int previous = checkBand(0.0, 0.99, failures);
        for (double[] band : new double[][] {{0.3, 0.95}, {0.5, 0.90}, {1.0, 0.70}}) {
            int valid = checkBand(band[0], band[1], failures);
            assertThat(valid).isLessThan(previous);
            previous = valid;
        }
        assertThat(failures).containsExactlyInAnyOrder(
                "malformed JSON", "unexpected schema", "missing name", "invalid action");
    }

    private int checkBand(double temperature, double expected, Set<String> failures) throws Exception {
        var model = LanguageModelMode.resolve("gpt-4o-mini", temperature,
                ShoppingBasketServiceContract.DEFAULT_SYSTEM_PROMPT);
        assertThat(model.configurationCovariates()).containsEntry("model", "mock/shopping-basket");
        int valid = 0;
        int samples = 400;
        for (int i = 0; i < samples; i++) {
            var reply = model.invoke("Add 2 apples").getOrThrow();
            var usage = reply.usage().orElseThrow();
            assertThat(usage.inputTokens()).isPositive();
            assertThat(usage.outputTokens()).isPositive();
            if (ShoppingActionValidator.parse(reply.text()).isOk()) {
                valid++;
            } else {
                failures.add(classify(reply.text()));
            }
        }
        double observed = (double) valid / samples;
        System.out.printf("temperature %.1f: %d/%d valid%n", temperature, valid, samples);
        assertThat(observed).as("valid translations at %s", temperature)
                .isCloseTo(expected, offset(0.045));
        return valid;
    }

    private String classify(String text) throws Exception {
        try {
            var root = JSON.readTree(text);
            if (root.has("operations")) return "unexpected schema";
            var action = root.required("actions").required(0);
            if (!action.has("name")) return "missing name";
            assertThat(action.required("name").asText()).isEqualTo("purchase");
            return "invalid action";
        } catch (JsonProcessingException e) {
            return "malformed JSON";
        }
    }
}
