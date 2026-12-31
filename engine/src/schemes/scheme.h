#pragma once

#include "msime/resources/shuangpin_layouts.h"
#include "msime/types/candidate.h"
#include "msime/types/code_book.h"
#include "msime/types/composition_reading.h"
#include "msime/types/grid_reading.h"
#include "msime/types/helpcode_split.h"
#include "msime/types/key_result.h"
#include "msime/types/preedit_form.h"
#include "msime/types/reading.h"
#include "msime/types/space_action.h"
#include "msime/utf8.h"
#include "query/query.h"

#include <map>
#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

bool reads_as_typed(const Candidate &candidate);

struct Rewrite {
    std::string keys;
    size_t units = 0;
};

class Scheme {
  public:
    virtual ~Scheme() = default;

    virtual KeyAction letter(const CompositionView &, const SessionOptions &, char ch) const {
        return is_ascii_letter(ch) ? KeyAction::Accept : KeyAction::Reject;
    }
    virtual KeyAction digit(const CompositionView &, char) const { return KeyAction::Reject; }
    virtual std::string preedit(const CompositionView &composition, const HelpcodeSplit &) const {
        return composition.keys;
    }
    virtual HelpcodeSplit helpcode(const Query &) const { return {}; }
    virtual std::string split_preedit(const CompositionView &composition, const HelpcodeSplit &split) const {
        return preedit(composition, split);
    }
    virtual std::string full_preedit(const CompositionView &composition, const HelpcodeSplit &split,
                                     const SessionOptions &) const {
        return preedit(composition, split);
    }
    virtual Reading read(const Query &query, const std::string &pinyin) const = 0;
    virtual bool completes(const std::string &, const SessionOptions &) const { return false; }
    virtual bool readable(const std::string &, const SessionOptions &) const { return false; }
    virtual std::shared_ptr<const CodeBook> slip_codes(const SessionOptions &) const { return nullptr; }
    virtual std::vector<std::string> codes_of(const std::string &, const SessionOptions &) const { return {}; }
    virtual std::string full_spelling(const std::string &, const SessionOptions &) const { return {}; }
    virtual std::vector<Syllable> syllables(const std::string &, const SessionOptions &) const { return {}; }
    virtual bool ranks_lookup() const { return true; }
    virtual std::vector<GridPath> segment(const Query &, const std::string &, const std::string &) const { return {}; }
    virtual std::vector<GridChoice> choices(const Query &, const Reading &, const std::vector<Candidate> &) const {
        return {};
    }
    virtual std::string reading_line(const Query &, const Reading &, const std::vector<Candidate> &) const {
        return {};
    }
    virtual SpaceAction space(const CompositionView &composition, const std::vector<Candidate> &candidates) const;
    virtual void type_into(Composition &composition, const SessionOptions &options, const Resources &resources,
                           char key, const CompositionEdit &edit) const;
    virtual bool erase_from(Composition &composition, const SessionOptions &options, const CompositionEdit &edit) const;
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
struct ShuangpinSources {
    const ShuangpinLayouts *layouts = nullptr;
    const HelpcodeTable *helpcode = nullptr;
    const Dictionary *dictionary = nullptr;
};

std::unique_ptr<Scheme> make_shuangpin_scheme(const ShuangpinSources &sources = {});
bool shuangpin_takes_semicolon(const ShuangpinSources &sources, const SessionOptions &options);
std::unique_ptr<Scheme> make_nine_key_scheme(bool takes_digits);
std::unique_ptr<Scheme> make_wubi_scheme();
std::unique_ptr<Scheme> make_zhuyin_scheme();

struct NamedScheme {
    InputScheme name;
    std::unique_ptr<Scheme> scheme;
};

NamedScheme make_installed_shuangpin(const ShuangpinSources &sources);
NamedScheme make_scheme_behind_guide();

class SchemeSet {
  public:
    Scheme &of(InputScheme scheme) const;
    std::string preedit(const SessionOptions &options, const CompositionView &composition, const HelpcodeSplit &split,
                        PreeditForm form) const;
    void replace(InputScheme slot, std::unique_ptr<Scheme> scheme);

  private:
    mutable std::map<InputScheme, std::unique_ptr<Scheme>> schemes_;
};

} // namespace msime
