import hashlib
import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import build
import legacy
import packed

COMMIT = "a" * 40
SEED = {
    "pinyin.txt": "# h\n你好\tni'hao\t5\nT恤\tT'xu\t0\n",
    "gpl.txt": "你们\tni'men\t4\n",
    "shipped.txt": "你的\tni'de\t4\n",
}


def put(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        out.write(text)
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


class Workspace:
    def __init__(self, directory, allow_gpl=False):
        self.seed = os.path.join(directory, "seed")
        self.cache = os.path.join(directory, "cache")
        self.out = os.path.join(directory, "out")
        self.lock_path = os.path.join(directory, "lock.json")
        put(os.path.join(self.seed, ".git", "HEAD"), COMMIT + "\n")
        inputs = {}
        for name, text in SEED.items():
            inputs[name] = {
                "seed": name,
                "sha256": put(os.path.join(self.seed, name), text),
                "license": "GPL-3.0" if name != "pinyin.txt" else "unknown",
                "credit": "credit of " + name,
                "gpl": name != "pinyin.txt",
                "shipped": name == "shipped.txt",
            }
        inputs["extra"] = {
            "url": "https://example.invalid/extra.txt",
            "sha256": put(os.path.join(self.cache, "extra.txt"), "x\n"),
            "license": "MIT",
            "credit": "credit of extra",
        }
        self.lock = {
            "seed": {"repository": "r", "commit": COMMIT},
            "allow_gpl": allow_gpl,
            "english_words": "seed",
            "pinyin_weight_above": None,
            "inputs": inputs,
        }
        self.save()
        self.assets = [
            build.Asset("small.msd", "pinyin", {"base": ["pinyin.txt", "gpl.txt", "shipped.txt"]}),
            build.Asset("later.msd", "pinyin", {"base": ["pinyin.txt"], "unused": ["extra"]}, place="download"),
        ]

    def save(self):
        put(self.lock_path, json.dumps(self.lock))

    def build(self, out=None):
        build.run(self.lock_path, self.seed, self.cache, out or self.out, assets=self.assets, pins_path=None, jobs=1)

    def texts(self, name="small.msd"):
        return sorted(e.text for e in packed.read(os.path.join(self.out, name)))


def digest_tree(root):
    found = {}
    for directory, _, files in os.walk(root):
        for name in files:
            path = os.path.join(directory, name)
            with open(path, "rb") as source:
                found[os.path.relpath(path, root)] = hashlib.sha256(source.read()).hexdigest()
    return found


class Build(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.directory = temporary.name
        self.work = Workspace(self.directory)

    def test_two_builds_are_byte_identical(self):
        self.work.build()
        again = os.path.join(self.directory, "again")
        self.work.build(again)
        self.assertEqual(digest_tree(self.work.out), digest_tree(again))

    def test_gpl_inputs_are_left_out_unless_already_shipped_or_allowed(self):
        self.work.build()
        self.assertEqual(self.work.texts(), ["你好", "你的"])
        self.work.lock["allow_gpl"] = True
        self.work.save()
        self.work.build()
        self.assertEqual(self.work.texts(), ["你们", "你好", "你的"])

    def test_registry_records_licence_counts_size_and_hash_of_what_went_in(self):
        import tomllib

        self.work.build()
        with open(os.path.join(self.work.out, "assets.toml"), "rb") as source:
            registry = {a["path"]: a for a in tomllib.load(source)["asset"]}
        row = registry["app/src/main/assets/dict/small.msd"]
        path = os.path.join(self.work.out, "small.msd")
        with open(path, "rb") as source:
            data = source.read()
        self.assertEqual(
            (row["entries"], row["bytes"], row["sha256"], row["license"]),
            (2, len(data), hashlib.sha256(data).hexdigest(), "unknown"),
        )
        self.assertNotIn("gpl.txt", row["source"])
        self.assertIn("download/later.msd", registry)
        with open(os.path.join(self.work.out, "CREDITS.txt"), encoding="utf-8") as source:
            credits_text = source.read()
        self.assertIn("credit of shipped.txt", credits_text)
        self.assertNotIn("credit of gpl.txt", credits_text)

    def test_published_dictionary_retains_its_words_below_the_threshold(self):
        published = os.path.join(self.work.cache, "published.dict")
        legacy.write(published, [packed.Entry("ni'hao", "你好", 5, 0, None)])
        with open(published, "rb") as source:
            digest = hashlib.sha256(source.read()).hexdigest()
        self.work.lock["inputs"]["published"] = {
            "url": "https://example.invalid/published.dict",
            "sha256": digest,
            "license": "unknown",
            "credit": "credit of published",
        }
        self.work.lock["pinyin_weight_above"] = 100
        self.work.save()
        self.work.assets = [build.Asset("small.msd", "pinyin", {"base": ["pinyin.txt", "shipped.txt"], "published": ["published"]})]
        self.work.build()
        self.assertEqual(self.work.texts(), ["你好"])

    def cached(self, name, text):
        self.work.lock["inputs"][name] = {
            "url": "https://example.invalid/" + name,
            "sha256": put(os.path.join(self.work.cache, name), text),
            "license": "MIT",
            "credit": "credit of " + name,
        }

    def publish(self, entries):
        published = os.path.join(self.work.cache, "published.dict")
        legacy.write(published, entries)
        with open(published, "rb") as source:
            digest = hashlib.sha256(source.read()).hexdigest()
        self.work.lock["inputs"]["published"] = {
            "url": "https://example.invalid/published.dict",
            "sha256": digest,
            "license": "MIT",
            "credit": "credit of published",
        }
        self.work.assets = [build.Asset("small.msd", "pinyin", {"base": ["words"], "published": ["published"], "letters": ["spelled"]})]

    def test_published_letter_words_stay_only_when_the_letter_dictionary_lacks_them(self):
        self.cached("words", "奔驰A级\tben'chi'a'ji\t5\n卡拉OK\tka'la'o'k\t500\n新款A型\txin'kuan'a'xing\t500\n")
        self.cached("spelled", "卡拉OK\tka'la'o'k\t5\n")
        self.publish([
            packed.Entry("ben'chi'a'ji", "奔驰A级", 5, 0, None),
            packed.Entry("lei'ke'sa'si'e's", "雷克萨斯ES", 5, 0, None),
            packed.Entry("ka'la'o'k", "卡拉OK", 5, 0, None),
        ])
        self.work.lock["pinyin_weight_above"] = 100
        self.work.save()
        self.work.build()
        self.assertEqual(self.work.texts(), ["奔驰A级", "雷克萨斯ES"])

    def test_a_published_word_that_neither_dictionary_holds_stops_the_build(self):
        self.cached("words", "你好\tni'hao\t5\n")
        self.cached("spelled", "卡拉OK\tka'la'o'k\t5\n")
        self.publish([packed.Entry("ni'hao", "你好", 5, 0, None), packed.Entry("ni'men", "你们", 5, 0, None)])
        self.work.save()
        with self.assertRaisesRegex(build.LockError, "你们"):
            self.work.build()

    def test_compound_licences_and_several_credits_are_each_listed_once(self):
        import tomllib

        inputs = self.work.lock["inputs"]
        inputs["pinyin.txt"].update(license="CC-BY-4.0 AND GPL-3.0", credit=["credit of a", "credit of b"])
        inputs["shipped.txt"].update(license="GPL-3.0", credit="credit of b")
        self.work.lock["notes"] = {"small.msd": "note on small"}
        self.work.save()
        self.work.build()
        with open(os.path.join(self.work.out, "assets.toml"), "rb") as source:
            registry = {a["path"].rsplit("/", 1)[-1]: a for a in tomllib.load(source)["asset"]}
        self.assertEqual(registry["small.msd"]["license"], "CC-BY-4.0 AND GPL-3.0")
        self.assertEqual(registry["small.msd"]["credits"], ["credit of a", "credit of b"])
        self.assertTrue(registry["small.msd"]["source"].endswith("；note on small"))
        self.assertNotIn("note on small", registry["later.msd"]["source"])

    def test_changed_seed_file_stops_the_build(self):
        put(os.path.join(self.work.seed, "pinyin.txt"), "甲\tjia\t1\n")
        with self.assertRaisesRegex(build.LockError, "pinyin.txt"):
            self.work.build()

    def test_other_seed_commit_stops_the_build(self):
        put(os.path.join(self.work.seed, ".git", "HEAD"), "b" * 40 + "\n")
        with self.assertRaisesRegex(build.LockError, "commit"):
            self.work.build()

    def test_seed_head_on_a_branch_is_resolved(self):
        put(os.path.join(self.work.seed, ".git", "HEAD"), "ref: refs/heads/main\n")
        put(os.path.join(self.work.seed, ".git", "packed-refs"), "# pack\n%s refs/heads/main\n" % COMMIT)
        self.work.build()

    def test_missing_download_stops_the_build(self):
        os.remove(os.path.join(self.work.cache, "extra.txt"))
        with self.assertRaisesRegex(build.LockError, "extra"):
            self.work.build()

    def test_check_passes_on_fresh_output_and_needs_no_sources(self):
        self.work.build()
        self.assertEqual(build.check(self.work.out), [])

    def test_check_names_every_kind_of_tampering(self):
        for name, damage in [
            ("small.msd", lambda p: open(p, "ab").write(b"x")),
            ("small.msd", os.remove),
            ("download/later.msd", lambda p: open(p, "r+b").write(b"X")),
            ("CREDITS.txt", lambda p: open(p, "ab").write(b"x")),
            ("stray.msd", lambda p: open(p, "wb").write(b"x")),
        ]:
            with self.subTest(name=name):
                self.work.build()
                damage(os.path.join(self.work.out, name))
                problems = build.check(self.work.out)
                self.assertTrue(any(name in problem for problem in problems), problems)
                stray = os.path.join(self.work.out, "stray.msd")
                if os.path.exists(stray):
                    os.remove(stray)


if __name__ == "__main__":
    unittest.main()
