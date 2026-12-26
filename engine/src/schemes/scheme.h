#pragma once

#include "msime/types/candidate.h"
#include "msime/types/composition_reading.h"
#include "msime/types/helpcode_split.h"
#include "msime/types/key_result.h"
#include "msime/types/reading.h"
#include "msime/types/space_action.h"
#include "msime/utf8.h"
#include "query/query.h"

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

struct Rewrite {
    std::string keys;
    size_t units = 0;
};

class Scheme {
  public:
    virtual ~Scheme() = default;

    virtual SchemeTraits traits() const { return {}; }
    virtual KeyAction letter(const CompositionView &, const SessionOptions &, char ch) const {
        return is_ascii_letter(ch) ? KeyAction::Accept : KeyAction::Reject;
    }
    virtual KeyAction digit(const CompositionView &, char) const { return KeyAction::Reject; }
    virtual std::string preedit(const CompositionView &composition, const HelpcodeSplit &) const {
        return composition.keys;
    }
    virtual Reading read(const Query &query, const std::string &pinyin) const = 0;
    virtual bool completes(const std::string &, const SessionOptions &) const { return false; }
    virtual bool readable(const std::string &, const SessionOptions &) const { return false; }
    virtual std::string full_spelling(const std::string &, const SessionOptions &) const { return {}; }
    virtual std::vector<Syllable> syllables(const std::string &, const SessionOptions &) const { return {}; }
    virtual bool ranks_lookup() const { return true; }
    virtual SpaceAction space(const CompositionView &composition, const std::vector<Candidate> &candidates) const;
    void type_into(Composition &composition, const SessionOptions &options, const Resources &resources, char key,
                   const CompositionEdit &edit) const;
    bool erase_from(Composition &composition, const SessionOptions &options, const CompositionEdit &edit) const;
    std::string take_overflow(Composition &composition, const std::vector<Segment> &segments) const;
    virtual bool exclusive(const SessionOptions &) const { return false; }
    virtual std::optional<Rewrite> retype(const CompositionView &, const SessionOptions &, const Resources &,
                                          char) const {
        return std::nullopt;
    }
    virtual std::optional<Rewrite> erase(const CompositionView &, const SessionOptions &) const { return std::nullopt; }
    virtual std::optional<FixedSpan> revision(const CompositionView &, const Candidate &) const { return std::nullopt; }
    virtual const Segment *overflow(const std::vector<Segment> &) const { return nullptr; }
};

std::unique_ptr<Scheme> make_quanpin_scheme();
std::unique_ptr<Scheme> make_shuangpin_scheme();
std::unique_ptr<Scheme> make_nine_key_scheme(bool takes_digits);
std::unique_ptr<Scheme> make_wubi_scheme();
std::unique_ptr<Scheme> make_zhuyin_scheme();

class SchemeSet {
  public:
    SchemeSet();
    Scheme &of(InputScheme scheme) const;
    void replace(InputScheme slot, std::unique_ptr<Scheme> scheme);

  private:
    std::vector<std::unique_ptr<Scheme>> schemes_;
};

} // namespace msime
