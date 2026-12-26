#include "msime/session.h"

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "learning/selection.h"
#include "modes/mode.h"
#include "msime/output.h"
#include "msime/providers/date_time.h"
#include "msime/punctuation.h"
#include "output/english_spacing.h"
#include "pipeline/local_candidates.h"
#include "query/japanese_input.h"

#include <optional>
#include <typeindex>
#include <unordered_map>

namespace msime {

struct Session::Impl {
    Resources resources;
    UserDictionary *user = nullptr;
    QuickPhrases *phrases = nullptr;
    SessionOptions options;
    Composition composition;
    pipeline::LocalCandidates local;
    std::vector<Candidate> shown;
    std::unordered_map<std::type_index, std::shared_ptr<void>> slots;
    TextContext context;
    std::optional<LocalDateTime> fixed_time;
    ModeSet modes;
    SchemeSet schemes;
    Lookup lookup;
    T9Index t9;

    ModeContext mode_context() const { return {options, schemes.of(options.scheme).traits()}; }
    CompositionEdit editing() const { return japanese_edit(options, composition.view()); }

    void forget_candidates() {
        local.candidates.clear();
        local.segments.clear();
        shown.clear();
    }

    Scheme &scheme() const { return schemes.of(options.scheme); }
    void publish(const arrangement::ExternalList &externals) {
        shown = pipeline::present(local, externals, composition, scheme(), options);
    }
    void find_local() {
        resources.trim_word_caches();
        const Query query{
            composition.view(), options, scheme().traits(), resources, fixed_time ? *fixed_time : local_now(),
            context.text()};
        local = pipeline::find_local(query, modes, scheme(), lookup, t9, local.helpcode);
    }

    void reset_grid_caches() { lookup.reset(); }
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
void Session::set_japanese_dictionary(const JapaneseDictionary *japanese) {
    impl_->resources.japanese = japanese;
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
void Session::set_lunar_calendar(const LunarCalendar *calendar) {
    impl_->resources.lunar = calendar;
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
const std::vector<Candidate> &Session::candidates() const {
    return impl_->shown;
}

void Session::set_options(const SessionOptions &options) {
    const OptionEffect effect = effect_of_change(impl_->options, options);
    const ModeContext next{options, impl_->schemes.of(options.scheme).traits()};
    const bool lost = impl_->modes.drops(impl_->mode_context(), next, impl_->composition.view());
    if (effect == OptionEffect::Clear || lost) clear_composition();
    if (impl_->options.grid != options.grid) impl_->reset_grid_caches();
    if (impl_->options.mode != options.mode || impl_->options.scheme != options.scheme)
        state<PunctuationPolicy>().forget_records();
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
    if (impl_->options.scheme != scheme) state<PunctuationPolicy>().forget_records();
    impl_->options.scheme = scheme;
    clear_composition();
}

void Session::set_grid(KeyGrid grid) {
    impl_->options.grid = grid;
    impl_->reset_grid_caches();
    refresh();
}

std::string Session::preedit() const {
    if (impl_->composition.empty()) return {};
    const CompositionView composition = impl_->composition.view();
    if (auto shown = impl_->modes.preedit(impl_->mode_context(), composition)) return *shown;
    const std::string typed = impl_->scheme().preedit(composition, impl_->local.helpcode);
    return joined(impl_->local.segments) + pipeline::spelled_preedit(impl_->local.candidates, typed);
}

CompositionReading Session::reading() const {
    const uint64_t version = impl_->composition.version();
    if (impl_->composition.empty()) return {{}, false, false, version};
    return pipeline::read_composition(impl_->local, impl_->scheme(), impl_->options, version);
}

void Session::use_scheme(InputScheme slot, std::unique_ptr<Scheme> scheme) {
    impl_->schemes.replace(slot, std::move(scheme));
}

KeyResult Session::input_letter(char letter) {
    return press(letter, impl_->scheme().letter(impl_->composition.view(), impl_->options, letter));
}

KeyResult Session::input_digit(char digit) {
    if (!is_ascii_digit(digit) || impl_->options.mode == InputMode::English) return {};
    return press(digit, impl_->scheme().digit(impl_->composition.view(), digit));
}

KeyResult Session::press(char key, KeyAction action) {
    action = impl_->modes.key(impl_->mode_context(), impl_->composition.view(), key).value_or(action);
    const auto picked = impl_->modes.pick(impl_->mode_context(), impl_->composition.view(), impl_->shown, key);
    if (picked) return {true, select(*picked)};
    if (action == KeyAction::Reject) return {};
    state<PunctuationPolicy>().interrupt();
    std::string committed;
    if (arrangement::restarts(action, impl_->shown)) committed = commit_first();
    impl_->scheme().type_into(impl_->composition, impl_->options, impl_->resources, key, impl_->editing());
    requery();
    const std::string head = impl_->scheme().take_overflow(impl_->composition, impl_->local.segments);
    if (!head.empty()) {
        committed += head;
        impl_->context.append(head);
        requery();
    }
    if (action == KeyAction::AcceptAndCommit) committed = commit_first();
    if (action == KeyAction::AcceptAndCommitIfSole) {
        const std::string word = arrangement::sole_code_word(impl_->shown, impl_->composition.raw());
        committed = state<ShownText>().of_word(impl_->shown, impl_->options, word);
        if (!word.empty()) clear_composition();
        impl_->context.append(word);
    }
    return {true, committed};
}

std::string Session::commit_first() {
    if (impl_->shown.empty() || impl_->shown.front().source == source::kRaw) return {};
    std::string text = select(0);
    if (text.empty()) text = preedit();
    clear_composition();
    return text;
}

void Session::set_raw(const std::string &raw) {
    impl_->composition.assign(raw);
    requery();
}

bool Session::backspace() {
    state<PunctuationPolicy>().interrupt();
    state<PunctuationPolicy>().forget_pairs();
    if (!impl_->scheme().erase_from(impl_->composition, impl_->options, impl_->editing())) return false;
    requery();
    return true;
}

void Session::clear_composition() {
    impl_->composition.clear();
    impl_->local = {};
    impl_->shown.clear();
}

void Session::refresh() {
    impl_->composition.touch();
    requery();
}

void Session::requery() {
    impl_->forget_candidates();
    if (impl_->composition.empty()) return;
    impl_->find_local();
    impl_->publish(state<arrangement::ExternalList>());
}

std::string Session::select(size_t index, std::optional<HanEdge> edge) {
    Impl &state = *impl_;
    const Candidate candidate = learning::picked_candidate(state.shown, index, edge);
    if (candidate.text.empty()) return {};
    const std::string displayed = this->state<ShownText>().of(candidate, state.options);
    this->state<PunctuationPolicy>().interrupt();
    if (!edge && state.options.learning_enabled && state.user) {
        learning::record_selection(*state.user, candidate, state.composition.raw());
    }

    if (auto span = state.scheme().revision(state.composition.view(), candidate)) {
        state.composition.fix(std::move(*span));
        requery();
        return {};
    }

    const auto held = japanese_hold(state.options, state.composition.view());
    const std::string committed =
        state.composition.commit(displayed, state.local.helpcode.active ? 0 : candidate.consumed_raw, held);
    requery();
    state.context.append(held ? committed : candidate.text);
    return after_word(committed, state.options);
}

std::string Session::commit_raw() {
    std::string text = impl_->scheme().exclusive(impl_->options)
                           ? joined(impl_->local.segments)
                           : state<ShownText>().keyed(impl_->composition.literal(), impl_->options);
    impl_->composition.clear();
    impl_->local.segments.clear();
    requery();
    return text;
}

std::string Session::space() {
    const CompositionView composition = impl_->composition.view();
    auto action = impl_->modes.space(impl_->mode_context(), composition, impl_->shown);
    if (!action) action = impl_->scheme().space(composition, impl_->shown);
    const std::string text = finish(*action);
    return *action == SpaceAction::CommitRaw ? after_word(text, impl_->options) : text;
}

std::string Session::enter() {
    const auto action = impl_->modes.enter(impl_->mode_context(), impl_->composition.view(), impl_->shown);
    return action ? finish(*action) : space();
}

std::string Session::finish(SpaceAction action) {
    switch (action) {
    case SpaceAction::Idle: return state<ShownText>().keyed(" ", impl_->options);
    case SpaceAction::SelectFirst: return select(0);
    case SpaceAction::CommitRaw: return commit_raw();
    case SpaceAction::Append: return press(' ', KeyAction::Accept).committed;
    }
    return {};
}

std::string Session::available_modes() const {
    return impl_->modes.offered(impl_->mode_context());
}

char Session::active_mode() const {
    return impl_->modes.active(impl_->mode_context(), impl_->composition.view());
}

bool Session::enter_mode(char letter) {
    if (composing() || letter == '\0' || available_modes().find(letter) == std::string::npos) return false;
    set_raw(std::string(1, letter));
    return true;
}

void Session::set_context(const std::string &text_before_cursor) {
    impl_->context.assign(text_before_cursor);
}

const Composition &Session::composition() const {
    return impl_->composition;
}

bool Session::edit(const std::function<bool(Composition &)> &change) {
    if (!change(impl_->composition)) return false;
    requery();
    return true;
}

void Session::republish() {
    impl_->publish(state<arrangement::ExternalList>());
}

std::shared_ptr<void> &Session::slot(const std::type_info &type) {
    return impl_->slots[std::type_index(type)];
}

} // namespace msime
