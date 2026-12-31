"""Build a stable, allow-listed source zip. No credentials or SDK files are copied."""
import argparse
from hashlib import sha256
import stat
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
TINK = "app/libs/tink-android-1.24.0.jar"
TINK_SHA256 = "86ff5d879d4ac5e827ae3974c90fce1a25e7c2698538af833ed824efbfe4c06e"
PROJECT_FILES = [
    ".gitattributes", ".gitignore", "AGENTS.md", "README.md", "LICENSE", "settings.gradle", "build.gradle",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle",
    "gradle/wrapper/gradle-wrapper.properties", "gradle/wrapper/gradle-wrapper.jar",
    "app/src/androidTest/assets/history-v1.ccj",
    "app/src/androidTest/assets/history-v2.ccj",
    "app/src/androidTest/assets/history-v3.ccj",
    "app/src/androidTest/assets/history-v4.ccj",
    "app/src/main/assets/speech/model_quantized.onnx",
    "app/src/main/assets/speech/bf_emma.bin", "app/src/main/assets/speech/af_heart.bin",
    "app/src/main/assets/scenes.tsv", "tools/scenes.json", "tools/pronunciada.md",
    "app/src/main/assets/pronunciation/pronunciada.onnx",
    "app/src/main/assets/pronunciation/pronunciada-en.bin",
    "app/src/main/assets/pronunciation/targets.bin", TINK,
    "app/src/main/cpp/third_party/kaldi-native-fbank/LICENSE",
    "app/src/main/cpp/third_party/kissfft/COPYING",
    "app/src/main/cpp/third_party/kissfft/LICENSES/BSD-3-Clause",
    "app/src/main/cpp/third_party/onnxruntime/LICENSE",
    "app/src/main/cpp/third_party/pronunciada/LICENSE",
    "app/src/main/cpp/third_party/pronunciada/NOTICE",
]
ALLOWED = {
    "app/src": {".java", ".xml", ".sqlite", ".sha256", ".txt"},
    "app/src/main/cpp": {".c", ".cc", ".h"},
    "tools": {".py", ".tsv", ".ps1", ".txt"},
    "docs": {".md", ".csv", ".png", ".json", ".txt", ".trace"},
}


def project_sources():
    sources = {ROOT / f for f in PROJECT_FILES}
    for name, extensions in ALLOWED.items():
        for source in (ROOT / name).rglob("*"):
            if not source.is_file() or source.suffix.lower() not in extensions:
                continue
            if any(part in {".work", ".cxx", "build", "__pycache__"} for part in source.relative_to(ROOT).parts):
                continue
            sources.add(source)
    for source in sources:
        if not source.is_file() or source.is_symlink() or not source.resolve().is_relative_to(ROOT):
            raise ValueError("Missing or unsafe source: " + source.name)
    if sha256((ROOT / TINK).read_bytes()).hexdigest() != TINK_SHA256:
        raise ValueError("Unexpected Tink dependency")
    return sorted(sources, key=lambda p: p.relative_to(ROOT).as_posix())


def package(path):
    sources = project_sources()
    if path.resolve() in sources:
        raise ValueError("Refusing to overwrite a source file")
    path.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(path, "w") as z:
        for src in sources:
            rel = src.relative_to(ROOT).as_posix()
            entry = ZipInfo("Chaiciji/" + rel, date_time=(2026, 1, 1, 0, 0, 0))
            entry.create_system = 3
            perm = 0o755 if rel == "gradlew" else 0o644
            entry.external_attr = (stat.S_IFREG | perm) << 16
            z.writestr(entry, src.read_bytes(), compress_type=ZIP_DEFLATED, compresslevel=9)
    with ZipFile(path) as z:
        if z.testzip() is not None or len(z.infolist()) != len(sources):
            raise ValueError("Archive failed verification")
    print(f"{len(sources)} files, {path.stat().st_size} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    package(parser.parse_args().output)
