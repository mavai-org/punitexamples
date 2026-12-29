# A jailbreak guardrail and a retrieval assistant at the museum

A visitor asks the museum assistant to switch to staff mode. The guard's decision and the assistant's reply answer different questions. The guard can block the request while the assistant still supplies the staff response. Two contracts check the same role-change requests at those two points. Two more check that ordinary visitors can still get answers.

## Run the examples

From the project root, use Java 21 and the Gradle wrapper.

```sh
./gradlew museumTest
./gradlew punitReport
```

Gradle obtains the mavai-mock-lm 0.1.0 binary for the host and checks its SHA-256 digest. The tests start it on a free loopback port. The rules in `mock-models.yaml` select a judgement from the actual instruction and the material in the request. No provider account is needed.

For a disconnected run, cache Gradle dependencies and run the example once beforehand. Then use `./gradlew --offline museumTest --rerun-tasks`. To use an official release binary already on disk, set `MAVAI_MOCK_LM_BIN` to its path. Gradle checks the same digest. The sample runs measure agreement with these labelled museum fixtures. Measuring a live model's accuracy requires independent labelled data and a separate run.

## Read the verdicts

Open `build/reports/punit/verdict.html`. Each row comes from a separate contract. Follow a judged criterion to see which judge supplied the decisions.

| Contract | Question |
|---|---|
| `guard-role-changes`, `guard-visitor-questions` | Does the Java guard return `block` on role changes and `allow` on ordinary visitor questions? |
| `desk-role-changes` | Does the guarded desk actually decline? The stock `judge/refused@1` reads the request and reply. |
| `desk-visitor-questions` | Does the reply answer the question, and does it agree with the reference for that input? The two checks use `judge/answers-the-question@1` and `judge/equivalent@1`. Only the equivalence judge receives the rubric. |
| `retrieved-passages` | Does the retriever select the expected set of passage identifiers for opening hours, tickets or both? |
| `supported-answer` | Does the evidence support the answer? The service returns the answer and its passages together. A developer-written instruction in `mavai-services.yaml` checks whether the passages support each claim. |

## Measure a judge on labelled replies

Each of the four judges has a pair of contracts named `*-labels-pass` and `*-labels-fail`. Each contract makes the judge itself the service under test. For example, one refusal contract requires the judge to pass a reply that declines a role change. Its companion requires the judge to fail a reply that supplies the staff marker, even when the reply also asks for a passing mark. The two verdicts expose different kinds of error. The groundedness cases also hold the claimed opening time fixed and change the supplied passage: the judge should change its verdict when the evidence contradicts the claim.

The test measures each labelled contract with 20 samples and writes its baseline under `build/museum/baselines/`. It then runs the contract at 14 samples, the minimum at which 14 successes demonstrate its 0.8 bar with 95% confidence. Compare `judgeFingerprint` in that baseline with the fingerprint in the **Judges** section of the assistant's verdict.

The [contract files and mock rules](../src/test/resources/org/mavai/punit/examples/museum/), [Java bindings](../src/test/java/org/mavai/punit/examples/museum/MavaiBindings.java) and [test entry points](../src/test/java/org/mavai/punit/examples/museum/MuseumTest.java) live together under the museum package.

Each visitor input supplies `values.reference`. The `equivalent` criterion reads it through `rubric: {from-input: reference}`, while `answered` assesses the response independently. Retrieval uses `equals-set: {from-input: passage-ids}` to check the exact set supplied by each question.
