#include "msime/session.h"

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "learning/selection.h"
#include "modes/mode.h"
#include "msime/output.h"
#include "msime/providers/date_time.h"
#include "msime/punctuation.h"
#include "pipeline/local_candidates.h"

#include <optional>

namespace msime {

struct Session::Impl {
    Resources resources;
    UserDictionary *user = nullptr;
    QuickPhrases *phrases = nullptr;
    SessionOptions options;
    Composition composition;
    pipeline::LocalCandidates local;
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
        local.candidates.clear();
        shown.clear();
    }

    void publish() {
        shown = local.candidates;
        if (composition.empty()) return;
        externals.insert_into(shown, composition.version(), static_cast<int>(composition.raw().size()));
        if (!options.traditional || options.mode != InputMode::Chinese) return;
        for (auto &candidate : shown) {
            if (local.taken_by_mode && learning::is_builtin_source(candidate.source)) continue;
            candidate.text = to_traditional(candidate.text);
        }
    }

    void find_local() {
        const Scheme &scheme = schemes.of(options.scheme);
        const Query query{
            composition.view(), options, scheme.traits(), resources, fixed_time ? *fixed_time : local_now(),
            context.text()};
        pipeline::LocalCandidates found = pipeline::find_local(query, modes, scheme, lookup, t9);
        if (found.taken_by_mode) found.helpcode = local.helpcode;
        local = std::move(found);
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
    impl_->user = user;
}
void Session::set_quick_phrases(QuickPhrases *phrases) {
    impl_->resources.phrases = phrases;
    impl_->phrases = phrases;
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
    const OptionEffect effect = effect_of_change(impl_->options, options);
    if (effect == OptionEffect::Clear) clear_composition();
    if (impl_->options.grid != options.grid) impl_->reset_grid_caches();
    impl_->options = options;
    if (effect == OptionEffect::Requery) refresh();
}

bool Session::set_option(std::string_view key, int value) {
    const OptionSpec *spec = find_option(key);
    if (!spec) return false;
    SessionOptions next = impl_->options;
    set_option_clamped(next, *spec, value);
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
    refresh();
}

void Session::set_fuzzy_rules(uint32_t rules) {
    impl_->options.fuzzy_rules = rules;
}

std::string Session::preedit() const {
    if (impl_->composition.empty()) return {};
    const CompositionView composition = impl_->composition.view();
    if (auto shown = impl_->modes.preedit(impl_->options, composition)) return *shown;
    return impl_->schemes.of(impl_->options.scheme).preedit(composition, impl_->local.helpcode);
}

CompositionReading Session::reading() const {
    const uint64_t version = impl_->composition.version();
    if (impl_->composition.empty()) return {{}, false, false, version};
    return pipeline::read_composition(impl_->local, impl_->schemes.of(impl_->options.scheme), impl_->options, version);
}

void Session::use_scheme(InputScheme slot, std::unique_ptr<Scheme> scheme) {
    impl_->schemes.replace(slot, std::move(scheme));
}

KeyResult Session::input_letter(char letter) {
    const SessionOptions &options = impl_->options;
    const CompositionView composition = impl_->composition.view();
    const Scheme &scheme = impl_->schemes.of(options.scheme);
    KeyAction action = scheme.letter(composition, options, letter);
    if (action == KeyAction::Reject && impl_->modes.extends(options, scheme.traits(), composition, letter)) {
        action = KeyAction::Accept;
    }
    return press(letter, impl_->modes.rejects(options, letter) ? KeyAction::Reject : action);
}

KeyResult Session::input_digit(char digit) {
    if (!is_ascii_digit(digit) || impl_->options.mode == InputMode::English) return {};
    return press(digit, impl_->schemes.of(impl_->options.scheme).digit(impl_->composition.view(), digit));
}

KeyResult Session::press(char key, KeyAction action) {
    if (action == KeyAction::Reject) return {};
    std::string committed;
    if (action == KeyAction::CommitAndRestart) committed = commit_first();
    impl_->composition.append(key);
    requery();
    if (action == KeyAction::AcceptAndCommit) committed = commit_first();
    if (action == KeyAction::AcceptAndCommitIfSole) {
        committed = arrangement::sole_code_word(impl_->shown, impl_->composition.raw());
        if (!committed.empty()) clear_composition();
        impl_->context.append(committed);
    }
    return {true, committed};
}

std::string Session::commit_first() {
    if (impl_->shown.empty() || impl_->shown.front().source == source::kRaw) return {};
    std::string text = select(0);
    clear_composition();
    return text;
}

void Session::set_raw(const std::string &raw) {
    impl_->composition.assign(raw);
    requery();
}

bool Session::backspace() {
    if (!impl_->composition.remove_last()) return false;
    requery();
    return true;
}

void Session::clear_composition() {
    impl_->composition.clear();
    impl_->local = {};
    impl_->shown.clear();
}

std::string Session::take_raw() {
    std::string text = impl_->composition.literal();
    clear_composition();
    return text;
}

void Session::refresh() {
    impl_->composition.touch();
    requery();
}

void Session::requery() {
    impl_->forget_candidates();
    if (impl_->composition.empty()) return;
    impl_->find_local();
    impl_->publish();
}

bool Session::submit_external(uint64_t version, const std::string &source, const std::string &text,
                              const std::string &annotation, ExternalPlacement placement) {
    Impl &state = *impl_;
    if (state.composition.empty() || version != state.composition.version()) return false;
    if (!state.externals.submit(version, {source, text, annotation, placement})) return false;
    state.publish();
    return true;
}

bool Session::withdraw_external(uint64_t version, const std::string &source) {
    Impl &state = *impl_;
    if (version != state.composition.version() || !state.externals.withdraw(version, source)) return false;
    state.publish();
    return true;
}

std::string Session::select(size_t index) {
    Impl &state = *impl_;
    if (index >= state.shown.size()) return {};
    const Candidate candidate = state.shown[index];
    const int length = static_cast<int>(state.composition.raw().size());

    if (state.options.learning_enabled && state.user) {
        learning::record_selection(*state.user, candidate, state.composition.raw());
    }

    const int consumed = state.local.helpcode.active ? length : candidate.consumed_raw;
    if (consumed <= 0 || consumed >= length) {
        state.composition.clear();
        state.forget_candidates();
    } else {
        state.composition.consume(static_cast<size_t>(consumed));
        requery();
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
    const CompositionView composition = impl_->composition.view();
    auto action = impl_->modes.space(options, composition, impl_->shown);
    if (!action) action = impl_->schemes.of(options.scheme).space(composition, impl_->shown);
    switch (*action) {
    case SpaceAction::Idle: return options.full_width ? "　" : " ";
    case SpaceAction::SelectFirst: return select(0);
    case SpaceAction::CommitRaw: return commit_raw();
    case SpaceAction::Append:
        impl_->composition.append(' ');
        requery();
        break;
    }
    return {};
}

bool Session::delete_candidate(const std::string &text) {
    if (!learning::may_delete(impl_->shown, text) || !remove_user_word(text)) return false;
    requery();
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
    if (impl_->user) impl_->user->sync();
}

bool Session::remove_user_word(const std::string &text) {
    return impl_->user && learning::remove_word(*impl_->user, text);
}

bool Session::pin_candidate(const std::string &text) {
    if (!impl_->user || text.empty()) return false;
    if (!learning::pin_listed(*impl_->user, impl_->shown, text, impl_->composition.raw())) return false;
    requery();
    return true;
}

bool Session::add_user_word(const std::string &key, const std::string &text) {
    return impl_->user && learning::add_word(*impl_->user, key, text);
}

} // namespace msime
