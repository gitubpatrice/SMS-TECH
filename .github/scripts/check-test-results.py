#!/usr/bin/env python3
"""Fail when a test run executed ZERO tests.

Why this exists
---------------
A green `testDebugUnitTest` does not prove that a single test ran. When the JUnit Platform no longer
discovers the tests, Gradle reports success on an empty run. This was measured on a sibling app of
the portfolio (Notes Tech): after a JUnit 6 bump, no test was discovered any more and the CI stayed
green. This repository is on JUnit 6 with the platform launcher declared, and its tests run today;
nothing else would notice if a later bump of the engine, the launcher or a Gradle plugin undid that.
Copied from App Manager Tech and Read Files Tech, which run it in their CI.

The JUnit XML reports are the evidence: `TEST-*.xml` files, whose suites carry `tests` and `skipped`
counts and whose test cases carry a <skipped/> element when skipped. This script counts both and fails
when nothing was executed. The instrumented run writes the same format, and needs the same guard even
more: its runner reports a skipped test (an `assume` that does not hold on the device) as passed, and
only the skip markers of the report tell them apart.

It prints the total, and under GitHub Actions writes it to the job summary, so the number of tests
executed by two runs (for instance before and after a dependency bump) can be compared at a glance.

Usage
-----
    python3 <path of this script> [results-directory]

The default directory is the one of the app module's `testDebugUnitTest`; another module, and the
instrumented run, pass their own. Run it
right after the test task: on a developer machine, a directory left over from an earlier run would be
read as this run's.

Exit code 0 when at least one test was executed, 1 otherwise.
"""

from __future__ import annotations

import glob
import os
import sys
import xml.etree.ElementTree as ET

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

DEFAULT_RESULTS = os.path.join("app", "build", "test-results", "testDebugUnitTest")

IN_CI = os.environ.get("GITHUB_ACTIONS") == "true"


def fail(lines: list[str]) -> None:
    prefix = "::error::" if IN_CI else "ERROR: "
    for line in lines:
        print(f"{prefix}{line}")


def count(value: str | None) -> int:
    return int(value) if value else 0


def main(argv: list[str]) -> int:
    results_dir = argv[1] if len(argv) > 1 else DEFAULT_RESULTS

    if not os.path.isdir(results_dir):
        fail([
            f"test results directory not found: {results_dir}",
            "run the test task first (./gradlew testDebugUnitTest, or connectedDebugAndroidTest).",
        ])
        return 1

    reports = sorted(glob.glob(os.path.join(results_dir, "TEST-*.xml")))
    if not reports:
        # The JUnit 6 symptom: the task runs, discovers nothing, and writes no report at all.
        fail([
            f"no TEST-*.xml report in {results_dir}: 0 tests executed.",
            "The test task succeeded without running anything - a test engine that no longer "
            "discovers the tests looks exactly like this.",
        ])
        return 1

    total = skipped = 0
    for report in reports:
        try:
            root = ET.parse(report).getroot()
        except ET.ParseError as error:
            fail([f"test report unreadable ({report}): {error}"])
            return 1
        suites = list(root.iter("testsuite"))
        if not suites:
            fail([f"no <testsuite> element in {report}: not a JUnit XML report."])
            return 1
        for suite in suites:
            # A skipped test is marked twice in Gradle's reports, by the suite's `skipped` attribute and
            # by a <skipped/> element in its <testcase>. Other writers are not known to keep both in
            # step (the instrumented XML may count only IGNORED tests in the attribute, not failed
            # assumptions), so the larger of the two counts wins, and so does the larger test count.
            cases = suite.findall("testcase")
            skipped_cases = sum(1 for case in cases if case.find("skipped") is not None)
            tests = max(count(suite.get("tests")), len(cases))
            ignored = max(count(suite.get("skipped")), skipped_cases)
            total += tests
            skipped += ignored
            print(f"  {tests - ignored:4d} executed  {ignored:3d} skipped  {suite.get('name')}")

    executed = total - skipped
    summary = f"Tests executed: {executed} ({skipped} skipped, {len(reports)} reports) in {results_dir}"
    print(summary)

    if IN_CI and os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
            out.write(f"**{summary}**\n")

    if executed == 0:
        fail([
            f"0 tests executed in {results_dir}: every test was skipped or no suite counted any.",
        ])
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
