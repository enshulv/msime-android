#pragma once

#include "support.h"

#include "composition/composition.h"
#include "msime/learning/user_dictionary.h"
#include "msime/resources/japanese_dictionary.h"
#include "msime/session.h"
#include "query/japanese_input.h"

#include <vector>

struct Japanese {
    msime::Dictionary pinyin;
    msime::JapaneseDictionary words;
    msime::UserDictionary user;
    msime::Session session;

    explicit Japanese(const char *fixture, msime::InputMode mode = msime::InputMode::Japanese) {
        if (fixture) {
            CHECK(words.load(std::string(MSIME_JAPANESE_FIXTURES) + "/" + fixture + ".dat"));
        }
        session.set_dictionary(&pinyin);
        session.set_user_dictionary(&user);
        session.set_japanese_dictionary(&words);
        msime::SessionOptions options = session.options();
        options.mode = mode;
        session.set_options(options);
    }

    void switch_temporary_japanese_on() {
        msime::SessionOptions options = session.options();
        options.r_mode = true;
        session.set_options(options);
    }

    std::string type(const std::string &keys) {
        std::string committed;
        for (char key : keys) committed += session.input_letter(key).committed;
        return committed;
    }

    std::string retype(const std::string &keys) {
        session.clear_composition();
        return type(keys);
    }

    std::vector<std::string> texts(size_t limit = 1000) const {
        std::vector<std::string> out;
        for (const auto &candidate : session.candidates()) {
            if (out.size() == limit) break;
            out.push_back(candidate.text);
        }
        return out;
    }

    int index_of(const std::string &text) const {
        const auto &candidates = session.candidates();
        for (size_t i = 0; i < candidates.size(); ++i) {
            if (candidates[i].text == text) return static_cast<int>(i);
        }
        return -1;
    }

    std::string pick(const std::string &text) {
        const int index = index_of(text);
        if (index < 0) return "<missing " + text + ">";
        return session.select(static_cast<size_t>(index));
    }

    bool move(int delta) {
        return session.edit([&](msime::Composition &composition) {
            return composition.move_caret(delta, msime::japanese_edit(session.options(), composition.view()));
        });
    }

    bool erase_next() {
        return session.edit([&](msime::Composition &composition) {
            return composition.remove_next(msime::japanese_edit(session.options(), composition.view()));
        });
    }

    size_t caret() const {
        const auto view = session.composition().view();
        const auto prefix = msime::japanese_prefix(session.options(), view);
        return msime::japanese_caret(session.options(), view, prefix.value_or(0),
                                     session.options().japanese_inline_style);
    }

    void style(msime::JapanesePreeditStyle style) {
        msime::SessionOptions options = session.options();
        options.japanese_inline_style = style;
        session.set_options(options);
    }
};

#define CHECK_TEXT(actual, expected)                                                                                   \
    do {                                                                                                               \
        const std::string got = (actual);                                                                              \
        if (got != (expected)) {                                                                                       \
            std::printf("FAIL %s:%d: got %s, want %s\n", __FILE__, __LINE__, got.c_str(),                              \
                        std::string(expected).c_str());                                                                \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)

#define CHECK_TEXTS(input, limit, ...)                                                                                 \
    do {                                                                                                               \
        const std::vector<std::string> expected{__VA_ARGS__};                                                          \
        const std::vector<std::string> got = (input).texts(limit);                                                     \
        if (got != expected) {                                                                                         \
            std::printf("FAIL %s:%d:", __FILE__, __LINE__);                                                            \
            for (const auto &text : got) std::printf(" %s", text.c_str());                                             \
            std::printf("\n");                                                                                         \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)
