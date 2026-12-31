"""Rebuild the on-device English scorer assets. See tools/pronunciada.md."""
import argparse
import csv
import importlib.util
import json
import re
import struct
import sys
from pathlib import Path

import pronunciation

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / ".work/pronunciada"
OUT = ROOT / "app/src/main/assets/pronunciation"
sys.path.insert(0, str(WORK / "python"))


def exporter(name, source):
    path = source / "scripts" / (name + ".py")
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    # The checkout supplies the exporter. The pinned wheels supply the model data.
    import pronunciada
    module.ROOT = Path(pronunciada.__file__).resolve().parent.parent
    return module


def models(source):
    import onnx

    model = exporter("export_model", source)
    onnx.save(model.join(), str(OUT / "pronunciada.onnx"))
    bundle = exporter("export_cpp_bundle", source)
    # English does not use the optional FLEURS lead-in recordings by default.
    bundle.add_carriers = lambda b, lang: None
    data = bundle.build("en")
    if not {"judge/single_onnx", "judge/onnx", "prosody/onnx"} <= data.names:
        raise ValueError("English single-word, sentence or stress model missing")
    if any(name.startswith("carrier/") for name in data.names):
        raise ValueError("Unexpected lead-in audio")
    data.write(OUT / "pronunciada-en.bin")
    print(f"English scoring bundle: {len(data.names)} entries")


def readings():
    for name in ("pronunciation.tsv", "books.tsv"):
        with (ROOT / "tools" / name).open(encoding="utf-8", newline="") as src:
            for row in csv.DictReader(src, delimiter="\t"):
                if name == "pronunciation.tsv":
                    yield row["word"], row["us_ipa"]
                elif int(row["card"]) > 100000:
                    # Same displayed IPA as build_lexicon.py. No voice token IDs.
                    ipa = "".join(pronunciation.US.get(c, c) for c in row["us_phones"])
                    yield row["word"], ipa.replace("eː", "eə")


def english_phones(raw):
    # Use Pronunciada's English ZIPA inventory. Keep an onset r separate
    # ("around") and fold coda r into the rhotic vowels ("teacher", "bird").
    raw = raw.replace("ː", "").replace("ɜr", "ɝ")
    raw = re.sub(r"ər(?![ˈˌ]?[aeiouæɑɔəɛɜɪʊʌɝ])", "ɚ", raw)
    raw = raw.replace("r", "ɹ").replace("dʒ", "ʤ").replace("tʃ", "ʧ")
    return re.sub(r"(aɪ|aʊ|eɪ|oʊ|ɔɪ)", lambda m: "͡".join(m[0]), raw)


def target(word, ipa):
    from pronunciada.core import target_from_reference
    from pronunciada.text import _eu_common as common
    from pronunciada.text.generic import word_from_ipa

    sounds = ipa.split()
    labels = list(re.finditer(r"\S+", word))
    if len(labels) != len(sounds):
        labels = list(re.finditer(r"[^\s-]+", word))
    if not sounds or len(labels) != len(sounds):
        raise ValueError(f"Unmatched words: {word} /{ipa}/")
    words, dropped = [], []
    for label, raw in zip(labels, sounds):
        # Both 'ˈrɛd' and 'rˈɛd' occur. A mark identifies the next vowel,
        # not a mandatory syllable split. Join only true diphthongs.
        words.append(word_from_ipa(english_phones(raw), label[0], label.span(),
                                   dotted=False, stress=True, dropped=dropped))
    ref = common.assemble("en", word, words, [])
    if dropped or ref.warnings:
        raise ValueError(f"Unsupported IPA: {word} /{ipa}/ {dropped} {ref.warnings}")
    ref.validate()
    obj = target_from_reference(ref)
    # Drop empty optional attributes. The C++ core supplies their defaults.
    def compact(value):
        if isinstance(value, dict):
            return {k: compact(v) for k, v in value.items()
                    if v is not None and v is not False and v not in ([], "")}
        if isinstance(value, list):
            return [compact(v) for v in value]
        return value
    return json.dumps(compact(obj), ensure_ascii=False, separators=(",", ":")).encode()


def targets():
    # Big-endian magic, count, count + 1 absolute offsets. Between each
    # adjacent pair of offsets are the sorted UTF-8 key, NUL and target JSON.
    records = {}
    for word, ipa in readings():
        key = (word.strip().lower() + "\t" + ipa.strip()).encode()
        if key not in records:
            records[key] = key + b"\0" + target(word, ipa)
    offsets = [8 + 4 * (len(records) + 1)]
    entries = []
    for key in sorted(records):
        entries.append(records[key])
        offsets.append(offsets[-1] + len(entries[-1]))
    head = struct.pack(f">4sI{len(offsets)}I", b"CJT1", len(records), *offsets)
    (OUT / "targets.bin").write_bytes(head + b"".join(entries))
    print(f"English targets: {len(records)} unique word/IPA pairs")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=WORK / "upstream")
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--targets-only", action="store_true")
    group.add_argument("--models-only", action="store_true")
    args = parser.parse_args()
    import pronunciada
    if pronunciada.__version__ != "2.0.0":
        raise ValueError("Install pronunciada==2.0.0")
    OUT.mkdir(parents=True, exist_ok=True)
    if not args.targets_only:
        models(args.source.resolve())
    if not args.models_only:
        targets()


if __name__ == "__main__":
    main()
