#include "language_support.h"
#include "msime/neural/neural.h"
#include "neural_model.h"

#include <filesystem>
#include <vector>

namespace {

constexpr int kPlacementSecond = 0;

struct Row {
    std::string text, source, annotation;
};

std::vector<Row> rows(MsimeSession *s) {
    std::vector<Row> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        out.push_back({msime_candidate_text(s, i), msime_candidate_source(s, i), msime_candidate_annotation(s, i)});
    }
    return out;
}

std::string listed(MsimeSession *s) {
    std::string out;
    for (const auto &row : rows(s)) out += row.text + ":" + row.source + row.annotation + ";";
    return out;
}

std::string sentences(MsimeSession *s) {
    std::string out;
    for (const auto &row : rows(s)) {
        if (row.source == "sentence") out += row.text + row.annotation + ";";
    }
    return out;
}

void type(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
}

int rank(MsimeSession *s, MsimeNeuralModel *model, const char *context, int sentence, int words) {
    MsimeNeuralJob *job = msime_neural_prepare(s, sentence, words);
    if (!job) return -1;
    msime_neural_run(model, job, context);
    const int applied = msime_neural_apply(s, job);
    msime_neural_job_free(job);
    return applied;
}

MsimeNeuralModel *favouring(const std::vector<std::pair<std::string, float>> &characters) {
    neural_fixture::write_file("neural_session.safetensors", neural_fixture::unigram_bytes(characters));
    MsimeNeuralModel *model = msime_neural_open("neural_session.safetensors");
    std::remove("neural_session.safetensors");
    return model;
}

} // namespace

int main() {
    std::filesystem::remove_all("neural_session_user.dict");
    std::filesystem::remove_all("neural_grid_user.dict");
    write_dictionary("neural_session.dict", {{"wo", "我", 900000},
                                             {"wo", "窝", 100000},
                                             {"xiang", "想", 800000},
                                             {"xiang", "象", 200000},
                                             {"ni", "你", 900000},
                                             {"ni", "泥", 100000},
                                             {"ta", "他", 900000},
                                             {"ta", "她", 100000},
                                             {"ta", "它", 50000},
                                             {"ta", "塔", 20000}});
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, "neural_session.dict", "", "neural_session_user.dict") == 1);
    msime_set_scheme(s, 0);
    CHECK(msime_set_option_by_key(s, "android.learning", 0) == 1);

    CHECK(msime_neural_open(nullptr) == nullptr);
    CHECK(msime_neural_open("neural_session.dict") == nullptr);
    CHECK(msime_neural_open("neural_session_absent") == nullptr);

    MsimeNeuralModel *odd = favouring({{"窝", 8.0f}, {"象", 8.0f}, {"泥", 8.0f}});
    MsimeNeuralModel *common = favouring({{"我", 8.0f}, {"想", 8.0f}, {"你", 8.0f}});
    CHECK(odd != nullptr && common != nullptr);

    CHECK(msime_neural_prepare(s, 1, 1) == nullptr);
    CHECK(msime_neural_prepare(nullptr, 1, 1) == nullptr);

    type(s, "woxiangni");
    const std::string plain = listed(s);
    CHECK(sentences(s) == "我想你;");
    CHECK(msime_neural_prepare(s, 0, 0) == nullptr);

    CHECK(rank(s, odd, "", 1, 0) == 1);
    CHECK(sentences(s) == "窝象泥;我想你;");
    std::string expected = plain;
    expected.insert(expected.find("我想你:"), "窝象泥:sentence;");
    CHECK(listed(s) == expected);

    type(s, "woxiangni");
    CHECK(listed(s) == plain);

    CHECK(rank(s, common, "", 1, 0) == 1);
    CHECK(listed(s) == plain);

    CHECK(msime_set_option_by_key(s, "association.sentence_source_badge", 1) == 1);
    type(s, "woxiangni");
    CHECK(sentences(s) == "我想你〔Trigram〕;");
    CHECK(rank(s, common, "", 1, 0) == 1);
    CHECK(sentences(s) == "我想你〔Trigram〕〔神经K〕;");
    type(s, "woxiangni");
    CHECK(rank(s, odd, "", 1, 0) == 1);
    CHECK(sentences(s) == "窝象泥〔神经K〕;我想你〔Trigram〕;");
    CHECK(msime_set_option_by_key(s, "association.sentence_source_badge", 0) == 1);

    msime_set_option(s, 2, 0);
    type(s, "woxiangni");
    CHECK(sentences(s).empty());
    CHECK(rank(s, odd, "", 1, 0) == 1);
    CHECK(sentences(s) == "窝象泥;");
    msime_set_option(s, 2, 1);

    type(s, "woxiangni");
    CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", "窝象泥", "", kPlacementSecond) == 1);
    const std::string clouded = listed(s);
    CHECK(rank(s, odd, "", 1, 0) == 0);
    CHECK(listed(s) == clouded);
    CHECK(msime_set_option_by_key(s, "association.sentence_show_next_on_duplicate", 1) == 1);
    type(s, "woxiangni");
    CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", "窝象泥", "", kPlacementSecond) == 1);
    CHECK(rank(s, odd, "", 1, 0) == 1);
    CHECK(rows(s).size() > 3 && sentences(s).find("窝象泥") == std::string::npos);
    CHECK(sentences(s) != "我想你;");
    CHECK(msime_set_option_by_key(s, "association.sentence_show_next_on_duplicate", 0) == 1);

    type(s, "woxiangn");
    CHECK(msime_neural_prepare(s, 1, 0) == nullptr);
    type(s, "wxn");
    CHECK(msime_neural_prepare(s, 1, 0) == nullptr);
    type(s, "wo");
    CHECK(msime_neural_prepare(s, 1, 0) == nullptr);

    type(s, "woxiangni");
    MsimeNeuralJob *stale = msime_neural_prepare(s, 1, 0);
    CHECK(stale != nullptr);
    msime_neural_run(odd, stale, "");
    type_letters(s, "h");
    const std::string typed_on = listed(s);
    CHECK(msime_neural_apply(s, stale) == 0);
    CHECK(listed(s) == typed_on);
    msime_neural_job_free(stale);

    type(s, "woxiangni");
    MsimeNeuralJob *unrun = msime_neural_prepare(s, 1, 0);
    CHECK(msime_neural_apply(s, unrun) == 0);
    CHECK(listed(s) == plain);
    msime_neural_job_free(unrun);

    type(s, "woxiangni");
    MsimeNeuralJob *cancelled = msime_neural_prepare(s, 1, 0);
    msime_neural_job_cancel(cancelled);
    msime_neural_run(odd, cancelled, "");
    CHECK(msime_neural_apply(s, cancelled) == 0);
    CHECK(listed(s) == plain);
    msime_neural_job_free(cancelled);

    MsimeNeuralModel *bent = favouring({{"塔", 9.0f}, {"它", 7.0f}, {"她", 5.0f}, {"他", 1.0f}});
    type(s, "ta");
    const std::string single = listed(s);
    CHECK(single.rfind("他:quanpin", 0) == 0);
    CHECK(rank(s, bent, "", 0, 1) == 0);
    CHECK(listed(s) == single);
    CHECK(rank(s, bent, "你好", 0, 1) == 1);
    CHECK(listed(s).find("塔") < listed(s).find("它"));
    CHECK(listed(s).find("它") < listed(s).find("她"));
    CHECK(listed(s).find("她") < listed(s).find("他"));
    CHECK(rows(s).front().text == "塔");
    CHECK(rows(s).size() == 4);
    msime_clear(s);
    type_letters(s, "ta");
    CHECK(listed(s) == single);

    type(s, "taxiang");
    const std::vector<Row> before = rows(s);
    rank(s, bent, "你好", 0, 1);
    const std::vector<Row> after = rows(s);
    CHECK(before.size() == after.size());
    for (size_t i = 0; i < before.size() && i < after.size(); ++i) {
        if (before[i].source == "sentence" || before[i].text == "他") CHECK(after[i].text == before[i].text);
    }

    msime_set_scheme(s, 3);
    type(s, "wo");
    CHECK(msime_neural_prepare(s, 1, 1) == nullptr);
    msime_set_scheme(s, 0);

    type(s, "woxiangni");
    CHECK(rank(s, odd, "", 1, 0) == 1);
    int chosen = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "窝象泥") chosen = i;
    }
    CHECK(chosen >= 0 && std::string(msime_select(s, chosen)) == "窝象泥");
    CHECK(msime_composing(s) == 0);
    type(s, "woxiangni");
    CHECK(listed(s) == plain);

    write_dictionary("neural_grid.dict",
                     {{"wo", "我", 900000}, {"xiang", "想", 800000}, {"yo", "哟", 1000}, {"zhang", "张", 1000}});
    MsimeSession *grid = msime_create();
    CHECK(msime_init(grid, "neural_grid.dict", "", "neural_grid_user.dict") == 1);
    msime_set_scheme(grid, 2);
    msime_set_grid(grid, 0);
    CHECK(msime_set_option_by_key(grid, "android.learning", 0) == 1);
    MsimeNeuralModel *distant = favouring({{"哟", 8.0f}, {"张", 8.0f}});

    msime_clear(grid);
    type_digits(grid, "9694264");
    const std::string decoded = listed(grid);
    CHECK(sentences(grid) == "我想woxiang;我张wozhang;哟想yoxiang;哟张yozhang;");
    CHECK(rank(grid, distant, "", 1, 0) == 1);
    CHECK(sentences(grid) == "哟张yozhang;我想woxiang;我张wozhang;哟想yoxiang;");
    const std::string ranked = listed(grid);

    msime_clear(grid);
    type_digits(grid, "9694264");
    CHECK(listed(grid) == decoded);
    CHECK(rank(grid, distant, "", 1, 0) == 1);
    CHECK(listed(grid) == ranked);

    msime_clear(grid);
    type_digits(grid, "96942");
    CHECK(msime_neural_prepare(grid, 1, 0) == nullptr);
    msime_neural_free(distant);
    msime_destroy(grid);
    std::remove("neural_grid.dict");
    std::filesystem::remove_all("neural_grid_user.dict");

    msime_neural_job_cancel(nullptr);
    msime_neural_job_free(nullptr);
    msime_neural_free(nullptr);
    msime_neural_free(odd);
    msime_neural_free(common);
    msime_neural_free(bent);
    msime_destroy(s);
    std::remove("neural_session.dict");
    std::filesystem::remove_all("neural_session_user.dict");
    return report();
}
