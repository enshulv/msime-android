#pragma once

#include "msime/options.h"
#include "msime/types/candidate.h"

#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

std::string to_fullwidth(std::string_view text);
std::string to_halfwidth(std::string_view text);

enum class Region { Taiwan, HongKong };

Region region_for_country(std::string_view country);

class Converter {
  public:
    static Converter load(const std::string &directory);

    bool available() const;
    std::string traditional(std::string_view simplified, Region region) const;
    std::vector<std::string> writings(std::string_view simplified, Region region) const;
    std::string simplified(std::string_view traditional) const;

  private:
    struct Tables;
    std::shared_ptr<const Tables> tables_;
};

struct OutputRules {
    const Converter *converter = nullptr;
    Region region = Region::Taiwan;
    bool traditional = false;
    bool spacing = false;
    bool spacing_within_word = false;
    bool full_width = false;
    InputMode mode = InputMode::Chinese;
    InputScheme scheme = InputScheme::Quanpin;
};

OutputRules output_rules(const SessionOptions &options, const Converter *converter, Region region);
std::string display_text(const Candidate &candidate, const OutputRules &rules);
std::string keyed_text(std::string_view text, const OutputRules &rules);
std::string convert_text(std::string_view text, const OutputRules &rules);

struct ShownText {
    Converter converter;
    Region region = Region::Taiwan;

    std::string of(const Candidate &candidate, const SessionOptions &options) const;
    std::string of_word(const std::vector<Candidate> &shown, const SessionOptions &options,
                        const std::string &word) const;
    std::string keyed(std::string_view text, const SessionOptions &options) const;
    std::string converted(std::string_view text, const SessionOptions &options) const;
    std::string stored(const std::vector<Candidate> &shown, const SessionOptions &options,
                       const std::string &displayed) const;
};

} // namespace msime
