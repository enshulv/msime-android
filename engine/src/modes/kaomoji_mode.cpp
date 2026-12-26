#include "modes/local_mode.h"

#include "msime/resources/local_tables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kLimit = 10;
constexpr size_t kConsidered = kLimit * 3;

class KaomojiMode : public LocalMode {
  public:
    KaomojiMode() : LocalMode(Guide::Kaomoji, &SchemeTraits::letter_modes, &SessionOptions::kaomoji_mode) {}

  protected:
    bool takes(const ModeContext &, std::string_view, char ch) const override {
        return is_ascii_letter(ch) || ch == '\'';
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const Spellings spellings = spellings_of(query, code);
        for (auto &text : kaomoji_by_code(spellings.all, spellings.preferred, kConsidered)) {
            if (out.size() >= kLimit) break;
            offer(query, out, std::move(text), Source::Kaomoji);
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_kaomoji_mode() {
    return std::make_unique<KaomojiMode>();
}

} // namespace msime
