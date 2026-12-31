"""Run with python -B tools/test_build_lexicon.py. All changes stay in a temporary directory."""
import csv
import sqlite3
import tempfile
import unittest
from collections import Counter
from contextlib import closing
from pathlib import Path
from unittest.mock import patch

if __package__:
    from . import build_lexicon as builder
else:
    import build_lexicon as builder


class LexiconTest(unittest.TestCase):
    def test_four_exam_books_share_memory_aids_for_every_sense(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            common = {card for card, in db.execute(
                "SELECT card FROM book_cards GROUP BY card HAVING COUNT(DISTINCT book)=4")}
            aids = {card for card, in db.execute(
                "SELECT card FROM morphology UNION SELECT card FROM extra_parts UNION SELECT card FROM associations")}
            self.assertEqual(793, len(common))
            self.assertEqual(0, len(common - aids), sorted(common - aids)[:8])
            self.assertEqual(8272, len(aids))
            widely_used = {card for card, in db.execute(
                "SELECT card FROM (SELECT card FROM book_cards UNION ALL SELECT id FROM words) "
                "GROUP BY card HAVING COUNT(*)>=4")}
            self.assertEqual(2794, len(widely_used))
            self.assertFalse(widely_used - aids)
            self.assertEqual(3932, db.execute(
                "SELECT (SELECT count(*) FROM morphology)+(SELECT count(*) FROM extra_parts)").fetchone()[0])
            self.assertEqual(4744,len([i for i in aids if i <= 5377]))
            self.assertEqual([(4,1265),(6,502)], db.execute(
                "SELECT level,count(*) FROM words JOIN morphology ON id=card GROUP BY level ORDER BY level").fetchall())
            self.assertEqual([(1,3490),(2,4428),(3,4367),(4,5335)], db.execute(
                "SELECT book,count(*) FROM book_cards JOIN (SELECT card FROM morphology UNION "
                "SELECT card FROM extra_parts UNION SELECT card FROM associations) USING(card) "
                "GROUP BY book ORDER BY book").fetchall())
            pair = {card for card, in db.execute(
                "SELECT card FROM book_cards WHERE card>100000 AND book IN (3,4) "
                "GROUP BY card HAVING COUNT(*)=2")}
            self.assertEqual(879, len(pair))
            self.assertFalse(pair - aids)
            for card, phrase in [(4773, "shed a tear"), (4774, "tear a page out")]:
                with self.subTest(card=card):
                    self.assertIn((phrase,), db.execute(
                        "SELECT example FROM associations WHERE kind='搭配' AND card=?", (card,)).fetchall())

    def test_build_rejects_an_uncovered_shared_card(self):
        tmp = builder.OUT.with_name("associations.tsv")
        data = builder.ASSOCIATIONS.read_text(encoding="utf8").splitlines()
        tmp.write_text("\n".join(r for r in data if not r.startswith("8\tabolish\t"))+"\n",encoding="utf8")
        with patch.object(builder, "ASSOCIATIONS", tmp), self.assertRaisesRegex(ValueError, "shared.*8"):
            self.build()

    def test_selected_hints_cannot_drift_to_another_sense_or_book(self):
        words = sorted((int(r["id"]), r["word"]) for r in self.rows)
        extra, members = builder.books(words)
        data = builder.FOCUS.read_text(encoding="utf8").splitlines()
        tmp = builder.OUT.with_name("focus.tsv")
        shared = next(card for card, count in Counter(c for _, c in members).items()
                      if card > 100000 and count > 1)
        wrong = f"{shared}\t{dict(r[:2] for r in extra)[shared]}\ttoefl"
        for changed, message in [(data[:-1], "incomplete"), (data + data[1:2], "invalid"),
                                 (data[:-1] + [wrong], "invalid"),
                                 (data[:-1] + [data[-1].replace("\t", "\tz", 1)], "invalid")]:
            with self.subTest(change=changed[-1]), patch.object(builder, "FOCUS", tmp):
                tmp.write_text("\n".join(changed) + "\n", encoding="utf8")
                with self.assertRaisesRegex(ValueError, message + " focus"):
                    builder.focus_cards(words, extra, members)

    def test_related_senses_are_distinct_and_both_sets_have_new_parts(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual(('pest|i|-cide',), db.execute(
                "SELECT parts FROM words JOIN morphology ON id=card WHERE word='pesticide'").fetchone())
            self.assertEqual(('employ|-ee',), db.execute(
                "SELECT parts FROM extra JOIN extra_parts ON id=card WHERE word='employee'").fetchone())
            self.assertEqual(2, db.execute(
                "SELECT count(*) FROM associations JOIN words w ON w.id=card JOIN words v ON v.id=other "
                "WHERE kind='易混词' AND w.word='appropriate' AND v.word='appropriate'").fetchone()[0])

    def test_extension_batch_pins_the_correct_sense_and_book(self):
        words = sorted((int(r["id"]),r["word"]) for r in self.rows)
        extra, members = builder.books(words)
        added = builder.extension_focus(extra,members)
        self.assertEqual(412,len(added))
        self.assertFalse(added & builder.focus_cards(words,extra,members))
        data = builder.EXTENSION_FOCUS.read_text(encoding="utf8").splitlines()
        tmp = builder.OUT.with_name("extension.tsv")
        for lines in [data[:-1], data+data[1:2], data[:1]+[data[1].replace("\t","\tz",1)]+data[2:],
                      data[:1]+[data[1].rsplit("\t",1)[0]+"\tcet"]+data[2:]]:
            tmp.write_text("\n".join(lines)+"\n",encoding="utf8")
            with patch.object(builder,"EXTENSION_FOCUS",tmp), self.assertRaisesRegex(ValueError,"extension focus"):
                builder.extension_focus(extra,members)

    def test_toefl_selection_requires_exact_fields_identity_membership_rank_and_totals(self):
        words = sorted((int(r["id"]),r["word"]) for r in self.rows)
        extra, members = builder.books(words)
        _, frequent = builder.extra_rank(extra)
        focus = builder.toefl_focus(words,extra,members,frequent)
        self.assertEqual((353,338), (sum(c<=5377 for c in focus),sum(c>100000 for c in focus)))
        self.assertFalse(focus & (builder.focus_cards(words,extra,members) | builder.extension_focus(extra,members)))
        data = builder.TOEFL_FOCUS.read_text(encoding="utf8").splitlines()
        tmp = builder.OUT.with_name("toefl.tsv")
        for lines in [data[1:], data[:-1], data+data[1:2], data[:-1]+[data[-1]+"\tunexpected"],
                      data[:1]+[data[1].replace("\t","\tz",1)]+data[2:],
                      data[:-1]+[data[-1].rsplit("\t",1)[0]+"\tcet"],
                      data[:1]+[data[2],data[1]]+data[3:]]:
            tmp.write_text("\n".join(lines)+"\n",encoding="utf8")
            with patch.object(builder,"TOEFL_FOCUS",tmp), self.assertRaisesRegex(ValueError,"TOEFL focus"):
                builder.toefl_focus(words,extra,members,frequent)
        with self.assertRaisesRegex(ValueError,"TOEFL focus card 4$"):
            builder.toefl_focus(words,extra,[m for m in members if m!=(4,4)],frequent)
        with self.assertRaisesRegex(ValueError,"TOEFL focus card 100031"):
            builder.toefl_focus(words,extra,members+[(3,100031)],frequent)
        with self.assertRaisesRegex(ValueError,"TOEFL focus card 100031"):
            builder.toefl_focus(words,extra,members,frequent-{100031})

    def test_toefl_batch_rejects_a_missing_phrase_or_sentence(self):
        for field,card,message in [("ASSOCIATIONS",4,"TOEFL focus lacks hints"),
                                   ("EXTRA_EXAMPLES",100031,"TOEFL focus lacks examples")]:
            source = getattr(builder,field)
            tmp = builder.OUT.with_name(source.name)
            lines = source.read_text(encoding="utf8").splitlines()
            tmp.write_text("\n".join(r for r in lines if not r.startswith(f"{card}\t"))+"\n",encoding="utf8")
            with self.subTest(field=field), patch.object(builder,field,tmp), self.assertRaisesRegex(ValueError,message):
                self.build()

    def test_common_words_are_pinned_to_their_book_sense_and_frequency(self):
        words = sorted((int(r["id"]), r["word"]) for r in self.rows)
        extra, members = builder.books(words)
        _, frequent = builder.extra_rank(extra)
        selected = builder.common_focus(extra,members,frequent)
        self.assertEqual(431,len(selected))
        self.assertEqual(Counter({1:144,2:102,3:185}),Counter(b for b,c in members if c in selected))
        with self.assertRaisesRegex(ValueError, "common focus card 100007"):
            builder.common_focus(extra,members,frequent-{100007})
        with self.assertRaisesRegex(ValueError, "common focus card 100007"):
            builder.common_focus(extra,members+[(1,100007)],frequent)
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            parts = dict(db.execute("SELECT card,parts FROM extra_parts"))
            self.assertEqual(174,len(selected & parts.keys()))
            links = {n for n, in db.execute("SELECT card FROM associations WHERE kind='搭配'")}
            self.assertEqual(257,len(selected & links))
            self.assertEqual(selected,(parts.keys() | links) & selected)
            examples = {n for n, in db.execute("SELECT card FROM extra_examples")}
            self.assertFalse(selected - examples)
            self.assertEqual(2317,db.execute("SELECT COUNT(*) FROM extra WHERE id NOT IN "
                "(SELECT card FROM extra_parts UNION SELECT card FROM associations UNION SELECT card FROM extra_examples)").fetchone()[0])
            for word, expected in (("unsafe","un-|safe"),("workplace","work|place")):
                self.assertEqual((expected,),db.execute(
                    "SELECT parts FROM extra JOIN extra_parts ON card=id WHERE word=?",(word,)).fetchone())
            for word,gloss in (("stressful","压力"),("allergy","过敏"),("pointless","无意义"),("fairness","公平")):
                self.assertIn(gloss,db.execute("SELECT meaning FROM extra WHERE word=?",(word,)).fetchone()[0])

    def test_common_word_cannot_lose_its_example(self):
        source = builder.EXTRA_EXAMPLES.read_text(encoding="utf8").splitlines()
        tmp = builder.OUT.with_name("extra_examples.tsv")
        tmp.write_text("\n".join(line for line in source if not line.startswith("100007\t"))+"\n",encoding="utf8")
        with patch.object(builder,"EXTRA_EXAMPLES",tmp), self.assertRaisesRegex(ValueError,"common focus.*100007"):
            self.build()

    def test_frequent_cards_keep_their_senses_books_and_original_rank_cutoffs(self):
        words = sorted((int(r["id"]),r["word"]) for r in self.rows)
        _, members = builder.books(words)
        with builder.FREQUENT_FOCUS.open(encoding="utf8",newline="") as stream:
            additions = list(csv.DictReader(stream,delimiter="\t"))
        self.assertEqual(786, len({r["card"] for r in additions}))
        self.assertEqual(Counter(hint=295, both=378, example=113), Counter(r["addition"] for r in additions))
        self.build()
        eligible = builder.frequent_focus(members)
        self.assertEqual((2362,3168), (sum(c<=5377 for c in eligible),sum(c>100000 for c in eligible)))
        with closing(sqlite3.connect(builder.OUT)) as db:
            aids = {c for c, in db.execute("SELECT card FROM morphology UNION SELECT card FROM extra_parts "
                                           "UNION SELECT card FROM associations")}
            examples = {c for c, in db.execute("SELECT card FROM examples UNION SELECT card FROM extra_examples")}
            self.assertFalse(eligible - (aids & examples))
        with self.assertRaisesRegex(ValueError, "frequent focus rank or book mismatch 1$"):
            builder.frequent_focus([(b,c) for b,c in members if c!=1])
        changed = builder.OUT.with_name("focus.tsv")
        changed.write_text(builder.FREQUENT_FOCUS.read_text(encoding="utf8").replace("\thint\n","\tboth\n",1),
                           encoding="utf8")
        with patch.object(builder,"FREQUENT_FOCUS",changed), self.assertRaisesRegex(ValueError,"identities changed"):
            builder.frequent_focus(members)
        self.rows[0].update(bnc="0",frq="3001")
        with builder.SRC.open("w",encoding="utf8",newline="") as stream:
            writer=csv.DictWriter(stream,fieldnames=self.rows[0],delimiter="\t")
            writer.writeheader()
            writer.writerows(self.rows)
        with self.assertRaisesRegex(ValueError, "frequent focus rank or book mismatch 1$"):
            builder.frequent_focus(members)

    def test_frequent_coverage_rejects_removal_of_a_hint_or_an_existing_sense_example(self):
        for field,card,message in [("ASSOCIATIONS",1,"frequent cards without hints"),
                                   ("EXTRA_EXAMPLES",100002,"frequent cards without examples")]:
            source=getattr(builder,field)
            tmp=builder.OUT.with_name(source.name)
            lines=source.read_text(encoding="utf8").splitlines()
            tmp.write_text("\n".join(r for r in lines if not r.startswith(f"{card}\t"))+"\n",encoding="utf8")
            with self.subTest(field=field), patch.object(builder,field,tmp), self.assertRaisesRegex(ValueError,message):
                self.build()

    def test_each_high_frequency_sense_has_a_memory_aid(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            covered = db.execute("SELECT id,word FROM words JOIN frequency f ON id=f.card "
                                 "WHERE (reading4>0 OR occurrences6>0) AND "
                                 "(id IN (SELECT card FROM morphology) OR id IN (SELECT card FROM associations))").fetchall()
            self.assertEqual(1530, len(covered))
            phrases = db.execute("SELECT associations.example FROM associations JOIN words ON id=card "
                                 "WHERE word='appropriate' AND kind='搭配' ORDER BY card").fetchall()
            self.assertIn(('appropriate clothing',), phrases)
            self.assertIn(('appropriate funds',), phrases)

    def test_high_frequency_glosses_explain_the_example_sense(self):
        examples = {int(row["id"]): row["meaning"] for row in self.rows}
        for card, gloss in [(1739, "笼罩"), (2286, "耐寒"), (2323, "忙碌"), (2935, "购物中心"),
                            (2137, "性别"), (2207, "资助金"), (2362, "阻碍"),
                            (3098, "模式"), (3162, "必须"), (3578, "挑选"),
                            (3979, "提供"), (4082, "机器人"), (5167, "虚拟的")]:
            with self.subTest(card=card):
                self.assertIn(gloss, examples[card].split("　")[0])

    def test_shared_extension_examples_work_in_every_eligible_book(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            shared = {n for n, in db.execute("SELECT card FROM book_cards JOIN extra ON id=card "
                                             "GROUP BY card HAVING count(DISTINCT book)>=2")}
            examples = {n for n, in db.execute("SELECT card FROM extra_examples")}
            toefl = {n for n, in db.execute("SELECT card FROM book_cards GROUP BY card "
                                            "HAVING count(*)=1 AND max(book)=4")}
            self.assertEqual(1561, len(shared))
            self.assertEqual(3433, len(examples))
            self.assertFalse(shared - examples)
            self.assertEqual(1183, len(toefl & examples))
            hints = {n for n, in db.execute("SELECT card FROM extra_parts UNION SELECT card FROM associations")}
            self.assertFalse(examples - hints)
            self.assertEqual([(1,3627),(2,4801),(3,4585),(4,5281)], db.execute(
                "SELECT book,count(*) FROM book_cards JOIN (SELECT card FROM examples UNION "
                "SELECT card FROM extra_examples) USING(card) GROUP BY book ORDER BY book").fetchall())
            for word, sentence, translation, uk, us in db.execute(
                    "SELECT word,example,translation,x.uk_tokens,x.us_tokens FROM extra_examples x "
                    "JOIN extra ON id=card"):
                self.assertIn(word.casefold(), sentence.casefold())
                self.assertRegex(translation, '[一-龥]')
                self.assertTrue(uk and us)

    def test_shared_examples_reject_bad_identity_missing_translation_and_wrong_audio(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            extra = db.execute("SELECT * FROM extra").fetchall()
            members = db.execute("SELECT book,card FROM book_cards").fetchall()
        copy = builder.OUT.with_name("shared.tsv")
        with builder.EXTRA_EXAMPLES.open(encoding="utf8", newline="") as f:
            source = list(csv.DictReader(f, delimiter="\t"))
        first = next(row for row in source if row["card"]=="100012")
        other = next(row for row in source if row["card"]!=first["card"])
        cases = [
            ([row for row in source if row is not first], "missing shared examples"),
            ([first, *source], "duplicate extra example"),
            ([dict(first, word="abilities")], "unknown or duplicate"),
            ([dict(first, example="Her disability never stopped her.")], "invalid or repeated"),
            ([dict(first, translation="Translation.")], "bad translation"),
            ([dict(first, uk_phones=other["uk_phones"])], "wrong or repeated"),
            ([dict(first, us_phones=other["us_phones"])], "wrong or repeated"),
        ]
        with patch.object(builder, "EXTRA_EXAMPLES", copy):
            for lines, reason in cases:
                with self.subTest(reason=reason), copy.open("w", encoding="utf8", newline="") as stream:
                    writer = csv.DictWriter(stream, fieldnames=first.keys(), delimiter="\t")
                    writer.writeheader()
                    writer.writerows(lines)
                with self.assertRaisesRegex(ValueError, reason):
                    builder.extra_examples(extra, members, [], [])

    def test_books_use_extra_numbers_and_reuse_both_existing_senses(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual((5377,),db.execute("SELECT count(*) FROM words").fetchone())
            self.assertEqual((5845,100001,105845),db.execute(
                "SELECT count(*),min(id),max(id) FROM extra").fetchone())
            self.assertEqual(0,db.execute("SELECT count(*) FROM extra WHERE length(meaning)=0 OR "
                "min(length(uk_tokens),length(us_tokens),length(uk_ipa),length(us_ipa))=0").fetchone()[0])
            self.assertEqual([3741,4844,5094,7027],[db.execute(
                "SELECT count(*) FROM book_cards WHERE book=?",(i,)).fetchone()[0] for i in range(1,5)])
            self.assertEqual([(2778,),(2779,),(100012,)],db.execute(
                "SELECT card FROM book_cards WHERE book=1 AND card IN (2778,2779,100012) ORDER BY card").fetchall())
            self.assertIn("负担得起",db.execute("SELECT meaning FROM extra WHERE id=100159").fetchone()[0])

    def test_frequency_is_attached_by_spelling_without_merging_senses(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual((65,11,6),db.execute("SELECT occurrences6,months6,years6 FROM frequency "
                "JOIN words ON id=card WHERE word='science'").fetchone())
            self.assertEqual(4345,db.execute("SELECT reading4 FROM frequency JOIN words ON id=card WHERE word='the'").fetchone()[0])
            self.assertEqual(5377,db.execute("SELECT COUNT(*) FROM frequency").fetchone()[0])
            self.assertEqual(1,db.execute("SELECT COUNT(DISTINCT occurrences6) FROM frequency WHERE card IN (2778,2779)").fetchone()[0])

    def test_examples_cover_all_senses_and_do_not_share_a_word_clip(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual((5377,5377,5377),db.execute(
                "SELECT count(*),count(DISTINCT uk_tokens),count(DISTINCT us_tokens) FROM examples").fetchone())
            self.assertEqual(0,db.execute(
                "SELECT count(*) FROM examples e JOIN pronunciation p USING(card) WHERE "
                "e.uk_tokens=p.uk_tokens OR e.us_tokens=p.us_tokens OR length(e.translation)<3").fetchone()[0])
            self.assertIn("United Nations",db.execute("SELECT translation FROM examples WHERE card=3").fetchone()[0])
            for card,idx in ((2779,1),(3914,2),(435,1)):
                self.assertEqual(1,db.execute(
                    "SELECT count(*) FROM examples e JOIN pronunciation p USING(card) WHERE "
                    "instr(e.uk_tokens,p.uk_tokens)>0 AND instr(e.us_tokens,p.us_tokens)>0 AND card=? AND reading=?",
                    (card,idx)).fetchone()[0])

    def test_stale_sentence_is_rejected(self):
        self.rows[0]["example"]="A small boat crossed the river."
        with self.assertRaisesRegex(ValueError,"example mismatch"):
            self.build()

    def test_expanded_memory_and_cross_references(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertGreaterEqual(db.execute("SELECT count(*) FROM morphology").fetchone()[0],1600)
            self.assertGreaterEqual(db.execute("SELECT count(*) FROM morphology JOIN frequency USING(card) "
                "WHERE reading4>0 OR occurrences6>0").fetchone()[0],420)
            self.assertGreaterEqual(db.execute("SELECT count(*) FROM extra_parts").fetchone()[0],200)
            self.assertEqual(4,db.execute("SELECT count(DISTINCT rarity) FROM extra_rank").fetchone()[0])
            self.assertGreaterEqual(db.execute("SELECT count(DISTINCT card) FROM associations").fetchone()[0],500)
            self.assertEqual(1,db.execute("SELECT count(*) FROM associations WHERE card=89 AND other=1642 AND kind='易混词'").fetchone()[0])
            self.assertEqual(0,db.execute("SELECT count(*) FROM associations WHERE card=other").fetchone()[0])

    def test_mnemonics_survive_build_and_match_the_exact_word(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertGreaterEqual(db.execute("SELECT COUNT(*) FROM morphology").fetchone()[0], 1200)
            self.assertEqual(("im-|possible", "前缀|基础词", "不|可能的"), db.execute(
                "SELECT parts,types,meanings FROM morphology WHERE card=2492").fetchone())
            self.assertEqual(0,db.execute("SELECT COUNT(*) FROM morphology WHERE card=3205").fetchone()[0])
            self.assertEqual(2, db.execute("SELECT COUNT(DISTINCT level) FROM morphology JOIN words ON id=card").fetchone()[0])

    def test_mnemonics_cannot_drift_from_card_or_leak_an_unlabelled_segment(self):
        original = builder.MORPHOLOGY.read_text(encoding="utf8")
        bad = builder.OUT.with_name("morphology.tsv")
        with builder.SRC.open("w", encoding="utf8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=self.rows[0], delimiter="\t")
            writer.writeheader()
            writer.writerows(self.rows)
        rows=builder.payload()
        for old,new in [("2492\timpossible","2491\timpossible"),("im-|possible","in-|possible"),
                        ("im-|possible\t前缀|基础词","im-|possible\t后缀|基础词"),
                        ("\t不|可能的\t","\t不|\t")]:
            with self.subTest(field=new), patch.object(builder,"MORPHOLOGY",bad):
                self.assertIn(old,original)
                bad.write_text(original.replace(old,new,1),encoding="utf8")
                with self.assertRaisesRegex(ValueError,"morphology"):
                    builder.morphology(rows)

    def setUp(self):
        with builder.SRC.open(encoding="utf8", newline="") as stream:
            self.rows = list(csv.DictReader(stream, delimiter="\t"))
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        folder = Path(self.temp.name)
        self.enterContext(patch.multiple(builder, SRC=folder / "words.tsv", OUT=folder / "cet.sqlite"))

    def build(self):
        with builder.SRC.open("w", encoding="utf8", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=self.rows[0], delimiter="\t")
            writer.writeheader()
            writer.writerows(self.rows)
        builder.run()

    def test_clue_cannot_quote_another_translation(self):
        row = next(r for r in self.rows if r["word"] == "dream" and r["clue"])
        row["clue"] = "希望能实现的愿望"
        with self.assertRaisesRegex(ValueError, "clue gives away the answer"):
            self.build()

    def test_spoken_readings_follow_permanent_senses_and_cover_every_headword(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual((5377, 5515, 5377), db.execute(
                "SELECT count(distinct card),count(*),sum(is_primary) FROM pronunciation").fetchone())
            self.assertEqual([("liːd", "lid"), ("led", "lɛd")], db.execute(
                "SELECT uk_ipa,us_ipa FROM pronunciation WHERE card IN (2778,2779) ORDER BY card").fetchall())
            self.assertEqual([("名词", "ˈrɛkərd"), ("动词", "rɪˈkɔrd")], db.execute(
                "SELECT label,us_ipa FROM pronunciation WHERE card=3914 ORDER BY reading").fetchall())
            self.assertEqual([("动词", "prɪˈzent"), ("名词", "ˈprezənt")], db.execute(
                "SELECT label,uk_ipa FROM pronunciation WHERE card=3717 ORDER BY reading").fetchall())
            self.assertEqual([("动词", "soʊ"), ("名词", "saʊ")], db.execute(
                "SELECT label,us_ipa FROM pronunciation WHERE card=4453 ORDER BY reading").fetchall())
            self.assertEqual(("eɪ",), db.execute(
                "SELECT us_ipa FROM pronunciation WHERE card=1 AND is_primary=1").fetchone())
            self.assertEqual(0, db.execute(
                "SELECT count(*) FROM pronunciation WHERE min(length(uk_tokens),length(us_tokens))=0").fetchone()[0])

    def test_missing_short_definition_clue_is_rejected(self):
        self.rows[0]["clue"] = ""
        with self.assertRaisesRegex(ValueError, "missing Chinese clue"):
            self.build()

    def test_isolated_pronunciation_hints_preserve_all_phones_and_distinguish_short_words(self):
        self.build()
        with closing(sqlite3.connect(builder.OUT)) as db:
            def forms(card):
                return [(uk.hex(), us.hex()) for uk, us in db.execute(
                    "SELECT uk_tokens,us_tokens FROM pronunciation WHERE card=? ORDER BY reading", (card,))]
            self.assertEqual([('53','53'),('9c1804','9c1804')], forms(1))  # a
            self.assertEqual([('9c185204100a','9c185204100a')], forms(104))  # age
            self.assertEqual([('9c534004','9c534004'),('9c47400a','9c8a4004')], forms(3304))  # of
            self.assertEqual(forms(1860), forms(2444))  # eye, I
            self.assertEqual(0, db.execute(
                "SELECT count(*) FROM pronunciation a JOIN pronunciation b "
                "ON a.card=b.card AND a.reading<b.reading "
                "WHERE a.uk_tokens=b.uk_tokens OR a.us_tokens=b.us_tokens").fetchone()[0])

    def test_bad_audio_inputs_are_rejected_before_writing_the_lexicon(self):
        src = builder.pronunciation.SOURCE
        with src.open(encoding='utf8', newline='') as f:
            rows = list(csv.DictReader(f, delimiter='\t'))
        path = builder.OUT.with_name('speech.tsv')
        with patch.object(builder.pronunciation, 'SOURCE', path):
            for changes in [dict(uk_phones=''), dict(uk_phones='???'), dict(us_phones='ˈA'),
                            dict(uk_ipa='x'), dict(is_primary='1'), dict(label='')]:
                with self.subTest(changes=changes):
                    with path.open('w', encoding='utf8', newline='') as f:
                        writer = csv.DictWriter(f, fieldnames=rows[0].keys(), delimiter='\t')
                        writer.writeheader()
                        writer.writerow({**rows[0], **changes})
                        writer.writerows(rows[1:])
                    with self.assertRaisesRegex(ValueError, 'pronunciation'):
                        self.build()
                    self.assertFalse(builder.OUT.exists())

    def test_permanent_numbers_cannot_be_exchanged(self):
        self.rows[0]["id"], self.rows[1]["id"] = self.rows[1]["id"], self.rows[0]["id"]
        with self.assertRaisesRegex(ValueError, "identities changed"):
            self.build()

    def test_duplicate_display_order_is_rejected(self):
        self.rows[0]["display_order"] = self.rows[1]["display_order"]
        with self.assertRaisesRegex(ValueError, "display order"):
            self.build()

    def test_each_course_needs_five_distinct_available_spellings(self):
        for row in self.rows:
            if row["level"] == "6":
                row["active"] = "0"
        with self.assertRaisesRegex(ValueError, "Not enough distinct active spellings for CET-6"):
            self.build()

    def test_reorder_and_withdrawal_keep_full_numbered_rows(self):
        first, last = self.rows[0], self.rows[-1]
        first["display_order"], last["display_order"] = last["display_order"], first["display_order"]
        first["active"] = "0"
        self.rows.reverse()
        self.build()
        builder.run(verify=True)
        with closing(sqlite3.connect(builder.OUT)) as db:
            self.assertEqual((5377, "zoom"), db.execute(
                "SELECT id,word FROM words WHERE active=1 ORDER BY display_order LIMIT 1").fetchone())
            self.assertEqual(("a", 0, first["meaning"], first["clue"]), db.execute(
                "SELECT word,active,meaning,clue FROM words WHERE id=1").fetchone())
            self.assertEqual((5377, 5376), db.execute("SELECT count(*),sum(active) FROM words").fetchone())


if __name__ == "__main__":
    unittest.main(verbosity=2)
