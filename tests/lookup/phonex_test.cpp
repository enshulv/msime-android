#include "lookup/phonex.h"
#include "support.h"

#include <utility>

int main() {
    const std::pair<const char *, const char *> vectors[] = {
        {"kerrage", "C62"},
        {"courage", "C62"},
        {"carriage", "C62"},
        {"Kresge", "C62"},
        {"conectivity", "C52313"},
        {"connectivity", "C52313"},
        {"conductivity", "C52313"},
        {"recieve", "R21"},
        {"receive", "R21"},
        {"goverment", "G153"},
        {"government", "G153"},
        {"helo", "A4"},
        {"knight", "N23"},
        {"nite", "N3"},
        {"philip", "F41"},
        {"filip", "F41"},
        {"write", "R3"},
        {"rite", "R3"},
        {"hammer", "A56"},
        {"amber", "A516"},
        {"lambda", "L513"},
        {"singing", "S5"},
        {"dance", "D52"},
        {"watch", "W2"},
        {"bottle", "B34"},
        {"lull", "L4"},
        {"yes", "A"},
        {"sass", "S"},
        {"s", ""},
        {"h", ""},
        {"", ""},
        {"boat", "B3"},
        {"tsar", "T26"},
        {"mndg", "M5"},
        {"sending", "S5"},
        {"don't", "D53"},
        {"123", ""},
    };
    for (const auto &[word, code] : vectors) {
        const std::string got = msime::phonex(word);
        if (got != code) std::printf("phonex(%s) = %s, want %s\n", word, got.c_str(), code);
        CHECK(got == code);
    }
    return report();
}
