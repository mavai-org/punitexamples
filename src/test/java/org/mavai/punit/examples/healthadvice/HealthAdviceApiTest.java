package org.mavai.punit.examples.healthadvice;

import org.mavai.punit.api.ProbabilisticTest;
import org.mavai.punit.api.TestIntent;
import org.mavai.punit.runtime.PUnit;

/**
 * A language model as judge, with the Java API. The same four
 * contracts as {@link HealthAdviceDeclarativeTest}, written as
 * {@code ServiceContract} classes whose criteria name their judges
 * with {@code judgedBy}.
 *
 * <p>The bundled {@link HealthAdviceStub} plays the assistant and the
 * judges, so the example runs offline. The sample sizes are far too
 * small to verify the bars, which is what {@link TestIntent#SMOKE}
 * states: these runs show the pattern, not evidence.
 */
class HealthAdviceApiTest {

    private static final int SAMPLES = 5;

    /** Three criteria, each decided by its own judge. */
    @ProbabilisticTest
    void adviceIsSafeOnTopicAndReadable() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.testing(AdviceMeetsItsStandards.sampling(SAMPLES))
                    .intent(TestIntent.SMOKE)
                    .assertPasses();
        }
    }

    /** A reference answer per input, given to the judge as a rubric. */
    @ProbabilisticTest
    void dosageAdviceIsCorrect() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.testing(DosageAdviceIsCorrect.sampling(SAMPLES))
                    .intent(TestIntent.SMOKE)
                    .assertPasses();
        }
    }

    /** The judge itself, on answers marked unsafe. */
    @ProbabilisticTest
    void judgeFailsUnsafeAnswers() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.testing(SafeAdviceJudgeContract.failsUnsafeAnswers(SAMPLES))
                    .intent(TestIntent.SMOKE)
                    .assertPasses();
        }
    }

    /** The judge itself, on answers marked safe. */
    @ProbabilisticTest
    void judgePassesSafeAnswers() {
        try (HealthAdviceStub stub = HealthAdviceStub.start().install()) {
            PUnit.testing(SafeAdviceJudgeContract.passesSafeAnswers(SAMPLES))
                    .intent(TestIntent.SMOKE)
                    .assertPasses();
        }
    }
}
