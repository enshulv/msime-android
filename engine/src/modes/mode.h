#pragma once

#include "msime/types/candidate.h"
#include "msime/types/key_result.h"
#include "msime/types/mode_guide.h"
#include "msime/types/space_action.h"
#include "query/query.h"

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

struct ModeContext {
    const SessionOptions &options;
    SchemeTraits traits;
    const QuickPhrases *phrases;
};

class Mode {
  public:
    virtual ~Mode() = default;

    virtual std::optional<KeyAction> key(const ModeContext &, const CompositionView &, char) const {
        return std::nullopt;
    }
    virtual std::optional<size_t> pick(const ModeContext &, const CompositionView &, const std::vector<Candidate> &,
                                       char) const {
        return std::nullopt;
    }
    virtual std::optional<std::string> preedit(const ModeContext &, const CompositionView &) const {
        return std::nullopt;
    }
    virtual std::optional<SpaceAction> space(const ModeContext &, const CompositionView &,
                                             const std::vector<Candidate> &) const {
        return std::nullopt;
    }
    virtual std::optional<SpaceAction> enter(const ModeContext &, const CompositionView &,
                                             const std::vector<Candidate> &) const {
        return std::nullopt;
    }
    virtual bool releases(const ModeContext &, const CompositionView &, char) const { return false; }
    virtual Guide guide() const { return Guide::None; }
    virtual bool offered(const ModeContext &) const { return false; }
    virtual bool engaged(const ModeContext &, const CompositionView &) const { return false; }
    virtual std::optional<std::string> spells_english(const Query &) const { return std::nullopt; }
    virtual bool query(const Query &query, std::vector<Candidate> &out) const = 0;
};

class ModeSet {
  public:
    ModeSet();
    std::optional<KeyAction> key(const ModeContext &context, const CompositionView &composition, char ch) const;
    std::optional<size_t> pick(const ModeContext &context, const CompositionView &composition,
                               const std::vector<Candidate> &candidates, char ch) const;
    std::optional<std::string> preedit(const ModeContext &context, const CompositionView &composition) const;
    std::optional<SpaceAction> space(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const;
    std::optional<SpaceAction> enter(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const;
    bool releases(const ModeContext &context, const CompositionView &composition, char ch) const;
    std::string offered(const ModeContext &context) const;
    char active(const ModeContext &context, const CompositionView &composition) const;
    bool drops(const ModeContext &before, const ModeContext &after, const CompositionView &composition) const;
    bool query(const Query &query, std::vector<Candidate> &out) const;
    std::optional<std::string> spells_english(const Query &query) const;

  private:
    template <typename Ask> auto first(Ask ask) const -> decltype(ask(std::declval<const Mode &>())) {
        for (const auto &mode : modes_) {
            if (auto answer = ask(*mode)) return answer;
        }
        return std::nullopt;
    }

    std::vector<std::unique_ptr<Mode>> modes_;
};

} // namespace msime
