#include "msime/session.h"

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "learning/selection.h"
#include "lookup/lookup.h"
#include "modes/mode.h"
#include "msime/output.h"
#include "msime/providers/date_time.h"
#include "msime/punctuation.h"
#include "msime/resources/local_tables.h"
#include "msime/resources/t9_index.h"
#include "options/reading.h"
#include "providers/providers.h"
#include "query/query.h"
#include "schemes/helpcode_split.h"
#include "schemes/scheme.h"

#include <optional>

namespace msime {

namespace providers {
#define MSIME_MIXED(name, source_id, base, scale) std::vector<Offer> name(const Query &query);
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
} // namespace providers

struct Session::Impl {
    Resources resources;
    SessionOptions options;
    Composition composition;
    HelpcodeSplit helpcode;
    std::vector<Candidate> local;
    std::vector<Candidate> shown;
    arrangement::ExternalList externals;
    TextContext context;
    std::optional<LocalDateTime> fixed_time;
    PunctuationPolicy punctuation;
    ModeSet modes;
    SchemeSet schemes;
    Lookup lookup;
    T9Index t9;

    void forget_candidates() {
        local.clear();
        shown.clear();
    }

    void publish() {
        shown = local;
        if (composition.empty()) return;
        externals.insert_into(shown, composition.version(), static_cast<int>(composition.raw().size()),
                              [this](const std::string &text) { return convert(text); });
    }

    std::string convert(const std::string &text) const {
        return options.traditional && options.mode == InputMode::Chinese ? to_traditional(text) : text;
    }

    std::vector<Candidate> query_local() {
        const Query query{
            composition.raw(), composition.display_raw(), options, resources, fixed_time ? *fixed_time : local_now(),
            context.text()};
        std::vector<Candidate> taken;
        if (modes.query(query, taken)) return taken;

        std::string pinyin;
        helpcode = split_helpcode(query, pinyin);
        Scheme &scheme = schemes.of(options.scheme);
        std::vector<Candidate> found = arrangement::combine(lookup.find(query, scheme.read(query, pinyin)));
        arrangement::blend_pinyin_english(found, providers::pinyin_english(query, pinyin),
                                          static_cast<int>(pinyin.size()));
        arrangement::append_t9_english(found, providers::t9_english(query, t9), static_cast<int>(query.raw.size()));
        if (scheme.ranks_lookup()) arrangement::rank(found);
        arrangement::apply_helpcode(found, helpcode, resources.helpcode);
        arrangement::place_completions(found);
        arrangement::apply_learned(found, resources.user);

        std::vector<Candidate> mixed;
#define MSIME_MIXED(name, source_id, base, scale)                                                                      \
    arrangement::place(mixed, query, providers::name(query), {source_id, base, scale});
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
        mixed = arrangement::merge(std::move(mixed), std::move(found), query);
        for (auto &candidate : mixed) candidate.text = convert(candidate.text);
        return mixed;
    }

    void reset_grid_caches() {
        lookup.reset();
        t9.reset();
    }
};

Session::Session() : impl_(std::make_unique<Impl>()) {}

Session::~Session() = default;

void Session::set_dictionary(const Dictionary *dictionary) {
    impl_->resources.dictionary = dictionary;
}
void Session::set_english_dictionary(const Dictionary *english) {
    impl_->resources.english = english;
}
void Session::set_wubi_dictionary(const Dictionary *wubi) {
    impl_->resources.wubi = wubi;
}
void Session::set_zhuyin_dictionary(const Dictionary *zhuyin) {
    impl_->resources.zhuyin = zhuyin;
}
void Session::set_helpcode_table(const HelpcodeTable *table) {
    impl_->resources.helpcode = table;
}
void Session::set_user_dictionary(UserDictionary *user) {
    impl_->resources.user = user;
}
void Session::set_quick_phrases(QuickPhrases *phrases) {
    impl_->resources.phrases = phrases;
}
const SessionOptions &Session::options() const {
    return impl_->options;
}
void Session::set_fixed_time(const LocalDateTime &time) {
    impl_->fixed_time = time;
}
bool Session::composing() const {
    return !impl_->composition.empty();
}
const std::string &Session::raw() const {
    return impl_->composition.raw();
}
uint64_t Session::composition_version() const {
    return impl_->composition.version();
}
int Session::caret() const {
    return static_cast<int>(impl_->composition.raw().size());
}
const std::vector<Candidate> &Session::candidates() const {
    return impl_->shown;
}

void Session::set_options(const SessionOptions &options) {
    const bool reinterpreted = changes_reading(impl_->options, options);
    if (impl_->options.mode != options.mode || impl_->options.shuangpin != options.shuangpin) clear_composition();
    if (impl_->options.grid != options.grid) impl_->reset_grid_caches();
    impl_->options = options;
    if (reinterpreted) {
        impl_->composition.touch();
        impl_->publish();
    }
}

bool Session::set_option(std::string_view key, int value) {
    const OptionSpec *spec = find_option(key);
    if (!spec) return false;
    SessionOptions next = impl_->options;
    set_option_clamped(next, *spec, value);
    if (next.scheme != impl_->options.scheme)
        set_scheme(next.scheme);
    else if (next.grid != impl_->options.grid)
        set_grid(next.grid);
    else
        set_options(next);
    return true;
}

void Session::set_scheme(InputScheme scheme) {
    impl_->options.scheme = scheme;
    clear_composition();
}

void Session::set_grid(KeyGrid grid) {
    impl_->options.grid = grid;
    impl_->reset_grid_caches();
    impl_->composition.touch();
    refresh();
}

void Session::set_fuzzy_rules(uint32_t rules) {
    impl_->options.fuzzy_rules = rules;
}

std::string Session::preedit() const {
    const Composition &composition = impl_->composition;
    if (composition.empty()) return {};
    if (auto shown = impl_->modes.preedit(impl_->options, composition.raw(), composition.display_raw())) return *shown;
    return impl_->schemes.of(impl_->options.scheme).preedit(composition.raw(), impl_->helpcode);
}

bool Session::input_letter(char letter) {
    const SessionOptions &options = impl_->options;
    const bool accepted = impl_->schemes.of(options.scheme).accepts_letter(options, letter) ||
                          impl_->modes.extends(options, impl_->composition.raw(), letter);
    if (!accepted || impl_->modes.rejects(options, letter)) return false;
    impl_->composition.append(letter);
    refresh();
    return true;
}

bool Session::input_digit(char digit) {
    if (!is_ascii_digit(digit) || impl_->options.mode == InputMode::English) return false;
    if (!impl_->schemes.of(impl_->options.scheme).accepts_digit(impl_->composition.raw(), digit)) return false;
    impl_->composition.append(digit);
    refresh();
    return true;
}

void Session::set_raw(const std::string &raw) {
    impl_->composition.assign(raw);
    refresh();
}

bool Session::backspace() {
    if (!impl_->composition.remove_last()) return false;
    refresh();
    return true;
}

void Session::clear_composition() {
    impl_->composition.clear();
    impl_->helpcode = HelpcodeSplit{};
    impl_->forget_candidates();
}

std::string Session::take_raw() {
    std::string text = impl_->composition.literal();
    clear_composition();
    return text;
}

void Session::refresh() {
    impl_->forget_candidates();
    if (impl_->composition.empty()) return;
    impl_->local = impl_->query_local();
    impl_->publish();
}

bool Session::submit_external(uint64_t version, const std::string &source, const std::string &text,
                              const std::string &annotation, int priority) {
    Impl &state = *impl_;
    if (state.composition.empty() || version != state.composition.version()) return false;
    if (!state.externals.submit(version, {source, text, annotation, priority})) return false;
    state.publish();
    return true;
}

std::string Session::select(size_t index) {
    Impl &state = *impl_;
    if (index >= state.shown.size()) return {};
    const Candidate candidate = state.shown[index];
    const int length = static_cast<int>(state.composition.raw().size());

    if (state.options.learning_enabled && state.resources.user) {
        learning::record_selection(*state.resources.user, candidate, state.composition.raw());
    }

    const int consumed = state.helpcode.active ? length : candidate.consumed_raw;
    if (consumed <= 0 || consumed >= length) {
        state.composition.clear();
        state.forget_candidates();
    } else {
        state.composition.consume(static_cast<size_t>(consumed));
        refresh();
    }
    state.context.append(candidate.text);
    return candidate.text;
}

std::string Session::commit_raw() {
    std::string text = impl_->composition.literal();
    impl_->composition.clear();
    impl_->forget_candidates();
    return text;
}

std::string Session::space() {
    const SessionOptions &options = impl_->options;
    const std::string &raw = impl_->composition.raw();
    auto action = impl_->modes.space(options, raw, impl_->shown);
    if (!action) action = impl_->schemes.of(options.scheme).space(raw, impl_->shown);
    switch (*action) {
    case SpaceAction::Idle: return options.full_width ? "　" : " ";
    case SpaceAction::SelectFirst: return select(0);
    case SpaceAction::CommitRaw: return commit_raw();
    case SpaceAction::Append:
        impl_->composition.append(' ');
        refresh();
        break;
    }
    return {};
}

bool Session::delete_candidate(const std::string &text) {
    if (!learning::may_delete(impl_->shown, text) || !remove_user_word(text)) return false;
    refresh();
    return true;
}

std::string Session::punctuation(char ascii) {
    std::string base;
    if (impl_->options.chinese_punctuation) base = impl_->punctuation.translate(ascii);
    if (base.empty()) base = std::string(1, ascii);
    if (impl_->options.full_width) base = to_fullwidth(base);
    return base;
}

void Session::reset_punctuation() {
    impl_->punctuation.reset();
}

std::string Session::closing_pair_for(char ch) {
    return closing_pair_for_key(ch, impl_->options.paired_punctuation, impl_->options.chinese_punctuation);
}

void Session::toggle_language() {
    impl_->options.mode = impl_->options.mode == InputMode::Chinese ? InputMode::English : InputMode::Chinese;
    clear_composition();
}

void Session::toggle_chinese_punctuation() {
    impl_->options.chinese_punctuation = !impl_->options.chinese_punctuation;
}

void Session::toggle_full_width() {
    impl_->options.full_width = !impl_->options.full_width;
}

void Session::toggle_traditional() {
    impl_->options.traditional = !impl_->options.traditional;
}

void Session::set_context(const std::string &text_before_cursor) {
    impl_->context.assign(text_before_cursor);
}

void Session::save_user_dictionary() {
    if (impl_->resources.user) impl_->resources.user->sync();
}

bool Session::remove_user_word(const std::string &text) {
    return impl_->resources.user && learning::remove_word(*impl_->resources.user, text);
}

bool Session::pin_candidate(const std::string &text) {
    if (!impl_->resources.user || text.empty()) return false;
    if (!learning::pin_listed(*impl_->resources.user, impl_->shown, text, impl_->composition.raw())) return false;
    refresh();
    return true;
}

bool Session::add_user_word(const std::string &key, const std::string &text) {
    return impl_->resources.user && learning::add_word(*impl_->resources.user, key, text);
}

std::vector<LocalCandidate> Session::query_emoji(const std::string &keyword, size_t limit) const {
    return msime::query_emoji(keyword, limit);
}

std::vector<LocalCandidate> Session::query_kaomoji(const std::string &keyword, size_t limit) const {
    return msime::query_kaomoji(keyword, limit);
}

std::vector<LocalCandidate> Session::query_symbols(const std::string &keyword, size_t limit) const {
    return msime::query_symbols(keyword, limit);
}

} // namespace msime
