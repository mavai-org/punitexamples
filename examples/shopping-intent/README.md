# Compare shopping-intent classifiers

Should “add the chickpeas from that recipe” change the basket or request a recipe? The classifier chooses one of three routes: basket update, recipe request or account status. The [service](services.yaml) defines the choices. The [held-out contract](resources/org/mavai/punit/examples/shopping/shopping-intent.yaml) keeps each expected label in the input’s `values`; the criterion checks that the service selected that label.

From the repository root, prepare the released dependencies once. Use Java 21 and Python 3.12 or newer. The Java consumer explores and measures both classifiers. Python starts the local mock and uses baseltest’s file comparator to join the resulting trials.

```sh
cargo install --locked --version '=0.2.0' mavai-mock-lm
python3 -m venv .shopping-venv
.shopping-venv/bin/python -m pip install 'baseltest[declarative]==0.31.0'
./gradlew -PpublishedDependencies shoppingIntent
```

Run offline with a fresh output directory. The included scenario comes from the mock’s 0.2.0 release.

```sh
.shopping-venv/bin/python examples/shopping-intent/rehearse.py shopping-results
.shopping-venv/bin/mavai compare shopping-results/comparison.json -o shopping-results/comparison.html
```

On the nine English, German and French development requests the incumbent scores 7/9 and the candidate 9/9. On the six separate held-out requests each scores 5/6. Only the incumbent routes `reward` correctly, and only the candidate routes `rice-add` correctly. The output includes the development results, both baselines, per-ticket evidence, the comparison manifest and report. The mock scripts these outcomes; a production accuracy estimate would require measurements from actual models.
