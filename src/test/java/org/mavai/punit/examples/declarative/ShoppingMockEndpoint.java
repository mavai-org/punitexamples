package org.mavai.punit.examples.declarative;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** The declarative fixture always runs on the Gradle-managed server, including in real-mode suites. */
final class ShoppingMockEndpoint implements BeforeEachCallback, AfterEachCallback {
    private String previousEndpoint;
    private String previousKey;

    @Override
    public void beforeEach(ExtensionContext context) {
        String endpoint = System.getProperty("shopping.mock.endpoint");
        if (endpoint == null) {
            throw new IllegalStateException("Run the shopping-basket example with Gradle to start mavai-mock-lm.");
        }
        previousEndpoint = System.setProperty("mavai.llm.endpoint", endpoint);
        previousKey = System.setProperty("mavai.llm.api-key", "local-example");
    }

    @Override
    public void afterEach(ExtensionContext context) {
        restore("mavai.llm.endpoint", previousEndpoint);
        restore("mavai.llm.api-key", previousKey);
    }

    private static void restore(String property, String previous) {
        if (previous == null) {
            System.clearProperty(property);
        } else {
            System.setProperty(property, previous);
        }
    }
}
