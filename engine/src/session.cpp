#include "msime/session.h"

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "learning/writing_memory.h"
#include "modes/mode.h"
#include "msime/output.h"
#include "msime/providers/date_time.h"
#include "msime/punctuation.h"
#include "output/english_spacing.h"
#include "pipeline/character_candidates.h"
#include "pipeline/finish_composition.h"
#include "pipeline/key_actions.h"
#include "pipeline/learning_ops.h"
#include "pipeline/local_candidates.h"
#include "query/japanese_input.h"

#include <optional>
#include <typeindex>
#include <unordered_map>
#include <unordered_set>

namespace msime {

namespace {

struct Peeled {
    Composition whole;
    LandingTrail landings;
    uint64_t version;
    size_t keys;
};

} // namespace

struct Session::Impl {
    Resources resources;
    pipeline::Learner learner;
    QuickPhrases *phrases = nullptr;
    SessionOptions options;
    Composition composition;
    LandingTrail landings;
    std::optional<Peeled> peeled;
    std::unordered_set<std::string> kept_as_typed;
    pipeline::LocalCandidates local;
    std::vector<Candidate> shown;
    std::vector<Candidate> words_behind_characters;
    std::unordered_map<std::type_index, std::shared_ptr<void>> slots;
    std::optional<LocalDateTime> fixed_time;
    ModeSet modes;
    SchemeSet schemes;
    Lookup lookup;
    T9Index t9;

    LocalDateTime clock() const { return fixed_time ? *fixed_time : local_now(); }
    learning::Shown offered() const { return pipeline::offered(shown, composition, local, clock()); }
    ModeContext mode_context() const { return {options, traits_of(options.scheme), resources.phrases}; }
    CompositionEdit editing() const { return japanese_edit(options, composition.view()); }

    void learn(const std::vector<PickRecord> &picks) {
        for (const PickRecord &pick : picks) {
            SessionOptions now = options;
            now.learning_enabled = now.learning_enabled && pick.learnable;
            const auto permit = LearningPermit::when(now.learning_enabled);
            if (!pick.by_character && learner.user && permit)
                learning::remember_writing(*permit, *learner.user, pick.offered[pick.index], pick.writing);
            learner.learn(now, resources, {pick.offered, pick.input, pick.now, pick.kana, pick.grid_slot}, pick.index,
                          pick.by_character);
        }
    }

    void forget_candidates() {
        local.forget();
        shown.clear();
        words_behind_characters.clear();
        if (composition.empty()) learner.pieces.reset();
    }

    Scheme &scheme() const { return schemes.of(options.scheme); }
    Query query() const { return {composition.view(), options, traits_of(options.scheme), resources, clock()}; }
    const std::vector<Candidate> &words() const {
        return words_behind_characters.empty() ? shown : words_behind_characters;
    }
    std::string spelled_line(PreeditForm form) const {
        return pipeline::preedit(local, words(), modes, schemes, options, composition.view(), form);
    }
    pipeline::CharacterSlot character_slot() const {
        if (composition.empty() || !resources.dictionary) return {};
        return pipeline::character_slot(local, query(), scheme(), spelled_line(PreeditForm::Keys));
    }
    void publish(const arrangement::ExternalList &externals) {
        words_behind_characters.clear();
        shown = pipeline::present(local, externals, composition, scheme(), options);
        if (!composition.single_characters() && !composition.appends_characters()) return;
        const pipeline::CharacterSlot slot = character_slot();
        if (slot.empty()) return;
        const Query asked = query();
        if (!composition.single_characters())
            return pipeline::append_characters(shown, slot, asked, lookup.pinyin_words(asked));
        std::vector<Candidate> characters = pipeline::character_candidates(slot, asked, lookup.pinyin_words(asked));
        if (characters.empty()) return;
        words_behind_characters = std::move(shown);
        shown = std::move(characters);
    }
    void keep_as_typed_over_a_correction(const Candidate *taken) {
        if (shown.empty() || shown.front().source.kind() != Source::Correction || !shown.front().whole) return;
        if (taken && (!taken->whole || taken->source.kind() == Source::Correction)) return;
        kept_as_typed.insert(composition.raw());
    }
    void find_local() {
        learner.expire(offered().now);
        resources.trim_word_caches();
        const Query query{composition.view(), options,       traits_of(options.scheme), resources, clock(),
                          &landings,          &kept_as_typed};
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
void Session::set_sentence_clock(SentenceClock clock) {
    impl_->resources.sentence_clock = clock;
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
    const ModeContext next{options, traits_of(options.scheme), impl_->resources.phrases};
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

std::string Session::preedit(PreeditForm form) const {
    if (impl_->composition.empty()) return {};
    return pipeline::in_typed_case(impl_->spelled_line(form), impl_->local, impl_->options, impl_->composition.view());
}

bool Session::offers_single_characters() const {
    return !impl_->character_slot().empty();
}

void Session::append_characters(bool on) {
    edit([&](Composition &composition) {
        composition.append_characters(on);
        return true;
    });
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
    return press(letter, [&] { return impl_->scheme().letter(impl_->composition.view(), impl_->options, letter); });
}

void Session::land_next_letter(char near, uint8_t odds) {
    impl_->landings.expect(near, odds);
}

KeyResult Session::input_letter_as_typed(char letter) {
    bool opened = false;
    const KeyResult result = press(letter, [&] {
        opened = pipeline::open_as_typed(impl_->composition, impl_->options, letter);
        return impl_->scheme().letter(impl_->composition.view(), impl_->options, letter);
    });
    if (opened && !composing()) impl_->composition.clear();
    return result;
}

KeyResult Session::input_digit(char digit) {
    const bool words_only = impl_->options.mode == InputMode::English && !traits_of(impl_->options.scheme).grid_keys;
    if (!is_ascii_digit(digit) || words_only) return {};
    return press(digit, [&] { return impl_->scheme().digit(impl_->composition.view(), digit); });
}

KeyResult Session::press(char key, const std::function<KeyAction()> &read) {
    const bool released = impl_->modes.releases(impl_->mode_context(), impl_->composition.view(), key);
    const std::string typed = released ? pipeline::take_typed(*this) : std::string{};
    const KeyResult result = pipeline::typed_after(typed, apply(key, read()), key);
    impl_->landings.forget_expected();
    return result;
}

KeyResult Session::apply(char key, KeyAction action) {
    action = impl_->modes.key(impl_->mode_context(), impl_->composition.view(), key).value_or(action);
    const auto picked = impl_->modes.pick(impl_->mode_context(), impl_->composition.view(), impl_->shown, key);
    if (picked) return {true, select(*picked)};
    if (action == KeyAction::Reject) return {};
    state<PunctuationPolicy>().interrupt();
    const auto before = pipeline::commit_before(*this, action);
    if (!before) return {};
    std::string committed = *before;
    impl_->scheme().type_into(impl_->composition, impl_->options, impl_->resources, key, impl_->editing());
    requery();
    const std::string head = impl_->scheme().take_overflow(impl_->composition, impl_->local.segments);
    if (!head.empty()) {
        committed += head;
        requery();
    }
    return {true, pipeline::commit_after(*this, action, std::move(committed))};
}

void Session::set_raw(const std::string &raw) {
    impl_->composition.assign(raw);
    requery();
}

bool Session::backspace() {
    state<PunctuationPolicy>().interrupt();
    state<PunctuationPolicy>().forget_pairs();
    Composition &composition = impl_->composition;
    if ((composition.just_picked() || composition.raw().empty()) && composition.undo_pick()) {
        requery();
        return true;
    }
    if (!impl_->scheme().erase_from(impl_->composition, impl_->options, impl_->editing())) return false;
    requery();
    return true;
}

size_t Session::begin_peel() {
    const int caret = impl_->composition.view().caret;
    impl_->peeled.reset();
    if (impl_->composition.view().grid.helpcode.open) return 0;
    const size_t keys = caret == kCaretAtEnd ? impl_->composition.raw().size() : static_cast<size_t>(caret);
    if (keys > 0) impl_->peeled = Peeled{impl_->composition, impl_->landings, impl_->composition.version(), keys};
    return keys;
}

bool Session::peel(size_t keys) {
    std::optional<Peeled> &peeled = impl_->peeled;
    if (!peeled || peeled->version != impl_->composition.version()) {
        peeled.reset();
        return false;
    }
    state<PunctuationPolicy>().interrupt();
    state<PunctuationPolicy>().forget_pairs();
    Composition &composition = impl_->composition;
    composition = peeled->whole;
    impl_->landings = peeled->landings;
    composition.touch();
    const size_t kept = composition.raw().size() - std::min(keys, peeled->keys);
    while (composition.raw().size() > kept && composition.has_key_before_caret()) {
        if (!impl_->scheme().erase_from(composition, impl_->options, impl_->editing())) break;
    }
    requery();
    peeled->version = composition.version();
    return true;
}

void Session::end_peel() {
    impl_->peeled.reset();
}

void Session::clear_composition() {
    impl_->composition.clear();
    impl_->landings.follow(impl_->composition.raw());
    impl_->local = {};
    impl_->forget_candidates();
}

void Session::refresh() {
    impl_->composition.touch();
    requery();
}

void Session::requery() {
    impl_->forget_candidates();
    impl_->landings.follow(impl_->composition.raw());
    if (impl_->composition.raw().empty()) {
        impl_->local = {};
        return;
    }
    impl_->find_local();
    republish();
}

std::string Session::select(size_t index, std::optional<HanEdge> edge) {
    Impl &state = *impl_;
    const auto choice = this->state<ShownText>().choose(state.shown, index, edge, state.options);
    if (choice.picked.text.empty() || edit([&](Composition &c) { return c.open_listing(choice.picked); })) return {};
    this->state<PunctuationPolicy>().interrupt();
    state.keep_as_typed_over_a_correction(&choice.picked);
    const learning::Shown offered = state.offered();
    PickRecord record{{},
                      offered.input,
                      offered.now,
                      offered.kana,
                      offered.grid_slot,
                      choice.word,
                      choice.variant,
                      edge.has_value(),
                      state.options.learning_enabled};
    const auto held = japanese_hold(state.options, state.composition.view());
    const auto revised = state.scheme().revision(state.composition.view(), choice.written);
    const int consumed = choice.picked.consumed_raw;
    const auto dropped = static_cast<size_t>(choice.picked.dropped_tail);
    const bool partial = !held && !revised && pipeline::holds_picks(state.options) && consumed > 0 &&
                         static_cast<size_t>(consumed) + dropped < state.composition.raw().size();
    if (partial) {
        record.offered = state.shown;
        state.composition.hold(choice.displayed, static_cast<size_t>(consumed), dropped, std::move(record));
        requery();
        return {};
    }
    const std::string earlier = release_picks();
    record.offered = state.shown;
    state.learn({std::move(record)});
    if (revised) {
        state.composition.fix(*revised);
        requery();
        return {};
    }
    const std::string committed = earlier + state.composition.commit(choice.displayed, choice.picked.consumed_raw, held,
                                                                     static_cast<size_t>(choice.picked.dropped_tail));
    requery();
    return after_word(committed, state.options, choice.picked.spaced);
}

std::string Session::picked_text() const {
    return impl_->composition.picked_text();
}

std::string Session::release_picks() {
    const std::string text = picked_text();
    impl_->learn(impl_->composition.take_picks());
    return text;
}

std::string Session::commit_raw() {
    impl_->keep_as_typed_over_a_correction(nullptr);
    const std::string earlier = release_picks();
    std::string text =
        impl_->scheme().exclusive(impl_->options)
            ? joined(impl_->local.segments)
            : earlier + state<ShownText>().keyed(literal_of(impl_->options, impl_->composition), impl_->options);
    clear_composition();
    return text;
}

std::string Session::space() {
    if (composing() && impl_->composition.raw().empty()) return commit_raw();
    const CompositionView composition = impl_->composition.view();
    auto action = impl_->modes.space(impl_->mode_context(), composition, impl_->shown);
    if (!action) action = impl_->scheme().space(composition, impl_->shown);
    const std::string text = finish(*action);
    return *action == SpaceAction::CommitRaw ? after_word(text, impl_->options) : text;
}

std::string Session::enter() {
    if (composing() && impl_->composition.raw().empty()) return commit_raw();
    const auto action = impl_->modes.enter(impl_->mode_context(), impl_->composition.view(), impl_->shown);
    return action ? finish(*action) : space();
}

std::string Session::finish(SpaceAction action) {
    switch (action) {
    case SpaceAction::Idle: return state<ShownText>().keyed(" ", impl_->options);
    case SpaceAction::SelectFirst: return picked_text().empty() ? select(0) : pipeline::finish_composition(*this);
    case SpaceAction::CommitRaw: return commit_raw();
    case SpaceAction::Ignore: break;
    case SpaceAction::Append: return apply(' ', KeyAction::Accept).committed;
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
