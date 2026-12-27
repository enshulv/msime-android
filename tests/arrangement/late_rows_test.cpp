#include "arrangement/externals.h"
#include "support.h"

using namespace msime;
using arrangement::ExternalList;

namespace {

Candidate row(const std::string &text, const char *source, bool whole = true, const std::string &annotation = "") {
    Candidate made;
    made.text = text;
    made.source = msime::CandidateSource(source);
    made.annotation = annotation;
    made.consumed_raw = 4;
    made.whole = whole;
    return made;
}

std::vector<Candidate> listed() {
    return {row("词一", source::kQuanpin), row("词二", source::kQuanpin), row("整句", source::kSentence, true, "A"),
            row("词三", source::kQuanpin), row("前", source::kQuanpin, false)};
}

std::string texts(const std::vector<Candidate> &candidates) {
    std::string out;
    for (const auto &candidate : candidates) out += candidate.text + candidate.annotation + ",";
    return out;
}

std::string shown(const ExternalList &externals, uint64_t version, std::vector<Candidate> candidates) {
    externals.insert_into(candidates, version, 4);
    return texts(candidates);
}

} // namespace

int main() {
    ExternalList none;
    CHECK(shown(none, 1, listed()) == texts(listed()));

    ExternalList fresh;
    fresh.add_sentence(1, row("神经", source::kSentence, true, "B"));
    CHECK(shown(fresh, 1, listed()) == "词一,词二,神经B,整句A,词三,前,");
    CHECK(shown(fresh, 2, listed()) == texts(listed()));
    CHECK(shown(fresh, 1, {row("词一", source::kQuanpin), row("前", source::kQuanpin, false)}) == "词一,神经B,前,");
    CHECK(shown(fresh, 1, {row("词一", source::kQuanpin)}) == "词一,神经B,");
    CHECK(shown(fresh, 1, {row("词一", source::kQuanpin), row("神经", source::kQuanpin)}) == "词一,神经,");

    ExternalList same;
    same.add_sentence(1, row("整句", source::kSentence, true, "B"));
    CHECK(shown(same, 1, listed()) == "词一,词二,整句AB,词三,前,");
    CHECK(shown(same, 1,
                {row("词一", source::kQuanpin), row("别句", source::kSentence), row("整句", source::kSentence)}) ==
          "词一,整句B,别句,");

    ExternalList ordered;
    ordered.reorder(1, {"词三", "缺", "词一", "词二", "前"});
    CHECK(shown(ordered, 1, listed()) == "词三,词一,整句A,词二,前,");
    CHECK(shown(ordered, 2, listed()) == texts(listed()));

    arrangement::MixedSources sources;
    sources.ordinary = listed();
    ordered.add_to(sources, 1, 4);
    CHECK(texts(sources.ordinary) == "词三,词一,整句A,词二,前,");
    return report();
}
