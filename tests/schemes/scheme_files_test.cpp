#include "support.h"

#include "msime/capi/scheme_files.h"

#include <string>

namespace {

void a_builtin_layout_passes_its_own_check() {
    for (int scheme = 0; scheme < 9; ++scheme) {
        const std::string text = msime_builtin_shuangpin_layout(scheme);
        CHECK(!text.empty());
        const std::string report = msime_check_shuangpin_layout("custom/t", text.c_str());
        CHECK(!report.empty());
        CHECK(report.find('\n') == std::string::npos);
    }
    CHECK(std::string(msime_builtin_shuangpin_layout(9)).empty());
    CHECK(std::string(msime_builtin_shuangpin_layout(-1)).empty());
}

void errors_follow_the_display_name() {
    const std::string syntax = msime_check_shuangpin_layout("custom/t", "name = \"a\"\nbroken\n");
    CHECK(syntax == "\n2\t2");
    const std::string fields = msime_check_shuangpin_layout("custom/t", "name = \"我的\"\n");
    CHECK(fields.rfind("我的\n", 0) == 0);
    CHECK(fields.find("\n12\tzh") != std::string::npos);
}

void old_full_pinyin_contexts_become_the_keys_of_the_scheme() {
    const std::string xiaohe = msime_builtin_shuangpin_layout(0);
    const std::string keys =
        msime_encode_shuangpin_readings("custom/t", xiaohe.c_str(), "gong'shi\nzhong'guo\nni'h\nan\nzh'a\nni'qq");
    CHECK(keys == "gsui\nvsgo\nnih\nan\nvaa\n");
}

} // namespace

int main() {
    a_builtin_layout_passes_its_own_check();
    errors_follow_the_display_name();
    old_full_pinyin_contexts_become_the_keys_of_the_scheme();
    return report();
}
