#include "msime/capi.h"
#include "msime/capi/language_model.h"
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <sstream>
#include <string>

int main(int argc, char **argv) {
    if (argc < 4) return 64;
    MsimeSession *session = msime_create();
    if (!msime_init(session, argv[1], argv[2], argv[3])) {
        std::fprintf(stderr, "dictionaries did not load\n");
        return 2;
    }
    if (argc > 4) {
        MsimeLanguageModel *model = msime_language_model_open(argv[4]);
        if (!model) {
            std::fprintf(stderr, "language model did not load\n");
            return 3;
        }
        msime_set_language_model(session, model);
    }
    const char *shuangpin = std::getenv("MSIME_SHUANGPIN");
    if (shuangpin) msime_set_shuangpin(session, std::atoi(shuangpin));
    std::string line;
    while (std::getline(std::cin, line)) {
        const std::size_t tab = line.find('\t');
        const std::string letters = line.substr(0, tab);
        std::istringstream evidence(tab == std::string::npos ? std::string() : line.substr(tab + 1));
        msime_clear(session);
        msime_clear_user_data(session);
        const bool grid = !letters.empty() && letters.front() >= '2' && letters.front() <= '9';
        msime_set_scheme(session, grid ? 2 : shuangpin ? 1 : 0);
        int count = 0;
        std::string times;
        for (char letter : letters) {
            std::string neighbours;
            std::getline(evidence, neighbours, ';');
            std::istringstream each(neighbours);
            std::string one;
            while (std::getline(each, one, ',')) msime_land_next_letter(session, one[0], std::stoi(one.substr(1)));
            const auto start = std::chrono::steady_clock::now();
            if (grid) {
                msime_input_digit(session, letter);
            } else {
                msime_input_letter_as_typed(session, letter);
            }
            count = msime_candidate_count(session);
            if (count) msime_candidate_text(session, 0);
            const std::chrono::duration<double, std::milli> spent = std::chrono::steady_clock::now() - start;
            times += (times.empty() ? "" : ",") + std::to_string(spent.count());
        }
        for (int at = 0; at < 3; ++at) std::printf("%s\t", at < count ? msime_candidate_text(session, at) : "");
        std::printf("%s\n", times.c_str());
    }
    msime_destroy(session);
}
