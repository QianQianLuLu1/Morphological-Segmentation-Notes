"""Release metadata and resource contracts that do not need the SDK or an APK."""
import struct
import unittest

if __package__:
    from . import package_source, verify_apk
else:
    import package_source
    import verify_apk


class ReleaseTest(unittest.TestCase):
    def test_only_known_version_pairs_are_valid(self):
        def parse(code, name):
            return verify_apk.app_version(f"package: name='com.chaiciji.app' versionCode='{code}' versionName='{name}'")

        for code, (name, hashes) in verify_apk.HISTORICAL.items():
            self.assertEqual(parse(code, name), (code, name))
            self.assertEqual(set(hashes), {"cet.sqlite", "cet.sha256", "credits.txt"})
        self.assertEqual(parse(17, "1.15.0"), (17, "1.15.0"))
        for pair in ((13, "1.11.0"), (12, "1.15.0"), (17, "1.10.0")):
            with self.subTest(pair=pair), self.assertRaises(ValueError):
                parse(*pair)

    def test_job_permission_must_belong_to_the_private_sync_service(self):
        xml = ('    E: service (line=18)\n'
               '      A: android:name(0x01010003)="com.chaiciji.app.AutoBackupJob"\n'
               '      A: android:permission(0x01010006)="android.permission.BIND_JOB_SERVICE"\n'
               '      A: android:exported(0x01010010)=true\n'
               '    E: service (line=20)\n'
               '      A: android:permission(0x01010006)="android.permission.BIND_JOB_SERVICE"\n'
               '      A: android:name(0x01010003)="com.chaiciji.app.SyncJob" (Raw: ".SyncJob")\n'
               '      A: android:exported(0x01010010)=false\n')
        verify_apk.verify_jobs(xml)
        verify_apk.verify_jobs(xml.replace("false", "(type 0x12)0x0"))
        for bad in (xml.replace("false", "true"), xml.replace("SyncJob", "OtherJob"),
                    xml.replace("BIND_JOB_SERVICE", "OTHER_PERMISSION", 1), xml+xml):
            with self.subTest(xml=bad), self.assertRaises(ValueError):
                verify_apk.verify_jobs(bad)

    def test_elf_must_match_abi_and_sixteen_kib_pages(self):
        for abi, (elf, machine) in verify_apk.ABIS.items():
            data = bytearray(128)
            data[:6] = b"\x7fELF" + bytes((elf, 1))
            struct.pack_into("<HH", data, 16, 3, machine)
            wide = elf == 2
            struct.pack_into("<Q" if wide else "<I", data, 32 if wide else 28, 64)
            size = 56 if wide else 32
            struct.pack_into("<HH", data, 54 if wide else 42, size, 1)
            struct.pack_into("<I", data, 64, 1)
            alignment = 64 + size - (8 if wide else 4)
            struct.pack_into("<I", data, alignment, 16384)
            name = f"lib/{abi}/libpronunciada_jni.so"
            verify_apk.verify_elf(name, data)
            struct.pack_into("<I", data, alignment, 4096)
            with self.assertRaises(ValueError):
                verify_apk.verify_elf(name, data)
            struct.pack_into("<I", data, alignment, 16384)
            struct.pack_into("<H", data, 18, 0)
            with self.assertRaises(ValueError):
                verify_apk.verify_elf(name, data)

    def test_scoring_index_is_exact_and_distinguishes_homographs(self):
        readings = [("Lead", "liːd"), ("lead", "lɛd"), ("lead", "liːd")]
        a = 'lead\tliːd\0{"lang":"en"}'.encode()
        b = 'lead\tlɛd\0{"lang":"en"}'.encode()
        head = struct.pack(">4sIIII", b"CJT1", 2, 20, 20+len(a), 20+len(a)+len(b))
        self.assertEqual(verify_apk.verify_targets(head+a+b, readings), 2)
        for bad in (head+b+a, head+a, head+a+a, head+a+b+b"\0", b""):
            with self.subTest(data=bad), self.assertRaises(ValueError):
                verify_apk.verify_targets(bad, readings)

    def test_source_includes_build_inputs_and_licenses_only(self):
        sources = [p.relative_to(package_source.ROOT).as_posix() for p in package_source.project_sources()]
        self.assertEqual(sources, sorted(set(sources)))
        for path in ("app/src/main/cpp/CMakeLists.txt", "app/src/main/cpp/pronunciation-jni.cc",
                     "app/src/main/cpp/third_party/kissfft/LICENSES/BSD-3-Clause",
                     "app/src/main/cpp/third_party/onnxruntime/onnxruntime_cxx_api.h",
                     "app/src/main/cpp/third_party/pronunciada/NOTICE", "tools/pronunciada.md",
                     "app/src/main/assets/pronunciation/pronunciada.onnx",
                     "app/src/main/assets/pronunciation/targets.bin", "app/src/main/assets/pronunciation/notices.txt",
                     "app/src/main/assets/scenes.tsv", "tools/scenes.json", "tools/toefl_focus.tsv",
                     "tools/common_focus.tsv", package_source.TINK):
            self.assertIn(path, sources)
        self.assertFalse(any("/.work/" in "/"+p or "/.cxx/" in "/"+p or p.endswith((".apk", ".jks", ".keystore"))
                             for p in sources))


if __name__ == "__main__":
    unittest.main()
