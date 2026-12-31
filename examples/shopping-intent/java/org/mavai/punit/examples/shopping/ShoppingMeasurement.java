package org.mavai.punit.examples.shopping;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import org.mavai.outcome.Outcome;
import org.mavai.punit.api.criterion.CriterionSampleOutcome;
import org.mavai.punit.api.spec.ModelExchange;
import org.mavai.punit.examples.shopping.development.Development;
import org.mavai.punit.runtime.PUnit;

/** Invokes the normal declarative measure entry point against the supplied local services. */
public final class ShoppingMeasurement {
    private ShoppingMeasurement() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.out.println("Usage: shoppingIntent --args='<explore|measure> <services.yaml> <output>'");
            return;
        }
        if (args.length != 3) {
            throw new IllegalArgumentException("Expected mode, services file and output directory");
        }
        if (args[0].equals("explore")) {
            System.setProperty("punit.explorations.outputDir", args[2]);
            Development.explore(Path.of(args[1]));
            return;
        }
        if (!args[0].equals("measure")) {
            throw new IllegalArgumentException("Unknown mode: " + args[0]);
        }
        System.setProperty("punit.baseline.dir", args[2]);
        var exchanges = new ArrayList<ModelExchange>();
        var observed = PUnit.declared("shopping-intent").services(Path.of(args[1]))
                .samples(6).measureSamples(exchanges::add);
        if (exchanges.size() != observed.total()) {
            throw new IllegalStateException("Incomplete exchange observations");
        }
        var mapper = new ObjectMapper();
        var rows = mapper.createArrayNode();
        for (var trial : observed.trials()) {
            var exchange = exchanges.get(rows.size());
            var row = rows.addObject();
            row.put("inputIndex", trial.inputIndex());
            row.put("elapsedMs", trial.duration().toMillis());
            row.put("attempts", exchange.attempts());
            row.set("usage", mapper.valueToTree(exchange.usage()));
            row.putNull("costMicrousd");
            var outcome = row.putObject("outcome");
            var value = trial.outcome().result();
            if (value instanceof Outcome.Fail<?> failure) {
                outcome.put("passed", false);
                outcome.put("status", "delivery-failed");
                outcome.put("cause", failure.failure().id().name());
            } else {
                var criterion = trial.outcome().criterionSampleResults().stream()
                        .filter(c -> c.criterionId().equals("routes-correctly")).findFirst().orElseThrow();
                outcome.put("passed", criterion.outcome() == CriterionSampleOutcome.PASS);
                outcome.put("status", mapper.readTree((String) value.getOrThrow())
                        .required("answers").required("intent").required("status").textValue());
            }
        }
        mapper.writeValue(Path.of(args[2], "trials.json").toFile(), rows);
    }
}
