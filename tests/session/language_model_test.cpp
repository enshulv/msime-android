#include "language_support.h"

#include "msime/capi/language_model.h"

namespace {

std::string sentence_of(MsimeSession *s) {
    std::string out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) != "sentence") continue;
        out += std::string(msime_candidate_text(s, i)) + msime_candidate_annotation(s, i) + ";";
    }
    return out;
}

std::chrono::steady_clock::time_point running_out_clock() {
    static int seconds = 0;
    return std::chrono::steady_clock::time_point(std::chrono::seconds(++seconds));
}

std::string typed(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
    return join_candidates(s, 100);
}

std::string typed_digits(MsimeSession *s, const std::string &digits) {
    msime_clear(s);
    type_digits(s, digits);
    return join_candidates(s, 100);
}

} // namespace

int main() {
    write_dictionary("session_lm.dict", {{"wo", "我", 900000},
                                         {"wo", "窝", 100000},
                                         {"xiang", "想", 800000},
                                         {"xiang", "象", 200000},
                                         {"ni", "你", 900000},
                                         {"ni", "泥", 100000},
                                         {"mi", "米", 800000}});
    const std::string path =
        build_model("session_lm",
                    {{{"我", -1.0}, {"窝", -3.0}, {"想", -2.0}, {"象", -2.0}, {"你", -1.0}, {"米", -2.0}, {"泥", -3.0}},
                     {{"<s> 窝", -0.1}, {"窝 象", -0.1}, {"象 泥", -0.1}}});
    MsimeSession *s = msime_create();
    std::filesystem::remove_all("session_lm_user.dict");
    CHECK(msime_init(s, "session_lm.dict", "", "session_lm_user.dict") == 1);
    msime_set_scheme(s, 0);
    CHECK(msime_set_option_by_key(s, "android.learning", 0) == 1);

    msime_set_scheme(s, 2);
    typed_digits(s, "96"
                    "94264"
                    "64");
    CHECK(sentence_of(s).find("我想你woxiangni;") == 0);
    msime_set_scheme(s, 0);

    const std::string never_loaded = typed(s, "woxiangni");
    CHECK(sentence_of(s) == "我想你;");

    CHECK(msime_language_model_open("session_lm_missing.lm") == nullptr);
    CHECK(msime_language_model_open(nullptr) == nullptr);
    CHECK(msime_language_model_open("session_lm.dict") == nullptr);

    MsimeLanguageModel *model = msime_language_model_open(path.c_str());
    CHECK(model != nullptr);
    msime_set_language_model(s, model);
    typed(s, "woxiangni");
    CHECK(sentence_of(s) == "窝象泥;");

    s->session.set_sentence_clock(&running_out_clock);
    typed(s, "woxiangni");
    CHECK(sentence_of(s).find("窝象泥") == std::string::npos);
    msime_set_scheme(s, 2);
    typed_digits(s, "96"
                    "94264"
                    "64");
    CHECK(sentence_of(s).find("窝象泥") == std::string::npos);
    stop_sentence_clock(s);
    typed_digits(s, "96"
                    "94264"
                    "64");
    CHECK(sentence_of(s).find("窝象泥") == 0);
    msime_set_scheme(s, 0);
    typed(s, "woxiangni");
    CHECK(sentence_of(s) == "窝象泥;");

    CHECK(msime_set_option_by_key(s, "association.sentence_source_badge", 1) == 1);
    typed(s, "woxiangni");
    CHECK(sentence_of(s) == "窝象泥〔Trigram〕;");
    CHECK(msime_set_option_by_key(s, "association.sentence_source_badge", 0) == 1);

    msime_set_scheme(s, 2);
    typed_digits(s, "96"
                    "94264"
                    "64");
    CHECK(sentence_of(s) == "窝象泥woxiangni;");
    msime_set_scheme(s, 0);

    typed(s, "woxiangni");
    msime_set_language_model(s, nullptr);
    CHECK(sentence_of(s) == "窝象泥;");
    CHECK(typed(s, "woxiangni") == never_loaded);

    msime_set_language_model(s, msime_language_model_open(path.c_str()));
    msime_set_language_model(s, msime_language_model_open(path.c_str()));
    typed(s, "woxiangni");
    CHECK(sentence_of(s) == "窝象泥;");

    msime_language_model_free(msime_language_model_open(path.c_str()));
    msime_language_model_free(nullptr);
    msime_set_language_model(nullptr, msime_language_model_open(path.c_str()));

    msime_destroy(s);
    std::remove("session_lm.dict");
    std::filesystem::remove_all("session_lm_user.dict");
    std::remove(path.c_str());
    return report();
}
