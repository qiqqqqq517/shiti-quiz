"""F7 control-flow tests. Real Git/JDK, isolated stub Gradle; no product builds."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts/run-local-gates.ps1"
PWSH = shutil.which("pwsh")
JDK = os.environ.get("SHITI_TEST_JDK") or os.environ.get("JAVA_HOME")
MODULES = {
    "shared/application": "desktopTest", "shared/importer": "desktopTest",
    "shared/core": "desktopTest", "shared/data": "desktopTest",
    "shared/ai": "desktopTest", "shared/cloud": "desktopTest",
    "composeApp": "desktopTest", "desktopApp": "test", "app": "testNativeDebugUnitTest",
}

STUB = r'''
import hashlib, json, os, sys, time, zipfile
from pathlib import Path
root = Path(__file__).resolve().parent
args = sys.argv[1:]
mode = os.environ.get('STUB_MODE', '')
with (root / 'calls.jsonl').open('a', encoding='utf-8') as f:
    f.write(json.dumps({'args': args, 'cwd': os.getcwd(), 'tmp': os.environ.get('SHITI_TEST_TMP'),
                        'regression': os.environ.get('SHITI_REGRESSION_ACTUAL_DIR')}) + '\n')
if mode == 'native-failure' and 'help' in args:
    print('STUB_NATIVE_FAILURE'); sys.exit(7)
modules = json.loads((root / 'modules.json').read_text(encoding='utf-8'))
for module, task in modules.items():
    qualified = ':' + module.replace('/', ':') + ':' + task
    if qualified not in args: continue
    print('> Task ' + qualified + (' UP-TO-DATE' if mode == 'cached' else ''))
    if mode == 'missing-xml' and module == 'shared/data': continue
    folder = root / 'apps/android' / module / 'build/test-results' / task
    folder.mkdir(parents=True, exist_ok=True)
    tests = 0 if mode == 'zero-tests' and module == 'shared/data' else 2
    failure = 1 if mode == 'failed-xml' and module == 'shared/data' else 0
    xml = folder / 'TEST-fixture.xml'
    xml.write_text('<broken' if mode == 'malformed-xml' else f'<testsuite tests="{tests}" failures="{failure}" errors="0" skipped="0"/>', encoding='utf-8')
    if mode == 'old-xml': os.utime(xml, (946684800, 946684800))
if ':app:assembleNativeDebug' in args or ':app:assembleNativeRelease' in args:
    if mode != 'missing-apk':
        for variant in ['debug', 'release']:
            folder = root / 'apps/android/app/build/outputs/apk/native' / variant
            folder.mkdir(parents=True, exist_ok=True)
            (folder / ('app-native-' + variant + '.apk')).write_bytes(b'stub-apk')
if ':desktopApp:jar' in args and mode != 'missing-jar':
    folder = root / 'apps/android/desktopApp/build/libs'
    folder.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(folder / 'desktopApp.jar', 'w') as z:
        z.writestr('fixture.txt', 'stub jar, not a product artifact')
if ':desktopApp:packageExe' in args:
    jar = root / 'apps/android/desktopApp/build/libs/desktopApp.jar'
    before = jar.read_bytes()
    if mode == 'package-removes-jar':
        jar.unlink()
    else:
        with zipfile.ZipFile(jar, 'w') as z:
            z.writestr('fixture.txt', 'rebuilt by stub packaging'.ljust(len('stub jar, not a product artifact')))
        after = jar.read_bytes()
        (root / 'jar-rebuild.json').write_text(json.dumps({'beforeSha256': hashlib.sha256(before).hexdigest(),
            'afterSha256': hashlib.sha256(after).hexdigest(), 'beforeBytes': len(before), 'afterBytes': len(after)}), encoding='utf-8')
    if mode == 'package-failure':
        print('STUB_PACKAGE_FAILURE'); sys.exit(9)
    for extension in ['exe', 'msi']:
        folder = root / 'apps/android/desktopApp/build/compose/binaries/main' / extension
        folder.mkdir(parents=True, exist_ok=True)
        (folder / ('fixture.' + extension)).write_bytes(b'stub package, not an installer')
print('STUB_GRADLE_OK')
'''


@unittest.skipUnless(os.name == "nt" and PWSH and JDK, "Requires Windows, pwsh 7 and JAVA_HOME")
class LocalGatesTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="shiti-gates-")
        self.addCleanup(self.temp.cleanup)
        self.home = Path(self.temp.name)
        self.repo = self.home / "source with spaces 中文"
        self.repo.mkdir()
        script_copy = self.repo / "scripts/run-local-gates.ps1"
        script_copy.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(SCRIPT, script_copy)
        self.assertEqual(hashlib.sha256(SCRIPT.read_bytes()).hexdigest(),
                         hashlib.sha256((self.repo / "scripts/run-local-gates.ps1").read_bytes()).hexdigest())
        for child in ("verify-fixtures", "check-pr", "check-boundaries"):
            self.put(f"scripts/{child}.ps1", "param([string]$BaseRef)\n"
                     f"if ($env:STUB_MODE -eq '{child}') {{ throw 'STUB_CHILD_FAILURE' }}\n"
                     "if ($BaseRef) { Write-Output \"BASE=$BaseRef\" }; Write-Output 'STUB_GATE_OK'\n")
        for rel in ("scripts/tests/test_release_version.py",
                    "scripts/check-release-version.py",
                    ".github/workflows/android-quality.yml"):
            target = self.repo / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / rel, target)
        self.put("apps/android/settings.gradle.kts", "// fixture\n")
        self.put("apps/android/shared/core/build.gradle.kts", "// fixture\n")
        self.put("apps/android/gradlew.bat", f'@echo off\r\n"{sys.executable}" "%~dp0..\\..\\gradle_stub.py" %*\r\nexit /b %errorlevel%\r\n')
        self.put("gradle_stub.py", STUB)
        self.put("modules.json", json.dumps(MODULES))
        self.put("test/native-parser-regression/tools/compare_regression.py", "print('cases=1 passed=1 failed=0')\n")
        self.put("test/native-parser-regression/run-external-regression.ps1", "Write-Output 'STUB_REGRESSION_OK'\n")
        (self.repo / "test/native-parser-regression/runner").mkdir(parents=True)
        self.sdk = self.home / "sdk"
        (self.sdk / "platforms/android-37.0").mkdir(parents=True)
        (self.sdk / "platforms/android-37.0/android.jar").touch()
        self.env = dict(os.environ, JAVA_HOME=JDK, ANDROID_HOME=str(self.sdk), ANDROID_SDK_ROOT=str(self.sdk),
                        SHITI_TEST_TMP="sentinel-shiti", TEMP=str(self.home), TMP=str(self.home),
                        SKIKO_RENDER_API="sentinel-render", SHITI_GRADLE="sentinel-gradle",
                        SHITI_REGRESSION_ACTUAL_DIR="sentinel-parser", PYTHONIOENCODING="utf-8")
        self.env.pop("GITHUB_EVENT_NAME", None)
        self.env.pop("PR_TITLE", None)
        self.git("init", "--quiet")
        self.write_package_metadata("0.9.25", 250)
        self.git("-c", "user.name=Gate Test", "-c", "user.email=gate@example.invalid", "add", ".")
        self.git("-c", "user.name=Gate Test", "-c", "user.email=gate@example.invalid", "commit", "--quiet", "-m", "fixture released package")
        self.released_ref = "v0.9.25-native"
        self.git("tag", self.released_ref)
        self.write_package_metadata("0.9.26", 260)
        self.git("add", "--", "apps/android/app/build.gradle.kts", "apps/android/desktopApp/build.gradle.kts")
        self.git("-c", "user.name=Gate Test", "-c", "user.email=gate@example.invalid", "commit", "--quiet", "-m", "fixture candidate package")
        self.base = self.git("rev-parse", "HEAD").strip()

    def write_package_metadata(self, version, code):
        self.put("apps/android/app/build.gradle.kts",
                 "android {\n"
                 "    defaultConfig {\n"
                 f"        versionCode = {code}\n"
                 f'        versionName = when {{ else -> "{version}" }}\n'
                 "    }\n"
                 "}\n")
        self.put("apps/android/desktopApp/build.gradle.kts",
                 f'val desktopPackageVersion = "{version}"\n')

    def put(self, rel, text):
        file = self.repo / rel
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding="utf-8", newline="")
        return file

    def git(self, *args):
        result = subprocess.run(["git", "-C", str(self.repo), *args], capture_output=True, text=True, encoding="utf-8")
        self.assertEqual(0, result.returncode, result.stderr)
        return result.stdout

    def run_gates(self, *args, mode="", base=None, source=None):
        # The wrapper verifies restoration after both success and a terminating error.
        wrapper = self.home / "caller.ps1"
        escaped = lambda value: "'" + str(value).replace("'", "''") + "'"
        arguments = " ".join(arg if arg in ("-Fresh", "-Offline", "-Packaging") else escaped(arg) for arg in args)
        if "-Packaging" in args:
            arguments += f" -ReleasedRef {escaped(self.released_ref)}"
        command = (f"& {escaped(self.repo / 'scripts/run-local-gates.ps1')} -BaseRef {escaped(base or self.base)} "
                   + (f"-SourceRoot {escaped(source)} " if source else "") + arguments)
        wrapper.write_text("$before = (Get-Location).Path\n$code = 0\ntry { " + command + " } catch { Write-Output $_; $code = 1 }\n"
                           "$result = @{ cwd = (Get-Location).Path; before = $before; code = $code; env = @{} }\n"
                           "foreach ($n in @('SHITI_TEST_TMP','TEMP','TMP','SKIKO_RENDER_API','SHITI_GRADLE','SHITI_REGRESSION_ACTUAL_DIR','ANDROID_HOME','ANDROID_SDK_ROOT','GIT_OPTIONAL_LOCKS')) { $result.env[$n] = [Environment]::GetEnvironmentVariable($n) }\n"
                           f"[IO.File]::WriteAllText({escaped(self.home / 'caller.json')}, ($result | ConvertTo-Json -Depth 5), [Text.UTF8Encoding]::new($false))\nexit $code\n", encoding="utf-8")
        result = subprocess.run([PWSH, "-NoLogo", "-NoProfile", "-File", str(wrapper)],
                                cwd=self.home, env=dict(self.env, STUB_MODE=mode), capture_output=True,
                                text=True, encoding="utf-8", errors="replace", timeout=90)
        self.output = result.stdout + result.stderr
        self.caller = json.loads((self.home / "caller.json").read_text(encoding="utf-8-sig"))
        paths = list((self.repo / ".reports/drafts/refactor-validation").glob("*/status.json"))
        self.status_path = max(paths, key=lambda p: p.stat().st_mtime_ns) if paths else None
        self.status = json.loads(self.status_path.read_text(encoding="utf-8-sig")) if paths else None
        return result

    def assert_restored(self):
        self.assertEqual(self.caller["before"], self.caller["cwd"])
        for name, value in self.caller["env"].items():
            self.assertEqual(self.env.get(name), value, name)

    def assert_failed(self, result):
        self.assertNotEqual(0, result.returncode, self.output)
        self.assertNotIn("全部门禁通过", self.output)
        if self.status is not None:
            self.assertEqual("Failed", self.status["status"])
        self.assert_restored()

    def test_success_records_modules_tasks_hashes_and_restores_environment(self):
        result = self.run_gates("-Offline")
        self.assertEqual(0, result.returncode, self.output)
        self.assertIsNotNone(self.status, self.output)
        self.assertEqual("Passed", self.status["status"])
        self.assertEqual(self.base, self.status["mergeBase"])
        self.assertEqual(18, self.status["tests"]["total"])
        self.assertEqual(9, len(self.status["tests"]["modules"]))
        self.assertEqual("NotRequested", self.status["packaging"])
        for file in ("tests.txt", "apk-sha256.txt", "desktop-jar-sha256.txt"):
            self.assertTrue((self.status_path.parent / file).is_file(), file)
        self.assertTrue(all(row["status"] == "Passed" for row in self.status["gates"]))
        calls = [json.loads(line) for line in (self.repo / "calls.jsonl").read_text().splitlines()]
        all_args = [arg for call in calls for arg in call["args"]]
        for task in (":app:lintNativeDebug", ":app:lintNativeRelease", ":app:assembleNativeDebug", ":app:assembleNativeRelease", ":desktopApp:jar"):
            self.assertIn(task, all_args)
        self.assertTrue(all("--offline" in call["args"] for call in calls))
        self.assertTrue(all(str(self.repo) in call["tmp"] for call in calls))
        self.assert_restored()

        # The standard SDK folder name is supported in addition to android-37.0.
        dotted_api = self.sdk / "platforms/android-37.0/android.jar"
        dotted_api.unlink()
        dotted_api.parent.rmdir()
        standard_api = self.sdk / "platforms/android-37"
        standard_api.mkdir(parents=True)
        (standard_api / "android.jar").touch()
        standard_result = self.run_gates("-Offline")
        self.assertEqual(0, standard_result.returncode, self.output)

    def test_api34_alone_is_rejected_before_gradle(self):
        api37 = self.sdk / "platforms/android-37.0/android.jar"
        api37.unlink()
        api37.parent.rmdir()
        api34 = self.sdk / "platforms/android-34"
        api34.mkdir(parents=True)
        (api34 / "android.jar").touch()
        self.assert_failed(self.run_gates("-Offline"))
        self.assertIn("缺少 Android API 37 SDK", self.output)
        self.assertFalse((self.repo / "calls.jsonl").exists())

    def test_fresh_is_forwarded_to_every_gradle_invocation(self):
        result = self.run_gates("-Fresh", "-Offline")
        self.assertEqual(0, result.returncode, self.output)
        calls = [json.loads(line) for line in (self.repo / "calls.jsonl").read_text().splitlines()]
        self.assertTrue(all("--rerun-tasks" in call["args"] and "--no-build-cache" in call["args"] for call in calls))
        self.assertTrue(self.status["fresh"])
        self.assertTrue(all(row["reusedXml"] == 0 for row in self.status["tests"]["modules"]))

    def use_packaging_tools(self):
        wix = os.environ.get("SHITI_TEST_WIX") or os.environ.get("WIX_PATH")
        if not wix:
            candle = shutil.which("candle.exe")
            wix = str(Path(candle).parent) if candle else ""
        if not wix or not all((Path(wix) / name).is_file() for name in ("candle.exe", "light.exe")):
            self.skipTest("Requires installed WiX 3 metadata; set SHITI_TEST_WIX")
        self.env["PATH"] = str(wix) + os.pathsep + self.env["PATH"]

    def test_packaging_hashes_match_jar_rebuilt_by_packaging(self):
        self.use_packaging_tools()
        result = self.run_gates("-Fresh", "-Offline", "-Packaging")
        self.assertEqual(0, result.returncode, self.output)
        self.assertEqual("Passed", self.status["status"])
        jar = self.repo / "apps/android/desktopApp/build/libs/desktopApp.jar"
        self.assertIn(b"rebuilt by stub packaging", jar.read_bytes())
        rebuilt = json.loads((self.repo / "jar-rebuild.json").read_text(encoding="utf-8"))
        self.assertEqual(rebuilt["beforeBytes"], rebuilt["afterBytes"])
        self.assertNotEqual(rebuilt["beforeSha256"], rebuilt["afterSha256"])
        self.assertEqual(rebuilt["afterSha256"], hashlib.sha256(jar.read_bytes()).hexdigest())
        manifest = self.status_path.parent / "desktop-jar-sha256.txt"
        recorded_hash, recorded_path, recorded_size = manifest.read_text(encoding="utf-8").split("  ")
        self.assertEqual(hashlib.sha256(jar.read_bytes()).hexdigest(), recorded_hash.lower())
        self.assertEqual(jar.resolve(), Path(recorded_path).resolve())
        self.assertEqual(f"bytes={jar.stat().st_size}", recorded_size)
        names = [row["name"] for row in self.status["gates"]]
        self.assertLess(names.index("Windows-packages"), names.index("Artifact-evidence"))
        self.assert_restored()

    def test_packaging_cannot_pass_when_rebuilt_jar_is_missing(self):
        self.use_packaging_tools()
        self.assert_failed(self.run_gates("-Fresh", "-Packaging", mode="package-removes-jar"))
        evidence = next(row for row in self.status["gates"] if row["name"] == "Artifact-evidence")
        self.assertEqual("Failed", evidence["status"])

    def test_packaging_failure_does_not_publish_final_jar_hashes(self):
        self.use_packaging_tools()
        self.assert_failed(self.run_gates("-Packaging", mode="package-failure"))
        self.assertIn("STUB_PACKAGE_FAILURE", self.output)
        self.assertFalse((self.status_path.parent / "desktop-jar-sha256.txt").exists())

    def test_native_failure_stops_before_tests_and_keeps_failed_log(self):
        result = self.run_gates(mode="native-failure")
        self.assert_failed(result)
        self.assertIsNotNone(self.status, self.output)
        self.assertIn("7", self.status["failure"])
        log_text = "".join(p.read_text(encoding="utf-8-sig") for p in self.status_path.parent.glob("*.log"))
        self.assertIn("STUB_NATIVE_FAILURE", log_text)
        self.assertFalse(any("Tests" in row["name"] for row in self.status["gates"]))

    def test_child_throw_is_attributed_and_stops_before_gradle(self):
        self.assert_failed(self.run_gates(mode="verify-fixtures"))
        self.assertIsNotNone(self.status, self.output)
        self.assertIn("STUB_CHILD_FAILURE", "".join(p.read_text(encoding="utf-8-sig") for p in self.status_path.parent.glob("*.log")))
        self.assertFalse((self.repo / "calls.jsonl").exists())

    def test_invalid_base_is_rejected_before_any_gradle(self):
        self.assert_failed(self.run_gates(base="no-such-ref"))
        self.assertFalse((self.repo / "calls.jsonl").exists())

    def test_other_worktree_is_rejected_before_writing_reports(self):
        other = self.home / "other-worktree"
        self.git("worktree", "add", "--detach", str(other), "HEAD")
        self.assert_failed(self.run_gates(source=other))
        self.assertFalse((other / ".reports").exists())
        self.assertFalse((self.repo / ".reports").exists())

    def test_nested_directory_is_rejected_before_writing_reports(self):
        nested = self.repo / "nested"
        for rel in ("apps/android/gradlew.bat", "apps/android/settings.gradle.kts", "apps/android/shared/core/build.gradle.kts"):
            target = nested / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(self.repo / rel, target)
        self.assert_failed(self.run_gates(source=nested))
        self.assertFalse((nested / ".reports").exists())
        self.assertFalse((self.repo / ".reports").exists())

    def test_unset_environment_is_restored_as_unset(self):
        for name in ("SHITI_TEST_TMP", "SHITI_GRADLE", "SHITI_REGRESSION_ACTUAL_DIR", "SKIKO_RENDER_API", "ANDROID_SDK_ROOT"):
            self.env.pop(name, None)
        result = self.run_gates("-Offline")
        self.assertEqual(0, result.returncode, self.output)
        self.assert_restored()

    def test_child_exit_propagates_nonzero_and_keeps_evidence(self):
        self.put("scripts/verify-fixtures.ps1", "Write-Output 'STUB_CHILD_EXIT'; exit 9\n")
        self.assert_failed(self.run_gates())
        self.assertIsNotNone(self.status, self.output)
        self.assertIn("9", self.status["failure"])
        self.assertFalse((self.repo / "calls.jsonl").exists())

    def test_malformed_xml_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="malformed-xml"))
        self.assertIsNotNone(self.status, self.output)
        self.assertTrue(self.status["failure"])

    def test_packaging_missing_tools_fails_without_starting_gradle(self):
        self.env["PATH"] = os.pathsep.join(part for part in self.env["PATH"].split(os.pathsep)
                                           if not any((Path(part) / tool).is_file() for tool in ("candle.exe", "light.exe")))
        self.assert_failed(self.run_gates("-Packaging"))
        self.assertIsNotNone(self.status, self.output)
        self.assertEqual("Requested", self.status["packaging"])
        self.assertFalse((self.repo / "calls.jsonl").exists())

    def test_missing_xml_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="missing-xml"))

    def test_zero_test_suite_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="zero-tests"))

    def test_failed_xml_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="failed-xml"))

    def test_fresh_rejects_old_xml(self):
        self.assert_failed(self.run_gates("-Fresh", mode="old-xml"))

    def test_fresh_rejects_cached_test_tasks(self):
        self.assert_failed(self.run_gates("-Fresh", mode="cached"))

    def test_normal_mode_marks_reused_xml(self):
        result = self.run_gates(mode="old-xml")
        self.assertEqual(0, result.returncode, self.output)
        self.assertIsNotNone(self.status, self.output)
        self.assertTrue(all(row["reusedXml"] == 1 for row in self.status["tests"]["modules"]))

    def test_missing_apk_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="missing-apk"))

    def test_missing_desktop_jar_cannot_pass(self):
        self.assert_failed(self.run_gates(mode="missing-jar"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
