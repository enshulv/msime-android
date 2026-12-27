#include "modes/local_mode.h"

#include "msime/resources/local_tables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kLimit = 50;

class RadicalMode : public LocalMode {
  public:
    RadicalMode() : LocalMode(Guide::Radical, &SchemeTraits::letter_modes, &SessionOptions::radical_mode) {}

  protected:
    bool takes(const ModeContext &context, std::string_view, char ch) const override {
        return is_ascii_letter(ch) || is_shuangpin_final_key(context, ch);
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const std::string typed(code);
        if (!query.traits.shuangpin_codes) {
            add(query, out, radicals_by_code({typed}, {typed}, kLimit));
            return;
        }
        const std::vector<std::string> whole = full_pinyin(query, code);
        const std::vector<std::string> open = open_pinyin(query, code);
        add(query, out, radicals_by_code(whole, whole.empty() ? open : whole, kLimit));
        add(query, out, radicals_by_code({typed}, {typed}, kLimit));
    }

  private:
    static void add(const Query &query, std::vector<Candidate> &out, const std::vector<RadicalMatch> &matches) {
        for (const auto &match : matches) {
            bool listed = false;
            for (const auto &candidate : out) listed = listed || candidate.text == match.character;
            if (listed || out.size() >= kLimit) continue;
            offer(query, out, match.character, Source::Radical, match.readings);
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_radical_mode() {
    return std::make_unique<RadicalMode>();
}

} // namespace msime
