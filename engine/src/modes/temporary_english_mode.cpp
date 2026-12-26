#include "modes/local_mode.h"

#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kCompletions = 50;

class TemporaryEnglishMode : public LocalMode {
  public:
    TemporaryEnglishMode() : LocalMode(Guide::TemporaryEnglish, &SchemeTraits::letter_modes, &SessionOptions::y_mode) {}

  protected:
    bool english() const override { return true; }

    bool takes(const ModeContext &, std::string_view, char ch) const override {
        return is_ascii_letter(ch) || ch == '\'';
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const Dictionary *english = query.resources.english;
        if (!english || !english->loaded()) return;
        const std::string typed(code);
        for (const auto *item : english->lookup_raw_prefix(typed, kCompletions)) {
            if (to_lower_ascii(item->value) == typed) continue;
            if (Candidate *added = offer(query, out, item->value, Source::English)) added->weight = item->weight;
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_temporary_english_mode() {
    return std::make_unique<TemporaryEnglishMode>();
}

} // namespace msime
