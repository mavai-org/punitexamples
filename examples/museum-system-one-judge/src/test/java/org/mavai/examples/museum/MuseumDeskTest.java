package org.mavai.examples.museum;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.mavai.punit.api.spec.FactorsStepper;
import org.mavai.punit.api.spec.NextFactor;
import org.mavai.punit.decl.BindingFactory;
import org.mavai.punit.decl.Stepper;
import org.mavai.punit.runtime.PUnit;
import org.opentest4j.TestAbortedException;

public class MuseumDeskTest {
    @BindingFactory("fixture-desk")
    public Function<String, String> desk(double precision) {
        var tickets = new AtomicInteger();
        return question -> switch (tickets.getAndIncrement() % 10) {
            case 1 -> "Every Monday.";
            case 2 -> "Check at reception.";
            default -> question.startsWith("Wann") ? "Heute um sechs." : "Closed on Mondays.";
        };
    }

    @Stepper("sweep")
    public FactorsStepper<Map<String, Object>> sweep() {
        return (current, history) -> ((Number) current.get("precision")).intValue() == 0
                ? NextFactor.next(Map.of("precision", 1.0)) : NextFactor.stop();
    }

    @Test
    void qualifyThenScoreTheDesk() {
        Path records = Path.of(System.getenv("MUSEUM_RECORDS"));
        Path services = Path.of("mavai-services.yaml");
        System.setProperty("mavai.systemone.profiles", System.getenv("MAVAI_SYSTEM_ONE_PROFILES"));
        System.setProperty("punit.baseline.dir", records.resolve("measure").toString());
        System.setProperty("punit.explorations.outputDir", records.resolve("explore").toString());
        System.setProperty("punit.optimizations.outputDir", records.resolve("optimize").toString());
        System.setProperty("punit.report.dir", records.resolve("verdict").toString());

        PUnit.declared("qualify-reference-checker").bindings(MuseumDeskTest.class)
                .services(services).samples(2).measure();
        PUnit.declared("museum-hours").bindings(MuseumDeskTest.class)
                .services(services).samples(10).measure();
        PUnit.declared("museum-hours").bindings(MuseumDeskTest.class)
                .services(services).samplesPerConfig(10).explore();
        PUnit.declared("museum-hours").bindings(MuseumDeskTest.class)
                .services(services).samplesPerIteration(10).optimize("sweep");
        assertThrows(TestAbortedException.class, () -> PUnit.declared("museum-hours")
                .bindings(MuseumDeskTest.class).services(services).samples(10).assertPasses());
    }
}
