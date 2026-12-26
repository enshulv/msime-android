#include "msime/capi/dictionary.h"
#include "msime/capi/wubi.h"
#include "support.h"

#include <fstream>
#include <iterator>

namespace {

constexpr int kEnglishKind = 4;
constexpr long long kAtMinuteZero = 981172806;

bool stored(const std::string &directory, long long seconds) {
    for (const auto &file : std::filesystem::directory_iterator(directory)) {
        if (!file.is_regular_file()) continue;
        std::ifstream in(file.path(), std::ios::binary);
        const std::string bytes((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
        if (bytes.find(std::to_string(seconds)) != std::string::npos) return true;
    }
    return false;
}

template <class Write> bool stamped(Fixture &fixture, int minute, Write write) {
    msime_set_fixed_time(fixture.s, 2001, 2, 3, 4, minute, 6, 6);
    write(fixture.s);
    return stored(fixture.user_data, kAtMinuteZero + minute * 60);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "write_clock");
    CHECK(stamped(fixture, 1, [](MsimeSession *s) { CHECK(msime_user_add_word(s, "ni'hao", "泥嚎") == 1); }));
    CHECK(stamped(fixture, 2, [](MsimeSession *s) { CHECK(msime_user_remove_word(s, "泥嚎") == 1); }));
    CHECK(stamped(fixture, 3, [](MsimeSession *s) {
        type_letters(s, "shi");
        CHECK(msime_pin_candidate(s, msime_candidate_text(s, 2)) == 1);
        msime_clear(s);
    }));
    CHECK(stamped(fixture, 4, [](MsimeSession *s) { CHECK(msime_wubi_add_word(s, "bang", "帮手") == 1); }));
    CHECK(stamped(fixture, 5,
                  [](MsimeSession *s) { CHECK(msime_phrase_save(s, nullptr, nullptr, "dz", "地址", -1) == 0); }));
    CHECK(stamped(fixture, 6, [](MsimeSession *s) { CHECK(msime_phrase_delete(s, "dz", "地址") == 0); }));
    CHECK(stamped(fixture, 7, [](MsimeSession *s) {
        msime_dictionary_save(s, kEnglishKind, nullptr, nullptr, "zyzzyva", "zyzzyva", -1);
    }));
    CHECK(stamped(fixture, 8,
                  [](MsimeSession *s) { CHECK(msime_dictionary_delete(s, kEnglishKind, "zyzzyva", "zyzzyva") == 0); }));
    CHECK(stamped(fixture, 9, [](MsimeSession *s) { msime_dictionary_import(s, kEnglishKind, "qoph\tqoph\t1\n", 0); }));
    return report();
}
