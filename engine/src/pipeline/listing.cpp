#include "msime/output.h"

#include "learning/selection.h"
#include "learning/writing_memory.h"

namespace msime {

void ShownText::relist(const std::vector<Candidate> &words, const SessionOptions &options, const UserDictionary *user) {
    listed_ = listing(words, options, [user](const Candidate &entry) {
        return user ? learning::remembered_writing(*user, entry) : std::string();
    });
}

const std::vector<Listed> &ShownText::listed(const std::vector<Candidate> &words) const {
    static const std::vector<Listed> none;
    return words.empty() ? none : listed_;
}

const Candidate *ShownText::word(const std::vector<Candidate> &words, size_t index) const {
    const auto &list = listed(words);
    return index < list.size() ? &words[list[index].word] : nullptr;
}

void ShownText::remember(const std::vector<Candidate> &words, size_t index, const SessionOptions &options,
                         UserDictionary *user) const {
    const Candidate *picked = word(words, index);
    const auto permit = LearningPermit::when(options.learning_enabled);
    if (!picked || !user || !permit) return;
    const Listed &entry = listed_[index];
    learning::remember_writing(*permit, *user, *picked, entry.standard ? std::string() : entry.writing);
}

Choice ShownText::choose(const std::vector<Candidate> &words, size_t index, std::optional<HanEdge> edge,
                         const SessionOptions &options, UserDictionary *user) const {
    const auto &list = listed(words);
    if (index >= list.size()) return {};
    const Listed &entry = list[index];
    Choice choice{entry.word, learning::picked_candidate(words, entry.word, edge), {}, entry.text};
    choice.written = choice.picked;
    if (!edge) {
        remember(words, index, options, user);
        return choice;
    }
    if (!entry.standard) {
        Candidate shown = words[entry.word];
        shown.text = entry.writing;
        choice.written = learning::picked_candidate({shown}, 0, edge);
    }
    choice.displayed = of(choice.written, options);
    return choice;
}

} // namespace msime
