#include "grid_fixture.h"

#include "msime/syllables.h"

#include <fstream>
#include <set>

int main(int argc, char **argv) {
    const std::string directory = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    std::ifstream table(directory + "/syllable_frequency.tsv");
    std::set<std::string> counted;
    std::string line;
    while (std::getline(table, line)) {
        if (line.empty() || line[0] == '#') continue;
        counted.insert(line.substr(0, line.find('\t')));
    }
    std::string uncounted;
    for (const auto &syllable : msime::intact_syllables()) {
        if (counted.count(msime::canonical_umlaut(syllable)) == 0) uncounted += syllable + " ";
    }
    CHECK_TEXT(uncounted, std::string("zhei "));
    return report();
}
