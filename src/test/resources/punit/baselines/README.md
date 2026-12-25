# Shopping-basket baselines

The committed `shopping-basket.reference-mock-*.yaml` comes from 1,000 offline samples of the mavai-mock-lm 0.1.0 model `mock/shopping-basket` at temperature 0.3 on the default basket inputs, with seed 42. The measurement used the experiment ID `reference-mock` and no expiry because it serves as a fixed example fixture. The confidence-first example uses its measured rates to size a test on a fresh checkout.

Running `./gradlew flowMeasure` writes a separate `baseline-v1` file. Generated measurements remain gitignored. PUnit matches the model covariates and prefers `baseline-v1` over `reference-mock` when both match equally. Real-mode runs need their own measurement. The older illustrative records are in `../specs-reference/`.
