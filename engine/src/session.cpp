#include "msime/session.h"

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "modes/mode.h"
#include "msime/output.h"
#include "msime/providers/date_time.h"
#include "msime/punctuation.h"
#include "output/english_spacing.h"
#include "pipeline/learning_ops.h"
#include "pipeline/local_candidates.h"
#include "query/japanese_input.h"

#include <optional>
#include <typeindex>
#include <unordered_map>

namespace msime {

struct Session::Impl {
    Resources resources;
    pipeline::Learner learner;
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

    LocalDateTime clock() const { return fixed_time ? *fixed_time : local_now(); }
    learning::Shown offered() const { return pipeline::offered(shown, composition, local, clock()); }
    ModeContext mode_context() const { return {options, traits_of(options.scheme)}; }
    CompositionEdit editing() const { return japanese_edit(options, composition.view()); }

    void forget_candidates() {
        local.forget();
        shown.clear();
        if (composition.empty()) learner.pieces.reset();
    }

    Scheme &scheme() const { return schemes.of(options.scheme); }
    void publish(const arrangement::ExternalList &externals) {
        shown = pipeline::present(local, externals, composition, scheme(), options);
    }
    void find_local() {
        learner.expire(offered().now);
        resources.trim_word_caches();
        const Query query{composition.view(), options, traits_of(options.scheme), resources, clock(), context.text()};
        local = pipeline::find_local(query, modes, scheme(), lookup, t9, local.helpcode);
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
void Session::set_japanese_dictionary(const JapaneseDictionary *japanese) {
    impl_->resources.japanese = japanese;
}
void Session::set_helpcode_tables(const HelpcodeTables &tables) {
    impl_->resources.helpcode = tables;
}
void Session::set_user_dictionary(UserDictionary *user) {
    impl_->resources.user = user;
    impl_->learner.user = user;
}
void Session::set_quick_phrases(QuickPhrases *phrases) {
    impl_->resources.phrases = phrases;
    impl_->phrases = phrases;
}
void Session::set_platform(const PlatformServices *platform) {
    impl_->resources.platform = platform;
}
const SessionOptions &Session::options() const {
    return impl_->options;
}
void Session::set_fixed_time(const LocalDateTime &time) {
    impl_->fixed_time = time;
}
LocalDateTime Session::now() const {
    return impl_->clock();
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
    const ModeContext next{options, traits_of(options.scheme)};
    const bool lost = impl_->modes.drops(impl_->mode_context(), next, impl_->composition.view());
    if (effect == OptionEffect::Clear || lost) clear_composition();
    if (impl_->options.mode != options.mode || impl_->options.scheme != options.scheme)
        state<PunctuationPolicy>().forget_records();
    impl_->options = options;
    if (effect == OptionEffect::Requery) refresh();
    state<ShownText>().relist(impl_->shown, impl_->options, impl_->resources.user);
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
    refresh();
}

std::string Session::preedit(bool full_pinyin) const {
    if (impl_->composition.empty()) return {};
    return pipeline::preedit(impl_->local, impl_->shown, impl_->modes, impl_->schemes, impl_->options,
                             impl_->composition.view(), full_pinyin);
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
    const bool words_only = impl_->options.mode == InputMode::English && !traits_of(impl_->options.scheme).grid_keys;
    if (!is_ascii_digit(digit) || words_only) return {};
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
    if (action == KeyAction::CommitFirstAndAppend) committed = select(0);
    if (action == KeyAction::AcceptAfterCommit &&
        (!arrangement::leads_with_word(impl_->shown) || (committed = select(0)).empty()))
        return {};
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
        committed = state<ShownText>().of_word(impl_->shown, word);
        if (!word.empty()) clear_composition();
        impl_->context.append(word);
    }
    return {true, committed};
}

std::string Session::commit_first() {
    if (!arrangement::leads_with_word(impl_->shown)) return {};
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
    impl_->forget_candidates();
}

void Session::refresh() {
    impl_->composition.touch();
    requery();
}

void Session::requery() {
    impl_->forget_candidates();
    if (impl_->composition.empty()) return;
    impl_->find_local();
    republish();
}

std::string Session::select(size_t index, std::optional<HanEdge> edge) {
    Impl &state = *impl_;
    const auto choice = this->state<ShownText>().choose(state.shown, index, edge, state.options, state.learner.user);
    if (choice.picked.text.empty() || edit([&](Composition &c) { return c.open_listing(choice.picked); })) return {};
    this->state<PunctuationPolicy>().interrupt();
    state.learner.learn(state.options, state.resources, state.offered(), choice.word, edge.has_value());
    if (auto span = state.scheme().revision(state.composition.view(), choice.written)) {
        state.composition.fix(std::move(*span));
        requery();
        return {};
    }
    const auto held = japanese_hold(state.options, state.composition.view());
    const std::string committed = state.composition.commit(choice.displayed, choice.picked.consumed_raw, held,
                                                           static_cast<size_t>(choice.picked.dropped_tail));
    requery();
    state.context.append(held ? committed : choice.picked.text);
    return after_word(committed, state.options, choice.picked.spaced);
}

std::string Session::commit_raw() {
    std::string text = impl_->scheme().exclusive(impl_->options)
                           ? joined(impl_->local.segments)
                           : state<ShownText>().keyed(literal_of(impl_->options, impl_->composition), impl_->options);
    clear_composition();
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
    case SpaceAction::Ignore: break;
    case SpaceAction::Append: return press(' ', KeyAction::Accept).committed;
    }
    return {};
}

std::string Session::available_modes() const {
    return impl_->modes.offered(impl_->mode_context());
}

bool Session::enter_mode(char letter) {
    if (composing() || letter == '\0' || available_modes().find(letter) == std::string::npos) return false;
    return edit([&](Composition &held) { return held.open_mode(letter); });
}

const std::vector<GridChoice> &Session::grid_choices() const {
    return impl_->local.choices;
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
    state<ShownText>().relist(impl_->shown, impl_->options, impl_->resources.user);
}

std::shared_ptr<void> &Session::slot(const std::type_info &type) {
    return impl_->slots[std::type_index(type)];
}

} // namespace msime
