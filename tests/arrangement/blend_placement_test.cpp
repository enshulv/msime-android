#include "arrangement/mixed.h"
#include "support.h"

#include <algorithm>
#include <string>
#include <vector>

using namespace msime;

namespace {

Candidate row(const std::string &text, Source source) {
    Candidate candidate;
    candidate.text = text;
    candidate.source = source;
    return candidate;
}

std::string marker(Blend blend) {
    return std::string("blend:") + traits_of(source_of(blend)).name;
}

arrangement::MixedSources blended_alone(Blend blend, size_t words) {
    arrangement::MixedSources sources;
    for (size_t i = 0; i < words; ++i) sources.ordinary.push_back(row("word" + std::to_string(i), Source::Quanpin));
    arrangement::put(sources, blend, {row(marker(blend), source_of(blend))});
    return sources;
}

bool lists(const std::vector<Candidate> &candidates, const std::string &text) {
    return std::any_of(candidates.begin(), candidates.end(), [&](const Candidate &c) { return c.text == text; });
}

void expect_listed(const std::vector<Candidate> &candidates, Blend blend) {
    if (lists(candidates, marker(blend))) return;
    std::printf("FAIL arrange() does not place %s\n", marker(blend).c_str());
    ++g_failures;
}

} // namespace

int main() {
    arrangement::MixedContext typed;
    typed.input = "xy";
    for (const size_t words : {0, 1, 12}) {
        arrangement::MixedSources together = blended_alone(Blend::None, words);
        for (const Blend blend : kBlends) {
            if (blend == Blend::None) continue;
            expect_listed(arrangement::arrange(blended_alone(blend, words), typed), blend);
            arrangement::put(together, blend, {row(marker(blend), source_of(blend))});
        }
        const std::vector<Candidate> all = arrangement::arrange(together, typed);
        for (const Blend blend : kBlends) {
            if (blend != Blend::None) expect_listed(all, blend);
        }
    }
    return report();
}
