#include "learning/line_format.h"

#include <array>
#include <charconv>
#include <cstdio>
#include <initializer_list>
#include <iterator>

namespace msime {
namespace learning {

namespace {

constexpr const char *kKinds[] = {"pinyin", "wubi", "wubi98", "wubixsj", "english", "latin", "japanese", "zhuyin"};
constexpr const char *kOrigins[] = {"learned", "added", "edited", "temp"};
constexpr const char *kStatuses[] = {"on", "off", "deleted"};

std::array<uint32_t, 256> crc_table() {
    std::array<uint32_t, 256> table{};
    for (uint32_t i = 0; i < table.size(); ++i) {
        uint32_t value = i;
        for (int bit = 0; bit < 8; ++bit) value = (value >> 1) ^ (0xEDB88320u & (0u - (value & 1u)));
        table[i] = value;
    }
    return table;
}

std::string escaped(const std::string &field) {
    std::string out;
    out.reserve(field.size());
    for (char ch : field) {
        switch (ch) {
        case '\\': out += "\\\\"; break;
        case '\t': out += "\\t"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case kRecordSeparator: out += "\\s"; break;
        default: out.push_back(ch);
        }
    }
    return out;
}

std::optional<std::string> unescaped(std::string_view field) {
    std::string out;
    out.reserve(field.size());
    for (size_t i = 0; i < field.size(); ++i) {
        if (field[i] != '\\') {
            out.push_back(field[i]);
            continue;
        }
        if (++i == field.size()) return std::nullopt;
        switch (field[i]) {
        case '\\': out.push_back('\\'); break;
        case 't': out.push_back('\t'); break;
        case 'n': out.push_back('\n'); break;
        case 'r': out.push_back('\r'); break;
        case 's': out.push_back(kRecordSeparator); break;
        default: return std::nullopt;
        }
    }
    return out;
}

std::string joined(std::initializer_list<std::string> fields) {
    std::string out;
    for (const std::string &field : fields) {
        if (!out.empty()) out.push_back('\t');
        out += escaped(field);
    }
    return out;
}

std::string name_of(DictionaryKind kind) {
    return kKinds[static_cast<size_t>(kind)];
}

constexpr int64_t kDictionaryWeightField = 0;

std::string digits(int64_t value) {
    return std::to_string(value);
}

struct Encoder {
    std::string operator()(const EntryRecord &r) const {
        std::string out =
            joined({"entry", name_of(r.id.kind), r.id.key, r.id.text, digits(r.weight), digits(r.dictionary_weight),
                    kOrigins[static_cast<size_t>(r.origin)], digits(r.time)});
        switch (r.sentence.basis()) {
        case SentenceWeight::Basis::DictionaryWeight: out += '\t' + digits(kDictionaryWeightField); break;
        case SentenceWeight::Basis::BeforePin: out += '\t' + digits(r.sentence.weight_before_pin()); break;
        case SentenceWeight::Basis::OwnWeight: break;
        }
        return out;
    }
    std::string operator()(const DeleteRecord &r) const {
        return joined({"delete", name_of(r.id.kind), r.id.key, r.id.text, digits(r.time)});
    }
    std::string operator()(const RemoveRecord &r) const {
        return joined({"remove", name_of(r.id.kind), r.id.key, r.id.text});
    }
    std::string operator()(const CountRecord &r) const {
        return joined({"count", name_of(r.context.kind), r.context.input, r.key, r.text, digits(r.count)});
    }
    std::string operator()(const FixRecord &r) const {
        return joined({"fix", name_of(r.context.kind), r.context.input, r.key, r.text, digits(r.position)});
    }
    std::string operator()(const PhraseRecord &r) const {
        return joined({"phrase", r.code, r.text, digits(r.weight), digits(r.time)});
    }
    std::string operator()(const PhraseRemoveRecord &r) const {
        return joined({"phrase-remove", r.code, r.text, digits(r.time)});
    }
    std::string operator()(const SourceRecord &r) const {
        return joined({"source", r.id, r.name, r.format, kStatuses[static_cast<size_t>(r.status)], digits(r.created)});
    }
    std::string operator()(const SlotRecord &r) const { return joined({"slot", r.scope, r.key, r.value}); }
    std::string operator()(const OrderRecord &r) const { return joined({"order", r.scope, r.key, r.value}); }
    std::string operator()(const RecentRecord &r) const {
        return joined({"recent", name_of(r.context.kind), r.context.input, r.key, r.text});
    }
    std::string operator()(const PersonalRecord &r) const {
        return joined({"personal", r.key, r.text, digits(r.count)});
    }
    std::string operator()(const MetaRecord &r) const { return joined({"meta", r.name, r.value}); }
};

class Fields {
  public:
    explicit Fields(std::vector<std::string> values) : values_(std::move(values)) {}

    std::string text() { return next_ < values_.size() ? std::move(values_[next_++]) : missing(); }

    int64_t number() {
        const auto value = parse_number(text());
        if (!value) ok_ = false;
        return value.value_or(0);
    }

    template <class Enum, size_t N> Enum named(const char *const (&names)[N]) {
        const std::string value = text();
        for (size_t i = 0; i < N; ++i) {
            if (value == names[i]) return static_cast<Enum>(i);
        }
        ok_ = false;
        return static_cast<Enum>(0);
    }

    SentenceWeight sentence_weight() {
        const int64_t value = number();
        if (value < 0) ok_ = false;
        return value == kDictionaryWeightField ? SentenceWeight::from_dictionary() : SentenceWeight::before_pin(value);
    }

    EntryId id() {
        EntryId id;
        id.kind = named<DictionaryKind>(kKinds);
        id.key = text();
        id.text = text();
        return id;
    }

    Context context() {
        Context context;
        context.kind = named<DictionaryKind>(kKinds);
        context.input = text();
        return context;
    }

    bool consumed_exactly() const { return ok_ && next_ == values_.size(); }

    bool more() const { return next_ < values_.size(); }

  private:
    std::string missing() {
        ok_ = false;
        return {};
    }

    std::vector<std::string> values_;
    size_t next_ = 1;
    bool ok_ = true;
};

std::optional<Record> read_record(const std::string &type, Fields &fields) {
    if (type == "entry") {
        EntryRecord r;
        r.id = fields.id();
        r.weight = fields.number();
        r.dictionary_weight = fields.number();
        r.origin = fields.named<Origin>(kOrigins);
        r.time = fields.number();
        if (fields.more()) r.sentence = fields.sentence_weight();
        return r;
    }
    if (type == "delete") {
        DeleteRecord r;
        r.id = fields.id();
        r.time = fields.number();
        return r;
    }
    if (type == "remove") return RemoveRecord{fields.id()};
    if (type == "count" || type == "fix") {
        const Context context = fields.context();
        const std::string key = fields.text();
        const std::string text = fields.text();
        const int64_t value = fields.number();
        if (type == "count") return CountRecord{context, key, text, value};
        return FixRecord{context, key, text, value};
    }
    if (type == "phrase") {
        PhraseRecord r;
        r.code = fields.text();
        r.text = fields.text();
        r.weight = fields.number();
        r.time = fields.number();
        return r;
    }
    if (type == "phrase-remove") {
        PhraseRemoveRecord r;
        r.code = fields.text();
        r.text = fields.text();
        r.time = fields.number();
        return r;
    }
    if (type == "source") {
        SourceRecord r;
        r.id = fields.text();
        r.name = fields.text();
        r.format = fields.text();
        r.status = fields.named<SourceStatus>(kStatuses);
        r.created = fields.number();
        return r;
    }
    if (type == "slot" || type == "order") {
        const std::string scope = fields.text();
        const std::string key = fields.text();
        const std::string value = fields.text();
        if (type == "slot") return SlotRecord{scope, key, value};
        return OrderRecord{scope, key, value};
    }
    if (type == "recent") {
        RecentRecord r;
        r.context = fields.context();
        r.key = fields.text();
        r.text = fields.text();
        return r;
    }
    if (type == "personal") {
        PersonalRecord r;
        r.key = fields.text();
        r.text = fields.text();
        r.count = fields.number();
        return r;
    }
    if (type == "meta") {
        MetaRecord r;
        r.name = fields.text();
        r.value = fields.text();
        return r;
    }
    return std::nullopt;
}

} // namespace

uint32_t crc32(std::string_view bytes) {
    static const std::array<uint32_t, 256> table = crc_table();
    uint32_t crc = 0xFFFFFFFFu;
    for (char byte : bytes) crc = table[(crc ^ static_cast<unsigned char>(byte)) & 0xFFu] ^ (crc >> 8);
    return ~crc;
}

std::string hex32(uint32_t value) {
    std::string out(8, '0');
    for (size_t i = out.size(); i-- > 0; value >>= 4) out[i] = "0123456789abcdef"[value & 0xFu];
    return out;
}

std::string checksummed(const std::string &content) {
    return content + '\t' + hex32(crc32(content)) + '\n';
}

std::optional<std::string_view> verified(std::string_view line) {
    const size_t tab = line.rfind('\t');
    if (tab == std::string_view::npos) return std::nullopt;
    const std::string_view content = line.substr(0, tab);
    if (line.substr(tab + 1) != hex32(crc32(content))) return std::nullopt;
    return content;
}

std::vector<std::string_view> split_on(std::string_view text, char separator) {
    std::vector<std::string_view> parts;
    size_t start = 0;
    for (size_t end = text.find(separator); end != std::string_view::npos; end = text.find(separator, start)) {
        parts.push_back(text.substr(start, end - start));
        start = end + 1;
    }
    parts.push_back(text.substr(start));
    return parts;
}

std::optional<int64_t> parse_number(std::string_view text) {
    int64_t value = 0;
    const auto result = std::from_chars(text.data(), text.data() + text.size(), value);
    if (result.ec != std::errc() || result.ptr != text.data() + text.size()) return std::nullopt;
    return value;
}

std::string join_fields(const std::vector<std::string> &fields) {
    std::string out;
    for (const std::string &field : fields) {
        if (!out.empty()) out.push_back('\t');
        out += escaped(field);
    }
    return out;
}

std::optional<std::vector<std::string>> split_fields(std::string_view line) {
    std::vector<std::string> values;
    for (const std::string_view field : split_on(line, '\t')) {
        auto value = unescaped(field);
        if (!value) return std::nullopt;
        values.push_back(std::move(*value));
    }
    return values;
}

std::string kind_name(DictionaryKind kind) {
    return name_of(kind);
}

std::optional<DictionaryKind> kind_named(std::string_view name) {
    for (size_t i = 0; i < std::size(kKinds); ++i) {
        if (name == kKinds[i]) return static_cast<DictionaryKind>(i);
    }
    return std::nullopt;
}

std::string encode_record(const Record &record) {
    return std::visit(Encoder{}, record);
}

std::optional<Record> decode_record(std::string_view text) {
    auto values = split_fields(text);
    if (!values) return std::nullopt;
    const std::string type = values->front();
    Fields fields(std::move(*values));
    std::optional<Record> record = read_record(type, fields);
    if (!fields.consumed_exactly()) return std::nullopt;
    return record;
}

} // namespace learning
} // namespace msime
