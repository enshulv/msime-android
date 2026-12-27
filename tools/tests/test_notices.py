import unittest

from support import RepoTest

REGISTRY = """dependencies = [
  'implementation("com.example:shipped:1.0")',
  'releaseImplementation("com.example:released:2.0@aar")',
  'testImplementation("junit:junit:4.13.2")',
  'debugImplementation("com.example:debugonly:1.0")',
]
"""
BUILD = """dependencies {
    implementation("com.example:shipped:1.0")
    releaseImplementation("com.example:released:2.0@aar")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("com.example:debugonly:1.0")
}
"""


class NoticeTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("contracts/dependencies.toml", REGISTRY)
        self.write("app/build.gradle.kts", BUILD)

    def test_every_shipped_dependency_needs_its_coordinate_in_the_notice_file(self):
        self.write("NOTICE.md", "`com.example:shipped`\n")

        found = self.findings("notice")

        self.assertEqual(1, len(found), found)
        self.assertIn("com.example:released", str(found[0]))

    def test_a_longer_coordinate_does_not_stand_in_for_a_shorter_one(self):
        self.write("NOTICE.md", "`com.example:shipped-extra` `com.example:released`\n")

        self.assertBlocked("notice", "com.example:shipped")

    def test_a_complete_notice_file_passes(self):
        self.write("NOTICE.md", "`com.example:shipped`、com.example:released。\n")

        self.assertEqual([], self.findings("notice"))

    def test_vendored_sources_need_their_directory_in_the_notice_file(self):
        self.write("NOTICE.md", "`com.example:shipped` `com.example:released`\n")
        self.write("engine/src/borrowed/UPSTREAM.md", "# borrowed\n")

        self.assertBlocked("notice", "engine/src/borrowed")

        self.write("NOTICE.md", "`com.example:shipped` `com.example:released` `engine/src/borrowed/UPSTREAM.md`\n")
        self.assertEqual([], self.findings("notice"))

    def declare(self, notice):
        self.write("NOTICE.md", "`com.example:shipped` `com.example:released`\n" + notice)

    def package(self, *paths):
        listed = "".join('notices.from(rootProject.file("%s"))\n' % path for path in paths)
        self.write("app/build.gradle.kts", BUILD + listed)

    def test_a_licence_file_the_notice_names_has_to_exist(self):
        self.declare("全文在 `licenses/Missing.txt`。\n")
        self.package("licenses/Missing.txt")

        self.assertBlocked("notice", "licenses/Missing.txt")

    def test_a_licence_file_the_notice_names_has_to_be_packaged(self):
        self.declare("全文在 `licenses/Extra.txt` 与 `vendored/LICENSE`。\n")
        self.write("licenses/Extra.txt", "text\n")
        self.write("vendored/LICENSE", "text\n")
        self.package("licenses/Extra.txt")

        found = self.findings("notice")

        self.assertEqual(1, len(found), found)
        self.assertIn("vendored/LICENSE", str(found[0]))

    def test_a_licence_text_in_the_licences_directory_has_to_be_packaged(self):
        self.declare("")
        self.write("licenses/Forgotten.txt", "text\n")
        self.package()

        self.assertBlocked("notice", "licenses/Forgotten.txt")

    def test_packaged_texts_and_files_already_among_the_assets_pass(self):
        self.declare("`LICENSE`、`licenses/Extra.txt`、`app/src/main/assets/opencc/LICENSE`。\n")
        for path in ("LICENSE", "licenses/Extra.txt", "app/src/main/assets/opencc/LICENSE"):
            self.write(path, "text\n")
        self.package("LICENSE", "licenses/Extra.txt")

        self.assertEqual([], self.findings("notice"))


if __name__ == "__main__":
    unittest.main()
