import unittest

from realrepo import JAVA, NET, RealRepoTest

NOOP = "app/src/test/kotlin/NoopTest.kt"


class CurrentTreeTest(RealRepoTest):
    def test_untouched_tree_passes(self):
        self.assertClean()


class OutsideRegisteredPlacesTest(RealRepoTest):
    def blocked(self, path, text, rule="location", needle=""):
        self.write(path, text)
        self.write(NOOP, "class NoopTest\n")
        self.assertBlocked(rule, needle or path.rsplit("/", 1)[-1])

    def test_debug_source_set_java(self):
        self.blocked("app/src/debug/java/app/msime/android/panels/Uploader.kt", NET % "app.msime.android.panels")

    def test_release_source_set(self):
        self.blocked("app/src/release/kotlin/app/msime/android/panels/Uploader.kt", NET % "app.msime.android.panels")

    def test_registered_debug_root_is_still_checked_for_network(self):
        self.blocked("app/src/debug/kotlin/app/msime/android/e2e/Uploader.kt", NET % "app.msime.android.e2e", "api")

    def test_package_one_level_short(self):
        self.blocked("app/src/main/java/app/msime/helpers/Uploader.kt", NET % "app.msime.helpers")

    def test_package_line_differs_from_directory(self):
        self.blocked(JAVA + "net/Uploader.kt", NET % "app.msime.android.keyboard")

    def test_kotlin_script_in_product_directory(self):
        self.blocked(JAVA + "panels/Uploader.kts", NET % "app.msime.android.panels")

    def test_new_gradle_module(self):
        self.replace("settings.gradle.kts", 'include(":app")', 'include(":app")\ninclude(":helper")')
        self.write("helper/build.gradle.kts", 'plugins {\n    id("com.android.library")\n}\n')
        self.write("helper/src/main/kotlin/x/Uploader.kt", NET % "x")
        self.assertBlocked("dependency-registry", ":helper")
        self.assertBlocked("location", "helper/build.gradle.kts")
        self.assertBlocked("location", "Uploader.kt")

    def test_network_header_in_jni_directory(self):
        self.replace("app/src/main/cpp/jni_bridge.cpp", "#include <string>\n",
                     "#include <sys/socket.h>\n#include <string>\n")
        self.write(NOOP, "class NoopTest\n")
        self.assertBlocked("api", "sys/socket.h")

    def test_java_networking_through_jni(self):
        self.append("app/src/main/cpp/jni_bridge.cpp", 'static const char *kUrl = "java/net/URL";\n')
        self.write(NOOP, "class NoopTest\n")
        self.assertBlocked("api", "java/net/URL")


class NetworkSpellingTest(RealRepoTest):
    def blocked(self, body):
        self.write(JAVA + "panels/Fetch.kt", "package app.msime.android.panels\n\n" + body + "\n")
        self.write(NOOP, "class NoopTest\n")
        self.assertBlocked("api", "Fetch.kt")

    def test_wildcard_import(self):
        self.blocked('import java.net.*\n\nfun read() = URL("https://example.invalid").readText()')

    def test_uri_to_url(self):
        self.blocked('fun read() = java.net.URI("https://example.invalid").toURL().readText()')

    def test_source_set_redirect(self):
        self.append("app/build.gradle.kts", '\nandroid.sourceSets["main"].java.srcDir("../tests")\n')
        self.assertBlocked("dependency-registry", "srcDir")


class DependencyRegistryTest(RealRepoTest):
    def declare(self, line):
        self.replace("app/build.gradle.kts", '    testImplementation("junit', "    %s\n    testImplementation(\"junit" % line)

    def test_unregistered_dependency(self):
        self.declare('implementation("com.squareup.okhttp3:okhttp:4.12.0")')
        self.assertBlocked("dependency-registry", "okhttp")

    def test_unregistered_test_dependency(self):
        self.declare('testImplementation("org.example:mock:1.0")')
        self.assertBlocked("dependency-registry", "org.example:mock")

    def test_file_dependency_and_outside_declaration(self):
        self.declare('implementation(fileTree("libs"))')
        self.assertBlocked("dependency-registry", "fileTree")
        self.append("app/build.gradle.kts", '\ndependencies.add("implementation", "a:b:1")\n')
        self.assertBlocked("dependency-registry", "dependencies.add")

    def test_a_package_named_api_inside_a_qualified_name_is_not_a_declaration(self):
        self.append("app/build.gradle.kts",
                    "\nval shown = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL\n")
        self.assertClean()

    def test_apply_script(self):
        self.append("build.gradle.kts", '\napply(from = "x.gradle")\n')
        self.assertBlocked("dependency-registry", "apply")

    def test_new_repository_and_wrapper_url(self):
        self.replace("settings.gradle.kts", "        mavenCentral()\n    }\n}\n\nrootProject",
                     '        mavenCentral()\n        maven("https://example.invalid/repo")\n    }\n}\n\nrootProject')
        self.assertBlocked("dependency-registry", "example.invalid")
        self.replace("gradle/wrapper/gradle-wrapper.properties", "services.gradle.org", "example.invalid")
        self.assertBlocked("dependency-registry", "distributionUrl")

    def test_registered_but_unused_entry(self):
        self.replace("app/build.gradle.kts", 'implementation("androidx.appcompat:appcompat:1.7.0")', "")
        self.assertBlocked("dependency-registry", "appcompat")

    def test_registering_the_dependency_passes_and_is_listed(self):
        line = 'testImplementation("org.example:mock:1.0")'
        self.declare(line)
        self.replace("contracts/dependencies.toml", "dependencies = [", "dependencies = [\n  '%s'," % line)
        self.assertClean()
        self.assertTrue(any("org.example:mock:1.0" in n for n in self.report().notes), self.report().notes)


class BinaryFileTest(RealRepoTest):
    def blocked(self, path):
        self.write(path, b"PK\x03\x04\0binary")
        self.write(NOOP, "class NoopTest\n")
        self.assertBlocked("asset", path)

    def test_jar_and_aar(self):
        self.blocked("app/libs/blob.jar")
        self.blocked("app/libs/blob.aar")

    def test_raw_resource(self):
        self.blocked("app/src/main/res/raw/model.bin")

    def test_text_in_raw_resources_is_registered_too(self):
        self.write("app/src/main/res/raw/model.txt", "weights\n")
        self.assertBlocked("asset", "model.txt")

    def test_binary_anywhere(self):
        self.blocked("engine/model.dat")


if __name__ == "__main__":
    unittest.main()
