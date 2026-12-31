#pragma once

#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/types/candidate.h"
#include "msime/types/composition_reading.h"
#include "msime/types/external_placement.h"
#include "msime/types/grid_reading.h"
#include "msime/types/key_result.h"
#include "msime/types/local.h"
#include "msime/types/preedit_form.h"
#include "msime/types/sentence_clock.h"
#include "msime/types/space_action.h"

#include <cstdint>
#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <typeinfo>
#include <vector>

namespace msime {

class Composition;
class JapaneseDictionary;
class Scheme;

class Session {
  public:
    Session();
    ~Session();

    void set_dictionary(const Dictionary *dictionary);
    void set_english_dictionary(const Dictionary *english);
    void set_wubi_dictionary(const Dictionary *wubi);
    void set_zhuyin_dictionary(const Dictionary *zhuyin);
    void set_japanese_dictionary(const JapaneseDictionary *japanese);
    void set_helpcode_tables(const HelpcodeTables &tables);
    void set_user_dictionary(UserDictionary *user);
    void set_quick_phrases(QuickPhrases *phrases);
    void set_options(const SessionOptions &options);
    bool set_option(std::string_view key, int value);
    const SessionOptions &options() const;
    void set_fixed_time(const LocalDateTime &time);
    void set_sentence_clock(SentenceClock clock);
    LocalDateTime now() const;
    void set_platform(const PlatformServices *platform);

    bool composing() const;
    const std::string &raw() const;
    uint64_t composition_version() const;
    std::string preedit(PreeditForm form = PreeditForm::Keys) const;

    KeyResult input_letter(char letter);
    KeyResult input_letter_as_typed(char letter);
    void land_next_letter(char near, uint8_t odds);
    KeyResult input_digit(char digit);
    bool offers_single_characters() const;
    void append_characters(bool on);
    CompositionReading reading() const;
    const std::vector<GridChoice> &grid_choices() const;
    void use_scheme(InputScheme slot, std::unique_ptr<Scheme> scheme);
    void set_raw(const std::string &raw);
    bool backspace();
    size_t begin_peel();
    bool peel(size_t keys);
    void end_peel();
    void clear_composition();

    void refresh();
    const std::vector<Candidate> &candidates() const;
    std::string select(size_t index, std::optional<HanEdge> edge = {});
    std::string commit_raw();
    std::string picked_text() const;
    std::string release_picks();
    std::string space();
    std::string enter();
    std::string available_modes() const;
    bool enter_mode(char letter);

    void set_scheme(InputScheme scheme);
    void set_grid(KeyGrid grid);

    const Composition &composition() const;
    bool edit(const std::function<bool(Composition &)> &change);

    void requery();
    void republish();
    std::shared_ptr<void> &slot(const std::type_info &type);
    template <class T> T &state() {
        std::shared_ptr<void> &held = slot(typeid(T));
        if (!held) held = std::make_shared<T>();
        return *static_cast<T *>(held.get());
    }

  private:
    KeyResult press(char key, const std::function<KeyAction()> &read);
    KeyResult apply(char key, KeyAction action);
    std::string finish(SpaceAction action);

    struct Impl;
    std::unique_ptr<Impl> impl_;
};

} // namespace msime
