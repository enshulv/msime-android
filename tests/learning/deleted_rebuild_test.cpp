#include "deleted_support.h"

using namespace deleted_support;
using grid_fixture::typed;

namespace {

void a_deleted_user_word_is_not_spelled_again(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
    forget(s, "peng'gou", "朋购");
    for (const char *keys : {"penggou", "woshipenggou", "penggoude"}) {
        typed(s, keys);
        CHECK(!shows(s, "朋购"));
        CHECK(has_sentence(s));
    }
    CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
    typed(s, "penggou");
    CHECK(has_candidate(s, "朋购"));
    typed(s, "woshipenggou");
    CHECK(shows(s, "朋购"));
    forget(s, "peng'gou", "朋购");
}

void a_deleted_shipped_word_is_not_spelled_again(MsimeSession *s) {
    forget(s, "shi'de", "是的");
    for (const char *keys : {"shide", "woshide"}) {
        typed(s, keys);
        CHECK(!shows(s, "是的"));
    }
    typed(s, "shideshi");
    CHECK(has_candidate(s, "是的士"));
}

void the_nine_key_grid_does_not_spell_it_again(MsimeSession *s) {
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    for (const char *keys : {"7364468", "967447364468"}) {
        typed(s, keys);
        CHECK(!shows(s, "朋购"));
        CHECK(has_sentence(s));
    }
    msime_set_scheme(s, 0);
}

} // namespace

int main() {
    {
        grid_fixture::Session session("deleted_rebuild", words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 0);
        a_deleted_user_word_is_not_spelled_again(s);
        a_deleted_shipped_word_is_not_spelled_again(s);
        the_nine_key_grid_does_not_spell_it_again(s);
    }
    return report();
}
