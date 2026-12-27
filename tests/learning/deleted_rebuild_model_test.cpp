#include "language_support.h"

#include "deleted_support.h"

#include "msime/capi/language_model.h"

using namespace deleted_support;
using grid_fixture::typed;

int main() {
    const std::string binary = build_model(
        "deleted_rebuild",
        {{{"我", -1.0}, {"是", -1.0}, {"朋", -1.0}, {"购", -1.0}, {"碰", -3.0}, {"够", -3.0}}, {{"朋 购", -0.1}}});
    MsimeLanguageModel *model = msime_language_model_open(binary.c_str());
    CHECK(model != nullptr);
    {
        grid_fixture::Session session("deleted_rebuild_model", words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 0);
        msime_set_language_model(s, model);
        typed(s, "woshipenggou");
        CHECK(shows(s, "朋购"));
        CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
        forget(s, "peng'gou", "朋购");
        for (const char *keys : {"penggou", "woshipenggou"}) {
            typed(s, keys);
            CHECK(!shows(s, "朋购"));
            CHECK(has_sentence(s));
        }
        msime_set_scheme(s, 2);
        msime_set_grid(s, 0);
        typed(s, "967447364468");
        CHECK(!shows(s, "朋购"));
        msime_set_language_model(s, nullptr);
    }
    std::remove(binary.c_str());
    return report();
}
