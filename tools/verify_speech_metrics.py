"""Reconcile one speed's signal metrics with every input in the shipped lexicon."""
import argparse
import csv
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZipFile

from check_speech import ASSETS, SUBSETS, pronunciations


def rows(files):
    for path in files:
        with path.open(encoding='utf8', newline='') as f:
            yield from csv.DictReader(f)


def verify(jobs, measurements):
    expected = {}
    for card, reading, word, accent, tokens in jobs:
        key = card, reading, accent
        if key in expected:
            raise ValueError(f'Duplicate input {key}')
        expected[key] = word, tokens.hex()
    seen = set()
    groups = {'words': [], 'examples': [], 'extra': [], 'scenes': []}
    for row in measurements:
        card, reading = int(row['card']), int(row['reading'])
        key = card, reading, row['accent']
        if expected.pop(key, None) != (row['word'], row['input_hex']):
            raise ValueError(f'Duplicate, unexpected or changed input {key}')
        digest = row['wave_sha256']
        ms, active, peak = int(row['ms']), int(row['active_ms']), float(row['peak'])
        if (row['result'] != 'OK' or not re.fullmatch('[0-9a-f]{64}', digest)
                or (card, digest) in seen or not 0.015 <= peak <= 5
                or not 150 <= ms <= (18000 if reading == 0 else 6000) or not 70 <= active <= ms):
            raise ValueError(f'Invalid or repeated waveform for {key}')
        seen.add((card, digest))
        group = 'scenes' if card > 200000 else 'examples' if reading == 0 else 'extra' if card > 100000 else 'words'
        groups[group].append(ms)
    if expected:
        raise ValueError(f'{len(expected)} missing results, starting with {next(iter(expected))}')
    return {key: dict(count=len(times), min_ms=min(times), max_ms=max(times))
            for key, times in groups.items() if times}


def check_package(apk, subset='all'):
    names = ['cet.sqlite', 'speech/model_quantized.onnx', 'speech/bf_emma.bin', 'speech/af_heart.bin']
    if subset in ('all', 'scenes'):
        names.append('scenes.tsv')
    with ZipFile(apk) as z:
        for name in names:
            with z.open('assets/' + name) as included, (ASSETS / name).open('rb') as source:
                if hashlib.file_digest(included, 'sha256').digest() != hashlib.file_digest(source, 'sha256').digest():
                    raise ValueError('APK asset mismatch: ' + name)


if __name__ == '__main__':
    arg = argparse.ArgumentParser(description=__doc__)
    arg.add_argument('files', type=Path, nargs='+', help='One complete set of CSV files, all at the same speed')
    arg.add_argument('--apk', type=Path, help='Check packaged lexicon, model and voices against local inputs')
    arg.add_argument('--subset', choices=SUBSETS, default='all')
    args = arg.parse_args()
    summary = {}
    if args.apk:
        check_package(args.apk, args.subset)
        with args.apk.open('rb') as stream:
            summary['apk_sha256'] = hashlib.file_digest(stream, 'sha256').hexdigest()
    with (ASSETS / 'cet.sqlite').open('rb') as stream:
        summary['lexicon_sha256'] = hashlib.file_digest(stream, 'sha256').hexdigest()
    if args.subset in ('all', 'scenes'):
        summary['scenes_sha256'] = hashlib.sha256((ASSETS / 'scenes.tsv').read_bytes()).hexdigest()
    inputs = pronunciations(args.subset)
    summary['subset'] = args.subset
    summary['groups'] = verify(inputs, rows(args.files))
    summary['verified'] = len(inputs)
    print(json.dumps(summary, indent=2))
