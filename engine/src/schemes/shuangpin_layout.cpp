#include "msime/schemes/shuangpin_layout.h"

#include "msime/shuangpin/tables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <map>

namespace msime {

namespace {

constexpr size_t kMaxLayoutBytes = 64 * 1024;
constexpr size_t kListedSyllables = 8;

const char *const kInitials[] = {"b", "p", "m", "f", "d", "t", "n", "l", "g",  "k",  "h", "j",
                                 "q", "x", "r", "z", "c", "s", "y", "w", "zh", "ch", "sh"};
const char *const kRequiredInitials[] = {"zh", "ch", "sh"};
const char *const kFinals[] = {"a",   "o",  "e",   "i",   "u",    "v",    "ai", "ei", "ui",  "ao",  "ou",
                               "iu",  "ie", "ue",  "ve",  "an",   "en",   "in", "un", "ang", "eng", "ing",
                               "ong", "ia", "iao", "ian", "iang", "iong", "ua", "uo", "uai", "uan", "uang"};
const char *const kZeroInitials[] = {"a", "ai", "an", "ang", "ao", "e", "ei", "en", "eng", "er", "o", "ou"};
const char *const kRules[] = {"o", "a", "first_letter", "full_pinyin"};

template <size_t N> bool listed(const char *const (&names)[N], const std::string &name) {
    return std::find(std::begin(names), std::end(names), name) != std::end(names);
}

using Table = std::map<std::string, std::string>;
using Document = std::map<std::string, Table>;

std::string trim(std::string_view text) {
    const size_t begin = text.find_first_not_of(" \t\r");
    if (begin == std::string_view::npos) return {};
    const size_t end = text.find_last_not_of(" \t\r");
    return std::string(text.substr(begin, end - begin + 1));
}

bool is_bare_name(const std::string &text) {
    return !text.empty() && std::all_of(text.begin(), text.end(),
                                        [](char ch) { return is_ascii_letter(ch) || is_ascii_digit(ch) || ch == '_'; });
}

bool only_comment(const std::string &rest) {
    return rest.empty() || rest.front() == '#';
}

bool parse_line(const std::string &line, std::string &table, Document &document) {
    if (line.empty() || line.front() == '#') return true;
    if (line.front() == '[') {
        const size_t close = line.find(']');
        if (close == std::string::npos || !only_comment(trim(std::string_view(line).substr(close + 1)))) return false;
        table = to_lower_ascii(trim(std::string_view(line).substr(1, close - 1)));
        if (!is_bare_name(table)) return false;
        document[table];
        return true;
    }
    const size_t equals = line.find('=');
    if (equals == std::string::npos) return false;
    const std::string key = to_lower_ascii(trim(std::string_view(line).substr(0, equals)));
    const std::string value = trim(std::string_view(line).substr(equals + 1));
    if (!is_bare_name(key) || value.empty() || (value.front() != '"' && value.front() != '\'')) return false;
    const size_t close = value.find(value.front(), 1);
    if (close == std::string::npos || !only_comment(trim(std::string_view(value).substr(close + 1)))) return false;
    return document[table].emplace(key, value.substr(1, close - 1)).second;
}

bool is_final_key(char ch) {
    return is_ascii_letter(ch) || ch == ';';
}

class Reader {
  public:
    Reader(Document document, ShuangpinLayout &layout) : document_(std::move(document)), layout_(layout) {}

    void fields() {
        check_names();
        read_initials();
        read_finals();
        read_rule();
        read_zero_initials();
    }

    void distinct_zero_initials() {
        std::map<std::string, std::string> taken;
        for (const char *name : kZeroInitials) {
            const std::string &code = layout_.profile.zero_initials[name];
            const auto added = taken.emplace(code, name);
            if (!added.second) fail(LayoutErrorCode::ZeroInitialClash, {added.first->second, name, code});
        }
    }

    void round_trip() {
        std::vector<LayoutError> wrong;
        size_t rest = 0;
        for (const auto &syllable : shuangpin_syllable_set()) {
            const std::string code = shuangpin_encode_syllable(layout_.profile, syllable);
            const auto decoded = shuangpin_decode_pair(layout_.profile, code);
            if (!decoded.empty() && decoded.front() == syllable) continue;
            if (wrong.size() == kListedSyllables) {
                ++rest;
                continue;
            }
            if (decoded.empty()) {
                wrong.push_back({LayoutErrorCode::SyllableUnreadable, {syllable, code}});
            } else {
                wrong.push_back({LayoutErrorCode::SyllableMisread, {syllable, code, decoded.front()}});
            }
        }
        for (auto &error : wrong) layout_.errors.push_back(std::move(error));
        if (rest) fail(LayoutErrorCode::MoreSyllablesWrong, {std::to_string(rest)});
    }

  private:
    void fail(LayoutErrorCode code, std::vector<std::string> args = {}) {
        layout_.errors.push_back({code, std::move(args)});
    }

    void check_names() {
        for (const auto &[name, entries] : document_) {
            if (!name.empty() && name != "initials" && name != "finals" && name != "zero_initials") {
                fail(LayoutErrorCode::UnknownTable, {name});
            }
        }
        for (const auto &[key, value] : document_[""]) {
            if (key != "name" && key != "name_en" && key != "zero_initial_rule")
                fail(LayoutErrorCode::UnknownField, {key});
        }
        for (const auto &[key, value] : document_["initials"]) {
            if (!listed(kInitials, key)) fail(LayoutErrorCode::UnknownInitial, {key});
        }
        for (const auto &[key, value] : document_["finals"]) {
            if (!listed(kFinals, key) && key != "er") fail(LayoutErrorCode::UnknownFinal, {key});
        }
        for (const auto &[key, value] : document_["zero_initials"]) {
            if (!listed(kZeroInitials, key)) fail(LayoutErrorCode::UnknownZeroInitial, {key});
        }
    }

    void read_initials() {
        const Table &given = document_["initials"];
        for (const char *name : kRequiredInitials) {
            if (!given.count(name)) fail(LayoutErrorCode::InitialMissing, {name});
        }
        std::map<std::string, std::string> taken;
        for (const char *name : kInitials) {
            const auto found = given.find(name);
            if (found == given.end() && std::string(name).size() > 1) continue;
            const std::string key = found == given.end() ? name : to_lower_ascii(found->second);
            if (key.size() != 1 || !is_ascii_letter(key[0])) {
                fail(LayoutErrorCode::InitialNotALetter, {name});
                continue;
            }
            const auto added = taken.emplace(key, name);
            if (!added.second) {
                fail(LayoutErrorCode::InitialClash, {name, added.first->second, key});
            }
            if (key != name) layout_.profile.initials[name] = key;
        }
    }

    void read_finals() {
        Table given = document_["finals"];
        if (given.count("ue") && !given.count("ve")) given["ve"] = given["ue"];
        if (given.count("ve") && !given.count("ue")) given["ue"] = given["ve"];
        given.emplace("er", "r");
        std::vector<std::string> missing;
        for (const char *name : kFinals) {
            if (!given.count(name)) missing.emplace_back(name);
        }
        if (!missing.empty()) fail(LayoutErrorCode::FinalsMissing, std::move(missing));
        for (const auto &[name, value] : given) {
            const std::string key = to_lower_ascii(value);
            if (key.size() != 1 || !is_final_key(key[0])) {
                fail(LayoutErrorCode::FinalBadKey, {name});
                continue;
            }
            layout_.profile.finals[name] = key;
        }
    }

    void read_rule() {
        const auto found = document_[""].find("zero_initial_rule");
        if (found == document_[""].end()) {
            fail(LayoutErrorCode::ZeroRuleMissing);
        } else if (!listed(kRules, found->second)) {
            fail(LayoutErrorCode::ZeroRuleBad, {found->second});
        } else {
            rule_ = found->second;
        }
    }

    std::string generated_zero_code(const std::string &syllable) {
        if (rule_ == "full_pinyin" && syllable.size() == 2) return syllable;
        const auto key = layout_.profile.finals.find(syllable);
        if (key == layout_.profile.finals.end()) return {};
        const bool fixed = rule_ == "o" || rule_ == "a";
        return (fixed ? rule_ : syllable.substr(0, 1)) + key->second;
    }

    void read_zero_initials() {
        const Table &given = document_["zero_initials"];
        for (const char *name : kZeroInitials) {
            const auto found = given.find(name);
            if (found == given.end()) {
                layout_.profile.zero_initials[name] = generated_zero_code(name);
                continue;
            }
            const std::string code = to_lower_ascii(found->second);
            if (code.size() != 2 || !is_ascii_letter(code[0]) || !is_final_key(code[1])) {
                fail(LayoutErrorCode::ZeroCodeLength, {name});
                continue;
            }
            layout_.profile.zero_initials[name] = code;
        }
    }

    Document document_;
    ShuangpinLayout &layout_;
    std::string rule_;
};

std::string toml_line(const std::string &key, const std::string &value) {
    return key + " = \"" + value + "\"\n";
}

template <size_t N>
std::string toml_table(const std::string &name, const char *const (&keys)[N],
                       const std::unordered_map<std::string, std::string> &values) {
    std::string out = "\n[" + name + "]\n";
    for (const char *key : keys) {
        const auto found = values.find(key);
        if (found != values.end()) out += toml_line(key, found->second);
    }
    return out;
}

} // namespace

ShuangpinLayout parse_shuangpin_layout(const std::string &id, std::string_view text) {
    ShuangpinLayout layout;
    layout.profile.name = id;
    if (text.size() > kMaxLayoutBytes) {
        layout.errors.push_back({LayoutErrorCode::FileTooLarge, {}});
        return layout;
    }
    if (text.substr(0, 3) == "\xEF\xBB\xBF") text.remove_prefix(3);
    Document document;
    std::string table;
    size_t number = 0;
    for (size_t begin = 0; begin < text.size();) {
        const size_t end = std::min(text.find('\n', begin), text.size());
        ++number;
        if (!parse_line(trim(text.substr(begin, end - begin)), table, document)) {
            layout.errors.push_back({LayoutErrorCode::Syntax, {std::to_string(number)}});
        }
        begin = end + 1;
    }
    if (!layout.errors.empty()) return layout;

    for (const char *name : {"name_en", "name"}) {
        const auto found = document[""].find(name);
        if (found != document[""].end() && !found->second.empty()) layout.profile.display_name = found->second;
    }
    if (layout.profile.display_name.empty()) layout.profile.display_name = id.substr(id.find('/') + 1);

    Reader reader(std::move(document), layout);
    reader.fields();
    if (layout.errors.empty()) reader.distinct_zero_initials();
    if (layout.errors.empty()) reader.round_trip();
    return layout;
}

std::string layout_error_line(const LayoutError &error) {
    std::string line = std::to_string(static_cast<int>(error.code));
    for (const std::string &arg : error.args) line += "\t" + arg;
    return line;
}

std::string shuangpin_layout_text(const ShuangpinProfile &profile) {
    std::string out = toml_line("name", profile.display_name) + toml_line("zero_initial_rule", "full_pinyin");
    out += toml_table("initials", kInitials, profile.initials);
    out += toml_table("finals", kFinals, profile.finals);
    if (profile.finals.count("er")) out += toml_line("er", profile.finals.at("er"));
    out += toml_table("zero_initials", kZeroInitials, profile.zero_initials);
    return out;
}

std::string shuangpin_context_keys(const ShuangpinProfile &profile, std::string_view context) {
    std::string keys;
    for (size_t begin = 0; begin <= context.size();) {
        const size_t end = std::min(context.find('\'', begin), context.size());
        const std::string part(context.substr(begin, end - begin));
        std::string code;
        if (shuangpin_syllable_set().count(part)) {
            code = shuangpin_encode_syllable(profile, part);
        } else if (listed(kInitials, part)) {
            const auto found = profile.initials.find(part);
            code = found == profile.initials.end() ? part : found->second;
        }
        if (code.empty()) return {};
        keys += code;
        begin = end + 1;
    }
    return keys;
}

} // namespace msime
