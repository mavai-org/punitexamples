"""Run the museum walkthrough against a private loopback mock and check its saved records."""

import argparse
import json
import os
import subprocess
from pathlib import Path
from urllib.request import urlopen
from xml.etree import ElementTree

from ruamel.yaml import YAML

HERE = Path(__file__).resolve().parent
MODEL = "mock/museum-v1"


def verify(records):
    yaml = YAML(typ="safe")
    modes = {}
    qualified = False
    for path in records.rglob("*.yaml"):
        doc = yaml.load(path)
        if doc.get("serviceContractId") == "qualify-reference-checker":
            row = doc["criteria"]["agrees-with-human"]
            assert (row["successes"], row["trials"]) == (2, 2), path
            qualified = True
            continue
        mode = doc["schemaVersion"]
        points = doc.get("iterations", [doc])
        modes[mode] = modes.get(mode, 0) + len(points)
        for point in points:
            row = point.get("statistics", point)["criteria"]["agrees"]
            (group,) = row["judgeEvidence"]
            assert group["counts"] == {"pass": 8, "fail": 1, "tie": 1}, path
            assert row["undecided"] == 1 and row["observedPassRate"] == 0.8, path
    assert qualified and modes == {
        "mavai-baseline-1": 1,
        "mavai-explore-1": 2,
        "mavai-optimize-1": 2,
    }, modes
    (verdict,) = records.rglob("*.xml")
    row = ElementTree.parse(verdict).find(".//{*}per-criterion/{*}criterion")
    assert row is not None and row.get("verdict") == "INCONCLUSIVE", verdict
    assert [row.get(k) for k in ("pass", "fail", "undecided")] == ["8", "1", "1"], (
        verdict
    )
    print(
        "Judge qualification: 2/2. Measure, both explore points and both optimize iterations: "
        "8 pass, 1 fail, 1 tie. Probabilistic test: INCONCLUSIVE."
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mock", default="mavai-mock-lm")
    parser.add_argument(
        "--records", type=Path, required=True, help="a new output directory"
    )
    args = parser.parse_args()
    version = subprocess.check_output([args.mock, "--version"], text=True).strip()
    if version != "mavai-mock-lm 0.2.0":
        raise SystemExit(f"Expected mavai-mock-lm 0.2.0, found {version}")
    records = args.records.resolve()
    records.mkdir(parents=True, exist_ok=False)
    with subprocess.Popen(
        [args.mock, "--config", str(HERE / "mock.yaml")],
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        text=True,
    ) as server:
        try:
            endpoint = server.stdout.readline().strip()
            if not endpoint.startswith("http://127.0.0.1:"):
                raise RuntimeError(f"Unexpected mock address: {endpoint!r}")
            profile = json.dumps(
                {
                    "fixture": {
                        "url": endpoint + "/v1/systemone",
                        "deployment": "local-museum",
                        "model-revisions": {MODEL: "sha256:" + "a" * 64},
                    }
                }
            )
            env = dict(
                os.environ,
                MUSEUM_RECORDS=str(records),
                MAVAI_SYSTEM_ONE_PROFILES=profile,
            )
            subprocess.run(
                [
                    str(HERE.parents[1] / "gradlew"),
                    "--offline",
                    "--rerun-tasks",
                    "test",
                ],
                cwd=HERE,
                env=env,
                check=True,
            )
            with urlopen(endpoint + "/__mock/requests", timeout=5) as response:
                requests = json.load(response)
            labelled = YAML(typ="safe").load(
                HERE
                / "src/test/resources/org/mavai/examples/museum/qualify-reference-checker.yaml"
            )["inputs"]
            for request, example in zip(requests[:2], labelled, strict=True):
                body = request["body"]
                assert body["model"] == MODEL
                assert json.loads(body["state"]) == {
                    k: example[k] for k in ("input", "response", "rubric")
                }
            verify(records)
        finally:
            server.terminate()


if __name__ == "__main__":
    main()
