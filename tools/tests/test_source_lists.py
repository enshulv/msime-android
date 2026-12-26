import unittest

from support import RepoTest

ENGINE = "engine/src/output/display.cpp"


class SourceListTest(RepoTest):
    def assert_listed(self, body, path=ENGINE):
        self.write(path, body)
        self.assertBlocked("source-list", path)

    def test_name_array_is_blocked(self):
        self.assert_listed("constexpr std::string_view kKept[] = {source::kEnglish, source::kRaw};\n")

    def test_comparison_chain_is_blocked(self):
        self.assert_listed("bool f() { return c.source == Source::Quanpin ||\n c.source == Source::User; }\n")

    def test_enum_array_is_blocked(self):
        self.assert_listed("constexpr Source kKept[] = {Source::English, Source::Raw};\n")

    def test_rows_of_a_local_table_are_blocked(self):
        self.assert_listed("constexpr Ability kAll[] = {{Source::Quanpin, true}, {Source::Raw, false}};\n")

    def test_switch_cases_are_blocked(self):
        self.assert_listed("switch (s) { case Source::Emoji:\n case Source::Raw: return true; }\n")

    def test_comparing_a_source_with_a_string_is_blocked(self):
        self.assert_listed('bool f() { return candidate.source == "phrase"; }\n')

    def test_assigning_a_name_to_a_source_is_blocked(self):
        self.assert_listed('void f() { candidate.source = "translated"; }\n')

    def test_app_judging_by_source_name_is_blocked(self):
        self.assert_listed("val x = all.filter { it.source in RECENT }\n",
                           "app/src/main/java/app/msime/android/ime/QuickModes.kt")

    def test_app_when_over_the_source_is_blocked(self):
        self.assert_listed('val x = when (candidate.source) { "emoji" -> 1; else -> 0 }\n',
                           "app/src/main/java/app/msime/android/ime/QuickModes.kt")

    def test_app_contains_the_source_is_blocked(self):
        self.assert_listed("val x = RECENT.contains(candidate.source)\n",
                           "app/src/main/java/app/msime/android/ime/QuickModes.kt")

    def table(self, recent="Recorded"):
        columns = (("Recent", "recent", recent), ("Label", "label", "Shortened"), ("Menu", "menu", "Generated"),
                   ("Translation", "translation", "Untranslated, ByEntry"), ("RerankPool", "rerank_pool", "Pooled"),
                   ("Maker", "maker", "App"))
        lines = ["enum class %s { %s };" % (kind, value) for kind, _, value in columns]
        lines += ["    %s %s;" % (kind, field) for kind, field, _ in columns]
        lines.append('    ROW(Emoji, "emoji", %s)' % ", ".join(value.split(",")[0] for _, _, value in columns))
        self.write("engine/include/msime/types/candidate_source.h", "\n".join(lines) + "\n")

    def test_a_stale_generated_table_is_blocked(self):
        self.table()
        self.assertBlocked("source-list", "CandidateSources.kt")

    def test_a_renamed_value_is_blocked(self):
        self.table(recent="Kept")
        self.assertBlocked("source-list", "candidate_source.h")

    def test_app_membership_without_a_receiver_is_blocked(self):
        self.assert_listed("val generated = source in GENERATED\n",
                           "app/src/main/java/app/msime/android/candidates/CandidateMenuItem.kt")

    def test_a_name_list_in_a_def_file_is_blocked(self):
        self.assert_listed("MIXED(source::kDateTime)\n", "engine/src/arrangement/mixed_rules.def")

    def test_single_questions_are_allowed(self):
        self.write(ENGINE, "void f() { if (c.source == Source::Raw) return; if (c.source == Source::English) go();\n"
                           "to(offers, Source::Emoji); to(offers, Source::Symbol); }\n")
        self.assertClean()


if __name__ == "__main__":
    unittest.main()
