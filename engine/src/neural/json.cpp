#include "json.h"

#include <cmath>
#include <cstdint>
#include <cstdlib>

namespace msime {
namespace neural {

namespace {

constexpr int kMaxDepth = 16;
constexpr double kLargestIndex = 1e12;

class Parser {
  public:
    explicit Parser(std::string_view text) : text_(text) {}

    bool value(Json &out, int depth) {
        if (depth > kMaxDepth) return false;
        space();
        if (at_end()) return false;
        const char next = text_[position_];
        if (next == '"') {
            out.kind = Json::Kind::String;
            return string(out.string);
        }
        if (next == '[') return array(out, depth);
        if (next == '{') return object(out, depth);
        if (word("true")) {
            out.kind = Json::Kind::Boolean;
            out.boolean = true;
            return true;
        }
        if (word("false")) {
            out.kind = Json::Kind::Boolean;
            return true;
        }
        if (word("null")) return true;
        return number(out);
    }

    bool finished() {
        space();
        return at_end();
    }

  private:
    std::string_view text_;
    size_t position_ = 0;

    bool at_end() const { return position_ >= text_.size(); }

    void space() {
        while (!at_end() && (text_[position_] == ' ' || text_[position_] == '\t' || text_[position_] == '\n' ||
                             text_[position_] == '\r'))
            ++position_;
    }

    bool take(char expected) {
        space();
        if (at_end() || text_[position_] != expected) return false;
        ++position_;
        return true;
    }

    bool word(std::string_view expected) {
        if (text_.substr(position_, expected.size()) != expected) return false;
        position_ += expected.size();
        return true;
    }

    bool number(Json &out) {
        const size_t start = position_;
        while (!at_end() && std::string_view("+-.eE0123456789").find(text_[position_]) != std::string_view::npos)
            ++position_;
        if (position_ == start) return false;
        const std::string digits(text_.substr(start, position_ - start));
        char *end = nullptr;
        out.kind = Json::Kind::Number;
        out.number = std::strtod(digits.c_str(), &end);
        return end == digits.c_str() + digits.size() && std::isfinite(out.number);
    }

    bool hex4(uint32_t &out) {
        if (position_ + 4 > text_.size()) return false;
        out = 0;
        for (int i = 0; i < 4; ++i) {
            const char ch = text_[position_++];
            out <<= 4;
            if (ch >= '0' && ch <= '9')
                out += static_cast<uint32_t>(ch - '0');
            else if (ch >= 'a' && ch <= 'f')
                out += static_cast<uint32_t>(ch - 'a' + 10);
            else if (ch >= 'A' && ch <= 'F')
                out += static_cast<uint32_t>(ch - 'A' + 10);
            else
                return false;
        }
        return true;
    }

    static void append_utf8(std::string &out, uint32_t code) {
        if (code < 0x80) {
            out += static_cast<char>(code);
        } else if (code < 0x800) {
            out += static_cast<char>(0xC0 | (code >> 6));
            out += static_cast<char>(0x80 | (code & 0x3F));
        } else if (code < 0x10000) {
            out += static_cast<char>(0xE0 | (code >> 12));
            out += static_cast<char>(0x80 | ((code >> 6) & 0x3F));
            out += static_cast<char>(0x80 | (code & 0x3F));
        } else {
            out += static_cast<char>(0xF0 | (code >> 18));
            out += static_cast<char>(0x80 | ((code >> 12) & 0x3F));
            out += static_cast<char>(0x80 | ((code >> 6) & 0x3F));
            out += static_cast<char>(0x80 | (code & 0x3F));
        }
    }

    bool escape(std::string &out) {
        if (at_end()) return false;
        const char ch = text_[position_++];
        switch (ch) {
        case '"':
        case '\\':
        case '/': out += ch; return true;
        case 'b': out += '\b'; return true;
        case 'f': out += '\f'; return true;
        case 'n': out += '\n'; return true;
        case 'r': out += '\r'; return true;
        case 't': out += '\t'; return true;
        case 'u': break;
        default: return false;
        }
        uint32_t code = 0;
        if (!hex4(code)) return false;
        if (code >= 0xD800 && code < 0xDC00) {
            uint32_t low = 0;
            if (!word("\\u") || !hex4(low) || low < 0xDC00 || low > 0xDFFF) return false;
            code = 0x10000 + ((code - 0xD800) << 10) + (low - 0xDC00);
        }
        append_utf8(out, code);
        return true;
    }

    bool string(std::string &out) {
        if (!take('"')) return false;
        while (!at_end()) {
            const char ch = text_[position_++];
            if (ch == '"') return true;
            if (ch != '\\')
                out += ch;
            else if (!escape(out))
                return false;
        }
        return false;
    }

    bool array(Json &out, int depth) {
        out.kind = Json::Kind::Array;
        if (!take('[')) return false;
        if (take(']')) return true;
        do {
            out.items.emplace_back();
            if (!value(out.items.back(), depth + 1)) return false;
        } while (take(','));
        return take(']');
    }

    bool object(Json &out, int depth) {
        out.kind = Json::Kind::Object;
        if (!take('{')) return false;
        if (take('}')) return true;
        do {
            out.members.emplace_back();
            space();
            if (!string(out.members.back().first) || !take(':') || !value(out.members.back().second, depth + 1))
                return false;
        } while (take(','));
        return take('}');
    }
};

} // namespace

const Json *Json::find(std::string_view key) const {
    for (const auto &member : members) {
        if (member.first == key) return &member.second;
    }
    return nullptr;
}

std::optional<size_t> Json::index() const {
    if (kind != Kind::Number || number < 0 || number > kLargestIndex || number != std::floor(number)) return {};
    return static_cast<size_t>(number);
}

std::optional<Json> parse_json(std::string_view text) {
    Parser parser(text);
    Json root;
    if (!parser.value(root, 0) || !parser.finished()) return {};
    return root;
}

} // namespace neural
} // namespace msime
