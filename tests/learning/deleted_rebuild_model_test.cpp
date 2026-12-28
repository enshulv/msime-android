#include "language_support.h"

#include "deleted_support.h"

#include "msime/capi/language_model.h"

using namespace deleted_support;
using grid_fixture::typed;

int main() {
    const std::string binary = build_model("deleted_rebuild", {{{"我", -1.0},
                                                                {"是", -1.0},
                                                                {"学生", -1.0},
                                                                {"朋", -1.0},
                                                                {"购", -1.0},
                                                                {"碰", -3.0},
                                                                {"够", -3.0},
                                                                {"士", -3.0}},
                                                               {{"我 是", -0.1}, {"朋 购", -0.1}}});
    MsimeLanguageModel *model = msime_language_model_open(binary.c_str());
    CHECK(model != nullptr);
    {
        grid_fixture::Session session("deleted_rebuild_model", words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 0);
        msime_set_language_model(s, model);
        forget(s, "wo'shi", "我是");
        CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
        forget(s, "peng'gou", "朋购");
        for (const auto &[keys, word] : {std::pair<const char *, const char *>{"woshi", "我是"}, {"penggou", "朋购"}}) {
            typed(s, keys);
            CHECK(!has_candidate(s, word));
            CHECK(has_sentence(s));
        }
        typed(s, "woshixuesheng");
        CHECK(shows(s, "我是学生"));
        typed(s, "woshipenggou");
        CHECK(shows(s, "朋购"));
        msime_set_language_model(s, nullptr);
    }
    std::remove(binary.c_str());
    return report();
}
