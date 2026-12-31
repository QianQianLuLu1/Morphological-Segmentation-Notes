"""Android acceptance checks only on a fresh emulator created by this process."""
from contextlib import closing, contextmanager
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import sqlite3
import subprocess
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET

PACKAGE = "com.chaiciji.app.debug"
ACTIVITY = PACKAGE + "/com.chaiciji.app.MainActivity"
BACKUP = Path(__file__).resolve().parents[1] / "app/src/main/java/com/chaiciji/app/Backup.java"


def digest(path):
    with path.open("rb") as src:
        return hashlib.file_digest(src, "sha256").hexdigest()


def confirm_device(serial, name, actual, api):
    if (not re.fullmatch(r"emulator-\d+", serial)
            or not re.fullmatch(r"ccj_test_(31|35)_[a-f0-9]{8}", name)
            or not actual.splitlines() or actual.splitlines()[0].strip() != name
            or name.split("_")[2] != api.strip()):
        raise ValueError("设备身份不匹配，已停止操作")


def free_port():
    for port in range(5580, 5682, 2):
        with socket.socket() as console, socket.socket() as adb:
            try:
                console.bind(("127.0.0.1", port))
                adb.bind(("127.0.0.1", port + 1))
                return port
            except OSError:
                continue
    raise ValueError("没有空闲的模拟器端口")


@contextmanager
def emulator(api, folder, gpu):
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ".").resolve()
    suffix = ".exe" if os.name == "nt" else ""
    exe = sdk / "emulator" / ("emulator" + suffix)
    adb = sdk / "platform-tools" / ("adb" + suffix)
    image = Path(f"system-images/android-{api}/default/x86_64")
    for path in (exe, adb, sdk / image / "system.img"):
        if not path.is_file():
            raise ValueError(f"缺少 Android SDK 组件 {path}")
    port = free_port()
    name = f"ccj_test_{api}_{uuid.uuid4().hex[:8]}"
    width, height = {31: (720, 1520), 35: (810, 1800)}[api]
    out = folder / f"api{api}"
    out.mkdir()
    # No use of a user AVD, Android Studio's AVD directory, or adb's default device.
    with tempfile.TemporaryDirectory(prefix="ccj-test-") as temp:
        home = Path(temp)
        avd = home / (name + ".avd")
        avd.mkdir()
        (home / (name + ".ini")).write_text(
            f"avd.ini.encoding=UTF-8\npath={avd}\ntarget=android-{api}\n", encoding="utf8")
        (avd / "config.ini").write_text(
            f"abi.type=x86_64\nhw.cpu.arch=x86_64\nimage.sysdir.1={image}{os.sep}\n"
            f"hw.lcd.width={width}\nhw.lcd.height={height}\nhw.lcd.density=320\nhw.lcd.vsync=60\n"
            "hw.keyboard=no\nhw.mainKeys=no\nhw.audioInput=no\nhw.audioOutput=yes\n"
            "hw.cpu.ncore=2\nhw.ramSize=1900M\nvm.heapSize=228M\ndisk.dataPartition.size=4096M\n"
            "hw.sdCard=yes\nsdcard.size=512M\nshowDeviceFrame=no\ntag.id=default\n", encoding="utf8")
        args = [str(exe), "-avd", name, "-port", str(port), "-no-window", "-no-snapshot",
                "-no-boot-anim", "-no-metrics", "-gpu", gpu, "-feature", "-Vulkan",
                "-camera-back", "none", "-camera-front", "none", "-cores", "2", "-memory", "1900"]
        device = Device(adb, port, name, api, out, home)
        with (out / "emulator.log").open("wb") as log:
            process = subprocess.Popen(args, env={**os.environ, "ANDROID_AVD_HOME": temp}, stdout=log,
                                       stderr=subprocess.STDOUT, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
            try:
                device.boot(process)
                yield device
            finally:
                if process.poll() is None:
                    try:
                        device.verify()
                        device.call("emu", "kill", timeout=10)
                        process.wait(timeout=30)
                    except (ValueError, subprocess.SubprocessError):
                        # Only the child launched above can be terminated here.
                        process.kill()
                        process.wait(timeout=30)


class Device:
    def __init__(self, adb, port, name, api, out, temp):
        self.serial = f"emulator-{port}"
        self.cmd = [str(adb), "-s", self.serial]
        self.name, self.api, self.out, self.temp = name, api, out, temp

    def raw(self, *args, timeout=90):
        return subprocess.check_output([*self.cmd, *map(str, args)], stderr=subprocess.PIPE, timeout=timeout)

    def call(self, *args, **kwargs):
        return self.raw(*args, **kwargs).decode("utf8", "replace").strip()

    def shell(self, *args):
        return self.call("shell", *args)

    def verify(self):
        confirm_device(self.serial, self.name, self.call("emu", "avd", "name", timeout=10),
                       self.call("shell", "getprop", "ro.build.version.sdk", timeout=10))

    def boot(self, process):
        end = time.monotonic() + 240
        while time.monotonic() < end:
            if process.poll() is not None:
                raise ValueError(f"模拟器退出 {process.returncode}，详见 api{self.api}/emulator.log")
            try:
                if self.call("shell", "getprop", "sys.boot_completed", timeout=6) == "1":
                    self.verify()
                    return
            except subprocess.SubprocessError:
                pass
            time.sleep(2)
        raise ValueError("模拟器启动超时")

    def offline(self):
        if (self.shell("settings get global airplane_mode_on") != "1"
                or "Active default network: none" not in self.shell("dumpsys -t 40 connectivity")):
            raise ValueError("未能确认模拟器离线")

    def install(self, apk, expected, package=PACKAGE):
        self.verify()
        if "Success" not in self.call("install", "-r", apk, timeout=420):
            raise ValueError(f"{apk.name} 安装失败")
        self.check_installed(package, expected)

    def check_installed(self, package, expected):
        path = self.shell("pm", "path", package).removeprefix("package:")
        if (not re.fullmatch(r"/data/app/[\w./=~+-]+/base\.apk", path)
                or self.shell("sha256sum", path).split()[0] != expected):
            raise ValueError(f"{package} 与本次构建的 APK 摘要不符")

    def launch(self):
        if "Status: ok" not in self.shell("am", "start", "-W", "-n", ACTIVITY):
            raise ValueError("启动应用失败")
        time.sleep(0.8)

    def views(self, *labels):
        """Look up text and accessible names, never replay device-specific tap coordinates."""
        for _ in range(5):
            xml = self.call("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<?xml" in xml and "</hierarchy>" in xml:
                xml = xml[xml.index("<?xml"):xml.index("</hierarchy>") + 12]
                nodes = ET.fromstring(xml)
                result = {}
                for node in nodes.iter("node"):
                    if node.get("package") != PACKAGE:
                        continue
                    for key in ("text", "content-desc"):
                        if node.get(key):
                            result[node.get(key)] = tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))
                if all(label in result for label in labels):
                    return result
            time.sleep(0.45)
        (self.out / "failure.xml").write_text(xml, encoding="utf8")
        raise ValueError("未找到控件 " + "、".join(labels))

    def tap(self, label):
        left, top, right, bottom = self.views(label)[label]
        self.shell("input", "tap", (left + right) // 2, (top + bottom) // 2)
        time.sleep(0.6)

    def capture(self, name):
        image = self.raw("exec-out", "screencap", "-p")
        if not image.startswith(b"\x89PNG\r\n\x1a\n"):
            raise ValueError("截屏失败")
        (self.out / (name + ".png")).write_bytes(image)

    def snapshot(self, tag):
        self.shell("am", "force-stop", PACKAGE)
        folder = self.temp / tag
        folder.mkdir()
        files = self.shell("run-as", PACKAGE, "ls", "databases").splitlines()
        for entry in ("learning.db", "learning.db-wal", "learning.db-shm"):
            if entry in files:
                (folder / entry).write_bytes(self.raw("exec-out", "run-as", PACKAGE, "cat", "databases/" + entry))
        tables = re.findall(r'new Table\("([a-z_]+)",', BACKUP.read_text(encoding="utf8"))
        if len(tables) != 33 or len(set(tables)) != 33 or tables[-1] != "custom_priority":
            raise ValueError("备份表结构发生变化，请同步升级校验规则")
        rows = {}
        with closing(sqlite3.connect(folder / "learning.db")) as db:
            if (db.execute("PRAGMA integrity_check").fetchall() != [("ok",)]
                    or db.execute("PRAGMA foreign_key_check").fetchall()):
                raise ValueError("学习库完整性检查失败")
            expected_version = 6 if tag == "previous" else 8
            if db.execute("PRAGMA user_version").fetchone()[0] != expected_version:
                raise ValueError(f"学习库应为版本 {expected_version}")
            if tag != "previous":
                # A fresh install and an upgrade must both remain unlinked until the user opts in.
                if (db.execute("SELECT folder,custom,paused FROM sync_meta").fetchall() != [("", 0, 0)]
                        or db.execute("SELECT 1 FROM sync_batches LIMIT 1").fetchone()):
                    raise ValueError("未经授权出现了同步配置或批次")
            for table in tables:
                # A database from 1.6.0 has no user-book queue. It must start empty after migration.
                if tag == "previous" and table == "custom_priority":
                    values = []
                else:
                    values = db.execute(f"SELECT * FROM {table} ORDER BY rowid").fetchall()
                rows[table] = dict(rows=len(values), sha256=hashlib.sha256(json.dumps(values).encode()).hexdigest())
        (self.out / (tag + ".json")).write_text(json.dumps(rows, indent=2), encoding="utf8")
        return rows

    def learn_one(self, legacy):
        self.launch()
        self.tap("自定义")
        self.shell("input", "text", "1")
        self.shell("input", "keyevent", "BACK")
        time.sleep(0.6)
        self.tap("开始学习")
        if not legacy:
            self.views("今天还需学 1 个新词", "新词 0 / 1", "开始今日学习")
            self.capture("home")
        self.tap("开始今日学习")
        self.views("今日学习", "记住了")
        self.tap("记住了")
        self.tap("跳过小测")
        self.views("今日总结", "今日已达标")
        self.tap("返回学习")
        self.views("我的词书")
        before = self.snapshot("previous" if legacy else "daily")
        if (any(before[t]["rows"] != 1 for t in ("collection", "reviews", "auto_packs", "progress", "achievements"))
                or before["answers"]["rows"]):
            raise ValueError("首次学习产生的记录不符合预期")
        return before

    def revisit(self, before, tag):
        self.launch()
        for _ in range(2):
            self.views("今日任务已完成", "新词 1 / 1", "回顾今日学习")
            self.tap("回顾今日学习")
            self.views("今日总结", "今日已达标")
            self.tap("返回学习")
        self.views("今日任务已完成", "新词 1 / 1")
        self.capture(tag)
        after = self.snapshot(tag)
        if before != after:
            raise ValueError(f"{tag} 后有表变化 " + ", ".join(k for k in before if before[k] != after[k]))

    def run(self, app, test, previous, report):
        self.verify()
        self.shell("settings put system screen_off_timeout 2147483647; settings put secure show_ime_with_hard_keyboard 1; "
                   "cmd connectivity airplane-mode enable; "
                   "svc wifi disable; svc data disable; settings put system accelerometer_rotation 0; "
                   "cmd media_session volume --stream 3 --set 0; input keyevent 82")
        self.offline()
        if previous:
            self.install(previous, report["previous_sha256"])
            before = self.learn_one(True)
        self.install(app, report["apk_sha256"])
        if previous:
            self.revisit(before, "upgraded")
            self.clear()
        self.revisit(self.learn_one(False), "revisited")
        self.clear()
        self.install(test, report["test_apk_sha256"], PACKAGE + ".test")
        if self.api >= 33:
            self.shell("pm", "grant", PACKAGE, "android.permission.POST_NOTIFICATIONS")
        log = self.out / "instrumentation.txt"
        with log.open("wb") as target:
            subprocess.run(self.cmd + ["shell", "am", "instrument", "--user", "0", "-w", "-r",
                           "-e", "motionProfile", "true", PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"],
                           stdout=target, stderr=subprocess.STDOUT, timeout=1800, check=True)
        self.offline()
        self.check_installed(PACKAGE, report["apk_sha256"])
        self.check_installed(PACKAGE + ".test", report["test_apk_sha256"])
        crashes = self.call("logcat", "-b", "crash", "-d")
        events = self.call("logcat", "-b", "events", "-d", "-s", "am_anr", "am_crash")
        if PACKAGE in crashes or PACKAGE in events:
            raise ValueError("检测到应用崩溃或无响应")
        return log.read_text(encoding="utf8")

    def clear(self):
        self.verify()
        if self.shell("pm", "clear", PACKAGE) != "Success":
            raise ValueError("无法清空临时模拟器内的调试数据")
