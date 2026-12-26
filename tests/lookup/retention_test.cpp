#include "msime/lookup/retention.h"

#include "support.h"

#include <map>

using msime::GridPath;

namespace {

std::map<std::string, std::vector<GridPath>> g_segments;
std::vector<std::string> g_asked;

std::vector<GridPath> segment(const std::string &rest) {
    g_asked.push_back(rest);
    const auto found = g_segments.find(rest);
    return found == g_segments.end() ? std::vector<GridPath>{} : found->second;
}

std::string text(const std::vector<GridPath> &paths) {
    std::string out;
    for (const auto &path : paths) {
        for (const auto &syllable : path.syllables) out += syllable + " ";
        out += path.tail_complete ? "| " : "~| ";
    }
    return out;
}

std::string retained(const std::vector<std::vector<std::string>> &previous, const std::string &codes) {
    return text(msime::retained_paths(previous, codes, segment));
}

} // namespace

int main() {
    g_segments = {{"42", {{{"ha"}, true}, {{"ga"}, true}, {{"g", "a"}, true}, {{"h"}, false}, {{"x"}, false}}},
                  {"2", {{{"a"}, true}}},
                  {"", {}}};

    CHECK(retained({{"ni", "q"}}, "6442") == "ni ha | ni ga | ni g a | ni h ~| ni q a | ");
    CHECK(retained({{"ni", "g"}}, "6442") == "ni ha | ni ga | ni g a | ni h ~| ");
    CHECK(retained({{"ni", "q"}, {"ni", "q"}}, "6442") == retained({{"ni", "q"}}, "6442"));
    CHECK(retained({{"ni", "qa"}}, "6442") == "ni ha | ni ga | ni g a | ni h ~| ni qa | ");
    CHECK(retained({{"ni", "hao"}}, "6442") == "ni ha | ni ga | ni g a | ni h ~| ");

    CHECK(retained({{"ni"}}, "64") == "ni | ");
    CHECK(retained({{"ni", "hao"}}, "64") == "");
    CHECK(retained({{}}, "6442") == "");
    CHECK(retained({}, "6442") == "");

    CHECK(retained({{"ni", "g"}}, "64499").empty());

    g_asked.clear();
    std::vector<std::vector<std::string>> many;
    for (int i = 0; i < 12; ++i) many.push_back({std::string(1, static_cast<char>('a' + i)), "a"});
    const auto paths = msime::retained_paths(many, "142", segment);
    CHECK(paths.size() == 40);
    CHECK(paths.front().syllables.front() == "a");
    CHECK(paths.back().syllables.front() == "h");

    return report();
}
