#pragma once

#include "modes/mode.h"

#include <string_view>

namespace msime {

class LocalMode : public Mode {
  public:
    std::optional<KeyAction> key(const ModeContext &context, const CompositionView &composition, char ch) const final;
    std::optional<size_t> pick(const ModeContext &context, const CompositionView &composition,
                               const std::vector<Candidate> &candidates, char ch) const final;
    std::optional<std::string> preedit(const ModeContext &context, const CompositionView &composition) const final;
    std::optional<SpaceAction> space(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const final;
    std::optional<SpaceAction> enter(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const final;
    bool releases(const ModeContext &context, const CompositionView &composition, char ch) const final;
    Guide guide() const final { return guide_; }
    bool offered(const ModeContext &context) const final;
    bool engaged(const ModeContext &context, const CompositionView &composition) const final;
    bool query(const Query &query, std::vector<Candidate> &out) const final;
    std::optional<std::string> spells_english(const Query &query) const final;

  protected:
    LocalMode(Guide guide, bool SchemeTraits::*capability, bool SessionOptions::*enabled)
        : guide_(guide), capability_(capability), enabled_(enabled) {}

    virtual bool lowercase_guide(const ModeContext &) const { return false; }
    virtual bool english() const { return false; }
    virtual bool lists_bare() const { return false; }
    virtual bool owns(std::string_view) const { return true; }
    virtual bool gives_up(std::string_view, char) const { return false; }
    virtual bool takes(const ModeContext &context, std::string_view code, char ch) const;
    virtual std::optional<size_t> choose(std::string_view code, const std::vector<Candidate> &candidates,
                                         char ch) const;
    virtual SpaceAction confirm(const std::vector<Candidate> &) const { return SpaceAction::CommitRaw; }
    virtual void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const = 0;

    struct Spellings {
        std::vector<std::string> all;
        std::vector<std::string> preferred;
    };

    static std::vector<std::string> full_pinyin(const Query &query, std::string_view code);
    static std::vector<std::string> open_pinyin(const Query &query, std::string_view code);
    static Spellings spellings_of(const Query &query, std::string_view code);
    static bool is_shuangpin_final_key(const ModeContext &context, char ch);

    static Candidate *offer(const Query &query, std::vector<Candidate> &out, std::string text, Source source,
                            std::string annotation = "");

  private:
    bool led(const ModeContext &context, const CompositionView &composition) const;

    Guide guide_;
    bool SchemeTraits::*capability_;
    bool SessionOptions::*enabled_;
};

} // namespace msime
