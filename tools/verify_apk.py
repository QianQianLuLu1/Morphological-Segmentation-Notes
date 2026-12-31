"""Verify Chaiciji's standalone, signed release using local Android SDK tools."""
from argparse import ArgumentParser
from contextlib import closing
from hashlib import sha256
from pathlib import Path
import json
import os
import re
import sqlite3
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
V170_ASSETS = {
    "cet.sqlite": "9e22dc1a4c2937d08e8f47cae7938f434c993cfda5c918b8f5e1fe98f7791166",
    "cet.sha256": "2660ccd09f108d5e7848c99213f57d26c41c41b0da068d49dfaeec91987c9568",
    "credits.txt": "f012bd2256de0f30b99c4648f9f25c600e51812c3012e49426b7cbcaa28343ae",
}
V180_ASSETS = {
    "cet.sqlite": "84217186552f8914403c01b1ad05d622f9957121d217e125e278240b8e20015d",
    "cet.sha256": "1634e9296ab9708de7b9c356ed493dadd0d1806a83101945928a66f2f246ad8a",
    "credits.txt": "41f4c152fd886f0578a20dea798e19c126969d19b9a600baeff71d1a002ec04a",
}
V190_ASSETS = {
    "cet.sqlite": "1af91988f6d3cff58adb93281481b20f91ec55a9faf559a0989cd1ac8a42ca0d",
    "cet.sha256": "87f6196d84e81fbcd7027180870af9bf4b4ad91b7279a54b4aaf14e93514dcc5",
    "credits.txt": "c6b88f975e3027e674536545c871fb90935e29d0ced33fbbeda601c693424147",
}
V1100_ASSETS = {
    "cet.sqlite": "72bed7a90bd2410e8f8460ec13fb09ba051fa801c08931734db58fc3f3aa97ff",
    "cet.sha256": "e3e18a1add550017f75de86e70fedf28bfbbac51bb600db460d44e6e54666423",
    "credits.txt": "c3aebefdf29b25438cdfa1918ed9a9aef4d749cbbc42ff8b752731728e5803c1",
}
HISTORICAL = {
    1: ("1.0.0", V1_ASSETS), 2: ("1.0.1", V101_ASSETS), 3: ("1.1.0", V110_ASSETS),
    4: ("1.2.0", V120_ASSETS), 5: ("1.3.0", V130_ASSETS), 6: ("1.4.0", V140_ASSETS),
    7: ("1.5.0", V150_ASSETS), 8: ("1.6.0", V160_ASSETS), 9: ("1.7.0", V170_ASSETS),
    10: ("1.8.0", V180_ASSETS), 11: ("1.9.0", V190_ASSETS), 12: ("1.10.0", V1100_ASSETS),
}
CURRENT_CODE = 17
CURRENT_VERSION = "1.15.0"
# ELF class and e_machine. Validate the binary, not just the directory name.
ABIS = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86": (1, 3), "x86_64": (2, 62)}
SCORER_LIBS = {f"lib/{abi}/libpronunciada_jni.so" for abi in ABIS}
SCORER_ASSETS = {"pronunciada.onnx", "pronunciada-en.bin", "targets.bin", "notices.txt"}
LEGAL_TEXTS = {
    "Creative Commons Legal Code\n\nCC0 1.0 Universal": "6d489af6292662d9e36d34ce49423784984a5f6e41d7b58f49b01264df59fa03",
    "Paternité - 2.0": "4d4b1942075e20c8d74ea44916a1b0edf065be02a206a2d232679297222fda8b",
}


def require(condition, error):
    if not condition:
        raise ValueError(error)


def app_version(badging):
    match = re.search(r"^package: .*?versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    require(match, "Missing package version")
    code, version = int(match[1]), match[2]
    require((code, version) == (CURRENT_CODE, CURRENT_VERSION)
            or (code in HISTORICAL and HISTORICAL[code][0] == version), "Unexpected app version")
    return code, version


def verify_jobs(xmltree):
    # aapt2 represents booleans as either false/true or a typed hexadecimal value.
    services = re.findall(r"^[ \t]*E: service\b[^\n]*\n((?:[ \t]*A:[^\n]*\n?)+)", xmltree, re.M)

    def attribute(service, name):
        value = re.search(rf"\b{name}(?:\(0x[0-9a-fA-F]+\))?=([^\n]*)", service)
        return value[1].split(" (Raw:", 1)[0].strip().strip('"') if value else ""

    for job in ("AutoBackupJob", "SyncJob"):
        blocks = [block for block in services if attribute(block, "name") in (PACKAGE+"."+job, "."+job)]
        require(len(blocks) == 1, "Missing or duplicate service: " + job)
        require(attribute(blocks[0], "permission") == "android.permission.BIND_JOB_SERVICE",
                "Missing job binding protection: " + job)
        if job == "SyncJob":
            require(re.fullmatch(r"false|(?:\(type 0x12\)\s*)?0x0+|0", attribute(blocks[0], "exported")),
                    "SyncJob must be explicitly private")


def verify_elf(name, data):
    # zipalign covers the archive, not ELF segments loaded after extraction.
    elf_class, machine = ABIS[name.split("/")[1]]
    require(len(data) >= 64 and data[:4] == b"\x7fELF" and data[4:6] == bytes([elf_class, 1])
            and struct.unpack_from("<HH", data, 16) == (3, machine), "Wrong ELF architecture: " + name)
    wide = elf_class == 2
    offset = struct.unpack_from("<Q" if wide else "<I", data, 32 if wide else 28)[0]
    size, count = struct.unpack_from("<HH", data, 54 if wide else 42)
    fmt = "<IIQQQQQQ" if wide else "<IIIIIIII"
    require(size == struct.calcsize(fmt) and offset + count * size <= len(data),
            "Invalid ELF program headers: " + name)
    segments = [struct.unpack_from(fmt, data, offset+i*size) for i in range(count)]
    loads = [h for h in segments if h[0] == 1]
    require(loads and all(h[-1] >= 16384 and (h[-1] & (h[-1]-1)) == 0
                          and (h[2 if wide else 1] - h[3 if wide else 2]) % 16384 == 0 for h in loads),
            "ELF alignment below 16 KiB: " + name)


def verify_targets(data, readings):
    expected = sorted({(word.strip().lower() + "\t" + ipa.strip()).encode() for word, ipa in readings})
    require(len(data) >= 12 and data[:4] == b"CJT1", "Invalid pronunciation target header")
    count, = struct.unpack_from(">I", data, 4)
    require(count == len(expected) > 0 and 12 + count*4 < len(data), "Pronunciation target count mismatch")
    offsets = struct.unpack_from(f">{count+1}I", data, 8)
    require(offsets[0] == 12 + count*4 and offsets[-1] == len(data), "Pronunciation index out of range")
    for key, start, end in zip(expected, offsets, offsets[1:]):
        require(0 < end-start <= 65536 and end <= len(data), "Invalid pronunciation target size")
        word, _, payload = data[start:end].partition(b"\0")
        require(word == key and payload, "Missing or unsorted pronunciation target: " + key.decode())
        target = json.loads(payload)
        require(isinstance(target, dict) and target, "Missing target data: " + key.decode())
    return count


def verify_pronunciation(z):
    assets = {n for n in z.namelist() if n.startswith("assets/pronunciation/")}
    require(assets == {"assets/pronunciation/" + name for name in SCORER_ASSETS},
            "Unexpected pronunciation assets")
    for name in sorted(assets | {"assets/scenes.tsv"}):
        data = z.read(name)
        require(data and data == (ASSETS / name.removeprefix("assets/")).read_bytes(),
                "Mismatched APK asset: " + name)
        if name.endswith((".onnx", ".bin")):
            require(z.getinfo(name).compress_type == zipfile.ZIP_STORED, "Asset not mappable: " + name)
    # The local dictionary and the APK's dictionary were compared byte-for-byte above.
    uri = (ASSETS / "cet.sqlite").as_uri() + "?mode=ro&immutable=1"
    with closing(sqlite3.connect(uri, uri=True)) as db:
        readings = db.execute("SELECT w.word,p.us_ipa FROM words w JOIN pronunciation p ON w.id=p.card "
                              "UNION ALL SELECT word,us_ipa FROM extra")
        count = verify_targets(z.read("assets/pronunciation/targets.bin"), readings)
    for name in sorted(SCORER_LIBS):
        data = z.read(name)
        verify_elf(name, data)
        for method in (b"Create", b"Score", b"Close"):
            require(b"Java_com_chaiciji_app_PronunciationEngine_native"+method+b"\0" in data,
                    "Missing pronunciation JNI entry point in " + name)
    print(f"Offline Pronunciada, {count} pronunciation targets, 4 Android ABIs and scenes verified")


def verify_speech(z, with_scorer=False):
    manifest = Path(__file__).with_name("speech_assets.txt").read_text(encoding="utf8")
    expected = {name: digest for line in manifest.splitlines() if line and not line.startswith("#")
                for digest, name in [line.split()]}
    actual = {name for name in z.namelist() if name.endswith(".so") or name.startswith("assets/speech/")}
    allowed = set(expected) | (SCORER_LIBS if with_scorer else set())
    require(actual == allowed, f"Unexpected speech assets or ABIs: {actual ^ allowed}")
    require(not any(n.lower().endswith((".mp3", ".wav", ".ogg")) for n in z.namelist()),
            "Unexpected packaged audio")
    for name, digest in expected.items():
        data = z.read(name)
        require(sha256(data).hexdigest() == digest, "Changed engine or voice: " + name)
        if name.endswith((".onnx", ".bin")):
            require(z.getinfo(name).compress_type == zipfile.ZIP_STORED, "Asset not mappable: " + name)
        if name.endswith(".so"):
            verify_elf(name, data)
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
    code, version = app_version(badging)
    required = {"android.permission.VIBRATE"}
    if code >= 6:
        required.update({"android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED"})
    if code >= 7:
        required.add("android.permission.RECORD_AUDIO")
    require(required <= used, "Missing permission: " + repr(required - used))
    allowed = required | {package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
    require(used <= allowed, "Unexpected permission: " + repr(used - allowed))
    historical = HISTORICAL[code][1] if code != CURRENT_CODE else None
    if code == CURRENT_CODE:
        verify_jobs(run("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml"))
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
            verify_speech(z, with_scorer=code == CURRENT_CODE)
        if code == CURRENT_CODE:
            verify_pronunciation(z)
            require(any(b"Lcom/google/crypto/tink/subtle/AesGcmHkdfStreaming;" in z.read(name)
                        for name in z.namelist() if re.fullmatch(r"classes\d*\.dex", name)),
                    "Missing Tink streaming encryption implementation")
        else:
            require(not any(n.startswith("assets/pronunciation/") or n == "assets/scenes.tsv" for n in z.namelist()),
                    "New learning resources found in a historical APK")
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
