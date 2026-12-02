"""Offline controls for candidate upgrade preflight."""
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile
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

    def test_local_packaging_requires_and_runs_release_preflight(self):
        gates=(Path(__file__).resolve().parents[1]/'run-local-gates.ps1').read_text(encoding='utf-8')
        self.assertIn('[string]$ReleasedRef',gates)
        self.assertIn("if ($Packaging -and [string]::IsNullOrWhiteSpace($ReleasedRef))",gates)
        self.assertIn("Invoke-Gate 'Release-version-contract'",gates)
        self.assertIn("Invoke-Gate 'Release-version-upgrade-preflight'",gates)
        self.assertIn("'scripts/check-release-version.py'",gates)

    def test_ci_tests_guard_and_preflights_only_version_metadata_changes(self):
        workflow=(Path(__file__).resolve().parents[2]/'.github/workflows/android-quality.yml').read_text(encoding='utf-8')
        self.assertIn('Check release-version gate contracts',workflow)
        self.assertIn('Run upgrade preflight when Android or Windows package version changes',workflow)
        self.assertIn('git diff --quiet "$RELEASE_BASE_SHA" "$GITHUB_SHA" -- apps/android/app/build.gradle.kts apps/android/desktopApp/build.gradle.kts',workflow)
        self.assertIn("""git tag --merged "$RELEASE_BASE_SHA" --list 'v*-native' --sort=-version:refname""",workflow)
        self.assertIn('python3 -B scripts/check-release-version.py --released-ref "$released_ref"',workflow)
        self.assertIn('--changed-since "$RELEASE_BASE_SHA"',workflow)

class ReleaseVersionCliTest(unittest.TestCase):
    """Exercise the shipped CLI against real Git objects in an isolated repo."""

    ANDROID = module['ANDROID']
    DESKTOP = module['DESKTOP']
    ANDROID_BUILD = '''android {
    compileSdk = 36
    defaultConfig {
        versionCode = 260
        versionName = when { noRatex -> "0.9.26-lite"; else -> "0.9.26" }
    }
}
'''
    DESKTOP_BUILD = '''plugins { kotlin("jvm") version "2.1.20" }
val desktopPackageVersion = "0.9.26"
'''

    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix='release-version-gate-')
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        source = Path(__file__).resolve().parents[1] / 'check-release-version.py'
        self.script = self.root / 'scripts' / source.name
        self.script.parent.mkdir()
        shutil.copyfile(source, self.script)
        self.assertEqual(source.read_bytes(), self.script.read_bytes())
        self.env = {key: value for key, value in os.environ.items()
                    if not key.startswith('GIT_')}
        self.env.update(GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_NOSYSTEM='1',
                        GIT_AUTHOR_NAME='Fixture', GIT_AUTHOR_EMAIL='fixture@example.invalid',
                        GIT_COMMITTER_NAME='Fixture', GIT_COMMITTER_EMAIL='fixture@example.invalid')
        self.git('init', '--quiet')
        self.released = self.snapshot(self.files())
        self.base = self.released

    def git(self, *args, input=None):
        return subprocess.run(['git', '-c', 'core.autocrlf=false', *args],
                              cwd=self.root, env=self.env, input=input, text=True,
                              capture_output=True, check=True, timeout=15).stdout.strip()

    def files(self, version='0.9.26', code=260):
        return {self.ANDROID: self.ANDROID_BUILD.replace('260', str(code)).replace('0.9.26', version),
                self.DESKTOP: self.DESKTOP_BUILD.replace('0.9.26', version)}

    def write_candidate(self, files):
        for path, content in files.items():
            target = self.root / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content, encoding='utf-8')

    def snapshot(self, files):
        self.write_candidate(files)
        self.git('read-tree', '--empty')
        self.git('add', '--', *files)
        tree = self.git('write-tree')
        # Plumbing creates fixture objects only; it never commits the working repo.
        return self.git('commit-tree', tree, input='Version fixture baseline\n')

    def run_gate(self, changed_since=None, released_ref=None):
        command = [sys.executable, '-B', str(self.script), '--released-ref',
                   self.released if released_ref is None else released_ref]
        if changed_since is not None:
            command.extend(['--changed-since', changed_since])
        result = subprocess.run(command, cwd=self.root, env=self.env, text=True,
                                capture_output=True, check=False, timeout=15)
        self.assertTrue(result.stdout.strip(),
                        f'CLI returned no JSON (exit {result.returncode}): {result.stderr}')
        return result.returncode, json.loads(result.stdout)

    def assert_refused(self, **args):
        code, report = self.run_gate(**args)
        self.assertEqual(2, code)
        self.assertIs(False, report['passed'])
        self.assertIn('refused', report)

    def test_compile_sdk_only_change_is_not_applicable(self):
        files = self.files()
        files[self.ANDROID] = files[self.ANDROID].replace('compileSdk = 36', 'compileSdk = 37')
        self.write_candidate(files)
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(0, code)
        self.assertIs(False, report['applicable'])
        self.assertIs(True, report['passed'])
        self.assertEqual([], report['issues'])
        self.assertEqual(self.released, report['releasedCommit'])

    def test_desktop_plugin_only_change_is_not_applicable(self):
        files = self.files()
        files[self.DESKTOP] = files[self.DESKTOP].replace('2.1.20', '2.4.0')
        self.write_candidate(files)
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(0, code)
        self.assertIs(False, report['applicable'])
        self.assertIs(True, report['passed'])

    def test_actual_version_upgrade_is_applicable_and_passes(self):
        self.write_candidate(self.files(version='0.9.27', code=270))
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(0, code)
        self.assertIs(True, report['applicable'])
        self.assertIs(True, report['passed'])
        self.assertEqual([], report['issues'])

    def test_actual_change_is_checked_against_release_not_change_base(self):
        self.base = self.snapshot(self.files(version='0.9.25', code=250))
        self.write_candidate(self.files())
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(1, code)
        self.assertIs(True, report['applicable'])
        self.assertIs(False, report['passed'])
        self.assertEqual(3, len(report['issues']))
        self.assertEqual(self.released, report['releasedCommit'])

    def test_version_decrease_is_rejected_even_with_greater_code(self):
        self.write_candidate(self.files(version='0.9.25', code=270))
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(1, code)
        self.assertIs(True, report['applicable'])
        self.assertIs(False, report['passed'])
        self.assertEqual(2, len(report['issues']))

    def test_version_upgrade_requires_strictly_greater_code(self):
        for version_code in (260, 250):
            with self.subTest(version_code=version_code):
                self.write_candidate(self.files(version='0.9.27', code=version_code))
                code, report = self.run_gate(changed_since=self.base)
                self.assertEqual(1, code)
                self.assertIs(True, report['applicable'])
                self.assertIs(False, report['passed'])
                self.assertIn('Android versionCode must exceed the released code.', report['issues'])

    def test_code_only_change_still_requires_version_upgrade(self):
        self.write_candidate(self.files(code=270))
        code, report = self.run_gate(changed_since=self.base)
        self.assertEqual(1, code)
        self.assertIs(True, report['applicable'])
        self.assertIs(False, report['passed'])
        self.assertEqual(2, len(report['issues']))

    def test_default_packaging_gate_still_rejects_same_release(self):
        code, report = self.run_gate()
        self.assertEqual(1, code)
        self.assertIs(False, report['passed'])
        self.assertEqual(3, len(report['issues']))
        self.assertEqual({'releasedRef', 'releasedCommit', 'released', 'candidate',
                          'passed', 'issues'}, set(report))

    def test_invalid_or_non_commit_change_baseline_is_refused(self):
        blob = self.git('hash-object', '-w', '--stdin', input='not a commit')
        for baseline in ('missing-baseline', '', blob):
            with self.subTest(baseline=baseline):
                self.assert_refused(changed_since=baseline)

    def test_missing_or_unparseable_metadata_is_refused_in_current_and_base(self):
        invalid_files = []
        for path, original, replacement in (
                (self.ANDROID, 'versionCode = 260', 'versionCode = unknown'),
                (self.ANDROID, 'else -> "0.9.26"', 'else -> "unknown"'),
                (self.DESKTOP, 'val desktopPackageVersion = "0.9.26"', '')):
            files = self.files()
            files[path] = files[path].replace(original, replacement)
            invalid_files.append(files)
        for location in ('current', 'base'):
            for index, files in enumerate(invalid_files):
                with self.subTest(location=location, field=index):
                    baseline = self.base
                    if location == 'base':
                        baseline = self.snapshot(files)
                        self.write_candidate(self.files())
                    else:
                        self.write_candidate(files)
                    self.assert_refused(changed_since=baseline)

    def test_missing_build_script_in_change_baseline_is_refused(self):
        baseline = self.snapshot({self.ANDROID: self.ANDROID_BUILD})
        self.assert_refused(changed_since=baseline)

    def test_invalid_release_baseline_is_refused_even_when_versions_unchanged(self):
        self.assert_refused(changed_since=self.base, released_ref='missing-release')

    def test_missing_release_metadata_is_refused_even_when_versions_unchanged(self):
        released = self.snapshot({self.ANDROID: self.ANDROID_BUILD})
        self.assert_refused(changed_since=self.base, released_ref=released)


if __name__=='__main__': unittest.main()
