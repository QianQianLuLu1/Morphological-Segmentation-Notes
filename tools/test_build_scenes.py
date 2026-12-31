"""The shipped reading material must exactly match the reviewed bilingual source."""
import json
import unittest

if __package__:
    from . import build_scenes as builder
else:
    import build_scenes as builder


class SceneTest(unittest.TestCase):
    def setUp(self):
        self.scenes = json.loads(builder.SOURCE.read_text('utf8'))

    def test_pinned_content_matches_shipped_material_and_dictionary(self):
        data = builder.compile_scenes(self.scenes)
        self.assertEqual(data, builder.OUTPUT.read_bytes())
        rows = [row.split('\t') for row in data.decode('utf8').splitlines()]
        self.assertEqual([r[1] for r in rows if r[0] == 'L'], [str(i) for i in range(200001, 200101)])
        self.assertEqual(sum(r[0] == 'Q' for r in rows), 40)

    def test_other_sense_with_same_spelling_is_rejected(self):
        # "The contract covers water" uses the noun. The verb has a different stress pattern.
        self.scenes[1]['targets'][1] = [1118, 'contract']
        with self.assertRaisesRegex(ValueError, 'primary reading'):
            builder.compile_scenes(self.scenes)

    def test_missing_or_swapped_accent_is_rejected(self):
        line = self.scenes[0]['lines'][0]
        line[2] = line[3]
        with self.assertRaises(ValueError):
            builder.compile_scenes(self.scenes)

    def test_out_of_range_answer_is_rejected(self):
        self.scenes[0]['questions'][0][4] = 3
        with self.assertRaises(ValueError):
            builder.compile_scenes(self.scenes)


if __name__ == '__main__':
    unittest.main()
