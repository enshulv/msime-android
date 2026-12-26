#include "msime/neural/neural.h"

#include "arrangement/externals.h"
#include "capi/handle.h"
#include "msime/lookup/sentence.h"
#include "msime/resources/language_model.h"
#include "msime/types/scheme_traits.h"
#include "rerank_cache.h"
#include "rerankable.h"
#include "scorer.h"

#include <algorithm>
#include <atomic>
#include <memory>
#include <numeric>

using namespace msime;

namespace msime {

bool full_reading_word(const Candidate &candidate) {
    return candidate.whole && candidate.fixed_position == 0 && candidate.source.traits().rerank == Rerank::Reranked;
}

} // namespace msime

namespace {

constexpr size_t kSentenceAlternatives = 12;
constexpr size_t kRerankedWords = 32;
constexpr const char *kBadge = "〔神经K〕";

bool reads_pinyin(const SessionOptions &options) {
    return options.mode == InputMode::Chinese && traits_of(options.scheme).spells_pinyin;
}

std::vector<std::string> by_score(const std::vector<std::string> &texts, const std::vector<float> &scores) {
    std::vector<size_t> order(texts.size());
    std::iota(order.begin(), order.end(), size_t{0});
    std::stable_sort(order.begin(), order.end(), [&](size_t a, size_t b) { return scores[a] > scores[b]; });
    std::vector<std::string> out;
    for (const size_t index : order) out.push_back(texts[index]);
    return out;
}

std::string key_of(const std::vector<RankedSentence> &choices, const std::string &text) {
    const auto found =
        std::find_if(choices.begin(), choices.end(), [&](const RankedSentence &choice) { return choice.text == text; });
    return found == choices.end() ? std::string() : found->key;
}

} // namespace

struct MsimeNeuralModel {
    neural::Scorer scorer;
    neural::RerankCache cache{};

    std::vector<float> score(const std::string &context, const std::vector<std::string> &candidates,
                             const std::atomic<bool> *cancelled) {
        return cache.scores(context, candidates, [&] { return scorer.score(context, candidates, cancelled); });
    }
};

struct MsimeNeuralJob {
    uint64_t version = 0;
    int consumed = 0;
    std::vector<RankedSentence> choices;
    bool show_next = false;
    bool badge = false;
    std::vector<std::string> sentences;
    std::vector<std::string> words;
    bool ran = false;
    std::atomic<bool> cancelled{false};
};

extern "C" {

MsimeNeuralModel *msime_neural_open(const char *path) {
    if (!path) return nullptr;
    auto model = neural::Model::load(path);
    return model ? new MsimeNeuralModel{neural::Scorer(std::move(model))} : nullptr;
}

void msime_neural_free(MsimeNeuralModel *model) {
    delete model;
}

MsimeNeuralJob *msime_neural_prepare(MsimeSession *handle, int choose_sentence, int rerank_words) {
    if (!handle) return nullptr;
    Session &session = handle->session;
    const SessionOptions &options = session.options();
    if (!session.composing() || !reads_pinyin(options)) return nullptr;
    const CompositionReading reading = session.reading();
    if (reading.taken_by_mode || reading.helpcode) return nullptr;

    auto job = std::make_unique<MsimeNeuralJob>();
    job->version = session.composition_version();
    job->consumed = static_cast<int>(session.raw().size());
    job->show_next = options.sentence_show_next_on_duplicate;
    job->badge = options.sentence_source_badge;

    if (choose_sentence && reading.sentences) {
        job->choices = reading.sentences(kSentenceAlternatives);
        for (const auto &choice : job->choices) job->sentences.push_back(choice.text);
    }
    if (rerank_words) {
        for (const auto &candidate : session.candidates()) {
            if (job->words.size() == kRerankedWords) break;
            if (full_reading_word(candidate)) job->words.push_back(candidate.text);
        }
        if (job->words.size() < 2) job->words.clear();
    }
    return job->sentences.empty() && job->words.empty() ? nullptr : job.release();
}

void msime_neural_job_free(MsimeNeuralJob *job) {
    delete job;
}

void msime_neural_job_cancel(MsimeNeuralJob *job) {
    if (job) job->cancelled.store(true);
}

void msime_neural_run(MsimeNeuralModel *model, MsimeNeuralJob *job, const char *context) {
    if (!model || !job) return;
    job->ran = true;
    const std::string before = context ? context : "";
    if (!job->sentences.empty()) {
        const auto scores = model->score(before, job->sentences, &job->cancelled);
        job->sentences = scores.empty() ? std::vector<std::string>() : by_score(job->sentences, scores);
    }
    if (before.empty()) job->words.clear();
    if (!job->words.empty()) {
        const auto scores = model->score(before, job->words, &job->cancelled);
        job->words = scores.empty() ? std::vector<std::string>() : by_score(job->words, scores);
    }
}

int msime_neural_apply(MsimeSession *handle, const MsimeNeuralJob *job) {
    if (!handle || !job || !job->ran || job->cancelled.load()) return 0;
    Session &session = handle->session;
    if (!session.composing() || job->version != session.composition_version()) return 0;
    auto &externals = session.state<arrangement::ExternalList>();
    bool changed = false;
    if (!job->words.empty()) {
        externals.reorder(job->version, job->words);
        changed = true;
    }
    const auto taken = [&](const std::string &text) {
        const auto &shown = session.candidates();
        return std::any_of(shown.begin(), shown.end(), [&](const Candidate &candidate) {
            return candidate.whole && candidate.text == text && candidate.source != Source::Sentence;
        });
    };
    for (const auto &text : job->sentences) {
        if (taken(text)) {
            if (job->show_next) continue;
            break;
        }
        Candidate row;
        row.text = text;
        row.key = key_of(job->choices, text);
        row.source = Source::Sentence;
        row.annotation = job->badge ? kBadge : "";
        row.consumed_raw = job->consumed;
        externals.add_sentence(job->version, std::move(row));
        changed = true;
        break;
    }
    if (changed) session.republish();
    return changed ? 1 : 0;
}

} // extern "C"
