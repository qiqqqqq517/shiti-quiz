"""CLI contract tests for real Android instrumentation JUnit evidence.

Fixtures are synthetic and isolated; no Gradle, emulator, user data or network.
The checker must reject the observed zero-case XML even when logs say passed.
"""
from __future__ import annotations

import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[2]
CHECKER = ROOT / "scripts/verify-android-instrumentation.py"


def case(name="roundTrip", classname="fixture.CloudRestore", outcome=None):
    element = ET.Element("testcase", {"classname": classname, "name": name})
    if outcome:
        ET.SubElement(element, outcome, {"message": "synthetic outcome"})
    return element


def suite(*cases, name="fixture", **overrides):
    counts = {
        "tests": str(len(cases)),
        "failures": str(sum(node.find("failure") is not None for node in cases)),
        "errors": str(sum(node.find("error") is not None for node in cases)),
        "skipped": str(sum(node.find("skipped") is not None for node in cases)),
    }
    counts.update({key: str(value) for key, value in overrides.items()})
    element = ET.Element("testsuite", {"name": name, **counts})
    element.extend(cases)
    return ET.tostring(element, encoding="unicode")


class AndroidInstrumentationEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="shiti-instrumentation-")
        self.addCleanup(self.temp.cleanup)
        self.home = Path(self.temp.name)
        self.results = self.home / "connected results 中文"
        self.results.mkdir()

    def put(self, relative, text):
        target = self.results / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8")
        return target

    def invoke(self, *arguments):
        # Missing implementation must be RED, including cases expecting usage code 2.
        self.assertTrue(CHECKER.is_file(), f"Missing evidence checker: {CHECKER}")
        return subprocess.run(
            [sys.executable, "-B", str(CHECKER), *map(str, arguments)],
            cwd=self.home,
            env=dict(os.environ, PYTHONDONTWRITEBYTECODE="1", PYTHONIOENCODING="utf-8"),
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=15,
            check=False,
        )

    def expect_code(self, expected, *arguments):
        result = self.invoke(*arguments)
        self.assertEqual(
            expected,
            result.returncode,
            f"stdout:\n{result.stdout}\nstderr:\n{result.stderr}",
        )

    def check_results(self, expected):
        self.expect_code(expected, "--results", self.results)

    def test_valid_single_suite_passes_from_another_working_directory(self):
        self.put("TEST-fixture.xml", suite(case()))
        self.check_results(0)

    def test_valid_suites_are_discovered_recursively(self):
        self.put("api35/TEST-first.xml", suite(case("backup")))
        self.put("api36/debug/flavors/native/TEST-second.xml", suite(case("restore")))
        self.put("api36/testlog/test-results.log", "unrelated diagnostic text")
        self.check_results(0)

    def test_testsuites_container_with_distinct_suites_passes(self):
        self.put("TEST-container.xml", "<testsuites>" + suite(case("first"))
                 + suite(case("second"), name="other") + "</testsuites>")
        self.check_results(0)

    def test_same_method_name_in_distinct_classes_is_not_a_duplicate(self):
        self.put("TEST-distinct.xml", suite(case(classname="fixture.First"),
                                           case(classname="fixture.Second")))
        self.check_results(0)

    def test_case_identity_is_a_pair_not_ambiguous_dot_concatenation(self):
        self.put("TEST-identities.xml", suite(case(name="c", classname="a.b"),
                                             case(name="b.c", classname="a")))
        self.check_results(0)

    def test_empty_results_directory_is_invalid_evidence(self):
        self.check_results(1)

    def test_logs_claiming_success_without_junit_xml_cannot_pass(self):
        self.put("testlog/test-results.log", "stream=15 tests passed\ncode=-1\n")
        self.put("result.xml", suite(case()))  # Does not match TEST-*.xml.
        self.check_results(1)

    def test_observed_zero_case_instrumentation_report_cannot_pass(self):
        self.put("debug/flavors/native/TEST-ShitiAcceptance36(AVD) - 16-_app-native.xml",
                 '<testsuite name="com.shiti.quiz" tests="0" failures="0" '
                 'errors="0" skipped="0"/>')
        self.put("debug/flavors/native/testlog/test-results.log",
                 "stream=15 tests passed\ncode=-1\nUTP test_status=SKIPPED\n")
        self.check_results(1)

    def test_zero_byte_test_xml_is_invalid_evidence(self):
        self.put("TEST-empty.xml", "")
        self.check_results(1)

    def test_malformed_test_xml_is_invalid_evidence(self):
        self.put("TEST-broken.xml", "<testsuite><testcase")
        self.check_results(1)

    def test_unrelated_xml_with_no_test_suite_is_invalid_evidence(self):
        self.put("TEST-unrelated.xml", "<report>passed</report>")
        self.check_results(1)

    def test_good_report_does_not_hide_a_malformed_nested_report(self):
        self.put("TEST-good.xml", suite(case()))
        self.put("nested/TEST-bad.xml", "not XML")
        self.check_results(1)

    def test_suite_test_total_must_match_actual_case_nodes(self):
        for declared in ("0", "2", "15"):
            with self.subTest(declared=declared):
                self.put("TEST-count.xml", suite(case(), tests=declared))
                self.check_results(1)

    def test_each_suite_is_checked_even_when_global_totals_cancel_out(self):
        self.put("TEST-container.xml", "<testsuites>"
                 + suite(case("first"), name="first", tests="2")
                 + suite(case("second"), name="second", tests="0")
                 + "</testsuites>")
        self.check_results(1)

    def test_forged_outcome_counters_without_nodes_cannot_pass(self):
        for attribute in ("failures", "errors", "skipped"):
            with self.subTest(attribute=attribute):
                self.put("TEST-forged.xml", suite(case(), **{attribute: "1"}))
                self.check_results(1)

    def test_hidden_failure_error_or_skipped_node_cannot_pass(self):
        for outcome in ("failure", "error", "skipped"):
            with self.subTest(outcome=outcome):
                self.put("TEST-hidden.xml", suite(case(outcome=outcome),
                                                 failures="0", errors="0", skipped="0"))
                self.check_results(1)

    def test_consistently_counted_failure_error_or_skip_is_still_rejected(self):
        for outcome in ("failure", "error", "skipped"):
            with self.subTest(outcome=outcome):
                self.put("TEST-outcome.xml", suite(case(outcome=outcome)))
                self.check_results(1)

    def test_all_suite_counters_are_required_nonnegative_integers(self):
        for attribute in ("tests", "failures", "errors", "skipped"):
            for value in (None, "", "-1", "1.5", "NaN"):
                with self.subTest(attribute=attribute, value=value):
                    element = ET.fromstring(suite(case()))
                    if value is None:
                        del element.attrib[attribute]
                    else:
                        element.set(attribute, value)
                    self.put("TEST-count-format.xml", ET.tostring(element, encoding="unicode"))
                    self.check_results(1)

    def test_duplicate_identity_within_a_suite_is_rejected(self):
        self.put("TEST-duplicate.xml", suite(case(), case()))
        self.check_results(1)

    def test_duplicate_identity_across_distinct_suites_is_rejected(self):
        self.put("TEST-container.xml", "<testsuites>" + suite(case(), name="first")
                 + suite(case(), name="second") + "</testsuites>")
        self.check_results(1)

    def test_duplicate_identity_across_nested_files_is_rejected(self):
        self.put("TEST-first.xml", suite(case()))
        self.put("nested/TEST-second.xml", suite(case(), name="different-suite"))
        self.check_results(1)

    def test_missing_or_blank_case_identity_is_rejected(self):
        for attribute in ("name", "classname"):
            for value in (None, "", "   "):
                with self.subTest(attribute=attribute, value=value):
                    element = ET.fromstring(suite(case()))
                    node = element.find("testcase")
                    if value is None:
                        del node.attrib[attribute]
                    else:
                        node.set(attribute, value)
                    self.put("TEST-identity.xml", ET.tostring(element, encoding="unicode"))
                    self.check_results(1)

    def test_missing_results_argument_is_usage_error(self):
        self.expect_code(2)

    def test_missing_results_value_is_usage_error(self):
        self.expect_code(2, "--results")

    def test_unknown_option_is_usage_error(self):
        self.expect_code(2, "--results", self.results, "--unknown-option")

    def test_nonexistent_results_path_is_unreadable_not_a_pass(self):
        self.expect_code(2, "--results", self.home / "missing")

    def test_results_path_must_be_a_directory(self):
        path = self.put("TEST-valid.xml", suite(case()))
        self.expect_code(2, "--results", path)


if __name__ == "__main__":
    unittest.main()
