"""Check the release verifier without loading a synthesis model."""
import csv
import io
import unittest
from verify_speech_metrics import verify


class SpeechMetricsTest(unittest.TestCase):
    jobs = [(1, 1, 'a', 'uk', b'\x53'), (1, 0, 'a', 'us', b'\x55'), (100001, 1, 'abandoned', 'uk', b'\x62')]

    def rows(self):
        return [dict(card=str(card), reading=str(n), word=word, accent=accent, input_hex=data.hex(),
                     ms='1100', active_ms='720', peak='0.7', wave_sha256=str(i)*64, result='OK')
                for i, (card, n, word, accent, data) in enumerate(self.jobs)]

    def test_disjoint_parts_recombine_in_any_order(self):
        rows = self.rows()
        stream = io.StringIO()
        writer = csv.DictWriter(stream, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows[::-1])
        stream.seek(0)
        report = verify(self.jobs, csv.DictReader(stream))
        self.assertEqual([report[group]['count'] for group in ('words', 'examples', 'extra')], [1, 1, 1])

    def test_omissions_duplicates_changed_inputs_and_bad_signals_fail(self):
        rows = self.rows()
        for data in (rows[:1], rows + rows[:1]):
            with self.assertRaises(ValueError):
                verify(self.jobs, data)
        for key, value in [('accent', 'us'), ('word', 'b'), ('input_hex', '54'), ('ms', '6001'),
                           ('active_ms', '1800'), ('peak', 'nan'), ('wave_sha256', 'x'*64),
                           ('wave_sha256', rows[1]['wave_sha256']), ('result', 'CHECK')]:
            with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                verify(self.jobs, [dict(rows[0], **{key: value}), *rows[1:]])


if __name__ == '__main__':
    unittest.main()
