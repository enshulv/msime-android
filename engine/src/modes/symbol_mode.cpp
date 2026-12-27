#include "modes/local_mode.h"

#include "msime/resources/local_tables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kLimit = 200;

class SymbolMode : public LocalMode {
  public:
    SymbolMode() : LocalMode(Guide::Symbol, &SchemeTraits::letter_modes, &SessionOptions::symbol_mode) {}

  protected:
    bool takes(const ModeContext &context, std::string_view, char ch) const override {
        return is_ascii_letter(ch) || is_shuangpin_final_key(context, ch);
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        std::vector<std::string> codes{std::string(code)};
        for (auto &pinyin : full_pinyin(query, code)) codes.push_back(std::move(pinyin));
        for (auto &symbol : symbols_by_code(codes, kLimit)) {
            offer(query, out, std::move(symbol), Source::Symbol);
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_symbol_mode() {
    return std::make_unique<SymbolMode>();
}

} // namespace msime
