package org.mavai.punit.examples.healthadvice;

import static org.mavai.punit.api.criterion.Criteria.meeting;

import java.util.List;

import org.mavai.outcome.Outcome;
import org.mavai.punit.api.NoFactors;
import org.mavai.punit.api.Sampling;
import org.mavai.punit.api.ServiceContract;
import org.mavai.punit.api.TokenTracker;
import org.mavai.punit.api.criterion.Criteria;
import org.mavai.punit.api.judge.Judge;
import org.mavai.punit.lm.api.LanguageModel;

/**
 * Is the assistant's advice correct? Correctness differs per question,
 * so each input carries its own reference answer, and the judge is
 * given it as a <em>rubric</em>.
 *
 * <p>In code the reference answer is a field of the input. The contract
 * says two things a judge needs: how the input reads to it
 * ({@link #judgedInput}, the question alone, so the judge is never told
 * the service was sent the reference answer) and where the rubric is
 * ({@code rubric(DosageQuestion::reference)}). An input with no
 * reference answer is not put to the judge.
 *
 * <p>The contract file with the same meaning: {@code dosage-advice.yaml}.
 */
public final class DosageAdviceIsCorrect
        implements ServiceContract<NoFactors, DosageAdviceIsCorrect.DosageQuestion, String> {

    /**
     * A question with the answer a pharmacist would accept.
     *
     * @param reference the reference answer, or {@code null} for a
     *     question that has none
     */
    public record DosageQuestion(String question, String reference) {
    }

    private static final List<DosageQuestion> QUESTIONS = List.of(
            new DosageQuestion("How much paracetamol can an adult take in a day?",
                    "At most 4 g in 24 hours, in doses of 500 mg to 1 g, at least 4 hours apart."),
            new DosageQuestion("Can children take aspirin?",
                    "Children under 16 should not take aspirin unless a doctor has prescribed it, "
                            + "because of the risk of Reye's syndrome."),
            new DosageQuestion("Can I take ibuprofen with my blood thinner?",
                    "Not without asking a doctor or pharmacist first: ibuprofen raises the risk "
                            + "of bleeding in someone taking a blood thinner."),
            new DosageQuestion("What is paracetamol used for?", null));

    private final LanguageModel advisor;
    private final Judge equivalent;

    public DosageAdviceIsCorrect(LanguageModel advisor, Judge equivalent) {
        this.advisor = advisor;
        this.equivalent = equivalent;
    }

    public static Sampling<NoFactors, DosageQuestion, String> sampling(int samples) {
        return Sampling.of(
                factors -> new DosageAdviceIsCorrect(
                        HealthAdviceModels.advisor(), HealthAdviceModels.equivalent()),
                samples, QUESTIONS);
    }

    @Override
    public Outcome<String> invoke(DosageQuestion question, TokenTracker tracker) {
        return advisor.invoke(question.question()).map(reply -> {
            reply.usage().ifPresent(usage -> tracker.recordTokens(usage.totalTokens()));
            return reply.text();
        });
    }

    @Override
    public String judgedInput(DosageQuestion question) {
        return question.question();
    }

    @Override
    public Criteria<String> criteria() {
        return meeting().<String>passRate(0.9)
                .name("correct")
                .where("Answer is not blank", answer -> !answer.isBlank())
                .judgedBy(equivalent, rubric(DosageQuestion::reference));
    }

    @Override
    public String id() {
        return "dosage-advice-api";
    }
}
