#pragma once

#include "msime/types/candidate.h"
#include "msime/types/helpcode_split.h"
#include "msime/types/reading.h"
#include "msime/types/space_action.h"
#include "msime/utf8.h"
#include "query/query.h"

#include <memory>
#include <string>
#include <vector>

namespace msime {

class Scheme {
  public:
    virtual ~Scheme() = default;

    virtual bool accepts_letter(const SessionOptions &, char ch) const { return is_ascii_letter(ch); }
    virtual bool accepts_digit(const std::string &, char) const { return false; }
    virtual std::string preedit(const std::string &raw, const HelpcodeSplit &) const { return raw; }
    virtual Reading read(const Query &query, const std::string &pinyin) const = 0;
    virtual bool ranks_lookup() const { return true; }
    virtual SpaceAction space(const std::string &raw, const std::vector<Candidate> &candidates) const;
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

  private:
    std::vector<std::unique_ptr<Scheme>> schemes_;
};

} // namespace msime
