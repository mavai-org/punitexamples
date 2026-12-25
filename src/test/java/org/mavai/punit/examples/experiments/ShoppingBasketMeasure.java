package org.mavai.punit.examples.experiments;

import static org.mavai.punit.examples.servicecontracts.ShoppingBasketSampleSizes.MEASURE_EXPERIMENT_SAMPLE_SIZE;

import org.mavai.punit.api.Experiment;
import org.mavai.punit.examples.lm.LanguageModelMode;
import org.mavai.punit.examples.servicecontracts.ShoppingBasketServiceContract;
import org.mavai.punit.examples.servicecontracts.ShoppingBasketServiceContract.LlmTuning;
import org.mavai.punit.runtime.PUnit;

/**
 * MEASURE experiment establishing a baseline for
 * {@link ShoppingBasketServiceContract}. Runs samples through the LLM and
 * records the observed pass rate plus latency percentiles as a
 * baseline file under {@code punit.baseline.dir}. Probabilistic
 * tests with the same service contract and factors then test against the
 * recorded numbers.
 *
 * <h2>Setup</h2>
 *
 * <p>This experiment makes real LLM calls in real mode. Set
 * {@code PUNIT_LLM_MODE=real} and {@code OPENAI_API_KEY}. The same
 * input list and {@link LlmTuning} value used here must drive any
 * paired probabilistic test — the pairing-integrity check rejects
 * mismatched inputs or factors at test time.
 *
 * <h2>Running</h2>
 *
 * <pre>{@code
 * ./gradlew experiment -Prun=ShoppingBasketMeasure.measureBaseline \
 *     -Dpunit.baseline.dir="$PWD/build/punit/baselines"
 * }</pre>
 */
// mavai-ref: JVI-0XBH3JA — do not remove (resolves in mavai-orchestrator)
public class ShoppingBasketMeasure {

    @Experiment
    void measureBaseline() {
        PUnit.measuring(ShoppingBasketServiceContract.sampling(MEASURE_EXPERIMENT_SAMPLE_SIZE), LlmTuning.DEFAULT)
                .experimentId("baseline-v1")
                .expiresInDays(30)
                .run();
    }

    /** Reproduce the long-lived reference used by the offline confidence-first example. */
    @Experiment
    void measureMockReference() {
        org.junit.jupiter.api.Assumptions.assumeTrue(LanguageModelMode.isMock(), "Offline reference only");
        PUnit.measuring(ShoppingBasketServiceContract.sampling(1000), LlmTuning.DEFAULT)
                .experimentId("reference-mock")
                .expiresInDays(0)
                .run();
    }
}
