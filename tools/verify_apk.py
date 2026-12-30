"""Verify Chaiciji's standalone, signed release using local Android SDK tools."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import os
import re
import struct
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
PACKAGE = "com.chaiciji.app"
TOOLS = "35.0.1"
# Historical APKs are immutable. Verify their shipped bytes independently of the new assets.
V1_ASSETS = {
    "cet.sqlite": "89fee2686b909555a265d2b773ae0dd656ec54f5b1bc9befb4f106c3705c31eb",
    "cet.sha256": "61c063f9e46b6ac7312b20dc6c9e99943e5c308fd387092e84f67dd9e5d8e516",
    "credits.txt": "f9b4e613d821debfc3bc8707e0cc7c4a50d41906398908f2d31d01a9370619c0",
}
V101_ASSETS = {
    "cet.sqlite": "53c2aef87a8b67fa72b63a3847644c94dd1ca6b9db4809baa1a89b08ba807474",
    "cet.sha256": "d20cde4f80e037f25ef3cbce3d446ddbccb13a1b74e11a4f3916bf7ad7b83354",
    "credits.txt": "866bbd5da3014b52899b81097bea2820d3b2fb6cf4c099aff0fac052815525fc",
}
V110_ASSETS = {
    "cet.sqlite": "132c934e1d1fdc8005049847946994ae3966a6cf6a36c3d5d871243b23b7b2f0",
    "cet.sha256": "12cd22283fa3a09b027e32737e543395aa130d70b656e6e8966f11ee4eb3eccd",
    "credits.txt": "e8f2ed05add996c8a863cf0d7b8667cac3a35d9cadc66ff4c24e6fc21a377775",
}
V120_ASSETS = V110_ASSETS.copy()
V120_ASSETS["credits.txt"] = "e3d899b156ca363a61969c8e5935188eca9ef2504b542ecfdd4055ee0779ccd5"
V130_ASSETS = {
    "cet.sqlite": "d07f5137c142a887bbd304f0bc5985034d9a2ccba7d4743f40b913fef337c454",
    "cet.sha256": "725d6f4f092681369ab45f65cd78e0651aaa988ea3b795dca2ad0c02928d82b5",
    "credits.txt": "811492feafe93ff2f40838716479620fe01b9ef42ca963d6151640688e40f87c",
}
V140_ASSETS = {
    "cet.sqlite": "f7bf839d348d98d7ca588199956e88651f0a43d106359d8af14244f0375ab350",
    "cet.sha256": "00cdbf8cba5acfb8b071a822bbc4674f93bdf3560f5f8415773a01bbf72f29c3",
    "credits.txt": "dc0dad3d669713530c543a9baadc24ac3488f9a74b57f68972997859aeeef66d",
}
V150_ASSETS = {
    "cet.sqlite": "dc81b9f61073fc8ac5b91b006b3c55211c22dd2ee40aa7b12f1a58c42eac34e2",
    "cet.sha256": "26a9a78ef013f7b84e8dddddaa8070c0139a4ee02d3879a39b6a956387b092c7",
    "credits.txt": "05faa4c7c3eea9dda24e3f07f363c36e59613ae3a0706e90c8f3461c9f1d9ea5",
}
V160_ASSETS = {
    "cet.sqlite": "3407ef818e5fc4c61e37a2d6c43d63cc36509ddda9cb036636e3bce100db827f",
    "cet.sha256": "b262fb26dabb81ba487d78d1d6a65bc12e3e63dea864061cc4b44439e68e889a",
    "credits.txt": "349b3ec597c5e3982108f6ea37b49d8e3ac1cd0c129295145099933b9f03d043",
}
LEGAL_TEXTS = {
    "Creative Commons Legal Code\n\nCC0 1.0 Universal": "6d489af6292662d9e36d34ce49423784984a5f6e41d7b58f49b01264df59fa03",
    "Paternité - 2.0": "4d4b1942075e20c8d74ea44916a1b0edf065be02a206a2d232679297222fda8b",
}


def require(condition, error):
    if not condition:
        raise ValueError(error)


def verify_speech(z):
    manifest = Path(__file__).with_name("speech_assets.txt").read_text(encoding="utf8")
    expected = {name: digest for line in manifest.splitlines() if line and not line.startswith("#")
                for digest, name in [line.split()]}
    actual = {name for name in z.namelist() if name.endswith(".so") or name.startswith("assets/speech/")}
    require(actual == expected.keys(), f"Unexpected speech assets or ABIs: {actual ^ expected.keys()}")
    require(not any(n.lower().endswith((".mp3", ".wav", ".ogg")) for n in z.namelist()),
            "Unexpected packaged audio")
    for name, digest in expected.items():
        data = z.read(name)
        require(sha256(data).hexdigest() == digest, "Changed engine or voice: " + name)
        if name.endswith((".onnx", ".bin")):
            require(z.getinfo(name).compress_type == zipfile.ZIP_STORED, "Asset not mappable: " + name)
        if name.endswith(".so"):
            # zipalign covers the archive, not the ELF program headers loaded after extraction.
            wide = data[4] == 2
            offset = struct.unpack_from("<Q" if wide else "<I", data, 32 if wide else 28)[0]
            size, count = struct.unpack_from("<HH", data, 54 if wide else 42)
            headers = [struct.unpack_from("<IIQQQQQQ" if wide else "<IIIIIIII", data, offset+i*size)
                       for i in range(count)]
            align = [h[-1] for h in headers if h[0] == 1]
            require(align and min(align) >= 16384, "ELF alignment below 16 KiB: " + name)
    print("Offline Kokoro model, 2 voices, notices and 4 Android ABIs verified")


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
    badging = run("aapt2", "dump", "badging")
    for marker in ["package: name='" + package + "'", "minSdkVersion:'31'",
                   "targetSdkVersion:'35'", "launchable-activity: name='" + PACKAGE + ".MainActivity'"]:
        require(marker in badging, "Missing " + marker)
    require(("application-debuggable" in badging) == debug, "Debuggable flag does not match the requested build")
    version = next((v for i, v in enumerate(("1.0.0", "1.0.1", "1.1.0", "1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0"), 1)
                    if f"versionCode='{i}' versionName='{v}'" in badging), None)
    require(version, "Unexpected app version")
    required = {"android.permission.VIBRATE"}
    if version in ("1.4.0","1.5.0","1.6.0","1.7.0"):
        required.update({"android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED"})
    if version in ("1.5.0","1.6.0","1.7.0"):
        required.add("android.permission.RECORD_AUDIO")
    require(required <= used, "Missing permission: " + repr(required - used))
    allowed = required | {package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
    require(used <= allowed, "Unexpected permission: " + repr(used - allowed))
    historical = {"1.0.0": V1_ASSETS, "1.0.1": V101_ASSETS, "1.1.0": V110_ASSETS,
                  "1.2.0": V120_ASSETS, "1.3.0": V130_ASSETS, "1.4.0": V140_ASSETS,
                  "1.5.0": V150_ASSETS, "1.6.0": V160_ASSETS}.get(version)
    with zipfile.ZipFile(apk) as z:
        require(len(set(z.namelist())) == len(z.namelist()), "Duplicate APK entry")
        require(z.testzip() is None, "APK ZIP CRC failure")
        for name in V1_ASSETS:
            content = z.read("assets/" + name)
            valid = sha256(content).hexdigest() == historical[name] if historical else content == (ASSETS/name).read_bytes()
            require(valid, "Mismatched APK asset: " + name)
        if version != "1.0.0":
            credits = z.read("assets/credits.txt").decode("utf8")
            for header, legal_hash in LEGAL_TEXTS.items():
                start = credits.index(header)
                section = credits[start:].split("\n\n\nCC BY 2.0 FR ·", 1)[0].strip()
                require(sha256(section.encode()).hexdigest() == legal_hash, "Incomplete legal text: " + header)
        require(sha256(z.read("assets/cet.sqlite")).hexdigest() ==
                z.read("assets/cet.sha256").decode("ascii").strip(), "Bad embedded lexicon digest")
        if version in ("1.0.0", "1.0.1"):
            require(not any(s.endswith(".so") for s in z.namelist()), "Unexpected native dependency")
        else:
            verify_speech(z)
    print("Version", version)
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
