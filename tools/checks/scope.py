PRODUCT_ROOTS = ("engine/", "app/", "contracts/settings/", "gradle/", "settings.gradle.kts", "build.gradle.kts")
TEST_ROOTS = ("tests/", "app/src/test/", "app/src/androidTest/")
NOT_PRODUCT = ("app/lint.xml", "app/AGENTS.md", "engine/AGENTS.md")
GENERATED = ("engine/include/msime/options.h", "engine/src/options/options.cpp",
             "app/src/main/java/app/msime/android/settings/SettingKeys.kt",
             "app/src/main/java/app/msime/android/settings/SettingCatalog.kt",
             "engine/include/msime/types/bridge_enums.h",
             "app/src/main/java/app/msime/android/engine/BridgeEnums.kt",
             "app/src/main/java/app/msime/android/settings/ChineseScheme.kt",
             "app/src/main/java/app/msime/android/ime/SchemeNumbers.kt")


EXPECTED_ROOTS = ("tests/golden/expected/", "app/src/test/resources/golden/")


def expected_changes(changes):
    return sorted({path for _, old, new in changes for path in (old, new) if path.startswith(EXPECTED_ROOTS)})


GATE_PATHS = ("tools/", ".github/", ".githooks/", "contracts/boundaries.toml", "app/lint.xml", ".editorconfig",
              ".clang-format")


BUILD_TOOLS = "tools/dictionary/"


def is_gate(path):
    return not path.startswith(BUILD_TOOLS) and any(path == entry or (entry.endswith("/") and path.startswith(entry)) for entry in GATE_PATHS)


def is_product(path):
    if path.startswith(BUILD_TOOLS):
        return not path.startswith(BUILD_TOOLS + "tests/")
    return path.startswith(PRODUCT_ROOTS) and not path.startswith(TEST_ROOTS) and path not in NOT_PRODUCT


def product_changes(changes):
    return sorted({path for _, old, new in changes for path in (old, new) if is_product(path)})
