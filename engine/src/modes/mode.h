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

    virtual bool extends(const SessionOptions &, const std::string &, char) const { return false; }
    virtual bool rejects(const SessionOptions &, char) const { return false; }
    virtual std::optional<std::string> preedit(const SessionOptions &, const std::string &, const std::string &) const {
        return std::nullopt;
    }
    virtual std::optional<SpaceAction> space(const SessionOptions &, const std::string &,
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
    bool extends(const SessionOptions &options, const std::string &raw, char ch) const;
    bool rejects(const SessionOptions &options, char ch) const;
    std::optional<std::string> preedit(const SessionOptions &options, const std::string &raw,
                                       const std::string &display_raw) const;
    std::optional<SpaceAction> space(const SessionOptions &options, const std::string &raw,
                                     const std::vector<Candidate> &candidates) const;
    bool query(const Query &query, std::vector<Candidate> &out) const;

  private:
    std::vector<std::unique_ptr<Mode>> modes_;
};

} // namespace msime
