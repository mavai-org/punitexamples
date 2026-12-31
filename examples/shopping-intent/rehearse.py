"""Explore on nine development requests and compare two revisions on six held-out tickets."""

import argparse
import hashlib
import json
import os
import shlex
import subprocess
from pathlib import Path

from baseltest.decision import compare_measurements, validate
from ruamel.yaml import YAML

HERE = Path(__file__).resolve().parent
TICKETS = ["rice-add", "reward", "leeks", "leftovers", "rice-remove", "membership"]
YAML_READER = YAML(typ="safe")


def save(path, value):
    path.write_text(
        json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )


def run_native(mode, services, destination, env):
    args = [mode, services, destination]
    subprocess.run(
        [
            "./gradlew",
            "-PpublishedDependencies",
            "--offline",
            "--quiet",
            "shoppingIntent",
            "--args",
            shlex.join(map(str, args)),
        ],
        cwd=HERE.parents[1],
        env=env,
        check=True,
    )


def compare(output, env):
    # Freeze the assessment and both revisions before measuring the held-out requests.
    plan = json.loads((HERE / "comparison-plan.json").read_bytes())
    contract = YAML_READER.load(
        HERE / "resources/org/mavai/punit/examples/shopping/shopping-intent.yaml"
    )
    cohort = sorted(
        [ticket, entry["input"], entry["values"]["expected-intent"]]
        for ticket, entry in zip(TICKETS, contract["inputs"], strict=True)
    )
    assert (
        hashlib.sha256(json.dumps(cohort, ensure_ascii=False).encode()).hexdigest()
        == plan["design"]["corpusRevision"]
    )
    development = output / "development"
    development.mkdir()
    run_native("explore", HERE / "services.yaml", development, env)
    observations = [YAML_READER.load(path) for path in development.rglob("*.yaml")]
    scores = {
        row["factors"]["model"]: row["statistics"]["successes"] for row in observations
    }
    assert scores == {plan["incumbent"]["model"]: 7, plan["candidate"]["model"]: 9}
    print("Development successes out of nine:", scores)

    paths = {}
    for side in ("incumbent", "candidate"):
        model = plan[side]["model"]
        services = YAML_READER.load(HERE / "services.yaml")
        router = services["services"]["shopping-router"]
        del router["explorations"]
        router["configuration"]["model"] = model
        service_path = output / f"{side}-services.yaml"
        YAML_READER.dump(services, service_path)
        folder = output / side
        folder.mkdir()
        run_native("measure", service_path, folder, env)
        (baseline_path,) = folder.glob("*.yaml")
        baseline = YAML_READER.load(baseline_path)
        assert baseline["covariateProfile"] == {
            **plan["identity"]["covariateProfile"],
            **plan[side],
        }
        rows = json.loads((folder / "trials.json").read_bytes())
        assert sorted(row["inputIndex"] for row in rows) == list(range(len(TICKETS)))
        for row in rows:
            row.update(occurrence=TICKETS[row.pop("inputIndex")], repetition=1)
        evidence = dict(
            schemaVersion="mavai-decision-occurrences-1",
            baseline=baseline["contentFingerprint"],
            criterion=plan["criterion"],
            design=plan["design"],
            resolvedRevision=model,
            pricing=None,
            rows=rows,
        )
        validate(evidence, "mavai-decision-occurrences-1")
        save(folder / "evidence.json", evidence)
        paths[side] = baseline_path
        if side == "incumbent":
            plan["incumbentBaseline"] = baseline["contentFingerprint"]
            validate(plan, "mavai-decision-comparison-manifest-1")
            save(output / "manifest.json", plan)

    report = compare_measurements(
        output / "manifest.json",
        paths["incumbent"],
        paths["candidate"],
        incumbent_evidence=output / "incumbent/evidence.json",
        candidate_evidence=output / "candidate/evidence.json",
    )
    assert report["counts"] == {
        "bothCorrect": 4,
        "incumbentOnly": 1,
        "candidateOnly": 1,
        "neitherCorrect": 0,
    }
    changes = [
        (row["occurrence"], row["candidate"]["passed"])
        for row in report["rows"]
        if row["incumbent"]["passed"] != row["candidate"]["passed"]
    ]
    assert changes == [("reward", False), ("rice-add", True)]
    save(output / "comparison.json", report)
    print("Held-out:", report["counts"], "Candidate gained rice-add and lost reward.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "output", type=Path, help="new directory for measurements and comparison"
    )
    parser.add_argument("--mock", default="mavai-mock-lm")
    args = parser.parse_args()
    version = subprocess.check_output([args.mock, "--version"], text=True).strip()
    if version != "mavai-mock-lm 0.2.0":
        parser.error(f"expected mavai-mock-lm 0.2.0, found {version}")
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    with subprocess.Popen(
        [args.mock, "--config", HERE / "shopping-system-one-v1.yaml"],
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        text=True,
    ) as server:
        try:
            address = server.stdout.readline().strip()
            if not address.startswith("http://127.0.0.1:"):
                raise RuntimeError(f"unexpected mock address: {address}")
            profile = {
                "fixture": {
                    "url": address + "/v1/systemone",
                    "deployment": "local-shopping",
                    "pinned-revisions": ["mock/shopping-v1", "mock/shopping-v2"],
                }
            }
            compare(
                output, {**os.environ, "MAVAI_SYSTEM_ONE_PROFILES": json.dumps(profile)}
            )
        finally:
            server.terminate()


if __name__ == "__main__":
    main()
