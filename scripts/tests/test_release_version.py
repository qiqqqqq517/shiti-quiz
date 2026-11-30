"""Offline controls for candidate upgrade preflight."""
from pathlib import Path
import runpy
import unittest

module=runpy.run_path(str(Path(__file__).resolve().parents[1]/'check-release-version.py'))
problems=module['problems']
versions=module['versions']

class ReleaseVersionTest(unittest.TestCase):
    def setUp(self):
        self.released=dict(androidCode=230,androidVersion='0.9.23',desktopVersion='0.9.23')

    def test_same_release_is_rejected(self):
        self.assertEqual(3,len(problems(self.released,self.released)))

    def test_greater_version_and_code_pass(self):
        self.assertEqual([],problems(dict(androidCode=240,androidVersion='0.9.24',desktopVersion='0.9.24'),self.released))

    def test_lower_version_is_rejected_even_with_greater_code(self):
        self.assertEqual(2,len(problems(dict(androidCode=240,androidVersion='0.9.9',desktopVersion='0.9.9'),self.released)))

    def test_equal_code_is_rejected(self):
        self.assertIn('Android versionCode must exceed the released code.',problems(dict(androidCode=230,androidVersion='0.9.24',desktopVersion='0.9.24'),self.released))

    def test_mismatched_platform_versions_are_rejected(self):
        self.assertIn('Android and Windows versions differ.',problems(dict(androidCode=240,androidVersion='0.9.24',desktopVersion='0.9.25'),self.released))

    def test_metadata_parser_requires_both_platforms(self):
        with self.assertRaises(ValueError):
            versions('versionCode = 240','')

    def test_metadata_parser_extracts_default_android_variant(self):
        self.assertEqual(dict(androidCode=240,androidVersion='0.9.24',desktopVersion='0.9.24'),versions('versionCode = 240\nversionName = when { noRatex -> "0.9.24-lite"; else -> "0.9.24" }','val desktopPackageVersion = "0.9.24"'))

if __name__=='__main__': unittest.main()
