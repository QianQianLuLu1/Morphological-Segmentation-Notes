"""Compile the reviewed Misaki transcriptions into Kokoro v1.0 input IDs, offline."""
import csv
import re
from collections import defaultdict
from pathlib import Path

SOURCE = Path(__file__).with_name("pronunciation.tsv")

# English subset of onnx-community/Kokoro-82M-v1.0-ONNX/tokenizer.json
# at 1939ad2a8e416c0acfeecc08a694d14ef25f2231. Only the engine adds the two pad IDs.
VOCAB = {
    ' ': 16, 'A': 24, 'I': 25, 'O': 31, 'Q': 33, 'W': 39, 'Y': 41, 'ᵊ': 42,
    'a': 43, 'b': 44, 'd': 46, 'f': 48, 'h': 50, 'i': 51, 'j': 52, 'k': 53, 'l': 54,
    'm': 55, 'n': 56, 'p': 58, 's': 61, 't': 62, 'u': 63, 'v': 64, 'w': 65, 'z': 68,
    'ɑ': 69, 'ɒ': 71, 'æ': 72, 'ɔ': 76, 'ð': 81, 'ʤ': 82, 'ə': 83, 'ɛ': 86, 'ɜ': 87,
    'ɡ': 92, 'ɪ': 102, 'ŋ': 112, 'θ': 119, 'ɹ': 123, 'ɾ': 125, 'ʃ': 131, 'ʧ': 133,
    'ʊ': 135, 'ʌ': 138, 'ʒ': 147, 'ˈ': 156, 'ˌ': 157, 'ː': 158, 'ᵻ': 177,
}


COMMON = {'I': 'aɪ', 'A': 'eɪ', 'Y': 'ɔɪ', 'W': 'aʊ', 'ɹ': 'r',
          'ᵊ': 'ə', 'ʤ': 'dʒ', 'ʧ': 'tʃ'}
UK = {**COMMON, 'Q': 'əʊ', 'a': 'æ', 'ɛ': 'e'}
US = {**COMMON, 'O': 'oʊ', 'ɾ': 't', 'ᵻ': 'ɪ'}

# Short forms are spoken in isolation, outside Misaki's sentence context. A
# stress marker or a final pause can stop the model adding a stray syllable.
# Keep these hints separate from the phonemes and IPA shown on the card.
BOUNDARIES = {'.': 4, '…': 10}
ISOLATED = {
    'ə': 'ə', 'əv': 'ˈəv.', 'ˈɒv': 'ˈɒv…', 'ˈʌv': 'ˈʌv.',
    'ˈAʤ': 'ˈAʤ. …', 'ˈaz': 'ˈaz. …',
    'ɹˈiːd': 'ɹiːd', 'bˈiː': 'biː', 'ðˈiː': 'ðˈiː…',
    'tˈuː': 'tˈuː.', 'tˈu': 'tu.',
    'tˈɪə': 'tˈɪə…', 'tˈɛː': 'tɛː.', 'tˈɛɹ': 'tˈɛɹ…',
}
ISOLATED_UK = {'ˈI': 'I.', 'tə': 'tˈə. …'}
ISOLATED_US = {'bˈW': 'bˈW.', 'bˈO': 'bˈO.', 'ðə': 'ðə'}


def standalone(phones, british):
    dialect = ISOLATED_UK if british else ISOLATED_US
    default = phones + ('.' if len(phones) <= 2 else '')
    form = dialect.get(phones, ISOLATED.get(phones, default))
    # No context words, substitutions or changes to the vowel/consonant sequence.
    if (len(form) > 510 or
            form.rstrip('. …').replace('ˈ', '') != phones.replace('ˈ', '')):
        raise ValueError(f"Invalid isolated pronunciation: {phones} -> {form}")
    return bytes(BOUNDARIES[c] if c in BOUNDARIES else VOCAB[c] for c in form)


# Additional symbols used by contextual Misaki readings and punctuation.
SENTENCE_VOCAB = {**VOCAB, ',': 3, '.': 4, '!': 5, '?': 6, '“': 14, '”': 15, 'ɐ': 70, 'ʔ': 148}


def sentence(phones, accent):
    if (not 3 <= len(phones) <= 510 or phones.strip() != phones or ' ' not in phones
            or set(phones).difference(SENTENCE_VOCAB)
            or set(phones).intersection('Oæɾᵻ' if accent == 'uk' else 'Qaɒː')
            or not re.search('[AIQWOYæɛəɪʊuʌɜɑɔiɒaᵊᵻ]', phones)):
        raise ValueError(f"Invalid {accent} sentence: {phones}")
    return bytes(SENTENCE_VOCAB[c] for c in phones)


def encode(r, accent):
    phones, ipa = r[accent+'_phones'], r[accent+'_ipa']
    british = accent == 'uk'
    # Misaki marks the stressed vowel. The card marks the onset of its syllable.
    # Compare them at the nucleus, retaining both primary and secondary stress.
    expansion = UK if british else US
    spoken = ''.join(expansion.get(c, c) for c in phones).replace('eː', 'eə')
    printed = re.sub(r'([ˈˌ])([^aeiouæɑɒɔɛəɜɪʊʌˈˌ ]*)', r'\2\1', ipa)
    if not british:
        printed = printed.replace('ː', '')
    if 'ˈ' not in ipa and 'ˌ' not in ipa and r['label'] != '弱读':
        spoken = spoken.replace('ˈ', '', 1)
    if (not 1 <= len(phones) <= 510 or phones.strip() != phones or set(phones).difference(VOCAB)
            or set(phones).intersection('Oæɾᵻ' if british else 'Qaɒː')
            or not re.search('[AIQWOYæɛəɪʊuʌɜɑɔiɒaᵊᵻ]', phones)
            or not ipa or spoken != printed):
        raise ValueError(f"Invalid {accent} pronunciation for {r['card']} {r['word']}: {phones} /{ipa}/")
    return standalone(phones, british)


def readings(words):
    with SOURCE.open(encoding='utf8', newline='') as f:
        rows = list(csv.DictReader(f, delimiter='\t'))
    expected = {(row[0], i): (row[1], ipa) for row in words
                for i, ipa in enumerate(row[3].split(', '), 1)}
    result = []
    groups = defaultdict(list)
    for r in rows:
        key = int(r['card']), int(r['reading'])
        if expected.pop(key, None) != (r['word'], r['us_ipa']):
            raise ValueError(f"Unknown, duplicated or stale pronunciation {key}")
        if r['is_primary'] not in ('0', '1'):
            raise ValueError(f"Invalid pronunciation priority {key}")
        groups[key[0]].append(r)
        result.append((*key, r['label'], int(r['is_primary']), r['uk_ipa'], r['us_ipa'],
                       encode(r, 'uk'), encode(r, 'us')))
    if expected:
        raise ValueError(f"Missing pronunciation {next(iter(expected))}")
    for card, group in groups.items():
        labels = {r['label'].strip() for r in group}
        if (sum(int(r['is_primary']) for r in group) != 1 or
                len(group) > 1 and ('' in labels or len(labels) != len(group))):
            raise ValueError(f"Invalid pronunciation labels or primary reading on card {card}")
    return sorted(result)
