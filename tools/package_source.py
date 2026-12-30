"""Build a stable, allow-listed source zip. No credentials or SDK files are copied."""
import argparse
import stat
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
PROJECT_FILES = [
    ".gitattributes", ".gitignore", "AGENTS.md", "README.md", "settings.gradle", "build.gradle",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle",
    "gradle/wrapper/gradle-wrapper.properties", "gradle/wrapper/gradle-wrapper.jar",
    "app/src/androidTest/assets/history-v1.ccj",
    "app/src/androidTest/assets/history-v2.ccj",
    "app/src/androidTest/assets/history-v3.ccj",
    "app/src/main/assets/speech/model_quantized.onnx",
    "app/src/main/assets/speech/bf_emma.bin", "app/src/main/assets/speech/af_heart.bin",
]
ALLOWED = {
    "app/src": {".java", ".xml", ".sqlite", ".sha256", ".txt"},
    "tools": {".py", ".tsv", ".ps1", ".txt"},
    "docs": {".md", ".csv", ".png", ".json", ".txt", ".trace"},
}


def package(path):
    sources = [ROOT / f for f in PROJECT_FILES]
    for name, extensions in ALLOWED.items():
        for source in (ROOT / name).rglob("*"):
            if not source.is_file() or source.suffix.lower() not in extensions:
                continue
            if source.is_symlink() or not source.resolve().is_relative_to(ROOT):
                raise ValueError("Source link outside the project: " + source.name)
            sources.append(source)
    sources.sort(key=lambda p: p.relative_to(ROOT).as_posix())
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
