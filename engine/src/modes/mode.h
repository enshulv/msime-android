#pragma once

#include "msime/types/candidate.h"
#include "msime/types/space_action.h"
#include "query/query.h"

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

class Mode {
  public:
    virtual ~Mode() = default;

    virtual bool extends(const SessionOptions &, const SchemeTraits &, const CompositionView &, char) const {
        return false;
    }
    virtual bool rejects(const SessionOptions &, char) const { return false; }
    virtual std::optional<std::string> preedit(const SessionOptions &, const CompositionView &) const {
        return std::nullopt;
    }
    virtual std::optional<SpaceAction> space(const SessionOptions &, const CompositionView &,
                                             const std::vector<Candidate> &) const {
        return std::nullopt;
    }
    virtual bool query(const Query &query, std::vector<Candidate> &out) const = 0;
};

std::unique_ptr<Mode> make_japanese_mode();
std::unique_ptr<Mode> make_english_mode();
std::unique_ptr<Mode> make_v_mode();

class ModeSet {
  public:
    ModeSet();
    bool extends(const SessionOptions &options, const SchemeTraits &traits, const CompositionView &composition,
                 char ch) const;
    bool rejects(const SessionOptions &options, char ch) const;
    std::optional<std::string> preedit(const SessionOptions &options, const CompositionView &composition) const;
    std::optional<SpaceAction> space(const SessionOptions &options, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const;
    bool query(const Query &query, std::vector<Candidate> &out) const;

  private:
    std::vector<std::unique_ptr<Mode>> modes_;
};

} // namespace msime
