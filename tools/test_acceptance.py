"""Regression checks for the acceptance runner, independent of the Android SDK."""
import tempfile
import unittest
from pathlib import Path

if __package__:
    from .acceptance import android_results, java_cases, junit_results, python_count
    from .acceptance_device import confirm_device
else:
    from acceptance import android_results, java_cases, junit_results, python_count
    from acceptance_device import confirm_device


def event(index, method, status):
    return (f"INSTRUMENTATION_STATUS: current={index}\n"
            "INSTRUMENTATION_STATUS: class=example.Test\n"
            "INSTRUMENTATION_STATUS: numtests=2\n"
            f"INSTRUMENTATION_STATUS: test={method}\n"
            f"INSTRUMENTATION_STATUS_CODE: {status}\n")


class AcceptanceTest(unittest.TestCase):
    names = {"example.Test#first", "example.Test#second"}
    log = (event(1, "first", 1) + event(1, "first", 0)
           + event(2, "second", 1) + event(2, "second", 0)
           + "\nOK (2 tests)\n\nINSTRUMENTATION_CODE: -1\n")

    def test_accepts_every_method_in_runner_order(self):
        self.assertEqual(android_results(self.log, self.names),
                         ["example.Test#first", "example.Test#second"])

    def test_missing_duplicate_or_unexpected_method_cannot_pass(self):
        for bad in ("first", "other"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                android_results(self.log.replace("second", bad), self.names)

    def test_runner_errors_skips_and_malformed_statuses_fail(self):
        for status in (-1, -2, -3, -4, 2, "unknown"):
            with self.subTest(status=status), self.assertRaises(ValueError):
                android_results(self.log.replace("STATUS_CODE: 0", f"STATUS_CODE: {status}", 1), self.names)

    def test_missing_start_wrong_index_or_interrupted_runner_fails(self):
        for bad in (self.log.replace(event(1, "first", 1), ""),
                    self.log.replace("current=2", "current=1"),
                    self.log.replace("numtests=2", "numtests=3"),
                    self.log.split("INSTRUMENTATION_CODE")[0], ""):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                android_results(bad, self.names)

    def test_java_methods_are_discovered_from_source(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = root / "Test.java"
            path.write_text("package example;\npublic class Test {\n"
                            "@Test public void first() {}\n@Test\npublic void second() {}\n}")
            self.assertEqual(java_cases(root), self.names)
            path.write_text("package example;\n@Test private void hidden() {}")
            with self.assertRaises(ValueError):
                java_cases(root)

    def test_junit_report_rejects_skips_even_if_exit_code_is_zero(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = root / "TEST-example.Test.xml"
            xml = ('<testsuite tests="2" failures="0" errors="0" skipped="0">'
                   '<testcase classname="example.Test" name="first"/>'
                   '<testcase classname="example.Test" name="second"/></testsuite>')
            path.write_text(xml)
            self.assertEqual(junit_results(root, self.names), sorted(self.names))
            for bad in (xml.replace('skipped="0"', 'skipped="1"'),
                        xml.replace("second", "first"), xml.replace('/>', '><skipped/></testcase>')):
                path.write_text(bad)
                with self.assertRaises(ValueError):
                    junit_results(root, self.names)

    def test_python_tests_must_run_and_not_skip(self):
        self.assertEqual(python_count("Ran 12 tests in 0.124s\n\nOK\n"), 12)
        for bad in ("Ran 0 tests in 0.0s\n\nOK", "Ran 3 tests in 1.0s\n\nOK (skipped=1)", "OK"):
            with self.assertRaises(ValueError):
                python_count(bad)

    def test_adb_guard_rejects_unrelated_emulators_and_attached_phones(self):
        name = "ccj_test_31_1e4a38c2"
        confirm_device("emulator-5570", name, name + "\r\nOK\r\n", "31")
        for serial, actual, sdk in (("emulator-5570", "PersonalPhone", "31"),
                                    ("R58A", name, "31"), ("emulator-5570", name, "35")):
            with self.assertRaises(ValueError):
                confirm_device(serial, name, actual, sdk)


if __name__ == "__main__":
    unittest.main()
