"""Compile the original bilingual passages. Ordinary builds use only pinned, local data."""
import argparse
import base64
import csv
import json
import os
import re
from collections import Counter
from pathlib import Path

if __package__:
    from . import pronunciation
else:
    import pronunciation

HERE = Path(__file__).resolve().parent
SOURCE = HERE / 'scenes.json'
OUTPUT = HERE.parent / 'app/src/main/assets/scenes.tsv'
BOOKS = ('cet', 'gk', 'ky', 'ielts', 'toefl')
ACCENTS = ('uk', 'us')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def records(filename):
    with (HERE / filename).open(encoding='utf-8', newline='') as handle:
        yield from csv.DictReader(handle, delimiter='\t')


def vocabulary():
    words = {int(row['id']): row['word'] for row in records('lexicon.tsv') if row['active'] == '1'}
    memberships = {card: {'cet'} for card in words}
    sounds = {int(row['card']): [row[a + '_phones'] for a in ACCENTS]
              for row in records('pronunciation.tsv') if row['is_primary'] == '1'}
    for row in records('books.tsv'):
        card = int(row['card'])
        if card not in words:
            words[card] = row['word']
            sounds[card] = [row[a + '_phones'] for a in ACCENTS]
        memberships.setdefault(card, set()).update(row['books'].split(','))
    return words, memberships, sounds


def refresh_phones(items, sounds):
    # Only authors changing English text need Misaki. Ordinary builds have no NLP dependency.
    os.environ.setdefault('OMP_NUM_THREADS', '1')
    os.environ.setdefault('OPENBLAS_NUM_THREADS', '1')
    from misaki.en import G2P
    for index, accent in enumerate(ACCENTS):
        g2p = G2P(version='2.0', british=accent == 'uk')
        for item in items:
            targets = {word: sounds[card][index] for card, word in item['targets']}
            for line in item['lines']:
                spoken, tokens = g2p(line[0])
                for token in tokens:
                    require(token.phonemes is not None, f'Unpronounced word {token.text}')
                    # The selected senses use the dictionary's primary reading, even where
                    # the generic sentence model would reduce a vowel or add secondary stress.
                    expected = targets.get(token.text.lower())
                    if expected and token.phonemes != expected:
                        spoken = spoken.replace(token.phonemes, expected)
                line[2+index:3+index] = [spoken]


def text(value, label):
    require(isinstance(value, str) and 1 <= len(value) <= 240 and value == value.strip()
            and not re.search(r'[\x00-\x1f]', value), f'Invalid {label} text')
    return value


def compile_scenes(items):
    words, memberships, sounds = vocabulary()
    entries = []
    titles, sentences, used = set(), set(), set()
    groups = Counter()
    for item in items:
        book, kind, title = item['book'], item['type'], text(item['title'], 'title')
        require(book in BOOKS and kind in ('talk', 'read') and title not in titles, title)
        groups[book, kind] += 1
        titles.add(title)
        targets, lines, questions = item['targets'], item['lines'], item['questions']
        require(len(targets) == 3 and 4 <= len(lines) <= 6 and len(questions) == 2, title)
        head = ['S', BOOKS.index(book), kind, title]
        for card, word in targets:
            require(card not in used and words.get(card) == word and book in memberships[card],
                    f'{title} does not match {card} {word} in {book}')
            used.add(card)
            head.extend([card, word])
        entries.append(head)
        matched = set()
        for english, translation, uk, us in lines:
            text(english, title)
            text(translation, title)
            require(english not in sentences and re.fullmatch(r"[a-zA-Z][a-zA-Z ,'-]*[.?!]", english)
                    and re.search(r'[\u4e00-\u9fff]', translation), f'Invalid sentence {english}')
            sentences.add(english)
            for card, word in targets:
                if re.search(r'\b' + re.escape(word) + r'\b', english, re.I):
                    matched.add(card)
                    for reading, phones in zip(sounds[card], (uk, us)):
                        require(re.search(r'(?:^| )' + re.escape(reading) + r'(?=[ ,.?!]|$)', phones),
                                f'{title} missing primary reading {word} in {phones}')
            audio = [base64.b64encode(pronunciation.sentence(phones, accent)).decode('ascii')
                     for accent, phones in zip(ACCENTS, (uk, us))]
            entries.append(['L', 200000+len(sentences), english, translation, *audio])
        require(len(matched) == 3, f'Target missing from {title}')
        for prompt, a, b, c, correct, why in questions:
            for value in (prompt, a, b, c, why):
                text(value, title)
            require(correct in (0, 1, 2) and len({a, b, c}) == 3 and len(why) >= 10,
                    f'Invalid choices or explanation for {title}')
            entries.append(['Q', prompt, a, b, c, correct, why])
    require(groups == Counter({(book, kind): 2 for book in BOOKS for kind in ('talk', 'read')}),
            'Each book needs two conversations and two passages')
    require(len(sentences) == 100, 'Missing scene sentences')
    return ''.join('\t'.join(map(str, row)) + '\n' for row in entries).encode('utf8')


def serialize(items):
    def encode(obj):
        return json.dumps(obj, ensure_ascii=False, separators=(',', ':'))
    rows = []
    for item in items:
        row = ['  {', '    ' + ', '.join(f'"{k}": {encode(item[k])}' for k in ('book', 'type', 'title')) + ',',
               '    "targets": ' + encode(item['targets']) + ',']
        for key in ('lines', 'questions'):
            row.append(f'    "{key}": [')
            row.append(',\n'.join('      ' + encode(values) for values in item[key]))
            row.append('    ],' if key == 'lines' else '    ]')
        rows.append('\n'.join(row + ['  }']))
    return '[\n' + ',\n'.join(rows) + '\n]\n'


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group()
    action.add_argument('--check', action='store_true', help='check the asset without writing')
    action.add_argument('--voice', action='store_true', help='regenerate phonemes using Misaki 2.0 and pin them in the source')
    args = parser.parse_args()
    scenes = json.loads(SOURCE.read_text('utf8'))
    if args.voice:
        refresh_phones(scenes, vocabulary()[2])
    data = compile_scenes(scenes)
    if args.check:
        require(OUTPUT.read_bytes() == data, 'Stale scenes.tsv')
    else:
        if args.voice:
            SOURCE.write_bytes(serialize(scenes).encode('utf8'))
        OUTPUT.write_bytes(data)
    print('20 scenes, 60 target cards, 100 bilingual sentences, 200 readings, 40 questions.')
