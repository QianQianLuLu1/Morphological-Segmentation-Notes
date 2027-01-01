"""One command for local checks and complete, isolated Android regression runs."""
import argparse
from collections import Counter
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from time import monotonic
import xml.etree.ElementTree as ET

if __package__:
    from .acceptance_device import emulator, digest
    from .verify_apk import CURRENT_VERSION
else:
    from acceptance_device import emulator, digest
    from verify_apk import CURRENT_VERSION

# Windows CMake can mis-handle non-ASCII checkout paths. A caller may provide
# an ASCII drive mapping without changing the project files or copying data.
ROOT = Path(os.environ.get("CHAICIJI_ROOT", Path(__file__).resolve().parents[1]))
BUILD = ROOT / "app/build"
APP = BUILD / "outputs/apk/debug/app-debug.apk"
TEST = BUILD / "outputs/apk/androidTest/debug/app-debug-androidTest.apk"


def java_cases(source):
    """Enumerate this project's JUnit 4 tests. Reject ambiguous or unsupported cases."""
    names = set()
    for java in source.rglob("*.java"):
        code = java.read_text(encoding="utf8")
        annotations = re.findall(r"@Test\b", code)
        if not annotations:
            continue
        methods = re.findall(r"@Test(?:\s*\([^)]*\))?\s+public\s+void\s+(\w+)\s*\(", code)
        package = re.search(r"\bpackage\s+([\w.]+);", code)
        if not package or len(methods) != len(annotations):
            raise ValueError(f"无法从 {java.name} 识别所有 @Test")
        for method in methods:
            name = f"{package[1]}.{java.stem}#{method}"
            if name in names:
                raise ValueError(f"重复的测试名 {name}")
            names.add(name)
    if not names:
        raise ValueError(f"没有找到测试 {source}")
    return names


def check_names(actual, expected):
    if not expected or Counter(actual) != Counter(expected):
        failed = (set(expected) ^ set(actual)) | {n for n, c in Counter(actual).items() if c > 1}
        raise ValueError("测试清单不一致 " + ", ".join(sorted(failed)[:5]))


def android_results(raw, expected):
    """adb can exit successfully on a failed, skipped or truncated instrumentation run."""
    finished, fields, active = [], {}, None
    for line in raw.splitlines():
        field = re.fullmatch(r"INSTRUMENTATION_STATUS: (class|test|numtests|current)=(.*)", line)
        if field:
            fields[field[1]] = field[2]
        if not line.startswith("INSTRUMENTATION_STATUS_CODE:"):
            continue
        method = fields.get("class", "") + "#" + fields.get("test", "")
        status = line.split(":", 1)[1].strip()
        if status not in ("0", "1"):
            raise ValueError(f"{method} 失败或跳过，状态码 {status}")
        if (fields.get("current") != str(len(finished) + 1)
                or fields.get("numtests") != str(len(expected)) or method not in expected):
            raise ValueError(f"设备测试顺序、数量或方法异常 {method}")
        if status == "1" and active is None:
            active = method
        elif status == "0" and method == active:
            finished.append(method)
            active = None
        else:
            raise ValueError(f"缺少对应的开始或结束记录 {method}")
        fields = {}
    check_names(finished, expected)
    if (active or fields or not raw.rstrip().endswith("INSTRUMENTATION_CODE: -1")
            or f"OK ({len(expected)} tests)" not in raw.splitlines()):
        raise ValueError("设备回归没有正常结束")
    return finished


def junit_results(folder, expected):
    methods = []
    for path in folder.glob("TEST-*.xml"):
        suite = ET.parse(path).getroot()
        tests = suite.findall("testcase")
        if (int(suite.get("tests", "-1")) != len(tests)
                or any(suite.get(k) != "0" for k in ("errors", "failures", "skipped"))):
            raise ValueError(f"JVM 测试失败、跳过或报告不完整 {path.name}")
        for item in tests:
            if any(item.find(k) is not None for k in ("error", "failure", "skipped")):
                raise ValueError(f"JVM 测试未通过 {item.get('name')}")
            methods.append(item.get("classname") + "#" + item.get("name"))
    check_names(methods, expected)
    return sorted(methods)


def python_count(output):
    match = re.search(r"^Ran ([1-9]\d*) tests? in [\d.]+s\s+OK\s*$", output, re.M)
    if not match:
        raise ValueError("Python 测试缺失、跳过或未通过")
    return int(match[1])


class Run:
    def __init__(self, mode):
        now = datetime.now(timezone.utc)
        self.folder = ROOT / "build/acceptance" / now.strftime("%Y%m%d-%H%M%S-%f")
        self.folder.mkdir(parents=True)
        self.start = monotonic()
        self.report = dict(started=now.isoformat(), mode=mode, status="RUNNING", steps=[])
        self.save()
        print(self.folder, flush=True)

    def save(self):
        self.report["seconds"] = round(monotonic() - self.start, 2)
        target = self.folder / "report.json"
        tmp = target.with_suffix(".tmp")
        tmp.write_text(json.dumps(self.report, indent=2, ensure_ascii=False) + "\n", encoding="utf8")
        tmp.replace(target)

    def step(self, name, action):
        start = monotonic()
        item = dict(name=name, status="RUNNING")
        self.report["steps"].append(item)
        self.save()
        print(f"开始 {name}", flush=True)
        try:
            details = action()
            result = {"passed": len(details)} if isinstance(details, list) else details
            item.update(status="PASS", **(result or {}))
            return details
        except Exception as error:
            item.update(status="FAIL", error=str(error))
            raise
        finally:
            item["seconds"] = round(monotonic() - start, 2)
            self.save()
            print(item, flush=True)

    def command(self, name, args):
        log = self.folder / (name + ".txt")
        with log.open("wb") as out:
            result = subprocess.run(args, cwd=ROOT, stdout=out, stderr=subprocess.STDOUT,
                                    timeout=1800, env={**os.environ, "PYTHONUTF8": "1"})
        if result.returncode:
            raise ValueError(f"{name} 退出码 {result.returncode}，详见 {log.name}")
        return log.read_text(encoding="utf8", errors="replace")

    def local(self, options):
        wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
        tasks = [str(ROOT / wrapper), "--console=plain", "--max-workers=2"]
        if options.offline:
            tasks.append("--offline")
        tasks += [":app:assembleDebug", ":app:assembleDebugAndroidTest",
                  ":app:testDebugUnitTest", ":app:lintDebug"]
        self.command("gradle", tasks)
        jvm = junit_results(BUILD / "test-results/testDebugUnitTest", java_cases(ROOT / "app/src/test/java"))
        if (BUILD / "reports/lint-results-debug.txt").read_text(encoding="utf8").strip() != "No issues found.":
            raise ValueError("Android Lint 有未解决的问题，详见 app/build/reports/lint-results-debug.txt")
        self.report["jvm"] = jvm
        self.report["apk_sha256"] = digest(APP)
        self.report["test_apk_sha256"] = digest(TEST)
        return dict(passed=len(jvm), lint="OK")

    def run(self, options, apis):
        python = [sys.executable, "-B"]
        self.step("Gradle / JVM / Lint", lambda: self.local(options))

        def python_tests():
            log = self.command("python", python + ["-m", "unittest", "discover", "-v", "-s", "tools"])
            return dict(passed=python_count(log))

        def assets():
            self.command("lexicon", python + ["tools/build_lexicon.py", "--verify"])
            verify = python + ["tools/verify_apk.py", "--debug"]
            log = self.command("apk", verify + [str(APP)])
            if "Version " + CURRENT_VERSION not in log.splitlines():
                raise ValueError(f"本次构建的 APK 应为 {CURRENT_VERSION}")
            signer = re.search(r"Signer certificate SHA-256 ([a-f0-9]{64})", log)
            if not signer or self.report["apk_sha256"] not in log:
                raise ValueError("已校验的 APK 和构建结果不一致")
            if options.upgrade_from:
                old = self.command("previous-apk", verify + ["--cert", signer[1], str(options.upgrade_from)])
                if "Version 1.6.0" not in old.splitlines():
                    raise ValueError("覆盖升级样本需使用同签名的 1.6.0 调试 APK")
                self.report["previous_sha256"] = digest(options.upgrade_from)
            return dict(certificate=signer[1], version=CURRENT_VERSION)

        self.step("Python", python_tests)
        self.step("词库和 APK", assets)
        if apis:
            expected = java_cases(ROOT / "app/src/androidTest/java")
            for api in apis:
                def device_suite():
                    with emulator(api, self.folder, options.gpu) as device:
                        result = device.run(APP, TEST, options.upgrade_from, self.report)
                        methods = android_results(result, expected)
                        self.report[f"api{api}"] = methods
                        return dict(passed=len(methods), daily="PASS",
                                    upgrade="PASS" if options.upgrade_from else "未指定旧版")
                self.step(f"Android API {api}", device_suite)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    scope = parser.add_mutually_exclusive_group()
    scope.add_argument("--local", action="store_true", help="只做本机构建、测试和资源检查")
    scope.add_argument("--api", type=int, choices=[31, 35], help="仅在指定 API 上跑设备测试，默认依次运行 31 和 35")
    parser.add_argument("--offline", action="store_true", help="使用缓存的 Gradle 依赖")
    parser.add_argument("--gpu", choices=["auto", "host", "swiftshader"], default="swiftshader",
                        help="模拟器图形后端，默认使用软件渲染以避免无窗口测试中的显卡缓冲区崩溃")
    parser.add_argument("--upgrade-from", type=Path, help="附加同签名的 1.6.0 调试版覆盖安装检查")
    options = parser.parse_args()
    if options.upgrade_from:
        if options.local or not options.upgrade_from.is_file():
            parser.error("--upgrade-from 需要有效的 APK 路径和设备测试")
        options.upgrade_from = options.upgrade_from.resolve()
    apis = [] if options.local else [options.api] if options.api else [31, 35]
    run = Run("local" if not apis else "api" + "+".join(map(str, apis)))
    try:
        run.run(options, apis)
    except (Exception, KeyboardInterrupt) as error:
        run.report.update(status="FAIL", error=str(error) or "验收中断")
    else:
        run.report.update(status="PASS")
    run.save()
    print(run.report["status"], run.report["mode"], run.folder / "report.json")
    return 0 if run.report["status"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
