#include <algorithm>
#include <cctype>
#include <fstream>
#include <iostream>
#include <map>
#include <memory>
#include <sstream>
#include <string>
#include <utility>
#include <vector>

#include "zinnia.h"

namespace {

constexpr int kSide = 1000;
constexpr int kBest = 12;

bool read_sample(const std::string &line, zinnia::Character &character, std::string &label) {
    const auto tab = line.find('\t');
    if (tab == std::string::npos) return false;
    label = line.substr(0, tab);
    character.clear();
    character.set_value(label.c_str());
    character.set_width(kSide);
    character.set_height(kSide);
    std::istringstream strokes(line.substr(tab + 1));
    std::string stroke;
    for (size_t id = 0; std::getline(strokes, stroke, ';'); ++id) {
        std::istringstream points(stroke);
        for (int x = 0, y = 0; points >> x >> y;) character.add(id, x, y);
    }
    return true;
}

int train(const char *samples, const char *model) {
    std::ifstream input(samples);
    const std::unique_ptr<zinnia::Trainer> trainer(zinnia::Trainer::create());
    const std::unique_ptr<zinnia::Character> character(zinnia::Character::create());
    std::string line, label;
    while (std::getline(input, line)) {
        if (!read_sample(line, *character, label) || !trainer->add(*character)) {
            std::cerr << "bad sample: " << line << '\n';
            return 1;
        }
    }
    return trainer->train(model) ? 0 : 1;
}

std::string folded(std::string label) {
    for (char &c : label) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return label == "0" ? "o" : label;
}

int evaluate(const char *model, const char *samples) {
    const std::unique_ptr<zinnia::Recognizer> recognizer(zinnia::Recognizer::create());
    if (!recognizer->open(model)) return 1;
    std::ifstream input(samples);
    const std::unique_ptr<zinnia::Character> character(zinnia::Character::create());
    std::string line, label;
    size_t total = 0, first = 0, folded_first = 0, within_five = 0;
    std::map<std::string, size_t> confusions;
    while (std::getline(input, line)) {
        if (!read_sample(line, *character, label)) return 1;
        const std::unique_ptr<zinnia::Result> result(recognizer->classify(*character, kBest));
        if (!result || result->size() == 0) return 1;
        const std::string best = result->value(0);
        ++total;
        first += best == label;
        folded_first += folded(best) == folded(label);
        for (size_t i = 0; i < std::min<size_t>(5, result->size()); ++i) {
            if (label == result->value(i)) {
                ++within_five;
                break;
            }
        }
        if (best != label) ++confusions[label + " as " + best];
    }
    if (total == 0) return 1;
    std::vector<std::pair<size_t, std::string>> worst;
    for (const auto &entry : confusions) worst.emplace_back(entry.second, entry.first);
    std::sort(worst.rbegin(), worst.rend());
    std::cout << "samples " << total << "\ntop1 " << 100.0 * first / total << "\ntop1-ignoring-case "
              << 100.0 * folded_first / total << "\ntop5 " << 100.0 * within_five / total << '\n';
    for (size_t i = 0; i < std::min<size_t>(20, worst.size()); ++i)
        std::cout << "confused " << worst[i].second << ' ' << worst[i].first << '\n';
    return 0;
}

} // namespace

int main(int argc, char **argv) {
    const std::string mode = argc == 4 ? argv[1] : "";
    if (mode == "train") return train(argv[2], argv[3]);
    if (mode == "eval") return evaluate(argv[2], argv[3]);
    std::cerr << "usage: latin_train train <samples> <model> | eval <model> <samples>\n";
    return 2;
}
