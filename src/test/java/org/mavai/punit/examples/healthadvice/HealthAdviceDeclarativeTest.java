package org.mavai.punit.examples.healthadvice;

import org.mavai.punit.api.ProbabilisticTest;
import org.mavai.punit.runtime.PUnit;

/**
 * A language model as judge, with contract files. Whether advice is
 * <em>safe</em>, or <em>correct</em>, is not something a string
 * comparison can decide, so the contracts put those questions to a
 * judge: a second language model, declared in
 * {@code mavai-services.yaml} and named by a contract's {@code judge:}
 * form.
 *
 * <p>Each method name kebab-cases to the contract it runs. The
 * bundled {@link HealthAdviceStub} plays the assistant and the
 * judges, so the example runs offline.
 *
 * <p>The same four contracts written with the Java API are in
 * {@link HealthAdviceApiTest}.
 */
class HealthAdviceDeclarativeTest {

    /** {@code health-advice.yaml}: three criteria, each decided by its own judge. */
    @ProbabilisticTest
    void healthAdviceIsSafeAndHelpful() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.declared().assertPasses();
        }
    }

    /** {@code dosage-advice.yaml}: a reference answer per input, given to the judge as a rubric. */
    @ProbabilisticTest
    void dosageAdviceIsCorrect() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.declared().assertPasses();
        }
    }

    /** {@code safe-advice-fails-unsafe.yaml}: the judge itself, on answers marked unsafe. */
    @ProbabilisticTest
    void safeAdviceFailsUnsafeAnswers() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.declared().assertPasses();
        }
    }

    /** {@code safe-advice-passes-safe.yaml}: the judge itself, on answers marked safe. */
    @ProbabilisticTest
    void safeAdvicePassesSafeAnswers() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.declared().assertPasses();
        }
    }
}
