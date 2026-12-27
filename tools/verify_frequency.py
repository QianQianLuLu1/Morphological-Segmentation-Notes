"""Reproduce the two study filters using the credited upstream files, without copying exam text."""
import argparse
import csv
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def blob(path, expected):
    content = path.read_bytes()
    # The source references are Git blob IDs, so revisions can be checked without a checkout.
    actual = hashlib.sha1(b"blob %d\0" % len(content) + content).hexdigest()
    if actual != expected:
        raise ValueError(f"Unexpected source revision for {path} (Git blob {actual})")
    return content.decode("utf-8-sig")


def verify(four, six):
    raw = json.loads(blob(four, "0ee543704f881ee775482853f6fe2d6a9bcf470e"))
    reading = Counter(w.lower() for w in raw if re.fullmatch("[a-zA-Z][a-zA-Z-]+", w))
    parsed = blob(six, "e6c336c990d8e0e2cc0487684f88979b61f415fa")
    exam = {}
    for r in csv.DictReader(parsed.splitlines(keepends=True)):
        key = r["lemma"]
        n, m, y = (int(r[k]) for k in ("total_frequency", "exam_month_count", "year_count"))
        if n >= 4 and m >= 2 and y >= 2 and re.fullmatch("[a-z-]+", key):
            if key in exam:
                raise ValueError("Duplicate lemma " + key)
            exam[key] = n, m, y
    with (ROOT / "lexicon.tsv").open(encoding="utf8") as stream:
        keys = {r["word"].casefold() for r in csv.DictReader(stream, delimiter="\t")}
    expected = ["word\treading4\toccurrences6\tmonths6\tyears6"]
    for key in sorted(keys):
        count = reading[key] if reading[key] >= 12 else 0
        if count or key in exam:
            expected.append("\t".join(map(str, (key, count, *exam.get(key, (0, 0, 0))))))
    if expected != (ROOT / "frequency.tsv").read_text("utf8").splitlines():
        raise ValueError("Frequency data differs from the upstream samples")
    print(f"Verified {len(expected)-1} distinct spellings")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reading_json", type=Path)
    parser.add_argument("cet6_csv", type=Path)
    args = parser.parse_args()
    verify(args.reading_json, args.cet6_csv)
