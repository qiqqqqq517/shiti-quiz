"""Verify Android instrumentation JUnit evidence, not console success text.

Exit codes: 0 = valid passing evidence, 1 = invalid evidence,
2 = usage error or unreadable input. This command never modifies results.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET


class InvalidEvidence(ValueError):
    """A readable report does not prove successful test execution."""


def raise_walk_error(error: OSError) -> None:
    # os.walk otherwise ignores permission failures and can hide missing reports.
    raise error


def find_reports(results: Path) -> list[Path]:
    if not results.is_dir():
        raise OSError(f"Results path is not a readable directory: {results}")
    reports = []
    for directory, subdirs, filenames in os.walk(results, onerror=raise_walk_error):
        subdirs.sort()
        reports.extend(
            Path(directory) / name
            for name in sorted(filenames)
            if name.startswith("TEST-") and name.endswith(".xml")
        )
    if not reports:
        raise InvalidEvidence(f"No TEST-*.xml reports found: {results}")
    return reports


def declared_count(suite: ET.Element, key: str, source: Path) -> int:
    value = suite.get(key)
    if value is None or re.fullmatch(r"[0-9]+", value) is None:
        raise InvalidEvidence(f"{source}: {key} must be a nonnegative integer")
    try:
        return int(value)
    except ValueError as error:
        raise InvalidEvidence(f"{source}: invalid {key} count") from error


def verify(results: Path) -> tuple[int, int, int]:
    reports = find_reports(results)
    identities: dict[tuple[str, str], Path] = {}
    total_cases = 0
    total_suites = 0
    for source in reports:
        if source.stat().st_size == 0:
            raise InvalidEvidence(f"{source}: empty XML report")
        try:
            root = ET.parse(source).getroot()
        except ET.ParseError as error:
            raise InvalidEvidence(f"{source}: malformed XML: {error}") from error
        if root.tag not in ("testsuite", "testsuites"):
            raise InvalidEvidence(f"{source}: expected testsuite or testsuites root")
        suites = list(root.iter("testsuite"))
        if not suites:
            raise InvalidEvidence(f"{source}: no testsuite nodes")
        file_cases = list(root.iter("testcase"))
        covered_cases: set[ET.Element] = set()
        for suite in suites:
            cases = list(suite.iter("testcase"))
            covered_cases.update(cases)
            actual = {
                "tests": len(cases),
                "failures": sum(any(True for _ in case.iter("failure")) for case in cases),
                "errors": sum(any(True for _ in case.iter("error")) for case in cases),
                "skipped": sum(any(True for _ in case.iter("skipped")) for case in cases),
            }
            for key, observed in actual.items():
                declared = declared_count(suite, key, source)
                if declared != observed:
                    raise InvalidEvidence(
                        f"{source}: suite {suite.get('name', '')!r} {key}="
                        f"{declared}, actual={observed}"
                    )
            total_suites += 1
        if len(covered_cases) != len(file_cases):
            raise InvalidEvidence(f"{source}: testcase outside a testsuite")
        # Reject outcomes even if they occur outside testcase nodes.
        if any(node.tag in ("failure", "error", "skipped") for node in root.iter()):
            raise InvalidEvidence(f"{source}: failure, error or skipped node present")
        for case in file_cases:
            classname, name = case.get("classname"), case.get("name")
            if classname is None or name is None or not classname.strip() or not name.strip():
                raise InvalidEvidence(f"{source}: testcase requires nonblank classname and name")
            identity = (classname, name)
            if identity in identities:
                raise InvalidEvidence(
                    f"{source}: duplicate testcase {identity!r}; first seen in {identities[identity]}"
                )
            identities[identity] = source
            total_cases += 1
    if total_cases == 0:
        raise InvalidEvidence("No executed testcase nodes: actual test total is zero")
    return len(reports), total_suites, total_cases


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--results", required=True, type=Path, help="JUnit results directory")
    arguments = parser.parse_args(argv)
    try:
        reports, suites, cases = verify(arguments.results)
    except InvalidEvidence as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    except OSError as error:
        print(f"REFUSED: unreadable results: {error}", file=sys.stderr)
        return 2
    print(f"PASS: reports={reports} suites={suites} tests={cases} failures=0 errors=0 skipped=0")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
