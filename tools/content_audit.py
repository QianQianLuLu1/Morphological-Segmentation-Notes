#!/usr/bin/env python3
"""Read-only audit for the word cards updated in the current release.

The build scripts already validate the complete database. This report focuses on
the high-frequency and recent supplement lists so a reviewer can quickly spot a
missing hint, example, or card/word mismatch before manual language review.
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FOCUS_FILES = (
    "frequent_focus.tsv",
    "common_focus.tsv",
    "extension_focus.tsv",
    "focus.tsv",
    "toefl_focus.tsv",
)
DOC_FILES = (
    ROOT / "README.md",
    ROOT / "docs" / "GUIDE.md",
    ROOT / "docs" / "LEXICON.md",
    ROOT / "docs" / "CHANGELOG-1.15.0.md",
)
CANONICAL_COUNTS = {
    "total_cards": 11222,
    "memory_aids": 8272,
    "bilingual_examples": 8810,
}


def read_tsv(path: Path) -> list[dict[str, str]]:
    with path.open("r", encoding="utf-8", newline="") as handle:
        return list(csv.DictReader(handle, delimiter="\t"))


def keyed(rows: list[dict[str, str]]) -> dict[int, dict[str, str]]:
    result: dict[int, dict[str, str]] = {}
    if not rows:
        return result
    field = "card" if "card" in rows[0] else "id"
    for row in rows:
        try:
            result[int(row[field])] = row
        except (KeyError, TypeError, ValueError):
            continue
    return result


def normal(text: str) -> str:
    return " ".join(text.casefold().split())


def document_errors(counts: dict[str, int]) -> list[dict[str, object]]:
    errors: list[dict[str, object]] = []
    expected = (f"{counts['total_cards']:,}", f"{counts['memory_aids']:,}",
                f"{counts['bilingual_examples']:,}")
    for path in DOC_FILES:
        text = path.read_text(encoding="utf-8")
        missing = [value for value in expected if value not in text]
        if missing:
            errors.append({"file": str(path.relative_to(ROOT)),
                           "issue": "document count mismatch", "missing": missing})
    return errors


def audit(focus_names: tuple[str, ...] = FOCUS_FILES) -> dict[str, object]:
    lexicon = keyed(read_tsv(ROOT / "tools" / "lexicon.tsv"))
    extra_words = keyed(read_tsv(ROOT / "tools" / "extra_rank.tsv"))
    parts = keyed(read_tsv(ROOT / "tools" / "morphology.tsv"))
    parts.update(keyed(read_tsv(ROOT / "tools" / "extra_parts.tsv")))
    examples = keyed(read_tsv(ROOT / "tools" / "examples.tsv"))
    examples.update(keyed(read_tsv(ROOT / "tools" / "extra_examples.tsv")))
    associations = keyed(read_tsv(ROOT / "tools" / "associations.tsv"))
    counts = {
        "total_cards": len(lexicon) + len(extra_words),
        "memory_aids": len(parts | associations),
        "bilingual_examples": len(examples),
    }

    errors: list[dict[str, object]] = []
    warnings: list[dict[str, object]] = []
    checked = 0
    for name in focus_names:
        rows = read_tsv(ROOT / "tools" / name)
        for row in rows:
            checked += 1
            try:
                card = int(row["card"])
            except (KeyError, TypeError, ValueError):
                errors.append({"file": name, "row": row, "issue": "invalid card id"})
                continue
            source = lexicon.get(card) or extra_words.get(card) or parts.get(card) or examples.get(card)
            if source is None:
                errors.append({"file": name, "card": card, "issue": "card not found in source tables"})
                continue
            expected = normal(row.get("word", ""))
            actual = normal(source.get("word", ""))
            if expected and actual and expected != actual:
                errors.append({"file": name, "card": card, "issue": "word mismatch",
                               "expected": row.get("word", ""), "actual": source.get("word", "")})
            addition = row.get("addition", "both") or "both"
            needs_hint = addition in {"hint", "both"}
            needs_example = addition in {"example", "both"}
            if needs_hint and card not in parts and card not in associations:
                errors.append({"file": name, "card": card, "issue": "missing memory hint"})
            if needs_example and card not in examples:
                errors.append({"file": name, "card": card, "issue": "missing bilingual example"})
            example = examples.get(card)
            if example and expected and expected not in normal(example.get("example", "")):
                warnings.append({"file": name, "card": card, "issue": "target spelling not found verbatim in example"})

    for key, expected_count in CANONICAL_COUNTS.items():
        if counts[key] != expected_count:
            errors.append({"issue": "canonical count mismatch", "metric": key,
                           "expected": expected_count, "actual": counts[key]})
    errors.extend(document_errors(counts))

    return {
        "checked": checked,
        "focus_files": list(focus_names),
        "counts": counts,
        "errors": errors,
        "warnings": warnings,
        "status": "FAIL" if errors else "PASS",
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", dest="json_path", type=Path, help="also write the report to this path")
    parser.add_argument("--focus", nargs="*", choices=FOCUS_FILES,
                        help="limit the audit to selected focus files")
    args = parser.parse_args()
    report = audit(tuple(args.focus) if args.focus else FOCUS_FILES)
    rendered = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    sys.stdout.write(rendered)
    if args.json_path:
        args.json_path.parent.mkdir(parents=True, exist_ok=True)
        args.json_path.write_text(rendered, encoding="utf-8")
    return 1 if report["status"] == "FAIL" else 0


if __name__ == "__main__":
    raise SystemExit(main())
