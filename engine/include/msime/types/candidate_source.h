#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>
#include <type_traits>

namespace msime {

enum class Producer { Engine, Outside };
enum class Memory { Full, Editable, Completion, Sentence, Japanese, None };
enum class Script { EveryWriting, UsualWriting, AsWritten };
enum class Spacing { Spaced, Tight };
enum class Width { Widens, Half };
enum class Mixing { Word, Other };
enum class Helpcode { Reorders, Stays };
enum class Piece { SpellsWord, Spoils };
enum class Tally { Counts, GridOnly, Never };
enum class Extension { Extends, Ends };
enum class GridLine { ReadsTyped, ReadsOwn };
enum class Rerank { Reranked, Left };
enum class Glyphs { Checked, Trusted };
enum class Relearned { BecomesUser, Keeps };
enum class Certainty { Certain, Guessed };
enum class AfterEnglish { Passes, Aside };
enum class Recall { Recalled, Forgotten };
enum class ExternalOrder { Cloud, Ai, Rest };
enum class ExternalLearning { Remembers, Ignores };
enum class Recent { Recorded, Unrecorded };
enum class Label { Shortened, Whole };
enum class Menu { Generated, Typed };
enum class Translation { Untranslated, Translated, ByEntry };
enum class RerankPool { Pooled, Unpooled };
enum class Maker { Engine, App };

#define MSIME_BLENDS(BLEND)                                                                                            \
    BLEND(None)                                                                                                        \
    BLEND(Literal)                                                                                                     \
    BLEND(Phrase) BLEND(Latin) BLEND(Date) BLEND(DateMenu) BLEND(English) BLEND(Emoji) BLEND(Kaomoji) BLEND(Symbol)
#define MSIME_BLEND_ENUM(id) id,
#define MSIME_BLEND_VALUE(id) Blend::id,
enum class Blend { MSIME_BLENDS(MSIME_BLEND_ENUM) };
inline constexpr Blend kBlends[] = {MSIME_BLENDS(MSIME_BLEND_VALUE)};
constexpr size_t kBlendCount = sizeof(kBlends) / sizeof(kBlends[0]);
#undef MSIME_BLEND_ENUM
#undef MSIME_BLEND_VALUE

// clang-format off
#define MSIME_SOURCES(ROW) \
    ROW(Quanpin,           "quanpin",            Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Reorders, SpellsWord, Counts,   Extends, ReadsOwn,   Reranked, Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(Wubi,              "wubi",               Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Jianpin,           "jianpin",            Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Reorders, SpellsWord, Counts,   Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Guessed, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(Fuzzy,             "fuzzy",              Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Reorders, SpellsWord, Counts,   Extends, ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Recalled,  Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(Sentence,          "sentence",           Engine,  Sentence,   UsualWriting, Spaced, Widens, Word,  Reorders, Spoils,     GridOnly, Extends, ReadsTyped, Left,     Checked, Keeps,       Guessed, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(Prefix,            "prefix",             Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Reorders, SpellsWord, Counts,   Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(User,              "user",               Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Reorders, SpellsWord, Counts,   Extends, ReadsTyped, Reranked, Checked, BecomesUser, Certain, Passes, Recalled,  Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(English,           "english",            Engine,  Editable,   AsWritten,    Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, Keeps,       Certain, Aside,  Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, English) \
    ROW(EnglishPhrase,     "english_phrase",     Engine,  None,       AsWritten,    Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, Keeps,       Certain, Aside,  Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     ByEntry,      Unpooled, Engine, None) \
    ROW(EnglishCorrection, "english_correction", Engine,  None,       AsWritten,    Tight,  Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Completion,        "completion",         Engine,  Completion, EveryWriting, Spaced, Widens, Word,  Reorders, Spoils,     Counts,   Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Recalled,  Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Raw,               "raw",                Engine,  None,       AsWritten,    Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, Literal) \
    ROW(NineKey,           "ninekey",            Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Stays,    SpellsWord, Counts,   Extends, ReadsTyped, Reranked, Checked, BecomesUser, Certain, Passes, Recalled,  Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Pooled,   Engine, None) \
    ROW(GridFiltered,      "gridfiltered",       Engine,  None,       EveryWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsTyped, Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Symbol,            "symbol",             Engine,  None,       AsWritten,    Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Aside,  Forgotten, Rest,  Ignores,   Recorded,   Whole,     Generated, Untranslated, Unpooled, Engine, Symbol) \
    ROW(Emoji,             "emoji",              Engine,  None,       AsWritten,    Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Aside,  Forgotten, Rest,  Ignores,   Recorded,   Whole,     Generated, Untranslated, Unpooled, Engine, Emoji) \
    ROW(Kaomoji,           "kaomoji",            Engine,  None,       AsWritten,    Tight,  Half,   Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Aside,  Forgotten, Rest,  Ignores,   Recorded,   Whole,     Generated, Untranslated, Unpooled, Engine, Kaomoji) \
    ROW(DateTime,          "datetime",           Engine,  None,       UsualWriting, Tight,  Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Generated, Untranslated, Unpooled, Engine, Date) \
    ROW(DateMenu,          "datemenu",           Engine,  None,       UsualWriting, Spaced, Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, DateMenu) \
    ROW(QuickPhrase,       "phrase",             Engine,  None,       AsWritten,    Tight,  Half,   Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Trusted, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Shortened, Typed,     Translated,   Unpooled, Engine, Phrase) \
    ROW(VMode,             "vmode",              Engine,  None,       UsualWriting, Tight,  Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Generated, Translated,   Unpooled, Engine, None) \
    ROW(Japanese,          "japanese",           Engine,  Japanese,   AsWritten,    Tight,  Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Radical,           "radical",            Engine,  None,       AsWritten,    Tight,  Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(SuperJianpin,      "superjianpin",       Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Conversion,        "conversion",         Engine,  None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Correction,        "correction",         Engine,  Full,       EveryWriting, Spaced, Widens, Word,  Stays,    Spoils,     Counts,   Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Latin,             "latin",              Engine,  None,       EveryWriting, Spaced, Widens, Other, Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, Latin) \
    ROW(Cloud,             "cloud",              Outside, None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Cloud, Remembers, Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Ai,                "ai",                 Outside, None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Ai,    Remembers, Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None) \
    ROW(Sense,             "sense",              Outside, None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, App, None) \
    ROW(Panel,             "panel",              Outside, None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, App, None) \
    ROW(External,          "",                   Outside, None,       UsualWriting, Spaced, Widens, Word,  Stays,    Spoils,     Never,    Ends,    ReadsOwn,   Left,     Checked, BecomesUser, Certain, Passes, Forgotten, Rest,  Ignores,   Unrecorded, Whole,     Typed,     Translated,   Unpooled, Engine, None)

struct SourceTraits {
    constexpr SourceTraits(const char *name, Producer producer, Memory memory, Script script, Spacing spacing, Width width, Mixing mixing, Helpcode helpcode, Piece piece, Tally tally, Extension extension, GridLine grid_line, Rerank rerank, Glyphs glyphs, Relearned relearned, Certainty certainty, AfterEnglish after_english, Recall recall, ExternalOrder external_order, ExternalLearning external_learning, Recent recent, Label label, Menu menu, Translation translation, RerankPool rerank_pool, Maker maker, Blend blend)
        : name(name), producer(producer), memory(memory), script(script), spacing(spacing), width(width), mixing(mixing), helpcode(helpcode), piece(piece), tally(tally), extension(extension), grid_line(grid_line), rerank(rerank), glyphs(glyphs), relearned(relearned), certainty(certainty), after_english(after_english), recall(recall), external_order(external_order), external_learning(external_learning), recent(recent), label(label), menu(menu), translation(translation), rerank_pool(rerank_pool), maker(maker), blend(blend) {}

    const char *name;
    Producer producer;
    Memory memory;
    Script script;
    Spacing spacing;
    Width width;
    Mixing mixing;
    Helpcode helpcode;
    Piece piece;
    Tally tally;
    Extension extension;
    GridLine grid_line;
    Rerank rerank;
    Glyphs glyphs;
    Relearned relearned;
    Certainty certainty;
    AfterEnglish after_english;
    Recall recall;
    ExternalOrder external_order;
    ExternalLearning external_learning;
    Recent recent;
    Label label;
    Menu menu;
    Translation translation;
    RerankPool rerank_pool;
    Maker maker;
    Blend blend;
};

#define MSIME_SOURCE_ENUM(id, name, producer, memory, script, spacing, width, mixing, helpcode, piece, tally, extension, grid_line, rerank, glyphs, relearned, certainty, after_english, recall, external_order, external_learning, recent, label, menu, translation, rerank_pool, maker, blend) id,
#define MSIME_SOURCE_NAME(id, name, producer, memory, script, spacing, width, mixing, helpcode, piece, tally, extension, grid_line, rerank, glyphs, relearned, certainty, after_english, recall, external_order, external_learning, recent, label, menu, translation, rerank_pool, maker, blend) constexpr const char *k##id = name;
#define MSIME_SOURCE_ROW(id, name, producer, memory, script, spacing, width, mixing, helpcode, piece, tally, extension, grid_line, rerank, glyphs, relearned, certainty, after_english, recall, external_order, external_learning, recent, label, menu, translation, rerank_pool, maker, blend) SourceTraits{name, Producer::producer, Memory::memory, Script::script, Spacing::spacing, Width::width, Mixing::mixing, Helpcode::helpcode, Piece::piece, Tally::tally, Extension::extension, GridLine::grid_line, Rerank::rerank, Glyphs::glyphs, Relearned::relearned, Certainty::certainty, AfterEnglish::after_english, Recall::recall, ExternalOrder::external_order, ExternalLearning::external_learning, Recent::recent, Label::label, Menu::menu, Translation::translation, RerankPool::rerank_pool, Maker::maker, Blend::blend},
#define MSIME_SOURCE_CASE(id, name, producer, memory, script, spacing, width, mixing, helpcode, piece, tally, extension, grid_line, rerank, glyphs, relearned, certainty, after_english, recall, external_order, external_learning, recent, label, menu, translation, rerank_pool, maker, blend) case Source::id:

enum class Source : uint8_t { MSIME_SOURCES(MSIME_SOURCE_ENUM) };

namespace source {
MSIME_SOURCES(MSIME_SOURCE_NAME)
} // namespace source

inline constexpr SourceTraits kSourceTraits[] = {MSIME_SOURCES(MSIME_SOURCE_ROW)};

constexpr size_t kSourceCount = sizeof(kSourceTraits) / sizeof(kSourceTraits[0]);

constexpr bool source_names_are_distinct() {
    for (size_t i = 0; i < kSourceCount; ++i) {
        for (size_t j = i + 1; j < kSourceCount; ++j) {
            if (std::string_view(kSourceTraits[i].name) == kSourceTraits[j].name) return false;
        }
    }
    return true;
}
static_assert(source_names_are_distinct(), "two sources share a name");

constexpr const SourceTraits &traits_of(Source source) {
    switch (source) {
        MSIME_SOURCES(MSIME_SOURCE_CASE)
        break;
    }
    return kSourceTraits[static_cast<size_t>(source)];
}

constexpr Source source_of(Blend blend) {
    for (size_t i = 0; i < kSourceCount; ++i) {
        if (kSourceTraits[i].blend == blend) return static_cast<Source>(i);
    }
    return Source::External;
}

constexpr bool each_blend_has_one_source() {
    for (const Blend blend : kBlends) {
        size_t found = 0;
        for (size_t i = 0; i < kSourceCount; ++i) found += kSourceTraits[i].blend == blend;
        if (blend != Blend::None && found != 1) return false;
    }
    return true;
}
static_assert(each_blend_has_one_source(), "every blend needs exactly one source");

#undef MSIME_SOURCE_ENUM
#undef MSIME_SOURCE_NAME
#undef MSIME_SOURCE_ROW
#undef MSIME_SOURCE_CASE
// clang-format on

constexpr bool learns(Memory memory) {
    return memory != Memory::None && memory != Memory::Editable;
}

constexpr bool pins(Memory memory) {
    return memory == Memory::Full || memory == Memory::Editable || memory == Memory::Japanese;
}

constexpr bool deletes(Memory memory) {
    return memory != Memory::None && memory != Memory::Sentence;
}

constexpr bool ranked(Memory memory) {
    return memory == Memory::Full || memory == Memory::Editable;
}

class CandidateSource {
  public:
    CandidateSource() = default;
    CandidateSource(Source origin) : origin_(origin) {}
    explicit CandidateSource(std::string_view name) {
        for (size_t i = 0; i < kSourceCount; ++i) {
            if (static_cast<Source>(i) != Source::External && name == kSourceTraits[i].name) {
                origin_ = static_cast<Source>(i);
                return;
            }
        }
        external_ = name;
    }
    CandidateSource &operator=(std::string_view name) { return *this = CandidateSource(name); }

    Source kind() const {
        switch (treatment_) {
        case Treatment::None: break;
        case Treatment::Relearned: return Source::User;
        case Treatment::GridFiltered: return Source::GridFiltered;
        }
        return origin_;
    }
    Source origin() const { return origin_; }
    const SourceTraits &traits() const { return traits_of(kind()); }
    const char *name() const { return kind() == Source::External ? external_.c_str() : traits().name; }
    explicit operator std::string() const { return name(); }

    void relabel_as_user() { treatment_ = Treatment::Relearned; }
    void filter_by_grid() { treatment_ = Treatment::GridFiltered; }

    friend bool operator==(const CandidateSource &left, Source right) { return left.kind() == right; }
    friend bool operator!=(const CandidateSource &left, Source right) { return left.kind() != right; }
    friend bool operator==(const CandidateSource &left, std::string_view right) { return left.name() == right; }
    friend bool operator!=(const CandidateSource &left, std::string_view right) { return left.name() != right; }

    template <class Same, std::enable_if_t<std::is_same_v<Same, CandidateSource>, int> = 0>
    friend bool operator==(const CandidateSource &left, const Same &right) {
        return left.kind() == right.kind() && left.external_ == right.external_;
    }
    template <class Same, std::enable_if_t<std::is_same_v<Same, CandidateSource>, int> = 0>
    friend bool operator!=(const CandidateSource &left, const Same &right) {
        return !(left == right);
    }

  private:
    enum class Treatment : uint8_t { None, Relearned, GridFiltered };

    Source origin_ = Source::External;
    Treatment treatment_ = Treatment::None;
    std::string external_;
};

} // namespace msime
