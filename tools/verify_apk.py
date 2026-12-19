"""Verify Chaiciji's standalone, signed release using local Android SDK tools."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import os
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
PACKAGE = "com.chaiciji.app"
TOOLS = "35.0.1"


def require(condition, error):
    if not condition:
        raise ValueError(error)


def verify(apk, sdk, expected, debug=False):
    binary = sdk / "build-tools" / TOOLS
    package = PACKAGE + (".debug" if debug else "")

    def run(tool, *args):
        ext = (".bat" if tool == "apksigner" else ".exe") if os.name == "nt" else ""
        return subprocess.check_output([str(binary / (tool + ext)), *args, str(apk)],
                                       encoding="utf8", errors="replace")

    signing = run("apksigner", "verify", "--verbose", "--print-certs")
    digest = re.search(r"Signer #1 certificate SHA-256 digest: ([a-f0-9]+)", signing)
    require(digest and "Number of signers: 1" in signing, "Invalid signer")
    require(re.search(r"Verified using v[23] scheme .*: true", signing), "APK signature missing")
    if expected:
        require(digest[1].lower() == expected.lower(), "Signing certificate changed")
    run("zipalign", "-c", "-P", "16", "4")
    permissions = run("aapt2", "dump", "permissions")
    used = set(re.findall(r"uses-permission(?:-sdk-\d+)?: name='([^']+)'", permissions))
    require("android.permission.VIBRATE" in used, "Missing vibration permission")
    require(used <= {"android.permission.VIBRATE", package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"},
            "Unexpected permission: " + repr(used))
    badging = run("aapt2", "dump", "badging")
    for marker in ["package: name='" + package + "'", "minSdkVersion:'31'",
                   "targetSdkVersion:'35'", "launchable-activity: name='" + PACKAGE + ".MainActivity'"]:
        require(marker in badging, "Missing " + marker)
    require(("application-debuggable" in badging) == debug, "Debuggable flag does not match the requested build")
    with zipfile.ZipFile(apk) as z:
        require(z.testzip() is None, "APK ZIP CRC failure")
        for name in ["cet.sqlite", "cet.sha256", "credits.txt"]:
            require(z.read("assets/" + name) == (ASSETS/name).read_bytes(),
                    "Mismatched APK asset: " + name)
        require(sha256(z.read("assets/cet.sqlite")).hexdigest() ==
                z.read("assets/cet.sha256").decode("ascii").strip(), "Bad embedded lexicon digest")
        require(not any(s.endswith(".so") for s in z.namelist()), "Unexpected native dependency")
    print("Permissions", *sorted(used))
    print("Signer certificate SHA-256", digest[1])
    print("APK SHA-256", sha256(apk.read_bytes()).hexdigest())
    print("OK: signature, alignment, Android 12+, manifest allowlist, packaged offline assets")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--cert", help="optional expected signing certificate SHA-256")
    parser.add_argument("--debug", action="store_true", help="verify the separate .debug build")
    parser.add_argument("--sdk", type=Path, default=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT"))
    args = parser.parse_args()
    if args.sdk is None:
        parser.error("Set ANDROID_HOME or pass --sdk")
    verify(args.apk.resolve(), args.sdk.resolve(), args.cert, args.debug)
