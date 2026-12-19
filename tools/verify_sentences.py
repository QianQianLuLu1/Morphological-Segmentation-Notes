"""Check unchanged Tatoeba text, author, ID and CC0 membership. No networking.
Usage: python tools/verify_sentences.py eng_sentences_detailed.tsv.bz2 eng_sentences_CC0.tsv.bz2
"""
from collections import Counter
from pathlib import Path
import argparse
import bz2
import csv


def extract(path, ids):
    result = {}
    with bz2.open(path, "rt", encoding="utf-8") as fh:
        for row in fh:
            sid = row.partition("\t")[0]
            if sid in ids:
                parts = row.rstrip("\r\n").split("\t")
                if sid in result or parts[1] != "eng":
                    raise ValueError("Unexpected sentence ID " + sid)
                result[sid] = parts
    return result


def verify(detailed, cc0):
    with Path(__file__).with_name("lexicon.tsv").open(encoding="utf-8", newline="") as stream:
        rows = [r for r in csv.DictReader(stream, delimiter="\t") if r["sentence_id"]]
    ids = {r["sentence_id"] for r in rows}
    originals = extract(detailed, ids)
    public = extract(cc0, ids)
    for r in rows:
        sid = r["sentence_id"]
        if sid not in originals or originals[sid][2:4] != [r["example"], r["author"]]:
            raise ValueError("Check text or author for " + sid)
        license_name = "CC0" if sid in public else "CC BY 2.0 FR"
        if r["license"] != license_name or (sid in public and public[sid][2] != r["example"]):
            raise ValueError("Check license for " + sid)
    print("Attribution and text verified", dict(Counter(r["license"] for r in rows)))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("detailed", type=Path)
    parser.add_argument("cc0", type=Path)
    verify(**vars(parser.parse_args()))
