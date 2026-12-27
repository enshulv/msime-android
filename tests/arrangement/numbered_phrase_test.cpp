#include "arrangement/mixed.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;

namespace {

Candidate word(const std::string &text, int fixed = 0) {
    Candidate candidate;
    candidate.text = text;
    candidate.source = Source::Quanpin;
    candidate.fixed_position = fixed;
    return candidate;
}

std::vector<std::string> arranged(arrangement::MixedSources sources) {
    arrangement::MixedContext context;
    context.input = "ni";
    std::vector<std::string> out;
    for (const auto &candidate : arrangement::arrange(std::move(sources), context)) out.push_back(candidate.text);
    return out;
}

} // namespace

int main() {
    arrangement::MixedSources sources;
    sources.ordinary = {word("一"), word("二"), word("逆"), word("三"), word("四"), word("六"), word("泥", 5)};
    sources.numbered.emplace_back(word("逆"), 2);
    const std::vector<std::string> expected{"一", "逆", "二", "三", "泥", "四", "六"};
    CHECK(arranged(std::move(sources)) == expected);
    return report();
}
