JAVA = "app/src/main/java/app/msime/android/"

BOUNDARIES = """\
[repo]
code_roots = [
  "engine/src",
  "engine/include/msime",
  "app/src/main/java",
  "app/src/main/kotlin",
  "app/src/main/cpp",
  "app/src/debug/kotlin",
  "app/src/test/java",
  "app/src/test/kotlin",
  "tests",
  "tools",
]
test_source_roots = ["app/src/test/java", "app/src/test/kotlin"]
build_scripts = ["settings.gradle.kts", "build.gradle.kts", "app/build.gradle.kts"]
root_files = ["gradlew.bat"]

[engine]
source_roots = ["engine/src", "engine/include/msime"]
layers = [
  ["utf8"],
  ["types"],
  ["learning", "options"],
  ["providers"],
  ["session"],
]

[android]
source_roots = ["app/src/main/java", "app/src/main/kotlin", "app/src/debug/kotlin"]
package = "app.msime.android"

[android.packages]
ime = ["keyboard", "panels", "settings", "theme"]
keyboard = ["candidates", "panels", "theme"]
candidates = ["theme"]
panels = ["keyboard", "theme"]
settings = ["theme"]
theme = ["settings"]
e2e = []

[[limit]]
name = "Session"
paths = ["engine/src/session.cpp", "engine/src/session"]
max_lines = 50

[[limit]]
name = "MsimeInputService"
paths = ["app/src/main/java/app/msime/android/core/MsimeInputService"]
max_lines = 40

[legacy]
java_max = 0
java = []

engine_files_max = 0
engine_files = []

android_files_max = 1
dependency_max = 0
api_max = 2

[[legacy.android_file]]
file = "core/MsimeInputService"
acts_as = "ime"

[[legacy.api]]
rule = "input-connection"
file = "core/MsimeInputService"
max = 3

[[legacy.api]]
rule = "shared-preferences"
file = "theme/ThemeManager"
max = 1
"""

LINT = """\
<?xml version="1.0" encoding="utf-8"?>
<lint>
    <issue id="MissingPermission">
        <ignore regexp="input[/\\\\]InputFeedbacks\\.(java|kt)" />
    </issue>
</lint>
"""

SERVICE = """\
package app.msime.android.core

import android.view.inputmethod.InputConnection

class MsimeInputService {
    var lastEnglishPunctuation = ","

    fun space(ic: InputConnection) {
        ic.commitText("$lastEnglishPunctuation ", 1)
    }

    fun finish(ic: InputConnection) {
        ic.setComposingText("", 1)
        ic.finishComposingText()
    }
}
"""

THEME = """\
[[setting]]
key = "android.key_radius"
storage = "key_radius"
type = "int"
default = 6
min = 0
max = 24
scope = "app"
secret = false
title = "按键圆角（dp）"

[[setting]]
key = "android.keyboard_theme"
storage = "keyboard_theme"
type = "enum"
default = "auto"
values = ["auto", "material_light", "material_dark", "transparent_dark"]
scope = "app"
secret = false
title = "键盘主题"
"""

LANGUAGE = """\
[[setting]]
key = "android.japanese_mode"
storage = "japanese_mode"
type = "enum"
default = "chinese"
values = ["chinese", "japanese"]
stored_as = "bool"
scope = "app"
secret = false
title = "日语模式"
"""

FILES = {
    ".clang-format": "BasedOnStyle: LLVM\n",
    ".editorconfig": "root = true\n",
    ".githooks/pre-push": "#!/bin/sh\n",
    "settings.gradle.kts": """\
pluginManagement {
    repositories {
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "sample"
include(":app")
""",
    "build.gradle.kts": 'plugins {\n    id("com.android.application") version "8.5.2" apply false\n}\n',
    "app/build.gradle.kts": """\
plugins {
    id("com.android.application")
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
""",
    "gradle/wrapper/gradle-wrapper.properties":
        "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.7-bin.zip\n",
    "contracts/dependencies.toml": """\
modules = ['include(":app")']
plugins = ['id("com.android.application") version "8.5.2" apply false', 'id("com.android.application")']
repositories = ["google()", "mavenCentral()"]
dependencies = [
  'implementation("androidx.appcompat:appcompat:1.7.0")',
  'testImplementation("junit:junit:4.13.2")',
]
distributions = ['distributionUrl=https\\://services.gradle.org/distributions/gradle-8.7-bin.zip']
""",
    "contracts/boundaries.toml": BOUNDARIES,
    "contracts/assets.toml": "max_unknown = 0\n",
    "contracts/settings/theme.toml": THEME,
    "contracts/settings/language_mode.toml": LANGUAGE,
    "engine/src/session.cpp": "int sessionCount() {\n    return 1;\n}\n",
    "engine/src/learning/selection.cpp": "constexpr int kAddedWordWeight = 10;\n",
    "engine/src/providers/providers.h": "#pragma once\n",
    "tests/support.h": "#pragma once\n",
    "tests/learning/pin_test.cpp":
        '#include "support.h"\n\nint main() {\n    CHECK(1 == 1);\n    CHECK(2 == 2);\n    return report();\n}\n',
    "tests/run_tests.sh": "#!/bin/sh\n",
    "tests/golden/expected/other.txt": "ni 你\n",
    "app/lint.xml": LINT,
    "app/src/main/AndroidManifest.xml": '<manifest xmlns:android="http://schemas.android.com/apk/res/android" />\n',
    "app/src/main/cpp/jni_bridge.cpp": "#include <string>\n",
    JAVA + "core/MsimeInputService.kt": SERVICE,
    JAVA + "ime/KeyDispatch.kt": "package app.msime.android.ime\n\nclass KeyDispatch\n",
    JAVA + "theme/ThemeManager.kt":
        'package app.msime.android.theme\n\nfun read(context: Any) = context.getSharedPreferences("theme", 0)\n',
    JAVA + "keyboard/KeyboardView.kt": "package app.msime.android.keyboard\n\nclass KeyboardView\n",
    "app/src/test/kotlin/app/msime/android/settings/SettingsStoreTest.kt":
        "package app.msime.android.settings\n\nclass SettingsStoreTest\n",
}
