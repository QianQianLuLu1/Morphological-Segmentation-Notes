"""Check every source spelling and tag against the project's archived ECDICT snapshot."""
import csv
import io
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
TAGS = ('gk', 'ky', 'ielts', 'toefl')


def verify():
    expected = {}
    ranks = {}
    with ZipFile(ROOT / 'docs/词库复核原件.zip') as source:
        with io.TextIOWrapper(source.open('ecdict_full.csv'), encoding='utf-8-sig') as data:
            for row in csv.DictReader(data):
                tags = tuple(k for k in TAGS if k in row['tag'].split())
                if tags:
                    key = row['word'].casefold()
                    if key in expected:
                        raise ValueError('Duplicate source form ' + key)
                    expected[key] = tags
                    ranks[key] = tuple(int(row[name] or 0) for name in ('bnc','frq','oxford','collins'))
    actual = {}
    with (ROOT / 'tools/books.tsv').open(encoding='utf8', newline='') as data:
        for row in csv.DictReader(data, delimiter='\t'):
            key = row['word'].casefold()
            tags = tuple(row['books'].split(','))
            if actual.setdefault(key, tags) != tags:
                raise ValueError('Different tags for senses of ' + key)
    with (ROOT / 'tools/extra_rank.tsv').open(encoding='utf8', newline='') as data:
        for row in csv.DictReader(data, delimiter='\t'):
            if ranks[row['word'].casefold()] != tuple(int(row[name]) for name in ('bnc','frq','oxford','collins')):
                raise ValueError('Rank mismatch: ' + row['word'])
    if expected != actual:
        raise ValueError('Membership mismatch: ' + repr(list(set(expected.items()) ^ set(actual.items()))[:5]))
    print('Unique forms:', len(actual), {k:sum(k in tags for tags in actual.values()) for k in TAGS})


if __name__ == '__main__':
    verify()
