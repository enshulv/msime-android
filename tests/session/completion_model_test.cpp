#include "language_support.h"

#include "msime/capi/language_model.h"

#include <string>
#include <vector>

namespace {

const std::string kFavourite = "中华人民共和国";
const std::string kMine = "中华人民互助会";
const std::string kChosen = "中华人民解放军";

void install(MsimeSession *s, const std::string &binary) {
    MsimeLanguageModel *model = msime_language_model_open(binary.c_str());
    CHECK(model != nullptr);
    msime_set_language_model(s, model);
}

struct Session {
    std::string prefix;
    MsimeSession *s;

    Session(const std::string &name) : prefix(name) {
        write_dictionary(prefix + "_pinyin.msd", {{"zhong'hua'ren'min", "中华人民", 1000},
                                                  {"zhong'hua'ren'min'gong'he'guo", kFavourite, 10},
                                                  {"zhong'hua'ren'min'jie'fang'jun", kChosen, 10},
                                                  {"zhong'hua'ren'min'jie'fang'jun", "中化人民解放军", 500}});
        std::filesystem::remove_all(prefix + "_user");
        s = msime_create();
        CHECK(msime_init(s, (prefix + "_pinyin.msd").c_str(), "", (prefix + "_user").c_str()) == 1);
        msime_set_scheme(s, 0);
    }

    ~Session() {
        msime_destroy(s);
        std::filesystem::remove_all(prefix + "_user");
        std::filesystem::remove_all(prefix + "_pinyin.msd");
    }

    Session(const Session &) = delete;
    Session &operator=(const Session &) = delete;

    std::string completion() const {
        msime_clear(s);
        type_letters(s, "zhonghuarenmin");
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            if (std::string(msime_candidate_source(s, i)) == "completion") {
                CHECK(i == 1);
                return msime_candidate_text(s, i);
            }
        }
        return {};
    }
};

void expect(const std::string &got, const std::string &expected, int line) {
    if (got == expected) return;
    std::printf("FAIL line %d: \"%s\", expected \"%s\"\n", line, got.c_str(), expected.c_str());
    ++g_failures;
}

#define EXPECT_COMPLETION(session, expected) expect((session).completion(), expected, __LINE__)

} // namespace

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string binary =
        build_model("completion_session", {{{"中华人民", -2.0}, {"共和国", -4.0}, {"解放军", -4.0}, {"互助会", -4.0}},
                                           {{"中华人民 共和国", -0.5}}});
    Session installed("completion_installed");
    EXPECT_COMPLETION(installed, "");
    install(installed.s, binary);
    EXPECT_COMPLETION(installed, kFavourite);
    msime_set_language_model(installed.s, nullptr);
    EXPECT_COMPLETION(installed, "");

    Session added("completion_added");
    install(added.s, binary);
    CHECK(msime_user_add_word(added.s, "zhong'hua'ren'min'hu'zhu'hui", kMine.c_str()) == 1);
    EXPECT_COMPLETION(added, kMine);

    Session chosen("completion_chosen");
    msime_clear(chosen.s);
    type_letters(chosen.s, "zhonghuarenminjiefangjun");
    CHECK(std::string(msime_candidate_text(chosen.s, 1)) == kChosen);
    msime_select(chosen.s, 1);
    install(chosen.s, binary);
    EXPECT_COMPLETION(chosen, kChosen);

    return report();
}
