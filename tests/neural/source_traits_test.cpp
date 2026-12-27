#include "support.h"

#include "neural/rerankable.h"

#include <iterator>
#include <string>

constexpr const char *kSources[] = {"quanpin",
                                    "wubi",
                                    "jianpin",
                                    "fuzzy",
                                    "sentence",
                                    "prefix",
                                    "user",
                                    "english",
                                    "english_phrase",
                                    "english_correction",
                                    "completion",
                                    "raw",
                                    "ninekey",
                                    "gridfiltered",
                                    "symbol",
                                    "emoji",
                                    "kaomoji",
                                    "datetime",
                                    "datemenu",
                                    "phrase",
                                    "vmode",
                                    "japanese",
                                    "radical",
                                    "superjianpin",
                                    "conversion",
                                    "correction",
                                    "latin",
                                    "cloud",
                                    "ai",
                                    "sense",
                                    "panel",
                                    "translated",
                                    ""};
static_assert(std::size(kSources) == msime::kSourceCount + 1, "say whether every source is reranked");

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    std::string reranked;
    for (const char *source : kSources) {
        msime::Candidate candidate;
        candidate.source = std::string(source);
        if (msime::full_reading_word(candidate)) reranked += std::string(source) + " ";
    }
    CHECK(reranked == "quanpin user ninekey ");
    return report();
}
