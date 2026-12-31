"""Exercise every pronunciation against the bundled ONNX model. Keeps metrics, never audio."""
import argparse
import base64
import csv
import hashlib
import sqlite3
import time
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
SPEECH = ASSETS / 'speech'
SUBSETS = ('all', 'lexicon', 'cet', 'extra', 'shared', 'scenes')


def scene_sentences(source):
    sentences = []
    with source.open(encoding='utf8') as stream:
        for line in stream:
            fields = line.rstrip('\r\n').split('\t')
            if fields[0] != 'L':
                continue
            _, key, text, _, uk, us = fields
            tokens = [base64.b64decode(value, validate=True) for value in (uk, us)]
            if (int(key) != 200001 + len(sentences) or not text.strip()
                    or any(not 3 <= len(ids) <= 510 for ids in tokens)):
                raise ValueError('Invalid scene speech for ' + key)
            sentences.append((int(key), 0, text, *tokens))
    if len(sentences) != 100:
        raise ValueError('Missing scene speech')
    return sentences


def pronunciations(subset='all'):
    scenes = scene_sentences(ASSETS / 'scenes.tsv') if subset in ('all', 'scenes') else []
    if subset == 'scenes':
        return jobs_for(scenes)
    with closing(sqlite3.connect((ASSETS / 'cet.sqlite').as_uri()+'?mode=ro', uri=True)) as db:
        keys = [(card, i, word) for card, word, ipa in db.execute('SELECT id,word,ipa FROM words ORDER BY id')
                for i in range(1, len(ipa.split(', '))+1)]
        rows = db.execute('SELECT card,reading,word,uk_tokens,us_tokens FROM pronunciation '
                          'JOIN words ON words.id=card ORDER BY card,reading').fetchall()
        sentences = db.execute('SELECT card,0,word,uk_tokens,us_tokens FROM examples '
                               'JOIN words ON words.id=card ORDER BY card').fetchall()
        extra = db.execute('SELECT id,1,word,uk_tokens,us_tokens FROM extra ORDER BY id').fetchall()
        shared = db.execute('SELECT card,0,word,x.uk_tokens,x.us_tokens FROM extra_examples x '
                            'JOIN extra ON id=card ORDER BY card').fetchall()
    if len(extra) != 5845:
        raise ValueError('Missing extra vocabulary speech')
    if len(sentences) != 5377 or len(shared) != 3433:
        raise ValueError('Missing sentence speech')
    if len({k[0] for k in keys}) != 5377 or keys != [row[:3] for row in rows]:
        raise ValueError('Word list and pronunciation keys differ')
    lexicon = rows + sentences + extra + shared
    selected = {'all': lexicon + scenes, 'lexicon': lexicon, 'cet': rows + sentences,
                'extra': extra + shared, 'shared': shared}[subset]
    return jobs_for(selected)


def jobs_for(selected):
    return [(card, idx, word, accent, ids) for card, idx, word, uk, us in selected
            for accent, ids in (('uk', uk), ('us', us))]


def create_measurement(speed):
    import numpy as np
    import onnxruntime as ort

    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    options.inter_op_num_threads = 1
    options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
    session = ort.InferenceSession(str(SPEECH / 'model_quantized.onnx'), sess_options=options,
                                   providers=['CPUExecutionProvider'])
    voices = {a: np.fromfile(SPEECH / name, dtype='<f4').reshape(510, 256)
              for a, name in [('uk', 'bf_emma.bin'), ('us', 'af_heart.bin')]}

    def measure(job):
        card, idx, word, accent, ids = job
        # Match the Android engine. Hints for isolated forms are compiled into the lexicon.
        tokens = list(ids)
        feed = {'input_ids': np.array([[0, *tokens, 0]], dtype=np.int64),
                'style': voices[accent][len(tokens)-1:len(tokens)],
                'speed': np.array([speed], dtype=np.float32)}
        wave = session.run(['waveform'], feed)[0].reshape(-1)
        peak = float(np.abs(wave).max(initial=0))
        active = np.flatnonzero(np.abs(wave) > .01)
        duration = len(wave)/24
        sound = int(active[-1]-active[0]+1)/24 if active.size else 0
        valid = (np.isfinite(wave).all() and .015 <= peak <= 5 and 150 <= duration <= (18000 if idx == 0 else 6000)
                 and sound >= 70 and active.size >= 200)
        return (card, idx, word, accent, ids.hex(), round(duration), round(sound), round(peak, 5),
                hashlib.sha256(wave.tobytes()).hexdigest(), 'OK' if valid else 'CHECK')
    return measure


def check(output, jobs, speed=1.0, subset='all'):
    import onnxruntime as ort

    if jobs < 1:
        raise ValueError("Use at least one synthesis worker")
    expected = pronunciations(subset)
    measure = create_measurement(speed)
    print('ONNX Runtime', ort.__version__, 'CPU', jobs, 'jobs. Speed:', speed,
          'Lexicon:', (ASSETS/'cet.sha256').read_text().strip())
    if subset in ('all', 'scenes'):
        print('Scenes:', hashlib.sha256((ASSETS/'scenes.tsv').read_bytes()).hexdigest())
    output.parent.mkdir(parents=True, exist_ok=True)
    start = time.monotonic()
    failed = 0
    seen = set()
    with output.open('w', encoding='utf-8', newline='') as f, ThreadPoolExecutor(jobs) as pool:
        writer = csv.writer(f)
        writer.writerow(('card','reading','word','accent','input_hex','ms','active_ms','peak','wave_sha256','result'))
        for n, result in enumerate(pool.map(measure, expected), 1):
            card, digest = result[0], result[-2]
            if (card, digest) in seen:
                result = (*result[:-1], 'DUPLICATE')
            seen.add((card, digest))
            writer.writerow(result)
            if result[-1] != 'OK':
                print(result)
                failed += 1
            if n % 100 == 0 or n == len(expected) or n == 10:
                f.flush()
                print(f'{n}/{len(expected)}, {failed} anomalies, elapsed {time.monotonic()-start:.1f}s', flush=True)
    if failed or len(seen) != len(expected):
        raise SystemExit('Incomplete speech verification')


if __name__ == '__main__':
    arg = argparse.ArgumentParser()
    arg.add_argument('output', type=Path)
    arg.add_argument('--jobs', default=2, type=int)
    arg.add_argument('--speed', default=1.0, type=float, choices=(0.8, 1.0, 1.2))
    arg.add_argument('--subset', choices=SUBSETS, default='all')
    args = arg.parse_args()
    check(args.output, args.jobs, args.speed, args.subset)
