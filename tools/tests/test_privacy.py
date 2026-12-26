import unittest

from support import RepoTest

CONTRACT = """\
spreading = ["setString"]
gates = ["ime/Service"]
holders = ["ime/Holder"]

[[exempt]]
file = "data/Lists"
functions = ["clear"]
why = "delete only"
"""

LISTS = """class Lists(private val file: File) {
    fun add(permit: RecordPermit, text: String) {
        if (permit.current) save(text)
    }

    fun clear() = save("")

    fun read(): String = file.readText()

    private fun save(text: String) {
        file.writeText(text)
    }
}"""


class PrivacyTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.kotlin("privacy/PrivacyGate.kt", "class PrivacyGate")
        self.write("contracts/privacy.toml", CONTRACT)
        self.kotlin("data/Lists.kt", LISTS)

    def assertLists(self, added, needle):
        self.kotlin("data/Lists.kt", LISTS[:-1] + added + "\n}")
        self.assertBlocked("privacy", needle)

    def test_the_registered_shape_is_clean(self):
        self.assertClean()

    def test_a_new_method_writing_through_a_private_helper_needs_a_permit(self):
        self.assertLists("    fun keep(text: String) = save(text)", "keep 会写盘")

    def test_a_nullable_permit_proves_nothing(self):
        self.assertLists("    fun keep(permit: RecordPermit?, text: String) = save(text)", "keep 会写盘")

    def test_a_block_body_and_a_new_file_are_both_seen(self):
        self.kotlin("data/Search.kt", "class Search {\n    fun note(typed: String) {\n        File(typed).appendText(typed)\n    }\n}")
        self.assertBlocked("privacy", "note 会写盘")

    def test_preferences_databases_and_native_writers_count_as_writes(self):
        for body in ("prefs.edit().putString(a, a).apply()", "database.execSQL(a)",
                     "LearningNative.nativeAddWord(1, a)", "settings.setString(a, a)", "a.let(settings::setString)"):
            with self.subTest(body):
                self.kotlin("data/Search.kt", "class Search {\n    fun note(a: String) {\n        %s\n    }\n}" % body)
                self.assertBlocked("privacy", "note 会写盘")

    def test_a_write_outside_any_function_is_blocked(self):
        self.kotlin("data/Search.kt", "val note = { typed: String -> File(typed).writeText(typed) }")
        self.assertBlocked("privacy", "方法之外")

    def test_a_second_overload_is_not_covered_by_the_first_registration(self):
        self.assertLists("    fun clear(text: String) = save(text)", "clear 会写盘")

    def test_a_registration_that_no_longer_writes_must_go(self):
        self.kotlin("data/Lists.kt", LISTS.replace('fun clear() = save("")', "fun clear() = Unit"))
        self.assertBlocked("privacy", "多登记了")

    def test_only_registered_files_build_a_gate(self):
        self.kotlin("ime/Service.kt", "val gate = PrivacyGate()")
        self.assertClean()
        self.kotlin("ime/Feature.kt", "val gate = PrivacyGate()")
        self.assertBlocked("privacy", "另建一个 PrivacyGate")

    def test_a_permit_may_not_be_kept(self):
        self.kotlin("ime/Holder.kt", "class Holder(private var permit: RecordPermit?)")
        self.assertClean()
        self.kotlin("ime/Feature.kt", "class Feature(private val permit: RecordPermit)")
        self.assertBlocked("privacy", "存成属性")

    def test_the_learning_switch_has_one_owner(self):
        self.kotlin("ime/Feature.kt", "fun on(e: Engine) = e.setOption(OPT_LEARNING, true)")
        self.assertBlocked("privacy", "学习开关")

    def test_a_permit_that_is_neither_checked_nor_passed_on_is_blocked(self):
        self.assertLists("    fun keep(permit: RecordPermit, text: String) = save(text)", "既不核对也不往下传")

    def test_passing_the_permit_on_counts_and_a_registered_late_write_is_allowed(self):
        self.kotlin("data/Lists.kt", LISTS[:-1] + "    fun keep(permit: RecordPermit, text: String) = add(permit, text)\n}")
        self.assertClean()
        self.write("contracts/privacy.toml", CONTRACT.replace('holders', 'deferred = ["data/Lists#keep"]\nholders'))
        self.kotlin("data/Lists.kt", LISTS[:-1] + "    fun keep(permit: RecordPermit, text: String) = save(text)\n}")
        self.assertClean()

    def test_a_permit_taken_outside_a_method_is_a_kept_permit_whatever_its_type(self):
        for kept in ("private val permit = privacy.permit()", "private val permit by lazy { privacy.permit() }"):
            with self.subTest(kept):
                self.kotlin("ime/Feature.kt", "class Feature(privacy: PrivacyGate) {\n    %s\n}" % kept)
                self.assertBlocked("privacy", "存成属性")

    def test_a_private_writer_wired_up_outside_a_method_is_seen(self):
        for wired in ("init {\n        typed { keep(it) }\n    }", "val listener = ::keep"):
            with self.subTest(wired):
                self.kotlin("data/Search.kt", "class Search {\n    %s\n\n    private fun keep(a: String) = File(a).appendText(a)\n}" % wired)
                self.assertBlocked("privacy", "方法之外")

    def test_the_learning_switch_by_key_and_a_gate_reference_are_blocked(self):
        self.kotlin("ime/Feature.kt", "class Feature {\n    fun on() = engine.setOptionByKey(SettingKeys.AndroidLearning.KEY, 1)\n}")
        self.assertBlocked("privacy", "学习开关")
        self.kotlin("ime/Feature.kt", "class Feature(private val gate: () -> PrivacyGate = ::PrivacyGate)")
        self.assertBlocked("privacy", "另建一个 PrivacyGate")


LEARNING = """namespace msime {
namespace {

void store(UserDictionary &user) {
    user.commit({});
}

} // namespace

void remember(const LearningPermit &, UserDictionary &user) {
    store(user);
}

} // namespace msime
"""


class EnginePrivacyTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.kotlin("privacy/PrivacyGate.kt", "class PrivacyGate")
        self.write("engine/include/msime/types/learning_permit.h", "class LearningPermit {};\n")
        self.write("contracts/privacy.toml", "spreading = []\n")

    def learning(self, added=""):
        self.write("engine/src/learning/words.cpp", LEARNING + added)

    def test_a_learning_writer_with_a_permit_is_clean(self):
        self.learning()
        self.assertEqual([], self.findings("privacy"))

    def test_a_writer_through_the_private_helper_needs_a_permit(self):
        self.learning("\nvoid note(UserDictionary &user) {\n    store(user);\n}\n")
        self.assertBlocked("privacy", "note 写用户数据")

    def test_a_direct_commit_outside_learning_is_seen(self):
        self.write("engine/src/pipeline/words.cpp", "bool note(Session &session) {\n    session->data->words().commit({});\n}\n")
        self.assertBlocked("privacy", "note 写用户数据")

    def test_a_stored_learning_permit_is_blocked(self):
        self.write("engine/src/pipeline/sticky.h", "struct Sticky {\n    std::optional<LearningPermit> permit;\n};\n")
        self.assertBlocked("privacy", "存成成员")

    def test_a_bare_commit_inside_learning_and_through_an_accessor_are_seen(self):
        self.learning("\nvoid Words::add() {\n    commit({});\n}\n")
        self.assertBlocked("privacy", "Words::add 写用户数据")
        self.write("engine/src/pipeline/words.cpp", "void note(Data &data) {\n    data.phrases().commit({});\n}\n")
        self.assertBlocked("privacy", "note 写用户数据")

    def test_a_permit_is_asked_for_with_the_learning_switch(self):
        self.learning("\nvoid note() {\n    const auto permit = LearningPermit::when(true);\n}\n")
        self.assertBlocked("privacy", "实参不是学习开关")


if __name__ == "__main__":
    unittest.main()
